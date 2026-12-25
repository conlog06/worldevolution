package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Door;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 🧱 Block-Log für Stadt & Spawn-Stadt (nur Team): {@code /wecheck} zeigt per Klick, wer hier gebaut hat,
 * {@code /werollback <spieler> <zeit> [radius]} macht Änderungen rückgängig (mit Vorschau & {@code zurueck}).
 * Kisteninhalte werden nicht protokolliert und kommen beim Rollback nicht zurück.
 */
public final class BlockLog implements Feature, Listener {

    private record Entry(long at, String uuid, String world, int x, int y, int z, String before, String after) {}

    private record Undo(Location at, BlockData data) {}

    private record Plan(Map<Location, String[]> blocks, String who, long until) {}

    private final GameplayPlugin plugin;
    private final Features features;
    private final ConcurrentLinkedQueue<Entry> queue = new ConcurrentLinkedQueue<>();
    private final Set<UUID> inspect = new HashSet<>();
    private final Map<UUID, Plan> plans = new HashMap<>();
    private final Map<UUID, List<Undo>> last = new HashMap<>();

    public BlockLog(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        var db = CrafterAPI.database();
        db.update("""
                create table if not exists we_blocks (
                    id bigint auto_increment primary key,
                    at bigint not null,
                    uuid char(36) not null,
                    world varchar(48) not null,
                    x int not null,
                    y int not null,
                    z int not null,
                    before_data varchar(400) not null,
                    after_data varchar(400) not null,
                    index i_pos (world, x, z, y),
                    index i_who (uuid, at),
                    index i_at (at)
                ) engine=InnoDB default charset=utf8mb4
                """).thenCompose(i -> db.update("delete from we_blocks where at < ?",
                        System.currentTimeMillis() - plugin.getConfig().getLong("block-log.keep-days", 30) * 86_400_000L))
                .thenRun(() -> plugin.getLogger().info("Block-Log bereit ✔"))
                .exceptionally(ex -> { plugin.getLogger().warning("Block-Log: " + ex); return null; });
        plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, this::flush, 100L, 100L);
    }

    @Override
    public void disable() { flush(); }

    private synchronized void flush() {
        while (!queue.isEmpty()) {
            List<Object> args = new ArrayList<>();
            StringBuilder sql = new StringBuilder("insert into we_blocks (at, uuid, world, x, y, z, before_data, after_data) values ");
            int n = 0;
            for (Entry e; n < 200 && (e = queue.poll()) != null; n++) {
                sql.append(n == 0 ? "" : ", ").append("(?, ?, ?, ?, ?, ?, ?, ?)");
                java.util.Collections.addAll(args, e.at(), e.uuid(), e.world(), e.x(), e.y(), e.z(), cut(e.before()), cut(e.after()));
            }
            if (n > 0) CrafterAPI.database().update(sql.toString(), args.toArray())
                    .exceptionally(ex -> { plugin.getLogger().warning("Block-Log: " + ex); return 0; });
        }
    }

    private static String cut(String s) { return s.length() > 400 ? s.substring(0, s.indexOf('[')) : s; }

    private boolean watched(World w) {
        if (w.equals(plugin.cityWorld())) return true;
        Hub hub = features.get(Hub.class);
        return hub != null && w.equals(hub.world());
    }

    private void add(Player p, Location l, String before, String after) {
        if (before.equals(after)) return;
        queue.add(new Entry(System.currentTimeMillis(), p.getUniqueId().toString(), l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ(), before, after));
    }

    private static final String AIR = "minecraft:air";

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!watched(b.getWorld())) return;
        add(e.getPlayer(), b.getLocation(), b.getBlockData().getAsString(), AIR);
        Block half = otherHalf(b); // Türen, Betten & hohe Pflanzen verschwinden komplett
        if (half != null) add(e.getPlayer(), half.getLocation(), half.getBlockData().getAsString(), AIR);
    }

    private static Block otherHalf(Block b) {
        BlockData d = b.getBlockData();
        Block o = null;
        if (d instanceof Door || d instanceof Bisected && !b.getType().isOccluding() && !org.bukkit.Tag.STAIRS.isTagged(b.getType()) && !org.bukkit.Tag.TRAPDOORS.isTagged(b.getType()))
            o = b.getRelative(((Bisected) d).getHalf() == Bisected.Half.TOP ? BlockFace.DOWN : BlockFace.UP);
        else if (d instanceof Bed bed) o = b.getRelative(bed.getPart() == Bed.Part.HEAD ? bed.getFacing().getOppositeFace() : bed.getFacing());
        return o != null && o.getType() == b.getType() ? o : null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!watched(e.getBlock().getWorld())) return;
        if (e instanceof BlockMultiPlaceEvent m) {
            for (BlockState s : m.getReplacedBlockStates()) add(e.getPlayer(), s.getLocation(), s.getBlockData().getAsString(), s.getBlock().getBlockData().getAsString());
        } else add(e.getPlayer(), e.getBlock().getLocation(), e.getBlockReplacedState().getBlockData().getAsString(), e.getBlock().getBlockData().getAsString());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEmpty(PlayerBucketEmptyEvent e) {
        if (watched(e.getBlock().getWorld())) add(e.getPlayer(), e.getBlock().getLocation(), e.getBlock().getBlockData().getAsString(),
                e.getBucket() == Material.LAVA_BUCKET ? "minecraft:lava" : "minecraft:water");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent e) {
        if (watched(e.getBlock().getWorld())) add(e.getPlayer(), e.getBlock().getLocation(), e.getBlock().getBlockData().getAsString(), AIR);
    }

    /* ── Nachschauen ── */

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent e) {
        if (e.getClickedBlock() == null || e.getHand() != EquipmentSlot.HAND || !inspect.contains(e.getPlayer().getUniqueId())) return;
        if (e.getAction() != Action.LEFT_CLICK_BLOCK && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        e.setCancelled(true);
        Block b = e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getPlayer().isSneaking() ? e.getClickedBlock().getRelative(e.getBlockFace()) : e.getClickedBlock();
        Player p = e.getPlayer();
        flush();
        CrafterAPI.database().query("select at, uuid, before_data, after_data from we_blocks where world = ? and x = ? and y = ? and z = ? order by id desc limit 8", rs -> {
            List<String> l = new ArrayList<>();
            while (rs.next()) {
                boolean broke = rs.getString(4).equals(AIR);
                String n = org.bukkit.Bukkit.getOfflinePlayer(UUID.fromString(rs.getString(2))).getName();
                l.add("<dark_gray>" + PlotMarket.date(rs.getLong(1)) + "</dark_gray> <white>" + n + "</white> " + (broke ? "<red>– " + mat(rs.getString(3)) : "<green>+ " + mat(rs.getString(4))));
            }
            return l;
        }, b.getWorld().getName(), b.getX(), b.getY(), b.getZ()).thenAccept(l -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            p.sendMessage(Text.raw("<gold>🧱 " + b.getX() + " / " + b.getY() + " / " + b.getZ() + "</gold> <gray>" + b.getType().name().toLowerCase()));
            if (l.isEmpty()) p.sendMessage(Text.raw("<gray>Keine Einträge."));
            l.forEach(x -> p.sendMessage(Text.raw(x)));
        }));
    }

    private static String mat(String data) {
        String s = data.contains("[") ? data.substring(0, data.indexOf('[')) : data;
        return s.replace("minecraft:", "");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        inspect.remove(e.getPlayer().getUniqueId());
        plans.remove(e.getPlayer().getUniqueId());
        last.remove(e.getPlayer().getUniqueId());
    }

    /* ── Rollback ── */

    static long duration(String s) {
        var m = java.util.regex.Pattern.compile("(\\d{1,4})([mhdMHD])").matcher(s);
        if (!m.matches()) return -1;
        return Long.parseLong(m.group(1)) * switch (m.group(2).toLowerCase()) { case "m" -> 60_000L; case "h" -> 3_600_000L; default -> 86_400_000L; };
    }

    /** Alle Änderungen eines Spielers: Ort → {Zustand davor, letzter Zustand durch ihn} */
    private java.util.concurrent.CompletableFuture<Map<Location, String[]>> changes(UUID who, long since, Location c, int radius) {
        World w = c.getWorld();
        return CrafterAPI.database().query("select x, y, z, before_data, after_data from we_blocks where uuid = ? and at > ? and world = ? "
                + "and x between ? and ? and z between ? and ? order by id asc limit 50000", rs -> {
            Map<Location, String[]> m = new LinkedHashMap<>();
            while (rs.next()) {
                Location l = new Location(w, rs.getInt(1), rs.getInt(2), rs.getInt(3));
                String[] v = m.get(l);
                if (v == null) m.put(l, new String[]{rs.getString(4), rs.getString(5)}); // älteste Änderung zuerst
                else v[1] = rs.getString(5);
            }
            return m;
        }, who.toString(), since, w.getName(), c.getBlockX() - radius, c.getBlockX() + radius, c.getBlockZ() - radius, c.getBlockZ() + radius);
    }

    /** Selbsttest: zwei Änderungen am selben Block + eine Tür speichern, lesen und zurücksetzen */
    java.util.concurrent.CompletableFuture<Boolean> selfTest(World w) {
        UUID u = new UUID(0, 2);
        Location a = new Location(w, 5, w.getMaxHeight() - 4, 5), b = a.clone().add(1, 0, 0);
        String stairs = "minecraft:oak_stairs[facing=east,half=top,shape=straight,waterlogged=false]";
        a.getBlock().setType(Material.GOLD_BLOCK, false);
        b.getBlock().setType(Material.AIR, false);
        for (String[] x : new String[][]{{stairs, AIR}, {AIR, "minecraft:gold_block"}})
            queue.add(new Entry(System.currentTimeMillis(), u.toString(), w.getName(), a.getBlockX(), a.getBlockY(), a.getBlockZ(), x[0], x[1]));
        queue.add(new Entry(System.currentTimeMillis(), u.toString(), w.getName(), b.getBlockX(), b.getBlockY(), b.getBlockZ(), "minecraft:stone", AIR));
        flush();
        var later = java.util.concurrent.CompletableFuture.delayedExecutor(2, java.util.concurrent.TimeUnit.SECONDS);
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> null, later).thenCompose(x -> changes(u, 0, a, 10)).thenApplyAsync(m -> {
            int done = reset(new ArrayList<>(m.entrySet()), new int[]{0, 0}, new ArrayList<>(), 100);
            boolean ok = m.size() == 2 && done == 2 && a.getBlock().getBlockData().getAsString().equals(stairs) && b.getBlock().getType() == Material.STONE;
            a.getBlock().setType(Material.AIR, false);
            b.getBlock().setType(Material.AIR, false);
            CrafterAPI.database().update("delete from we_blocks where uuid = ?", u.toString());
            return ok;
        }, r -> plugin.getServer().getScheduler().runTask(plugin, r));
    }

    /** Bis zu max Blöcke zurücksetzen; i = {nächster Index, übersprungen}. @return zurückgesetzte Blöcke */
    private int reset(List<Map.Entry<Location, String[]>> list, int[] i, List<Undo> undo, int max) {
        int done = 0;
        for (int n = 0; n < max && i[0] < list.size(); n++) {
            var e = list.get(i[0]++);
            Block b = e.getKey().getBlock();
            // inzwischen von jemand anderem geändert? → nicht anfassen
            if (!mat(b.getBlockData().getAsString()).equals(mat(e.getValue()[1])) && !(b.isEmpty() && e.getValue()[1].equals(AIR))) { i[1]++; continue; }
            BlockData old = b.getBlockData();
            try {
                b.setBlockData(plugin.getServer().createBlockData(e.getValue()[0]), false);
                undo.add(new Undo(e.getKey(), old));
                done++;
            } catch (IllegalArgumentException ex) { i[1]++; }
        }
        return done;
    }

    private void plan(Player p, String who, long time, int radius) {
        OfflinePlayer o = plugin.getServer().getOfflinePlayerIfCached(who);
        if (o == null) { p.sendMessage(Text.raw("<red>Spieler unbekannt.")); return; }
        if (!watched(p.getWorld())) { p.sendMessage(Text.raw("<red>Nur in der Citybuild-Welt und der Spawn-Stadt.")); return; }
        flush();
        Location c = p.getLocation();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> changes(o.getUniqueId(), System.currentTimeMillis() - time, c, radius)
                .thenAccept(m -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (m.isEmpty()) { p.sendMessage(Text.raw("<gray>Nichts gefunden, was rückgängig zu machen wäre.")); return; }
                    plans.put(p.getUniqueId(), new Plan(m, o.getName(), System.currentTimeMillis() + 60_000));
                    p.sendMessage(Text.raw("<gold>🧱 Rollback:</gold> <white>" + m.size() + "</white> <gray>Blöcke von</gray> <white>" + o.getName()
                            + "</white> <gray>im Umkreis von " + radius + ".</gray> <click:run_command:'/werollback bestaetigen'><green><bold>[Ausführen]</bold></green></click>"));
                })), 10L);
    }

    private void run(Player p) {
        Plan plan = plans.remove(p.getUniqueId());
        if (plan == null || plan.until() < System.currentTimeMillis()) { p.sendMessage(Text.raw("<gray>Kein Rollback vorbereitet: /werollback [spieler] [zeit] [radius]")); return; }
        List<Map.Entry<Location, String[]>> list = new ArrayList<>(plan.blocks().entrySet());
        list.sort(java.util.Comparator.comparingInt(e -> e.getKey().getBlockY())); // von unten nach oben
        List<Undo> undo = new ArrayList<>();
        int[] i = {0, 0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            reset(list, i, undo, 250);
            if (i[0] < list.size()) return;
            task.cancel();
            last.put(p.getUniqueId(), undo);
            p.sendMessage(Text.raw("<green>🧱 Fertig:</green> <white>" + undo.size() + "</white> <gray>Blöcke zurückgesetzt, " + i[1] + " übersprungen (seitdem verändert).</gray> "
                    + "<click:run_command:'/werollback zurueck'><yellow>[Doch nicht]</yellow></click>"));
            Ledger.log("rollback", p.getUniqueId(), null, 0, undo.size() + " Blöcke von " + plan.who());
        }, 1L, 1L);
    }

    private void back(Player p) {
        List<Undo> l = last.remove(p.getUniqueId());
        if (l == null) { p.sendMessage(Text.raw("<gray>Nichts zum Zurücknehmen.")); return; }
        for (Undo u : l) u.at().getBlock().setBlockData(u.data(), false);
        p.sendMessage(Text.raw("<green>Rollback zurückgenommen (" + l.size() + " Blöcke)."));
    }

    @Override
    public void commands(Commands r) {
        Cmd.register(r, "wecheck", List.of("blockcheck"), "Block-Log: wer hat hier gebaut? (an/aus)", "crafterteam.blocklog.admin", (s, a) -> {
            if (!(s instanceof Player p)) return;
            boolean on = inspect.add(p.getUniqueId());
            if (!on) inspect.remove(p.getUniqueId());
            p.sendMessage(Text.raw(on ? "<green>🧱 Block-Prüfung an.</green> <gray>Klicke auf Blöcke (Schleichen + Rechtsklick = Platz davor)." : "<gray>🧱 Block-Prüfung aus."));
        });
        Cmd.register(r, "werollback", List.of(), "Bauänderungen zurücksetzen: /werollback <spieler> <30m|2h|3d> [radius]", "crafterteam.blocklog.admin", (s, a) -> {
            if (!(s instanceof Player p)) return;
            if (a.length > 0 && a[0].equals("bestaetigen")) { run(p); return; }
            if (a.length > 0 && a[0].equals("zurueck")) { back(p); return; }
            long t = a.length < 2 ? -1 : duration(a[1]);
            if (t <= 0) { p.sendMessage(Text.raw("<gray>/werollback [spieler] [30m|2h|3d] [radius]")); return; }
            int rad = a.length > 2 && a[2].matches("\\d{1,3}") ? Math.clamp(Integer.parseInt(a[2]), 1, 200) : 30;
            plan(p, a[0], t, rad);
        });
    }
}
