package de.crafterteam.gameplay.island;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.generator.ChunkGenerator;
import org.jetbrains.annotations.NotNull;

import java.util.Random;

/**
 * Leere Welt – die moderne ChunkGenerator-API erzeugt ohne Overrides keinerlei Terrain.
 * Alle Inseln entstehen ausschließlich durch den OneBlock.
 */
public final class VoidGenerator extends ChunkGenerator {

    @Override
    public Location getFixedSpawnLocation(@NotNull World world, @NotNull Random random) {
        return new Location(world, 0.5, 101, 0.5);
    }
}
