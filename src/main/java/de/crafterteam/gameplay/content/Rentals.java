package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🏷 Mietflächen in der Spawn-Stadt: Marktstände, Äcker, Waldstücke (oder eigene Bereiche).
 * <ul>
 *   <li>Spieler mieten einmalig (Preis je Art), bauen/farmen/handeln darin, können Freunde eintragen</li>
 *   <li>vor dem Mieten wird der Bereich gesichert; bei Kündigung/Inaktivität wird er wiederhergestellt</li>
 *   <li>Inaktivität: nach {@code rentals.expire-days} (120) Tagen ohne Login wird freigegeben –
 *       Admins werden {@code rentals.warn-days} (7) Tage vorher benachrichtigt und können abbrechen</li>
 *   <li>TempestCity: 72 Marktstände, ~390 Äcker, ~280 Waldstücke werden beim ersten Start automatisch angelegt</li>
 * </ul>
 */
public final class Rentals implements Feature, Listener {

    public enum Type {
        MARKT("Marktstand", "<gold>", Material.BARREL, 15_000, 1),
        ACKER("Acker", "<yellow>", Material.WHEAT, 20_000, 2),
        WALD("Waldstück", "<dark_green>", Material.OAK_SAPLING, 30_000, 1),
        HAUS("Haus", "<light_purple>", Material.OAK_DOOR, 50_000, 1),
        FLAECHE("Fläche", "<aqua>", Material.GRASS_BLOCK, 25_000, 1);

        public final String label, color;
        public final Material icon;
        final long defaultPrice;
        final int defaultMax;

        Type(String label, String color, Material icon, long defaultPrice, int defaultMax) {
            this.label = label; this.color = color; this.icon = icon; this.defaultPrice = defaultPrice; this.defaultMax = defaultMax;
        }

        static Type parse(String s) {
            for (Type t : values()) if (t.name().equalsIgnoreCase(s) || t.label.equalsIgnoreCase(s)) return t;
            return null;
        }
    }

    public static final class Region {
        int id;
        String name;
        Type type;
        String world;
        int x1, y1, z1, x2, y2, z2;
        long price;
        volatile UUID owner;
        volatile long rentedAt, lastSeen;
        volatile boolean warned, hold;
        final Set<UUID> trusted = ConcurrentHashMap.newKeySet();

        boolean contains(Location l) {
            return l.getWorld() != null && l.getWorld().getName().equals(world)
                    && l.getBlockX() >= x1 && l.getBlockX() <= x2 && l.getBlockY() >= y1 && l.getBlockY() <= y2
                    && l.getBlockZ() >= z1 && l.getBlockZ() <= z2;
        }

        boolean containsXZ(Location l) {
            return l.getWorld() != null && l.getWorld().getName().equals(world)
                    && l.getBlockX() >= x1 && l.getBlockX() <= x2 && l.getBlockZ() >= z1 && l.getBlockZ() <= z2;
        }

        int cx() { return (x1 + x2) / 2; }
        int cz() { return (z1 + z2) / 2; }
        int width() { return x2 - x1 + 1; }
        int depth() { return z2 - z1 + 1; }
    }

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<Integer, Region> regions = new ConcurrentHashMap<>();
    /** world → chunkKey → Regionen (schnelle Suche) */
    private final Map<String, Map<Long, List<Region>>> index = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> lastRegion = new ConcurrentHashMap<>();
    private final Map<UUID, Location[]> selections = new ConcurrentHashMap<>();
    private final Map<Integer, TextDisplay> signs = new ConcurrentHashMap<>();
    private final Set<Integer> restoring = ConcurrentHashMap.newKeySet();
    private final NamespacedKey wandKey, entityKey;
    private final File snapDir;

    public Rentals(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.wandKey = new NamespacedKey(plugin, "rental_wand");
        this.entityKey = new NamespacedKey(plugin, "rental_entity");
        this.snapDir = new File(plugin.getDataFolder(), "rentals");
    }

    /* ── Konfiguration ────────────────────────────── */

    long price(Region r) {
        return r.price > 0 ? r.price : plugin.price(plugin.getConfig().getLong("rentals.prices." + r.type.name().toLowerCase(Locale.ROOT), r.type.defaultPrice));
    }

    int maxPerPlayer(Type t) {
        return plugin.getConfig().getInt("rentals.max-per-player." + t.name().toLowerCase(Locale.ROOT), t.defaultMax);
    }

    long expireDays() {
        return plugin.getConfig().getLong("rentals.expire-days", 120);
    }

    long warnDays() {
        return plugin.getConfig().getLong("rentals.warn-days", 7);
    }

    /* ── Daten ────────────────────────────────────── */

