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

    private void plan(Player p, String who, long time, int radius) {
        OfflinePlayer o = plugin.getServer().getOfflinePlayerIfCached(who);
        if (o == null) { p.sendMessage(Text.raw("<red>Spieler unbekannt.")); return; }
        if (!watched(p.getWorld())) { p.sendMessage(Text.raw("<red>Nur in der Citybuild-Welt und der Spawn-Stadt.")); return; }
        flush();
        Location c = p.getLocation();
        World w = c.getWorld();
        // älteste Änderung zuerst: before = Zustand davor, after = letzter Stand durch diesen Spieler
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> CrafterAPI.database().query("select x, y, z, before_data, after_data from we_blocks where uuid = ? and at > ? and world = ? "
                + "and x between ? and ? and z between ? and ? order by id asc limit 50000", rs -> {
            Map<Location, String[]> m = new LinkedHashMap<>();
            while (rs.next()) {
                Location l = new Location(w, rs.getInt(1), rs.getInt(2), rs.getInt(3));
                String[] v = m.get(l);
                if (v == null) m.put(l, new String[]{rs.getString(4), rs.getString(5)});
                else v[1] = rs.getString(5);
            }
            return m;
        }, o.getUniqueId().toString(), System.currentTimeMillis() - time, w.getName(), c.getBlockX() - radius, c.getBlockX() + radius, c.getBlockZ() - radius, c.getBlockZ() + radius)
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
            for (int n = 0; n < 250 && i[0] < list.size(); n++) {
                var e = list.get(i[0]++);
                Block b = e.getKey().getBlock();
                // inzwischen von jemand anderem geändert? → nicht anfassen
                if (!mat(b.getBlockData().getAsString()).equals(mat(e.getValue()[1])) && !(b.isEmpty() && e.getValue()[1].equals(AIR))) { i[1]++; continue; }
                undo.add(new Undo(e.getKey(), b.getBlockData()));
                try {
                    b.setBlockData(plugin.getServer().createBlockData(e.getValue()[0]), false);
                } catch (IllegalArgumentException ex) { i[1]++; }
            }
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
