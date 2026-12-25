package de.crafterteam.gameplay.jobs;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 💼 Jobsystem: 6 Berufe mit Level, XP und skalierender Bezahlung.
 * Aktionen: BREAK (Block-spezifisch), KILL (Mob-spezifisch), FISH, PLACE.
 * Max. gleichzeitig aktive Jobs per Config, alles in MySQL (ct_jobs).
 */
public final class JobManager implements Listener {

    public record Payout(int xp, long money) {}
    public record JobDef(String id, String name, Material icon,
                         Map<Material, Payout> breakPay, Map<EntityType, Payout> killPay,
                         Payout fishPay, Payout placePay) {}

    public static final class Progress {
        int level = 1;
        int xp;
        boolean active;
        public int level() { return level; }
        public int xp() { return xp; }
        public boolean active() { return active; }
    }

    private final GameplayPlugin plugin;
    private final Map<String, JobDef> jobs = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Progress>> progress = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> barHideTasks = new ConcurrentHashMap<>();

    public JobManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("jobs.definitions");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection j = sec.getConfigurationSection(id);
            if (j == null) continue;
            Map<Material, Payout> breakPay = new HashMap<>();
            ConfigurationSection b = j.getConfigurationSection("break");
            if (b != null) for (String mat : b.getKeys(false)) {
                breakPay.put(Material.valueOf(mat),
                        new Payout(b.getInt(mat + ".xp", 1), b.getLong(mat + ".money", 0)));
            }
            Map<EntityType, Payout> killPay = new HashMap<>();
            ConfigurationSection k = j.getConfigurationSection("kill");
            if (k != null) for (String type : k.getKeys(false)) {
                killPay.put(EntityType.valueOf(type),
                        new Payout(k.getInt(type + ".xp", 1), k.getLong(type + ".money", 0)));
            }
            Payout fish = j.contains("fish")
                    ? new Payout(j.getInt("fish.xp", 10), j.getLong("fish.money", 10)) : null;
            Payout place = j.contains("place")
                    ? new Payout(j.getInt("place.xp", 1), j.getLong("place.money", 0)) : null;
            jobs.put(id, new JobDef(id, j.getString("name", id),
                    Material.valueOf(j.getString("icon", "PAPER")), breakPay, killPay, fish, place));
        }
    }

    public Collection<JobDef> all() { return jobs.values(); }
    public int maxActive(Player player) {
        int base = plugin.getConfig().getInt("jobs.max-active", 2);
        return player.hasPermission("crafterteam.premium.extrajob") ? base + 1 : base;
    }
    public int xpNeeded(int level) { return level * plugin.getConfig().getInt("jobs.xp-per-level", 150); }

    public Progress progressOf(UUID uuid, String jobId) {
        return progress.computeIfAbsent(uuid, u -> new ConcurrentHashMap<>())
                .computeIfAbsent(jobId, j -> new Progress());
    }

    public long activeCount(UUID uuid) {
        return progress.getOrDefault(uuid, Map.of()).values().stream()
                .filter(Progress::active).count();
    }

    /* ── Persistenz ───────────────────────────────── */

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_jobs (
                    uuid CHAR(36) NOT NULL,
                    job VARCHAR(24) NOT NULL,
                    level INT NOT NULL DEFAULT 1,
                    xp INT NOT NULL DEFAULT 0,
                    active TINYINT NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, job)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        return CrafterAPI.database().query(
                "SELECT job, level, xp, active FROM ct_jobs WHERE uuid = ?", rs -> {
                    Map<String, Progress> map = new ConcurrentHashMap<>();
                    while (rs.next()) {
                        Progress p = new Progress();
                        p.level = rs.getInt(2);
                        p.xp = rs.getInt(3);
                        p.active = rs.getBoolean(4);
                        map.put(rs.getString(1), p);
                    }
                    return map;
                }, uuid.toString()).thenAccept(map -> progress.put(uuid, map));
    }

    public void unload(UUID uuid) {
        progress.remove(uuid);
        bars.remove(uuid);
        Integer task = barHideTasks.remove(uuid);
        if (task != null) plugin.getServer().getScheduler().cancelTask(task);
    }

    private void persist(UUID uuid, String jobId, Progress p) {
        CrafterAPI.database().deferUpdate("job:" + uuid + ":" + jobId, """
                INSERT INTO ct_jobs (uuid, job, level, xp, active) VALUES (?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE level = VALUES(level), xp = VALUES(xp), active = VALUES(active)
                """, uuid.toString(), jobId, p.level, p.xp, p.active);
    }

    /* ── Beitreten / Verlassen ────────────────────── */

    public boolean toggle(Player player, JobDef job) {
        Progress p = progressOf(player.getUniqueId(), job.id());
        if (p.active) {
            p.active = false;
            player.sendMessage(Text.prefixed("<gray>Job verlassen: " + job.name()));
        } else {
            if (activeCount(player.getUniqueId()) >= maxActive(player)) {
                player.sendMessage(Text.prefixed("<error>Max. " + maxActive(player) + " Jobs gleichzeitig!"));
                return false;
            }
            p.active = true;
            player.sendMessage(Text.prefixed("<success>Job angenommen: " + job.name()));
        }
        persist(player.getUniqueId(), job.id(), p);
        return true;
    }

    /* ── Auszahlung + Level ───────────────────────── */

    private void reward(Player player, JobDef job, Payout payout) {
        Progress p = progressOf(player.getUniqueId(), job.id());
        if (!p.active) return;
        if (de.crafterteam.gameplay.content.Afk.is(player) || de.crafterteam.gameplay.content.Enchants.extra(player)) return; // 💤 AFK: keine Belohnung

        double bonus = plugin.getConfig().getDouble("jobs.money-per-level-bonus", 0.02);
        long money = Math.round(payout.money() * (1 + p.level * bonus)
                * de.crafterteam.gameplay.content.Prestige.jobFactor(player.getUniqueId())
                * de.crafterteam.gameplay.content.Talismans.jobFactor(player));
        if (money > 0) CrafterAPI.economy().ifPresent(eco -> eco.deposit(player.getUniqueId(), money));

        int gainedXp = (int) Math.ceil(payout.xp()
                * plugin.boosters().xpMultiplier(player.getUniqueId()));
        if (player.hasPermission("crafterteam.premium.jobxp")) {
            gainedXp = (int) Math.ceil(gainedXp * 1.25);
        }
        p.xp += gainedXp;
        boolean levelUp = false;
        while (p.xp >= xpNeeded(p.level)) {
            p.xp -= xpNeeded(p.level);
            p.level++;
            levelUp = true;
        }
        persist(player.getUniqueId(), job.id(), p);
        showProgressBar(player, job, p);
        if (levelUp) {
            player.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"),
                    Sound.Source.MASTER, 1f, 1.2f));
            player.sendMessage(Text.prefixed("<success>💼 " + job.name()
                    + " <gray>ist jetzt Level <white>" + p.level
                    + "</white> <dark_gray>(+" + String.format("%.0f", p.level * bonus * 100) + "% Lohn)"));
            plugin.battlepass().addXp(player, 25);
        }
    }

    /** Bossbar mit Job-Fortschritt, verschwindet nach 5s Inaktivität. */
    private void showProgressBar(Player player, JobDef job, Progress p) {
        UUID uuid = player.getUniqueId();
        int needed = xpNeeded(p.level);
        BossBar bar = bars.computeIfAbsent(uuid, u ->
                BossBar.bossBar(net.kyori.adventure.text.Component.empty(),
                        0f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS));
        bar.name(de.crafterteam.core.text.Text.mm(job.name()
                + " <dark_gray>┃ <white>Level " + p.level
                + " <dark_gray>┃ <gray>" + p.xp + " <dark_gray>/ <gray>" + needed + " XP"));
        bar.progress(Math.min(1f, (float) p.xp / needed));
        player.showBossBar(bar);
        Integer old = barHideTasks.remove(uuid);
        if (old != null) plugin.getServer().getScheduler().cancelTask(old);
        barHideTasks.put(uuid, plugin.getServer().getScheduler().runTaskLater(plugin,
                () -> player.hideBossBar(bar), 100L).getTaskId());
    }

    /* ── Event-Hooks ──────────────────────────────── */

    private boolean payableWorld(org.bukkit.World world) {
        return world.equals(plugin.wildWorld()) || world.equals(plugin.wildNether())
                || world.equals(plugin.wildEnd()) || world.equals(plugin.islandWorld());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!payableWorld(event.getBlock().getWorld())) return;
        Material type = event.getBlock().getType();
        for (JobDef job : jobs.values()) {
            Payout payout = job.breakPay().get(type);
            if (payout != null) reward(event.getPlayer(), job, payout);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        // Tiere aus stapelbaren Spawnern: Drops ja, Job-Geld nein (sonst Gelddruckmaschine)
        if (event.getEntity().getPersistentDataContainer().has(new org.bukkit.NamespacedKey(plugin, "mob_count"))) return;
        for (JobDef job : jobs.values()) {
            Payout payout = job.killPay().get(event.getEntityType());
            if (payout != null) reward(killer, job, payout);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        for (JobDef job : jobs.values()) {
            if (job.fishPay() != null) reward(event.getPlayer(), job, job.fishPay());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!payableWorld(event.getBlock().getWorld())
                && !event.getBlock().getWorld().equals(plugin.cityWorld())) return;
        for (JobDef job : jobs.values()) {
            if (job.placePay() != null) reward(event.getPlayer(), job, job.placePay());
        }
    }
}
