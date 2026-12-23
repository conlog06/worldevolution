package de.crafterteam.gameplay.island;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.util.WeightedList;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

/**
 * World Evolution – Stufe 2 & 3:
 * Rund um den Origin OneBlock schaltet der Spieler individuelle Themen-Inseln
 * frei (Wald, Wüste, Vulkan, Eis, Dschungel, Mine, Nether, End).
 * Die Inseln werden prozedural generiert und gehören dem Spieler.
 */
public final class ThemeIslands {

    public record Theme(String id, String name, Material icon, long cost, int phase, int dirIndex) {}

    /** 8 Richtungen um den Origin OneBlock, 80 Blöcke Abstand. */
    private static final int[][] DIRECTIONS = {
            {80, 0}, {-80, 0}, {0, 80}, {0, -80},
            {80, 80}, {-80, -80}, {80, -80}, {-80, 80}
    , {160, 0}, {-160, 0}, {0, 160}, {0, -160}, {112, 112}, {-112, 112}, {112, -112}, {-112, -112}};

    private static final Random TREE_RANDOM = new Random();

    private final GameplayPlugin plugin;
    private final List<Theme> themes = new ArrayList<>();

    public ThemeIslands(GameplayPlugin plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        themes.clear();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("themes");
        if (sec == null) return;
        int i = 0;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection t = sec.getConfigurationSection(key);
            if (t == null || i >= DIRECTIONS.length) continue;
            themes.add(new Theme(key,
                    t.getString("name", key),
                    Material.valueOf(t.getString("icon", "GRASS_BLOCK")),
                    plugin.price(t.getLong("cost", 1000)),
                    t.getInt("phase", 0),
                    i++));
        }
    }

    public List<Theme> all() { return themes; }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_island_themes (
                    island_id INT NOT NULL,
                    theme VARCHAR(24) NOT NULL,
                    PRIMARY KEY (island_id, theme)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> loadUnlocks(Island island) {
        return CrafterAPI.database().query(
                "SELECT theme FROM ct_island_themes WHERE island_id = ?",
                rs -> {
                    island.themes().clear();
                    while (rs.next()) island.themes().add(rs.getString(1));
                    return null;
                }, island.id()).thenApply(x -> null);
    }

    /* ── Freischalten ─────────────────────────────── */

    public enum UnlockResult { OK, ALREADY, PHASE_LOCKED, NO_MONEY, NO_ECONOMY }

    public UnlockResult unlock(Player player, Island island, Theme theme) {
        if (island.themes().contains(theme.id())) return UnlockResult.ALREADY;
        if (!island.skyUnlocked()) return UnlockResult.PHASE_LOCKED; // Citybuild-Starter: erst Skyblock freischalten
        if (island.phase() < theme.phase()) return UnlockResult.PHASE_LOCKED;

        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) return UnlockResult.NO_ECONOMY;
        if (!eco.withdraw(player.getUniqueId(), theme.cost())) return UnlockResult.NO_MONEY;

        island.themes().add(theme.id());
        CrafterAPI.database().update(
                "INSERT INTO ct_island_themes (island_id, theme) VALUES (?, ?)",
                island.id(), theme.id());

        generate(island, theme);
        player.playSound(Sound.sound(Key.key("minecraft", "ui.toast.challenge_complete"),
                Sound.Source.MASTER, 1f, 1f));
        player.sendMessage(Text.prefixed("<success>Neue Insel freigeschaltet: " + theme.name()
                + " <gray>– baue eine Brücke oder teleportiere dich hin!"));
        return UnlockResult.OK;
    }

    public Location center(Island island, Theme theme) {
        World world = plugin.islandWorld();
        int[] dir = DIRECTIONS[theme.dirIndex() % DIRECTIONS.length];
        if (theme.id().equals("aether")) {
            return new Location(world,
                    island.centerX(plugin.spacing()) + 0.5,
                    plugin.islandY() + 41,
                    island.centerZ(plugin.spacing()) + 0.5);
        }
        return new Location(world,
                island.centerX(plugin.spacing()) + dir[0] + 0.5,
                plugin.islandY() + 1,
                island.centerZ(plugin.spacing()) + dir[1] + 0.5);
    }

    public void teleport(Player player, Island island, Theme theme) {
        player.teleportAsync(center(island, theme).clone().add(0, 1, 0));
    }

    /* ── Prozedurale Generierung ──────────────────── */

    private void generate(Island island, Theme theme) {
        World world = plugin.islandWorld();
        if (theme.id().equals("aether")) {
            generateAether(world, island);
            return;
        }
        int[] dir = DIRECTIONS[theme.dirIndex() % DIRECTIONS.length];
        int cx = island.centerX(plugin.spacing()) + dir[0];
        int cz = island.centerZ(plugin.spacing()) + dir[1];
        int y = plugin.islandY();
        var rng = ThreadLocalRandom.current();

        WeightedList<Material> surface = surfacePool(theme.id());
        Material filler = fillerOf(theme.id());
        Material base = baseOf(theme.id());

        int radius = 8;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz) + rng.nextDouble(-0.8, 0.8);
                if (dist > radius) continue;
                int x = cx + dx, z = cz + dz;
                world.getBlockAt(x, y, z).setType(surface.pick());
                world.getBlockAt(x, y - 1, z).setType(filler);
                world.getBlockAt(x, y - 2, z).setType(filler);
                world.getBlockAt(x, y - 3, z).setType(base);
            }
        }
        decorate(world, cx, cz, y, theme.id(), rng);
    }

    /** ☁ Aether: schwebende Insel-Pads 40 Blöcke ÜBER der Hauptinsel. */
    private void generateAether(World world, Island island) {
        int cx = island.centerX(plugin.spacing());
        int cz = island.centerZ(plugin.spacing());
        int y = plugin.islandY() + 40;
        var rng = ThreadLocalRandom.current();
        int[][] pads = {{0, 0, 6}, {10, 4, 3}, {-8, -6, 3}};
        for (int[] pad : pads) {
            for (int dx = -pad[2]; dx <= pad[2]; dx++) {
                for (int dz = -pad[2]; dz <= pad[2]; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz) + rng.nextDouble(-0.6, 0.6);
                    if (dist > pad[2]) continue;
                    int x = cx + pad[0] + dx, z = cz + pad[1] + dz;
                    world.getBlockAt(x, y, z).setType(Material.GRASS_BLOCK);
                    world.getBlockAt(x, y - 1, z).setType(Material.DIRT);
                    world.getBlockAt(x, y - 2, z).setType(dist > pad[2] - 1.5
                            ? Material.CALCITE : Material.STONE);
                }
            }
        }
        world.getBlockAt(cx, y + 1, cz).setType(plugin.oneBlock().luckyMaterial());
        world.getBlockAt(cx + 2, y + 1, cz).setType(Material.AMETHYST_CLUSTER);
        world.getBlockAt(cx + 10, y + 1, cz + 4).setType(Material.CHEST);
        world.getBlockAt(cx - 8, y + 1, cz - 6).setType(Material.BUDDING_AMETHYST);
    }

    private void decorate(World world, int cx, int cz, int y,
                          String id, ThreadLocalRandom rng) {
        final int radius = 8; // wie die Insel selbst
        switch (id) {
            case "wald" -> {
                for (int i = 0; i < 4; i++) {
                    world.generateTree(spot(world, cx, cz, y, rng), TREE_RANDOM, TreeType.TREE);
                }
            }
            case "dschungel" -> {
                for (int i = 0; i < 3; i++) {
                    world.generateTree(spot(world, cx, cz, y, rng), TREE_RANDOM, TreeType.SMALL_JUNGLE);
                }
                spot(world, cx, cz, y, rng).getBlock().setType(Material.MELON);
            }
            case "wueste" -> {
                for (int i = 0; i < 4; i++) {
                    Location loc = spot(world, cx, cz, y, rng);
                    int height = rng.nextInt(1, 4);
                    for (int h = 0; h < height; h++) {
                        loc.getBlock().getRelative(0, h, 0).setType(Material.CACTUS);
                    }
                }
            }
            case "eis" -> {
                for (int i = 0; i < 5; i++) {
                    Location loc = spot(world, cx, cz, y, rng);
                    int height = rng.nextInt(2, 6);
                    for (int h = 0; h < height; h++) {
                        loc.getBlock().getRelative(0, h, 0).setType(Material.PACKED_ICE);
                    }
                }
            }
            case "vulkan" -> {
                world.getBlockAt(cx, y, cz).setType(Material.LAVA);
                world.getBlockAt(cx + 1, y, cz).setType(Material.LAVA);
                for (int i = 0; i < 6; i++) {
                    spot(world, cx, cz, y - 1, rng).getBlock().setType(Material.OBSIDIAN);
                }
            }
            case "nether" -> {
                Location pillar = new Location(world, cx, y + 1, cz);
                for (int h = 0; h < 3; h++) {
                    pillar.getBlock().getRelative(0, h, 0).setType(Material.GLOWSTONE);
                }
            }
            case "pilz" -> {
                for (int i = 0; i < 8; i++) {
                    var block = world.getBlockAt(cx + rng.nextInt(-radius + 2, radius - 1), y + 1,
                            cz + rng.nextInt(-radius + 2, radius - 1));
                    if (block.getType().isAir()) {
                        block.setType(rng.nextBoolean() ? Material.RED_MUSHROOM : Material.BROWN_MUSHROOM);
                    }
                }
            }
            case "ozean" -> {
                for (int i = 0; i < 5; i++) {
                    var block = world.getBlockAt(cx + rng.nextInt(-radius + 2, radius - 1), y + 1,
                            cz + rng.nextInt(-radius + 2, radius - 1));
                    if (block.getType().isAir()) block.setType(Material.SEA_PICKLE);
                }
                world.getBlockAt(cx + 2, y + 1, cz + 2).setType(Material.WATER);
            }
            case "kristall" -> {
                for (int i = 0; i < 6; i++) {
                    var block = world.getBlockAt(cx + rng.nextInt(-radius + 2, radius - 1), y + 1,
                            cz + rng.nextInt(-radius + 2, radius - 1));
                    if (block.getType().isAir()) block.setType(Material.AMETHYST_CLUSTER);
                }
            }
            case "end" -> {
                for (int h = 1; h <= 3; h++) {
                    world.getBlockAt(cx, y + h, cz).setType(Material.PURPUR_PILLAR);
                }
                world.getBlockAt(cx, y + 4, cz).setType(Material.END_ROD);
            }
            default -> { }
        }
    }

    private Location spot(World world, int cx, int cz, int y, ThreadLocalRandom rng) {
        return new Location(world, cx + rng.nextInt(-5, 6), y + 1, cz + rng.nextInt(-5, 6));
    }

    private WeightedList<Material> surfacePool(String id) {
        WeightedList<Material> pool = new WeightedList<>();
        switch (id) {
            case "wald" -> pool.add(Material.GRASS_BLOCK, 85).add(Material.PODZOL, 10).add(Material.COARSE_DIRT, 5);
            case "wueste" -> pool.add(Material.SAND, 90).add(Material.SANDSTONE, 10);
            case "dschungel" -> pool.add(Material.GRASS_BLOCK, 70).add(Material.PODZOL, 20).add(Material.MOSS_BLOCK, 10);
            case "eis" -> pool.add(Material.SNOW_BLOCK, 70).add(Material.PACKED_ICE, 25).add(Material.BLUE_ICE, 5);
            case "mine" -> pool.add(Material.STONE, 55).add(Material.COAL_ORE, 14).add(Material.IRON_ORE, 12)
                    .add(Material.COPPER_ORE, 10).add(Material.GOLD_ORE, 6).add(Material.DIAMOND_ORE, 3);
            case "vulkan" -> pool.add(Material.BASALT, 45).add(Material.BLACKSTONE, 30).add(Material.MAGMA_BLOCK, 25);
            case "nether" -> pool.add(Material.NETHERRACK, 70).add(Material.SOUL_SAND, 15)
                    .add(Material.NETHER_QUARTZ_ORE, 10).add(Material.NETHER_GOLD_ORE, 5);
            case "end" -> pool.add(Material.END_STONE, 85).add(Material.END_STONE_BRICKS, 10).add(Material.OBSIDIAN, 5);
            case "pilz" -> pool.add(Material.MYCELIUM, 80).add(Material.DIRT, 15).add(Material.RED_MUSHROOM_BLOCK, 5);
            case "ozean" -> pool.add(Material.SAND, 55).add(Material.GRAVEL, 20)
                    .add(Material.PRISMARINE, 15).add(Material.SEA_LANTERN, 10);
            case "kristall" -> pool.add(Material.CALCITE, 50).add(Material.AMETHYST_BLOCK, 30)
                    .add(Material.SMOOTH_BASALT, 15).add(Material.BUDDING_AMETHYST, 5);
            default -> pool.add(Material.GRASS_BLOCK, 1);
        }
        return pool;
    }

    private Material fillerOf(String id) {
        return switch (id) {
            case "wald", "dschungel" -> Material.DIRT;
            case "pilz" -> Material.DIRT;
            case "ozean" -> Material.PRISMARINE;
            case "kristall" -> Material.SMOOTH_BASALT;
            case "wueste" -> Material.SANDSTONE;
            case "eis" -> Material.PACKED_ICE;
            case "mine" -> Material.DEEPSLATE;
            case "vulkan" -> Material.BLACKSTONE;
            case "nether" -> Material.NETHERRACK;
            case "end" -> Material.END_STONE;
            default -> Material.DIRT;
        };
    }

    private Material baseOf(String id) {
        return switch (id) {
            case "vulkan", "nether" -> Material.OBSIDIAN;
            case "end" -> Material.OBSIDIAN;
            default -> Material.STONE;
        };
    }
}
