package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.PaginatedMenu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.warp.WarpManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** ⭐ Playerwarps: sortiert nach Bewertung – Links besuchen, Rechts bewerten. */
public final class PlayerWarpsMenu extends PaginatedMenu<WarpManager.PlayerWarp> {

    public PlayerWarpsMenu(GameplayPlugin plugin, Player viewer, List<WarpManager.PlayerWarp> warps) {
        super(viewer, "<accent><bold>⭐ ᴘʟᴀʏᴇʀᴡᴀʀᴘꜱ</bold></accent> <dark_gray>┃ <gray>"
                        + warps.size() + " Warps", 6, warps,
                warp -> render(warp),
                (warp, event) -> {
                    Player clicker = (Player) event.getWhoClicked();
                    if (event.isRightClick()) {
                        new RateMenu(plugin, clicker, warp).open();
                    } else {
                        clicker.closeInventory();
                        plugin.warps().visit(clicker, warp);
                    }
                });
    }

    private static ItemStack render(WarpManager.PlayerWarp warp) {
        String ownerName = Bukkit.getOfflinePlayer(warp.owner()).getName();
        return ItemBuilder.of(Material.PLAYER_HEAD)
                .skull(Bukkit.getOfflinePlayer(warp.owner()))
                .name("<accent><bold>" + warp.name() + "</bold></accent>")
                .lore("<primary>✦ <gray>Von <dark_gray>» <white>"
                                + (ownerName != null ? ownerName : "?"),
                      "<primary>✦ <gray>Bewertung <dark_gray>» " + warp.starBar()
                                + " <dark_gray>(" + warp.ratings() + ")",
                      "<primary>✦ <gray>Besuche <dark_gray>» <white>" + warp.visits(), "",
                      "<success>▶ Links <dark_gray>» <gray>Besuchen",
                      "<gold>▶ Rechts <dark_gray>» <gray>Bewerten")
                .glow(warp.avgStars() >= 4.5 && warp.ratings() >= 3).build();
    }

    /** Kleines 1–5-Sterne-GUI. */
    static final class RateMenu extends de.crafterteam.core.gui.Menu {
        private final GameplayPlugin plugin;
        private final WarpManager.PlayerWarp warp;

        RateMenu(GameplayPlugin plugin, Player viewer, WarpManager.PlayerWarp warp) {
            super(viewer, "<gold><bold>⭐ Bewerten</bold></gold> <dark_gray>┃ <gray>" + warp.name(), 3);
            this.plugin = plugin;
            this.warp = warp;
        }

        @Override
        protected void build() {
            border();
            int[] slots = {10, 11, 12, 13, 14};
            for (int stars = 1; stars <= 5; stars++) {
                int finalStars = stars;
                button(slots[stars - 1], ItemBuilder.of(Material.GOLD_NUGGET)
                                .name("<gold><bold>" + "★".repeat(stars) + "</bold></gold>")
                                .amount(stars).build(),
                        e -> {
                            plugin.warps().rate(viewer, warp, finalStars);
                            viewer.closeInventory();
                        });
            }
            closeButton(22);
            fill();
        }
    }
}
