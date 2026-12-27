package de.crafterteam.gameplay.wild;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ☁ Aether-Mechaniken:
 * <ul>
 *   <li><b>Portal</b>: Rahmen aus Glowstone (wie ein Netherportal, 2×3 bis 21×21) + Wassereimer hinein →
 *       Portal in den Aether. Im Aether entsteht automatisch ein Rückportal.</li>
 *   <li><b>Wolken</b>: weiß = weich (kein Fallschaden), blau = Sprungwolke, gold = Schwebewolke</li>
 *   <li><b>Aus dem Aether fallen</b> = in der Farmwelt mit Sanftem Fall vom Himmel landen</li>
 *   <li><b>Himmelsschweine</b>: Schweine im Aether haben goldene Flügel – mit Sattel kann man auf ihnen fliegen
 *       (Blickrichtung + vorwärts, Springen = steigen, Schleichen = absteigen)</li>
 * </ul>
 */
public final class AetherListener implements Listener {

    private final GameplayPlugin plugin;
    private final NamespacedKey skyPigKey;
    private final NamespacedKey wingsKey;
    private final File portalFile;
    /** Wasserblöcke aller Portale: "welt:x:y:z" */
    private final Set<String> portalBlocks = new HashSet<>();
    private final Map<UUID, Long> portalCooldown = new HashMap<>();
    private final Set<UUID> skyPigs = new HashSet<>();

    public AetherListener(GameplayPlugin plugin) {
        this.plugin = plugin;
        this.skyPigKey = new NamespacedKey(plugin, "sky_pig");
        this.wingsKey = new NamespacedKey(plugin, "sky_wings");
        this.portalFile = new File(plugin.getDataFolder(), "aether-portals.yml");
        load();
    }

    private World aether() {
        return plugin.aetherWorld();
    }

    private boolean portalWorld(World w) {
        if (w == null) return false;
        if (w.equals(aether())) return true;
        List<String> allowed = plugin.getConfig().getStringList("aether.portal.worlds");
        return allowed.isEmpty() ? w.equals(plugin.wildWorld()) : allowed.contains(w.getName());
    }

