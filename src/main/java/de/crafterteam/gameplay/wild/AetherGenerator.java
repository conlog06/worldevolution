package de.crafterteam.gameplay.wild;

import org.bukkit.Material;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.jetbrains.annotations.NotNull;

import java.util.Random;

/** ☁ Aether: schwebende Inseln mit Erzen und LuckyBlocks im Himmel. */
public final class AetherGenerator extends ChunkGenerator {

    private final Material luckyMaterial;

    public AetherGenerator(Material luckyMaterial) {
        this.luckyMaterial = luckyMaterial;
    }

    @Override
    public void generateNoise(@NotNull WorldInfo info, @NotNull Random ignored,
                              int chunkX, int chunkZ, @NotNull ChunkData data) {
        Random random = new Random(info.getSeed() ^ (chunkX * 341873128712L + chunkZ * 132897987541L));
        if (random.nextInt(100) >= 35) return; // ~35% der Chunks haben eine Insel

        int cx = 4 + random.nextInt(8);
        int cz = 4 + random.nextInt(8);
        int cy = 90 + random.nextInt(30);
        int radius = 3 + random.nextInt(5);

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -radius; dy <= 1; dy++) {
                    double dist = Math.sqrt(dx * dx + dz * dz + (double) dy * dy * 3);
                    if (dist > radius) continue;
                    int x = cx + dx, y = cy + dy, z = cz + dz;
                    if (x < 0 || x > 15 || z < 0 || z > 15) continue;
                    Material material;
                    if (dy == 1 || (dy == 0 && dist > radius - 1)) material = Material.GRASS_BLOCK;
                    else if (dy > -2) material = Material.DIRT;
                    else {
                        int ore = random.nextInt(100);
                        material = ore < 3 ? Material.DIAMOND_ORE
                                : ore < 8 ? Material.GOLD_ORE
                                : ore < 16 ? Material.IRON_ORE
                                : ore < 24 ? Material.COAL_ORE : Material.STONE;
                    }
                    data.setBlock(x, y, z, material);
                }
            }
        }
        // LuckyBlock auf ~jeder 5. Insel
        if (random.nextInt(5) == 0) data.setBlock(cx, cy + 2, cz, luckyMaterial);
        else if (random.nextBoolean()) data.setBlock(cx, cy + 2, cz, Material.OAK_LOG);

        if (random.nextInt(4) == 0) {
            data.setBlock(cx, cy + 2, cz, Material.CHEST);
        }
    }

    @Override public boolean shouldGenerateNoise() { return false; }
    @Override public boolean shouldGenerateSurface() { return false; }
    @Override public boolean shouldGenerateCaves() { return false; }
    @Override public boolean shouldGenerateDecorations() { return false; }
    @Override public boolean shouldGenerateMobs() { return false; }
    @Override public boolean shouldGenerateStructures() { return false; }
}
