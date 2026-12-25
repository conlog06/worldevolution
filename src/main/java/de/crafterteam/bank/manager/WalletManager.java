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

    public CompletableFuture<Long> load(UUID uuid) {
        long start = plugin.getConfig().getLong("currency.start-balance", 500);
        return CrafterAPI.database().query(
                        "SELECT balance FROM ct_wallets WHERE uuid = ?",
                        rs -> rs.next() ? rs.getLong(1) : -1L,
                        uuid.toString())
                .thenCompose(balance -> {
                    if (balance >= 0) return CompletableFuture.completedFuture(balance);
                    return CrafterAPI.database()
                            .update("INSERT INTO ct_wallets (uuid, balance) VALUES (?, ?)",
                                    uuid.toString(), start)
                            .thenApply(i -> start);
                })
                .thenApply(balance -> {
                    cache.put(uuid, balance);
                    return balance;
                });
    }

    public void unload(UUID uuid) {
        cache.remove(uuid);
    }

    private void persist(UUID uuid) {
        Long balance = cache.get(uuid);
        if (balance != null) {
            CrafterAPI.database().update(
                    "UPDATE ct_wallets SET balance = ? WHERE uuid = ?",
                    balance, uuid.toString());
        }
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
    public boolean withdraw(UUID uuid, long amount) {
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
    public void deposit(UUID uuid, long amount) {
        if (amount <= 0) return;
        tell(uuid, amount);
        if (cache.computeIfPresent(uuid, (u, balance) -> balance + amount) != null) {
            persist(uuid);
            return;
        }
        // Spieler offline (Auktion, Clan, Admin): direkt in der DB addieren – NIE den Cache mit nur dem Betrag füllen
        CrafterAPI.database().update(
                "INSERT INTO ct_wallets (uuid, balance) VALUES (?, ?) ON DUPLICATE KEY UPDATE balance = balance + VALUES(balance)",
                uuid.toString(), amount);
    }

    /** Guthaben setzen (Admin). */
    public void set(UUID uuid, long amount) {
        long value = Math.max(0, amount);
        if (cache.computeIfPresent(uuid, (u, b) -> value) != null) {
            persist(uuid);
        } else {
            CrafterAPI.database().update(
                    "INSERT INTO ct_wallets (uuid, balance) VALUES (?, ?) ON DUPLICATE KEY UPDATE balance = VALUES(balance)",
                    uuid.toString(), value);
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
