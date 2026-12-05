package de.crafterteam.gameplay.wild;

import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.Random;

/**
 * Seltene Strukturen in neu generierten Chunks der Überwelt-Farmwelt:
 *  – 🏚 Dungeon: unterirdischer Mossy-Raum mit Spawner + Loot-Kiste
 *  – 🍀 LuckyBlock-Tempel (RAR): Quarz-Tempel mit 4 echten LuckyBlocks + Schatzkiste
 * Tile-Entities (Spawner/Kisten-Loot) werden 1 Sekunde nach der Generierung
 * sicher über den geladenen Chunk konfiguriert.
 */
public final class WildStructures extends BlockPopulator {

    private final GameplayPlugin plugin;
    private final double dungeonChance;
    private final double templeChance;
    private final double towerChance;
    private final double netherRuinChance;
    private final double endSpikeChance;
    private final double campChance;
    private final double bossDungeonChance;
    private final double soulWellChance;

    public WildStructures(GameplayPlugin plugin) {
        this.plugin = plugin;
        this.dungeonChance = plugin.getConfig().getDouble("wild.structures.dungeon-chance", 0.004);
        this.templeChance = plugin.getConfig().getDouble("wild.structures.temple-chance", 0.0012);
        this.towerChance = plugin.getConfig().getDouble("wild.structures.tower-chance", 0.002);
        this.netherRuinChance = plugin.getConfig().getDouble("wild.structures.nether-ruin-chance", 0.003);
        this.endSpikeChance = plugin.getConfig().getDouble("wild.structures.end-spike-chance", 0.002);
        this.campChance = plugin.getConfig().getDouble("wild.structures.camp-chance", 0.003);
        this.bossDungeonChance = plugin.getConfig().getDouble("wild.structures.boss-dungeon-chance", 0.0007);
        this.soulWellChance = plugin.getConfig().getDouble("wild.structures.soul-well-chance", 0.003);
    }

    @Override
    public void populate(@NotNull WorldInfo info, @NotNull Random random,
                         int chunkX, int chunkZ, @NotNull LimitedRegion region) {
        int x = (chunkX << 4) + 8;
        int z = (chunkZ << 4) + 8;

        switch (info.getEnvironment()) {
            case NETHER -> {
                if (random.nextDouble() < netherRuinChance) netherRuin(info, random, region, x, z);
                else if (random.nextDouble() < soulWellChance) soulWell(info, random, region, x, z);
            }
            case THE_END -> {
                if (random.nextDouble() < endSpikeChance) endSpike(info, random, region, x, z);
            }
            default -> {
                if (random.nextDouble() < templeChance) temple(info, random, region, x, z);
                else if (random.nextDouble() < bossDungeonChance) bossDungeon(info, random, region, x, z);
                else if (random.nextDouble() < towerChance) tower(info, random, region, x, z);
                else if (random.nextDouble() < campChance) camp(info, random, region, x, z);
                else if (random.nextDouble() < dungeonChance) dungeon(info, random, region, x, z);
            }
        }
    }

    /* ── 🗼 Wach-Turm (4 Etagen, Spawner + Epic-Loot oben) ── */

