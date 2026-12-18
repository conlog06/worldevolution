package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import de.crafterteam.gameplay.path.PathManager;
import de.crafterteam.gameplay.path.StartPath;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🌍 Skyblock oder Citybuild?
 * Ohne Profil: Startwahl. Mit Profil: beide Welten mit Status – zur Welt springen oder die andere freischalten.
 */
public final class PathMenu extends Menu {

    /** verhindert Doppel-Klicks beim Erstellen */
    private static final Set<UUID> CREATING = ConcurrentHashMap.newKeySet();

    private final GameplayPlugin plugin;
    /** true = Startwahl für ein (weiteres) neues Profil */
    private final boolean choice;

    public PathMenu(GameplayPlugin plugin, Player viewer) {
        this(plugin, viewer, plugin.islands().byOwner(viewer.getUniqueId()).isEmpty());
    }

    /** background() läuft im Menu-Konstruktor – vorher gesetzt, welche Ansicht kommt. */
    private static final ThreadLocal<Boolean> NEXT_CHOICE = ThreadLocal.withInitial(() -> false);

    private static String prepare(boolean choice) {
        NEXT_CHOICE.set(choice);
        return choice ? "<white>" : "<accent><bold>ᴡᴏʀʟᴅ ᴇᴠᴏʟᴜᴛɪᴏɴ</bold></accent> <dark_gray>┃ <gray>Deine Welten";
    }

    private PathMenu(GameplayPlugin plugin, Player viewer, boolean choice) {
        super(viewer, prepare(choice), 6);
        this.plugin = plugin;
        this.choice = choice;
    }

    @Override
    protected String background() {
        return NEXT_CHOICE.get() ? "start" : "menu";
    }

    /** Startwahl für ein zusätzliches Profil (Profil-Verwaltung). */
    public static PathMenu newProfile(GameplayPlugin plugin, Player viewer) {
        return new PathMenu(plugin, viewer, true);
    }

    private String money(long amount) {
        return CrafterAPI.economy().map(e -> e.format(amount)).orElse(String.valueOf(amount));
    }

    @Override
    protected void build() {
        border();
        Optional<Island> islandOpt = plugin.islands().byOwner(viewer.getUniqueId());
        if (choice || islandOpt.isEmpty()) buildChoice();
        else buildStatus(islandOpt.get());
        fill();
    }

    /* ── Startwahl ────────────────────────────────── */

    private void buildChoice() {
        var paths = plugin.paths();
        String[] skyLore = {"<gray>Starte mit <white>einem einzigen Block</white>",
                "<gray>im Nichts – OneBlock ▸ Phasen ▸",
                "<gray>LuckyBlocks ▸ Themen-Inseln ▸ Aether.", "",
                "<primary>✦ <gray>Citybuild später <dark_gray>» <white>" + paths.cityRequiredThemes() + " Themen-Inseln", "",
                "<primary>▶ Klicke zum Starten"};
        String[] cityLore = {"<gray>Starte direkt mit einem <white>eigenen",
                "<white>Grundstück</white> in der Stadt " + (paths.freeStartPlot() ? "<success>(gratis)" : ""),
                "<gray>+ Farmwelten, Shop, Börse & Auktionshaus.", "",
                "<primary>✦ <gray>Skyblock später <dark_gray>» <white>" + paths.progress().milestones().size()
                        + " Stadt-Meilensteine + " + money(paths.skyUnlockCost()), "",
                "<primary>▶ Klicke zum Starten"};
        String[] infoLore = {"<gray>Beide Welten gehören zu deinem Profil.",
                "<gray>Die andere schaltest du später frei –",
                "<gray>dein Fortschritt bleibt erhalten.", "",
                "<gray>Eigene Währung: <white>" + CrafterAPI.economy().map(x -> x.symbol()).orElse("⛁") + " WorldEvolution-Coins"};
        if (themed) {
            // Bild-Menü: die ganze Karte ist klickbar (unsichtbare Items über dem Bild)
            var sky = ItemBuilder.of(Material.PAPER).model(9000).name("<aqua><bold>☁ Skyblock</bold></aqua>").lore(skyLore).build();
            var city = ItemBuilder.of(Material.PAPER).model(9000).name("<gold><bold>🏙 Citybuild</bold></gold>").lore(cityLore).build();
            for (int r = 0; r < 5; r++) {
                for (int c = 0; c < 4; c++) button(r * 9 + c, sky, e -> start(StartPath.SKYBLOCK));
                for (int c = 5; c < 9; c++) button(r * 9 + c, city, e -> start(StartPath.CITY));
            }
            item(49, ItemBuilder.of(Material.COMPASS).name("<accent><bold>Wähle deinen Start</bold></accent>").lore(infoLore).build());
            return;
        }
        button(20, ItemBuilder.of(Material.GRASS_BLOCK).name("<aqua><bold>☁ Skyblock</bold></aqua>").lore(skyLore).glow(true).build(),
                e -> start(StartPath.SKYBLOCK));
        item(22, ItemBuilder.of(Material.COMPASS).name("<accent><bold>Wähle deinen Start</bold></accent>").lore(infoLore).build());
        button(24, ItemBuilder.of(Material.BRICKS).name("<gold><bold>🏙 Citybuild</bold></gold>").lore(cityLore).glow(true).build(),
                e -> start(StartPath.CITY));
    }

