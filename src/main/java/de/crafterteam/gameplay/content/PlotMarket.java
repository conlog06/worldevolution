package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.city.Plot;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 🏙 Grundstücks-Erweiterungen unter {@code /plot}:
 * <ul>
 *   <li>🔗 <b>merge</b> – freie Nachbar-Zelle dazukaufen, Straße dazwischen wird bebaubar</li>
 *   <li>🏷 <b>verkaufen / markt</b> – Grundstücke an andere Spieler verkaufen</li>
 *   <li>🏠 <b>fertighaus</b> – fertige Häuser kaufen und per Klick bauen lassen</li>
 *   <li>📝 <b>beantragen / antraege</b> – unbebaute Grundstücke von ≥ 6 Monate inaktiven Spielern beantragen, Admin bestätigt</li>
 * </ul>
 */
public final class PlotMarket implements Feature {

    private static PlotMarket instance;
    private final GameplayPlugin plugin;
    private final Features features;

    public PlotMarket(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        instance = this;
    }

    static PlotMarket get() { return instance; }

    @Override
    public void enable() {
        plugin.plots().tenantCheck((plot, u) -> {
            Rent r = rent(plot);
            return r != null && r.active() && u.equals(r.tenant());
        });
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::rentTick, 20L * 60, 20L * 60);
    }

    /* ═══════════════ Vermieten ═══════════════ */

    private static final long WEEK = 7 * 86_400_000L;

    /** Store global {@code plotrent:<zelle>} = preis;mieter;bis;angebot(1/0) */
    private record Rent(long price, UUID tenant, long until, boolean offered) {
        boolean active() { return tenant != null && until > System.currentTimeMillis(); }

        String encode() { return price + ";" + (tenant == null ? "-" : tenant) + ";" + until + ";" + (offered ? 1 : 0); }
    }

    private Rent rent(Plot plot) {
        String s = features.store().global("plotrent:" + plot.cellIdx(), "");
        if (s.isBlank()) return null;
        String[] v = s.split(";");
        return new Rent(Long.parseLong(v[0]), v[1].equals("-") ? null : UUID.fromString(v[1]), Long.parseLong(v[2]), v[3].equals("1"));
    }

    private void setRent(Plot plot, Rent r) {
        features.store().setGlobal("plotrent:" + plot.cellIdx(), r == null ? "" : r.encode());
    }

    private Plot byCell(int cell) {
        return plugin.plots().all().stream().filter(pl -> pl.cellIdx() == cell).findFirst().orElse(null);
    }

    static String date(long ms) {
        return java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.of("Europe/Berlin")).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM. HH:mm"));
    }

    private void tell(UUID u, String msg) {
        Player p = plugin.getServer().getPlayer(u);
        if (p != null) p.sendMessage(Text.prefixed(msg));
    }

    /** Abgelaufene Mieten beenden, 24 h vorher erinnern (einmal pro Mietzeitraum) */
    private void rentTick() {
        long now = System.currentTimeMillis();
        for (var en : features.store().globalsWithPrefix("plotrent:").entrySet()) {
            if (en.getValue().isBlank()) continue;
            Plot plot = byCell(Integer.parseInt(en.getKey().substring(9)));
            if (plot == null) { features.store().setGlobal(en.getKey(), ""); continue; }
            Rent r = rent(plot);
            if (r == null || r.tenant() == null) continue;
            if (r.until() <= now) {
                tell(r.tenant(), "<yellow>🔑 Deine Miete für das Grundstück von <white>" + name(plot.owner()) + "</white> <yellow>ist abgelaufen.");
                tell(plot.owner(), "<yellow>🔑 Der Mieter <white>" + name(r.tenant()) + "</white> <yellow>ist ausgezogen.");
                setRent(plot, r.offered() ? new Rent(r.price(), null, 0, true) : null);
            } else if (r.until() - now < 86_400_000L && plugin.getServer().getPlayer(r.tenant()) != null) {
                String key = "plotrent:warn", val = plot.cellIdx() + "@" + r.until();
                if (features.store().loaded(r.tenant()) && !features.store().get(r.tenant(), key, "").equals(val)) {
                    features.store().set(r.tenant(), key, val);
                    tell(r.tenant(), "<yellow>🔑 Deine Grundstücks-Miete läuft in weniger als 24 Stunden ab. <white>/plot miete</white>");
                }
            }
        }
    }

    private void payRent(Player p, Plot plot) {
        Rent r = rent(plot);
        boolean mine = r != null && r.active() && p.getUniqueId().equals(r.tenant());
        if (r == null || !r.offered() || (r.active() && !mine)) { p.sendMessage(Text.prefixed("<error>Dieses Grundstück ist nicht (mehr) zu mieten.")); return; }
        if (plot.owner().equals(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Das ist dein eigenes Grundstück.")); return; }
        long until = (mine ? r.until() : System.currentTimeMillis()) + WEEK;
        int max = (int) cfg("rent-max-weeks", 4);
        if (until - System.currentTimeMillis() > max * WEEK) { p.sendMessage(Text.prefixed("<error>Höchstens <white>" + max + "</white> <error>Wochen im Voraus.")); return; }
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null || !eco.withdraw(p.getUniqueId(), r.price())) { p.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
        eco.deposit(plot.owner(), r.price() - r.price() * cfg("fee-percent", 5) / 100);
        setRent(plot, new Rent(r.price(), p.getUniqueId(), until, true));
        Ledger.log("miete", p.getUniqueId(), plot.owner(), -r.price(), "Zelle " + plot.cellIdx() + " bis " + date(until));
        p.sendMessage(Text.prefixed("<success>🔑 Gemietet bis</success> <white>" + date(until) + "</white> <gray>– du darfst dort jetzt bauen.</gray>"));
        tell(plot.owner(), "<success>🔑 Miete erhalten von</success> <white>" + p.getName() + "</white> <gold>+" + fmt(r.price()) + " ⛁");
    }

    private final class RentMenu extends Menu {
        RentMenu(Player p) {
            super(p, "<aqua><bold>🔑 Grundstücke mieten", 6);
        }

        @Override
        protected void build() {
            border();
            int slot = 10;
            for (var en : features.store().globalsWithPrefix("plotrent:").entrySet()) {
                if (en.getValue().isBlank()) continue;
                Plot plot = byCell(Integer.parseInt(en.getKey().substring(9)));
                Rent r = plot == null ? null : rent(plot);
                boolean mine = r != null && r.active() && viewer.getUniqueId().equals(r.tenant());
                if (r == null || (!mine && (r.active() || !r.offered()))) continue;
                if (slot % 9 == 8) slot += 2;
                if (slot > 43) break;
                int size = plugin.plots().sizeOf(plot);
                button(slot++, ItemBuilder.of(mine ? Material.LIME_BED : Material.OAK_HANGING_SIGN).glow(mine).name("<gold>Grundstück von</gold> <white>" + name(plot.owner()))
                        .lore("<gray>Größe</gray> <dark_gray>»</dark_gray> <white>" + size + "×" + size,
                                "<gray>Miete pro Woche</gray> <dark_gray>»</dark_gray> <gold>" + fmt(r.price()) + " ⛁",
                                mine ? "<green>Gemietet bis</green> <white>" + date(r.until()) : "<green>Frei", "",
                                "<yellow>Links</yellow> <dark_gray>»</dark_gray> <white>Besichtigen",
                                "<yellow>Shift-Klick</yellow> <dark_gray>»</dark_gray> <white>" + (mine ? "Eine Woche verlängern" : "Eine Woche mieten")).build(), e -> {
                    viewer.closeInventory();
                    if (e.isShiftClick()) payRent(viewer, plot);
                    else plugin.plots().teleportHome(viewer, plot);
                });
            }
            if (slot == 10) item(22, ItemBuilder.of(Material.PAPER).name("<gray>Gerade ist nichts zu mieten.").lore("<dark_gray>/plot vermieten <preis pro woche>").build());
            closeButton(49);
            fill();
        }
    }

    private long cfg(String key, long def) {
        return plugin.getConfig().getLong("plot-market." + key, def);
    }

    private static String fmt(long v) { return String.format("%,d", v); }

    private static String name(UUID u) {
        String n = de.crafterteam.core.util.Names.of(u);
        return n == null ? "?" : n;
    }

    /** Darf p (aktives Profil) ein Grundstück übernehmen? → Insel-ID oder -1 */
    private int receivingIsland(Player p) {
        var is = plugin.islands().byOwner(p.getUniqueId()).orElse(null);
        if (is == null || !is.owner().equals(p.getUniqueId())) return -1;
        if (plugin.plots().byIsland(is.id()).isPresent()) return -1;
        if (!plugin.paths().canClaimCity(is)) return -1;
        return is.id();
    }

    /* ═══════════════ Merge ═══════════════ */

    private static String dir(Plot plot, int cell) {
        int dx = cell % 1000 - plot.cellX(), dz = cell / 1000 - plot.cellZ();
        if (Math.abs(dx) >= Math.abs(dz)) return dx > 0 ? "Osten" : "Westen";
        return dz > 0 ? "Süden" : "Norden";
    }

    private final class MergeMenu extends Menu {
        private final Plot plot;

        MergeMenu(Player p, Plot plot) {
            super(p, "<aqua><bold>🔗 Grundstück erweitern", 3);
            this.plot = plot;
        }

        @Override
        protected void build() {
            border();
            long cost = plugin.price(cfg("merge-cost", 60_000)) * (plot.extraCells().size() + 1);
            int max = (int) cfg("merge-max", 3);
            List<Integer> free = plugin.plots().freeNeighbours(plot);
            int slot = 10;
            if (plot.extraCells().size() >= max) {
                item(13, ItemBuilder.of(Material.BARRIER).name("<red>Maximum erreicht").lore("<gray>Höchstens " + max + " Zusatz-Flächen.").build());
            } else for (int cell : free) {
                if (slot > 16) break;
                button(slot++, ItemBuilder.of(Material.GRASS_BLOCK).name("<green>Fläche im " + dir(plot, cell))
                        .lore("<gray>Zelle " + (cell % 1000) + " / " + (cell / 1000), "<gray>Die Straße dazwischen wird bebaubar.", "",
                                "<gray>Preis <dark_gray>» <gold>" + fmt(cost) + " ⛁", "", "<primary>▶ Kaufen & zusammenlegen").build(), e -> {
                    var eco = CrafterAPI.economy().orElse(null);
                    if (eco == null || !eco.withdraw(viewer.getUniqueId(), cost)) {
                        viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld (" + fmt(cost) + " ⛁)."));
                        return;
                    }
                    if (!plugin.plots().merge(plot, cell)) {
                        eco.deposit(viewer.getUniqueId(), cost);
                        viewer.sendMessage(Text.prefixed("<error>Diese Fläche ist nicht mehr frei."));
                        return;
                    }
                    viewer.sendMessage(Text.prefixed("<success>🔗 Fläche im " + dir(plot, cell) + " zusammengelegt! <gray>Dein Grundstück ist jetzt größer."));
                    de.crafterteam.core.gui.Sfx.play(viewer, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
                    viewer.closeInventory();
                });
            }
            if (free.isEmpty() && plot.extraCells().size() < max)
                item(13, ItemBuilder.of(Material.BARRIER).name("<red>Keine freie Nachbarfläche").build());
            closeButton(22);
            fill();
        }
    }

    /* ═══════════════ Markt ═══════════════ */

    private final class MarketMenu extends Menu {
        MarketMenu(Player p) {
            super(p, "<gold><bold>🏷 Grundstücks-Markt", 6);
        }

        @Override
        protected void build() {
            border();
            int slot = 10;
            for (var en : features.store().globalsWithPrefix("plotsale:").entrySet()) {
                if (en.getValue().isBlank()) continue;
                if (slot > 43) break;
                if (slot % 9 == 8) slot += 2;
                int cell = Integer.parseInt(en.getKey().substring(9));
                long price = Long.parseLong(en.getValue());
                Plot plot = plugin.plots().all().stream().filter(pl -> pl.cellIdx() == cell).findFirst().orElse(null);
                if (plot == null) { features.store().setGlobal(en.getKey(), ""); continue; }
                int size = plugin.plots().sizeOf(plot);
                button(slot++, ItemBuilder.of(Material.OAK_SIGN).name("<gold>Grundstück von <white>" + name(plot.owner()))
                        .lore("<gray>Größe <dark_gray>» <white>" + size + "×" + size + (plot.extraCells().isEmpty() ? "" : " <aqua>+" + plot.extraCells().size() + " Flächen"),
                                "<gray>Preis <dark_gray>» <gold>" + fmt(price) + " ⛁", "",
                                "<yellow>Links <dark_gray>» <white>Besichtigen", "<yellow>Shift-Klick <dark_gray>» <white>Kaufen").build(), e -> {
                    if (!e.isShiftClick()) { plugin.plots().teleportHome(viewer, plot); viewer.closeInventory(); return; }
                    buy(viewer, plot, price);
                    viewer.closeInventory();
                });
            }
            if (slot == 10) item(22, ItemBuilder.of(Material.PAPER).name("<gray>Gerade steht nichts zum Verkauf.")
                    .lore("<dark_gray>/plot verkaufen <preis>").build());
            closeButton(49);
            fill();
        }
    }

    /** Neuer Besitzer startet frisch: keine alten Sperren, Begrüßung, Zeit & Schalter */
    private void clearSettings(Plot plot) {
        int c = plot.cellIdx();
        for (String k : new String[]{"plotban:" + c, "plotgreet:" + c, "plottime:" + c})
            if (!features.store().global(k, "").isBlank()) features.store().setGlobal(k, "");
        for (String k : features.store().globalsWithPrefix("plotflag:" + c + ":").keySet()) features.store().setGlobal(k, "");
    }

    private void buy(Player buyer, Plot plot, long price) {
        if (plot.owner().equals(buyer.getUniqueId())) { buyer.sendMessage(Text.prefixed("<error>Das ist dein eigenes Grundstück.")); return; }
        int island = receivingIsland(buyer);
        if (island < 0) { buyer.sendMessage(Text.prefixed("<error>Dein aktives Profil hat schon ein Grundstück oder Citybuild ist noch nicht freigeschaltet.")); return; }
        Rent rent = rent(plot);
        if (rent != null && rent.active()) { buyer.sendMessage(Text.prefixed("<error>Das Grundstück ist gerade vermietet.")); return; }
        String key = "plotsale:" + plot.cellIdx();
        if (!String.valueOf(price).equals(features.store().global(key, ""))) { buyer.sendMessage(Text.prefixed("<error>Das Angebot hat sich geändert.")); return; }
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null || !eco.withdraw(buyer.getUniqueId(), price)) { buyer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
        long fee = price * plugin.getConfig().getLong("plot-market.fee-percent", 5) / 100;
        eco.deposit(plot.owner(), price - fee);
        features.store().setGlobal(key, "");
        UUID seller = plot.owner();
        Ledger.log("grundstueck", buyer.getUniqueId(), plot.owner(), -price, "Kauf Zelle " + plot.cellIdx());
        setRent(plot, null);
        clearSettings(plot);
        plugin.plots().transfer(plot, buyer.getUniqueId(), island);
        buyer.sendMessage(Text.prefixed("<success>🏷 Grundstück gekauft für " + fmt(price) + " ⛁!"));
        Player s = plugin.getServer().getPlayer(seller);
        if (s != null) s.sendMessage(Text.prefixed("<success>🏷 Dein Grundstück wurde an " + buyer.getName() + " verkauft (+" + fmt(price - fee) + " ⛁)."));
    }

    /* ═══════════════ Fertighäuser ═══════════════ */

    private record Block(int x, int y, int z, Material m) {}

    enum Prefab {
        HUETTE("Holzhütte", Material.OAK_PLANKS, 7, 7, 15_000),
        STADTHAUS("Stadthaus", Material.BRICKS, 9, 9, 45_000),
        TURM("Steinturm", Material.STONE_BRICKS, 7, 7, 60_000),
        STAND("Marktstand", Material.RED_WOOL, 5, 4, 8_000);

        final String label;
        final Material icon;
        final int w, d;
        final long cost;

        Prefab(String label, Material icon, int w, int d, long cost) {
            this.label = label;
            this.icon = icon;
            this.w = w;
            this.d = d;
            this.cost = cost;
        }
    }

    private static List<Block> blocks(Prefab p) {
        List<Block> l = new ArrayList<>();
        switch (p) {
            case HUETTE -> box(l, 7, 4, 7, Material.OAK_PLANKS, Material.OAK_LOG, Material.SPRUCE_PLANKS, Material.GLASS_PANE, 1);
            case STADTHAUS -> {
                box(l, 9, 4, 9, Material.BRICKS, Material.STONE_BRICKS, Material.OAK_PLANKS, Material.GLASS_PANE, 1);
                for (Block b : new ArrayList<>(l)) if (b.y() >= 1 && b.y() <= 4) l.add(new Block(b.x(), b.y() + 4, b.z(), b.m() == Material.OAK_DOOR ? Material.GLASS_PANE : b.m()));
                l.removeIf(b -> b.y() == 4 && b.m() == Material.OAK_PLANKS && b.x() > 0 && b.x() < 8 && b.z() > 0 && b.z() < 8 && b.x() == 1 && b.z() == 1);
                for (int i = 0; i < 9; i++) l.add(new Block(i, 9, -1, Material.DARK_OAK_STAIRS));
                l.add(new Block(1, 1, 1, Material.CRAFTING_TABLE));
                l.add(new Block(2, 1, 1, Material.FURNACE));
                l.add(new Block(7, 5, 7, Material.RED_BED));
                l.add(new Block(1, 5, 1, Material.LADDER));
            }
            case TURM -> {
                for (int floor = 0; floor < 4; floor++) {
                    List<Block> f = new ArrayList<>();
                    box(f, 7, 4, 7, Material.STONE_BRICKS, Material.CHISELED_STONE_BRICKS, Material.SPRUCE_PLANKS, Material.IRON_BARS, floor == 0 ? 1 : 0);
                    for (Block b : f) l.add(new Block(b.x(), b.y() + floor * 4, b.z(), floor > 0 && b.y() == 0 ? (b.x() == 1 && b.z() == 1 ? Material.AIR : Material.SPRUCE_PLANKS) : b.m()));
                    for (int y = 1; y <= 4; y++) l.add(new Block(1, y + floor * 4, 1, Material.LADDER));
                }
                for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++)
                    if (x == 0 || z == 0 || x == 6 || z == 6) l.add(new Block(x, 17, z, (x + z) % 2 == 0 ? Material.STONE_BRICK_WALL : Material.AIR));
                l.add(new Block(3, 17, 3, Material.LANTERN));
            }
            case STAND -> {
                for (int x = 0; x < 5; x++) for (int z = 0; z < 4; z++) {
                    l.add(new Block(x, 0, z, Material.SPRUCE_PLANKS));
                    l.add(new Block(x, 4, z, (x % 2 == 0) ? Material.RED_WOOL : Material.WHITE_WOOL));
                }
                for (int[] c : new int[][]{{0, 0}, {4, 0}, {0, 3}, {4, 3}}) for (int y = 1; y <= 3; y++) l.add(new Block(c[0], y, c[1], Material.SPRUCE_FENCE));
                for (int x = 1; x <= 3; x++) l.add(new Block(x, 1, 3, Material.BARREL));
                l.add(new Block(2, 2, 3, Material.LANTERN));
            }
        }
        return l;
    }

    /** Einfacher Kasten: Boden, Wände mit Eck-Säulen, Fenstern, Tür (Süden), flaches Dach */
    private static void box(List<Block> l, int w, int h, int d, Material wall, Material corner, Material floor, Material window, int door) {
        for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) {
            l.add(new Block(x, 0, z, floor));
            l.add(new Block(x, h, z, floor));
            boolean edgeX = x == 0 || x == w - 1, edgeZ = z == 0 || z == d - 1;
            for (int y = 1; y < h; y++) {
                Material m;
                if (edgeX && edgeZ) m = corner;
                else if (edgeX || edgeZ) {
                    boolean win = y == 2 && ((edgeX && z % 2 == 0) || (edgeZ && x % 2 == 0));
                    boolean isDoor = door == 1 && z == d - 1 && x == w / 2 && y <= 2;
                    m = isDoor ? (y == 1 ? Material.OAK_DOOR : Material.AIR) : win ? window : wall;
                } else m = Material.AIR;
                l.add(new Block(x, y, z, m));
            }
        }
        l.add(new Block(w / 2, h - 1, d / 2, Material.LANTERN));
    }

    private void buildPrefab(Player p, Prefab pf) {
        Plot own = plugin.plots().byOwner(p.getUniqueId()).orElse(null);
        Location base = p.getLocation().getBlock().getLocation();
        World w = base.getWorld();
        if (own == null || !w.equals(plugin.cityWorld())) { p.sendMessage(Text.prefixed("<error>Stell dich auf dein Grundstück.")); return; }
        // Ausrichtung: Tür zeigt zum Spieler (Haus steht vor ihm)
        BlockFace face = p.getFacing();
        List<Block> list = blocks(pf);
        int maxX = list.stream().mapToInt(Block::x).max().orElse(0), maxZ = list.stream().mapToInt(Block::z).max().orElse(0);
        java.util.function.Function<Block, Location> at = b -> {
            int fx = b.x(), fz = b.z();
            // lokal: z = "nach vorne" vom Spieler weg, Tür bei z max → zum Spieler gedreht
            int fwd = maxZ - fz + 2, side = fx - maxX / 2;
            int dx, dz;
            switch (face) {
                case NORTH -> { dx = side; dz = -fwd; }
                case SOUTH -> { dx = -side; dz = fwd; }
                case EAST -> { dx = fwd; dz = side; }
                default -> { dx = -fwd; dz = -side; }
            }
            return base.clone().add(dx, b.y() - 1 + (b.y() == 0 ? 0 : 0), dz);
        };
        // Prüfen: alles auf eigenem Grundstück & Platz frei
        int blocked = 0;
        for (Block b : list) {
            Location l = at.apply(b);
            if (!plugin.plots().canBuild(p.getUniqueId(), l.getBlockX(), l.getBlockZ())) {
                p.sendMessage(Text.prefixed("<error>Das Haus passt hier nicht ganz auf dein Grundstück."));
                return;
            }
            if (b.y() > 0) {
                Material m = l.getBlock().getType();
                if (!m.isAir() && !l.getBlock().isReplaceable()) blocked++;
            }
        }
        if (blocked > 3) { p.sendMessage(Text.prefixed("<error>Hier steht schon etwas – such dir eine freie Fläche.")); return; }
        long cost = plugin.price(cfg("prefab." + pf.name().toLowerCase(Locale.ROOT), pf.cost));
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null || !eco.withdraw(p.getUniqueId(), cost)) { p.sendMessage(Text.prefixed("<error>Nicht genug Geld (" + fmt(cost) + " ⛁).")); return; }
        p.sendMessage(Text.prefixed("<success>🏠 " + pf.label + " wird gebaut…"));
        List<Block> sorted = new ArrayList<>(list);
        sorted.sort(java.util.Comparator.comparingInt(Block::y));
        AtomicInteger i = new AtomicInteger();
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            for (int n = 0; n < 60 && i.get() < sorted.size(); n++) {
                Block b = sorted.get(i.getAndIncrement());
                Location l = at.apply(b);
                if (b.m() == Material.OAK_DOOR) {
                    l.getBlock().setType(Material.OAK_DOOR, false);
                    if (l.getBlock().getBlockData() instanceof org.bukkit.block.data.type.Door door) {
                        door.setFacing(face.getOppositeFace());
                        l.getBlock().setBlockData(door, false);
                        Location up = l.clone().add(0, 1, 0);
                        door.setHalf(org.bukkit.block.data.Bisected.Half.TOP);
                        up.getBlock().setBlockData(door, false);
                    }
                    continue;
                }
                if (l.getBlock().getType() == Material.OAK_DOOR && b.m() == Material.AIR) continue;
                l.getBlock().setType(b.m(), false);
                if (n % 15 == 0) w.spawnParticle(org.bukkit.Particle.CLOUD, l.clone().add(0.5, 0.5, 0.5), 1, 0, 0, 0, 0);
            }
            if (i.get() >= sorted.size()) {
                task.cancel();
                p.sendMessage(Text.prefixed("<success>🏠 Fertig! Dein " + pf.label + " steht."));
                de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
            }
        }, 1L, 1L);
    }

    private final class PrefabMenu extends Menu {
        PrefabMenu(Player p) {
            super(p, "<green><bold>🏠 Fertighäuser", 3);
        }

        @Override
        protected void build() {
            border();
            int slot = 10;
            for (Prefab pf : Prefab.values()) {
                long cost = plugin.price(cfg("prefab." + pf.name().toLowerCase(Locale.ROOT), pf.cost));
                button(slot, ItemBuilder.of(pf.icon).name("<green>" + pf.label).lore("<gray>Grundfläche " + pf.w + "×" + pf.d,
                        "<gray>Preis <dark_gray>» <gold>" + fmt(cost) + " ⛁", "", "<gray>Wird vor dir gebaut, Tür zu dir.",
                        "<primary>▶ Kaufen & bauen").build(), e -> { viewer.closeInventory(); buildPrefab(viewer, pf); });
                slot += 2;
            }
            closeButton(22);
            fill();
        }
    }

    /* ═══════════════ Anträge (inaktive Grundstücke) ═══════════════ */

    private long inactiveDays(UUID owner) {
        OfflinePlayer o = plugin.getServer().getOfflinePlayer(owner);
        if (o.isOnline()) return 0;
        long last = Math.max(o.getLastSeen(), o.getLastPlayed());
        return last <= 0 ? 0 : (System.currentTimeMillis() - last) / 86_400_000L;
    }

    /** Zählt gebaute Blöcke auf dem Grundstück (Boden verändert oder Blöcke darüber) – asynchron über Chunk-Snapshots */
    private CompletableFuture<Integer> builtBlocks(Plot plot) {
        World w = plugin.cityWorld();
        int cs = plugin.plots().cellSize(), rw = plugin.plots().roadWidth(), gy = plugin.plots().groundY();
        int size = plugin.plots().sizeOf(plot);
        List<Integer> cells = new ArrayList<>(plot.extraCells());
        cells.add(plot.cellIdx());
        List<int[]> chunks = new ArrayList<>();
        for (int c : cells) {
            int cx = (c % 1000) * cs + rw + (cs - rw) / 2, cz = (c / 1000) * cs + rw + (cs - rw) / 2;
            for (int x = (cx - size / 2) >> 4; x <= (cx + size / 2) >> 4; x++)
                for (int z = (cz - size / 2) >> 4; z <= (cz + size / 2) >> 4; z++) chunks.add(new int[]{x, z});
        }
        AtomicInteger count = new AtomicInteger();
        CompletableFuture<Integer> done = new CompletableFuture<>();
        AtomicInteger idx = new AtomicInteger();
        Runnable[] next = new Runnable[1];
        next[0] = () -> {
            if (idx.get() >= chunks.size() || count.get() > 200) { done.complete(count.get()); return; }
            int[] ch = chunks.get(idx.getAndIncrement());
            w.getChunkAtAsync(ch[0], ch[1], false).thenAccept(chunk -> {
                if (chunk == null) { next[0].run(); return; } // nie generiert → unbebaut
                ChunkSnapshot snap = chunk.getChunkSnapshot(false, false, false);
                plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                    int n = 0;
                    for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                        int wx = (ch[0] << 4) + x, wz = (ch[1] << 4) + z;
                        if (!plot.contains(wx, wz, cs, rw, size)) continue;
                        Material g = snap.getBlockType(x, gy, z);
                        if (g != Material.GRASS_BLOCK && g != Material.DIRT && g != Material.SMOOTH_STONE && g != Material.POLISHED_ANDESITE) n++;
                        for (int y = gy + 1; y <= gy + 24; y++) {
                            Material m = snap.getBlockType(x, y, z);
                            if (m.isAir() || org.bukkit.Tag.FLOWERS.isTagged(m) || m == Material.SHORT_GRASS || m == Material.TALL_GRASS || m == Material.SNOW) continue;
                            n++;
                        }
                    }
                    count.addAndGet(n);
                    plugin.getServer().getScheduler().runTask(plugin, next[0]);
                });
            });
        };
        plugin.getServer().getScheduler().runTask(plugin, next[0]);
        return done;
    }

    private void apply(Player p) {
        Plot plot = plugin.plots().plotAt(p.getLocation().getBlockX(), p.getLocation().getBlockZ());
        if (plot == null || !p.getWorld().equals(plugin.cityWorld())) { p.sendMessage(Text.prefixed("<error>Stell dich auf das Grundstück, das du beantragen willst.")); return; }
        if (plot.owner().equals(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Das ist dein Grundstück.")); return; }
        long need = cfg("inactive-days", 180), days = inactiveDays(plot.owner());
        if (days < need) {
            p.sendMessage(Text.prefixed("<error>Der Besitzer ist nicht lange genug inaktiv <gray>(" + days + " / " + need + " Tage)."));
            return;
        }
        if (receivingIsland(p) < 0) { p.sendMessage(Text.prefixed("<error>Dein aktives Profil hat schon ein Grundstück oder Citybuild ist noch nicht freigeschaltet.")); return; }
        Rent rent = rent(plot);
        if (rent != null && rent.active()) { p.sendMessage(Text.prefixed("<error>Das Grundstück ist gerade vermietet.")); return; }
        String key = "plotreq:" + plot.cellIdx();
        if (!features.store().global(key, "").isBlank()) { p.sendMessage(Text.prefixed("<error>Für dieses Grundstück läuft schon ein Antrag.")); return; }
        long cost = plugin.plots().claimCost();
        if (!CrafterAPI.economy().map(e -> e.has(p.getUniqueId(), cost)).orElse(false)) {
            p.sendMessage(Text.prefixed("<error>Du brauchst " + fmt(cost) + " ⛁ (Grundstückspreis – bei Ablehnung bekommst du alles zurück)."));
            return;
        }
        p.sendMessage(Text.prefixed("<gray>Prüfe, ob das Grundstück unbebaut ist…"));
        builtBlocks(plot).thenAccept(n -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            long limit = cfg("built-threshold", 40);
            if (n > limit) { p.sendMessage(Text.prefixed("<error>Das Grundstück ist bebaut <gray>(" + n + " Blöcke) – kein Antrag möglich.")); return; }
            if (!features.store().global(key, "").isBlank()) return;
            if (!CrafterAPI.economy().map(e -> e.withdraw(p.getUniqueId(), cost)).orElse(false)) { p.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
            features.store().setGlobal(key, p.getUniqueId() + ";" + System.currentTimeMillis() + ";" + n + ";" + days + ";" + cost);
            p.sendMessage(Text.prefixed("<success>📝 Antrag gestellt! <gray>" + fmt(cost) + " ⛁ hinterlegt – ein Admin prüft ihn, bei Ablehnung gibt es das Geld zurück."));
            for (Player a : plugin.getServer().getOnlinePlayers())
                if (a.hasPermission("crafterteam.city.admin"))
                    a.sendMessage(Text.prefixed("<gold>📝 Neuer Grundstücks-Antrag von " + p.getName() + " <dark_gray>– <yellow>/plot antraege"));
        }));
    }

    private final class RequestsMenu extends Menu {
        RequestsMenu(Player p) {
            super(p, "<gold><bold>📝 Grundstücks-Anträge", 6);
        }

        @Override
        protected void build() {
            border();
            int slot = 10;
            for (var en : features.store().globalsWithPrefix("plotreq:").entrySet()) {
                if (en.getValue().isBlank()) continue;
                if (slot > 43) break;
                if (slot % 9 == 8) slot += 2;
                int cell = Integer.parseInt(en.getKey().substring(8));
                String[] v = en.getValue().split(";");
                UUID applicant = UUID.fromString(v[0]);
                Plot plot = plugin.plots().all().stream().filter(pl -> pl.cellIdx() == cell).findFirst().orElse(null);
                if (plot == null) { features.store().setGlobal(en.getKey(), ""); continue; }
                String date = java.time.Instant.ofEpochMilli(Long.parseLong(v[1])).atZone(java.time.ZoneId.of("Europe/Berlin")).toLocalDate().toString();
                button(slot++, ItemBuilder.of(Material.WRITABLE_BOOK).name("<gold>" + name(applicant) + " <gray>möchte das Grundstück von <white>" + name(plot.owner()))
                        .lore("<gray>Besitzer inaktiv <dark_gray>» <white>" + inactiveDays(plot.owner()) + " Tage",
                                "<gray>Gebaute Blöcke <dark_gray>» <white>" + (v.length > 2 ? v[2] : "?"),
                                "<gray>Beantragt am <dark_gray>» <white>" + date, "",
                                "<green>Links <dark_gray>» <white>Bestätigen", "<red>Rechts <dark_gray>» <white>Ablehnen",
                                "<yellow>Mitte/Shift <dark_gray>» <white>Hinteleportieren").build(), e -> {
                    if (e.isShiftClick() || e.getClick() == org.bukkit.event.inventory.ClickType.MIDDLE) { plugin.plots().teleportHome(viewer, plot); viewer.closeInventory(); return; }
                    if (!en.getValue().equals(features.store().global(en.getKey(), ""))) { // ein anderer Admin war schneller
                        viewer.sendMessage(Text.prefixed("<gray>Dieser Antrag ist schon erledigt."));
                        refresh();
                        return;
                    }
                    Player ap = plugin.getServer().getPlayer(applicant);
                    long paid = v.length > 4 ? Long.parseLong(v[4]) : 0;
                    if (e.isRightClick()) {
                        features.store().setGlobal(en.getKey(), "");
                        CrafterAPI.economy().ifPresent(eco -> eco.deposit(applicant, paid));
                        if (ap != null) ap.sendMessage(Text.prefixed("<error>📝 Dein Grundstücks-Antrag wurde abgelehnt."));
                        viewer.sendMessage(Text.prefixed("<gray>Antrag abgelehnt."));
                        refresh();
                        return;
                    }
                    int r = approve(viewer, plot, applicant);
                    if (r != 0) features.store().setGlobal(en.getKey(), "");
                    if (r < 0) CrafterAPI.economy().ifPresent(eco -> eco.deposit(applicant, paid));
                    refresh();
                });
            }
            if (slot == 10) item(22, ItemBuilder.of(Material.PAPER).name("<gray>Keine offenen Anträge.").build());
            closeButton(49);
            fill();
        }
    }

    /** @return 1 = übertragen, 0 = später nochmal (Antrag bleibt), -1 = ungültig (Geld zurück) */
    private int approve(Player admin, Plot plot, UUID applicant) {
        if (inactiveDays(plot.owner()) < cfg("inactive-days", 180)) { admin.sendMessage(Text.prefixed("<error>Der Besitzer war inzwischen wieder online – Antrag ungültig, Geld zurück.")); return -1; }
        var island = plugin.islands().byOwner(applicant).orElse(null);
        if (island == null || plugin.plots().byIsland(island.id()).isPresent()) {
            admin.sendMessage(Text.prefixed("<error>Der Antragsteller muss online sein (aktives Profil ohne Grundstück). Antrag bleibt offen."));
            return 0;
        }
        long cost = plugin.plots().claimCost();
        if (plugin.getServer().getPlayer(applicant) == null) { admin.sendMessage(Text.prefixed("<error>Antragsteller ist offline – Antrag bleibt offen.")); return 0; }
        UUID old = plugin.plots().all().stream().filter(p -> p.cellIdx() == plot.cellIdx()).map(Plot::owner).findFirst().orElse(null);
        Ledger.log("grundstueck", applicant, plot.owner(), 0, "Antrag Zelle " + plot.cellIdx() + ", bestätigt von " + admin.getName());
        setRent(plot, null);
        clearSettings(plot);
        plugin.plots().transfer(plot, applicant, island.id());
        features.store().setGlobal("plotsale:" + plot.cellIdx(), "");
        admin.sendMessage(Text.prefixed("<success>Antrag bestätigt – Grundstück an " + name(applicant) + " übertragen."));
        Player ap = plugin.getServer().getPlayer(applicant);
        if (ap != null) ap.sendMessage(Text.prefixed("<success>📝 Dein Antrag wurde bestätigt! Das Grundstück gehört jetzt dir. <gray>(-" + fmt(cost) + " ⛁)"));
        plugin.getLogger().info("Grundstück " + plot.cellIdx() + " von " + old + " an " + applicant + " übertragen (Antrag, bestätigt von " + admin.getName() + ")");
        return 1;
    }

    /* ═══════════════ /plot-Unterbefehle ═══════════════ */

    /** @return true, wenn der Unterbefehl hier behandelt wurde */
    static boolean handle(Player p, String[] a) {
        return instance != null && a.length > 0 && instance.sub(p, a);
    }

    private boolean sub(Player p, String[] a) {
        String s = a[0].toLowerCase(Locale.ROOT);
        Plot own = plugin.plots().byOwner(p.getUniqueId()).orElse(null);
        switch (s) {
            case "markt", "kaufen" -> new MarketMenu(p).open();
            case "miete", "mieten" -> new RentMenu(p).open();
            case "vermieten" -> {
                if (own == null) { p.sendMessage(Text.prefixed("<error>Du hast noch kein Grundstück.")); return true; }
                if (!own.owner().equals(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Nur der Besitzer kann vermieten.")); return true; }
                Rent r = rent(own);
                if (a.length < 2 || a[1].equalsIgnoreCase("stop")) {
                    if (r != null) setRent(own, r.active() ? new Rent(r.price(), r.tenant(), r.until(), false) : null);
                    p.sendMessage(Text.prefixed("<gray>Vermietung beendet. Laufende Mieten gelten bis zum Ablauf.</gray> <dark_gray>(/plot vermieten <preis pro woche>)"));
                    return true;
                }
                long price;
                try { price = Long.parseLong(a[1].replace(".", "").replace("k", "000")); } catch (NumberFormatException e) { price = -1; }
                if (price < 100) { p.sendMessage(Text.prefixed("<error>Ungültiger Preis (min. 100).")); return true; }
                setRent(own, new Rent(price, r != null && r.active() ? r.tenant() : null, r != null && r.active() ? r.until() : 0, true));
                p.sendMessage(Text.prefixed("<success>🔑 Dein Grundstück ist jetzt zu mieten:</success> <gold>" + fmt(price) + " ⛁</gold> <gray>pro Woche</gray>"));
            }
            case "beantragen", "antrag" -> apply(p);
            case "antraege", "anträge" -> {
                if (!p.hasPermission("crafterteam.city.admin")) { p.sendMessage(Text.prefixed("<error>Keine Rechte.")); return true; }
                new RequestsMenu(p).open();
            }
            case "merge", "erweitern", "zusammenlegen" -> {
                if (own == null) { p.sendMessage(Text.prefixed("<error>Du hast noch kein Grundstück.")); return true; }
                new MergeMenu(p, own).open();
            }
            case "fertighaus", "haus", "prefab" -> new PrefabMenu(p).open();
            case "verkaufen" -> {
                if (own == null) { p.sendMessage(Text.prefixed("<error>Du hast noch kein Grundstück.")); return true; }
                String key = "plotsale:" + own.cellIdx();
                if (a.length < 2 || a[1].equalsIgnoreCase("stop")) {
                    features.store().setGlobal(key, "");
                    p.sendMessage(Text.prefixed("<gray>Verkauf beendet. <dark_gray>(/plot verkaufen <preis>)"));
                    return true;
                }
                long price;
                try { price = Long.parseLong(a[1].replace(".", "").replace("k", "000")); } catch (NumberFormatException e) { price = -1; }
                if (price < 1000) { p.sendMessage(Text.prefixed("<error>Ungültiger Preis (min. 1.000).")); return true; }
                features.store().setGlobal(key, String.valueOf(price));
                p.sendMessage(Text.prefixed("<success>🏷 Dein Grundstück steht für " + fmt(price) + " ⛁ im Markt <gray>(/plot markt, " + cfg("fee-percent", 5) + " % Gebühr)."));
            }
            default -> { return false; }
        }
        return true;
    }

    public Map<String, String> help() {
        return Map.of();
    }
}
