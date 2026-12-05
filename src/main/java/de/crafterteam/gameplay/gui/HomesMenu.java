package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.homes.HomeManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** 🏠 Homes: Klick = Teleport, Rechtsklick = Löschen. */
public final class HomesMenu extends Menu {

    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16};

    private final GameplayPlugin plugin;

    public HomesMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ʜᴏᴍᴇꜱ</bold></accent> <dark_gray>┃ <gray>"
                + plugin.homes().homesOf(viewer.getUniqueId()).size() + " / "
                + plugin.homes().maxHomes(viewer), 4);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        var manager = plugin.homes();
        List<HomeManager.Home> list = manager.homesOf(viewer.getUniqueId())
                .values().stream()
                .sorted((a, b) -> a.name().compareToIgnoreCase(b.name())).toList();
        int max = manager.maxHomes(viewer);

        item(4, ItemBuilder.of(Material.RED_BED)
                .name("<accent><bold>🏠 Deine Homes</bold></accent>")
                .lore("<gray>Setzen <dark_gray>» <primary>/sethome [Name]",
                      "<gray>Premium hat <white>6</white> statt <white>3</white> Homes!")
                .glow(true).build());

        for (int slot = 0; slot < SLOTS.length; slot++) {
            if (slot < list.size()) {
                HomeManager.Home home = list.get(slot);
                Material icon = switch (home.world()) {
                    case "crafter_islands" -> Material.GRASS_BLOCK;
                    case "crafter_city" -> Material.BRICKS;
                    case "crafter_nether" -> Material.NETHERRACK;
                    case "crafter_end" -> Material.END_STONE;
                    case "crafter_aether" -> Material.FEATHER;
                    default -> Material.OAK_DOOR;
                };
                button(SLOTS[slot], ItemBuilder.of(icon)
                                .name("<accent><bold>" + home.name() + "</bold></accent>")
                                .lore("<primary>✦ <gray>Welt <dark_gray>» <white>" + home.world(),
                                      "<primary>✦ <gray>Position <dark_gray>» <white>"
                                              + (int) home.x() + " / " + (int) home.y()
                                              + " / " + (int) home.z(), "",
                                      "<success>▶ Links <dark_gray>» <gray>Teleport",
                                      "<error>▶ Rechts <dark_gray>» <gray>Löschen").build(),
                        e -> {
                            if (e.isRightClick()) {
                                manager.delete(viewer, home.name());
                                refresh();
                            } else {
                                viewer.closeInventory();
                                manager.teleport(viewer, home);
                            }
                        });
            } else if (slot < max) {
                item(SLOTS[slot], ItemBuilder.of(Material.LIME_DYE)
                        .name("<success>Freier Home-Slot")
                        .lore("<gray>Setzen <dark_gray>» <primary>/sethome [Name]").build());
            } else {
                item(SLOTS[slot], ItemBuilder.of(Material.IRON_BARS)
                        .name("<error>Gesperrt <dark_gray>🔒")
                        .lore("<gray>Premium schaltet <white>6</white> Homes frei!").build());
            }
        }

        closeButton(31);
        fill();
    }
}
