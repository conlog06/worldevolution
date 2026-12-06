package de.crafterteam.gameplay.wild;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.util.noise.SimplexOctaveGenerator;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ☁ Aether – große schwebende Kontinente über einem Wolkenmeer.
 * <ul>
 *   <li>Zwei Insel-Ebenen (Hauptland ~y 100–140, hohe Inseln ~y 170–200) mit spitz zulaufender Unterseite</li>
 *   <li>Türkises Gras & lila Himmel über eigene Biome (Datapack {@code worldevolution:aether_*}) – ohne Datapack Vanilla-Biome</li>
 *   <li>Himmelsstein (Stein/Tuff/Andesit), Erze, Himmelskristall-Adern (Amethyst), kleine Seen</li>
 *   <li>Wolken: weiß (weich, kein Fallschaden), blau (Sprungwolke), gold (selten, Schwebewolke) – siehe {@code AetherListener}</li>
 * </ul>
 * Performance: nur 2D-Rauschen pro Spalte (kein 3D-Noise pro Block), Rauschgeneratoren pro Seed gecacht.
 */
public final class AetherGenerator extends ChunkGenerator {

    /** Wolkenblöcke – der AetherListener gibt ihnen ihre Eigenschaften. */
    public static final Material CLOUD = Material.WHITE_WOOL;
    public static final Material BLUE_CLOUD = Material.LIGHT_BLUE_WOOL;
    public static final Material GOLD_CLOUD = Material.YELLOW_WOOL;

    private record Noises(SimplexOctaveGenerator land, SimplexOctaveGenerator height, SimplexOctaveGenerator under,
                          SimplexOctaveGenerator high, SimplexOctaveGenerator cloud, SimplexOctaveGenerator biome) {}

    private static final Map<Long, Noises> NOISES = new ConcurrentHashMap<>();

    private final Material luckyMaterial;

    public AetherGenerator(Material luckyMaterial) {
        this.luckyMaterial = luckyMaterial;
    }

    static Noises noises(long seed) {
        return NOISES.computeIfAbsent(seed, s -> {
            SimplexOctaveGenerator land = new SimplexOctaveGenerator(new Random(s), 4);
            land.setScale(1 / 220.0);
            SimplexOctaveGenerator height = new SimplexOctaveGenerator(new Random(s + 1), 3);
            height.setScale(1 / 90.0);
            SimplexOctaveGenerator under = new SimplexOctaveGenerator(new Random(s + 2), 2);
            under.setScale(1 / 24.0);
            SimplexOctaveGenerator high = new SimplexOctaveGenerator(new Random(s + 3), 3);
            high.setScale(1 / 110.0);
            SimplexOctaveGenerator cloud = new SimplexOctaveGenerator(new Random(s + 4), 3);
            cloud.setScale(1 / 70.0);
            SimplexOctaveGenerator biome = new SimplexOctaveGenerator(new Random(s + 5), 2);
            biome.setScale(1 / 350.0);
            return new Noises(land, height, under, high, cloud, biome);
        });
    }

