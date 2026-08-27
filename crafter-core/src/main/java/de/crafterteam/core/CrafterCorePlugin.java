package de.crafterteam.core;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.command.CoreCommand;
import de.crafterteam.core.config.CoreConfig;
import de.crafterteam.core.database.DatabaseManager;
import de.crafterteam.core.gui.MenuListener;
import de.crafterteam.core.text.Text;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * CrafterCore – Fundament der CrafterSuite.
 * Stellt bereit: GUI-Framework, MariaDB-Layer, MiniMessage-Styling, Brigadier-Basisbefehle.
 */
public final class CrafterCorePlugin extends JavaPlugin {

    private CoreConfig coreConfig;
    private DatabaseManager database;

    @Override
    public void onLoad() {
        // Befehle werden über den Lifecycle registriert (moderne Paper Command API)
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(
                        CoreCommand.create(this),
                        "CrafterSuite Kernbefehl",
                        List.of("craftercore")
                ));
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.coreConfig = CoreConfig.load(getConfig());
        Text.init(coreConfig);

        this.database = new DatabaseManager(getLogger());
        try {
            database.connect(coreConfig);
        } catch (Exception e) {
            getLogger().severe("Keine Verbindung zur MariaDB möglich – bitte config.yml prüfen: " + e.getMessage());
            getLogger().severe("Der Server läuft weiter, aber datenbankgestützte Module bleiben inaktiv.");
        }

        getServer().getPluginManager().registerEvents(new MenuListener(), this);
        CrafterAPI.register(this);

        // Sync-System nur starten, wenn die Datenbank steht – und NIE den Start crashen
        var sync = new de.crafterteam.core.sync.SyncManager(this);
        de.crafterteam.core.api.CrafterAPI.registerSync(sync);
        if (database.isConnected()) {
            try {
                sync.createTables().exceptionally(ex -> null);
                getServer().getPluginManager().registerEvents(sync, this);
            } catch (Exception e) {
                getLogger().warning("Sync-System konnte nicht starten: " + e.getMessage());
            }
        } else {
            getLogger().warning("Sync-System inaktiv (keine Datenbankverbindung).");
        }

        getLogger().info("CrafterCore aktiviert – GUI-Framework & Datenbank-Layer bereit.");
    }

    @Override
    public void onDisable() {
        if (database != null) database.shutdown();
    }

    /** Config neu laden (/ccore reload). */
    public void reload() {
        reloadConfig();
        this.coreConfig = CoreConfig.load(getConfig());
        Text.init(coreConfig);
    }

    public CoreConfig coreConfig() {
        return coreConfig;
    }

    public DatabaseManager database() {
        return database;
    }
}
