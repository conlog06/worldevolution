package de.crafterteam.bank;

import de.crafterteam.bank.command.BankCommand;
import de.crafterteam.bank.listener.BankListener;
import de.crafterteam.bank.manager.AccountManager;
import de.crafterteam.bank.manager.WalletManager;
import de.crafterteam.core.api.CrafterAPI;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;

import java.util.List;

/**
 * CrafterBank – Geldbeutel + Mehrkonten-Banksystem.
 * Registriert sich als EconomyProvider im Core:
 * Scoreboard-Coins, LuckyBlock-Geld und Citybuild-Shops laufen automatisch hierüber.
 */
public final class BankPlugin extends de.crafterteam.core.module.Module {

    public BankPlugin(org.bukkit.plugin.java.JavaPlugin plugin) {
        super(plugin, "Bank", "bank.yml", "CrafterBank");
    }

    private WalletManager wallet;
    private AccountManager accounts;

    @Override
    public void onLoad() {
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(BankCommand.bank(this), "Bank-GUI & Kontoverwaltung",
                    List.of("konto"));
            event.registrar().register(BankCommand.pay(this), "Bargeld an Spieler senden",
                    List.of("zahlen"));
        });
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.wallet = new WalletManager(this);
        this.accounts = new AccountManager(this);

        wallet.createTables()
                .thenCompose(v -> accounts.createTables())
                .exceptionally(ex -> {
                    getLogger().severe("Bank-Tabellen konnten nicht erstellt werden: " + ex.getMessage());
                    return null;
                });

        CrafterAPI.registerEconomy(wallet);
        if (getConfig().getBoolean("currency.vault", true)
                && getServer().getPluginManager().getPlugin("Vault") != null) {
            try {
                de.crafterteam.bank.hook.VaultEconomy.register(this);
            } catch (Throwable t) {
                getLogger().warning("Vault-Economy nicht möglich: " + t.getMessage());
            }
        }
        getServer().getPluginManager().registerEvents(new BankListener(this), plugin());

        // Zins-Task
        long interval = 20L * 60 * getConfig().getLong("interest-interval-minutes", 60);
        getServer().getScheduler().runTaskTimerAsynchronously(plugin(),
                () -> accounts.applyInterest(), interval, interval);

        getLogger().info("CrafterBank aktiviert – Economy für die gesamte Suite registriert.");
    }

    public WalletManager wallet() { return wallet; }
    public AccountManager accounts() { return accounts; }

    /** API fürs Social-Modul (Clanbank). */
    public AccountManager bankApi() { return accounts; }
}
