package de.crafterteam.gameplay.wild;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.generator.LimitedRegion;

import java.util.Random;

/**
 * 🌿 Kleine Landschafts-Details für die Farmwelten (billig, pro Chunk max. ein Element):
 * Felsbrocken, umgestürzte Stämme, Beerensträucher, Kürbisfelder (Überwelt),
 * Glutsäulen & Kristallnester (Nether), Amethyst-Kristalle & Erz-Brocken (Aether).
 */
final class WildDecor {

    private WildDecor() { }

    interface Surface {
        int y(LimitedRegion region, int x, int z);
    }

    private static void set(LimitedRegion r, int x, int y, int z, Material m) {
        if (r.isInRegion(x, y, z)) r.setType(x, y, z, m);
    }

    private static boolean air(LimitedRegion r, int x, int y, int z) {
        return r.isInRegion(x, y, z) && r.getType(x, y, z).isAir();
    }

    static void overworld(LimitedRegion r, Random random, int cx, int cz, Surface surface) {
        if (random.nextInt(5) != 0) return; // ~20 % der Chunks
        int x = (cx << 4) + 3 + random.nextInt(10), z = (cz << 4) + 3 + random.nextInt(10);
        int y = surface.y(r, x, z);
        if (y < -1000 || !r.isInRegion(x, y, z)) return;
        Material top = r.getType(x, y, z);
        if (!(top == Material.GRASS_BLOCK || top == Material.DIRT || top == Material.PODZOL || top == Material.STONE
                || top == Material.COARSE_DIRT || top == Material.SAND || top == Material.SNOW_BLOCK)) return;
        switch (random.nextInt(4)) {
            case 0 -> { // 🪨 Felsbrocken
                Material[] rock = top == Material.SAND ? new Material[]{Material.SANDSTONE, Material.SMOOTH_SANDSTONE}
                        : new Material[]{Material.MOSSY_COBBLESTONE, Material.COBBLESTONE, Material.ANDESITE, Material.STONE};
                int rad = 1 + random.nextInt(2);
                for (int dx = -rad; dx <= rad; dx++)
                    for (int dz = -rad; dz <= rad; dz++)
                        for (int dy = 0; dy <= rad; dy++)
                            if (dx * dx + dz * dz + dy * dy * 2 <= rad * rad + 1) set(r, x + dx, y + dy, z + dz, rock[random.nextInt(rock.length)]);
            }
            case 1 -> { // 🪵 umgestürzter Baumstamm
                Material log = top == Material.SNOW_BLOCK ? Material.SPRUCE_LOG : random.nextBoolean() ? Material.OAK_LOG : Material.BIRCH_LOG;
                boolean alongX = random.nextBoolean();
                int len = 3 + random.nextInt(3);
                for (int i = 0; i < len; i++) {
                    int lx = alongX ? x + i : x, lz = alongX ? z : z + i;
                    if (!air(r, lx, y + 1, lz)) break;
                    set(r, lx, y + 1, lz, log);
                    if (r.isInRegion(lx, y + 1, lz) && r.getBlockData(lx, y + 1, lz) instanceof org.bukkit.block.data.Orientable o) {
                        o.setAxis(alongX ? org.bukkit.Axis.X : org.bukkit.Axis.Z);
                        r.setBlockData(lx, y + 1, lz, o);
                    }
                    if (random.nextInt(3) == 0 && air(r, lx, y + 2, lz)) set(r, lx, y + 2, lz, Material.MOSS_CARPET);
                }
            }
            case 2 -> { // 🫐 Beerensträucher
                if (top != Material.GRASS_BLOCK && top != Material.PODZOL) return;
                for (int i = 0; i < 6; i++) {
                    int bx = x + random.nextInt(-2, 3), bz = z + random.nextInt(-2, 3);
                    int by = surface.y(r, bx, bz);
                    if (by > -1000 && r.isInRegion(bx, by, bz) && Tag.DIRT.isTagged(r.getType(bx, by, bz)) && air(r, bx, by + 1, bz)) set(r, bx, by + 1, bz, Material.SWEET_BERRY_BUSH);
                }
            }
            default -> { // 🎃 Kürbis/Melonen-Fleck
                if (top != Material.GRASS_BLOCK) return;
                Material crop = random.nextBoolean() ? Material.PUMPKIN : Material.MELON;
                for (int i = 0; i < 4; i++) {
                    int bx = x + random.nextInt(-2, 3), bz = z + random.nextInt(-2, 3);
                    int by = surface.y(r, bx, bz);
                    if (by > -1000 && r.isInRegion(bx, by, bz) && r.getType(bx, by, bz) == Material.GRASS_BLOCK && air(r, bx, by + 1, bz)) set(r, bx, by + 1, bz, crop);
                }
            }
        }
    }

