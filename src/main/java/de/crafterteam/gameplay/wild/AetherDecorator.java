package de.crafterteam.gameplay.wild;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;
import org.jetbrains.annotations.NotNull;

import java.util.Random;

/**
 * Bepflanzt den Aether: Himmelseichen (Laubfarbe kommt vom Biom → im Goldenen Hain goldenes Laub),
 * große Eichen, Gras, Blumen & Beeren. Nur auf Grasblöcken der Inseln.
 */
public final class AetherDecorator extends BlockPopulator {

    private static final Material[] FLOWERS = {Material.DANDELION, Material.CORNFLOWER, Material.OXEYE_DAISY,
            Material.ALLIUM, Material.LILY_OF_THE_VALLEY, Material.AZURE_BLUET, Material.WHITE_TULIP};

    @Override
    public void populate(@NotNull WorldInfo info, @NotNull Random random, int chunkX, int chunkZ,
                         @NotNull LimitedRegion region) {
        int baseX = chunkX << 4, baseZ = chunkZ << 4;
        boolean grove = AetherGenerator.noises(info.getSeed()).biome().noise(baseX + 8, baseZ + 8, 0.5, 0.5, true) > 0.35;
        int trees = grove ? 3 : 1 + random.nextInt(2);

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = baseX + lx, z = baseZ + lz;
                // Oberflächen einer Spalte (Hauptland + hohe Inseln) finden
                for (int y = Math.min(info.getMaxHeight() - 2, 215); y > 90; y--) {
                    if (region.getType(x, y, z) != Material.GRASS_BLOCK || !region.getType(x, y + 1, z).isAir()) continue;
                    int r = random.nextInt(100);
                    if (r < 22) region.setType(x, y + 1, z, Material.SHORT_GRASS);
                    else if (r < 26) region.setType(x, y + 1, z, FLOWERS[random.nextInt(FLOWERS.length)]);
                    else if (r < 27 && grove) region.setType(x, y + 1, z, Material.SWEET_BERRY_BUSH);
                    else if (r < 29 && region.getType(x, y + 2, z).isAir()) {
                        region.setType(x, y + 1, z, Material.TALL_GRASS);
                        region.setType(x, y + 2, z, Material.TALL_GRASS);
                        var data = (org.bukkit.block.data.Bisected) Material.TALL_GRASS.createBlockData();
                        data.setHalf(org.bukkit.block.data.Bisected.Half.TOP);
                        region.setBlockData(x, y + 2, z, data);
                    }
                    y -= 8; // nächste Insel darunter
                }
            }
        }

        // Bäume – nur mittig im Chunk, damit sie in der Region bleiben
        for (int i = 0; i < trees; i++) {
            int x = baseX + 4 + random.nextInt(8), z = baseZ + 4 + random.nextInt(8);
            for (int y = Math.min(info.getMaxHeight() - 20, 205); y > 90; y--) {
                if (region.getType(x, y, z) == Material.GRASS_BLOCK) {
                    TreeType type = grove ? (random.nextInt(3) == 0 ? TreeType.BIG_TREE : TreeType.TREE)
                            : random.nextInt(5) == 0 ? TreeType.BIG_TREE : TreeType.TREE;
                    region.setType(x, y + 1, z, Material.AIR);
                    region.generateTree(new Location(null, x, y + 1, z), random, type);
                    break;
                }
            }
        }
    }
}
