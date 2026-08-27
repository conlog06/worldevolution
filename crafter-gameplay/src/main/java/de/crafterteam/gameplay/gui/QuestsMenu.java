package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.quests.QuestManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** 📜 Daily Quests mit Fortschrittsbalken und Abholen per Klick. */
public final class QuestsMenu extends Menu {

    private static final int[] SLOTS = {20, 22, 24, 29, 31, 33};

    private final GameplayPlugin plugin;

    public QuestsMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ǫᴜᴇꜱᴛꜱ</bold></accent> <dark_gray>┃ <gray>Täglich neu", 6);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        String symbol = CrafterAPI.economy().map(e -> e.symbol()).orElse("⛁");

        item(4, ItemBuilder.of(Material.WRITABLE_BOOK)
                .name("<accent><bold>📜 Daily Quests</bold></accent>")
                .lore("<gray>Jeden Tag neue Aufgaben.",
                      "<gray>Fortschritt zählt automatisch –",
                      "<gray>Belohnung hier abholen!").glow(true).build());

        List<QuestManager.QuestDef> quests = plugin.quests().all();
        for (int i = 0; i < quests.size() && i < SLOTS.length; i++) {
            QuestManager.QuestDef quest = quests.get(i);
            var progress = plugin.quests().progressOf(viewer.getUniqueId(), quest);
            boolean done = progress.value() >= quest.target();
            boolean claimed = progress.claimed();

            button(SLOTS[i], ItemBuilder.of(claimed ? Material.GRAY_DYE : quest.icon())
                            .name(quest.name() + (claimed ? " <dark_gray>✔" : done ? " <success>✔" : ""))
                            .lore("<primary>✦ <gray>Fortschritt <dark_gray>» <white>" + progress.value()
                                            + " <dark_gray>/ <white>" + quest.target(),
                                  " " + QuestManager.bar(progress.value(), quest.target()),
                                  "<primary>✦ <gray>Belohnung <dark_gray>» <white>"
                                            + String.format("%,d", quest.reward()) + " " + symbol, "",
                                  claimed ? "<dark_gray>Bereits abgeholt."
                                          : done ? "<success>▶ Klicke zum Abholen!"
                                                 : "<gray>Noch nicht geschafft.")
                            .glow(done && !claimed).build(),
                    e -> {
                        if (plugin.quests().claim(viewer, quest)) refresh();
                    });
        }

        button(45, ItemBuilder.of(Material.ARROW).name("<primary>◀ Hauptmenü").build(),
                e -> new MainMenu(plugin, viewer).open());
        closeButton(53);
        fill();
    }
}
