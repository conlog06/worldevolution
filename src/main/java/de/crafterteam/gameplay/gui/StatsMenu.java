package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

/** 📊 Statssystem: alle wichtigen Infos über einen Spieler auf einen Blick. */
public final class StatsMenu extends Menu {

    private final GameplayPlugin plugin;
    private final Player target;

    public StatsMenu(GameplayPlugin plugin, Player viewer, Player target) {
        super(viewer, "<accent><bold>ꜱᴛᴀᴛꜱ</bold></accent> <dark_gray>┃ <gray>" + target.getName(), 5);
        this.plugin = plugin;
        this.target = target;
    }

    @Override
    protected void build() {
        border();
        var uuid = target.getUniqueId();
        var islandOpt = plugin.islands().byOwner(uuid);

        item(4, ItemBuilder.of(Material.PLAYER_HEAD).skull(target)
                .name("<accent><bold>📊 " + target.getName() + "</bold></accent>")
                .lore("<gray>Alle Stats auf einen Blick.").glow(true).build());

        long playHours = target.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L / 3600L;
        item(11, stat(Material.CLOCK, "<gold>Spielzeit", playHours + " Stunden"));
        item(12, stat(Material.IRON_SWORD, "<red>Mob-Kills",
                String.valueOf(target.getStatistic(Statistic.MOB_KILLS))));
        item(13, stat(Material.SKELETON_SKULL, "<dark_red>Tode",
                String.valueOf(target.getStatistic(Statistic.DEATHS))));
        item(14, stat(Material.DIAMOND_PICKAXE, "<aqua>Spieler-Kills",
                String.valueOf(target.getStatistic(Statistic.PLAYER_KILLS))));
        item(15, stat(Material.GOLD_INGOT, "<yellow>Bargeld",
                CrafterAPI.economy().map(e -> e.format(e.cachedBalance(uuid))).orElse("–")));

        item(20, stat(Material.GRASS_BLOCK, "<green>Insel-Level (aktiv)",
                islandOpt.map(i -> String.valueOf(i.level())).orElse("–")));
        item(21, stat(Material.HEART_OF_THE_SEA, "<aqua>Themen-Inseln",
                islandOpt.map(i -> i.themes().size() + " / "
                        + plugin.themes().all().size()).orElse("–")));
        item(22, stat(Material.NAME_TAG, "<gold>Battlepass",
                "Level " + plugin.battlepass().levelOf(uuid)
                        + (plugin.battlepass().stateOf(uuid).premium() ? " ★" : "")));
        item(23, stat(Material.FISHING_ROD, "<aqua>Fisch-Sammlung",
                plugin.fishing().collectionOf(uuid).size() + " / 1000"));
        item(24, stat(Material.GOLDEN_APPLE, "<gold>Achievements",
                plugin.achievements().all().stream()
                        .filter(def -> plugin.achievements().has(uuid, def.id())).count()
                        + " / " + plugin.achievements().all().size()));

        long jobLevels = plugin.jobs().all().stream()
                .mapToLong(job -> plugin.jobs().progressOf(uuid, job.id()).level()).sum();
        item(30, stat(Material.IRON_PICKAXE, "<gray>Job-Level gesamt", String.valueOf(jobLevels)));
        item(31, stat(Material.CLOCK, "<yellow>Daily-Streak",
                "Tag " + plugin.rewards().stateOf(uuid).streak()));
        item(32, stat(Material.BRICKS, "<red>Citybuild",
                plugin.plots().byOwner(uuid).isPresent() ? "City vorhanden ✔" : "Keine City"));

        closeButton(40);
        fill();
    }

    private org.bukkit.inventory.ItemStack stat(Material icon, String label, String value) {
        return ItemBuilder.of(icon).name(label)
                .lore("<primary>✦ <dark_gray>» <white>" + value).build();
    }
}
