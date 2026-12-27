package de.crafterteam.anticheat;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockRedstoneEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 🛡 CrafterAntiCheat – drei Detektoren, alle Flags gehen an
 * Spieler mit crafterteam.anticheat.alerts UND ins MySQL-Log (ct_ac_log):
 *
 *  1. FastBreak – zu viele Blockbrüche in kurzer Zeit
 *  2. Xray – unnatürlich hoher Anteil seltener Erze beim Minen
 *  3. Redstone – automatische Anlagen / Lag-Maschinen (Aktivierungen pro Chunk/Minute)
 */
public final class AntiCheatPlugin extends de.crafterteam.core.module.Module implements Listener {

    public AntiCheatPlugin(org.bukkit.plugin.java.JavaPlugin plugin) {
        super(plugin, "AntiCheat", "anticheat.yml", "CrafterAntiCheat");
    }

    @Override
    public void onLoad() {
        getLifecycleManager().registerEventHandler(
                io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents.COMMANDS, event ->
                event.registrar().register(
                        io.papermc.paper.command.brigadier.Commands.literal("ac")
                                .requires(src -> src.getSender()
                                        .hasPermission("crafterteam.anticheat.alerts"))
                                .executes(ctx -> {
                                    if (ctx.getSource().getSender() instanceof Player admin) {
                                        openGui(admin);
                                    }
                                    return com.mojang.brigadier.Command.SINGLE_SUCCESS;
                                }).build(),
                        "AntiCheat-Einträge (GUI)", java.util.List.of("anticheat")));
    }

    private void openGui(Player admin) {
        admin.sendMessage(Text.prefixed("<gray>Lade AntiCheat-Einträge..."));
        CrafterAPI.database().query(
                "SELECT subject, check_name, details, ts FROM ct_ac_log ORDER BY id DESC LIMIT 200",
                rs -> {
                    java.util.List<AcMenu.Row> rows = new java.util.ArrayList<>();
                    while (rs.next()) {
                        rows.add(new AcMenu.Row(rs.getString(1), rs.getString(2),
                                rs.getString(3), rs.getLong(4)));
                    }
                    return rows;
                }).thenAccept(rows -> getServer().getScheduler().runTask(plugin(), () -> {
            if (admin.isOnline()) new AcMenu(admin, rows).open();
        }));
    }

    private static final Set<Material> RARE_ORES = Set.of(
            Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
            Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
            Material.ANCIENT_DEBRIS);
    private static final Set<Material> STONE_LIKE = Set.of(
            Material.STONE, Material.DEEPSLATE, Material.NETHERRACK, Material.TUFF,
            Material.ANDESITE, Material.DIORITE, Material.GRANITE, Material.BLACKSTONE);

    private final Map<UUID, Deque<Long>> breakTimes = new ConcurrentHashMap<>();
    private final Map<UUID, int[]> xraySamples = new ConcurrentHashMap<>(); // [gesamt, selten]
    private final Map<Long, AtomicInteger> redstonePerChunk = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastFlag = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_ac_log (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    subject VARCHAR(48) NOT NULL,
                    check_name VARCHAR(16) NOT NULL,
                    details VARCHAR(128) NOT NULL,
                    ts BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).exceptionally(ex -> {
            getLogger().severe("AC-Log-Tabelle fehlgeschlagen: " + ex.getMessage());
            return 0;
        });
        getServer().getPluginManager().registerEvents(this, plugin());

        // Redstone-Zähler jede Minute auswerten & zurücksetzen
        int redstoneMax = getConfig().getInt("redstone.max-per-chunk-minute", 3000);
        getServer().getScheduler().runTaskTimer(plugin(), () -> {
            redstonePerChunk.forEach((key, count) -> {
                if (count.get() > redstoneMax) {
                    int chunkX = (int) (key >> 32);
                    int chunkZ = (int) key.longValue();
                    flag("Chunk " + chunkX + "/" + chunkZ, "REDSTONE",
                            count.get() + " Aktivierungen/min (Auto-Anlage?) bei x="
                                    + (chunkX << 4) + " z=" + (chunkZ << 4));
                }
            });
            redstonePerChunk.clear();
        }, 20L * 60, 20L * 60);

