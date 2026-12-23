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
    private final double altarChance;
    private final double ruinChance;
    private final String aetherName;
    private final double skyTempleChance, cloudShrineChance, skyRuinChance, skyGardenChance, skyTowerChance;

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
        this.altarChance = plugin.getConfig().getDouble("wild.structures.boss-altar-chance", 0.0015);
        this.ruinChance = plugin.getConfig().getDouble("wild.structures.ruin-chance", 0.003);
        this.aetherName = plugin.getConfig().getString("wild.aether-world", "crafter_aether");
        this.skyTempleChance = plugin.getConfig().getDouble("aether.structures.sky-temple-chance", 0.012);
        this.cloudShrineChance = plugin.getConfig().getDouble("aether.structures.cloud-shrine-chance", 0.006);
        this.skyRuinChance = plugin.getConfig().getDouble("aether.structures.sky-ruin-chance", 0.015);
        this.skyGardenChance = plugin.getConfig().getDouble("aether.structures.sky-garden-chance", 0.012);
        this.skyTowerChance = plugin.getConfig().getDouble("aether.structures.sky-tower-chance", 0.006);
    }

    /* ── Verteilung ─────────────────────────────────
     * Pro Raster-Zelle (spacing × spacing Chunks) gibt es höchstens EINE Struktur an einer
     * festen, aus dem Seed berechneten Stelle → Strukturen sind gleichmäßig verteilt,
     * stapeln sich nie und sind deutlich seltener als früher.
     */
    private boolean slot(WorldInfo info, int cx, int cz, int spacing, long salt) {
        int gx = Math.floorDiv(cx, spacing), gz = Math.floorDiv(cz, spacing);
        Random r = new Random(info.getSeed() ^ salt ^ (gx * 341873128712L) ^ (gz * 132897987541L));
        int margin = spacing >= 4 ? 1 : 0;
        int px = gx * spacing + margin + r.nextInt(Math.max(1, spacing - 2 * margin));
        int pz = gz * spacing + margin + r.nextInt(Math.max(1, spacing - 2 * margin));
        return cx == px && cz == pz;
    }

    private static final int NONE = -10000;

    /** Echter Boden: überspringt Laub, Stämme & Pflanzen; Wasser/Lava/Eis → NONE */
    private int surfaceY(LimitedRegion region, int x, int z) {
        if (!region.isInRegion(x, 64, z)) return NONE;
        int y = region.getHighestBlockYAt(x, z);
        for (int i = 0; i < 32; i++, y--) {
            if (!region.isInRegion(x, y, z)) return NONE;
            Material m = region.getType(x, y, z);
            if (m == Material.WATER || m == Material.LAVA || m == Material.ICE || m == Material.PACKED_ICE
                    || m == Material.BUBBLE_COLUMN || m == Material.SEAGRASS || m == Material.KELP || m == Material.KELP_PLANT) return NONE;
            if (m.isAir() || !m.isSolid() || org.bukkit.Tag.LEAVES.isTagged(m) || org.bukkit.Tag.LOGS.isTagged(m)
                    || m == Material.BAMBOO || m == Material.CACTUS || m == Material.MUSHROOM_STEM
                    || m == Material.BROWN_MUSHROOM_BLOCK || m == Material.RED_MUSHROOM_BLOCK) continue;
            return y;
        }
        return NONE;
    }

    /** Fläche um (x,z) im Radius r: max. tol Blöcke Höhenunterschied, kein Wasser → Boden-Y, sonst NONE */
    private int flat(LimitedRegion region, int x, int z, int r, int tol) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int dx = -r; dx <= r; dx += r) {
            for (int dz = -r; dz <= r; dz += r) {
                int y = surfaceY(region, x + dx, z + dz);
                if (y == NONE) return NONE;
                min = Math.min(min, y);
                max = Math.max(max, y);
            }
        }
        return max - min <= tol ? surfaceY(region, x, z) : NONE;
    }

    private boolean nearSpawn(int x, int z, String key, int def) {
        int d = plugin.getConfig().getInt(key, def);
        return (long) x * x + (long) z * z < (long) d * d;
    }

    /** Gewichtete Auswahl über die konfigurierten Chancen (dienen jetzt als Gewichte) */
    private int pick(Random random, double... weights) {
        double sum = 0;
        for (double w : weights) sum += w;
        double r = random.nextDouble() * sum;
        for (int i = 0; i < weights.length; i++) {
            r -= weights[i];
            if (r < 0) return i;
        }
        return weights.length - 1;
    }

    @Override
    public void populate(@NotNull WorldInfo info, @NotNull Random random,
                         int chunkX, int chunkZ, @NotNull LimitedRegion region) {
        int x = (chunkX << 4) + 8;
        int z = (chunkZ << 4) + 8;
        var cfg = plugin.getConfig();

        if (info.getName().equals(aetherName)) {
            WildDecor.aether(region, random, chunkX, chunkZ);
            if (!slot(info, chunkX, chunkZ, cfg.getInt("aether.structures.spacing-chunks", 7), 0xAE7E1L)) return;
            if (random.nextDouble() >= cfg.getDouble("aether.structures.density", 0.7)) return;
            // ☁ auf vorhandene Insel setzen, wenn eine da ist – sonst schwebend mit eigener Plattform
            int ground = surfaceY(region, x, z);
            int y = ground > 60 && ground < 220 ? ground : 100 + random.nextInt(40);
            switch (pick(random, cloudShrineChance, skyTowerChance, skyTempleChance, skyRuinChance, skyGardenChance)) {
                case 0 -> cloudShrine(info, random, region, x, y, z);
                case 1 -> skyTower(info, random, region, x, y, z);
                case 2 -> skyTemple(info, random, region, x, y, z);
                case 3 -> skyRuin(info, random, region, x, y, z);
                default -> skyGarden(info, random, region, x, y, z);
            }
            return;
        }
        switch (info.getEnvironment()) {
            case NETHER -> {
                WildDecor.nether(region, random, chunkX, chunkZ);
                if (!slot(info, chunkX, chunkZ, cfg.getInt("wild.structures.nether-spacing-chunks", 9), 0x7E7E2L)) return;
                if (random.nextDouble() >= cfg.getDouble("wild.structures.nether-density", 0.6)) return;
                if (nearSpawn(x, z, "wild.structures.min-spawn-distance", 200)) return;
                Integer g = findNetherGround(region, x, z);
                if (g == null || findNetherGround(region, x + 4, z + 4) == null || findNetherGround(region, x - 4, z - 4) == null) return;
                switch (pick(random, altarChance, netherRuinChance, soulWellChance, cfg.getDouble("wild.structures.nether-fortress-chance", 0.002))) {
                    case 0 -> netherAltar(info, random, region, x, z);
                    case 1 -> netherRuin(info, random, region, x, z);
                    case 2 -> soulWell(info, random, region, x, z);
                    default -> netherOutpost(info, random, region, x, z);
                }
            }
            case THE_END -> {
                if (!slot(info, chunkX, chunkZ, cfg.getInt("wild.structures.end-spacing-chunks", 10), 0xE7D3L)) return;
                if (random.nextDouble() >= 0.6) return;
                if (random.nextDouble() < altarChance / (altarChance + endSpikeChance)) endAltar(info, random, region, x, z);
                else endSpike(info, random, region, x, z);
            }
            default -> {
                WildDecor.overworld(region, random, chunkX, chunkZ, this::surfaceY);
                if (!slot(info, chunkX, chunkZ, cfg.getInt("wild.structures.spacing-chunks", 10), 0x0BE1L)) return;
                if (random.nextDouble() >= cfg.getDouble("wild.structures.density", 0.65)) return;
                if (nearSpawn(x, z, "wild.structures.min-spawn-distance", 200)) return;
                int type = pick(random, altarChance, ruinChance, templeChance, bossDungeonChance, towerChance, campChance, dungeonChance,
                        cfg.getDouble("wild.structures.meteor-chance", 0.0015), cfg.getDouble("wild.structures.well-chance", 0.002),
                        cfg.getDouble("wild.structures.mine-chance", 0.002));
                boolean underground = type == 3 || type == 6;
                // Oberirdisch nur auf ebenem, trockenem Land; unterirdisch nur nicht unter Wasser
                if (underground ? surfaceY(region, x, z) == NONE : flat(region, x, z, 5, 3) == NONE) return;
                switch (type) {
                    case 0 -> altar(info, random, region, x, z);
                    case 1 -> ruinedHouse(info, random, region, x, z);
                    case 2 -> temple(info, random, region, x, z);
                    case 3 -> bossDungeon(info, random, region, x, z);
                    case 4 -> tower(info, random, region, x, z);
                    case 5 -> camp(info, random, region, x, z);
                    case 6 -> dungeon(info, random, region, x, z);
                    case 7 -> meteor(info, random, region, x, z);
                    case 8 -> well(info, random, region, x, z);
                    default -> mine(info, random, region, x, z);
                }
            }
        }
    }

    /* ── ☄ Meteoritenkrater: Krater mit Magma-Kern & seltenen Erzen ── */

    private void meteor(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = surfaceY(region, x, z);
        if (y == NONE) return;
        int r = 5;
        for (int dx = -r - 1; dx <= r + 1; dx++) {
            for (int dz = -r - 1; dz <= r + 1; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r + 1) continue;
                int depth = (int) Math.round((r - d) * 0.8);
                int floor = y - depth;
                for (int yy = floor + 1; yy <= y + 3; yy++) set(region, x + dx, yy, z + dz, Material.AIR);
                if (d <= r) set(region, x + dx, floor, z + dz, random.nextInt(3) == 0 ? Material.BLACKSTONE
                        : random.nextBoolean() ? Material.COBBLED_DEEPSLATE : Material.TUFF);
                else if (random.nextInt(3) == 0) set(region, x + dx, y, z + dz, Material.COARSE_DIRT);
            }
        }
        int cy = y - (int) Math.round(r * 0.8);
        Material[] core = {Material.MAGMA_BLOCK, Material.OBSIDIAN, Material.CRYING_OBSIDIAN, Material.ANCIENT_DEBRIS,
                Material.DEEPSLATE_DIAMOND_ORE, Material.DEEPSLATE_EMERALD_ORE, Material.RAW_IRON_BLOCK, Material.RAW_GOLD_BLOCK};
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int dy = 0; dy <= 1; dy++)
                    set(region, x + dx, cy + dy, z + dz, dy == 1 && (dx != 0 || dz != 0) ? Material.AIR
                            : core[random.nextInt(random.nextInt(5) == 0 ? core.length : 3)]);
        set(region, x, cy + 1, z, Material.AIR);
    }

    /* ── ⛲ Wunschbrunnen: Brunnen mit Truhe im Dach ── */

    private void well(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = surfaceY(region, x, z);
        if (y == NONE) return;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                set(region, x + dx, y, z + dz, Material.STONE_BRICKS);
                set(region, x + dx, y + 1, z + dz, rim ? Material.STONE_BRICK_WALL : Material.WATER);
                if (!rim) for (int dy = 1; dy <= 5; dy++) set(region, x + dx, y - dy, z + dz, Material.WATER);
                for (int dy = 2; dy <= 5; dy++) if (!(Math.abs(dx) == 2 && Math.abs(dz) == 2)) set(region, x + dx, y + dy, z + dz, Material.AIR);
            }
        }
        for (int[] p : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
            for (int dy = 2; dy <= 4; dy++) set(region, x + p[0], y + dy, z + p[1], Material.SPRUCE_FENCE);
        }
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) set(region, x + dx, y + 5, z + dz, Material.SPRUCE_SLAB);
        set(region, x, y + 4, z, Material.LANTERN);
        set(region, x, y - 6, z, Material.CHEST);
        set(region, x, y - 7, z, Material.STONE_BRICKS);
        fillChestLater(info, x, y - 6, z, random.nextInt(4) == 0);
    }

    /* ── ⛏ Verlassene Mine: Stollen mit Schienen, Erzen & Kiste ── */

    private void mine(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = surfaceY(region, x, z);
        if (y == NONE || y < info.getMinHeight() + 30) return;
        // Eingang
        for (int dz = -1; dz <= 1; dz++) for (int dy = 1; dy <= 3; dy++) set(region, x, y + dy, z + dz, Material.AIR);
        for (int dz = -2; dz <= 2; dz += 4) for (int dy = 1; dy <= 3; dy++) set(region, x, y + dy, z + dz, Material.OAK_LOG);
        for (int dz = -2; dz <= 2; dz++) set(region, x, y + 4, z + dz, Material.OAK_PLANKS);
        // schräg nach unten, dann waagerecht
        int cy = y;
        int cx = x;
        Material[] ores = {Material.COAL_ORE, Material.IRON_ORE, Material.COPPER_ORE, Material.GOLD_ORE, Material.REDSTONE_ORE, Material.LAPIS_ORE};
        for (int step = 1; step <= 22; step++) {
            cx = x + step;
            if (step <= 12) cy--;
            for (int dz = -1; dz <= 1; dz++) {
                set(region, cx, cy, z + dz, step <= 12 ? Material.COBBLESTONE : Material.OAK_PLANKS);
                for (int dy = 1; dy <= 3; dy++) set(region, cx, cy + dy, z + dz, Material.CAVE_AIR);
                set(region, cx, cy + 4, z + dz, random.nextInt(4) == 0 ? ores[random.nextInt(ores.length)] : Material.STONE);
                set(region, cx, cy + 2, z + dz * 2, random.nextInt(5) == 0 ? ores[random.nextInt(ores.length)] : Material.STONE);
            }
            if (step > 12) set(region, cx, cy + 1, z, Material.RAIL);
            if (step % 4 == 0) {
                set(region, cx, cy + 1, z - 1, Material.OAK_FENCE);
                set(region, cx, cy + 2, z - 1, Material.OAK_FENCE);
                set(region, cx, cy + 3, z - 1, Material.OAK_PLANKS);
                set(region, cx, cy + 3, z, Material.LANTERN);
            }
        }
        set(region, cx + 1, cy + 1, z, Material.CHEST);
        fillChestLater(info, cx + 1, cy + 1, z, false);
        set(region, cx - 3, cy + 1, z + 1, Material.SPAWNER);
        configureLater(info, cx - 3, cy + 1, z + 1, EntityType.CAVE_SPIDER);
    }

    /* ── 🔥 Nether-Außenposten: kleine Blackstone-Festung mit Blaze-Spawner ── */

    private void netherOutpost(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        Integer g = findNetherGround(region, x, z);
        if (g == null) return;
        int y = g;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                boolean wall = Math.abs(dx) == 4 || Math.abs(dz) == 4;
                set(region, x + dx, y, z + dz, Material.POLISHED_BLACKSTONE_BRICKS);
                for (int dy = 1; dy <= 6; dy++) {
                    boolean win = dy == 3 && (dx == 0 || dz == 0);
                    set(region, x + dx, y + dy, z + dz, wall && !win && !(dz == 4 && Math.abs(dx) <= 1 && dy <= 3)
                            ? (random.nextInt(5) == 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS)
                            : Material.AIR);
                }
                set(region, x + dx, y + 7, z + dz, wall ? Material.BLACKSTONE_WALL : Material.NETHER_BRICKS);
            }
        }
        set(region, x, y + 1, z, Material.SPAWNER);
        configureLater(info, x, y + 1, z, EntityType.BLAZE);
        set(region, x + 2, y + 1, z - 2, Material.CHEST);
        set(region, x - 2, y + 1, z - 2, Material.CHEST);
        fillChestLater(info, x + 2, y + 1, z - 2, true);
        fillChestLater(info, x - 2, y + 1, z - 2, false);
        for (int[] p : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) set(region, x + p[0], y + 6, z + p[1], Material.SHROOMLIGHT);
    }

    /* ── 🗼 Wach-Turm (4 Etagen, Spawner + Epic-Loot oben) ── */

    private void tower(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = surfaceY(region, x, z);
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
        int y = surfaceY(region, x, z);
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
        int y = surfaceY(region, x, z);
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
        int surface = surfaceY(region, x, z);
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
        int y = surfaceY(region, x, z);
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
        int surface = surfaceY(region, x, z);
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

    /* ═══════════════ Boss-Altäre ═══════════════ */

    private void set(LimitedRegion region, int x, int y, int z, Material m) {
        if (region.isInRegion(x, y, z)) region.setType(x, y, z, m);
    }

    /** Gemeinsamer Altar: Kreis aus Boden, 4 Säulen mit Laternen, Altar-Block in der Mitte. */
    private void altarRing(LimitedRegion region, Random random, int x, int y, int z,
                           Material floor, Material floor2, Material pillar, Material light) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (dx * dx + dz * dz > 18) continue;
                set(region, x + dx, y, z + dz, random.nextInt(3) == 0 ? floor2 : floor);
                for (int dy = 1; dy <= 5; dy++) set(region, x + dx, y + dy, z + dz, Material.AIR);
            }
        }
        int[][] pillars = {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}};
        for (int[] p : pillars) {
            int h = 2 + random.nextInt(2);
            for (int dy = 1; dy <= h; dy++) set(region, x + p[0], y + dy, z + p[1], pillar);
            set(region, x + p[0], y + h + 1, z + p[1], light);
        }
        set(region, x, y + 1, z, BossManager_ALTAR);
        set(region, x + 1, y + 1, z, Material.CRYING_OBSIDIAN);
        set(region, x - 1, y + 1, z, Material.CRYING_OBSIDIAN);
        set(region, x, y + 1, z + 1, Material.CRYING_OBSIDIAN);
        set(region, x, y + 1, z - 1, Material.CRYING_OBSIDIAN);
    }

    private static final Material BossManager_ALTAR = de.crafterteam.gameplay.npc.BossManager.ALTAR;

    /* ── ⚔ Boss-Altar (Überwelt) ─────────────────── */

    private void altar(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = surfaceY(region, x, z);
        if (y < info.getMinHeight() + 8 || y > 180) return;
        altarRing(region, random, x, y, z, Material.STONE_BRICKS, Material.MOSSY_STONE_BRICKS,
                Material.CHISELED_STONE_BRICKS, Material.LANTERN);
        set(region, x + 2, y + 1, z + 2, Material.CHEST);
        fillChestLater(info, x + 2, y + 1, z + 2, false);
    }

    /* ── 🔥 Boss-Altar (Nether) ───────────────────── */

    private void netherAltar(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        Integer ground = findNetherGround(region, x, z);
        if (ground == null) return;
        altarRing(region, random, x, ground, z, Material.POLISHED_BLACKSTONE_BRICKS, Material.GILDED_BLACKSTONE,
                Material.BASALT, Material.SOUL_LANTERN);
        set(region, x - 2, ground + 1, z + 2, Material.CHEST);
        fillChestLater(info, x - 2, ground + 1, z + 2, true);
    }

    /* ── 🌌 Boss-Altar (End) ──────────────────────── */

    private void endAltar(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = surfaceY(region, x, z);
        if (y <= info.getMinHeight() + 2) return;
        altarRing(region, random, x, y, z, Material.PURPUR_BLOCK, Material.END_STONE_BRICKS,
                Material.PURPUR_PILLAR, Material.END_ROD);
        set(region, x + 2, y + 1, z - 2, Material.CHEST);
        fillChestLater(info, x + 2, y + 1, z - 2, true);
    }

    /* ── 🏚 Verfallenes Haus (Überwelt) ──────────── */

    private void ruinedHouse(WorldInfo info, Random random, LimitedRegion region, int x, int z) {
        int y = surfaceY(region, x, z);
        if (y < info.getMinHeight() + 8 || y > 180) return;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                set(region, x + dx, y, z + dz, random.nextInt(4) == 0 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE);
                boolean wall = Math.abs(dx) == 3 || Math.abs(dz) == 3;
                for (int dy = 1; dy <= 4; dy++) {
                    // Wände zerfallen nach oben hin
                    boolean keep = wall && random.nextInt(5) > dy - 1 && !(dx == 0 && dz == 3 && dy <= 2);
                    set(region, x + dx, y + dy, z + dz, keep
                            ? (dy == 1 ? Material.COBBLESTONE : random.nextBoolean() ? Material.OAK_PLANKS : Material.STRIPPED_OAK_LOG)
                            : Material.AIR);
                }
            }
        }
        set(region, x - 2, y + 1, z - 2, Material.CRAFTING_TABLE);
        set(region, x + 2, y + 1, z - 2, Material.CHEST);
        set(region, x - 2, y + 1, z + 1, Material.COBWEB);
        set(region, x + 1, y + 1, z + 1, Material.FLOWER_POT);
        fillChestLater(info, x + 2, y + 1, z - 2, false);
    }

    /* ═══════════════ ☁ Aether ═══════════════ */

    /** Wolken-/Inselscheibe als Fundament. */
    private void disc(LimitedRegion region, Random random, int x, int y, int z, int r, Material top, Material under) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r + 0.3) continue;
                set(region, x + dx, y, z + dz, top);
                int depth = (int) Math.max(1, (r - d) * 0.8);
                for (int dy = 1; dy <= depth; dy++) set(region, x + dx, y - dy, z + dz, under);
            }
        }
    }

    /** 🏛 Himmelstempel: Quarz-Plattform, Goldsäulen, Kuppel, Schatz + LuckyBlocks. */
    private void skyTemple(WorldInfo info, Random random, LimitedRegion region, int x, int y, int z) {
        Material lucky = plugin.oneBlock().luckyMaterial();
        disc(region, random, x, y, z, 5, Material.QUARTZ_BLOCK, Material.CALCITE);
        int[][] pillars = {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}, {0, -4}, {0, 4}, {-4, 0}, {4, 0}};
        for (int[] p : pillars) {
            for (int dy = 1; dy <= 4; dy++) set(region, x + p[0], y + dy, z + p[1], Material.QUARTZ_PILLAR);
            set(region, x + p[0], y + 5, z + p[1], Material.GOLD_BLOCK);
        }
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx * dx + dz * dz <= 10) set(region, x + dx, y + 6, z + dz, Material.SMOOTH_QUARTZ_SLAB);
            }
        }
        set(region, x, y + 7, z, Material.GLOWSTONE);
        set(region, x, y + 1, z, Material.GOLD_BLOCK);
        set(region, x, y + 2, z, Material.CHEST);
        set(region, x - 2, y + 1, z, lucky);
        set(region, x + 2, y + 1, z, lucky);
        fillChestLater(info, x, y + 2, z, true);
    }

    /** ⛩ Wolkenschrein: Wolke aus weißem Beton mit Boss-Altar des Aethers. */
    private void cloudShrine(WorldInfo info, Random random, LimitedRegion region, int x, int y, int z) {
        disc(region, random, x, y - 1, z, 6, Material.WHITE_CONCRETE_POWDER, Material.WHITE_WOOL);
        // flauschige Wolkenränder
        for (int i = 0; i < 14; i++) {
            int dx = random.nextInt(-7, 8), dz = random.nextInt(-7, 8);
            set(region, x + dx, y - 1, z + dz, Material.WHITE_WOOL);
            set(region, x + dx, y - 2, z + dz, Material.WHITE_WOOL);
        }
        altarRing(region, random, x, y, z, Material.SMOOTH_QUARTZ, Material.DIAMOND_BLOCK,
                Material.QUARTZ_PILLAR, Material.SEA_LANTERN);
        set(region, x - 2, y + 1, z - 2, Material.CHEST);
        fillChestLater(info, x - 2, y + 1, z - 2, true);
    }

    /** 🗼 Sturmturm: hoher Turm aus Prismarin, Spawner (Breeze) unten, Schatz oben. */
    private void skyTower(WorldInfo info, Random random, LimitedRegion region, int x, int y, int z) {
        disc(region, random, x, y, z, 4, Material.MOSS_BLOCK, Material.STONE);
        int height = 14;
        for (int dy = 1; dy <= height; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                    boolean window = wall && dy % 4 == 2 && (dx == 0 || dz == 0);
                    boolean floor = dy % 5 == 0 && !wall;
                    set(region, x + dx, y + dy, z + dz, window ? Material.LIGHT_BLUE_STAINED_GLASS
                            : wall ? (random.nextInt(4) == 0 ? Material.DARK_PRISMARINE : Material.PRISMARINE_BRICKS)
                            : floor && !(dx == 1 && dz == 1) ? Material.PRISMARINE_BRICK_SLAB : Material.AIR);
                }
            }
            // Leiter in der Ecke
            set(region, x + 1, y + dy, z + 1, Material.LADDER);
        }
        set(region, x, y + 1, z, Material.SPAWNER);
        configureLater(info, x, y + 1, z, EntityType.BREEZE);
        set(region, x, y + height + 1, z, Material.CHEST);
        set(region, x, y + height + 2, z, Material.LIGHTNING_ROD);
        fillChestLater(info, x, y + height + 1, z, true);
    }

    /** 🏚 Himmelsruine: zerbrochene Säulen auf einer Insel, Kiste unter Trümmern. */
    private void skyRuin(WorldInfo info, Random random, LimitedRegion region, int x, int y, int z) {
        disc(region, random, x, y, z, 4, Material.GRASS_BLOCK, Material.DIRT);
        for (int i = 0; i < 5; i++) {
            int dx = random.nextInt(-3, 4), dz = random.nextInt(-3, 4);
            int h = 1 + random.nextInt(4);
            for (int dy = 1; dy <= h; dy++) {
                set(region, x + dx, y + dy, z + dz, random.nextInt(3) == 0
                        ? Material.CRACKED_STONE_BRICKS : Material.MOSSY_STONE_BRICKS);
            }
        }
        set(region, x, y + 1, z, Material.CHEST);
        set(region, x + 1, y + 1, z, Material.STONE_BRICK_STAIRS);
        fillChestLater(info, x, y + 1, z, false);
    }

    /** 🌸 Himmelsgarten: Blumeninsel mit Azaleen-Baum, Bienenstock & LuckyBlock. */
    private void skyGarden(WorldInfo info, Random random, LimitedRegion region, int x, int y, int z) {
        disc(region, random, x, y, z, 5, Material.GRASS_BLOCK, Material.DIRT);
        Material[] flowers = {Material.POPPY, Material.DANDELION, Material.CORNFLOWER, Material.ALLIUM,
                Material.OXEYE_DAISY, Material.PINK_TULIP, Material.LILY_OF_THE_VALLEY};
        for (int i = 0; i < 18; i++) {
            int dx = random.nextInt(-4, 5), dz = random.nextInt(-4, 5);
            if (dx * dx + dz * dz > 20) continue;
            set(region, x + dx, y + 1, z + dz, flowers[random.nextInt(flowers.length)]);
        }
        for (int dy = 1; dy <= 4; dy++) set(region, x, y + dy, z, Material.OAK_LOG);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = 4; dy <= 6; dy++) {
                    if (Math.abs(dx) + Math.abs(dz) + (dy - 4) > 4 || (dx == 0 && dz == 0 && dy < 5)) continue;
                    set(region, x + dx, y + dy, z + dz, random.nextInt(3) == 0
                            ? Material.FLOWERING_AZALEA_LEAVES : Material.AZALEA_LEAVES);
                }
            }
        }
        set(region, x + 1, y + 3, z, Material.BEE_NEST);
        set(region, x - 3, y + 1, z + 2, plugin.oneBlock().luckyMaterial());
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
                        // 🔮 Boss-Siegel (für Boss-Altäre) & 🪶 Himmelsfeder im Aether
                        if (random.nextDouble() < (temple ? 0.35 : 0.12)) {
                            chest.getInventory().setItem(4, plugin.customItems().create("siegelfragment"));
                        }
                        if (world.getName().equals(aetherName) && random.nextDouble() < 0.3) {
                            chest.getInventory().setItem(22, plugin.customItems().create("himmelsfeder"));
                        }
                    }));
        }, 20L);
    }
}
