package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Optional;

/**
 * /is – zentrales Insel-Menü.
 */
public final class IslandMenu extends Menu {

    private final GameplayPlugin plugin;

    public IslandMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴄʀᴀꜰᴛᴇʀᴡᴏʀʟᴅ</bold></accent> <dark_gray>┃ <gray>Insel", 5);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        Optional<Island> islandOpt = plugin.islands().byOwner(viewer.getUniqueId());

        if (islandOpt.isEmpty()) {
            button(22, ItemBuilder.of(Material.GRASS_BLOCK)
                            .name("<success><bold>Insel erstellen</bold></success>")
                            .lore("<gray>Starte deine Reise mit <primary>einem Block</primary>.",
                                  "<gray>OneBlock ▸ Skyblock ▸ LuckyBlock ▸ Stadt", "",
                                  "<primary>▶ Klicke zum Starten")
                            .glow(true).build(),
                    e -> {
                        viewer.closeInventory();
                        viewer.sendMessage(Text.prefixed("<gray>Deine Insel wird erstellt..."));
                        plugin.islands().create(viewer);
                    });
        } else {
            Island island = islandOpt.get();
            var phase = plugin.oneBlock().phaseOf(island);

            button(11, ItemBuilder.of(Material.ENDER_PEARL)
                            .name("<accent><bold>Insel-Home</bold></accent>")
                            .lore("<gray>Teleportiere dich zu deinem OneBlock.", "",
                                  "<primary>▶ Klicke zum Teleportieren").build(),
                    e -> {
                        viewer.closeInventory();
                        plugin.islands().teleportHome(viewer, island);
                        viewer.sendMessage(Text.prefixed("<gray>Willkommen zuhause!"));
                    });

            item(13, ItemBuilder.of(Material.BEACON)
                    .name("<accent><bold>Fortschritt</bold></accent>")
                    .lore("<primary>✦ <gray>Phase <dark_gray>» " + phase.name(),
                          "<primary>✦ <gray>Blöcke <dark_gray>» <white>" + island.broken()
                                  + " <dark_gray>/ <white>" + phase.blocksRequired(),
                          "<primary>✦ <gray>Insel-Level <dark_gray>» <white>" + island.level(), "",
                          "<gray>Phasen gesamt: <white>" + plugin.oneBlock().phaseCount())
                    .glow(true).build());

            button(21, ItemBuilder.of(Material.HEART_OF_THE_SEA)
                            .name("<accent><bold>Themen-Inseln</bold></accent>")
                            .lore("<gray>Freigeschaltet <dark_gray>» <white>" + island.themes().size() + " <dark_gray>/ <white>8",
                                  "<gray>Wald, Wüste, Vulkan, Eis, Dschungel,",
                                  "<gray>Mine, Nether & End", "",
                                  "<primary>▶ Klicke zum Öffnen").glow(!island.themes().isEmpty()).build(),
                    e -> new IslandsMenu(plugin, viewer).open());

            button(23, ItemBuilder.of(Material.OAK_DOOR)
                            .name("<accent><bold>Stadt</bold></accent> <dark_gray>(Citybuild)")
                            .lore("<gray>Die gemeinsame Stadt mit Grundstücken,",
                                  "<gray>Shops & Spieler-Vierteln.", "",
                                  "<error>✖ <gray>Wird im nächsten Update freigeschaltet").build(),
                    e -> viewer.sendMessage(Text.prefixed(
                            "<gray>Die <primary>Stadt</primary> öffnet mit dem Citybuild-Update!")));
        }

        closeButton(31);
        fill();
    }
}