    static void nether(LimitedRegion r, Random random, int cx, int cz) {
        if (random.nextInt(6) != 0) return;
        int x = (cx << 4) + 3 + random.nextInt(10), z = (cz << 4) + 3 + random.nextInt(10);
        for (int y = 100; y > 33; y--) {
            if (!r.isInRegion(x, y, z)) return;
            if (r.getType(x, y, z).isSolid() && air(r, x, y + 1, z) && air(r, x, y + 4, z)) {
                if (random.nextBoolean()) { // 🔥 Glutsäule
                    int h = 3 + random.nextInt(5);
                    for (int dy = 1; dy <= h; dy++) set(r, x, y + dy, z, dy == h ? Material.SHROOMLIGHT : random.nextInt(3) == 0 ? Material.MAGMA_BLOCK : Material.BASALT);
                } else { // 💎 Kristallnest (Quarz + Gold)
                    for (int dx = -1; dx <= 1; dx++)
                        for (int dz = -1; dz <= 1; dz++)
                            if (random.nextInt(3) != 0) set(r, x + dx, y, z + dz, random.nextInt(4) == 0 ? Material.NETHER_GOLD_ORE : Material.NETHER_QUARTZ_ORE);
                    set(r, x, y + 1, z, Material.AMETHYST_CLUSTER);
                }
                return;
            }
        }
    }

    static void aether(LimitedRegion r, Random random, int cx, int cz) {
        if (random.nextInt(5) != 0) return;
        int x = (cx << 4) + 3 + random.nextInt(10), z = (cz << 4) + 3 + random.nextInt(10);
        if (!r.isInRegion(x, 64, z)) return;
        int y = r.getHighestBlockYAt(x, z);
        if (y < 60) { // 🌫 kleiner schwebender Erz-Brocken
            int fy = 110 + random.nextInt(60);
            Material[] ores = {Material.CALCITE, Material.CALCITE, Material.DIORITE, Material.IRON_ORE, Material.GOLD_ORE, Material.AMETHYST_BLOCK};
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    for (int dy = -1; dy <= 0; dy++)
                        if (Math.abs(dx) + Math.abs(dz) + Math.abs(dy) <= 2) set(r, x + dx, fy + dy, z + dz, ores[random.nextInt(ores.length)]);
            return;
        }
        if (!r.isInRegion(x, y, z)) return;
        Material top = r.getType(x, y, z);
        if (!top.isSolid() || !air(r, x, y + 1, z)) return;
        // 💜 Amethyst-Kristalle auf der Insel
        set(r, x, y, z, Material.AMETHYST_BLOCK);
        set(r, x, y + 1, z, Material.AMETHYST_CLUSTER);
        if (air(r, x + 1, y + 1, z)) set(r, x + 1, y + 1, z, Material.MEDIUM_AMETHYST_BUD);
        if (air(r, x, y + 1, z + 1)) set(r, x, y + 1, z + 1, Material.SMALL_AMETHYST_BUD);
    }
}
