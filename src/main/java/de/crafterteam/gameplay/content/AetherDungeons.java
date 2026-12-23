package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🏛 Aether-Dungeons wie in der Aether-Mod: Bronze → Silber → Gold.
 * Schwebende Tempel mit Spawnern & Truhen; in der Mitte ein Leitstein-Altar.
 * Rechtsklick auf den Altar beschwört den Wächter (Silber/Gold brauchen einen Dungeon-Schlüssel).
 * Bronze-Wächter lassen Silber-Schlüssel fallen, Silber-Wächter Gold-Schlüssel.
 */
public final class AetherDungeons extends BlockPopulator implements Feature, Listener {

    private enum Tier {
        BRONZE("Bronze", "<#cd7f32>", Material.WAXED_CUT_COPPER, Material.WAXED_COPPER_BLOCK, EntityType.ZOMBIE, "dungeon_bronze", null, "dungeonschluessel_silber", 0.35),
        SILBER("Silber", "<gray>", Material.POLISHED_DIORITE, Material.IRON_BLOCK, EntityType.SKELETON, "dungeon_silber", "dungeonschluessel_silber", "dungeonschluessel_gold", 0.25),
        GOLD("Gold", "<gold>", Material.SMOOTH_QUARTZ, Material.GOLD_BLOCK, EntityType.BLAZE, "dungeon_gold", "dungeonschluessel_gold", null, 0);

        final String label, color, boss, needKey, dropKey;
        final Material wall, marker;
        final EntityType spawner;
        final double dropChance;

        Tier(String label, String color, Material wall, Material marker, EntityType spawner, String boss, String needKey, String dropKey, double dropChance) {
            this.label = label; this.color = color; this.wall = wall; this.marker = marker; this.spawner = spawner;
            this.boss = boss; this.needKey = needKey; this.dropKey = dropKey; this.dropChance = dropChance;
        }

        static Tier byMarker(Material m) {
            for (Tier t : values()) if (t.marker == m) return t;
            return null;
        }
    }

    private record Fight(Location altar, Tier tier) {}

    private final GameplayPlugin plugin;
    private final NamespacedKey cooldownKey;
    private final Map<UUID, Fight> fights = new ConcurrentHashMap<>();

    public AetherDungeons(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.cooldownKey = new NamespacedKey(plugin, "dungeon_cooldown");
        var items = plugin.customItems();
        items.register("dungeonschluessel_silber", () -> items.tag(ItemBuilder.of(Material.TRIPWIRE_HOOK).model(2004)
                .name("<gray><bold>🗝 Silber-Dungeonschlüssel</bold></gray>")
                .lore("<gray>Öffnet einen <white>Silber-Dungeon</white> im Aether", "<dark_gray>Rechtsklick auf den Leitstein-Altar").glow(true).build(),
                "dungeonschluessel_silber"));
        items.register("dungeonschluessel_gold", () -> items.tag(ItemBuilder.of(Material.TRIPWIRE_HOOK).model(2005)
                .name("<gold><bold>🗝 Gold-Dungeonschlüssel</bold></gold>")
                .lore("<gray>Öffnet einen <gold>Gold-Dungeon</gold> im Aether", "<dark_gray>Rechtsklick auf den Leitstein-Altar").glow(true).build(),
                "dungeonschluessel_gold"));
    }

    @Override
    public void enable() {
        World aether = plugin.aetherWorld();
        if (aether != null) aether.getPopulators().add(this);
    }

    /* ── Generierung ──────────────────────────────── */

