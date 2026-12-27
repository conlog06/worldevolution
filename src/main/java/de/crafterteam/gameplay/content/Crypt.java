package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.VoidGenerator;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ⚔ Gruft ({@code /gruft}): eigene Dungeon-Instanz für 1–4 Spieler. Drei Räume, vier Wellen, Endboss, 15 Minuten Zeit.
 * Fünf Stufen (die nächste öffnet sich nach einem Sieg), Bestzeiten pro Stufe, begrenzte Belohnungen pro Tag.
 * Wer fällt, verliert nichts und schaut zu; fallen alle, ist der Lauf vorbei.
 */
public final class Crypt implements Feature, Listener {

    private static final int Y = 64, HALF = 11, STEP = 30, SPACING = 256, SLOTS = 8, TIERS = 5, HEIGHT = 8;

    private record Theme(String name, Material wall, Material accent, Material floor, Material light, List<EntityType> mobs, EntityType boss, String bossName) {}

    private static final List<Theme> THEMES = List.of(
            new Theme("Moosgruft", Material.MOSSY_STONE_BRICKS, Material.STONE_BRICKS, Material.MOSS_BLOCK, Material.OCHRE_FROGLIGHT, List.of(EntityType.ZOMBIE, EntityType.SPIDER), EntityType.HUSK, "Der Vergessene"),
            new Theme("Knochenhalle", Material.DEEPSLATE_BRICKS, Material.BONE_BLOCK, Material.DEEPSLATE_TILES, Material.PEARLESCENT_FROGLIGHT, List.of(EntityType.SKELETON, EntityType.ZOMBIE, EntityType.STRAY), EntityType.WITHER_SKELETON, "Knochenfürst"),
            new Theme("Frostgrab", Material.PACKED_ICE, Material.BLUE_ICE, Material.SNOW_BLOCK, Material.SEA_LANTERN, List.of(EntityType.STRAY, EntityType.HUSK, EntityType.CAVE_SPIDER), EntityType.STRAY, "Frostwächter"),
            new Theme("Glutkammer", Material.POLISHED_BLACKSTONE_BRICKS, Material.GILDED_BLACKSTONE, Material.NETHER_BRICKS, Material.SHROOMLIGHT, List.of(EntityType.WITHER_SKELETON, EntityType.BLAZE, EntityType.PIGLIN_BRUTE), EntityType.PIGLIN_BRUTE, "Glutmeister"),
            new Theme("Sternenkrypta", Material.PURPUR_BLOCK, Material.CRYING_OBSIDIAN, Material.OBSIDIAN, Material.END_ROD, List.of(EntityType.VINDICATOR, EntityType.WITHER_SKELETON, EntityType.EVOKER), EntityType.RAVAGER, "Sternenverschlinger"));

