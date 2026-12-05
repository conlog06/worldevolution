package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import de.crafterteam.gameplay.island.ThemeIslands;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** 🏝 Inseln – Themen-Inseln freischalten & bereisen. */
public final class IslandsMenu extends Menu {

    private static final int[] SLOTS = {10, 12, 14, 16, 19, 21, 23, 25, 28, 30, 32, 34};

    private final GameplayPlugin plugin;

    public IslandsMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ɪɴꜱᴇʟɴ</bold></accent> <dark_gray>┃ <gray>Deine Inselwelt", 6);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        var islandOpt = plugin.islands().byOwner(viewer.getUniqueId());
        if (islandOpt.isEmpty()) {
            item(22, ItemBuilder.of(Material.BARRIER)
                    .name("<error>Keine Insel")
                    .lore("<gray>Erstelle zuerst deine Insel mit <primary>/is").build());
            closeButton(49);
            fill();
            return;
        }
        Island island = islandOpt.get();
        String symbol = CrafterAPI.economy().map(e -> e.symbol()).orElse("⛁");

        item(4, ItemBuilder.of(Material.HEART_OF_THE_SEA)
                .name("<accent><bold>Inselwelt</bold></accent>")
                .lore("<primary>✦ <gray>Freigeschaltet <dark_gray>» <white>"
                                + island.themes().size() + " <dark_gray>/ <white>" + plugin.themes().all().size(),
                      "<gray>Jede Insel gehört DIR – frei bebaubar",
                      "<gray>und mit Brücken verbindbar.")
                .glow(true).build());

        List<ThemeIslands.Theme> all = plugin.themes().all();
        for (int i = 0; i < all.size() && i < SLOTS.length; i++) {
            ThemeIslands.Theme theme = all.get(i);
            boolean unlocked = island.themes().contains(theme.id());
            boolean phaseOk = island.phase() >= theme.phase();

            if (unlocked) {
                button(SLOTS[i], ItemBuilder.of(theme.icon())
                                .name(theme.name() + " <success>✔")
                                .lore("<gray>Freigeschaltet!", "",
                                      "<primary>▶ Klicke zum Teleportieren")
                                .glow(true).build(),
                        e -> {
                            viewer.closeInventory();
                            plugin.themes().teleport(viewer, island, theme);
                        });
            } else {
                button(SLOTS[i], ItemBuilder.of(phaseOk ? theme.icon() : Material.GRAY_DYE)
                                .name(theme.name() + " <dark_gray>🔒")
                                .lore("<primary>✦ <gray>Kosten <dark_gray>» <white>"
                                              + String.format("%,d", theme.cost()) + " " + symbol,
                                      "<primary>✦ <gray>Benötigt <dark_gray>» <white>Phase " + (theme.phase() + 1)
                                              + (phaseOk ? " <success>✔" : " <error>✖"), "",
                                      phaseOk ? "<primary>▶ Klicke zum Freischalten"
                                              : "<error>Erst mehr OneBlock-Fortschritt!").build(),
                        e -> {
                            switch (plugin.themes().unlock(viewer, island, theme)) {
                                case OK -> refresh();
                                case NO_MONEY -> viewer.sendMessage(Text.prefixed(
                                        "<error>Nicht genug Coins im Geldbeutel."));
                                case PHASE_LOCKED -> viewer.sendMessage(Text.prefixed(
                                        "<error>Du brauchst erst Phase " + (theme.phase() + 1) + "."));
                                case NO_ECONOMY -> viewer.sendMessage(Text.prefixed(
                                        "<error>Economy nicht verfügbar (CrafterBank installieren)."));
                                default -> { }
                            }
                        });
            }
        }

        button(45, ItemBuilder.of(Material.ARROW).name("<primary>◀ Hauptmenü").build(),
                e -> new MainMenu(plugin, viewer).open());
        closeButton(53);
        fill();
    }
}
