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
        Long balance = cache.get(uuid);
        if (balance == null || balance < amount) return false;
        cache.put(uuid, balance - amount);
        persist(uuid);
        return true;
    }

    @Override
    public void deposit(UUID uuid, long amount) {
        if (amount <= 0) return;
        cache.merge(uuid, amount, Long::sum);
        persist(uuid);
    }
}
