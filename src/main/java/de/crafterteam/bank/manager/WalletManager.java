package de.crafterteam.bank.manager;

import de.crafterteam.bank.BankPlugin;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.economy.EconomyProvider;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Geldbeutel jedes Spielers ("Cash").
 * Cache ist Autorität für Online-Spieler (Single-Server), DB als Write-Through.
 * Implementiert das Core-EconomyInterface → Scoreboard, LuckyBlocks & Citybuild
 * greifen automatisch hierauf zu.
 */
public final class WalletManager implements EconomyProvider {

    private final BankPlugin plugin;
    private final Map<UUID, Long> cache = new ConcurrentHashMap<>();

    private static volatile java.util.function.BiConsumer<UUID, Long> listener;

    /** Mithören bei allen Buchungen (Wirtschafts-Übersicht) – + rein, − raus */
    public static void listener(java.util.function.BiConsumer<UUID, Long> l) { listener = l; }

    private static void tell(UUID uuid, long delta) {
        var l = listener;
        if (l == null) return;
        try {
            l.accept(uuid, delta);
        } catch (RuntimeException ignored) { /* Statistik darf nie eine Buchung stören */ }
    }

    public WalletManager(BankPlugin plugin) {
        this.plugin = plugin;
    }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_wallets (
                    uuid CHAR(36) PRIMARY KEY,
                    balance BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    /** Einzahlungen, die eintreffen, während der Kontostand noch geladen wird */
    private final Map<UUID, Long> loading = new java.util.HashMap<>();

    private static String chain(UUID uuid) { return "wallet:" + uuid; }

    public CompletableFuture<Long> load(UUID uuid) {
        long start = plugin.getConfig().getLong("currency.start-balance", 500);
        synchronized (this) { loading.putIfAbsent(uuid, 0L); }
        var db = CrafterAPI.database();
        return db.<Long>ordered(chain(uuid), () -> db.query("SELECT balance FROM ct_wallets WHERE uuid = ?",
                        rs -> rs.next() ? rs.getLong(1) : -1L, uuid.toString())
                .thenCompose(balance -> {
                    if (balance >= 0) return CompletableFuture.completedFuture(balance);
                    return db.update("INSERT INTO ct_wallets (uuid, balance) VALUES (?, ?)", uuid.toString(), start).thenApply(i -> start);
                }))
                .thenApply(balance -> {
                    synchronized (this) {
                        Long extra = loading.remove(uuid);
                        long now = balance + (extra == null ? 0 : extra);
                        cache.put(uuid, now);
                        if (now != balance) persist(uuid);
                        return now;
                    }
                })
                .whenComplete((x, ex) -> {
                    if (ex == null) return;
                    Long extra;
                    synchronized (this) { extra = loading.remove(uuid); }
                    if (extra != null && extra > 0) add(uuid, extra);
                });
    }

    public synchronized void unload(UUID uuid) {
        cache.remove(uuid);
    }

    /** Aktuellen Stand schreiben – pro Spieler in fester Reihenfolge */
    private void persist(UUID uuid) {
        Long balance = cache.get(uuid);
        if (balance == null) return;
        var db = CrafterAPI.database();
        db.ordered(chain(uuid), () -> db.update("UPDATE ct_wallets SET balance = ? WHERE uuid = ?", balance, uuid.toString()));
    }

    /** Spieler offline (Auktion, Clan, Admin): direkt in der DB addieren – NIE den Cache mit nur dem Betrag füllen */
    private void add(UUID uuid, long amount) {
        var db = CrafterAPI.database();
        db.ordered(chain(uuid), () -> db.update(
                "INSERT INTO ct_wallets (uuid, balance) VALUES (?, ?) ON DUPLICATE KEY UPDATE balance = balance + VALUES(balance)",
                uuid.toString(), amount));
    }

    /* ── EconomyProvider ──────────────────────────── */

    @Override
    public String symbol() {
        return plugin.getConfig().getString("currency.symbol", "⛁");
    }

    @Override
    public long cachedBalance(UUID uuid) {
        return cache.getOrDefault(uuid, 0L);
    }

    @Override
    public boolean has(UUID uuid, long amount) {
        return cachedBalance(uuid) >= amount;
    }

    @Override
    public synchronized boolean withdraw(UUID uuid, long amount) {
        if (amount <= 0) return false;
        boolean[] ok = {false};
        // atomar: zwei gleichzeitige Käufe können das Guthaben nicht unter 0 drücken
        cache.computeIfPresent(uuid, (u, balance) -> {
            if (balance < amount) return balance;
            ok[0] = true;
            return balance - amount;
        });
        if (ok[0]) {
            persist(uuid);
            tell(uuid, -amount);
        }
        return ok[0];
    }

    @Override
    public synchronized void deposit(UUID uuid, long amount) {
        if (amount <= 0) return;
        tell(uuid, amount);
        if (cache.computeIfPresent(uuid, (u, balance) -> balance + amount) != null) {
            persist(uuid);
            return;
        }
        if (loading.computeIfPresent(uuid, (u, v) -> v + amount) != null) return; // wird gleich mitgeladen
        add(uuid, amount);
    }

    /** Guthaben setzen (Admin). */
    public synchronized void set(UUID uuid, long amount) {
        long value = Math.max(0, amount);
        if (cache.computeIfPresent(uuid, (u, b) -> value) != null) {
            persist(uuid);
        } else {
            var db = CrafterAPI.database();
            db.ordered(chain(uuid), () -> db.update(
                    "INSERT INTO ct_wallets (uuid, balance) VALUES (?, ?) ON DUPLICATE KEY UPDATE balance = VALUES(balance)",
                    uuid.toString(), value));
        }
    }

    public boolean isLoaded(UUID uuid) {
        return cache.containsKey(uuid);
    }

    /** Name der Währung – eigene WorldEvolution-Coins, getrennt von den Lobby-Coins. */
    public String currencyName() {
        return plugin.getConfig().getString("currency.name", "Coins");
    }
}