        startMovementChecks();
        getLogger().info("CrafterAntiCheat aktiv – FastBreak, Xray, Redstone, Fly, Speed, AutoClicker & Reach.");
    }

    /* ── FastBreak + Xray ─────────────────────────── */

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission("crafterteam.anticheat.bypass")) return;
        if (player.getGameMode() == org.bukkit.GameMode.CREATIVE || de.crafterteam.gameplay.content.Enchants.extra(player)) return;
        long now = System.currentTimeMillis();

        // FastBreak
        Deque<Long> times = breakTimes.computeIfAbsent(player.getUniqueId(), u -> new ArrayDeque<>());
        times.addLast(now);
        while (!times.isEmpty() && times.peekFirst() < now - 2000) times.pollFirst();
        int max = getConfig().getInt("fastbreak.max-per-2s", 18);
        if (times.size() > max && cooldownOk(player.getUniqueId())) {
            flag(player.getName(), "FASTBREAK", times.size() + " Blöcke in 2s (max " + max + ")");
        }

        // Xray-Sampling (nur beim echten Minen)
        Material type = event.getBlock().getType();
        boolean rare = RARE_ORES.contains(type);
        if (!rare && !STONE_LIKE.contains(type)) return;
        int[] sample = xraySamples.computeIfAbsent(player.getUniqueId(), u -> new int[2]);
        sample[0]++;
        if (rare) sample[1]++;
        int size = getConfig().getInt("xray.sample-size", 250);
        if (sample[0] >= size) {
            double ratio = 100.0 * sample[1] / sample[0];
            int minRare = getConfig().getInt("xray.min-rare", 12);
            if (ratio >= getConfig().getDouble("xray.rare-ratio-percent", 10) && sample[1] >= minRare) {
                flag(player.getName(), "XRAY", String.format("%.1f%% seltene Erze (%d/%d)",
                        ratio, sample[1], sample[0]));
            }
            sample[0] = 0;
            sample[1] = 0;
        }
    }

    /* ── ✈ Fly- & 🏃 Speed-Check (Positions-Sampling alle 2s) ── */

    private final Map<UUID, org.bukkit.Location> lastPos = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> airSamples = new ConcurrentHashMap<>();

    private void startMovementChecks() {
        double maxSpeed = getConfig().getDouble("speed.max-blocks-per-2s", 18.0);
        int maxAir = getConfig().getInt("fly.max-air-samples", 4);
        getServer().getScheduler().runTaskTimer(plugin(), () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.hasPermission("crafterteam.anticheat.bypass")
                        || player.getAllowFlight() || player.isGliding()
                        || player.isInsideVehicle()
                        || player.getGameMode() != org.bukkit.GameMode.SURVIVAL) {
                    lastPos.put(player.getUniqueId(), player.getLocation());
                    airSamples.remove(player.getUniqueId());
                    continue;
                }
                var now = player.getLocation();
                var last = lastPos.put(player.getUniqueId(), now);
                if (last == null || !last.getWorld().equals(now.getWorld())) continue;

                // Speed: horizontale Distanz pro 2s (Sprint+Speed II ≈ 14)
                double dx = now.getX() - last.getX();
                double dz = now.getZ() - last.getZ();
                double horizontal = Math.sqrt(dx * dx + dz * dz);
                if (horizontal > maxSpeed && cooldownOk(player.getUniqueId())) {
                    flag(player.getName(), "SPEED",
                            String.format("%.1f Blöcke/2s (max %.0f)", horizontal, maxSpeed));
                }

                // Fly: mehrfach hintereinander in der Luft OHNE zu fallen
                boolean airborne = !player.isOnGround()
                        && now.getBlock().getRelative(org.bukkit.block.BlockFace.DOWN)
                                .getType().isAir()
                        && now.getY() >= last.getY() - 0.2;
                boolean inLiquid = player.isInWater() || player.isClimbing();
                if (airborne && !inLiquid) {
                    int samples = airSamples.merge(player.getUniqueId(), 1, Integer::sum);
                    if (samples >= maxAir && cooldownOk(player.getUniqueId())) {
                        flag(player.getName(), "FLY", samples * 2 + "s schwebend ohne Fallen");
                        airSamples.remove(player.getUniqueId());
                    }
                } else {
                    airSamples.remove(player.getUniqueId());
                }
            }
        }, 40L, 40L);
    }

    /* ── 🖱 AutoClicker (Angriffe pro Sekunde) ─────── */

    private final Map<UUID, Deque<Long>> clickTimes = new ConcurrentHashMap<>();

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttack(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        if (player.hasPermission("crafterteam.anticheat.bypass")) return;
        long now = System.currentTimeMillis();

        // 🤏 REACH: Angriffsdistanz über Vanilla-Limit (~3,0; Toleranz für Latenz)
        double maxReach = getConfig().getDouble("reach.max-distance", 4.2);
        double distance = player.getEyeLocation().distance(
                event.getEntity().getLocation().add(0, event.getEntity().getHeight() / 2, 0));
        if (distance > maxReach && !player.isGliding() && cooldownOk(player.getUniqueId())) {
            flag(player.getName(), "REACH",
                    String.format("%.2f Blöcke Angriffsdistanz (max %.1f)", distance, maxReach));
        }
        Deque<Long> times = clickTimes.computeIfAbsent(player.getUniqueId(), u -> new ArrayDeque<>());
        times.addLast(now);
        while (!times.isEmpty() && times.peekFirst() < now - 1000) times.pollFirst();
        int maxCps = getConfig().getInt("autoclicker.max-cps", 20);
        if (times.size() > maxCps && cooldownOk(player.getUniqueId())) {
            flag(player.getName(), "AUTOCLICK", times.size() + " Angriffe/s (max " + maxCps + ")");
        }
    }

    /** Teleport (/spawn, /home, Portale …) ist kein Speedhack → Messung neu beginnen. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(org.bukkit.event.player.PlayerTeleportEvent event) {
        lastPos.remove(event.getPlayer().getUniqueId());
        airSamples.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onRespawn(org.bukkit.event.player.PlayerRespawnEvent event) {
        lastPos.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        breakTimes.remove(id);
        clickTimes.remove(id);
        lastPos.remove(id);
        airSamples.remove(id);
        lastFlag.remove(id);
    }

    /* ── Redstone-Anlagen ─────────────────────────── */

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRedstone(BlockRedstoneEvent event) {
        if (event.getNewCurrent() <= 0) return;
        long key = ((long) (event.getBlock().getX() >> 4) << 32) | ((event.getBlock().getZ() >> 4) & 0xFFFFFFFFL);
        redstonePerChunk.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
    }

    /* ── Alerts & Log ─────────────────────────────── */

    private boolean cooldownOk(UUID uuid) {
        long now = System.currentTimeMillis();
        Long last = lastFlag.get(uuid);
        if (last != null && now - last < 10_000) return false;
        lastFlag.put(uuid, now);
        return true;
    }

    private void flag(String subject, String check, String details) {
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("crafterteam.anticheat.alerts")) {
                staff.sendMessage(Text.prefixed("<red>🛡 <bold>" + check + "</bold></red> <dark_gray>» <white>"
                        + subject + " <dark_gray>┃ <gray>" + details));
            }
        }
        getLogger().warning("[AC] " + check + " » " + subject + " » " + details);
        CrafterAPI.database().update(
                "INSERT INTO ct_ac_log (subject, check_name, details, ts) VALUES (?, ?, ?, ?)",
                subject, check, details, System.currentTimeMillis());
    }
}
