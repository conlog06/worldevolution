package de.crafterteam.core.api;

import de.crafterteam.core.CrafterCorePlugin;
import de.crafterteam.core.config.CoreConfig;
import de.crafterteam.core.database.DatabaseManager;
import de.crafterteam.core.economy.EconomyProvider;
import de.crafterteam.core.economy.RankProvider;

import java.util.Optional;

/**
 * Zentrale API der Suite.
 * Andere Module (crafter-bank, crafter-ranks, ...) greifen NUR hierüber auf den Core zu:
 *
 *   DatabaseManager db = CrafterAPI.database();
 *   db.update("CREATE TABLE IF NOT EXISTS bank_accounts (...)");
 */
public final class CrafterAPI {

    private static de.crafterteam.core.sync.SyncManager sync;
    public static void registerSync(de.crafterteam.core.sync.SyncManager manager) { sync = manager; }
    public static de.crafterteam.core.sync.SyncManager sync() { return sync; }

    private static CrafterCorePlugin core;
    private static EconomyProvider economy;
    private static RankProvider ranks;

    private CrafterAPI() {}

    public static void register(CrafterCorePlugin plugin) {
        core = plugin;
    }

    public static CrafterCorePlugin core() {
        if (core == null) throw new IllegalStateException("CrafterCore ist noch nicht geladen!");
        return core;
    }

    public static DatabaseManager database() {
        return core().database();
    }

    public static CoreConfig config() {
        return core().coreConfig();
    }

    /** Vom Bank-Modul aufgerufen. */
    public static void registerEconomy(EconomyProvider provider) {
        economy = provider;
    }

    /** Leer, solange das Bank-Modul nicht installiert ist. */
    public static Optional<EconomyProvider> economy() {
        return Optional.ofNullable(economy);
    }

    /** Vom Ranks-Modul aufgerufen. */
    public static void registerRanks(RankProvider provider) {
        ranks = provider;
    }

    /** Leer, solange das Ranks-Modul nicht installiert ist. */
    public static Optional<RankProvider> ranks() {
        return Optional.ofNullable(ranks);
    }
}
