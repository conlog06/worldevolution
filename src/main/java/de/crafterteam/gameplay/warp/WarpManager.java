package de.crafterteam.gameplay.warp;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** 🌀 Server-Warps (Admin) + Playerwarps mit Besuchen & ⭐-Bewertungen. */
public final class WarpManager {

    public record Warp(String name, String world, double x, double y, double z, float yaw, float pitch) {
        public Location location() {
            var w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z, yaw, pitch);
        }
    }

    public record PlayerWarp(int id, UUID owner, String name, String world, double x, double y,
                             double z, float yaw, float pitch, int visits,
                             double avgStars, int ratings) {
        public Location location() {
            var w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z, yaw, pitch);
        }
        public String starBar() {
            int full = (int) Math.round(avgStars);
            return "<gold>" + "★".repeat(full) + "<dark_gray>" + "★".repeat(5 - full);
        }
    }

    private final GameplayPlugin plugin;
    private final Map<String, Warp> warps = new ConcurrentHashMap<>();

    public WarpManager(GameplayPlugin plugin) { this.plugin = plugin; }

    public Collection<Warp> warps() { return warps.values(); }
    public Warp byName(String name) { return warps.get(name.toLowerCase()); }

    public CompletableFuture<Void> createTables() {
        var db = CrafterAPI.database();
        return db.update("""
                CREATE TABLE IF NOT EXISTS ct_warps (
                    name VARCHAR(24) PRIMARY KEY, world VARCHAR(48) NOT NULL,
                    x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL,
                    yaw FLOAT NOT NULL, pitch FLOAT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_pwarps (
                    id INT AUTO_INCREMENT PRIMARY KEY, owner CHAR(36) NOT NULL,
                    name VARCHAR(24) NOT NULL UNIQUE, world VARCHAR(48) NOT NULL,
                    x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL,
                    yaw FLOAT NOT NULL, pitch FLOAT NOT NULL,
                    visits INT NOT NULL DEFAULT 0, created BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_pwarp_ratings (
                    pwarp_id INT NOT NULL, uuid CHAR(36) NOT NULL, stars INT NOT NULL,
                    PRIMARY KEY (pwarp_id, uuid)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenCompose(i -> loadWarps());
    }

    private CompletableFuture<Void> loadWarps() {
        return CrafterAPI.database().query(
                "SELECT name, world, x, y, z, yaw, pitch FROM ct_warps", rs -> {
                    warps.clear();
                    while (rs.next()) {
                        warps.put(rs.getString(1).toLowerCase(), new Warp(rs.getString(1),
                                rs.getString(2), rs.getDouble(3), rs.getDouble(4),
                                rs.getDouble(5), rs.getFloat(6), rs.getFloat(7)));
                    }
                    return null;
                }).thenApply(x -> null);
    }

    public void setWarp(Player admin, String name) {
        Location l = admin.getLocation();
        warps.put(name.toLowerCase(), new Warp(name, l.getWorld().getName(),
                l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch()));
        CrafterAPI.database().update("""
                INSERT INTO ct_warps (name, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y),
                    z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)
                """, name, l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
        admin.sendMessage(Text.prefixed("<success>Warp <white>" + name + "</white> gesetzt."));
    }

    /** Warp ohne Spieler setzen (automatische Einrichtung). */
    public void setWarpAt(String name, Location l) {
        warps.put(name.toLowerCase(), new Warp(name, l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch()));
        CrafterAPI.database().update("""
                insert into ct_warps (name, world, x, y, z, yaw, pitch) values (?, ?, ?, ?, ?, ?, ?)
                on duplicate key update world=values(world), x=values(x), y=values(y), z=values(z), yaw=values(yaw), pitch=values(pitch)
                """, name, l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
    }

    public void delWarp(Player admin, String name) {
        warps.remove(name.toLowerCase());
        CrafterAPI.database().update("DELETE FROM ct_warps WHERE name = ?", name);
        admin.sendMessage(Text.prefixed("<gray>Warp <white>" + name + "</white> gelöscht."));
    }

    /* ── Playerwarps ──────────────────────────────── */

    public CompletableFuture<List<PlayerWarp>> playerWarps() {
        return CrafterAPI.database().query("""
                SELECT p.id, p.owner, p.name, p.world, p.x, p.y, p.z, p.yaw, p.pitch, p.visits,
                       COALESCE(AVG(r.stars), 0), COUNT(r.stars)
                FROM ct_pwarps p LEFT JOIN ct_pwarp_ratings r ON r.pwarp_id = p.id
                GROUP BY p.id ORDER BY AVG(r.stars) DESC, p.visits DESC
                """, rs -> {
            List<PlayerWarp> list = new ArrayList<>();
            while (rs.next()) {
                list.add(new PlayerWarp(rs.getInt(1), UUID.fromString(rs.getString(2)),
                        rs.getString(3), rs.getString(4), rs.getDouble(5), rs.getDouble(6),
                        rs.getDouble(7), rs.getFloat(8), rs.getFloat(9), rs.getInt(10),
                        rs.getDouble(11), rs.getInt(12)));
            }
            return list;
        });
    }

    public void createPlayerWarp(Player owner, String name) {
        Location l = owner.getLocation();
        CrafterAPI.database().query(
                "SELECT COUNT(*) FROM ct_pwarps WHERE owner = ?",
                rs -> { rs.next(); return rs.getInt(1); }, owner.getUniqueId().toString()
        ).thenAccept(count -> {
            int max = owner.hasPermission("crafterteam.premium") ? 2 : 1;
            if (count >= max) {
                owner.sendMessage(Text.prefixed("<error>Max. " + max + " Playerwarp(s)! "
                        + "<gray>Löschen: <primary>/pwarp delete [Name]"));
                return;
            }
            CrafterAPI.database().update("""
                    INSERT IGNORE INTO ct_pwarps (owner, name, world, x, y, z, yaw, pitch, created)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, owner.getUniqueId().toString(), name, l.getWorld().getName(),
                    l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch(), System.currentTimeMillis())
                    .thenAccept(rows -> owner.sendMessage(rows > 0
                            ? Text.prefixed("<success>Playerwarp <white>" + name + "</white> erstellt!")
                            : Text.prefixed("<error>Name bereits vergeben.")));
        });
    }

    public void deletePlayerWarp(Player owner, String name) {
        CrafterAPI.database().update(
                "DELETE FROM ct_pwarps WHERE owner = ? AND name = ?",
                owner.getUniqueId().toString(), name
        ).thenAccept(rows -> owner.sendMessage(rows > 0
                ? Text.prefixed("<gray>Playerwarp gelöscht.")
                : Text.prefixed("<error>Nicht gefunden (oder nicht deiner).")));
    }

    public void visit(Player player, PlayerWarp warp) {
        Location loc = warp.location();
        if (loc == null) {
            player.sendMessage(Text.prefixed("<error>Welt nicht verfügbar."));
            return;
        }
        CrafterAPI.database().update("UPDATE ct_pwarps SET visits = visits + 1 WHERE id = ?", warp.id());
        player.teleportAsync(loc);
        player.sendMessage(Text.prefixed("<success>🌀 Besuch bei <white>" + warp.name() + "</white>!"));
    }

    public void rate(Player player, PlayerWarp warp, int stars) {
        if (warp.owner().equals(player.getUniqueId())) {
            player.sendMessage(Text.prefixed("<error>Den eigenen Warp kannst du nicht bewerten."));
            return;
        }
        CrafterAPI.database().update("""
                INSERT INTO ct_pwarp_ratings (pwarp_id, uuid, stars) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE stars = VALUES(stars)
                """, warp.id(), player.getUniqueId().toString(), stars);
        player.sendMessage(Text.prefixed("<success>Bewertet: <gold>" + "★".repeat(stars)));
    }
}
