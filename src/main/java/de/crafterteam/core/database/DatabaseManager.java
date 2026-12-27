package de.crafterteam.core.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import de.crafterteam.core.config.CoreConfig;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

/**
 * Asynchroner Datenbank-Layer für die gesamte Suite.
 * Alle Module (Bank, Ranks, Clans, ...) nutzen diese eine Pool-Instanz.
 *
 * Beispiel:
 *   db.update("INSERT INTO ... VALUES (?, ?)", uuid, name);
 *   db.query("SELECT balance FROM ...", rs -> rs.next() ? rs.getLong(1) : 0L, uuid)
 *     .thenAccept(balance -> ...);
 */
public final class DatabaseManager {

    @FunctionalInterface
    public interface ResultMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    private final Logger logger;
    private final ExecutorService executor;
    private HikariDataSource dataSource;

    public DatabaseManager(Logger logger) {
        this.logger = logger;
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    public void connect(CoreConfig cfg) {
        String driver = cfg.dbType().equals("mariadb") ? "mariadb" : "mysql";
        // Datenbank automatisch anlegen, falls sie noch nicht existiert
        try (var raw = java.sql.DriverManager.getConnection(
                "jdbc:" + driver + "://" + cfg.dbHost() + ":" + cfg.dbPort()
                        + "/?connectTimeout=5000", cfg.dbUser(), cfg.dbPassword());
             var stmt = raw.createStatement()) {
            stmt.executeUpdate("CREATE DATABASE IF NOT EXISTS `" + cfg.dbName()
                    + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            logger.info("Datenbank '" + cfg.dbName() + "' geprüft/angelegt.");
        } catch (Exception e) {
            logger.warning("Auto-Anlegen der Datenbank nicht möglich (" + e.getMessage()
                    + ") – versuche direkte Verbindung...");
        }

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("CrafterPool");
        hikari.setJdbcUrl("jdbc:" + driver + "://" + cfg.dbHost() + ":" + cfg.dbPort() + "/" + cfg.dbName());
        hikari.setUsername(cfg.dbUser());
        hikari.setPassword(cfg.dbPassword());
        hikari.setMaximumPoolSize(cfg.dbPoolSize());
        hikari.setMinimumIdle(Math.min(2, cfg.dbPoolSize()));
        hikari.setConnectionTimeout(8_000);
        cfg.dbProperties().forEach((key, value) -> {
            // "utf8mb4" ist ein MySQL-Charset, aber KEIN Java-Encoding – der
            // JDBC-Treiber erwartet hier "UTF-8" (utf8mb4 wird serverseitig genutzt).
            if (key.equalsIgnoreCase("characterEncoding")
                    && value.toLowerCase().startsWith("utf8")) {
                value = "UTF-8";
            }
            hikari.addDataSourceProperty(key, value);
        });

        this.dataSource = new HikariDataSource(hikari);
        logger.info("Datenbank-Pool verbunden (" + cfg.dbHost() + ":" + cfg.dbPort() + "/" + cfg.dbName() + ").");
    }

    public boolean isConnected() {
        return dataSource != null && !dataSource.isClosed();
    }

    /** INSERT / UPDATE / DELETE / DDL – asynchron. */
    public CompletableFuture<Integer> update(String sql, Object... params) {
        return CompletableFuture.supplyAsync(() -> {
            try (Connection con = dataSource.getConnection();
                 PreparedStatement stmt = prepare(con, sql, params)) {
                return stmt.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("SQL-Update fehlgeschlagen: " + sql, e);
            }
        }, executor);
    }

    /** SELECT – asynchron, ResultSet wird über den Mapper in ein Objekt überführt. */
    public <T> CompletableFuture<T> query(String sql, ResultMapper<T> mapper, Object... params) {
        return CompletableFuture.supplyAsync(() -> {
            // Lesen sieht immer den neuesten Stand: ausstehende Schreibvorgänge zuerst (sonst lädt ein schneller Rejoin alte Werte)
            if (!deferred.isEmpty() || flushLock.isLocked()) flushDeferred();
            try (Connection con = dataSource.getConnection();
                 PreparedStatement stmt = prepare(con, sql, params);
                 ResultSet rs = stmt.executeQuery()) {
                return mapper.map(rs);
            } catch (SQLException e) {
                throw new IllegalStateException("SQL-Query fehlgeschlagen: " + sql, e);
            }
        }, executor);
    }

    /* ── Feste Reihenfolge pro Datensatz ───────────── */

    private final java.util.Map<String, CompletableFuture<?>> chains = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Aufgaben mit demselben Schlüssel laufen strikt nacheinander. Nötig, wenn absolute Werte geschrieben werden
     * (Kontostand!): update() läuft parallel, dabei könnte ein älterer Stand den neueren überholen.
     */
    public <T> CompletableFuture<T> ordered(String key, java.util.function.Supplier<CompletableFuture<T>> task) {
        java.util.concurrent.atomic.AtomicReference<CompletableFuture<T>> out = new java.util.concurrent.atomic.AtomicReference<>();
        chains.compute(key, (k, prev) -> {
            CompletableFuture<T> f = prev == null ? task.get() : prev.handle((x, e) -> null).thenCompose(x -> task.get());
            out.set(f);
            return f;
        });
        CompletableFuture<T> f = out.get();
        f.whenComplete((x, e) -> chains.remove(key, f));
        return f;
    }

    /* ── Write-Behind (Performance) ────────────────── */

    private final java.util.concurrent.locks.ReentrantLock flushLock = new java.util.concurrent.locks.ReentrantLock();

    private record Pending(String sql, Object[] params) {}

    private final java.util.Map<String, Pending> deferred = new java.util.concurrent.ConcurrentHashMap<>();
    private java.util.concurrent.ScheduledExecutorService flusher;

    /**
     * Schreibt verzögert und fasst zusammen: Bei vielen Updates auf denselben Datensatz (z. B. Quest-Fortschritt pro
     * abgebautem Block) landet nur der LETZTE Stand in der Datenbank – alle paar Sekunden gebündelt statt bei jedem Block.
     *
     * @param key eindeutig pro Datensatz, z. B. "quest:" + uuid + ":" + questId
     */
    public void deferUpdate(String key, String sql, Object... params) {
        if (!isConnected()) return;
        deferred.put(key, new Pending(sql, params));
        if (flusher == null) startFlusher();
    }

    private synchronized void startFlusher() {
        if (flusher != null) return;
        flusher = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "WorldEvolution-DB-Flush");
            t.setDaemon(true);
            return t;
        });
        flusher.scheduleWithFixedDelay(this::flushDeferred, 5, 5, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** Alle verzögerten Updates jetzt schreiben (im aufrufenden Thread, gebündelt in einer Verbindung). */
    public void flushDeferred() {
        if (!isConnected()) return;
        flushLock.lock();
        try {
            flushBatch();
        } finally {
            flushLock.unlock();
        }
    }

    /** Wie {@link #flushDeferred()}, aber im Hintergrund – für Schreibvorgänge, die auf dem neuesten Stand aufbauen müssen. */
    public CompletableFuture<Void> flushAsync() {
        return CompletableFuture.runAsync(this::flushDeferred, executor);
    }

    private void flushBatch() {
        java.util.Map<String, Pending> batch = new java.util.LinkedHashMap<>();
        for (var key : java.util.List.copyOf(deferred.keySet())) {
            Pending p = deferred.remove(key);
            if (p != null) batch.put(key, p);
        }
        if (batch.isEmpty()) return;
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false); // ein Commit für alles statt einer pro Zeile
            for (Pending p : batch.values()) {
                try (PreparedStatement stmt = prepare(con, p.sql(), p.params())) {
                    stmt.executeUpdate();
                } catch (SQLException e) {
                    // Deadlock/Zeitüberschreitung/Verbindung weg: die ganze Sammelbuchung ist hinfällig → komplett wiederholen
                    String state = e.getSQLState();
                    if (e instanceof java.sql.SQLTransientException || state != null && (state.startsWith("40") || state.startsWith("08"))) throw e;
                    logger.warning("Verzögertes Update fehlgeschlagen: " + e.getMessage());
                }
            }
            con.commit();
        } catch (SQLException e) {
            batch.forEach(deferred::putIfAbsent); // nicht verlieren – beim nächsten Durchlauf erneut (neuere Werte gewinnen)
            logger.warning("Verzögerte Updates konnten nicht geschrieben werden, neuer Versuch folgt: " + e.getMessage());
        }
    }

    private PreparedStatement prepare(Connection con, String sql, Object... params) throws SQLException {
        PreparedStatement stmt = con.prepareStatement(sql);
        for (int i = 0; i < params.length; i++) {
            stmt.setObject(i + 1, params[i]);
        }
        return stmt;
    }

    public void shutdown() {
        if (flusher != null) flusher.shutdown();
        try { // verkettete Buchungen zuerst zu Ende bringen
            CompletableFuture.allOf(chains.values().toArray(CompletableFuture[]::new)).get(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            logger.warning("Offene Buchungen beim Beenden: " + e);
        }
        flushDeferred();
        executor.shutdown();
        try {
            // laufende Speichervorgänge (Inseln, Geld …) noch fertig schreiben lassen
            if (!executor.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS)) {
                logger.warning("Nicht alle Datenbank-Aufgaben wurden rechtzeitig fertig.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (dataSource != null) {
            dataSource.close();
        }
    }
}