    private final class Run {
        final int slot, tier;
        final Set<UUID> members = new LinkedHashSet<>(), alive = new HashSet<>();
        final Map<UUID, Location> back = new HashMap<>();
        final Set<UUID> mobs = new HashSet<>();
        final BossBar bar = BossBar.bossBar(Text.mm("<gold>⚔ Gruft"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        int wave, waveSize;
        long start, nextWave;
        LivingEntity boss;
        boolean running, over;
        int abilityTick;

        Run(int slot, int tier) { this.slot = slot; this.tier = tier; }

        Location at(double x, double y, double z) { return new Location(world, slot * SPACING + x + 0.5, Y + y, z + 0.5); }

        List<Player> online() {
            List<Player> l = new ArrayList<>();
            for (UUID u : members) { Player p = plugin.getServer().getPlayer(u); if (p != null) l.add(p); }
            return l;
        }

        /** Raum der aktuellen Welle: 1–2 → 0, 3–4 → 1, Boss → 2 */
        int room() { return Math.min(2, Math.max(0, (wave - 1) / 2)); }
    }

    private final GameplayPlugin plugin;
    private final Features features;
    private World world;
    private final Run[] slots = new Run[SLOTS];
    private final Map<UUID, Run> runs = new HashMap<>();
    /** Gruppen vor dem Start: Leiter → Mitglieder; Einladungen: Eingeladener → Leiter */
    private final Map<UUID, Set<UUID>> parties = new HashMap<>();
    private final Map<UUID, UUID> invites = new HashMap<>();

    public Crypt(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            world = plugin.ensureGenerator(new WorldCreator(plugin.getConfig().getString("crypt.world", "crafter_crypt")).generator(new VoidGenerator()), VoidGenerator.class);
            if (world == null) return;
            world.setDifficulty(Difficulty.HARD);
            for (Entity e : world.getEntities()) if (!(e instanceof Player)) e.remove();
        }, 20L * 18);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L * 20, 20L);
    }

    @Override
    public void disable() {
        for (Run r : slots) if (r != null) end(r, false, "<gray>Der Server startet neu.");
    }

    private int unlocked(UUID u) { return (int) Math.min(TIERS, features.store().getLong(u, "gruft:tier") + 1); }

    /* ── Bau ── */

    private void set(int slot, int x, int y, int z, Material m) {
        world.getBlockAt(slot * SPACING + x, Y + y, z).setType(m, false);
    }

    private void build(Run r, Runnable done) {
        Theme t = THEMES.get(r.tier - 1);
        int[] z = {-HALF - 1};
        int zEnd = STEP * 2 + HALF + 1;
        tickets(r.slot, true); // Bereich bleibt geladen, solange der Lauf dauert
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            for (int n = 0; n < 4 && z[0] <= zEnd; n++, z[0]++) slice(r.slot, z[0], t);
            if (z[0] > zEnd) { task.cancel(); done.run(); }
        }, 1L, 1L);
    }

    private void tickets(int slot, boolean on) {
        for (int cx = (slot * SPACING - HALF - 2) >> 4; cx <= (slot * SPACING + HALF + 2) >> 4; cx++)
            for (int cz = (-HALF - 2) >> 4; cz <= (STEP * 2 + HALF + 2) >> 4; cz++)
                if (on) world.addPluginChunkTicket(cx, cz, plugin); else world.removePluginChunkTicket(cx, cz, plugin);
    }

    /** Eine Scheibe (fester z-Wert) aller drei Räume samt Gängen */
    private void slice(int slot, int z, Theme t) {
        int room = Math.floorDiv(z + STEP / 2, STEP), dz = z - room * STEP;
        boolean inRoom = room >= 0 && room <= 2 && Math.abs(dz) <= HALF + 1;
        for (int x = -HALF - 1; x <= HALF + 1; x++) for (int y = -1; y <= HEIGHT; y++) {
            Material m = Material.AIR;
            int hash = Math.floorMod(x * 7349 + y * 911 + z * 3571, 11);
            if (inRoom) {
                boolean wall = Math.abs(x) == HALF + 1 || Math.abs(dz) == HALF + 1;
                boolean door = Math.abs(dz) == HALF + 1 && Math.abs(x) <= 1 && y >= 0 && y <= 3 && !(room == 0 && dz < 0) && !(room == 2 && dz > 0);
                if (y == -1) m = hash == 0 ? t.accent() : t.floor();
                else if (y == HEIGHT) m = Math.abs(x) % 6 == 3 && Math.abs(dz) % 6 == 3 && t.light() != Material.END_ROD ? t.light() : t.wall();
                else if (door) m = dz > 0 ? Material.IRON_BARS : Material.AIR; // Gitter zum nächsten Raum
                else if (wall) m = hash < 2 ? t.accent() : t.wall();
                else if (Math.abs(x) == 7 && Math.abs(dz) == 7) m = y == 3 ? (t.light() == Material.END_ROD ? Material.PEARLESCENT_FROGLIGHT : t.light()) : t.accent();
            } else if (z > 0 && z < STEP * 2) { // Gang
                if (Math.abs(x) <= 2) {
                    if (y == -1) m = t.floor();
                    else if (y == 4 || Math.abs(x) == 2 && y < 4) m = t.wall();
                }
            }
            set(slot, x, y, z, m);
        }
    }

    private void openGate(Run r, int room) {
        for (int x = -1; x <= 1; x++) for (int y = 0; y <= 3; y++) set(r.slot, x, y, room * STEP + HALF + 1, Material.AIR);
        for (Player p : r.online()) {
            p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_IRON_DOOR_OPEN, 1f, 0.6f);
            p.sendMessage(Text.prefixed("<green>Das Tor ist offen!</green> <gray>Weiter in den nächsten Raum.</gray>"));
        }
    }

    /* ── Ablauf ── */

    private void start(Player leader, int tier) {
        if (world == null) { leader.sendMessage(Text.prefixed("<error>Die Gruft wird noch vorbereitet, versuch es gleich nochmal.")); return; }
        if (tier < 1 || tier > unlocked(leader.getUniqueId())) { leader.sendMessage(Text.prefixed("<error>Diese Stufe ist noch gesperrt.")); return; }
        int slot = -1;
        for (int i = 0; i < SLOTS; i++) if (slots[i] == null) { slot = i; break; }
        if (slot < 0) { leader.sendMessage(Text.prefixed("<error>Gerade sind alle Grüfte belegt.")); return; }
        Set<UUID> group = new LinkedHashSet<>(List.of(leader.getUniqueId()));
        group.addAll(parties.getOrDefault(leader.getUniqueId(), Set.of()));
        group.removeIf(u -> plugin.getServer().getPlayer(u) == null || runs.containsKey(u));
        if (!group.contains(leader.getUniqueId())) return;
        Arena arena = features.get(Arena.class);
        for (UUID u : group) {
            Player p = plugin.getServer().getPlayer(u);
            if (p.isDead() || p.getGameMode() != GameMode.SURVIVAL || (arena != null && arena.isFighter(p))) {
                leader.sendMessage(Text.prefixed("<error>Nicht bereit:</error> <white>" + p.getName()));
                return;
            }
        }
        Run r = new Run(slot, tier);
        slots[slot] = r;
        r.members.addAll(group);
        r.alive.addAll(group);
        group.forEach(u -> runs.put(u, r));
        parties.remove(leader.getUniqueId());
        r.online().forEach(p -> p.sendMessage(Text.prefixed("<gold>⚔ Die Gruft öffnet sich …"))) ;
        build(r, () -> {
            if (r.over) return;
            for (Player p : r.online()) {
                r.back.put(p.getUniqueId(), p.getLocation());
                p.closeInventory();
                p.leaveVehicle();
                p.teleport(r.at(ThreadLocalRandom.current().nextInt(-1, 2), 0, -HALF + 2));
                p.showBossBar(r.bar);
                p.showTitle(Title.title(Text.mm("<gold><bold>" + THEMES.get(r.tier - 1).name()), Text.mm("<gray>Stufe</gray> <white>" + r.tier)));
            }
            r.start = System.currentTimeMillis();
            r.nextWave = r.start + 5000;
            r.running = true;
        });
    }

    private double scale(Run r) {
        return (1 + (r.tier - 1) * plugin.getConfig().getDouble("crypt.scale-per-tier", 0.6)) * (1 + 0.35 * (r.members.size() - 1));
    }

    private void prepare(Run r, LivingEntity e, double health, double damage) {
        var h = e.getAttribute(Attribute.MAX_HEALTH);
        if (h != null) { h.setBaseValue(Math.min(2000, h.getBaseValue() * health)); e.setHealth(h.getValue()); }
        var d = e.getAttribute(Attribute.ATTACK_DAMAGE);
        if (d != null) d.setBaseValue(d.getBaseValue() * damage);
        var f = e.getAttribute(Attribute.FOLLOW_RANGE);
        if (f != null) f.setBaseValue(40);
        e.setRemoveWhenFarAway(false);
        e.setCanPickupItems(false);
        if (e instanceof org.bukkit.entity.PiglinAbstract pa) pa.setImmuneToZombification(true);
        r.mobs.add(e.getUniqueId());
        if (e instanceof Mob m) {
            Player t = r.online().stream().filter(p -> r.alive.contains(p.getUniqueId())).findAny().orElse(null);
            if (t != null) m.setTarget(t);
        }
    }

    private void spawnWave(Run r) {
        r.wave++;
        r.nextWave = 0;
        Theme t = THEMES.get(r.tier - 1);
        int cz = r.room() * STEP;
        var rnd = ThreadLocalRandom.current();
        if (r.wave == 5) {
            Entity e = world.spawnEntity(r.at(0, 0, cz + 5), t.boss(), CreatureSpawnEvent.SpawnReason.CUSTOM);
            r.boss = (LivingEntity) e;
            double base = r.boss.getAttribute(Attribute.MAX_HEALTH).getBaseValue();
            prepare(r, r.boss, plugin.getConfig().getDouble("crypt.boss-health", 250) / base * scale(r), 1 + 0.25 * r.tier);
            var kb = r.boss.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
            if (kb != null) kb.setBaseValue(0.8);
            var size = r.boss.getAttribute(Attribute.SCALE);
            if (size != null && t.boss() != EntityType.RAVAGER) size.setBaseValue(1.6);
            r.boss.customName(Text.mm("<red><bold>" + t.bossName()));
            r.boss.setCustomNameVisible(true);
            r.waveSize = 1;
            for (Player p : r.online()) {
                p.showTitle(Title.title(Text.mm("<red><bold>" + t.bossName()), Text.mm("<gray>Der Endboss erwacht")));
                de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.BOSS_ROAR);
            }
            return;
        }
        int n = 4 + r.wave + r.tier + (r.members.size() - 1) * 2;
        for (int i = 0; i < n; i++) {
            Entity e = world.spawnEntity(r.at(rnd.nextInt(-6, 7), 0, cz + rnd.nextInt(-2, 9)), t.mobs().get(rnd.nextInt(t.mobs().size())), CreatureSpawnEvent.SpawnReason.CUSTOM);
            if (e instanceof LivingEntity le) prepare(r, le, Math.sqrt(scale(r)), 1 + 0.15 * (r.tier - 1));
        }
        r.waveSize = n;
        for (Player p : r.online()) p.sendActionBar(Text.mm("<red>Welle</red> <white>" + r.wave + " / 4"));
    }

    private void tick() {
        for (Run r : slots) {
            if (r == null || !r.running) continue;
            r.mobs.removeIf(u -> { Entity e = plugin.getServer().getEntity(u); return e == null || e.isDead(); });
            long limit = plugin.getConfig().getLong("crypt.minutes", 15) * 60_000, used = System.currentTimeMillis() - r.start;
            r.alive.removeIf(u -> plugin.getServer().getPlayer(u) == null);
            if (r.alive.isEmpty()) { end(r, false, "<red>Alle sind gefallen."); continue; }
            if (used > limit) { end(r, false, "<red>Die Zeit ist um."); continue; }
            String time = clock(limit - used);
            if (r.wave == 5) {
                boolean dead = r.boss == null || r.boss.isDead() || !r.boss.isValid();
                if (dead) { end(r, true, ""); continue; }
                r.bar.name(Text.mm("<red><bold>" + THEMES.get(r.tier - 1).bossName() + "</bold></red> <gray>" + time));
                r.bar.progress((float) Math.clamp(r.boss.getHealth() / r.boss.getAttribute(Attribute.MAX_HEALTH).getValue(), 0, 1));
                if (++r.abilityTick % 8 == 0) ability(r);
            } else {
                r.bar.name(Text.mm("<gold>⚔ Welle</gold> <white>" + r.wave + " / 4</white> <gray>" + time));
                r.bar.progress(r.waveSize == 0 ? 0 : (float) Math.clamp(r.mobs.size() / (double) r.waveSize, 0, 1));
                if (r.mobs.isEmpty()) {
                    if (r.nextWave == 0) { // Welle geschafft
                        r.nextWave = System.currentTimeMillis() + 4000;
                        if (r.wave == 2 || r.wave == 4) openGate(r, r.wave / 2 - 1);
                    } else if (System.currentTimeMillis() >= r.nextWave && arrived(r)) spawnWave(r);
                }
            }
            // Zuschauer & Ausreißer im Bau halten
            for (Player p : r.online()) {
                Location l = p.getLocation();
                double x = l.getX() - r.slot * SPACING;
                if (!p.getWorld().equals(world)) continue;
                if (Math.abs(x) > HALF + 3 || l.getY() < Y - 3 || l.getY() > Y + HEIGHT + 3 || l.getZ() < -HALF - 3 || l.getZ() > STEP * 2 + HALF + 3)
                    p.teleport(r.at(0, 0, r.room() * STEP - 6));
            }
        }
    }

    /** Nächste Welle in einem neuen Raum erst, wenn ihn jemand betreten hat */
    private boolean arrived(Run r) {
        int room = Math.min(2, r.wave / 2);
        if (room == 0) return true;
        for (Player p : r.online()) if (r.alive.contains(p.getUniqueId()) && p.getLocation().getZ() > room * STEP - HALF + 1) return true;
        return false;
    }

    private void ability(Run r) {
        Location l = r.boss.getLocation();
        if (ThreadLocalRandom.current().nextBoolean()) { // Bodenstoß
            world.spawnParticle(Particle.EXPLOSION, l, 6, 2, 0.2, 2);
            world.playSound(l, org.bukkit.Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
            for (Player p : r.online()) {
                if (!r.alive.contains(p.getUniqueId()) || p.getLocation().distanceSquared(l) > 49) continue;
                p.damage(3 + r.tier * 1.5, r.boss);
                var v = p.getLocation().toVector().subtract(l.toVector());
                if (v.lengthSquared() > 0.01) p.setVelocity(v.normalize().multiply(0.9).setY(0.5));
            }
        } else if (r.mobs.size() < 8) { // Diener
            List<EntityType> m = THEMES.get(r.tier - 1).mobs();
            for (int i = 0; i < 2; i++) {
                Entity e = world.spawnEntity(l.clone().add(i * 2 - 1, 0, 0), m.getFirst(), CreatureSpawnEvent.SpawnReason.CUSTOM);
                if (e instanceof LivingEntity le) prepare(r, le, 1, 1);
            }
        } else r.boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1));
    }

    private static String clock(long ms) { return String.format("%d:%02d", ms / 60_000, ms / 1000 % 60); }

    private void end(Run r, boolean win, String reason) {
        if (r.over) return;
        r.over = true;
        r.running = false;
        long used = System.currentTimeMillis() - r.start;
        for (Player p : r.online()) {
            p.hideBossBar(r.bar);
            if (win) reward(r, p, used);
            else p.sendMessage(Text.prefixed("<red>⚔ Gruft gescheitert.</red> " + reason));
        }
        if (win) {
            String names = String.join(", ", r.online().stream().map(Player::getName).toList());
            String[] rec = features.store().global("gruft:rec:" + r.tier, "0;–").split(";", 2);
            long best = Long.parseLong(rec[0]);
            if (best == 0 || used < best) {
                features.store().setGlobal("gruft:rec:" + r.tier, used + ";" + names);
                plugin.getServer().broadcast(Text.prefixed("<gold>⚔ Neue Bestzeit in der Gruft!</gold> <white>" + THEMES.get(r.tier - 1).name() + "</white> <gray>" + clock(used) + " · " + names));
            }
        }
        for (UUID u : r.mobs) { Entity e = plugin.getServer().getEntity(u); if (e != null) e.remove(); }
        Runnable out = () -> {
            for (UUID u : List.copyOf(r.members)) leave(r, u);
            if (world != null) for (Entity e : world.getEntities())
                if (!(e instanceof Player) && Math.abs(e.getLocation().getX() - r.slot * SPACING) < SPACING / 2.0) e.remove();
            if (world != null) tickets(r.slot, false);
            slots[r.slot] = null;
        };
        if (plugin.isEnabled() && win) plugin.getServer().getScheduler().runTaskLater(plugin, out, 20L * 8);
        else out.run();
    }

    private void reward(Run r, Player p, long used) {
        UUID u = p.getUniqueId();
        p.showTitle(Title.title(Text.mm("<green><bold>GESCHAFFT!"), Text.mm("<gray>Zeit:</gray> <white>" + clock(used))));
        de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.ARENA_WIN);
        if (features.store().getLong(u, "gruft:tier") < r.tier) {
            features.store().set(u, "gruft:tier", String.valueOf(r.tier));
            if (r.tier < TIERS) p.sendMessage(Text.prefixed("<green>Neue Stufe freigeschaltet:</green> <white>" + THEMES.get(r.tier).name()));
        }
        features.store().add(u, "gruft:wins", 1);
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin")).toString();
        String[] d = features.store().get(u, "gruft:day", ";0").split(";");
        int n = d.length > 1 && d[0].equals(today) ? Integer.parseInt(d[1]) : 0;
        int max = plugin.getConfig().getInt("crypt.rewards-per-day", 5);
        if (n >= max) { p.sendMessage(Text.prefixed("<gray>Deine Belohnungen für heute hast du schon alle geholt.")); return; }
        features.store().set(u, "gruft:day", today + ";" + (n + 1));
        long coins = plugin.getConfig().getLong("crypt.coins", 1500) * r.tier;
        CrafterAPI.economy().ifPresent(e -> e.deposit(u, coins));
        ItemStack frag = plugin.customItems().create("siegelfragment");
        if (frag != null) {
            frag.setAmount(1 + r.tier / 2);
            p.getInventory().addItem(frag).values().forEach(x -> p.getWorld().dropItem(p.getLocation(), x));
        }
        Talismans.give(p, 2 + r.tier * 2);
        var crate = plugin.crates().byId(r.tier >= 3 ? "epic" : "common");
        if (crate != null) plugin.crates().giveKey(p, crate, 1);
        p.sendMessage(Text.prefixed("<gold>+" + String.format("%,d", coins) + " ⛁</gold> <gray>· Siegel-Fragmente:</gray> <white>" + (1 + r.tier / 2) + "</white> <gray>· Belohnungen heute:</gray> <white>" + (n + 1) + " / " + max));
    }

    /** Spieler aus dem Lauf nehmen & zurückbringen */
    private void leave(Run r, UUID u) {
        r.members.remove(u);
        r.alive.remove(u);
        runs.remove(u);
        Player p = plugin.getServer().getPlayer(u);
        if (p == null) return;
        p.hideBossBar(r.bar);
        if (!p.getWorld().equals(world)) return;
        reset(p);
        Location b = r.back.get(u);
        if (b == null || b.getWorld() == null || !p.teleport(b)) home(p);
    }

    private void reset(Player p) {
        if (p.getGameMode() == GameMode.SPECTATOR) p.setGameMode(GameMode.SURVIVAL);
        p.setFallDistance(0);
        p.setFireTicks(0);
        var h = p.getAttribute(Attribute.MAX_HEALTH);
        if (h != null) p.setHealth(h.getValue());
    }

    private void home(Player p) {
        Hub hub = features.get(Hub.class);
        Location l = hub == null ? null : hub.spawn();
        p.teleport(l != null ? l : plugin.getServer().getWorlds().getFirst().getSpawnLocation());
    }

    /* ── Regeln in der Gruft ── */

    private boolean here(World w) { return world != null && world.equals(w); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!here(e.getEntity().getWorld())) return;
        if (!(e.getEntity() instanceof Player p)) {
            // Monster nehmen keinen Schaden durch Ersticken oder gegenseitige Treffer
            if (e.getCause() == EntityDamageEvent.DamageCause.SUFFOCATION) e.setCancelled(true);
            return;
        }
        Run r = runs.get(p.getUniqueId());
        if (r == null || !r.running || e instanceof EntityDamageByEntityEvent be && player(be.getDamager()) != null) { e.setCancelled(true); return; }
        if (e.getFinalDamage() < p.getHealth()) return;
        e.setCancelled(true);
        r.alive.remove(p.getUniqueId());
        reset(p);
        p.setGameMode(GameMode.SPECTATOR);
        p.showTitle(Title.title(Text.mm("<red><bold>GEFALLEN"), Text.mm("<gray>Du schaust jetzt zu und behältst alle Items")));
        for (Player o : r.online()) if (o != p) o.sendMessage(Text.prefixed("<red>☠ <white>" + p.getName() + "</white> <gray>ist gefallen.</gray>"));
    }

    private static Player player(Entity d) {
        if (d instanceof Player p) return p;
        return d instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Player p ? p : null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!here(e.getLocation().getWorld())) return;
        if (e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL || e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.REINFORCEMENTS) e.setCancelled(true);
    }

    /** Tod trotz Schutz (z. B. /kill): Items behalten */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(org.bukkit.event.entity.PlayerDeathEvent e) {
        if (!here(e.getEntity().getWorld())) return;
        e.setKeepInventory(true);
        e.getDrops().clear();
        e.setKeepLevel(true);
        e.setDroppedExp(0);
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        if (!here(e.getEntity().getWorld()) || e.getEntity() instanceof Player) return;
        e.getDrops().clear(); // Belohnung gibt es am Ende
        e.setDroppedExp(Math.min(10, e.getDroppedExp()));
    }

    @EventHandler(ignoreCancelled = true) public void onBreak(BlockBreakEvent e) { if (here(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onPlace(BlockPlaceEvent e) { if (here(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onBucket(PlayerBucketEmptyEvent e) { if (here(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onExplode(EntityExplodeEvent e) { if (here(e.getLocation().getWorld())) e.blockList().clear(); }
    @EventHandler(ignoreCancelled = true) public void onChange(EntityChangeBlockEvent e) { if (here(e.getBlock().getWorld()) && !(e.getEntity() instanceof Player)) e.setCancelled(true); }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) { // per Befehl rausteleportiert
        if (!here(e.getFrom())) return;
        Player p = e.getPlayer();
        Run r = runs.get(p.getUniqueId());
        if (r != null && !r.over) {
            p.sendMessage(Text.prefixed("<gray>Du hast die Gruft verlassen."));
            leave(r, p.getUniqueId());
        }
        if (p.getGameMode() == GameMode.SPECTATOR && !p.hasPermission("crafterteam.crypt.admin")) p.setGameMode(GameMode.SURVIVAL);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        parties.remove(u);
        parties.values().forEach(s -> s.remove(u));
        invites.remove(u);
        Run r = runs.get(u);
        if (r != null) leave(r, u);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent e) { // nach Absturz: nie in der Gruft festhängen
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Player p = e.getPlayer();
            if (!p.isOnline() || runs.containsKey(p.getUniqueId()) || !p.getWorld().getName().endsWith(plugin.getConfig().getString("crypt.world", "crafter_crypt"))) return;
            reset(p);
            home(p);
        }, 10L);
    }

    /* ── Menü & Befehle ── */

    private final class View extends Menu {
        View(Player p) { super(p, "<red><bold>⚔ Die Gruft", 4); }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            int open = unlocked(u), slot = 11;
            for (int t = 1; t <= TIERS; t++) {
                int tier = t;
                Theme th = THEMES.get(t - 1);
                String[] rec = features.store().global("gruft:rec:" + t, "0;–").split(";", 2);
                boolean ok = t <= open;
                button(slot++, ItemBuilder.of(ok ? th.wall() : Material.GRAY_CONCRETE).amount(t).name((ok ? "<gold><bold>" : "<dark_gray>") + th.name())
                        .lore("<gray>Stufe:</gray> <white>" + t, "<gray>Endboss:</gray> <red>" + th.bossName(),
                                "<gray>Belohnung:</gray> <gold>" + String.format("%,d", plugin.getConfig().getLong("crypt.coins", 1500) * t) + " ⛁",
                                "<gray>Bestzeit:</gray> <white>" + (rec[0].equals("0") ? "–" : clock(Long.parseLong(rec[0])) + " (" + rec[1] + ")"), "",
                                ok ? "<green>▶ Starten" : "<red>Schaffe zuerst die Stufe davor").build(), e -> {
                    if (!ok) return;
                    viewer.closeInventory();
                    begin(viewer, tier);
                });
            }
            Set<UUID> party = parties.getOrDefault(u, Set.of());
            List<String> lore = new ArrayList<>();
            for (UUID m : party) lore.add("<white>" + de.crafterteam.core.util.Names.of(m));
            lore.add("<yellow>/gruft einladen <spieler>");
            item(22, ItemBuilder.of(Material.PLAYER_HEAD).name("<aqua>Deine Gruppe:</aqua> <white>" + (party.size() + 1) + " / 4").lore(lore).build());
            closeButton(31);
            fill();
        }
    }

    private void begin(Player p, int tier) {
        if (runs.containsKey(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Du bist schon in einer Gruft.")); return; }
        for (Set<UUID> s : parties.values()) if (s.contains(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Nur wer die Gruppe eröffnet hat, kann starten.")); return; }
        start(p, tier);
    }

    /** Selbsttest ohne Spieler: alle fünf Grüfte bauen, Monster & Boss erzeugen, Blöcke zählen, aufräumen */
    private void selfTest(int tier, java.util.function.Consumer<String> out) {
        if (world == null || slots[0] != null) { out.accept("Gruft-Test: Welt fehlt oder Platz 0 ist belegt"); return; }
        if (tier > TIERS) { out.accept("Gruft-Test: alle " + TIERS + " Stufen in Ordnung ✔"); return; }
        Run r = new Run(0, tier);
        slots[0] = r;
        build(r, () -> {
            Theme t = THEMES.get(tier - 1);
            boolean gate = r.at(0, 1, HALF + 1).getBlock().getType() == Material.IRON_BARS;
            openGate(r, 0);
            openGate(r, 1);
            boolean path = true;
            for (int z = -HALF; z <= STEP * 2 + HALF; z++) // Weg vom Eingang bis zum Boss frei, Boden fest
                path &= r.at(0, 0, z).getBlock().isPassable() && r.at(0, 1, z).getBlock().isPassable() && r.at(0, -1, z).getBlock().getType().isSolid();
            boolean way = path;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            r.wave = 4;
            spawnWave(r);
            boolean boss = r.boss != null && r.boss.isValid() && r.boss.getType() == t.boss();
            r.wave = 0;
            spawnWave(r);
            List<UUID> made = List.copyOf(r.mobs);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            long mobs = made.stream().filter(u -> plugin.getServer().getEntity(u) != null).count();
            for (UUID u : r.mobs) { Entity e = plugin.getServer().getEntity(u); if (e != null) e.remove(); }
            tickets(0, false);
            slots[0] = null;
            boolean ok = gate && way && boss && mobs == made.size() && mobs == 4 + tier; // ohne Spieler: 3 + Stufe Monster + Boss
            plugin.getLogger().info("Gruft-Test " + t.name() + ": Tor " + gate + ", Weg " + way + ", Boss " + boss + ", Monster " + mobs + "/" + made.size() + (ok ? " ✔" : " FEHLER"));
            if (ok) selfTest(tier + 1, out);
            }, 20L);
            }, 20L);
        });
    }

    @Override
    public void commands(Commands r) {
        Cmd.register(r, "wegruft", List.of(), "Gruft-Selbsttest (Admin)", "crafterteam.crypt.admin", (s, a) -> selfTest(1, m -> plugin.getLogger().info(m)));
        Cmd.player(r, "gruft", List.of("crypt", "dungeon"), "Dungeon für 1–4 Spieler mit Wellen & Endboss", (p, a) -> {
            UUID u = p.getUniqueId();
            String s = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            switch (s) {
                case "einladen", "invite" -> {
                    Player t = a.length < 2 ? null : plugin.getServer().getPlayerExact(a[1]);
                    if (t == null || t == p) { p.sendMessage(Text.prefixed("<error>Spieler nicht online.")); return; }
                    if (parties.getOrDefault(u, Set.of()).size() >= 3) { p.sendMessage(Text.prefixed("<error>Deine Gruppe ist voll.")); return; }
                    invites.put(t.getUniqueId(), u);
                    p.sendMessage(Text.prefixed("<success>Eingeladen:</success> <white>" + t.getName()));
                    t.sendMessage(Text.prefixed("<gold>⚔ <white>" + p.getName() + "</white></gold> <gray>lädt dich in die Gruft ein.</gray> <click:run_command:'/gruft annehmen'><green><bold>[Annehmen]</bold></green></click>"));
                }
                case "annehmen", "beitreten", "join" -> {
                    UUID l = invites.remove(u);
                    Player lead = l == null ? null : plugin.getServer().getPlayer(l);
                    if (lead == null || runs.containsKey(l)) { p.sendMessage(Text.prefixed("<gray>Du hast keine offene Einladung.")); return; }
                    parties.remove(u);
                    parties.values().forEach(x -> x.remove(u));
                    Set<UUID> party = parties.computeIfAbsent(l, k -> new LinkedHashSet<>());
                    if (party.size() >= 3) { p.sendMessage(Text.prefixed("<error>Die Gruppe ist schon voll.")); return; }
                    party.add(u);
                    p.sendMessage(Text.prefixed("<success>Du bist in der Gruppe von</success> <white>" + lead.getName()));
                    lead.sendMessage(Text.prefixed("<success>Neu in deiner Gruppe:</success> <white>" + p.getName()));
                }
                case "verlassen", "leave" -> {
                    Run run = runs.get(u);
                    if (run != null) leave(run, u);
                    parties.remove(u);
                    parties.values().forEach(x -> x.remove(u));
                    p.sendMessage(Text.prefixed("<gray>Du hast die Gruft verlassen."));
                }
                default -> new View(p).open();
            }
        });
    }
}
