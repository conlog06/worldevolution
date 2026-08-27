package de.crafterteam.admin.punish;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/** 🔨 Punish-GUI: Vorlagen aus der Config anklicken + Historie einsehen. */
public final class PunishMenu extends Menu {

    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};

    private final JavaPlugin plugin;
    private final PunishmentManager manager;
    private final UUID targetUuid;
    private final String targetName;

    public PunishMenu(JavaPlugin plugin, PunishmentManager manager, Player admin,
                      UUID targetUuid, String targetName) {
        super(admin, "<accent><bold>🔨 ᴘᴜɴɪꜱʜ</bold></accent> <dark_gray>┃ <gray>" + targetName, 5);
        this.plugin = plugin;
        this.manager = manager;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
    }

    @Override
    protected void build() {
        border();
        item(4, ItemBuilder.of(Material.PLAYER_HEAD)
                .skull(org.bukkit.Bukkit.getOfflinePlayer(targetUuid))
                .name("<accent><bold>🔨 " + targetName + "</bold></accent>")
                .lore("<gray>Wähle eine Vorlage – die Strafe",
                      "<gray>wird sofort verhängt.").glow(true).build());

        ConfigurationSection templates = plugin.getConfig().getConfigurationSection("templates");
        if (templates != null) {
            int index = 0;
            for (String key : templates.getKeys(false)) {
                if (index >= SLOTS.length) break;
                ConfigurationSection template = templates.getConfigurationSection(key);
                if (template == null) continue;
                String type = template.getString("type", "BAN");
                String duration = template.getString("dauer", "perma");
                String reason = template.getString("grund", key);
                button(SLOTS[index++], ItemBuilder.of(Material.valueOf(
                                template.getString("icon", "PAPER")))
                                .name(template.getString("name", key))
                                .lore("<primary>✦ <gray>Typ <dark_gray>» <white>" + type,
                                      "<primary>✦ <gray>Dauer <dark_gray>» <white>" + duration,
                                      "<primary>✦ <gray>Grund <dark_gray>» <white>" + reason, "",
                                      "<error>▶ Klicke zum Verhängen").build(),
                        e -> {
                            viewer.closeInventory();
                            manager.punish(viewer.getName(), targetUuid, null,
                                    type.equals("BAN") && !duration.equalsIgnoreCase("perma")
                                            ? "TEMPBAN" : type,
                                    reason, PunishmentManager.parseDuration(duration));
                            viewer.sendMessage(Text.prefixed("<success>Vorlage angewendet: <white>"
                                    + reason));
                        });
            }
        }

        // 📜 Historie
        button(31, ItemBuilder.of(Material.WRITTEN_BOOK)
                        .name("<accent><bold>📜 Historie</bold></accent>")
                        .lore("<gray>Alle Strafen dieses Spielers.", "", "<primary>▶ Klicke").build(),
                e -> {
                    viewer.closeInventory();
                    manager.history(targetUuid).thenAccept(list ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                viewer.sendMessage(Text.prefixed("<gray>Historie von <white>"
                                        + targetName + "</white> <dark_gray>(" + list.size() + "):"));
                                if (list.isEmpty()) {
                                    viewer.sendMessage(Text.mm("  <dark_gray>Keine Einträge."));
                                }
                                for (var punishment : list) {
                                    viewer.sendMessage(Text.mm("  <dark_gray>"
                                            + PunishmentManager.formatTime(punishment.created())
                                            + (punishment.active() && !punishment.expired()
                                                    ? " <red>" : " <gray>")
                                            + punishment.type() + " <dark_gray>┃ <white>"
                                            + punishment.reason() + " <dark_gray>(von "
                                            + punishment.admin() + ")"));
                                }
                            }));
                });

        // ♻ Entbannen/Entmuten
        button(33, ItemBuilder.of(Material.LIME_DYE)
                        .name("<success><bold>♻ Begnadigen</bold></success>")
                        .lore("<gray>Hebt aktive Banns & Mutes auf.", "", "<primary>▶ Klicke").build(),
                e -> {
                    manager.pardon(targetUuid, "BAN");
                    manager.pardon(targetUuid, "MUTE");
                    viewer.sendMessage(Text.prefixed("<success>Alle Strafen von <white>"
                            + targetName + "</white> aufgehoben."));
                    viewer.closeInventory();
                });

        closeButton(40);
        fill();
    }
}
