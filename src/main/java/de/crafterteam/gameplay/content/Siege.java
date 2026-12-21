package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 🏰 Belagerung: Monster stürmen in Wellen auf die Stadttore zu. Jedes Monster, das durchbricht, kostet Stadt-Leben.
 * Nach der letzten Welle erscheint ein Boss. Start: automatisch (siege.days/time) oder {@code /belagerung start}.
 */
public final class Siege implements Feature, Listener {

    private record Gate(String name, Location spawn, Location goal) {}

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey key;
    private boolean running;
    private int wave, cityHp, maxHp;
    private final List<Gate> gates = new ArrayList<>();
    private final Set<UUID> mobs = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private UUID boss;
    private BossBar bar;
    private BukkitTask task;
    private long waveStarted;
    private String lastAuto = "";

    public Siege(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.key = new NamespacedKey(plugin, "siege");
    }

    private World world() {
        Hub hub = features.get(Hub.class);
        return hub != null && hub.active() ? hub.world() : null;
    }

    @Override
    public void enable() {
        Hub hub = features.get(Hub.class);
        if (hub != null) hub.allowDamage(e -> {
            if (!running) return false;
            Entity victim = e.getEntity();
            if (victim.getPersistentDataContainer().has(key)) return true; // Angreifer dürfen getroffen werden
            if (e instanceof EntityDamageByEntityEvent be && victim instanceof Player) {
                Entity d = be.getDamager();
                if (d instanceof Projectile pr && pr.getShooter() instanceof Entity s) d = s;
                return d.getPersistentDataContainer().has(key);
            }
            return false;
        });
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            LocalDateTime now = LocalDateTime.now(ZoneId.of("Europe/Berlin"));
            String at = plugin.getConfig().getString("siege.time");
            if (at == null) at = "19:00";
            String days = plugin.getConfig().getString("siege.days");
            if (days == null) days = "SUNDAY";
            boolean today = false;
            for (String d : days.split(",")) {
                try { if (DayOfWeek.valueOf(d.trim().toUpperCase(Locale.ROOT)) == now.getDayOfWeek()) today = true; } catch (RuntimeException ignored) { }
            }
            String stamp = now.toLocalDate().toString();
            if (today && now.toLocalTime().toString().startsWith(at) && !stamp.equals(lastAuto) && !running) {
                lastAuto = stamp;
                if (plugin.getServer().getOnlinePlayers().size() >= plugin.getConfig().getInt("siege.min-players", 3)) start();
            }
        }, 20L * 30, 20L * 30);
    }

    private boolean setupGates() {
        gates.clear();
        World w = world();
        FastTravel ft = features.get(FastTravel.class);
        if (w == null || ft == null) return false;
        Location center = new Location(w, 0.5, 71, 0.5);
        for (String[] s : ft.stationList()) {
            if (!s[0].toLowerCase(Locale.ROOT).contains("tor")) continue;
            double x = Double.parseDouble(s[1]), z = Double.parseDouble(s[2]);
            double dx = center.getX() - x, dz = center.getZ() - z, len = Math.hypot(dx, dz);
            dx /= len;
            dz /= len;
            Location spawn = ground(w, x - dx * 30, z - dz * 30), goal = ground(w, x + dx * 25, z + dz * 25);
            gates.add(new Gate(s[0], spawn, goal));
        }
        return !gates.isEmpty();
    }

    private static Location ground(World w, double x, double z) {
        return new Location(w, x, w.getHighestBlockYAt((int) Math.floor(x), (int) Math.floor(z)) + 1, z);
    }

    public void start() {
        if (running) return;
        if (!setupGates()) { plugin.getLogger().warning("Belagerung: keine Tore (Kutschenstationen mit „Tor“ im Namen) gefunden."); return; }
        running = true;
        wave = 0;
        maxHp = cityHp = plugin.getConfig().getInt("siege.city-hp", 50);
        kills.clear();
        mobs.clear();
        boss = null;
        bar = BossBar.bossBar(Text.mm("<red><bold>🏰 Belagerung"), 1f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        World w = world();
        for (Player p : w.getPlayers()) p.showBossBar(bar);
        plugin.getServer().broadcast(Text.prefixed("<red><bold>🏰 TEMPEST WIRD BELAGERT!</bold> <gray>Monster greifen die Tore an: <white>"
                + String.join(", ", gates.stream().map(Gate::name).toList()) + " <click:run_command:'/reise'><aqua>[Zur Kutsche]</aqua></click>"));
        Discord.post(features, "turnier", "🏰 Belagerung", "Tempest wird belagert! Alle Mann an die Tore!", 0xC0392B);
        for (Player p : plugin.getServer().getOnlinePlayers()) de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.ARENA_HORN);
        plugin.getServer().getScheduler().runTaskLater(plugin, this::nextWave, 20L * 30);
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 40L, 40L);
    }

    private int waves() {
        return plugin.getConfig().getInt("siege.waves", 5);
    }

    private void nextWave() {
        if (!running) return;
        wave++;
        waveStarted = System.currentTimeMillis();
        World w = world();
        if (wave > waves()) {
            Gate g = gates.get(ThreadLocalRandom.current().nextInt(gates.size()));
            var bm = plugin.boss();
            LivingEntity b = bm == null ? null : bm.spawnAt(plugin.getConfig().getString("siege.boss", "frostkoenig"), g.spawn(), null);
            if (b == null) { finish(true); return; }
            b.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
            boss = b.getUniqueId();
            mobs.add(boss);
            plugin.getServer().broadcast(Text.prefixed("<dark_red><bold>☠ Der Anführer der Belagerer greift am " + g.name() + " an!"));
            return;
        }
        int online = Math.max(1, w.getPlayers().size());
        int per = Math.min(14, 3 + wave * 2 + online / 2);
        EntityType[] types = {EntityType.HUSK, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.SPIDER, EntityType.HUSK, EntityType.WITCH};
        for (Gate g : gates) {
            for (int i = 0; i < per; i++) {
                Location l = g.spawn().clone().add(ThreadLocalRandom.current().nextGaussian() * 4, 0, ThreadLocalRandom.current().nextGaussian() * 4);
                l.setY(w.getHighestBlockYAt(l) + 1);
                EntityType t = types[Math.min(types.length - 1, ThreadLocalRandom.current().nextInt(Math.min(types.length, 2 + wave)))];
                Entity e = w.spawnEntity(l, t, org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM, en -> {
                    en.getPersistentDataContainer().set(key, PersistentDataType.STRING, g.name());
                    en.setPersistent(false);
                    if (en instanceof Mob m) m.setRemoveWhenFarAway(false);
                    if (en instanceof LivingEntity le && le.getEquipment() != null && t == EntityType.HUSK)
                        le.getEquipment().setHelmet(new ItemStack(Material.IRON_HELMET));
                });
                mobs.add(e.getUniqueId());
            }
        }
        plugin.getServer().broadcast(Text.prefixed("<red>🏰 Welle " + wave + "/" + waves() + " – " + per * gates.size() + " Angreifer!"));
    }

    private void tick() {
        if (!running) return;
        World w = world();
        // Bossbar für alle in der Stadt
        bar.progress(Math.max(0f, Math.min(1f, cityHp / (float) maxHp)));
        bar.name(Text.mm("<red><bold>🏰 Belagerung</bold> <gray>· " + (wave > waves() ? "<dark_red>Anführer" : "Welle " + wave + "/" + waves())
                + " <gray>· Stadt <white>" + cityHp + "/" + maxHp + " <gray>· Angreifer <white>" + mobs.size()));
        for (Player p : w.getPlayers()) p.showBossBar(bar);
        // Monster zum Tor schicken / Durchbrüche
        for (UUID u : List.copyOf(mobs)) {
            Entity e = plugin.getServer().getEntity(u);
            if (e == null || e.isDead()) {
                if (e == null && w.isChunkLoaded(0, 0) && System.currentTimeMillis() - waveStarted > 5000) {
                    // nicht geladen – bleibt bestehen bis zum Wellen-Timeout
                }
                if (e != null) mobs.remove(u);
                continue;
            }
            String gateName = e.getPersistentDataContainer().get(key, PersistentDataType.STRING);
            Gate g = gates.stream().filter(x -> x.name().equals(gateName)).findFirst().orElse(null);
            if (g == null || !(e instanceof Mob m)) continue;
            if (e.getLocation().distanceSquared(g.goal()) < 16) {
                cityHp -= u.equals(boss) ? 10 : 1;
                mobs.remove(u);
                e.remove();
                for (Player p : w.getPlayers()) if (p.getLocation().distanceSquared(g.goal()) < 60 * 60)
                    p.sendActionBar(Text.mm("<red>⚠ Ein Angreifer ist am " + g.name() + " durchgebrochen!"));
                continue;
            }
            if (m.getTarget() == null || m.getTarget().getLocation().distanceSquared(e.getLocation()) > 20 * 20) {
                m.setTarget(null);
                m.getPathfinder().moveTo(g.goal(), 1.0);
            }
        }
        if (cityHp <= 0) { finish(false); return; }
        boolean timeout = System.currentTimeMillis() - waveStarted > plugin.getConfig().getLong("siege.wave-seconds", 150) * 1000L;
        if (wave > waves()) {
            Entity b = boss == null ? null : plugin.getServer().getEntity(boss);
            if (b == null || b.isDead()) finish(true);
            return;
        }
        if (wave >= 1 && (mobs.isEmpty() || timeout)) {
            if (timeout && !mobs.isEmpty()) {
                // nicht besiegte Angreifer brechen durch
                cityHp -= mobs.size();
                for (UUID u : mobs) { Entity e = plugin.getServer().getEntity(u); if (e != null) e.remove(); }
                plugin.getServer().broadcast(Text.prefixed("<red>⚠ " + mobs.size() + " Angreifer sind durchgebrochen!"));
                mobs.clear();
                if (cityHp <= 0) { finish(false); return; }
            }
            waveStarted = Long.MAX_VALUE / 2;
            plugin.getServer().getScheduler().runTaskLater(plugin, this::nextWave, 20L * 15);
            if (wave < waves()) plugin.getServer().broadcast(Text.prefixed("<green>✔ Welle " + wave + " abgewehrt! <gray>Nächste in 15 s."));
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!running || !e.getEntity().getPersistentDataContainer().has(key)) return;
        mobs.remove(e.getEntity().getUniqueId());
        e.getDrops().clear();
        e.setDroppedExp(0);
        Player k = e.getEntity().getKiller();
        if (k != null) {
            kills.merge(k.getUniqueId(), 1, Integer::sum);
            long c = plugin.getConfig().getLong("siege.coins-per-kill", 25);
            CrafterAPI.economy().ifPresent(eco -> eco.deposit(k.getUniqueId(), c));
        }
    }

    @EventHandler
    public void onBurn(EntityCombustEvent e) {
        if (running && e.getEntity().getPersistentDataContainer().has(key)) e.setCancelled(true);
    }

    private void finish(boolean won) {
        running = false;
        if (task != null) task.cancel();
        for (UUID u : mobs) { Entity e = plugin.getServer().getEntity(u); if (e != null) e.remove(); }
        mobs.clear();
        World w = world();
        if (w != null) for (Player p : w.getPlayers()) p.hideBossBar(bar);
        for (Player p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(bar);
        if (won) {
            long bonus = plugin.getConfig().getLong("siege.win-bonus", 1500);
            for (var e : kills.entrySet()) {
                CrafterAPI.economy().ifPresent(eco -> eco.deposit(e.getKey(), bonus));
                if (features.store().loaded(e.getKey())) features.store().add(e.getKey(), "belagerung:siege", 1);
                else features.store().addOffline(e.getKey(), "belagerung:siege", 1);
            }
            var top = kills.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(3).toList();
            StringBuilder sb = new StringBuilder();
            for (var t : top) sb.append(" <white>").append(plugin.getServer().getOfflinePlayer(t.getKey()).getName()).append(" <gray>(").append(t.getValue()).append(")");
            plugin.getServer().broadcast(Text.prefixed("<gold><bold>🏰 TEMPEST IST GERETTET!</bold> <gray>Alle Verteidiger +" + bonus + " Coins. Beste:" + sb));
            if (w != null) CityTreasury.show(new Location(w, 0.5, 100, -720.5), 30, plugin);
            Discord.post(features, "turnier", "🏰 Belagerung abgewehrt", "Tempest wurde erfolgreich verteidigt!", 0x27AE60);
        } else {
            plugin.getServer().broadcast(Text.prefixed("<dark_red><bold>🏰 Die Stadt ist gefallen …</bold> <gray>Nächstes Mal schaffen wir das!"));
        }
    }

    public void disable() {
        if (running) finish(false);
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "belagerung", List.of("siege"), "Belagerung der Stadt", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            boolean admin = p.hasPermission("crafterteam.events.admin");
            if (admin && sub.equals("start")) { start(); return; }
            if (admin && sub.equals("stop")) { if (running) finish(false); return; }
            String days = plugin.getConfig().getString("siege.days");
            String at = plugin.getConfig().getString("siege.time");
            p.sendMessage(Text.prefixed(running ? "<red>Die Belagerung läuft! Welle " + wave + " · Stadt " + cityHp + "/" + maxHp
                    : "<gray>Nächste Belagerung: <white>" + (days == null ? "SUNDAY" : days) + " " + (at == null ? "19:00" : at) + " <gray>(ab "
                    + plugin.getConfig().getInt("siege.min-players", 3) + " Spielern)"));
        });
    }
}
