package de.crafterteam.gameplay.npc;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ⚔ Welt-Bosse in ALLEN Farmwelten (Überwelt, Nether, End, Aether):
 * <ul>
 *   <li>Jeder Typ gehört zu einer Welt ({@code world: wild|nether|end|aether}) und hat eine Fähigkeit:
 *       MINIONS, LIGHTNING, FIRE, FIREBALL, WIND, LEVITATE, WITHER, POISON, TELEPORT</li>
 *   <li>Automatisch alle X Minuten in einer Farmwelt mit Spielern (in der Nähe eines Spielers)</li>
 *   <li>Boss-Altäre (Strukturen mit verstärktem Tiefenschiefer) + 🔮 Boss-Siegel → Boss beschwören</li>
 *   <li>Bossleiste für Spieler in der Nähe, Kill = Coins + Kristalle + Crate-Key (+ Chance auf Boss-Siegel)</li>
 * </ul>
 */
public final class BossManager implements Listener {

    private record BossType(String id, String name, EntityType entity, double health, long money, String crate,
                            String ability, String world, EntityType minion, int crystals, String season) {}

    /** Altar-Block: im Survival nicht abbau- oder herstellbar → Altäre lassen sich nicht nachbauen. */
    public static final Material ALTAR = Material.REINFORCED_DEEPSLATE;

    private final GameplayPlugin plugin;
    private final NamespacedKey bossTag;
    private final List<BossType> types = new ArrayList<>();
    private final List<LivingEntity> alive = new ArrayList<>();
    private final Map<LivingEntity, BossBar> bars = new HashMap<>();
    private final Map<String, Long> altarCooldown = new HashMap<>();

