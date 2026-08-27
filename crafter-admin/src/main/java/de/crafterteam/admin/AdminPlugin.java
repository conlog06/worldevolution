package de.crafterteam.admin;

import de.crafterteam.core.api.CrafterAPI;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * CrafterAdmin – Team-Werkzeuge mit MySQL-Aktionslog (ct_admin_log).
 * Alle Befehle: crafterteam.admin.[befehl]
 */
public final class AdminPlugin extends JavaPlugin {

    private de.crafterteam.admin.punish.PunishmentManager punishments;

    @Override
    public void onLoad() {
        this.punishments = new de.crafterteam.admin.punish.PunishmentManager(this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(AdminCommands.invsee(this), "Inventar eines Spielers öffnen", List.of());
            event.registrar().register(AdminCommands.ecsee(this), "Enderchest eines Spielers öffnen", List.of("enderseee", "echest"));
            event.registrar().register(AdminCommands.armorsee(this), "Rüstung eines Spielers ansehen", List.of());
            event.registrar().register(AdminCommands.heal(this), "Spieler heilen", List.of());
            event.registrar().register(AdminCommands.feed(this), "Spieler sättigen", List.of());
            event.registrar().register(AdminCommands.fly(this), "Flugmodus umschalten", List.of());
            event.registrar().register(EcoCommands.eco(this), "Economy verwalten", List.of("economy"));
            event.registrar().register(EcoCommands.gm(this), "Gamemode setzen", List.of("gamemode"));
            event.registrar().register(EcoCommands.broadcast(this), "Server-Broadcast", List.of("bc"));
            event.registrar().register(EcoCommands.clearchat(this), "Chat leeren", List.of("cc"));
            event.registrar().register(de.crafterteam.admin.punish.PunishCommands.ban(this, punishments), "Spieler bannen", List.of());
            event.registrar().register(de.crafterteam.admin.punish.PunishCommands.tempban(this, punishments), "Temporär bannen", List.of());
            event.registrar().register(de.crafterteam.admin.punish.PunishCommands.banip(this, punishments), "IP bannen", List.of());
            event.registrar().register(de.crafterteam.admin.punish.PunishCommands.mute(this, punishments), "Spieler muten", List.of());
            event.registrar().register(de.crafterteam.admin.punish.PunishCommands.unban(this, punishments), "Entbannen", List.of("pardon"));
            event.registrar().register(de.crafterteam.admin.punish.PunishCommands.unbanip(this, punishments), "IP entbannen", List.of());
            event.registrar().register(de.crafterteam.admin.punish.PunishCommands.unmute(this, punishments), "Entmuten", List.of());
            event.registrar().register(de.crafterteam.admin.punish.PunishCommands.alts(this, punishments), "Alt-Accounts", List.of());
            event.registrar().register(de.crafterteam.admin.punish.PunishCommands.punishGui(this, punishments), "Punish-GUI mit Vorlagen", List.of("strafe"));
        });
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        punishments.createTables().exceptionally(ex -> null);
        getServer().getPluginManager().registerEvents(punishments, this);
        getServer().getPluginManager().registerEvents(new OfflineEditListener(), this);
        CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_admin_log (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    admin CHAR(36) NOT NULL,
                    action VARCHAR(16) NOT NULL,
                    target CHAR(36) NOT NULL,
                    ts BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).exceptionally(ex -> {
            getLogger().severe("Admin-Log-Tabelle konnte nicht erstellt werden: " + ex.getMessage());
            return 0;
        });
        getLogger().info("CrafterAdmin aktiviert – alle Aktionen werden in MySQL geloggt.");
    }

    /** Jede Admin-Aktion landet nachvollziehbar in der Datenbank. */
    public void log(Player admin, String action, Player target) {
        CrafterAPI.database().update(
                "INSERT INTO ct_admin_log (admin, action, target, ts) VALUES (?, ?, ?, ?)",
                admin.getUniqueId().toString(), action,
                target.getUniqueId().toString(), System.currentTimeMillis());
    }
}