    private void start(StartPath path) {
        viewer.closeInventory();
        start(plugin, viewer, path);
    }

    /** Neues Profil mit Startwelt anlegen (Menü, /skyblock, Lobby-Auswahl) – gegen Doppel-Klicks geschützt. */
    public static void start(GameplayPlugin plugin, Player viewer, StartPath path) {
        var islands = plugin.islands();
        if (islands.usedSlots(viewer.getUniqueId()) >= islands.maxProfiles(viewer)) {
            viewer.sendMessage(Text.prefixed("<error>Alle deine Profil-Slots sind belegt."));
            return;
        }
        // erst das aktuelle Profil abschließen, dann ein neues
        var unfinished = plugin.paths().unfinishedProfile(viewer.getUniqueId());
        if (unfinished.isPresent()) {
            viewer.sendMessage(Text.prefixed("<error>Schließe erst <white>" + unfinished.get().name() + "</white> ab! <gray>"
                    + "(beide Welten, Insel-Level " + plugin.paths().completeIslandLevel()
                    + ", Grundstück Stufe " + plugin.paths().completePlotLevel() + ")"));
            return;
        }
        if (!CREATING.add(viewer.getUniqueId())) return;
        viewer.sendMessage(Text.prefixed("<gray>Dein Profil wird erstellt..."));
        islands.create(viewer, path).whenComplete((island, ex) -> {
            CREATING.remove(viewer.getUniqueId());
            if (ex != null) {
                viewer.sendMessage(Text.prefixed("<error>Profil konnte nicht erstellt werden – versuche es gleich nochmal."));
                plugin.getLogger().warning("Profil für " + viewer.getName() + ": " + ex.getMessage());
            }
        });
    }

    /* ── Status beider Welten ─────────────────────── */