    @Override
    public void enable() {
        var db = CrafterAPI.database();
        db.update("""
                create table if not exists we_rentals (
                    id int auto_increment primary key,
                    name varchar(64) not null,
                    type varchar(16) not null,
                    world varchar(64) not null,
                    x1 int not null, y1 int not null, z1 int not null,
                    x2 int not null, y2 int not null, z2 int not null,
                    price bigint not null default 0,
                    owner varchar(36) null,
                    rented_at bigint not null default 0,
                    last_seen bigint not null default 0,
                    warned tinyint not null default 0,
                    hold tinyint not null default 0,
                    trusted text null
                ) engine=innodb default charset=utf8mb4
                """).thenCompose(v -> loadAll()).thenRun(() -> plugin.getServer().getScheduler().runTask(plugin, this::importDefaults));
        // Inaktivität prüfen + Zuletzt-gesehen der Online-Mieter aktualisieren
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::checkExpiry, 20L * 90, 20L * 60 * 30);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::particles, 40L, 20L);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::updateSigns, 100L, 20L * 30);
    }

    private CompletableFuture<Void> loadAll() {
        return CrafterAPI.database().query("select id, name, type, world, x1, y1, z1, x2, y2, z2, price, owner, rented_at, last_seen, warned, hold, trusted from we_rentals", rs -> {
            List<Region> list = new ArrayList<>();
            while (rs.next()) {
                Region r = new Region();
                r.id = rs.getInt(1);
                r.name = rs.getString(2);
                r.type = Type.parse(rs.getString(3));
                if (r.type == null) r.type = Type.FLAECHE;
                r.world = rs.getString(4);
                r.x1 = rs.getInt(5); r.y1 = rs.getInt(6); r.z1 = rs.getInt(7);
                r.x2 = rs.getInt(8); r.y2 = rs.getInt(9); r.z2 = rs.getInt(10);
                r.price = rs.getLong(11);
                String o = rs.getString(12);
                r.owner = o == null || o.isBlank() ? null : UUID.fromString(o);
                r.rentedAt = rs.getLong(13);
                r.lastSeen = rs.getLong(14);
                r.warned = rs.getInt(15) == 1;
                r.hold = rs.getInt(16) == 1;
                String t = rs.getString(17);
                if (t != null) for (String s : t.split(",")) if (!s.isBlank()) r.trusted.add(UUID.fromString(s));
                list.add(r);
            }
            return list;
        }).thenAccept(list -> {
            regions.clear();
            index.clear();
            for (Region r : list) put(r);
            plugin.getLogger().info(list.size() + " Mietflächen geladen.");
        });
    }

    private void put(Region r) {
        regions.put(r.id, r);
        var byChunk = index.computeIfAbsent(r.world, w -> new ConcurrentHashMap<>());
        for (int cx = r.x1 >> 4; cx <= r.x2 >> 4; cx++) {
            for (int cz = r.z1 >> 4; cz <= r.z2 >> 4; cz++) {
                byChunk.computeIfAbsent(((long) cx << 32) | (cz & 0xFFFFFFFFL), k -> new java.util.concurrent.CopyOnWriteArrayList<>()).add(r);
            }
        }
    }

    private void remove(Region r) {
        regions.remove(r.id);
        var byChunk = index.get(r.world);
        if (byChunk != null) byChunk.values().forEach(l -> l.remove(r));
        TextDisplay d = signs.remove(r.id);
        if (d != null) d.remove();
    }

    /** Region an dieser Position (3D) */
    public Region at(Location l) {
        if (l.getWorld() == null) return null;
        var byChunk = index.get(l.getWorld().getName());
        if (byChunk == null) return null;
        List<Region> list = byChunk.get(((long) (l.getBlockX() >> 4) << 32) | ((l.getBlockZ() >> 4) & 0xFFFFFFFFL));
        if (list == null) return null;
        for (Region r : list) if (r.contains(l)) return r;
        return null;
    }

    /** Region an dieser Position – nur X/Z (zum Anzeigen beim Herumlaufen) */
    private Region atXZ(Location l) {
        if (l.getWorld() == null) return null;
        var byChunk = index.get(l.getWorld().getName());
        if (byChunk == null) return null;
        List<Region> list = byChunk.get(((long) (l.getBlockX() >> 4) << 32) | ((l.getBlockZ() >> 4) & 0xFFFFFFFFL));
        if (list == null) return null;
        for (Region r : list) if (r.containsXZ(l)) return r;
        return null;
    }

    /** Darf der Spieler hier bauen/abbauen/benutzen? (Mieter oder eingetragener Freund) */
    public boolean canBuild(Player p, Location l) {
        Region r = at(l);
        if (r == null || r.owner == null || restoring.contains(r.id)) return false;
        return r.owner.equals(p.getUniqueId()) || r.trusted.contains(p.getUniqueId()) || clanMember(r, p);
    }

    /** Clan-Hauptquartier: Fläche für den ganzen Clan des Mieters freigegeben? */
    private boolean clanMember(Region r, Player p) {
        String clanId = features.store().global("rent:clan:" + r.id, "");
        if (clanId.isBlank()) return false;
        ClanWars cw = features.get(ClanWars.class);
        return cw != null && cw.cached(p.getUniqueId()).map(c -> c.id().equals(clanId)).orElse(false);
    }

    /** Ist diese Fläche ein Clan-HQ? → Clan-ID oder "" */
    public String clanHq(int regionId) {
        return features.store().global("rent:clan:" + regionId, "");
    }

    public Collection<Region> all() {
        return regions.values();
    }

    private List<Region> ownedBy(UUID u) {
        return regions.values().stream().filter(r -> u.equals(r.owner)).sorted(Comparator.comparingInt(r -> r.id)).toList();
    }

    private void save(Region r) {
        String trusted = String.join(",", r.trusted.stream().map(UUID::toString).toList());
        CrafterAPI.database().update("update we_rentals set owner = ?, rented_at = ?, last_seen = ?, warned = ?, hold = ?, trusted = ? where id = ?",
                r.owner == null ? null : r.owner.toString(), r.rentedAt, r.lastSeen, r.warned ? 1 : 0, r.hold ? 1 : 0, trusted, r.id);
    }

    private CompletableFuture<Integer> insert(String name, Type type, String world, int x1, int y1, int z1, int x2, int y2, int z2, long price) {
        return CrafterAPI.database().update("insert into we_rentals (name, type, world, x1, y1, z1, x2, y2, z2, price) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                name, type.name().toLowerCase(Locale.ROOT), world, Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2), price);
    }

    /** TempestCity: vorbereitete Marktstände/Äcker/Waldstücke einmalig anlegen. */
    private void importDefaults() {
        Hub hub = features.get(Hub.class);
        if (hub == null || !hub.active()) return;
        String world = hub.world().getName();
        String res = "rentals/" + world.toLowerCase(Locale.ROOT) + ".csv";
        if (!plugin.getConfig().getBoolean("rentals.auto-import", true)) return;
        // pro Art nur, wenn es davon in dieser Welt noch keine gibt (spätere Updates bringen z. B. Häuser nach)
        importFile(world, res, null);
    }

    private void importFile(String world, String res, Player feedback) {
        InputStream in = plugin.getResource(res);
        if (in == null) {
            if (feedback != null) feedback.sendMessage(Text.prefixed("<error>Keine vorbereiteten Flächen für diese Welt."));
            return;
        }
        List<CompletableFuture<Integer>> jobs = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] p = line.split(";");
                Type t = Type.parse(p[0]);
                if (t == null || regions.values().stream().anyMatch(rr -> rr.type == t && rr.world.equals(world))) continue;
                jobs.add(insert(p[1], t, world, Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]),
                        Integer.parseInt(p[5]), Integer.parseInt(p[6]), Integer.parseInt(p[7]), 0));
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Mietflächen-Import: " + e.getMessage());
            return;
        }
        if (jobs.isEmpty()) return;
        CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new)).thenCompose(v -> loadAll()).thenRun(() -> {
            plugin.getLogger().info("Mietflächen für " + world + " angelegt: " + jobs.size());
            if (feedback != null) feedback.sendMessage(Text.prefixed("<success>" + jobs.size() + " Mietflächen angelegt."));
        });
    }

    /* ── Mieten / Kündigen ────────────────────────── */

    private void rent(Player p, Region r) {
        if (r.owner != null) {
            p.sendMessage(Text.prefixed("<error>Schon vermietet."));
            return;
        }
        long owned = ownedBy(p.getUniqueId()).stream().filter(o -> o.type == r.type).count();
        if (owned >= maxPerPlayer(r.type)) {
            p.sendMessage(Text.prefixed("<error>Du hast schon " + owned + " " + r.type.label + (owned == 1 ? "" : "e") + " – mehr geht nicht."));
            return;
        }
        long cost = price(r);
        if (!CrafterAPI.economy().map(e -> e.withdraw(p.getUniqueId(), cost)).orElse(false)) {
            p.sendMessage(Text.prefixed("<error>Das kostet " + String.format("%,d", cost) + " Coins."));
            return;
        }
        CityTreasury treasury = features.get(CityTreasury.class);
        if (treasury != null) treasury.taxRent(cost);
        World w = plugin.getServer().getWorld(r.world);
        if (w == null) return;
        try {
            RegionSnapshot.save(w, r.x1, r.y1, r.z1, r.x2, r.y2, r.z2, new File(snapDir, r.id + ".snap"));
        } catch (Exception e) {
            CrafterAPI.economy().ifPresent(eco -> eco.deposit(p.getUniqueId(), cost));
            p.sendMessage(Text.prefixed("<error>Fehler beim Sichern der Fläche – Geld zurück."));
            plugin.getLogger().warning("Snapshot " + r.id + ": " + e);
            return;
        }
        r.owner = p.getUniqueId();
        r.rentedAt = r.lastSeen = System.currentTimeMillis();
        r.warned = r.hold = false;
        r.trusted.clear();
        save(r);
        updateSign(r);
        Story story = features.get(Story.class);
        if (story != null) story.bump(p, "story:rent_" + r.type.name().toLowerCase(Locale.ROOT), 1);
        p.showTitle(net.kyori.adventure.title.Title.title(Text.mm(r.type.color + "<bold>" + r.name),
                Text.mm("<gray>gehört jetzt dir!")));
        p.sendMessage(Text.prefixed("<success>Gemietet: " + r.type.color + r.name + " <gray>(" + r.width() + "×" + r.depth() + "). "
                + "Freunde eintragen: <white>/miete trust <name>"));
        if (r.type == Type.MARKT) p.sendMessage(Text.prefixed("<gray>Tipp: Truhe + Schild mit <white>[Shop]</white> = dein eigener Laden. <white>/shophilfe"));
        if (r.type == Type.ACKER) p.sendMessage(Text.prefixed("<gray>Tipp: Mit einer Hacke wird der Boden zu Ackerland."));
    }

    /** Fläche zurücksetzen & freigeben (Kündigung, Inaktivität, Admin). */
    private void release(Region r, String reason) {
        if (restoring.contains(r.id)) return;
        if (!clanHq(r.id).isBlank()) features.store().setGlobal("rent:clan:" + r.id, "");
        UUID old = r.owner;
        World w = plugin.getServer().getWorld(r.world);
        File snap = new File(snapDir, r.id + ".snap");
        Furniture furniture = features.get(Furniture.class);
        if (furniture != null && w != null) furniture.clear(w, r.x1, r.y1, r.z1, r.x2, r.y2, r.z2);
        Runnable finish = () -> {
            restoring.remove(r.id);
            r.owner = null;
            r.trusted.clear();
            r.warned = r.hold = false;
            r.rentedAt = r.lastSeen = 0;
            save(r);
            snap.delete();
            updateSign(r);
            plugin.getLogger().info("Mietfläche #" + r.id + " (" + r.name + ") freigegeben: " + reason);
        };
        if (w == null) {
            finish.run();
            return;
        }
        restoring.add(r.id);
        // Mieter-Objekte entfernen (Tiere, Rahmen, Rüstungsständer, Items) – Deko der Map bleibt
        for (Entity e : w.getNearbyEntities(new org.bukkit.util.BoundingBox(r.x1, r.y1, r.z1, r.x2 + 1, r.y2 + 1, r.z2 + 1))) {
            if (e instanceof Player) continue;
            Integer tag = e.getPersistentDataContainer().get(entityKey, PersistentDataType.INTEGER);
            if ((tag != null && tag == r.id) || e instanceof Item || e instanceof org.bukkit.entity.ExperienceOrb) e.remove();
        }
        if (snap.exists()) RegionSnapshot.restore(plugin, w, r.x1, r.y1, r.z1, snap, finish);
        else finish.run();
        if (old != null) {
            Player o = plugin.getServer().getPlayer(old);
            if (o != null) o.sendMessage(Text.prefixed("<gray>Deine Mietfläche " + r.name + " wurde freigegeben (" + reason + ")."));
        }
    }

    /* ── Inaktivität ──────────────────────────────── */

    @Override
    public void onLoaded(Player p) {
        touch(p.getUniqueId());
        if (p.hasPermission("crafterteam.rentals.admin")) {
            List<Region> pending = regions.values().stream().filter(r -> r.owner != null && r.warned && !r.hold).toList();
            if (!pending.isEmpty()) {
                p.sendMessage(Text.prefixed("<gold>🏷 " + pending.size() + " Mietfläche(n) werden bald wegen Inaktivität freigegeben. "
                        + "<click:run_command:'/miete admin liste'><yellow>[Anzeigen]</yellow></click>"));
            }
        }
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        touch(e.getPlayer().getUniqueId());
        lastRegion.remove(e.getPlayer().getUniqueId());
        selections.remove(e.getPlayer().getUniqueId());
    }

    private void touch(UUID u) {
        long now = System.currentTimeMillis();
        for (Region r : ownedBy(u)) {
            boolean wasWarned = r.warned || r.hold;
            r.lastSeen = now;
            r.warned = false;
            r.hold = false;
            if (wasWarned) save(r);
        }
        CrafterAPI.database().update("update we_rentals set last_seen = ?, warned = 0, hold = 0 where owner = ?", now, u.toString());
    }

    private void checkExpiry() {
        for (Player p : plugin.getServer().getOnlinePlayers()) touch(p.getUniqueId());
        long now = System.currentTimeMillis(), day = 86_400_000L;
        long expire = expireDays(), warn = warnDays();
        List<Region> warnedNow = new ArrayList<>();
        for (Region r : List.copyOf(regions.values())) {
            if (r.owner == null || r.hold || r.lastSeen <= 0) continue;
            long days = (now - r.lastSeen) / day;
            if (days >= expire) {
                release(r, "Inaktivität (" + days + " Tage)");
                notifyAdmins("<gold>🏷 <white>" + r.name + " <gray>(#" + r.id + ", " + name(r.owner) + ") wurde wegen Inaktivität freigegeben.");
                Discord.post(features, "mieten", "🏷 Mietfläche freigegeben", r.name + " (#" + r.id + ") wegen Inaktivität frei.", 0x95A5A6);
            } else if (days >= expire - warn && !r.warned) {
                r.warned = true;
                save(r);
                warnedNow.add(r);
            }
        }
        for (Region r : warnedNow) {
            long left = Math.max(0, expire - (now - r.lastSeen) / day);
            notifyAdmins("<gold>🏷 <white>" + r.name + " <gray>(#" + r.id + ") von <white>" + name(r.owner)
                    + " <gray>wird in <white>" + left + " Tagen <gray>freigegeben (inaktiv). "
                    + "<click:run_command:'/miete admin halten " + r.id + "'><green>[Behalten]</green></click> "
                    + "<click:run_command:'/miete admin freigeben " + r.id + "'><red>[Jetzt freigeben]</red></click>");
            Discord.post(features, "mieten", "⚠ Mietfläche läuft ab", r.name + " (#" + r.id + ") von " + name(r.owner)
                    + " wird in " + left + " Tagen freigegeben. Ingame: /miete admin halten " + r.id, 0xE74C3C);
        }
    }

    private void notifyAdmins(String msg) {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.hasPermission("crafterteam.rentals.admin")) p.sendMessage(Text.prefixed(msg));
        }
        plugin.getLogger().info(Text.plain(Text.raw(msg)));
    }

    /** Für das Web-Dashboard: alle Flächen als JSON (Typ, Rechteck, Besitzer). */
    public String mapJson() {
        StringBuilder sb = new StringBuilder("{\"world\":\"").append(plugin.getConfig().getString("hub.world", "")).append("\",\"regions\":[");
        boolean first = true;
        for (Region r : List.copyOf(regions.values())) {
            if (!first) sb.append(',');
            first = false;
            String owner = r.owner == null ? "" : name(r.owner).replace("\"", "");
            sb.append("[\"").append(r.type.name().charAt(0)).append("\",").append(r.x1).append(',').append(r.z1).append(',')
                    .append(r.x2).append(',').append(r.z2).append(",\"").append(owner).append("\",\"")
                    .append(r.name.replace("\"", "")).append("\"]");
        }
        return sb.append("]}").toString();
    }

    private String name(UUID u) {
        if (u == null) return "–";
        String n = de.crafterteam.core.util.Names.of(u);
        return n == null ? u.toString().substring(0, 8) : n;
    }

    /* ── Anzeige: Actionbar, Grenzen, Schilder ─────── */

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedBlock()) return;
        Player p = e.getPlayer();
        Region r = atXZ(e.getTo());
        Integer last = lastRegion.get(p.getUniqueId());
        int id = r == null ? -1 : r.id;
        if (last != null && last == id) return;
        lastRegion.put(p.getUniqueId(), id);
        if (r == null) return;
        if (r.owner == null) {
            p.sendActionBar(Text.mm(r.type.color + r.name + " <dark_gray>• <green>frei <dark_gray>• <gold>"
                    + String.format("%,d", price(r)) + " Coins <dark_gray>• <white>/miete mieten"));
        } else {
            p.sendActionBar(Text.mm(r.type.color + r.name + " <dark_gray>• <gray>gehört <white>" + name(r.owner)));
        }
    }

    private void particles() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Integer id = lastRegion.get(p.getUniqueId());
            if (id == null || id < 0) continue;
            Region r = regions.get(id);
            if (r == null || !r.world.equals(p.getWorld().getName())) continue;
            boolean mine = p.getUniqueId().equals(r.owner) || r.trusted.contains(p.getUniqueId());
            Particle.DustOptions dust = new Particle.DustOptions(r.owner == null ? org.bukkit.Color.LIME
                    : mine ? org.bukkit.Color.AQUA : org.bukkit.Color.RED, 1.2f);
            double y = p.getLocation().getY() + 0.3;
            int step = Math.max(1, (r.width() + r.depth()) / 40);
            for (int x = r.x1; x <= r.x2 + 1; x += step) {
                p.spawnParticle(Particle.DUST, x, y, r.z1, 1, dust);
                p.spawnParticle(Particle.DUST, x, y, r.z2 + 1, 1, dust);
            }
            for (int z = r.z1; z <= r.z2 + 1; z += step) {
                p.spawnParticle(Particle.DUST, r.x1, y, z, 1, dust);
                p.spawnParticle(Particle.DUST, r.x2 + 1, y, z, 1, dust);
            }
        }
    }

    /** Schwebendes Schild über jedem Marktstand (frei / Name des Mieters). */
    private void updateSigns() {
        for (Region r : regions.values()) if (r.type == Type.MARKT) updateSign(r);
    }

    private final Map<Integer, String> signText = new java.util.HashMap<>();

    private void updateSign(Region r) {
        if (r.type != Type.MARKT) return;
        World w = plugin.getServer().getWorld(r.world);
        if (w == null || !w.isChunkLoaded(r.cx() >> 4, r.cz() >> 4)) return;
        TextDisplay d = signs.get(r.id);
        boolean fresh = d == null || !d.isValid();
        if (fresh) {
            Location l = new Location(w, r.cx() + 0.5, r.y2 + 0.6, r.cz() + 0.5);
            d = w.spawn(l, TextDisplay.class, t -> {
                t.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                t.setPersistent(false);
                t.setBackgroundColor(org.bukkit.Color.fromARGB(110, 0, 0, 0));
                t.setViewRange(0.35f);
            });
            signs.put(r.id, d);
        }
        String text = (r.owner == null
                ? "<gold>🏷 " + r.name + "\n<green>Zu vermieten\n<yellow>" + String.format("%,d", price(r)) + " Coins"
                : "<gold>🏷 " + r.name + "\n<white>" + name(r.owner));
        if (!text.equals(signText.put(r.id, text)) || fresh) d.text(Text.mm(text)); // nur bei Änderung senden
    }

    /* ── Mieter-Objekte markieren (beim Zurücksetzen entfernen) ── */

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCreature(CreatureSpawnEvent e) {
        if (e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CUSTOM) return;
        Region r = at(e.getLocation());
        if (r != null && r.owner != null) e.getEntity().getPersistentDataContainer().set(entityKey, PersistentDataType.INTEGER, r.id);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) {
        Region r = at(e.getEntity().getLocation());
        if (r != null && r.owner != null) e.getEntity().getPersistentDataContainer().set(entityKey, PersistentDataType.INTEGER, r.id);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent e) {
        Region r = at(e.getEntity().getLocation());
        if (r != null && r.owner != null) e.getEntity().getPersistentDataContainer().set(entityKey, PersistentDataType.INTEGER, r.id);
    }

    /* ── Admin-Auswahl (Zauberstab) ───────────────── */

    private ItemStack wand() {
        ItemStack it = ItemBuilder.of(Material.GOLDEN_SHOVEL).name("<gold><bold>Mietflächen-Stab")
                .lore("<yellow>Linksklick <gray>» Ecke 1", "<yellow>Rechtsklick <gray>» Ecke 2",
                      "<gray>dann <white>/miete erstellen <typ> [preis] [name]").glow(true).build();
        var meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWand(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getItem() == null || e.getClickedBlock() == null) return;
        if (!e.getItem().hasItemMeta() || !e.getItem().getItemMeta().getPersistentDataContainer().has(wandKey)) return;
        Player p = e.getPlayer();
        if (!p.hasPermission("crafterteam.rentals.admin")) return;
        e.setCancelled(true);
        Location[] sel = selections.computeIfAbsent(p.getUniqueId(), u -> new Location[2]);
        int i = e.getAction() == Action.LEFT_CLICK_BLOCK ? 0 : 1;
        sel[i] = e.getClickedBlock().getLocation();
        p.sendMessage(Text.prefixed("<gold>Ecke " + (i + 1) + ": <white>" + sel[i].getBlockX() + " " + sel[i].getBlockY() + " " + sel[i].getBlockZ()
                + (sel[0] != null && sel[1] != null ? " <gray>(" + (Math.abs(sel[0].getBlockX() - sel[1].getBlockX()) + 1) + "×"
                + (Math.abs(sel[0].getBlockZ() - sel[1].getBlockZ()) + 1) + ")" : "")));
    }

    /* ── Menüs ────────────────────────────────────── */

    private void teleport(Player p, Region r) {
        World w = plugin.getServer().getWorld(r.world);
        if (w == null) return;
        Location l;
        if (r.type == Type.MARKT || r.type == Type.HAUS) {
            // vor den Stand / die Haustür stellen (Straßenseite: am nächsten zur Mitte)
            l = new Location(w, r.cx() + 0.5, r.y1 + 2, r.cz() + 0.5);
            l.setY(w.getHighestBlockYAt(l) + 1);
            int[][] dirs = {{0, -(r.depth() / 2 + 2)}, {0, r.depth() / 2 + 2}, {-(r.width() / 2 + 2), 0}, {r.width() / 2 + 2, 0}};
            for (int[] d : dirs) {
                Location c = new Location(w, r.cx() + d[0] + 0.5, 71, r.cz() + d[1] + 0.5);
                if (c.getBlock().getType().isAir() && c.clone().add(0, 1, 0).getBlock().getType().isAir()
                        && !c.clone().add(0, -1, 0).getBlock().getType().isAir()) {
                    l = c;
                    l.setDirection(new org.bukkit.util.Vector(-d[0], 0, -d[1]));
                    break;
                }
            }
        } else {
            l = new Location(w, r.cx() + 0.5, 0, r.cz() + 0.5);
            l.setY(w.getHighestBlockYAt(l) + 1);
        }
        p.teleportAsync(l);
    }

    private final class MainMenu extends Menu {
        MainMenu(Player viewer) {
            super(viewer, "<gold><bold>🏷 Mietflächen</bold></gold>", 6);
        }

        @Override
        protected String background() {
            return "markt";
        }

        @Override
        protected void build() {
            border();
            int[] slots = {28, 29, 31, 33};
            Type[] types = {Type.MARKT, Type.ACKER, Type.WALD, Type.HAUS};
            for (int i = 0; i < types.length; i++) {
                Type t = types[i];
                long free = regions.values().stream().filter(r -> r.type == t && r.owner == null).count();
                long total = regions.values().stream().filter(r -> r.type == t).count();
                button(slots[i], ItemBuilder.of(t.icon).name(t.color + "<bold>" + t.label + (t == Type.MARKT ? "stände" : t == Type.ACKER ? "flächen" : t == Type.HAUS ? "er" : "e"))
                        .lore("<gray>Frei <dark_gray>» <green>" + free + " <gray>von " + total,
                              "<gray>Preis <dark_gray>» <gold>" + String.format("%,d", plugin.price(plugin.getConfig().getLong("rentals.prices." + t.name().toLowerCase(Locale.ROOT), t.defaultPrice))) + " Coins <gray>(einmalig)",
                              "<gray>Max. pro Spieler <dark_gray>» <white>" + maxPerPlayer(t), "",
                              t == Type.MARKT ? "<gray>Verkaufe mit Truhe + [Shop]-Schild" : t == Type.ACKER ? "<gray>Hacke den Boden – baue an, was du willst"
                                      : t == Type.HAUS ? "<gray>Dein Zuhause in TempestCity: Truhen, Bett, einrichten" : "<gray>Holz fällen, Hütte bauen, Tiere halten",
                              "", "<primary>▶ Freie anzeigen").build(), e -> new ListMenu(viewer, t, 0).open());
            }
            List<Region> mine = ownedBy(viewer.getUniqueId());
            button(42, ItemBuilder.of(Material.NAME_TAG).name("<aqua><bold>Meine Flächen")
                    .lore("<gray>Du hast <white>" + mine.size(), "", "<primary>▶ Öffnen").build(), e -> new MineMenu(viewer).open());
            closeButton(49);
            item(40, ItemBuilder.of(Material.CLOCK).name("<yellow>Wichtig")
                    .lore("<gray>Mietflächen gehören dir einmalig bezahlt,", "<gray>solange du aktiv bist.",
                          "<red>Nach " + expireDays() + " Tagen ohne Login <gray>wird die Fläche",
                          "<gray>zurückgesetzt und neu vermietet.").build());
            fill();
        }
    }

    private final class ListMenu extends Menu {
        private final Type type;
        private final int page;

        ListMenu(Player viewer, Type type, int page) {
            super(viewer, type.color + "<bold>" + type.label + " – frei", 6);
            this.type = type;
            this.page = page;
        }

        @Override
        protected void build() {
            Location me = viewer.getLocation();
            List<Region> free = regions.values().stream().filter(r -> r.type == type && r.owner == null)
                    .sorted(Comparator.comparingDouble(r -> r.world.equals(me.getWorld().getName())
                            ? Math.hypot(r.cx() - me.getX(), r.cz() - me.getZ()) : 1e9)).toList();
            int per = 45;
            for (int i = 0; i < per && page * per + i < free.size(); i++) {
                Region r = free.get(page * per + i);
                int dist = r.world.equals(me.getWorld().getName()) ? (int) Math.hypot(r.cx() - me.getX(), r.cz() - me.getZ()) : -1;
                button(i, ItemBuilder.of(type.icon).name(type.color + r.name)
                        .lore("<gray>Größe <dark_gray>» <white>" + r.width() + "×" + r.depth(),
                              "<gray>Preis <dark_gray>» <gold>" + String.format("%,d", price(r)) + " Coins",
                              dist >= 0 ? "<gray>Entfernung <dark_gray>» <white>" + dist + " Blöcke" : "", "",
                              "<yellow>Linksklick <gray>» hinteleportieren", "<yellow>Shift-Klick <gray>» direkt mieten").build(), e -> {
                    if (e.isShiftClick()) {
                        rent(viewer, r);
                        viewer.closeInventory();
                    } else {
                        viewer.closeInventory();
                        teleport(viewer, r);
                    }
                });
            }
            if (page > 0) button(45, ItemBuilder.of(Material.ARROW).name("<white>« Zurück").build(), e -> new ListMenu(viewer, type, page - 1).open());
            button(49, ItemBuilder.of(Material.BARRIER).name("<red>Übersicht").build(), e -> new MainMenu(viewer).open());
            if ((page + 1) * per < free.size()) button(53, ItemBuilder.of(Material.ARROW).name("<white>Weiter »").build(), e -> new ListMenu(viewer, type, page + 1).open());
            if (free.isEmpty()) item(22, ItemBuilder.of(Material.BARRIER).name("<red>Gerade nichts frei").build());
        }
    }

    private final class MineMenu extends Menu {
        MineMenu(Player viewer) {
            super(viewer, "<aqua><bold>Meine Mietflächen", 6);
        }

        @Override
        protected String background() {
            return "rent";
        }

        @Override
        protected void build() {
            border();
            List<Region> mine = ownedBy(viewer.getUniqueId());
            int[] slots = {28, 29, 30, 31, 32, 33, 34};
            for (int i = 0; i < mine.size() && i < slots.length; i++) {
                Region r = mine.get(i);
                List<String> friends = r.trusted.stream().map(Rentals.this::name).toList();
                button(slots[i], ItemBuilder.of(r.type.icon).name(r.type.color + r.name)
                        .lore("<gray>Größe <dark_gray>» <white>" + r.width() + "×" + r.depth(),
                              "<gray>Freunde <dark_gray>» <white>" + (friends.isEmpty() ? "–" : String.join(", ", friends)), "",
                              "<yellow>Klick <gray>» hinteleportieren", "<red>Shift-Rechtsklick <gray>» kündigen (wird zurückgesetzt!)").build(), e -> {
                    if (e.getClick() == org.bukkit.event.inventory.ClickType.SHIFT_RIGHT) {
                        viewer.closeInventory();
                        viewer.sendMessage(Text.prefixed("<red>Wirklich kündigen? Alles darin wird zurückgesetzt. "
                                + "<click:run_command:'/miete kuendigen " + r.id + "'><red><bold>[Ja, kündigen]</bold></red></click>"));
                    } else {
                        viewer.closeInventory();
                        teleport(viewer, r);
                    }
                });
            }
            if (mine.isEmpty()) item(31, ItemBuilder.of(Material.BARRIER).name("<gray>Du hast noch nichts gemietet").build());
            button(49, ItemBuilder.of(Material.ARROW).name("<white>« Übersicht").build(), e -> new MainMenu(viewer).open());
            fill();
        }
    }

    /* ── Befehle ──────────────────────────────────── */

    @Override
    public void commands(Commands reg) {
        Cmd.player(reg, "miete", List.of("mieten", "rent", "markt"), "Marktstände, Äcker & Waldstücke mieten", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            boolean admin = p.hasPermission("crafterteam.rentals.admin");
            switch (sub) {
                case "" -> new MainMenu(p).open();
                case "info" -> {
                    Region r = atXZ(p.getLocation());
                    if (r == null) { p.sendMessage(Text.prefixed("<gray>Hier ist keine Mietfläche.")); return; }
                    p.sendMessage(Text.prefixed(r.type.color + r.name + " <dark_gray>(#" + r.id + ") <gray>" + r.width() + "×" + r.depth()
                            + " · " + (r.owner == null ? "<green>frei · " + String.format("%,d", price(r)) + " Coins" : "<white>" + name(r.owner))));
                }
                case "mieten", "kaufen" -> {
                    Region r = atXZ(p.getLocation());
                    if (r == null) { p.sendMessage(Text.prefixed("<error>Stell dich auf eine freie Fläche (oder /miete).")); return; }
                    rent(p, r);
                }
                case "kuendigen", "kündigen" -> {
                    Region r = a.length > 1 ? regions.get(parseInt(a[1])) : atXZ(p.getLocation());
                    if (r == null || !p.getUniqueId().equals(r.owner)) { p.sendMessage(Text.prefixed("<error>Das ist nicht deine Fläche.")); return; }
                    release(r, "gekündigt");
                    p.sendMessage(Text.prefixed("<gray>Gekündigt – die Fläche wird zurückgesetzt."));
                }
                case "trust", "untrust" -> {
                    Region r = atXZ(p.getLocation());
                    if (r == null || !p.getUniqueId().equals(r.owner)) { p.sendMessage(Text.prefixed("<error>Stell dich auf deine Fläche.")); return; }
                    if (a.length < 2) { p.sendMessage(Text.prefixed("<gray>/miete " + sub + " <name>")); return; }
                    var target = plugin.getServer().getOfflinePlayerIfCached(a[1]);
                    if (target == null) { p.sendMessage(Text.prefixed("<error>Spieler unbekannt.")); return; }
                    if (sub.equals("trust")) r.trusted.add(target.getUniqueId()); else r.trusted.remove(target.getUniqueId());
                    save(r);
                    p.sendMessage(Text.prefixed("<success>" + a[1] + (sub.equals("trust") ? " darf jetzt mitbauen." : " darf nicht mehr mitbauen.")));
                }
                case "clan", "hq" -> {
                    Region r = atXZ(p.getLocation());
                    if (r == null || !p.getUniqueId().equals(r.owner)) { p.sendMessage(Text.prefixed("<error>Stell dich auf deine Fläche.")); return; }
                    ClanWars cw = features.get(ClanWars.class);
                    var clan = cw == null ? java.util.Optional.<de.crafterteam.gameplay.network.NetworkClans.NetClan>empty() : cw.cached(p.getUniqueId());
                    if (!clanHq(r.id).isBlank()) {
                        features.store().setGlobal("rent:clan:" + r.id, "");
                        p.sendMessage(Text.prefixed("<gray>" + r.name + " ist kein Clan-HQ mehr."));
                    } else if (clan.isEmpty()) {
                        p.sendMessage(Text.prefixed("<error>Du bist in keinem Clan."));
                    } else {
                        features.store().setGlobal("rent:clan:" + r.id, clan.get().id());
                        p.sendMessage(Text.prefixed("<success>" + r.name + " ist jetzt das <gold>Clan-HQ</gold> von [" + clan.get().tag()
                                + "] – alle Mitglieder dürfen mitbauen."));
                    }
                }
                case "liste" -> new MineMenu(p).open();
                case "wand", "stab" -> {
                    if (!admin) return;
                    p.getInventory().addItem(wand());
                }
                case "erstellen" -> {
                    if (!admin) return;
                    Location[] sel = selections.get(p.getUniqueId());
                    if (sel == null || sel[0] == null || sel[1] == null || a.length < 2) {
                        p.sendMessage(Text.prefixed("<gray>/miete wand → 2 Ecken → <white>/miete erstellen <markt|acker|wald|haus|flaeche> [preis] [name]"));
                        return;
                    }
                    Type t = Type.parse(a[1]);
                    if (t == null) { p.sendMessage(Text.prefixed("<error>Typ: markt, acker, wald, haus, flaeche")); return; }
                    long price = a.length > 2 ? parseLong(a[2]) : 0;
                    String name = a.length > 3 ? String.join(" ", java.util.Arrays.copyOfRange(a, 3, a.length))
                            : t.label + " " + (regions.values().stream().filter(r -> r.type == t).count() + 1);
                    Location c1 = sel[0], c2 = sel[1];
                    int y1 = Math.min(c1.getBlockY(), c2.getBlockY()), y2 = Math.max(c1.getBlockY(), c2.getBlockY());
                    if (y2 - y1 < 4) { y1 -= 3; y2 += 25; } // flache Auswahl → nach oben/unten erweitern
                    insert(name, t, c1.getWorld().getName(), c1.getBlockX(), y1, c1.getBlockZ(), c2.getBlockX(), y2, c2.getBlockZ(), price)
                            .thenCompose(v -> loadAll())
                            .thenRun(() -> p.sendMessage(Text.prefixed("<success>Mietfläche „" + name + "“ angelegt.")));
                }
                case "loeschen", "löschen" -> {
                    if (!admin) return;
                    Region r = a.length > 1 ? regions.get(parseInt(a[1])) : atXZ(p.getLocation());
                    if (r == null) { p.sendMessage(Text.prefixed("<error>Keine Fläche gefunden.")); return; }
                    if (r.owner != null) { p.sendMessage(Text.prefixed("<error>Noch vermietet – erst /miete admin freigeben " + r.id)); return; }
                    CrafterAPI.database().update("delete from we_rentals where id = ?", r.id);
                    remove(r);
                    p.sendMessage(Text.prefixed("<success>Mietfläche gelöscht."));
                }
                case "import" -> {
                    if (!admin) return;
                    Hub hub = features.get(Hub.class);
                    if (hub == null || !hub.active()) { p.sendMessage(Text.prefixed("<error>Keine Spawn-Welt.")); return; }
                    if (regions.values().stream().anyMatch(r -> r.world.equals(hub.world().getName()))) {
                        p.sendMessage(Text.prefixed("<error>In dieser Welt gibt es schon Mietflächen – Import nur in leere Welten."));
                        return;
                    }
                    importFile(hub.world().getName(), "rentals/" + hub.world().getName().toLowerCase(Locale.ROOT) + ".csv", p);
                }
                case "admin" -> {
                    if (!admin) return;
                    adminCommand(p, a);
                }
                default -> p.sendMessage(Text.mm("""
                        <gold><bold>🏷 /miete</bold></gold>
                        <yellow>/miete <gray>– Menü (frei, meine Flächen)
                        <yellow>/miete mieten <gray>– Fläche unter dir mieten
                        <yellow>/miete info <gray>– wem gehört das?
                        <yellow>/miete trust|untrust <name> <gray>– Freunde mitbauen lassen
                        <yellow>/miete clan <gray>– Fläche zum Clan-HQ machen (ganzer Clan baut mit)
                        <yellow>/miete kuendigen <gray>– zurückgeben (wird zurückgesetzt)"""
                        + (admin ? """

                        <red>Admin: <yellow>/miete wand · erstellen <typ> [preis] [name] · loeschen [id] · import
                        <yellow>/miete admin liste · halten <id> · freigeben <id>""" : "")));
            }
        });
    }

    private void adminCommand(Player p, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "liste";
        switch (sub) {
            case "halten", "behalten" -> {
                Region r = a.length > 2 ? regions.get(parseInt(a[2])) : null;
                if (r == null) return;
                r.hold = true;
                save(r);
                p.sendMessage(Text.prefixed("<success>" + r.name + " wird nicht gelöscht <gray>(bis der Mieter wieder online war und erneut inaktiv wird)."));
            }
            case "freigeben" -> {
                Region r = a.length > 2 ? regions.get(parseInt(a[2])) : null;
                if (r == null || r.owner == null) return;
                release(r, "Admin " + p.getName());
                p.sendMessage(Text.prefixed("<success>" + r.name + " wird zurückgesetzt und freigegeben."));
            }
            default -> {
                long now = System.currentTimeMillis(), day = 86_400_000L;
                List<Region> list = regions.values().stream().filter(r -> r.owner != null)
                        .sorted(Comparator.comparingLong(r -> r.lastSeen)).limit(20).toList();
                StringBuilder sb = new StringBuilder("<gold><bold>🏷 Mietflächen – am längsten inaktiv</bold></gold>");
                for (Region r : list) {
                    long days = (now - r.lastSeen) / day;
                    sb.append("\n").append(r.hold ? "<green>🛡 " : r.warned ? "<red>⚠ " : "<gray>· ").append("<white>#").append(r.id).append(" ")
                            .append(r.name).append(" <gray>").append(name(r.owner)).append(" – ").append(days).append(" Tage ")
                            .append("<click:run_command:'/miete admin halten ").append(r.id).append("'><green>[Behalten]</green></click> ")
                            .append("<click:run_command:'/miete admin freigeben ").append(r.id).append("'><red>[Freigeben]</red></click>");
                }
                if (list.isEmpty()) sb.append("\n<gray>Nichts vermietet.");
                p.sendMessage(Text.mm(sb.toString()));
            }
        }
    }

    private static int parseInt(String s) {
        try { return Integer.parseInt(s.replace("#", "")); } catch (NumberFormatException e) { return -1; }
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s.replace(".", "")); } catch (NumberFormatException e) { return 0; }
    }

    public void disable() {
        signs.values().forEach(Entity::remove);
        signs.clear();
    }

    /** Für die Anzeige: hat der Spieler irgendwo eine Fläche? */
    /** Mitte einer Fläche (Bodenhöhe = y1) */
    public Location center(int id) {
        Region r = regions.get(id);
        World w = r == null ? null : plugin.getServer().getWorld(r.world);
        return w == null ? null : new Location(w, (r.x1 + r.x2) / 2.0 + 0.5, r.y1, (r.z1 + r.z2) / 2.0 + 0.5);
    }

    /** Fläche an dieser Stelle (nur X/Z) → ID oder -1 */
    public int idAt(Location l) {
        Region r = atXZ(l);
        return r == null ? -1 : r.id;
    }

    public UUID ownerOf(int id) {
        Region r = regions.get(id);
        return r == null ? null : r.owner;
    }

    public String typeOf(int id) {
        Region r = regions.get(id);
        return r == null ? "" : r.type.name();
    }

    /** Alle Häuser/Flächen eines Typs, die vermietet sind */
    public List<Integer> rented(String type) {
        List<Integer> l = new java.util.ArrayList<>();
        for (Region r : regions.values()) if (r.owner != null && r.type.name().equals(type)) l.add(r.id);
        return l;
    }

    public String nameOf(int id) {
        Region r = regions.get(id);
        return r == null ? "#" + id : r.name;
    }

    public Set<Integer> idsOf(UUID u) {
        Set<Integer> s = new HashSet<>();
        for (Region r : ownedBy(u)) s.add(r.id);
        return s;
    }
}
