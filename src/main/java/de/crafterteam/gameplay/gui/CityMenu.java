package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.city.Plot;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Optional;

/** 🏙 Citybuild – Grundstück beanspruchen & verwalten. */
public final class CityMenu extends Menu {

    private final GameplayPlugin plugin;

    public CityMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴄɪᴛʏʙᴜɪʟᴅ</bold></accent> <dark_gray>┃ <gray>Deine Stadt", 5);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        var plots = plugin.plots();
        Optional<Plot> plotOpt = plots.byOwner(viewer.getUniqueId());
        String symbol = CrafterAPI.economy().map(e -> e.symbol()).orElse("⛁");

        if (plotOpt.isEmpty()) {
            var islandOpt = plugin.islands().byOwner(viewer.getUniqueId());
            int themes = islandOpt.map(i -> i.themes().size()).orElse(0);
            boolean unlocked = islandOpt.map(i -> plugin.paths().canClaimCity(i)).orElse(false);
            boolean cityStart = islandOpt.map(i -> i.startPath() == de.crafterteam.gameplay.path.StartPath.CITY).orElse(false);
            boolean gratis = cityStart && plugin.paths().freeStartPlot();
            int required = plugin.paths().cityRequiredThemes();

            button(22, ItemBuilder.of(unlocked ? Material.BRICKS : Material.IRON_BARS)
                            .name("<accent><bold>Grundstück beanspruchen</bold></accent>")
                            .lore("<gray>Dein riesiges Grundstück in der",
                                  "<gray>gemeinsamen Stadtwelt <dark_gray>(100x100 ▸ 300x300)", "",
                                  cityStart ? "<primary>✦ <gray>Citybuild <dark_gray>» <success>✔ Startwelt"
                                            : "<primary>✦ <gray>Benötigt <dark_gray>» <white>" + required
                                                    + " Themen-Inseln <dark_gray>(<white>" + themes + "</white>) "
                                                    + (unlocked ? "<success>✔" : "<error>✖"),
                                  "<primary>✦ <gray>Kosten <dark_gray>» <white>"
                                          + (gratis ? "<success>Gratis" : String.format("%,d", plots.claimCost()) + " " + symbol), "",
                                  islandOpt.isEmpty() ? "<error>Wähle erst deinen Start (/skyblock oder /citybuild)"
                                          : unlocked ? "<primary>▶ Klicke zum Beanspruchen"
                                          : "<error>Baue erst deine Inselwelt aus!")
                            .glow(unlocked).build(),
                    e -> {
                        if (islandOpt.isEmpty()) {
                            new PathMenu(plugin, viewer).open();
                            return;
                        }
                        switch (plots.claim(viewer, true)) {
                            case OK -> viewer.closeInventory();
                            case PROGRESSION_LOCKED -> viewer.sendMessage(Text.prefixed(
                                    "<error>Du brauchst erst " + required
                                            + " Themen-Inseln <gray>(/menu ▸ Inseln)"));
                            case NO_MONEY -> viewer.sendMessage(Text.prefixed(
                                    "<error>Nicht genug " + CrafterAPI.economy().map(x -> x.symbol()).orElse("Coins") + " im Geldbeutel."));
                            case NO_ECONOMY -> viewer.sendMessage(Text.prefixed(
                                    "<error>Economy nicht verfügbar."));
                            default -> { }
                        }
                    });
        } else {
            Plot plot = plotOpt.get();
            int size = plots.sizeOf(plot);

            item(4, ItemBuilder.of(Material.FILLED_MAP)
                    .name("<accent><bold>Dein Grundstück</bold></accent>")
                    .lore("<primary>✦ <gray>Größe <dark_gray>» <white>" + size + "x" + size,
                          "<primary>✦ <gray>Vertraute Spieler <dark_gray>» <white>" + plot.trusted().size(),
                          "<primary>✦ <gray>Position <dark_gray>» <white>"
                                  + plot.centerX(plots.cellSize(), plots.roadWidth()) + " / "
                                  + plot.centerZ(plots.cellSize(), plots.roadWidth()))
                    .glow(true).build());

            button(20, ItemBuilder.of(Material.ENDER_PEARL)
                            .name("<accent><bold>Zum Grundstück</bold></accent>")
                            .lore("", "<primary>▶ Klicke zum Teleportieren").build(),
                    e -> {
                        viewer.closeInventory();
                        plots.teleportHome(viewer, plot);
                        viewer.sendMessage(Text.prefixed("<gray>Willkommen in deiner Stadt!"));
                    });

            plots.upgradeCost(plot).ifPresentOrElse(cost -> {
                int nextSize = plots.sizes().get(plot.sizeIndex() + 1);
                button(22, ItemBuilder.of(Material.ANVIL)
                                .name("<accent><bold>Grundstück vergrößern</bold></accent>")
                                .lore("<gray>Neue Größe <dark_gray>» <white>" + nextSize + "x" + nextSize,
                                      "<gray>Kosten <dark_gray>» <white>" + String.format("%,d", cost) + " " + symbol,
                                      "", "<primary>▶ Klicke zum Upgraden").build(),
                        e -> {
                            switch (plots.upgrade(viewer, plot)) {
                                case OK -> {
                                    viewer.sendMessage(Text.prefixed("<success>Grundstück vergrößert auf <white>"
                                            + plots.sizeOf(plot) + "x" + plots.sizeOf(plot) + "</white>!"));
                                    refresh();
                                }
                                case NO_MONEY -> viewer.sendMessage(Text.prefixed(
                                        "<error>Nicht genug Coins im Geldbeutel."));
                                case MAX -> { }
                            }
                        });
            }, () -> item(22, ItemBuilder.of(Material.NETHER_STAR)
                    .name("<accent><bold>Maximale Größe</bold></accent>")
                    .lore("<gray>Dein Grundstück ist voll ausgebaut!").glow(true).build()));

            item(24, ItemBuilder.of(Material.PLAYER_HEAD)
                    .name("<accent><bold>Baurechte</bold></accent> <dark_gray>(Trust)")
                    .lore("<gray>Vertrauen <dark_gray>» <primary>/city trust [Spieler]",
                          "<gray>Entziehen <dark_gray>» <primary>/city untrust [Spieler]",
                          "<gray>Besuchen <dark_gray>» <primary>/city visit [Spieler]", "",
                          "<gray>Besucher können sich frei bewegen,",
                          "<gray>aber nur Vertraute dürfen bauen.").build());
        }

        closeButton(40);
        fill();
    }
}