    private void buildStatus(Island island) {
        var paths = plugin.paths();
        var plotOpt = plugin.plots().byIsland(island.id());

        // ☁ Skyblock
        if (island.skyUnlocked()) {
            button(20, ItemBuilder.of(Material.GRASS_BLOCK)
                            .name("<aqua><bold>☁ Skyblock</bold></aqua> <success>✔")
                            .lore("<primary>✦ <gray>Phase <dark_gray>» " + plugin.oneBlock().phaseOf(island).name(),
                                  "<primary>✦ <gray>Insel-Level <dark_gray>» <white>" + island.level(), "",
                                  "<primary>▶ Klicke zum Teleportieren").glow(true).build(),
                    e -> {
                        viewer.closeInventory();
                        plugin.islands().teleportHome(viewer, island);
                    });
        } else {
            var progress = paths.progress();
            boolean stepsOk = progress.allDone(island);
            boolean moneyOk = CrafterAPI.economy().map(eco -> eco.has(viewer.getUniqueId(), paths.skyUnlockCost())).orElse(false);
            java.util.List<String> lore = new java.util.ArrayList<>(java.util.List.of(
                    "<gray>Dein eigener OneBlock im Nichts.", "",
                    "<gold>🏙 Stadt-Meilensteine <dark_gray>(<white>" + progress.doneCount(island) + "/"
                            + progress.milestones().size() + "<dark_gray>)"));
            for (var m : progress.milestones()) {
                long v = Math.min(progress.value(island, m.stat()), m.amount());
                lore.add((progress.done(island, m) ? " <success>✔ " : " <error>✖ ") + "<gray>" + m.name()
                        + " <dark_gray>(<white>" + String.format(java.util.Locale.GERMANY, "%,d", v) + "<dark_gray>/<white>"
                        + String.format(java.util.Locale.GERMANY, "%,d", m.amount()) + "<dark_gray>)");
            }
            lore.add(" " + (moneyOk ? "<success>✔ " : "<error>✖ ") + "<gray>Freischaltung <dark_gray>» <white>" + money(paths.skyUnlockCost()));
            lore.add("");
            lore.add(stepsOk && moneyOk ? "<primary>▶ Klicke zum Freischalten" : "<gray>Erfülle alle Meilensteine in der Stadt!");
            button(20, ItemBuilder.of(stepsOk && moneyOk ? Material.GRASS_BLOCK : Material.IRON_BARS)
                            .name("<aqua><bold>☁ Skyblock</bold></aqua> <dark_gray>🔒")
                            .lore(lore.toArray(String[]::new)).glow(stepsOk && moneyOk).build(),
                    e -> {
                        PathManager.SkyCheck result = paths.unlockSkyblock(viewer, island);
                        switch (result) {
                            case OK, ALREADY -> viewer.closeInventory();
                            case NOT_OWNER -> viewer.sendMessage(Text.prefixed("<error>Nur der Profil-Besitzer kann freischalten."));
                            case NO_PLOT -> viewer.sendMessage(Text.prefixed("<error>Du brauchst erst ein Grundstück: <primary>/city"));
                            case MILESTONES -> viewer.sendMessage(Text.prefixed("<error>Erst alle Stadt-Meilensteine schaffen! "
                                    + "<gray>(" + paths.progress().doneCount(island) + "/" + paths.progress().milestones().size() + ")"));
                            case NO_MONEY -> viewer.sendMessage(Text.prefixed("<error>Dir fehlen Coins: <white>" + money(paths.skyUnlockCost())));
                            case NO_ECONOMY -> viewer.sendMessage(Text.prefixed("<error>Economy nicht verfügbar."));
                        }
                    });
        }

        item(22, ItemBuilder.of(Material.PLAYER_HEAD).skull(viewer)
                .name("<accent><bold>" + island.name() + "</bold></accent>")
                .lore("<primary>✦ <gray>Gestartet als <dark_gray>» " + island.startPath().display,
                      "<primary>✦ <gray>Skyblock <dark_gray>» " + (island.skyUnlocked() ? "<success>✔" : "<error>🔒"),
                      "<primary>✦ <gray>Citybuild <dark_gray>» " + (island.cityUnlocked() ? "<success>✔" : "<error>🔒"))
                .build());

        // 🏙 Citybuild
        if (plotOpt.isPresent()) {
            button(24, ItemBuilder.of(Material.BRICKS)
                            .name("<gold><bold>🏙 Citybuild</bold></gold> <success>✔")
                            .lore("<primary>✦ <gray>Grundstück <dark_gray>» <white>"
                                          + plugin.plots().sizeOf(plotOpt.get()) + "x" + plugin.plots().sizeOf(plotOpt.get()), "",
                                  "<primary>▶ Klicke zum Teleportieren",
                                  "<primary>▶ Rechtsklick: Grundstück verwalten").glow(true).build(),
                    e -> {
                        if (e.isRightClick()) {
                            new CityMenu(plugin, viewer).open();
                            return;
                        }
                        viewer.closeInventory();
                        paths.teleportCity(viewer, island);
                    });
        } else {
            boolean can = paths.canClaimCity(island);
            button(24, ItemBuilder.of(can ? Material.BRICKS : Material.IRON_BARS)
                            .name("<gold><bold>🏙 Citybuild</bold></gold>" + (can ? "" : " <dark_gray>🔒"))
                            .lore("<gray>Riesige Grundstücke in der Stadt.", "",
                                  "<primary>✦ <gray>Themen-Inseln <dark_gray>» <white>" + paths.cityRequiredThemes()
                                          + " <dark_gray>(<white>" + island.themes().size() + "</white>) " + (can ? "<success>✔" : "<error>✖"), "",
                                  can ? "<primary>▶ Klicke zum Beanspruchen" : "<gray>Schalte Themen-Inseln frei: <primary>/is").build(),
                    e -> new CityMenu(plugin, viewer).open());
        }
    }
}
