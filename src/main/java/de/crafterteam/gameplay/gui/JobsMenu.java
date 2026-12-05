package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.jobs.JobManager;
import de.crafterteam.gameplay.quests.QuestManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** 💼 Jobs: beitreten/verlassen, Level & Fortschritt. */
public final class JobsMenu extends Menu {

    private static final int[] SLOTS = {11, 12, 13, 14, 15, 22};

    private final GameplayPlugin plugin;

    public JobsMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴊᴏʙꜱ</bold></accent> <dark_gray>┃ <gray>Berufe", 5);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        JobManager jobs = plugin.jobs();

        item(4, ItemBuilder.of(Material.WRITABLE_BOOK)
                .name("<accent><bold>💼 Jobs</bold></accent>")
                .lore("<primary>✦ <gray>Aktiv <dark_gray>» <white>"
                                + jobs.activeCount(viewer.getUniqueId())
                                + " <dark_gray>/ <white>" + jobs.maxActive(viewer),
                      "<gray>Verdiene Geld & XP durch Abbauen,",
                      "<gray>Kämpfen, Angeln und Bauen.",
                      "<gray>Höheres Job-Level = mehr Lohn!").glow(true).build());

        List<JobManager.JobDef> defs = jobs.all().stream().toList();
        for (int i = 0; i < defs.size() && i < SLOTS.length; i++) {
            JobManager.JobDef job = defs.get(i);
            var progress = jobs.progressOf(viewer.getUniqueId(), job.id());
            boolean active = progress.active();

            button(SLOTS[i], ItemBuilder.of(job.icon())
                            .name(job.name() + (active ? " <success>✔ Aktiv" : ""))
                            .lore("<primary>✦ <gray>Level <dark_gray>» <white>" + progress.level(),
                                  "<primary>✦ <gray>XP <dark_gray>» <white>" + progress.xp()
                                            + " <dark_gray>/ <white>" + jobs.xpNeeded(progress.level()),
                                  " " + QuestManager.bar(progress.xp(), jobs.xpNeeded(progress.level())),
                                  "", active ? "<error>▶ Links <dark_gray>» <gray>Verlassen"
                                             : "<success>▶ Links <dark_gray>» <gray>Annehmen",
                                  "<primary>▶ Rechts <dark_gray>» <gray>Verdienst ansehen")
                            .glow(active).build(),
                    e -> {
                        if (e.isRightClick()) {
                            new JobDetailMenu(plugin, viewer, job).open();
                            return;
                        }
                        jobs.toggle(viewer, job);
                        refresh();
                    });
        }

        closeButton(40);
        fill();
    }
}