    public BossManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        this.bossTag = new NamespacedKey(plugin, "world_boss");
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("boss.types");
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection b = sec.getConfigurationSection(id);
                if (b == null) continue;
                try {
                    types.add(new BossType(id, b.getString("name", id),
                            EntityType.valueOf(b.getString("entity", "ZOMBIE").toUpperCase()),
                            b.getDouble("health", 300), b.getLong("money", 5000),
                            b.getString("crate", "epic"), b.getString("ability", "MINIONS").toUpperCase(),
                            b.getString("world", "wild").toLowerCase(),
                            EntityType.valueOf(b.getString("minion", "ZOMBIE").toUpperCase()),
                            b.getInt("crystals", 5), b.getString("season", "")));
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("Boss " + id + ": unbekannter Entity-Typ – übersprungen");
                }
            }
        }
    }

    public void startTask() {
        long interval = 20L * 60 * plugin.getConfig().getLong("boss.interval-minutes", 90);
        // Automatische Bosse nur noch, wenn eingeschaltet – sonst NUR über Altar + hergestelltes Boss-Siegel
        if (plugin.getConfig().getBoolean("boss.auto-spawn", false))
            plugin.getServer().getScheduler().runTaskTimer(plugin, this::spawnBoss, interval, interval);
        // Fähigkeiten alle X Sekunden (Standard 6), Bossleisten jede Sekunde
        long abil = 20L * Math.max(2, plugin.getConfig().getInt("boss.difficulty.ability-interval-seconds", 6));
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickAbilities, abil, abil);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickBars, 20L, 20L);
    }

    /* ── Welten ───────────────────────────────────── */

    private World world(String key) {
        return switch (key) {
            case "nether" -> plugin.wildNether();
            case "end" -> plugin.wildEnd();
            case "aether" -> plugin.aetherWorld();
            default -> plugin.wildWorld();
        };
    }

    private String key(World world) {
        if (world == null) return "";
        if (world.equals(plugin.wildNether())) return "nether";
        if (world.equals(plugin.wildEnd())) return "end";
        if (world.equals(plugin.aetherWorld())) return "aether";
        if (world.equals(plugin.wildWorld())) return "wild";
        return "";
    }

    /** Saison-Bosse (season: christmas) nur während des Events – siehe SeasonEvents. */
    private static final java.util.Set<String> ACTIVE_SEASONS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static void setSeasonActive(String season, boolean active) {
        if (active) ACTIVE_SEASONS.add(season);
        else ACTIVE_SEASONS.remove(season);
    }

    private List<BossType> typesFor(String world) {
        return types.stream().filter(t -> t.world().equals(world)
                && (t.season().isBlank() || ACTIVE_SEASONS.contains(t.season()))).toList();
    }

    /** Boss eines bestimmten Typs beschwören (Dungeons, Events). */
    public LivingEntity spawnAt(String typeId, Location loc, Player summoner) {
        BossType type = types.stream().filter(t -> t.id().equals(typeId)).findFirst().orElse(null);
        if (type == null) {
            plugin.getLogger().warning("Unbekannter Boss-Typ: " + typeId);
            return null;
        }
        return spawn(type, loc, summoner);
    }

    public boolean isBoss(org.bukkit.entity.Entity e) {
        return e instanceof LivingEntity le && typeOf(le) != null;
    }

    /* ── Spawnen ──────────────────────────────────── */

    /** Automatischer Boss: in einer Farmwelt mit Spielern (sonst Überwelt), in der Nähe eines Spielers. */
    public void spawnBoss() {
        var rng = ThreadLocalRandom.current();
        List<String> candidates = new ArrayList<>();
        for (String w : List.of("wild", "nether", "end", "aether")) {
            World world = world(w);
            if (world != null && !world.getPlayers().isEmpty() && !typesFor(w).isEmpty()) candidates.add(w);
        }
        String key = candidates.isEmpty() ? "wild" : candidates.get(rng.nextInt(candidates.size()));
        World world = world(key);
        List<BossType> list = typesFor(key);
        if (world == null || list.isEmpty()) return;
        BossType type = list.get(rng.nextInt(list.size()));

        if (!world.getPlayers().isEmpty()) {
            Player near = world.getPlayers().get(rng.nextInt(world.getPlayers().size()));
            Location base = near.getLocation();
            double angle = rng.nextDouble(Math.PI * 2);
            int x = base.getBlockX() + (int) (Math.cos(angle) * 25);
            int z = base.getBlockZ() + (int) (Math.sin(angle) * 25);
            world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(c -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                int y = world.getHighestBlockYAt(x, z);
                // Aether/End: kein Boden (Void) → auf Höhe des Spielers
                Location loc = y <= world.getMinHeight() + 1 || (key.equals("nether") && y >= 120)
                        ? base.clone().add(Math.cos(angle) * 8, 1, Math.sin(angle) * 8)
                        : new Location(world, x + 0.5, y + 1, z + 0.5);
                spawn(type, loc, null);
            }));
            return;
        }
        int x = rng.nextInt(-150, 151);
        int z = rng.nextInt(-150, 151);
        world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> plugin.getServer().getScheduler().runTask(plugin,
                () -> spawn(type, new Location(world, x + 0.5, world.getHighestBlockYAt(x, z) + 1, z + 0.5), null)));
    }

    private LivingEntity spawn(BossType type, Location loc, Player summoner) {
        World world = loc.getWorld();
        LivingEntity boss = (LivingEntity) world.spawnEntity(loc, type.entity());
        // ☠ Schwierigkeit: mehr Leben (skaliert mit Spielern in der Nähe), mehr Schaden, Rüstung, kaum Rückstoß
        var d = plugin.getConfig();
        int fighters = Math.max(1, world.getNearbyPlayers(loc, 48).size());
        double hp = type.health() * d.getDouble("boss.difficulty.health-multiplier", 2.5)
                * (1 + d.getDouble("boss.difficulty.per-player", 0.5) * (fighters - 1));
        hp = Math.min(hp, 2048 * 8);
        var attr = boss.getAttribute(Attribute.MAX_HEALTH);
        if (attr != null) attr.setBaseValue(hp);
        boss.setHealth(attr != null ? hp : boss.getHealth());
        var dmg = boss.getAttribute(Attribute.ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(Math.max(4, dmg.getBaseValue()) * d.getDouble("boss.difficulty.damage-multiplier", 1.8));
        var armor = boss.getAttribute(Attribute.ARMOR);
        if (armor != null) armor.setBaseValue(d.getDouble("boss.difficulty.armor", 12));
        var kb = boss.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (kb != null) kb.setBaseValue(0.9);
        var follow = boss.getAttribute(Attribute.FOLLOW_RANGE);
        if (follow != null) follow.setBaseValue(40);
        boss.setGlowing(true);
        boss.setPersistent(true);
        boss.setRemoveWhenFarAway(false);
        if (boss instanceof Zombie zombie) zombie.setAdult();
        boss.customName(Text.mm(type.name()));
        boss.setCustomNameVisible(true);
        boss.getPersistentDataContainer().set(bossTag, PersistentDataType.STRING, type.id());
        // 🧊 3D-Modell statt Vanilla-Mob (Resource-Pack): Mob unsichtbar, Modell folgt ihm
        String model = plugin.getConfig().getString("boss.types." + type.id() + ".model");
        if (model != null && !model.isBlank() && !model.equals("-") && ModelNpcs.has(model)) {
            boss.setInvisible(true);
            boss.setGlowing(false);
            boss.setSilent(false);
            if (boss.getEquipment() != null) {
                boss.getEquipment().clear();
            }
            float scale = (float) plugin.getConfig().getDouble("boss.types." + type.id() + ".model-scale", 1.6);
            ModelNpcs.registerFollower("boss:" + boss.getUniqueId(), model, boss, scale);
        }
        if (summoner != null && boss instanceof Mob mob) mob.setTarget(summoner);
        alive.add(boss);
        bars.put(boss, BossBar.bossBar(Text.mm(type.name()), 1f, color(type.world()), BossBar.Overlay.NOTCHED_10));
        world.spawnParticle(Particle.EXPLOSION_EMITTER, loc, 2);
        de.crafterteam.core.gui.Sfx.at(loc, de.crafterteam.core.gui.Sfx.S.BOSS_ROAR, 64);
        String where = switch (type.world()) {
            case "dungeon" -> "in einem Aether-Dungeon";
            case "nether" -> "im Nether";
            case "end" -> "im End";
            case "aether" -> "im Aether";
            default -> "in der Farmwelt";
        };
        plugin.getServer().broadcast(Text.prefixed(type.name() + " <gray>ist " + where + " erschienen! <dark_gray>(<white>"
                + loc.getBlockX() + " / " + loc.getBlockZ() + "</white>)"
                + (summoner != null ? " <gray>– beschworen von <primary>" + summoner.getName() : "")));
        return boss;
    }

    private static BossBar.Color color(String world) {
        return switch (world) {
            case "nether" -> BossBar.Color.RED;
            case "end" -> BossBar.Color.PURPLE;
            case "aether" -> BossBar.Color.BLUE;
            default -> BossBar.Color.YELLOW;
        };
    }

    /* ── Boss-Altar + Boss-Siegel ─────────────────── */

    @EventHandler(ignoreCancelled = false)
    public void onAltar(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != ALTAR) return;
        String key = key(block.getWorld());
        if (key.isEmpty()) return;
        Player player = event.getPlayer();
        event.setCancelled(true);
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!"bosssiegel".equals(plugin.customItems().idOf(hand))) {
            player.sendMessage(Text.prefixed("<gray>Ein uralter Altar… <white>Halte ein <light_purple>🔮 Boss-Siegel</light_purple> "
                    + "in der Hand<gray>, um einen Boss zu beschwören. <dark_gray>(Herstellen: 4 Siegel-Fragmente + 4 Goldblöcke + 1 Diamantblock – /rezepte)"));
            return;
        }
        String pos = block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
        long cooldown = 1000L * 60 * plugin.getConfig().getLong("boss.altar-cooldown-minutes", 10);
        Long last = altarCooldown.get(pos);
        if (last != null && System.currentTimeMillis() - last < cooldown) {
            player.sendMessage(Text.prefixed("<error>Der Altar lädt sich noch auf <gray>("
                    + ((cooldown - (System.currentTimeMillis() - last)) / 60000 + 1) + " min)"));
            return;
        }
        List<BossType> list = typesFor(key);
        if (list.isEmpty()) return;
        altarCooldown.put(pos, System.currentTimeMillis());
        hand.setAmount(hand.getAmount() - 1);
        BossType type = list.get(ThreadLocalRandom.current().nextInt(list.size()));
        Location loc = block.getLocation().add(0.5, 2, 0.5);
        block.getWorld().strikeLightningEffect(loc);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> spawn(type, loc, player), 40L);
    }

    /* ── Fähigkeiten ──────────────────────────────── */

    private BossType typeOf(LivingEntity boss) {
        String typeId = boss.getPersistentDataContainer().get(bossTag, PersistentDataType.STRING);
        return typeId == null ? null : types.stream().filter(t -> t.id().equals(typeId)).findFirst().orElse(null);
    }

    private void tickAbilities() {
        var rng = ThreadLocalRandom.current();
        Iterator<LivingEntity> iterator = alive.iterator();
        while (iterator.hasNext()) {
            LivingEntity boss = iterator.next();
            if (!boss.isValid() || boss.isDead()) {
                iterator.remove();
                removeBar(boss);
                continue;
            }
            BossType type = typeOf(boss);
            if (type == null) continue;
            List<Player> nearby = boss.getWorld().getNearbyPlayers(boss.getLocation(), 14).stream().toList();
            if (nearby.isEmpty()) continue;
            Player target = nearby.get(rng.nextInt(nearby.size()));
            if (boss instanceof Mob mob && mob.getTarget() == null) mob.setTarget(target);
            for (int round = 0; round < (enraged.contains(boss.getUniqueId()) ? 2 : 1); round++)
            switch (type.ability()) {
                case "MINIONS" -> {
                    for (int i = 0; i < 3; i++) {
                        var e = boss.getWorld().spawnEntity(boss.getLocation()
                                .add(rng.nextDouble(-3, 3), 0, rng.nextDouble(-3, 3)), type.minion());
                        if (e instanceof Mob minion) minion.setTarget(target);
                    }
                    nearby.forEach(p -> p.sendActionBar(Text.mm("<red>⚔ " + "Der Boss ruft Diener!")));
                }
                case "LIGHTNING" -> nearby.forEach(p -> {
                    boss.getWorld().strikeLightningEffect(p.getLocation());
                    p.damage(3, boss);
                });
                case "FIRE" -> nearby.forEach(p -> p.setFireTicks(60));
                case "FIREBALL" -> {
                    var dir = target.getEyeLocation().toVector().subtract(boss.getEyeLocation().toVector());
                    if (dir.lengthSquared() < 0.01) dir.setY(1);
                    dir.normalize();
                    LargeFireball ball = boss.launchProjectile(LargeFireball.class, dir.multiply(0.8));
                    ball.setYield(1.5f);
                    ball.setIsIncendiary(false); // keine Brände in der Farmwelt
                }
                case "WIND" -> nearby.forEach(p -> {
                    // Sturmstoß: alle in die Luft – im Aether gefährlich!
                    var push = p.getLocation().toVector().subtract(boss.getLocation().toVector());
                    if (push.lengthSquared() < 0.01) push.setY(1); // steht genau im Boss
                    p.setVelocity(p.getVelocity().setY(1.1).add(push.normalize().multiply(0.6)));
                    p.getWorld().spawnParticle(Particle.GUST, p.getLocation(), 3);
                });
                case "LEVITATE" -> nearby.forEach(p -> p.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 50, 1)));
                case "WITHER" -> nearby.forEach(p -> p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 80, 1)));
                case "POISON" -> nearby.forEach(p -> p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 1)));
                case "FREEZE" -> nearby.forEach(p -> {
                    p.setFreezeTicks(Math.min(p.getMaxFreezeTicks() + 60, p.getFreezeTicks() + 120));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                    p.getWorld().spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0.02);
                });
                case "SUN" -> nearby.forEach(p -> {
                    p.setFireTicks(80);
                    boss.getWorld().strikeLightningEffect(p.getLocation());
                    p.damage(4, boss);
                });
                case "TELEPORT" -> {
                    Location behind = target.getLocation().add(target.getLocation().getDirection().multiply(-2));
                    behind.setY(target.getLocation().getY());
                    boss.teleport(behind);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
                    target.getWorld().spawnParticle(Particle.PORTAL, behind, 40);
                }
                default -> { }
            }
        }
    }

    private void tickBars() {
        for (var entry : new ArrayList<>(bars.entrySet())) {
            LivingEntity boss = entry.getKey();
            BossBar bar = entry.getValue();
            if (!boss.isValid() || boss.isDead()) {
                removeBar(boss);
                continue;
            }
            var max = boss.getAttribute(Attribute.MAX_HEALTH);
            double pct = boss.getHealth() / (max == null ? boss.getHealth() : max.getValue());
            bar.progress((float) Math.max(0, Math.min(1, pct)));
            phases(boss, pct);
            for (Player p : boss.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(boss.getLocation()) < 48 * 48) p.showBossBar(bar);
                else p.hideBossBar(bar);
            }
        }
    }

    /* ── Phasen ─────────────────────────────────── */

    private final java.util.Set<java.util.UUID> enraged = new java.util.HashSet<>();
    private final java.util.Set<java.util.UUID> lastStand = new java.util.HashSet<>();
    private final Map<java.util.UUID, Long> shielded = new HashMap<>();

    /** Phase 2 (< 50 %): Wut – schneller, stärker, Dienerwelle. Phase 3 (< 20 %): Schutzschild + Heilung durch Diener. */
    private void phases(LivingEntity boss, double pct) {
        BossType type = typeOf(boss);
        if (type == null) return;
        var rng = ThreadLocalRandom.current();
        java.util.UUID id = boss.getUniqueId();
        if (pct < 0.5 && enraged.add(id)) {
            boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, 1));
            boss.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, PotionEffect.INFINITE_DURATION, 1));
            boss.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, boss.getLocation().add(0, 2, 0), 20, 1, 1, 1);
            for (int i = 0; i < 4; i++) boss.getWorld().spawnEntity(boss.getLocation().add(rng.nextDouble(-4, 4), 0, rng.nextDouble(-4, 4)), type.minion());
            boss.getWorld().getNearbyPlayers(boss.getLocation(), 40).forEach(p -> p.showTitle(net.kyori.adventure.title.Title.title(
                    Text.mm("<red><bold>WUT!"), Text.mm(type.name() + " <gray>wird stärker…"))));
            de.crafterteam.core.gui.Sfx.at(boss.getLocation(), de.crafterteam.core.gui.Sfx.S.BOSS_ROAR, 64);
        }
        if (pct < 0.2 && lastStand.add(id)) {
            shielded.put(id, System.currentTimeMillis() + 10_000);
            boss.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 200, 2));
            for (int i = 0; i < 6; i++) boss.getWorld().spawnEntity(boss.getLocation().add(rng.nextDouble(-5, 5), 0, rng.nextDouble(-5, 5)), type.minion());
            boss.getWorld().getNearbyPlayers(boss.getLocation(), 40).forEach(p -> p.showTitle(net.kyori.adventure.title.Title.title(
                    Text.mm("<gold><bold>LETZTES GEFECHT"), Text.mm("<gray>Schild aktiv – besiegt die Diener!"))));
        }
        if (enraged.contains(id) && boss.getTicksLived() % 3 == 0) boss.getWorld().spawnParticle(Particle.FLAME, boss.getLocation().add(0, 1, 0), 4, 0.4, 0.8, 0.4, 0.01);
    }

    private void removeBar(LivingEntity boss) {
        enraged.remove(boss.getUniqueId());
        lastStand.remove(boss.getUniqueId());
        shielded.remove(boss.getUniqueId());
        BossBar bar = bars.remove(boss);
        if (bar != null) plugin.getServer().getOnlinePlayers().forEach(p -> p.hideBossBar(bar));
    }

    /** Bosse nehmen keinen Fall-/Erstickungsschaden (Aether!). */
    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity le) || typeOf(le) == null) return;
        // Kein One-Shot mit OP-Ausrüstung: max. X % der Lebenspunkte pro Treffer
        var max = le.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) event.setDamage(Math.min(event.getDamage(), max.getValue() * plugin.getConfig().getDouble("boss.difficulty.max-hit-percent", 0.05)));
        if (enraged.contains(le.getUniqueId()) && shielded.getOrDefault(le.getUniqueId(), 0L) > System.currentTimeMillis()) {
            event.setDamage(event.getDamage() * 0.25);
            le.getWorld().spawnParticle(Particle.ENCHANTED_HIT, le.getLocation().add(0, 1.5, 0), 6, 0.4, 0.6, 0.4, 0.1);
        }
        switch (event.getCause()) {
            case FALL, SUFFOCATION, ENTITY_EXPLOSION, BLOCK_EXPLOSION -> event.setCancelled(true);
            case VOID -> {
                event.setCancelled(true);
                le.teleport(le.getWorld().getSpawnLocation());
            }
            default -> { }
        }
    }

    /** Für das Sammelbuch: [id, Name (MiniMessage)] aller Boss-Typen */
    public List<String[]> catalog() {
        List<String[]> l = new ArrayList<>();
        for (BossType t : types) l.add(new String[]{t.id(), t.name()});
        return l;
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        BossType type = typeOf(event.getEntity());
        if (type == null) return;
        removeBar(event.getEntity());
        alive.remove(event.getEntity());
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        var feats = plugin.features();
        if (feats != null && feats.store().loaded(killer.getUniqueId())) feats.store().add(killer.getUniqueId(), "boss:kills:" + type.id(), 1);
        CrafterAPI.economy().ifPresent(eco -> eco.deposit(killer.getUniqueId(), type.money()));
        plugin.paths().progress().add(killer, de.crafterteam.gameplay.path.CityProgress.Stat.BOSSES, 1);
        plugin.boosters().addCrystals(killer.getUniqueId(), type.crystals());
        var crate = plugin.crates().byId(type.crate());
        if (crate != null) plugin.crates().giveKey(killer, crate, 1);
        de.crafterteam.gameplay.content.Talismans.give(killer, 8);
        // Siegel-Fragmente für das nächste Boss-Siegel (Rezept)
        int frags = ThreadLocalRandom.current().nextInt(plugin.getConfig().getInt("boss.fragments-min", 1), plugin.getConfig().getInt("boss.fragments-max", 3) + 1);
        ItemStack frag = plugin.customItems().create("siegelfragment");
        if (frag != null) { frag.setAmount(frags); event.getDrops().add(frag); }
        plugin.getServer().broadcast(Text.prefixed("<gold>⚔ <primary>" + killer.getName()
                + "</primary> <gray>hat " + type.name() + " <gray>besiegt! <dark_gray>(+"
                + String.format("%,d", type.money()) + " ⛁ · " + type.crystals() + " ❖ · " + type.crate() + "-Key)"));
    }
}
