package de.crafterteam.gameplay.city;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.jetbrains.annotations.NotNull;

import java.util.Random;

/**
 * Citybuild-Welt: flaches Bauland mit Straßenraster.
 * Jede Zelle (cell-size) enthält ein Grundstück, die Straßen liegen am Zellrand.
 */
public final class CityGenerator extends ChunkGenerator {

    private final int cellSize;
    private final int roadWidth;
    private final int groundY;

    public CityGenerator(int cellSize, int roadWidth, int groundY) {
        this.cellSize = cellSize;
        this.roadWidth = roadWidth;
        this.groundY = groundY;
    }

    @Override
    public void generateSurface(@NotNull WorldInfo worldInfo, @NotNull Random random,
                                int chunkX, int chunkZ, @NotNull ChunkData data) {
        int minY = worldInfo.getMinHeight();

        // Sockel für den ganzen Chunk
        data.setRegion(0, minY, 0, 16, minY + 1, 16, Material.BEDROCK);
        data.setRegion(0, minY + 1, 0, 16, groundY - 3, 16, Material.STONE);
        data.setRegion(0, groundY - 3, 0, 16, groundY, 16, Material.DIRT);

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int wx = (chunkX << 4) + x;
                int wz = (chunkZ << 4) + z;
                boolean road = Math.floorMod(wx, cellSize) < roadWidth
                        || Math.floorMod(wz, cellSize) < roadWidth;
                data.setBlock(x, groundY, z, road ? Material.SMOOTH_STONE : Material.GRASS_BLOCK);
                if (road) {
                    // Straßenmarkierung in der Mitte der Fahrbahn
                    boolean center = Math.floorMod(wx, cellSize) == roadWidth / 2
                            || Math.floorMod(wz, cellSize) == roadWidth / 2;
                    if (center) data.setBlock(x, groundY, z, Material.POLISHED_ANDESITE);
                }
            }
        }
    }

    @Override
    public Location getFixedSpawnLocation(@NotNull World world, @NotNull Random random) {
        return new Location(world, roadWidth / 2.0, groundY + 1, roadWidth / 2.0);
    }
}