    /** Fliegende Himmelsschweine steuern (jeden Tick). */
    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickPigs, 1L, 1L);
        // vorhandene Himmelsschweine nach Neustart wiederfinden
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (aether() == null) return;
            for (Pig pig : aether().getEntitiesByClass(Pig.class)) {
                if (pig.getPersistentDataContainer().has(skyPigKey)) skyPigs.add(pig.getUniqueId());
            }
        }, 100L);
    }

    /* ═══════════════ Portal ═══════════════ */

    private static String key(Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    private void load() {
        if (!portalFile.exists()) return;
        portalBlocks.addAll(YamlConfiguration.loadConfiguration(portalFile).getStringList("blocks"));
    }

    private void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("blocks", new ArrayList<>(portalBlocks));
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                yml.save(portalFile);
            } catch (Exception e) {
                plugin.getLogger().warning("aether-portals.yml: " + e.getMessage());
            }
        });
    }

    /** Glowstone-Rahmen um {@code start} suchen (Ebene X oder Z). Liefert die Innenblöcke oder null. */
    private List<Block> findFrame(Block start) {
        for (BlockFace axis : new BlockFace[]{BlockFace.EAST, BlockFace.SOUTH}) {
            List<Block> inside = frame(start, axis);
            if (inside != null) return inside;
        }
        return null;
    }

    private List<Block> frame(Block start, BlockFace axis) {
        if (!start.isEmpty() && start.getType() != Material.WATER) return null;
        // nach unten bis Glowstone
        Block bottom = start;
        for (int i = 0; i < 21 && isInside(bottom.getRelative(BlockFace.DOWN)); i++) bottom = bottom.getRelative(BlockFace.DOWN);
        if (bottom.getRelative(BlockFace.DOWN).getType() != Material.GLOWSTONE) return null;
        // nach "links" bis Glowstone
        Block left = bottom;
        BlockFace back = axis.getOppositeFace();
        for (int i = 0; i < 21 && isInside(left.getRelative(back)); i++) left = left.getRelative(back);
        if (left.getRelative(back).getType() != Material.GLOWSTONE) return null;
        int width = 0;
        while (width < 22 && isInside(left.getRelative(axis, width))) width++;
        if (width < 2 || width > 21 || left.getRelative(axis, width).getType() != Material.GLOWSTONE) return null;
        int height = 0;
        while (height < 22 && isInside(left.getRelative(BlockFace.UP, height))) height++;
        if (height < 3 || height > 21) return null;
        List<Block> inside = new ArrayList<>();
        for (int w = 0; w < width; w++) {
            if (left.getRelative(axis, w).getRelative(BlockFace.DOWN).getType() != Material.GLOWSTONE) return null;
            if (left.getRelative(axis, w).getRelative(BlockFace.UP, height).getType() != Material.GLOWSTONE) return null;
            for (int h = 0; h < height; h++) {
                Block b = left.getRelative(axis, w).getRelative(BlockFace.UP, h);
                if (!isInside(b)) return null;
                inside.add(b);
            }
        }
        for (int h = 0; h < height; h++) {
            if (left.getRelative(back).getRelative(BlockFace.UP, h).getType() != Material.GLOWSTONE) return null;
            if (left.getRelative(axis, width).getRelative(BlockFace.UP, h).getType() != Material.GLOWSTONE) return null;
        }
        return inside;
    }

    private static boolean isInside(Block b) {
        return b.isEmpty() || b.getType() == Material.WATER;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent event) {
        if (event.getBucket() != Material.WATER_BUCKET) return;
        Block target = event.getBlock();
        if (!portalWorld(target.getWorld())) return;
        List<Block> inside = findFrame(target);
        if (inside == null) return;
        event.setCancelled(true);
        createPortal(inside);
        Player p = event.getPlayer();
        p.playSound(Sound.sound(Key.key("minecraft", "block.portal.trigger"), Sound.Source.BLOCK, 0.6f, 1.6f));
        p.sendMessage(Text.prefixed("<aqua>☁ Das Portal in den Aether ist offen!"));
    }

    private void createPortal(List<Block> inside) {
        for (Block b : inside) {
            b.setType(Material.WATER, false);
            portalBlocks.add(key(b));
        }
        save();
    }

    /** Portalwasser fließt nicht aus. */
    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (!portalBlocks.isEmpty() && portalBlocks.contains(key(event.getBlock()))) event.setCancelled(true);
    }

    /** Glowstone oder Wasser kaputt → Portal schließen. */
    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (portalBlocks.isEmpty() || event.getBlock().getType() != Material.GLOWSTONE) return;
        for (BlockFace face : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
                BlockFace.EAST, BlockFace.WEST}) {
            Block n = event.getBlock().getRelative(face);
            if (portalBlocks.contains(key(n))) {
                closePortal(n);
                return;
            }
        }
    }

    private void closePortal(Block start) {
        List<Block> queue = new ArrayList<>(List.of(start));
        while (!queue.isEmpty()) {
            Block b = queue.removeLast();
            if (!portalBlocks.remove(key(b))) continue;
            b.setType(Material.AIR, false);
            for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
                    BlockFace.EAST, BlockFace.WEST}) queue.add(b.getRelative(f));
        }
        save();
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) {
            return;
        }
        Player player = event.getPlayer();
        Block feet = event.getTo().getBlock();

        // ── Portal ──
        if (feet.getType() == Material.WATER && !portalBlocks.isEmpty() && portalBlocks.contains(key(feet))) {
            long now = System.currentTimeMillis();
            Long last = portalCooldown.get(player.getUniqueId());
            if (last != null && now - last < 5000) return;
            portalCooldown.put(player.getUniqueId(), now);
            travel(player, feet.getLocation());
            return;
        }

        if (!player.getWorld().equals(aether())) return;
        Block below = feet.getRelative(BlockFace.DOWN);
        // ── Sprungwolke ──
        if (below.getType() == AetherGenerator.BLUE_CLOUD) {
            player.setVelocity(player.getVelocity().setY(1.6));
            player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 10, 0.3, 0.1, 0.3, 0.02);
            player.playSound(Sound.sound(Key.key("minecraft", "entity.slime.jump"), Sound.Source.BLOCK, 0.7f, 1.4f));
        } else if (below.getType() == AetherGenerator.GOLD_CLOUD || feet.getType() == AetherGenerator.GOLD_CLOUD) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 60, 0, true, false));
        }
        // ── aus dem Aether gefallen ──
        if (event.getTo().getY() < aether().getMinHeight() + 5) fallOut(player);
    }

    private void travel(Player player, Location from) {
        World target;
        boolean toAether = !from.getWorld().equals(aether());
        if (toAether) {
            target = aether();
        } else {
            target = plugin.wildWorld();
        }
        if (target == null) return;
        int x = from.getBlockX(), z = from.getBlockZ();
        player.sendActionBar(Text.mm(toAether ? "<aqua>☁ Auf in den Aether…" : "<green>↓ Zurück auf die Erde…"));
        // alle Chunks, die gleich abgesucht werden, vorher im Hintergrund laden (sonst Ruckler beim ersten Betreten)
        int r = toAether ? 48 : 0;
        target.getChunksAtAsync((x - r) >> 4, (z - r) >> 4, (x + r) >> 4, (z + r) >> 4, true, () -> {
            if (!player.isOnline()) return;
            Location dest = toAether ? findAetherLanding(target, x, z) : new Location(target, x + 0.5,
                    target.getHighestBlockYAt(x, z) + 1, z + 0.5);
            if (toAether) ensureReturnPortal(dest);
            player.teleportAsync(dest).thenRun(() -> player.playSound(
                    Sound.sound(Key.key("minecraft", "block.portal.travel"), Sound.Source.BLOCK, 0.3f, 1.5f)));
        });
    }

    /** Insel in der Nähe finden, sonst Plattform aus Wolken bauen. */
    private Location findAetherLanding(World w, int x, int z) {
        for (int r = 0; r <= 48; r += 8) {
            for (int dx = -r; dx <= r; dx += 8) {
                for (int dz = -r; dz <= r; dz += 8) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue; // innere Ringe sind schon geprüft
                    int y = w.getHighestBlockYAt(x + dx, z + dz);
                    Block b = w.getBlockAt(x + dx, y, z + dz);
                    if (y > 95 && b.getType() == Material.GRASS_BLOCK) return b.getLocation().add(0.5, 1, 0.5);
                }
            }
        }
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) w.getBlockAt(x + dx, 120, z + dz).setType(AetherGenerator.CLOUD);
        return new Location(w, x + 0.5, 121, z + 0.5);
    }

    /** Rückportal neben dem Ankunftsort, falls in der Nähe keins existiert. */
    private void ensureReturnPortal(Location at) {
        String prefix = at.getWorld().getName() + ":";
        for (String k : portalBlocks) {
            if (!k.startsWith(prefix)) continue;
            String[] p = k.split(":");
            if (Math.abs(Integer.parseInt(p[1]) - at.getBlockX()) < 32 && Math.abs(Integer.parseInt(p[3]) - at.getBlockZ()) < 32) return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Block base = at.getBlock().getRelative(3, -1, 0);
            List<Block> inside = new ArrayList<>();
            for (int dz = -1; dz <= 2; dz++) {
                for (int dy = 0; dy <= 4; dy++) {
                    Block b = base.getRelative(0, dy, dz);
                    boolean frame = dz == -1 || dz == 2 || dy == 0 || dy == 4;
                    if (frame) b.setType(Material.GLOWSTONE, false);
                    else inside.add(b);
                }
            }
            createPortal(inside);
        });
    }

    private void fallOut(Player player) {
        World earth = plugin.wildWorld();
        if (earth == null) return;
        Location dest = new Location(earth, player.getLocation().getX(), Math.min(earth.getMaxHeight() - 10, 280),
                player.getLocation().getZ(), player.getLocation().getYaw(), player.getLocation().getPitch());
        player.setFallDistance(0);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 20 * 25, 0, true, true));
        player.teleportAsync(dest);
        player.sendMessage(Text.prefixed("<aqua>☁ Du bist aus dem Aether gefallen… <gray>und schwebst zur Erde."));
    }

    /* ═══════════════ Wolken & Schaden ═══════════════ */

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Entity e = event.getEntity();
        if (aether() == null || !e.getWorld().equals(aether())) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL) {
            Material under = e.getLocation().getBlock().getRelative(BlockFace.DOWN).getType();
            if (under == AetherGenerator.CLOUD || under == AetherGenerator.BLUE_CLOUD || under == AetherGenerator.GOLD_CLOUD
                    || skyPigs.contains(e.getUniqueId()) || e.getVehicle() instanceof Pig) {
                event.setCancelled(true);
            }
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID && e instanceof Player p) {
            event.setCancelled(true);
            fallOut(p);
        }
    }

    /* ═══════════════ Himmelsschweine ═══════════════ */

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (!(event.getEntity() instanceof Pig pig) || aether() == null || !pig.getWorld().equals(aether())) return;
        double chance = plugin.getConfig().getDouble("aether.sky-pig-chance", 0.6);
        if (ThreadLocalRandom.current().nextDouble() >= chance) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> makeSkyPig(pig));
    }

    private void makeSkyPig(Pig pig) {
        if (!pig.isValid()) return;
        pig.getPersistentDataContainer().set(skyPigKey, PersistentDataType.BYTE, (byte) 1);
        pig.customName(Text.mm("<gold>Himmelsschwein"));
        pig.setCustomNameVisible(false);
        skyPigs.add(pig.getUniqueId());
        // goldene Flügel als Item-Display (Modell im Ressourcenpaket, sonst Feder)
        ItemDisplay wings = pig.getWorld().spawn(pig.getLocation(), ItemDisplay.class, d -> {
            ItemStack item = de.crafterteam.core.gui.ItemBuilder.of(Material.FEATHER).model(1008).name(" ").build();
            d.setItemStack(item);
            d.setBillboard(Display.Billboard.FIXED);
            d.setTransformation(new Transformation(new Vector3f(0, -0.15f, 0.1f), new AxisAngle4f(),
                    new Vector3f(1.2f, 1.2f, 1.2f), new AxisAngle4f()));
            d.setTeleportDuration(1);
            d.setPersistent(true);
            d.getPersistentDataContainer().set(wingsKey, PersistentDataType.BYTE, (byte) 1);
        });
        pig.addPassenger(wings);
    }

    private Pig skyPigOf(Entity e) {
        return e instanceof Pig pig && pig.getPersistentDataContainer().has(skyPigKey) ? pig : null;
    }

    /** Aufsteigen: Display sitzt schon drauf → Spieler manuell als zweiten Passagier setzen. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onMount(PlayerInteractEntityEvent event) {
        Pig pig = skyPigOf(event.getRightClicked());
        if (pig == null || event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        if (!pig.hasSaddle()) {
            if (p.getInventory().getItemInMainHand().getType() != Material.SADDLE) {
                p.sendActionBar(Text.mm("<gold>🐷 Mit einem <white>Sattel</white> kannst du auf dem Himmelsschwein fliegen!"));
            }
            return; // Vanilla legt den Sattel an
        }
        event.setCancelled(true);
        for (Entity passenger : pig.getPassengers()) if (passenger instanceof Player) return;
        pig.addPassenger(p);
        p.sendActionBar(Text.mm("<gold>🐷 Vorwärts <gray>= fliegen · <gold>Springen <gray>= steigen · <gold>Schleichen <gray>= absteigen"));
    }

    private void tickPigs() {
        if (skyPigs.isEmpty()) return;
        skyPigs.removeIf(id -> {
            Entity e = plugin.getServer().getEntity(id);
            return e == null || !e.isValid();
        });
        for (UUID id : skyPigs) {
            Entity e = plugin.getServer().getEntity(id);
            if (!(e instanceof Pig pig)) continue;
            Player rider = null;
            for (Entity passenger : pig.getPassengers()) if (passenger instanceof Player p) rider = p;
            if (rider == null) continue;
            var input = rider.getCurrentInput();
            Vector dir = rider.getLocation().getDirection();
            Vector vel = new Vector(0, -0.04, 0); // langsames Sinken
            if (input.isForward()) vel.add(dir.clone().setY(0).normalize().multiply(0.55)).setY(dir.getY() * 0.5);
            if (input.isJump()) vel.setY(0.45);
            pig.setRotation(rider.getLocation().getYaw(), 0);
            pig.setVelocity(vel);
            pig.setFallDistance(0);
            if (ThreadLocalRandom.current().nextInt(6) == 0) {
                pig.getWorld().spawnParticle(Particle.CLOUD, pig.getLocation(), 1, 0.3, 0, 0.3, 0);
            }
        }
    }

    /** Flügel mit dem Schwein entfernen. */
    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        LivingEntity e = event.getEntity();
        if (skyPigOf(e) == null) return;
        skyPigs.remove(e.getUniqueId());
        for (Entity passenger : e.getPassengers()) {
            if (passenger.getPersistentDataContainer().has(wingsKey)) passenger.remove();
        }
        if (ThreadLocalRandom.current().nextDouble() < 0.2) event.getDrops().add(plugin.customItems().create("himmelsfeder"));
    }
}
