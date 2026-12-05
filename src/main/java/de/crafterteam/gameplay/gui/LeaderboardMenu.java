package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** 🏆 Leaderboards – Daten werden vorab async aus MySQL geladen. */
public final class LeaderboardMenu extends Menu {

    public record Entry(String name, String value) {}

    private final List<Entry> levels;
    private final List<Entry> richest;
    private final List<Entry> streaks;

    public LeaderboardMenu(GameplayPlugin plugin, Player viewer,
                           List<Entry> levels, List<Entry> richest, List<Entry> streaks) {
        super(viewer, "<accent><bold>ᴛᴏᴘ</bold></accent> <dark_gray>┃ <gray>Leaderboards", 4);
        this.levels = levels;
        this.richest = richest;
        this.streaks = streaks;
    }

    @Override
    protected void build() {
        border();
        item(4, ItemBuilder.of(Material.GOLDEN_APPLE)
                .name("<accent><bold>🏆 Leaderboards</bold></accent>")
                .lore("<gray>Die Besten des Servers – live aus der Datenbank.")
                .glow(true).build());

        item(11, board(Material.BEACON, "<accent><bold>Insel-Level</bold></accent>", levels));
        item(13, board(Material.GOLD_INGOT, "<gold><bold>Reichste Spieler</bold></gold>", richest));
        item(15, board(Material.CLOCK, "<aqua><bold>Daily Streaks</bold></aqua>", streaks));

        closeButton(31);
        fill();
    }

    private org.bukkit.inventory.ItemStack board(Material icon, String title, List<Entry> entries) {
        List<String> lore = new ArrayList<>();
        if (entries.isEmpty()) lore.add("<gray>Noch keine Einträge.");
        for (int i = 0; i < entries.size(); i++) {
            String medal = switch (i) {
                case 0 -> "<gold>#1";
                case 1 -> "<white>#2";
                case 2 -> "<color:#cd7f32>#3";
                default -> "<dark_gray>#" + (i + 1);
            };
            lore.add(medal + " <white>" + entries.get(i).name()
                    + " <dark_gray>» <primary>" + entries.get(i).value());
        }
        return ItemBuilder.of(icon).name(title).lore(lore).glow(true).build();
    }
}
