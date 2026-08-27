package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.command.TeleportCommands;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** 🌀 Warps: 4 Farmwelt-Warps (RTP) + Admin-Warps + Zugang zu den Playerwarps. */
public final class WarpsMenu extends Menu {

    private final GameplayPlugin plugin;

    public WarpsMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴡᴀʀᴘꜱ</bold></accent> <dark_gray>┃ <gray>Reiseziele", 5);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        boolean unlocked = plugin.plots().byOwner(viewer.getUniqueId()).isPresent()
                || viewer.hasPermission("crafterteam.city.bypass");

        worldWarp(10, Material.GRASS_BLOCK, "<green>🌲 Farmwelt", plugin.wildWorld(), unlocked);
        worldWarp(12, Material.NETHERRACK, "<red>🔥 Nether", plugin.wildNether(), unlocked);
        worldWarp(14, Material.END_STONE, "<light_purple>🐉 End", plugin.wildEnd(), unlocked);
        worldWarp(16, Material.FEATHER, "<aqua>☁ Aether", plugin.aetherWorld(), unlocked);

        // Admin-Warps (per /setwarp)
        int[] slots = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30};
        int index = 0;
        for (var warp : plugin.warps().warps()) {
            if (index >= slots.length) break;
            button(slots[index++], ItemBuilder.of(Material.ENDER_PEARL)
                            .name("<accent><bold>🌀 " + warp.name() + "</bold></accent>")
                            .lore("<gray>Server-Warp", "", "<primary>▶ Klicke").build(),
                    e -> {
                        viewer.closeInventory();
                        var loc = warp.location();
                        if (loc != null) viewer.teleportAsync(loc);
                    });
        }

        // ⭐ Playerwarps
        button(32, ItemBuilder.of(Material.PLAYER_HEAD).skull(viewer)
                        .name("<gold><bold>⭐ Playerwarps</bold></gold>")
                        .lore("<gray>Warps anderer Spieler besuchen",
                              "<gray>und mit Sternen bewerten!",
                              "<gray>Eigenen setzen <dark_gray>» <primary>/pwarp set [Name]", "",
                              "<primary>▶ Klicke").build(),
                e -> {
                    viewer.sendMessage(Text.prefixed("<gray>Lade Playerwarps..."));
                    plugin.warps().playerWarps().thenAccept(list ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                if (viewer.isOnline()) new PlayerWarpsMenu(plugin, viewer, list).open();
                            }));
                });

        closeButton(40);
        fill();
    }

    private void worldWarp(int slot, Material icon, String name, World world, boolean unlocked) {
        button(slot, ItemBuilder.of(unlocked ? icon : Material.IRON_BARS)
                        .name(name + (unlocked ? "" : " <dark_gray>🔒"))
                        .lore("<gray>Zufälliger sicherer Teleport.", "",
                              unlocked ? "<primary>▶ Klicke" : "<error>Erst Citybuild-Grundstück!").build(),
                e -> {
                    if (!unlocked || world == null) return;
                    viewer.closeInventory();
                    TeleportCommands.randomTeleport(plugin, viewer, world, 0);
                });
    }
}
