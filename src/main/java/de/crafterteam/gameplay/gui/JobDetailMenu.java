package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.PaginatedMenu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.jobs.JobManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** 💼 Job-Details: ALLE Auszahlungen (Geld & XP pro Aktion) transparent einsehbar. */
public final class JobDetailMenu extends PaginatedMenu<JobDetailMenu.Row> {

    public record Row(Material icon, String label, JobManager.Payout payout) {}

    public JobDetailMenu(GameplayPlugin plugin, Player viewer, JobManager.JobDef job) {
        super(viewer, "<accent><bold>💼</bold></accent> <dark_gray>┃ " + job.name()
                        + " <dark_gray>┃ <gray>Verdienst", 6,
                buildRows(job),
                row -> render(plugin, viewer, job, row),
                (row, event) -> { });
    }

    private static List<Row> buildRows(JobManager.JobDef job) {
        List<Row> rows = new ArrayList<>();
        job.breakPay().forEach((material, payout) ->
                rows.add(new Row(material, "Abbauen: " + material.name(), payout)));
        job.killPay().forEach((type, payout) -> {
            Material egg;
            try {
                egg = Material.valueOf(type.name() + "_SPAWN_EGG");
            } catch (IllegalArgumentException ex) {
                egg = Material.BONE;
            }
            rows.add(new Row(egg, "Töten: " + type.name(), payout));
        });
        if (job.fishPay() != null) rows.add(new Row(Material.FISHING_ROD, "Angeln", job.fishPay()));
        if (job.placePay() != null) rows.add(new Row(Material.BRICKS, "Bauen (pro Block)", job.placePay()));
        rows.sort((a, b) -> Long.compare(b.payout().money(), a.payout().money()));
        return rows;
    }

    private static ItemStack render(GameplayPlugin plugin, Player viewer,
                                    JobManager.JobDef job, Row row) {
        var progress = plugin.jobs().progressOf(viewer.getUniqueId(), job.id());
        double bonus = plugin.getConfig().getDouble("jobs.money-per-level-bonus", 0.02);
        long effective = Math.round(row.payout().money() * (1 + progress.level() * bonus));
        return ItemBuilder.of(row.icon())
                .name("<white>" + row.label())
                .lore("<primary>✦ <gray>Geld <dark_gray>» <white>" + row.payout().money()
                                + " ⛁ <success>→ " + effective + " ⛁ <dark_gray>(dein Lv "
                                + progress.level() + ", +"
                                + String.format("%.0f", progress.level() * bonus * 100) + "%)",
                      "<primary>✦ <gray>Job-XP <dark_gray>» <white>" + row.payout().xp())
                .build();
    }
}
