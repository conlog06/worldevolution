package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 🏰 Stadtführer ({@code /stadt}): Stadt-Warps der Spawn-Stadt mit Bildern + alle Stadt-Funktionen.
 * TempestCity wird beim ersten Start automatisch eingerichtet: Stadt-Warps (auch per {@code /warp}) und
 * Menü-NPCs (Skyblock, Citybuild, Shop, Börse …) auf dem Palast-Vorplatz.
 */
public final class CityGuide implements Feature {

    record CityWarp(String name, Material icon, double x, double y, double z, float yaw, String desc) {}

    /** TempestCity – aus der Map berechnet */
    private static final List<CityWarp> TEMPEST = List.of(
            new CityWarp("Spawn", Material.BEACON, 0.5, 71, -690.5, 180, "Palast-Vorplatz – hier startet alles"),
            new CityWarp("Palast", Material.GOLD_BLOCK, 0.5, 71, -719.5, 180, "Rimurus Palast"),
            new CityWarp("Palastgarten", Material.FLOWERING_AZALEA, 0.5, 71, -1000.5, 180, "Gärten & Wasserkanäle"),
            new CityWarp("Marktplatz", Material.BARREL, 0.5, 71, 18.5, 180, "Brunnen & 72 Marktstände"),
            new CityWarp("Kolosseum", Material.NETHERITE_SWORD, 248.5, 71, 22.5, 0, "Duelle & Monster-Wellen"),
            new CityWarp("Felder", Material.WHEAT, 600.5, 71, 250.5, 0, "Äcker zum Mieten"),
            new CityWarp("Westwald", Material.DARK_OAK_SAPLING, -799.5, 71, -1149.5, 0, "Waldstücke im Nordwesten"),
            new CityWarp("Westtor", Material.OAK_FENCE_GATE, -949.5, 71, 0.5, -90, "Brücke über den Westfluss"),
            new CityWarp("Osttor", Material.SPRUCE_FENCE_GATE, 1100.5, 71, 0.5, 90, "Brücke & Ostwald"),
            new CityWarp("Suedtor", Material.BIRCH_FENCE_GATE, 0.5, 71, 999.5, 180, "Südlicher Stadtrand"));

    /** Menü-NPCs auf dem Vorplatz: links / rechts vom Spawn */
    private static final String[][] NPCS_LEFT = {{"SKYBLOCK", "<aqua><bold>☁ Skyblock"}, {"CITYBUILD", "<gold><bold>🏙 Citybuild"},
            {"START", "<green>Profil & Start"}, {"STADT", "<light_purple>Stadtführer"}, {"MIETE", "<yellow>Mietflächen"},
            {"ARENA", "<red>Kolosseum"}, {"CLAN", "<gold>Clans"}, {"MENU", "<white>Hauptmenü"}};
    private static final String[][] NPCS_RIGHT = {{"SHOP", "<yellow>Shop"}, {"AH", "<gold>Auktionshaus"}, {"BANK", "<gold>Bank"},
            {"BOERSE", "<gold>Börse"}, {"SCHMIEDE", "<aqua>Aether-Schmiede"}, {"PETS", "<light_purple>Haustiere"},
            {"EVENTSHOP", "<red>Event-Shop"}, {"WAHL", "<gold>Rathaus"}, {"AUFTRAEGE", "<gold>Auftragsbrett"}};

    private final GameplayPlugin plugin;
    private final Features features;