    private void tower(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = region.getHighestBlockYAt(x, z);
        if (y < info.getMinHeight() + 8 || y > 170) return;
        for (int floor = 0; floor < 4; floor++) {
            int base = y + floor * 5;
            for (int dy = 1; dy <= 5; dy++) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2 || dy == 5;
                        boolean window = wall && dy == 3 && (dx == 0 || dz == 0);
                        region.setType(x + dx, base + dy, z + dz,
                                window ? Material.GLASS_PANE
                                        : wall ? (random.nextInt(4) == 0
                                                ? Material.CRACKED_STONE_BRICKS : Material.STONE_BRICKS)
                                        : Material.AIR);
                    }
                }
            }
            if (floor == 1 || floor == 2) {
                region.setType(x, base + 1, z, Material.SPAWNER);
                configureLater(info, x, base + 1, z,
                        random.nextBoolean() ? EntityType.SKELETON : EntityType.SPIDER);
            }
        }
        int top = y + 20;
        region.setType(x, top + 1, z, Material.CHEST);
        fillChestLater(info, x, top + 1, z, random.nextBoolean());
    }

    /* ── 🔥 Nether-Bastion-Ruine ─────────────────── */

    private void netherRuin(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        Integer ground = findNetherGround(region, x, z);
        if (ground == null) return;
        int y = ground;
        Material lucky = plugin.oneBlock().luckyMaterial();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                region.setType(x + dx, y, z + dz, random.nextInt(3) == 0
                        ? Material.POLISHED_BLACKSTONE_BRICKS : Material.BLACKSTONE);
            }
        }
        int[][] pillars = {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}};
        for (int[] pillar : pillars) {
            int height = 2 + random.nextInt(3);
            for (int dy = 1; dy <= height; dy++) {
                region.setType(x + pillar[0], y + dy, z + pillar[1], Material.POLISHED_BLACKSTONE_BRICKS);
            }
        }
        region.setType(x - 2, y + 1, z, lucky);
        region.setType(x + 2, y + 1, z, lucky);
        region.setType(x, y + 1, z, Material.GILDED_BLACKSTONE);
        region.setType(x, y + 2, z, Material.CHEST);
        fillChestLater(info, x, y + 2, z, true);
    }

    private Integer findNetherGround(LimitedRegion region, int x, int z) {
        for (int y = 90; y > 34; y--) {
            if (region.getType(x, y, z).isSolid() && region.getType(x, y + 1, z).isAir()
                    && region.getType(x, y + 5, z).isAir()) {
                return y;
            }
        }
        return null;
    }

    /* ── 🌌 End-Obsidian-Spitze ──────────────────── */

    private void endSpike(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = region.getHighestBlockYAt(x, z);
        if (y <= info.getMinHeight() + 2) return; // Void
        int height = 6 + random.nextInt(5);
        for (int dy = 1; dy <= height; dy++) {
            int r = dy < height - 2 ? 1 : 0;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    region.setType(x + dx, y + dy, z + dz,
                            random.nextInt(5) == 0 ? Material.CRYING_OBSIDIAN : Material.OBSIDIAN);
                }
            }
        }
        region.setType(x, y + height, z, plugin.oneBlock().luckyMaterial());
        region.setType(x + 1, y + 1, z, Material.CHEST);
        fillChestLater(info, x + 1, y + 1, z, true);
    }

    /* ── 🍀 LuckyBlock-Tempel ─────────────────────── */

    private void temple(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = region.getHighestBlockYAt(x, z);
        if (y < info.getMinHeight() + 8 || y > 180) return;
        Material lucky = plugin.oneBlock().luckyMaterial();

        // 7x7 Plattform
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                region.setType(x + dx, y, z + dz,
                        random.nextInt(4) == 0 ? Material.CHISELED_QUARTZ_BLOCK : Material.QUARTZ_BLOCK);
                // Fundament nach unten
                for (int dy = -1; dy >= -3; dy--) {
                    if (!region.getType(x + dx, y + dy, z + dz).isSolid()) {
                        region.setType(x + dx, y + dy, z + dz, Material.QUARTZ_BLOCK);
                    }
                }
            }
        }
        // 4 Ecksäulen mit LuckyBlocks obendrauf
        int[][] corners = {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}};
        for (int[] corner : corners) {
            for (int dy = 1; dy <= 3; dy++) {
                region.setType(x + corner[0], y + dy, z + corner[1], Material.QUARTZ_PILLAR);
            }
            region.setType(x + corner[0], y + 4, z + corner[1], lucky);
        }
        // Goldener Altar + Schatzkiste in der Mitte
        region.setType(x, y + 1, z, Material.GOLD_BLOCK);
        region.setType(x, y + 2, z, Material.CHEST);
        region.setType(x - 1, y + 1, z, Material.GOLD_BLOCK);
        region.setType(x + 1, y + 1, z, Material.GOLD_BLOCK);

        fillChestLater(info, x, y + 2, z, true);
    }

    /* ── 🏚 Dungeon ───────────────────────────────── */

    private void dungeon(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int surface = region.getHighestBlockYAt(x, z);
        int y = surface - 12;
        if (y < info.getMinHeight() + 6) return;

        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = 0; dy <= 4; dy++) {
                    boolean wall = Math.abs(dx) == 3 || Math.abs(dz) == 3 || dy == 0 || dy == 4;
                    region.setType(x + dx, y + dy, z + dz, wall
                            ? (random.nextInt(3) == 0 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE)
                            : Material.CAVE_AIR);
                }
            }
        }
        region.setType(x, y + 1, z, Material.SPAWNER);
        region.setType(x + 2, y + 1, z + 2, Material.CHEST);

        // Korridor + zweiter Raum (Schatzkammer mit 2. Spawner)
        for (int corridor = 4; corridor <= 7; corridor++) {
            for (int dy = 1; dy <= 3; dy++) {
                region.setType(x + corridor, y + dy, z, Material.CAVE_AIR);
                region.setType(x + corridor, y + dy, z - 1, Material.COBBLESTONE);
                region.setType(x + corridor, y + dy, z + 1, Material.COBBLESTONE);
            }
            region.setType(x + corridor, y, z, Material.MOSSY_COBBLESTONE);
            region.setType(x + corridor, y + 4, z, Material.COBBLESTONE);
        }
        int bx = x + 10;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = 0; dy <= 4; dy++) {
                    boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2 || dy == 0 || dy == 4;
                    if (dx == -2 && dz == 0 && (dy == 1 || dy == 2)) {
                        region.setType(bx + dx, y + dy, z + dz, Material.CAVE_AIR);
                        continue;
                    }
                    region.setType(bx + dx, y + dy, z + dz, wall
                            ? (random.nextInt(3) == 0 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE)
                            : Material.CAVE_AIR);
                }
            }
        }
        region.setType(bx, y + 1, z, Material.SPAWNER);
        region.setType(bx + 1, y + 1, z + 1, Material.CHEST);
        configureLater(info, bx, y + 1, z, EntityType.CAVE_SPIDER);
        fillChestLater(info, bx + 1, y + 1, z + 1, true);

        EntityType mob = random.nextBoolean() ? EntityType.ZOMBIE : EntityType.SKELETON;
        configureLater(info, x, y + 1, z, mob);
        fillChestLater(info, x + 2, y + 1, z + 2, false);
    }

    /* ── ⛺ Verlassenes Lager ─────────────────────── */

    private void camp(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = region.getHighestBlockYAt(x, z);
        if (y < info.getMinHeight() + 8 || y > 170) return;
        region.setType(x, y + 1, z, Material.CAMPFIRE);
        // Zwei kleine Zelte aus Wolle
        Material[] wool = {Material.WHITE_WOOL, Material.RED_WOOL, Material.GREEN_WOOL};
        for (int tent = 0; tent < 2; tent++) {
            int tx = x + (tent == 0 ? -4 : 4);
            Material color = wool[random.nextInt(wool.length)];
            for (int dz = -1; dz <= 1; dz++) {
                region.setType(tx - 1, y + 1, z + dz, color);
                region.setType(tx + 1, y + 1, z + dz, color);
                region.setType(tx, y + 2, z + dz, color);
            }
        }
        region.setType(x, y + 1, z + 3, Material.CHEST);
        region.setType(x - 2, y + 1, z + 3, Material.HAY_BLOCK);
        fillChestLater(info, x, y + 1, z + 3, false);
    }

    /* ── 💀 BOSS-Dungeon (SEHR selten): Riesenraum, 4 Spawner, Mythic-Loot ── */

    private void bossDungeon(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int surface = region.getHighestBlockYAt(x, z);
        int y = surface - 18;
        if (y < info.getMinHeight() + 8) return;
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                for (int dy = 0; dy <= 6; dy++) {
                    boolean wall = Math.abs(dx) == 6 || Math.abs(dz) == 6 || dy == 0 || dy == 6;
                    region.setType(x + dx, y + dy, z + dz, wall
                            ? (random.nextInt(3) == 0 ? Material.CHISELED_STONE_BRICKS
                                    : Material.STONE_BRICKS)
                            : Material.CAVE_AIR);
                }
            }
        }
        int[][] spawners = {{-4, -4}, {4, -4}, {-4, 4}, {4, 4}};
        for (int[] pos : spawners) {
            region.setType(x + pos[0], y + 1, z + pos[1], Material.SPAWNER);
            configureLater(info, x + pos[0], y + 1, z + pos[1],
                    random.nextBoolean() ? EntityType.WITHER_SKELETON : EntityType.BLAZE);
        }
        // Thron + Doppel-Loot in der Mitte
        region.setType(x, y + 1, z, Material.GILDED_BLACKSTONE);
        region.setType(x, y + 2, z, Material.CHEST);
        region.setType(x + 1, y + 1, z, Material.CHEST);
        fillChestLater(info, x, y + 2, z, true);
        fillChestLater(info, x + 1, y + 1, z, true);
        // Zugangsschacht mit Leiter-Markierung (Mossy-Säule bis zur Oberfläche)
        for (int dy = y + 6; dy <= surface; dy++) {
            region.setType(x + 6, dy, z, Material.MOSSY_COBBLESTONE);
        }
        region.setType(x + 6, surface + 1, z, Material.CRACKED_STONE_BRICKS);
    }

    /* ── 🕯 Nether-Seelenbrunnen ──────────────────── */

    private void soulWell(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        Integer ground = findNetherGround(region, x, z);
        if (ground == null) return;
        int y = ground;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                region.setType(x + dx, y + 1, z + dz,
                        rim ? Material.POLISHED_BLACKSTONE_BRICKS : Material.SOUL_SAND);
                if (!rim) region.setType(x + dx, y + 2, z + dz, Material.SOUL_FIRE);
            }
        }
        region.setType(x, y + 2, z, Material.CHEST);
        region.setType(x + 2, y + 2, z + 2, Material.SOUL_LANTERN);
        fillChestLater(info, x, y + 2, z, random.nextInt(3) == 0);
    }

    /* ── Tile-Entities nachträglich sicher setzen ─── */

    private void configureLater(WorldInfo info, int x, int y, int z, EntityType mob) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            World world = Bukkit.getWorld(info.getUID());
            if (world == null) return;
            world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk ->
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (world.getBlockAt(x, y, z).getState() instanceof CreatureSpawner spawner) {
                            spawner.setSpawnedType(mob);
                            spawner.update();
                        }
                    }));
        }, 20L);
    }

    private void fillChestLater(WorldInfo info, int x, int y, int z, boolean temple) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            World world = Bukkit.getWorld(info.getUID());
            if (world == null) return;
            world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk ->
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (!(world.getBlockAt(x, y, z).getState() instanceof Chest chest)) return;
                        Random random = new Random();
                        Material[] pool = temple
                                ? new Material[]{Material.DIAMOND, Material.GOLD_BLOCK, Material.EMERALD,
                                        Material.ENCHANTED_GOLDEN_APPLE, Material.EXPERIENCE_BOTTLE}
                                : new Material[]{Material.IRON_INGOT, Material.BREAD, Material.GOLD_INGOT,
                                        Material.REDSTONE, Material.STRING, Material.EXPERIENCE_BOTTLE};
                        int items = random.nextInt(3, temple ? 7 : 6);
                        for (int i = 0; i < items; i++) {
                            chest.getInventory().setItem(random.nextInt(27),
                                    new ItemStack(pool[random.nextInt(pool.length)],
                                            random.nextInt(1, 4)));
                        }
                        // Crate-Key-Chance: Tempel 100% Epic, Dungeon 25% Common
                        var crate = plugin.crates().byId(temple ? "epic" : "common");
                        if (crate != null && (temple || random.nextInt(4) == 0)) {
                            chest.getInventory().setItem(13, plugin.crates().keyItem(crate, 1));
                        }
                    }));
        }, 20L);
    }
}
