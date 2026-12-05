package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.booster.BoosterManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** 🚀 Booster: 3 Typen (BREAK/FLY/XP) × 3 Stufen, Kauf mit ❖ Kristallen. */
public final class BoosterMenu extends Menu {

    private final GameplayPlugin plugin;

    public BoosterMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ʙᴏᴏꜱᴛᴇʀ</bold></accent> <dark_gray>┃ <light_purple>❖ "
                + plugin.boosters().crystalsOf(viewer.getUniqueId()), 5);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        var boosters = plugin.boosters();

        item(4, ItemBuilder.of(Material.AMETHYST_SHARD)
                .name("<accent><bold>🚀 Booster</bold></accent>")
                .lore("<light_purple>❖ <gray>Kristalle <dark_gray>» <white>"
                                + boosters.crystalsOf(viewer.getUniqueId()),
                      "<gray>Quellen: Daily-Rewards, Bosse, Achievements",
                      "<gray>Laufzeit <dark_gray>» <white>30 Min",
                      "<gray>Kosten <dark_gray>» <white>10 / 25 / 50 ❖")
                .glow(true).build());

        row(BoosterManager.Type.BREAK, Material.GOLDEN_PICKAXE,
                "<gold>⛏ Break-Booster", "Eile I-III beim Abbauen", 19);
        row(BoosterManager.Type.FLY, Material.FEATHER,
                "<aqua>✈ Fly-Booster", "I: Insel · II: +City · III: überall", 22);
        row(BoosterManager.Type.XP, Material.EXPERIENCE_BOTTLE,
                "<green>📈 XP-Booster", "1.5x / 2x / 3x Job- & BP-XP", 25);

        closeButton(40);
        fill();
    }

    /** Eine Spalte pro Typ: Stufe I (oben), II (Mitte), III (unten). */
    private void row(BoosterManager.Type type, Material icon, String name, String desc, int midSlot) {
        var boosters = plugin.boosters();
        var activeBooster = boosters.activeOf(viewer.getUniqueId(), type);
        for (int tier = 1; tier <= 3; tier++) {
            int finalTier = tier;
            boolean running = activeBooster != null && activeBooster.tier() == tier;
            long minutesLeft = running
                    ? (activeBooster.until() - System.currentTimeMillis()) / 60_000 + 1 : 0;
            button(midSlot + (tier - 2) * 9, ItemBuilder.of(running ? Material.LIME_CONCRETE : icon)
                            .name(name + " <white>" + "I".repeat(tier))
                            .lore("<gray>" + desc,
                                  "<primary>✦ <gray>Kosten <dark_gray>» <light_purple>❖ "
                                          + boosters.tierPrice(tier),
                                  running ? "<success>● Aktiv <dark_gray>(" + minutesLeft + " Min)" : "",
                                  "", "<primary>▶ Klicke zum Aktivieren")
                            .glow(running).build(),
                    e -> {
                        if (boosters.activate(viewer, type, finalTier)) refresh();
                    });
        }
    }
}
