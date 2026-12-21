package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.VoidGenerator;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🌀 Labyrinth mit Fallen ({@code /labyrinth}): jede Woche neu generiert (eigene Void-Welt). Hecken-Wände, versteckte
 * Druckplatten-Fallen (Blindheit, Langsamkeit, zurück zum Start), Ziel = Leuchtfeuer. Bestzeiten pro Woche.
 */
public final class Maze implements Feature, Listener {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final int CELLS = 21, Y = 64;

    private final GameplayPlugin plugin;
    private final Features features;
    private World world;
    private final Map<UUID, Long> runs = new ConcurrentHashMap<>();

    public Maze(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private static String week() {
        LocalDate d = LocalDate.now(ZONE);
        return d.get(IsoFields.WEEK_BASED_YEAR) + "w" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            world = plugin.ensureGenerator(new WorldCreator(plugin.getConfig().getString("minigames.maze-world", "crafter_maze")).generator(new VoidGenerator()), VoidGenerator.class);
            if (world == null) return;
            world.setTime(6000);
            world.setStorm(false);
            check();
        }, 20L * 15);
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            check();
            if (world != null) world.setTime(6000);
        }, 20L * 600, 20L * 600);
    }

    private void check() {
        if (world != null && !week().equals(features.store().global("maze:week", ""))) build();
    }

    private Location start() {
        return new Location(world, 1.5 + 2, Y + 1, 1.5 + 2, -45, 0);
    }

    /** Labyrinth per Tiefensuche (Recursive Backtracker), Seed = Woche */
    private void build() {
        Random r = new Random(week().hashCode() * 31L + 9);
        int size = CELLS * 2 + 1;
        boolean[][] open = new boolean[size][size];
        boolean[][] seen = new boolean[CELLS][CELLS];
        Deque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{0, 0});
        seen[0][0] = true;
        open[1][1] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!stack.isEmpty()) {
            int[] c = stack.peek();
            List<int[]> next = new ArrayList<>();
            for (int[] d : dirs) {
                int nx = c[0] + d[0], nz = c[1] + d[1];
                if (nx >= 0 && nz >= 0 && nx < CELLS && nz < CELLS && !seen[nx][nz]) next.add(new int[]{nx, nz, d[0], d[1]});
            }
            if (next.isEmpty()) { stack.pop(); continue; }
            int[] n = next.get(r.nextInt(next.size()));
            seen[n[0]][n[1]] = true;
            open[c[0] * 2 + 1 + n[2]][c[1] * 2 + 1 + n[3]] = true;
            open[n[0] * 2 + 1][n[1] * 2 + 1] = true;
            stack.push(new int[]{n[0], n[1]});
        }
        // ein paar Extra-Durchbrüche (mehrere Wege)
        for (int i = 0; i < CELLS * 2; i++) {
            int x = 1 + r.nextInt(size - 2), z = 1 + r.nextInt(size - 2);
            if ((x + z) % 2 == 1) open[x][z] = true;
        }
        // Blöcke setzen: Raster 2×2 pro Feld
        int scale = 2;
        for (int x = -2; x < size * scale + 2; x++) for (int z = -2; z < size * scale + 2; z++) {
            world.getBlockAt(x, Y, z).setType(Material.GRASS_BLOCK, false);
            world.getBlockAt(x, Y - 1, z).setType(Material.DIRT, false);
            for (int y = 1; y <= 4; y++) world.getBlockAt(x, Y + y, z).setType(Material.AIR, false);
        }
        List<int[]> floorCells = new ArrayList<>();
        for (int gx = 0; gx < size; gx++) for (int gz = 0; gz < size; gz++) {
            for (int dx = 0; dx < scale; dx++) for (int dz = 0; dz < scale; dz++) {
                int x = gx * scale + dx, z = gz * scale + dz;
                if (!open[gx][gz]) {
                    for (int y = 1; y <= 3; y++) world.getBlockAt(x, Y + y, z).setType(y == 3 ? Material.AZALEA_LEAVES : Material.OAK_LEAVES, false);
                    var data = world.getBlockAt(x, Y + 1, z).getBlockData();
                    if (data instanceof org.bukkit.block.data.type.Leaves l) { l.setPersistent(true); world.getBlockAt(x, Y + 1, z).setBlockData(l, false); }
                    for (int y = 2; y <= 3; y++) {
                        var d2 = world.getBlockAt(x, Y + y, z).getBlockData();
                        if (d2 instanceof org.bukkit.block.data.type.Leaves l2) { l2.setPersistent(true); world.getBlockAt(x, Y + y, z).setBlockData(l2, false); }
                    }
                } else if (dx == 0 && dz == 0) floorCells.add(new int[]{x, z});
            }
        }
        // Fallen
        Collections.shuffle(floorCells, r);
        int traps = plugin.getConfig().getInt("minigames.maze-traps", 25);
        for (int i = 0; i < traps && i < floorCells.size(); i++) {
            int[] c = floorCells.get(i);
            if (c[0] < 8 && c[1] < 8) continue;
            world.getBlockAt(c[0], Y + 1, c[1]).setType(Material.STONE_PRESSURE_PLATE, false);
            world.getBlockAt(c[0], Y, c[1]).setType(Material.MOSS_BLOCK, false);
        }
        // Ziel
        int gx = (size - 2) * scale, gz = (size - 2) * scale;
        world.getBlockAt(gx, Y, gz).setType(Material.BEACON, false);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) world.getBlockAt(gx + dx, Y - 1, gz + dz).setType(Material.GOLD_BLOCK, false);
        world.getBlockAt(gx, Y + 1, gz).setType(Material.LIGHT_WEIGHTED_PRESSURE_PLATE, false);
        world.setSpawnLocation(start());
        features.store().setGlobal("maze:week", week());
        features.store().setGlobal("maze:rec", "");
        plugin.getLogger().info("Labyrinth für " + week() + " gebaut.");
    }

    @EventHandler
    public void onPlate(PlayerInteractEvent e) {
        if (e.getAction() != Action.PHYSICAL || e.getClickedBlock() == null || world == null || !e.getPlayer().getWorld().equals(world)) return;
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        if (b.getType() == Material.LIGHT_WEIGHTED_PRESSURE_PLATE) { finish(p); return; }
        if (b.getType() != Material.STONE_PRESSURE_PLATE) return;
        e.setCancelled(true);
        String key = "maze:trap:" + p.getUniqueId();
        if (System.currentTimeMillis() - features.store().globalLong(key) < 3000) return;
        features.store().setGlobal(key, Long.toString(System.currentTimeMillis()));
        switch (new Random(b.getX() * 31L + b.getZ()).nextInt(4)) {
            case 0 -> { p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 6, 0)); p.sendActionBar(Text.mm("<dark_purple>Falle! Dunkelheit …")); }
            case 1 -> { p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * 8, 2)); p.sendActionBar(Text.mm("<dark_purple>Falle! Klebriger Boden …")); }
            case 2 -> { p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 20 * 8, 0)); p.sendActionBar(Text.mm("<dark_purple>Falle! Dir wird schwindelig …")); }
            default -> { p.teleport(start()); p.sendActionBar(Text.mm("<dark_purple>Falle! Zurück zum Start!")); }
        }
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_WITCH_CELEBRATE, 0.8f, 1f);
    }

    private void finish(Player p) {
        Long started = runs.remove(p.getUniqueId());
        if (started == null) return;
        long ms = System.currentTimeMillis() - started;
        String wk = week();
        boolean first = !"1".equals(features.store().get(p.getUniqueId(), "maze:" + wk, "0"));
        features.store().set(p.getUniqueId(), "maze:" + wk, "1");
        features.store().add(p.getUniqueId(), "maze:finishes", 1);
        long reward = first ? plugin.getConfig().getLong("minigames.maze-reward", 1500) : 0;
        if (reward > 0) CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), reward));
        String[] rec = features.store().global("maze:rec", "").split("\\|");
        boolean record = rec.length < 2 || ms < Long.parseLong(rec[0]);
        if (record) features.store().setGlobal("maze:rec", ms + "|" + p.getName());
        String t = String.format(Locale.ROOT, "%d:%02d", ms / 60000, (ms / 1000) % 60);
        p.sendMessage(Text.prefixed("<gold>🌀 Ziel erreicht in <white>" + t + (reward > 0 ? " <gold>+" + reward + " Coins" : "")));
        if (record) plugin.getServer().broadcast(Text.prefixed("<gold>🌀 Labyrinth-Rekord der Woche: <white>" + p.getName() + " – " + t));
        de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> p.performCommand("spawn"), 60L);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (world == null || !e.getTo().getWorld().equals(world)) return;
        if (e.getTo().getY() < Y - 10) e.getPlayer().teleport(start());
        // Über die Hecken klettern verboten
        if (e.getTo().getY() > Y + 3.2 && !e.getPlayer().hasPermission("crafterteam.minigames.admin")) e.getPlayer().teleport(start());
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world) && !e.getPlayer().hasPermission("crafterteam.minigames.admin")) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world) && !e.getPlayer().hasPermission("crafterteam.minigames.admin")) e.setCancelled(true);
    }

    @EventHandler
    public void onSpawn(org.bukkit.event.entity.CreatureSpawnEvent e) {
        if (world != null && e.getLocation().getWorld().equals(world) && e.getSpawnReason() == org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.NATURAL) e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (world != null && e.getEntity().getWorld().equals(world) && e.getEntity() instanceof Player) e.setCancelled(true);
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "labyrinth", List.of("maze", "irrgarten"), "Labyrinth mit Fallen (jede Woche neu)", (p, a) -> {
            if (world == null) { p.sendMessage(Text.prefixed("<error>Das Labyrinth wird noch gebaut.")); return; }
            if (a.length > 0 && a[0].equalsIgnoreCase("neu") && p.hasPermission("crafterteam.minigames.admin")) {
                features.store().setGlobal("maze:week", "");
                check();
                p.sendMessage(Text.prefixed("<success>Neu gebaut."));
                return;
            }
            p.getInventory().remove(Material.ENDER_PEARL);
            p.teleport(start());
            runs.put(p.getUniqueId(), System.currentTimeMillis());
            String[] rec = features.store().global("maze:rec", "").split("\\|");
            p.sendMessage(Text.prefixed("<green>🌀 Finde das Leuchtfeuer! <gray>Vorsicht vor Druckplatten … "
                    + (rec.length < 2 ? "" : "<gray>Rekord: <white>" + Long.parseLong(rec[0]) / 1000 + " s (" + rec[1] + ")")));
        });
    }
}