    @Override
    public void generateNoise(@NotNull WorldInfo info, @NotNull Random random,
                              int chunkX, int chunkZ, @NotNull ChunkData data) {
        Noises n = noises(info.getSeed());
        Random rng = new Random(info.getSeed() ^ (chunkX * 341873128712L + chunkZ * 132897987541L));
        int minY = info.getMinHeight(), maxY = info.getMaxHeight() - 1;

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = (chunkX << 4) + lx, z = (chunkZ << 4) + lz;

                // ── Hauptland ──
                double land = n.land().noise(x, z, 0.5, 0.5, true);
                if (land > 0.18) {
                    double strength = land - 0.18;                     // 0 … ~0.8
                    double hills = n.height().noise(x, z, 0.5, 0.5, true);
                    int top = 112 + (int) (hills * 14 + strength * 40);
                    int depth = 4 + (int) (strength * 90 + (n.under().noise(x, z, 0.5, 0.5, true) + 1) * 6);
                    column(data, rng, lx, lz, Math.max(minY, top - depth), Math.min(maxY, top), strength);
                }

                // ── hohe Inseln ──
                double high = n.high().noise(x + 5000, z - 5000, 0.5, 0.5, true);
                if (high > 0.42) {
                    double strength = high - 0.42;
                    int top = 182 + (int) (n.height().noise(x - 900, z + 900, 0.5, 0.5, true) * 8 + strength * 25);
                    int depth = 3 + (int) (strength * 70);
                    column(data, rng, lx, lz, Math.max(minY, top - depth), Math.min(maxY, top), strength);
                }

                // ── Wolkenmeer (unten) & Wolkenbänke (oben) ──
                double c = n.cloud().noise(x, z, 0.5, 0.5, true);
                if (c > 0.35) cloud(data, rng, lx, 72 + (int) (c * 8), lz, c > 0.62 ? 3 : 2, c);
                double c2 = n.cloud().noise(x + 7777, z + 3333, 0.5, 0.5, true);
                if (c2 > 0.55) cloud(data, rng, lx, 158 + (int) (c2 * 6), lz, 1, c2);
            }
        }

        // LuckyBlock / Schatzkiste auf einer zufälligen Oberfläche im Chunk
        if (rng.nextInt(6) == 0) {
            int lx = 2 + rng.nextInt(12), lz = 2 + rng.nextInt(12);
            for (int y = maxY - 1; y > minY + 1; y--) {
                if (data.getType(lx, y, lz) == Material.GRASS_BLOCK) {
                    data.setBlock(lx, y + 1, lz, rng.nextInt(3) == 0 ? Material.CHEST : luckyMaterial);
                    break;
                }
            }
        }
    }

    /** Eine Säule Land: Gras, Erde, Himmelsstein mit Erzen, Seen auf flachen Kuppen. */
    private void column(ChunkData data, Random rng, int lx, int lz, int bottom, int top, double strength) {
        for (int y = bottom; y <= top; y++) {
            int fromTop = top - y;
            Material m;
            if (fromTop == 0) m = Material.GRASS_BLOCK;
            else if (fromTop < 3 + (int) (strength * 4)) m = Material.DIRT;
            else {
                int r = rng.nextInt(1000);
                m = r < 6 ? Material.DIAMOND_ORE
                        : r < 18 ? Material.GOLD_ORE
                        : r < 40 ? Material.IRON_ORE
                        : r < 70 ? Material.COAL_ORE
                        : r < 76 ? Material.AMETHYST_BLOCK      // Himmelskristall
                        : r < 300 ? Material.TUFF
                        : r < 420 ? Material.ANDESITE : Material.STONE;
            }
            data.setBlock(lx, y, lz, m);
        }
        // kleine Seen auf großen Inseln
        if (strength > 0.45 && rng.nextInt(9) == 0) data.setBlock(lx, top, lz, Material.WATER);
    }

    private void cloud(ChunkData data, Random rng, int lx, int y, int lz, int thickness, double value) {
        Material m = value > 0.7 && rng.nextInt(40) == 0 ? GOLD_CLOUD
                : value > 0.5 && rng.nextInt(12) == 0 ? BLUE_CLOUD : CLOUD;
        for (int dy = 0; dy < thickness; dy++) {
            if (data.getType(lx, y + dy, lz).isAir()) data.setBlock(lx, y + dy, lz, m);
        }
    }

    /* ── Biome (Datapack, sonst Vanilla) ─────────── */

    @Override
    public BiomeProvider getDefaultBiomeProvider(@NotNull WorldInfo info) {
        return new AetherBiomes();
    }

    static final class AetherBiomes extends BiomeProvider {
        private final Biome highlands;
        private final Biome grove;

        AetherBiomes() {
            Biome h = Registry.BIOME.get(new NamespacedKey("worldevolution", "aether_highlands"));
            Biome g = Registry.BIOME.get(new NamespacedKey("worldevolution", "aether_golden_grove"));
            this.highlands = h != null ? h : Biome.MEADOW;
            this.grove = g != null ? g : Biome.CHERRY_GROVE;
        }

        @Override
        public @NotNull Biome getBiome(@NotNull WorldInfo info, int x, int y, int z) {
            return noises(info.getSeed()).biome().noise(x, z, 0.5, 0.5, true) > 0.35 ? grove : highlands;
        }

        @Override
        public @NotNull List<Biome> getBiomes(@NotNull WorldInfo info) {
            return List.of(highlands, grove);
        }

        boolean custom() {
            return highlands.getKey().getNamespace().equals("worldevolution");
        }
    }

    @Override public boolean shouldGenerateNoise() { return false; }
    @Override public boolean shouldGenerateSurface() { return false; }
    @Override public boolean shouldGenerateCaves() { return false; }
    @Override public boolean shouldGenerateDecorations() { return false; }
    @Override public boolean shouldGenerateMobs() { return true; }   // Tiere über die Biome-Spawner
    @Override public boolean shouldGenerateStructures() { return false; }
}