    @Override
    public void populate(@NotNull WorldInfo info, @NotNull Random random, int chunkX, int chunkZ, @NotNull LimitedRegion region) {
        // Gleichmäßig verteilt: pro Raster-Zelle (Standard 16×16 Chunks) höchstens ein Dungeon, nicht am Spawn
        int spacing = plugin.getConfig().getInt("aether-content.dungeon-spacing-chunks", 16);
        int gx = Math.floorDiv(chunkX, spacing), gz = Math.floorDiv(chunkZ, spacing);
        Random cell = new Random(info.getSeed() ^ 0xD0D0L ^ (gx * 341873128712L) ^ (gz * 132897987541L));
        if (chunkX != gx * spacing + 2 + cell.nextInt(Math.max(1, spacing - 4)) || chunkZ != gz * spacing + 2 + cell.nextInt(Math.max(1, spacing - 4))) return;
        if (random.nextDouble() >= plugin.getConfig().getDouble("aether-content.dungeon-density", 0.75)) return;
        if (Math.abs(chunkX) < 16 && Math.abs(chunkZ) < 16) return;
        double r = random.nextDouble();
        Tier tier = r < 0.6 ? Tier.BRONZE : r < 0.9 ? Tier.SILBER : Tier.GOLD;
        int cx = (chunkX << 4) + 8, cz = (chunkZ << 4) + 8;
        int y = 95 + random.nextInt(45);
        int half = 6, height = 8;
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                for (int dy = 0; dy <= height; dy++) {
                    int x = cx + dx, z = cz + dz;
                    if (!region.isInRegion(x, y + dy, z)) continue;
                    boolean edge = Math.abs(dx) == half || Math.abs(dz) == half;
                    boolean shell = edge || dy == 0 || dy == height;
                    Material m;
                    if (shell) {
                        boolean corner = Math.abs(dx) == half && Math.abs(dz) == half;
                        m = corner ? tier.marker : (dy == 0 && (dx + dz) % 3 == 0 ? Material.GLOWSTONE : tier.wall);
                        // Eingang (Süden)
                        if (dz == half && Math.abs(dx) <= 1 && dy >= 1 && dy <= 3) m = Material.AIR;
                    } else {
                        m = Material.AIR;
                    }
                    region.setType(x, y + dy, z, m);
                }
            }
        }
        // Wolken-Plattform vor dem Eingang
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = half + 1; dz <= half + 4; dz++) {
                if (region.isInRegion(cx + dx, y, cz + dz)) region.setType(cx + dx, y, cz + dz, Material.WHITE_WOOL);
            }
        }
        // Altar: Marker-Block unter dem Leitstein
        set(region, cx, y + 1, cz, tier.marker);
        set(region, cx, y + 2, cz, Material.LODESTONE);
        // Spawner & Truhen
        int[][] spawners = {{-4, -4}, {4, -4}, {-4, 3}, {4, 3}};
        for (int[] s : spawners) set(region, cx + s[0], y + 1, cz + s[1], Material.SPAWNER);
        set(region, cx - 5, y + 1, cz, Material.CHEST);
        set(region, cx + 5, y + 1, cz, Material.CHEST);
        // Säulen
        for (int[] p : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) {
            for (int dy = 1; dy < height; dy++) set(region, cx + p[0], y + dy, cz + p[1], Material.QUARTZ_PILLAR);
        }
        finishLater(info, tier, cx, y, cz, spawners);
    }

    private void set(LimitedRegion region, int x, int y, int z, Material m) {
        if (region.isInRegion(x, y, z)) region.setType(x, y, z, m);
    }

    private void finishLater(WorldInfo info, Tier tier, int cx, int y, int cz, int[][] spawners) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            World world = Bukkit.getWorld(info.getUID());
            if (world == null) return;
            world.getChunkAtAsync(cx >> 4, cz >> 4).thenAccept(chunk -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                for (int[] s : spawners) {
                    if (world.getBlockAt(cx + s[0], y + 1, cz + s[1]).getState() instanceof CreatureSpawner sp) {
                        sp.setSpawnedType(tier.spawner);
                        sp.update();
                    }
                }
                fillChest(world.getBlockAt(cx - 5, y + 1, cz), tier, false);
                fillChest(world.getBlockAt(cx + 5, y + 1, cz), tier, false);
            }));
        }, 2L);
    }

    private void fillChest(Block block, Tier tier, boolean reward) {
        if (!(block.getState() instanceof Chest chest)) return;
        Random random = new Random();
        int bonus = tier.ordinal();
        Material[] pool = {Material.DIAMOND, Material.GOLD_INGOT, Material.EMERALD, Material.EXPERIENCE_BOTTLE,
                Material.GOLDEN_APPLE, Material.AMETHYST_BLOCK, Material.IRON_INGOT};
        int n = random.nextInt(3, 6) + bonus * 2 + (reward ? 4 : 0);
        for (int i = 0; i < n; i++) {
            chest.getInventory().setItem(random.nextInt(27), new ItemStack(pool[random.nextInt(pool.length)], random.nextInt(1, 3 + bonus)));
        }
        var items = plugin.customItems();
        ItemStack crystals = items.create("himmelskristall");
        if (crystals != null) {
            crystals.setAmount(random.nextInt(2, 5) + bonus * 3 + (reward ? 6 : 0));
            chest.getInventory().setItem(13, crystals);
        }
        if (reward || random.nextDouble() < 0.3 + bonus * 0.2) {
            ItemStack dust = items.create("sternenstaub");
            if (dust != null) {
                dust.setAmount(1 + bonus + (reward ? 2 : 0));
                chest.getInventory().setItem(4, dust);
            }
        }
        if (reward && tier == Tier.GOLD) { ItemStack fr = items.create("siegelfragment"); if (fr != null) { fr.setAmount(2); chest.getInventory().setItem(22, fr); } }
    }

    /* ── Boss-Kampf ───────────────────────────────── */

    @EventHandler(ignoreCancelled = false)
    public void onAltar(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = event.getClickedBlock();
        if (b == null || b.getType() != Material.LODESTONE || !b.getWorld().equals(plugin.aetherWorld())) return;
        Tier tier = Tier.byMarker(b.getRelative(0, -1, 0).getType());
        if (tier == null) return;
        event.setCancelled(true);
        Player p = event.getPlayer();
        var pdc = b.getChunk().getPersistentDataContainer();
        long until = pdc.getOrDefault(cooldownKey, PersistentDataType.LONG, 0L);
        long now = System.currentTimeMillis();
        if (until > now) {
            p.sendMessage(Text.prefixed("<gray>Der Wächter ruht noch <white>" + ((until - now) / 60_000 + 1) + " Min<gray>."));
            return;
        }
        if (fights.values().stream().anyMatch(f -> f.altar().equals(b.getLocation()))) {
            p.sendMessage(Text.prefixed("<error>Der Wächter kämpft bereits!"));
            return;
        }
        if (tier.needKey != null && !plugin.customItems().take(p, tier.needKey, 1)) {
            p.sendMessage(Text.prefixed("<error>Du brauchst einen " + tier.color + tier.label + "-Dungeonschlüssel<error>."));
            return;
        }
        long cd = plugin.getConfig().getLong("aether-content.dungeon-cooldown-minutes", 30) * 60_000;
        pdc.set(cooldownKey, PersistentDataType.LONG, now + cd);
        Location spawn = b.getLocation().add(0.5, 1.2, 2.5);
        LivingEntity boss = plugin.boss().spawnAt(tier.boss, spawn, p);
        if (boss == null) return;
        fights.put(boss.getUniqueId(), new Fight(b.getLocation(), tier));
        b.getWorld().spawnParticle(Particle.END_ROD, spawn, 60, 1, 1, 1, 0.1);
        for (Player near : b.getWorld().getNearbyPlayers(spawn, 40)) {
            near.showTitle(net.kyori.adventure.title.Title.title(Text.mm(tier.color + "<bold>" + tier.label + "-Dungeon"),
                    Text.mm("<gray>Besiege den Wächter!")));
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        Fight fight = fights.remove(event.getEntity().getUniqueId());
        if (fight == null) return;
        Location altar = fight.altar();
        Block chestBlock = altar.clone().add(0, 1, 0).getBlock();
        chestBlock.setType(Material.CHEST);
        fillChest(chestBlock, fight.tier(), true);
        altar.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, chestBlock.getLocation().add(0.5, 1, 0.5), 80, 0.5, 1, 0.5, 0.3);
        Player killer = event.getEntity().getKiller();
        if (killer != null) {
            killer.playSound(Sound.sound(Key.key("minecraft", "ui.toast.challenge_complete"), Sound.Source.PLAYER, 1f, 1f));
            if (fight.tier().dropKey != null && Math.random() < fight.tier().dropChance) {
                plugin.customItems().give(killer, fight.tier().dropKey, 1);
                killer.sendMessage(Text.prefixed("<gold>🗝 Der Wächter hat einen Schlüssel fallen lassen!"));
            }
            plugin.features().store().add(killer.getUniqueId(), "dungeon_" + fight.tier().name().toLowerCase(), 1);
            ClanWars cw = plugin.features().get(ClanWars.class);
            if (cw != null) cw.addPoints(killer, 150L << fight.tier().ordinal(), "Dungeon");
        }
    }

    /** Leitstein-Altar unzerstörbar. */
    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block b = event.getBlock();
        if (!b.getWorld().equals(plugin.aetherWorld())) return;
        boolean altar = b.getType() == Material.LODESTONE && Tier.byMarker(b.getRelative(0, -1, 0).getType()) != null;
        boolean marker = Tier.byMarker(b.getType()) != null && b.getRelative(0, 1, 0).getType() == Material.LODESTONE;
        if ((altar || marker) && !event.getPlayer().hasPermission("worldevolution.admin")) event.setCancelled(true);
    }
}
