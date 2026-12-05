package de.crafterteam.gameplay.homes;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** 🏠 Home-System: benannte Homes in jeder Welt, Limit per Rang, alles in MySQL. */
public final class HomeManager {

    public record Home(String name, String world, double x, double y, double z,
                       float yaw, float pitch) {
        public Location location() {
            World bukkitWorld = Bukkit.getWorld(world);
            return bukkitWorld == null ? null : new Location(bukkitWorld, x, y, z, yaw, pitch);
        }
    }

    private final GameplayPlugin plugin;
    private final Map<UUID, Map<String, Home>> homes = new ConcurrentHashMap<>();

    public HomeManager(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    public int maxHomes(Player player) {
        if (player.hasPermission("crafterteam.premium.homes")) {
            return plugin.getConfig().getInt("homes.premium", 6);
        }
        return plugin.getConfig().getInt("homes.default", 3);
    }

    public Map<String, Home> homesOf(UUID uuid) {
        return homes.getOrDefault(uuid, Map.of());
    }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_homes (
                    uuid CHAR(36) NOT NULL,
                    name VARCHAR(24) NOT NULL,
                    world VARCHAR(48) NOT NULL,
                    x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL,
                    yaw FLOAT NOT NULL, pitch FLOAT NOT NULL,
                    PRIMARY KEY (uuid, name)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        return CrafterAPI.database().query(
                "SELECT name, world, x, y, z, yaw, pitch FROM ct_homes WHERE uuid = ?", rs -> {
                    Map<String, Home> map = new ConcurrentHashMap<>();
                    while (rs.next()) {
                        map.put(rs.getString(1).toLowerCase(), new Home(rs.getString(1),
                                rs.getString(2), rs.getDouble(3), rs.getDouble(4),
                                rs.getDouble(5), rs.getFloat(6), rs.getFloat(7)));
                    }
                    return map;
                }, uuid.toString()).thenAccept(map -> homes.put(uuid, map));
    }

    public void unload(UUID uuid) { homes.remove(uuid); }

    public void set(Player player, String name) {
        Map<String, Home> mine = homes.computeIfAbsent(player.getUniqueId(),
                u -> new ConcurrentHashMap<>());
        boolean isNew = !mine.containsKey(name.toLowerCase());
        if (isNew && mine.size() >= maxHomes(player)) {
            player.sendMessage(Text.prefixed("<error>Home-Limit erreicht <gray>("
                    + maxHomes(player) + ") – lösche eins im <primary>/home</primary>-GUI."));
            return;
        }
        Location loc = player.getLocation();
        Home home = new Home(name, loc.getWorld().getName(), loc.getX(), loc.getY(),
                loc.getZ(), loc.getYaw(), loc.getPitch());
        mine.put(name.toLowerCase(), home);
        CrafterAPI.database().update("""
                INSERT INTO ct_homes (uuid, name, world, x, y, z, yaw, pitch)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE world = VALUES(world), x = VALUES(x), y = VALUES(y),
                    z = VALUES(z), yaw = VALUES(yaw), pitch = VALUES(pitch)
                """, player.getUniqueId().toString(), name, home.world(),
                home.x(), home.y(), home.z(), home.yaw(), home.pitch());
        player.sendMessage(Text.prefixed("<success>Home <white>" + name
                + "</white> " + (isNew ? "gesetzt!" : "aktualisiert!")));
    }

    public void delete(Player player, String name) {
        Map<String, Home> mine = homes.getOrDefault(player.getUniqueId(), Map.of());
        if (mine.remove(name.toLowerCase()) == null) {
            player.sendMessage(Text.prefixed("<error>Home nicht gefunden."));
            return;
        }
        CrafterAPI.database().update("DELETE FROM ct_homes WHERE uuid = ? AND name = ?",
                player.getUniqueId().toString(), name);
        player.sendMessage(Text.prefixed("<gray>Home <white>" + name + "</white> gelöscht."));
    }

    public void teleport(Player player, Home home) {
        Location loc = home.location();
        if (loc == null) {
            player.sendMessage(Text.prefixed("<error>Die Welt dieses Homes existiert nicht mehr."));
            return;
        }
        player.teleportAsync(loc);
        player.sendMessage(Text.prefixed("<success>🏠 Willkommen bei <white>" + home.name() + "</white>!"));
    }
}
