package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.command.TeleportCommands;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * 🌍 Welten – Farmwelten (RTP). Erst ab Citybuild freigeschaltet!
 * Nether- & End-Farmwelt folgen als "Soon".
 */
public final class WorldsMenu extends Menu {

    private final GameplayPlugin plugin;

    public WorldsMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴡᴇʟᴛᴇɴ</bold></accent> <dark_gray>┃ <gray>Farmwelten", 5);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        boolean unlocked = !plugin.getConfig().getBoolean("wild.require-plot", true)
                || plugin.plots().byOwner(viewer.getUniqueId()).isPresent();

        item(4, ItemBuilder.of(Material.COMPASS)
                .name("<accent><bold>Farmwelten</bold></accent>")
                .lore("<gray>Ressourcen farmen ohne deine Inseln",
                      "<gray>oder dein Grundstück zu zerstören.", "",
                      "<primary>✦ <gray>Freischaltung <dark_gray>» <white>Citybuild-Grundstück "
                              + (unlocked ? "<success>✔" : "<error>✖"))
                .glow(unlocked).build());

        button(20, ItemBuilder.of(unlocked ? Material.GRASS_BLOCK : Material.IRON_BARS)
                        .name("<green><bold>🌍 Überwelt</bold></green>" + (unlocked ? "" : " <dark_gray>🔒"))
                        .lore("<gray>Normale Welt mit allen Ressourcen.",
                              "<gray>Zufalls-Teleport im " + plugin.getConfig().getInt("wild.rtp-radius", 5000)
                                      + "er-Radius.", "",
                              unlocked ? "<primary>▶ Klicke für /rtp"
                                       : "<error>Beanspruche erst ein Citybuild-Grundstück!").build(),
                e -> {
                    if (!unlocked) {
                        viewer.sendMessage(Text.prefixed(
                                "<error>Die Farmwelt öffnet erst mit deinem Citybuild-Grundstück. <gray>(/city)"));
                        return;
                    }
                    viewer.closeInventory();
                    viewer.sendMessage(Text.prefixed("<gray>Suche einen sicheren Ort..."));
                    TeleportCommands.randomTeleport(plugin, viewer, plugin.wildWorld(), 0);
                });

        button(22, ItemBuilder.of(unlocked ? Material.NETHERRACK : Material.IRON_BARS)
                        .name("<red><bold>🔥 Nether-Farmwelt</bold></red>" + (unlocked ? "" : " <dark_gray>🔒"))
                        .lore("<gray>Ancient Debris, Quarz & mehr –",
                              "<gray>sicherer Teleport unterm Netherdach.", "",
                              unlocked ? "<primary>▶ Klicke" : "<error>Erst Citybuild-Grundstück!").build(),
                e -> {
                    if (!unlocked) return;
                    viewer.closeInventory();
                    viewer.sendMessage(Text.prefixed("<gray>Suche einen sicheren Ort im Nether..."));
                    TeleportCommands.randomTeleport(plugin, viewer, plugin.wildNether(), 0);
                });

        button(24, ItemBuilder.of(unlocked ? Material.END_STONE : Material.IRON_BARS)
                        .name("<light_purple><bold>🐉 End-Farmwelt</bold></light_purple>" + (unlocked ? "" : " <dark_gray>🔒"))
                        .lore("<gray>Shulker, Chorus & Elytra-Jagd.", "",
                              unlocked ? "<primary>▶ Klicke" : "<error>Erst Citybuild-Grundstück!").build(),
                e -> {
                    if (!unlocked) return;
                    viewer.closeInventory();
                    viewer.sendMessage(Text.prefixed("<gray>Suche einen sicheren Ort im End..."));
                    TeleportCommands.randomTeleport(plugin, viewer, plugin.wildEnd(), 0);
                });

        button(36, ItemBuilder.of(Material.ARROW).name("<primary>◀ Hauptmenü").build(),
                e -> new MainMenu(plugin, viewer).open());
        // ☁ Aether (schwebende Inseln)
        button(31, ItemBuilder.of(unlocked ? Material.FEATHER : Material.IRON_BARS)
                        .name("<aqua><bold>☁ Aether</bold></aqua>" + (unlocked ? "" : " <dark_gray>🔒"))
                        .lore("<gray>Schwebende Inseln voller Erze,",
                              "<gray>Kisten und LuckyBlocks.", "",
                              unlocked ? "<primary>▶ Klicke" : "<error>Erst Citybuild-Grundstück!").build(),
                e -> {
                    if (!unlocked) return;
                    viewer.closeInventory();
                    viewer.sendMessage(Text.prefixed("<gray>Fliege in den Aether..."));
                    TeleportCommands.randomTeleport(plugin, viewer, plugin.aetherWorld(), 0);
                });

        closeButton(40);
        fill();
    }
}