    public CityGuide(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private Hub hub() {
        Hub h = features.get(Hub.class);
        return h != null && h.active() ? h : null;
    }

    private boolean isTempest(World w) {
        return w != null && w.getName().toLowerCase(Locale.ROOT).contains("tempest");
    }

    private List<CityWarp> warps() {
        Hub h = hub();
        if (h == null) return List.of();
        List<CityWarp> list = new ArrayList<>();
        for (String line : plugin.getConfig().getStringList("hub.warps")) {
            String[] p = line.split(";");
            try {
                Material m = Material.matchMaterial(p[1]);
                list.add(new CityWarp(p[0], m == null ? Material.ENDER_PEARL : m, Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                        Double.parseDouble(p[4]), Float.parseFloat(p[5]), p.length > 6 ? p[6] : ""));
            } catch (RuntimeException ignored) { }
        }
        if (list.isEmpty() && isTempest(h.world())) list.addAll(TEMPEST);
        return list;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskLater(plugin, this::autoSetup, 20L * 15);
    }

    /** Einmalig: Warps + Menü-NPCs in der Spawn-Stadt anlegen (nur wenn dort noch keine NPCs stehen). */
    private void autoSetup() {
        Hub h = hub();
        if (h == null || !plugin.getConfig().getBoolean("hub.auto-setup", true) || !isTempest(h.world())) return;
        World w = h.world();
        int warpsAdded = 0;
        for (CityWarp cw : warps()) {
            if (plugin.warps().byName(cw.name()) != null) continue;
            plugin.warps().setWarpAt(cw.name(), new Location(w, cw.x(), cw.y(), cw.z(), cw.yaw(), 0));
            warpsAdded++;
        }
        int npcsAdded = 0;
        if (plugin.npcs().countIn(w) == 0) {
            String skin = plugin.getConfig().getString("hub.npc-skin", "-");
            for (int i = 0; i < NPCS_LEFT.length; i++) npcsAdded += npc(w, -24.5 - i * 5, NPCS_LEFT[i], skin);
            for (int i = 0; i < NPCS_RIGHT.length; i++) npcsAdded += npc(w, 25.5 + i * 5, NPCS_RIGHT[i], skin);
            // an den Orten selbst
            npcsAdded += place(w, 252.5, 71, 24.5, 0, "ARENA", "<red><bold>⚔ Kolosseum", skin);
            npcsAdded += place(w, 14.5, 71, 14.5, 135, "MIETE", "<yellow><bold>🏷 Marktstände", skin);
            npcsAdded += place(w, 604.5, 71, 250.5, 0, "MIETE", "<yellow><bold>🌾 Äcker mieten", skin);
            npcsAdded += place(w, -795.5, 71, -1149.5, 0, "MIETE", "<green><bold>🌲 Waldstücke", skin);
        }
        if (warpsAdded + npcsAdded > 0) {
            plugin.getLogger().info("Spawn-Stadt eingerichtet: " + warpsAdded + " Stadt-Warps, " + npcsAdded + " NPCs.");
        }
    }

    private int npc(World w, double x, String[] def, String skin) {
        // Blick Richtung Spawn (0.5 / -690.5)
        double dx = 0.5 - x, dz = -690.5 - (-699.5);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return place(w, x, 71, -699.5, yaw, def[0], def[1], skin);
    }

    private int place(World w, double x, double y, double z, float yaw, String action, String name, String skin) {
        Location l = new Location(w, x, y, z, yaw, 0);
        if (!l.getBlock().getType().isAir()) l.setY(w.getHighestBlockYAt(l) + 1);
        plugin.npcs().createAt(l, name, action, skin);
        return 1;
    }

    /* ── Menü ─────────────────────────────────────── */

    private final class GuideMenu extends Menu {
        GuideMenu(Player viewer) {
            super(viewer, "<light_purple><bold>🏰 Stadtführer", 6);
        }

        @Override
        protected String background() {
            return "stadt";
        }

        @Override
        protected void build() {
            border();
            List<CityWarp> list = warps();
            Hub h = hub();
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
            for (int i = 0; i < list.size() && i < slots.length; i++) {
                CityWarp cw = list.get(i);
                // erste Reihe ist das Bild → ab Reihe 2 (Slot 10 = Reihe 2 nur ohne Pack)
                int slot = themed ? slots[i] + 9 : slots[i];
                button(slot, ItemBuilder.of(cw.icon()).name("<light_purple><bold>" + cw.name())
                        .lore("<gray>" + cw.desc(), "", "<primary>▶ Hinreisen").build(), e -> {
                    viewer.closeInventory();
                    if (h != null) viewer.teleportAsync(new Location(h.world(), cw.x(), cw.y(), cw.z(), cw.yaw(), 0));
                });
            }
            String[][] links = {{"miete", "BARREL", "<yellow><bold>🏷 Mietflächen", "Marktstände, Äcker, Waldstücke"},
                    {"arena", "NETHERITE_SWORD", "<red><bold>⚔ Kolosseum", "Duelle & Monster-Wellen"},
                    {"story", "WRITABLE_BOOK", "<gold><bold>📜 Geschichte", "Das Erbe des Himmels"},
                    {"clans", "RED_BANNER", "<gold><bold>🛡 Clan", "Bank, Tresor, Home, Wettbewerb"},
                    {"pets", "LEAD", "<light_purple><bold>🐾 Haustiere", "Begleiter mit Bonus"},
                    {"boerse", "GOLD_INGOT", "<gold><bold>📊 Börse", "Rohstoffe mit Live-Kursen"},
                    {"wahl", "BELL", "<gold><bold>🏛 Rathaus", "Bürgermeister-Wahl"},
                    {"start", "COMPASS", "<green><bold>🌍 Meine Welten", "Skyblock & Citybuild"},
                    {"skills", "EXPERIENCE_BOTTLE", "<green><bold>📈 Fähigkeiten", "Level & Perks"},
                    {"auftraege", "WRITABLE_BOOK", "<gold><bold>📋 Auftragsbrett", "Tägliche Lieferungen & Stadt-Ruf"},
                    {"titel", "NAME_TAG", "<gold><bold>🏷 Titel", "Titel im Chat tragen"}};
            int[] linkSlots = {37, 38, 39, 40, 41, 42, 43, 46, 47, 51, 52};
            for (int i = 0; i < links.length; i++) {
                String[] l = links[i];
                Material m = Material.matchMaterial(l[1]);
                button(linkSlots[i], ItemBuilder.of(m == null ? Material.PAPER : m).name(l[2]).lore("<gray>" + l[3], "", "<primary>▶ Öffnen").build(), e -> {
                    viewer.closeInventory();
                    viewer.performCommand(l[0]);
                });
            }
            closeButton(49);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "stadt", List.of("stadtfuehrer", "tempest"), "Stadtführer der Spawn-Stadt", (p, a) -> {
            if (hub() == null) {
                p.sendMessage(Text.prefixed("<gray>Es ist keine Spawn-Stadt eingerichtet."));
                return;
            }
            new GuideMenu(p).open();
        });
    }
}
