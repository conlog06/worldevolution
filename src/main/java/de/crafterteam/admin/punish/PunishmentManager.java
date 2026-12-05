package de.crafterteam.admin.punish;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * 🔨 Bansystem: BAN / TEMPBAN / IPBAN / MUTE mit MySQL (ct_punishments),
 * IP-Tracking für /alts (ct_ips), Login-Check und Chat-Mute – Zeiten in Berlin-Zeit.
 */
public final class PunishmentManager implements Listener {

    public record Punishment(int id, String uuid, String ip, String type, String reason,
                             String admin, long created, long expires, boolean active) {
        public boolean expired() { return expires > 0 && System.currentTimeMillis() > expires; }
    }

    private static final SimpleDateFormat BERLIN = new SimpleDateFormat("dd.MM.yyyy HH:mm");
    static { BERLIN.setTimeZone(TimeZone.getTimeZone("Europe/Berlin")); }

    private final JavaPlugin plugin;
    private final Map<UUID, Punishment> muteCache = new HashMap<>();

    public PunishmentManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public static String formatTime(long ts) { return BERLIN.format(new Date(ts)); }

    /** "30d", "2h", "45m", "perma" → Ablauf-Timestamp (0 = permanent). */
    public static long parseDuration(String input) {
        if (input == null || input.equalsIgnoreCase("perma")) return 0;
        long millis = 0;
        long number = 0;
        for (char c : input.toCharArray()) {
            if (Character.isDigit(c)) {
                number = number * 10 + (c - '0');
            } else {
                millis += switch (Character.toLowerCase(c)) {
                    case 'd' -> number * 86_400_000L;
                    case 'h' -> number * 3_600_000L;
                    case 'm' -> number * 60_000L;
                    default -> 0;
                };
                number = 0;
            }
        }
        return millis <= 0 ? 0 : System.currentTimeMillis() + millis;
    }

    public CompletableFuture<Void> createTables() {
        var db = CrafterAPI.database();
        return db.update("""
                CREATE TABLE IF NOT EXISTS ct_punishments (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    uuid CHAR(36) NULL,
                    ip VARCHAR(45) NULL,
                    type VARCHAR(8) NOT NULL,
                    reason VARCHAR(128) NOT NULL,
                    admin VARCHAR(16) NOT NULL,
                    created BIGINT NOT NULL,
                    expires BIGINT NOT NULL DEFAULT 0,
                    active TINYINT NOT NULL DEFAULT 1
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_ips (
                    uuid CHAR(36) NOT NULL,
                    ip VARCHAR(45) NOT NULL,
                    last BIGINT NOT NULL,
                    PRIMARY KEY (uuid, ip)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenApply(i -> null);
    }

    /* ── Strafen verhängen / aufheben ─────────────── */

    public void punish(String adminName, UUID targetUuid, String targetIp, String type,
                       String reason, long expires) {
        CrafterAPI.database().update("""
                INSERT INTO ct_punishments (uuid, ip, type, reason, admin, created, expires)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, targetUuid == null ? null : targetUuid.toString(), targetIp, type,
                reason, adminName, System.currentTimeMillis(), expires);

        if (targetUuid != null) {
            Player online = Bukkit.getPlayer(targetUuid);
            if (online != null) {
                if (type.equals("MUTE")) {
                    muteCache.put(targetUuid, new Punishment(0, targetUuid.toString(), null,
                            type, reason, adminName, System.currentTimeMillis(), expires, true));
                    online.sendMessage(banScreen("GEMUTET", reason, expires));
                } else {
                    plugin.getServer().getScheduler().runTask(plugin, () ->
                            online.kick(banScreen("GEBANNT", reason, expires)));
                }
            }
        }
        Bukkit.broadcast(Text.prefixed("<red>🔨 <white>" + adminName
                + " <gray>hat eine Strafe verhängt: <white>" + type
                + " <dark_gray>(" + reason + ")"), "crafterteam.anticheat.alerts");
    }

    public CompletableFuture<Integer> pardon(UUID uuid, String type) {
        muteCache.remove(uuid);
        return CrafterAPI.database().update(
                "UPDATE ct_punishments SET active = 0 WHERE uuid = ? AND type IN (?, 'TEMPBAN') AND active = 1",
                uuid.toString(), type);
    }

    public CompletableFuture<Integer> pardonIp(String ip) {
        return CrafterAPI.database().update(
                "UPDATE ct_punishments SET active = 0 WHERE ip = ? AND type = 'IPBAN' AND active = 1", ip);
    }

    public CompletableFuture<List<Punishment>> history(UUID uuid) {
        return CrafterAPI.database().query("""
                SELECT id, uuid, ip, type, reason, admin, created, expires, active
                FROM ct_punishments WHERE uuid = ? ORDER BY id DESC LIMIT 45
                """, rs -> {
            List<Punishment> list = new ArrayList<>();
            while (rs.next()) {
                list.add(new Punishment(rs.getInt(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getLong(7), rs.getLong(8), rs.getBoolean(9)));
            }
            return list;
        }, uuid.toString());
    }

    /** /alts: alle Accounts, die dieselben IPs benutzt haben. */
    public CompletableFuture<List<String>> alts(UUID uuid) {
        return CrafterAPI.database().query("""
                SELECT DISTINCT other.uuid FROM ct_ips own
                JOIN ct_ips other ON own.ip = other.ip AND other.uuid != own.uuid
                WHERE own.uuid = ?
                """, rs -> {
            List<String> names = new ArrayList<>();
            while (rs.next()) {
                String name = Bukkit.getOfflinePlayer(UUID.fromString(rs.getString(1))).getName();
                names.add(name != null ? name : rs.getString(1).substring(0, 8));
            }
            return names;
        }, uuid.toString());
    }

    private Component banScreen(String title, String reason, long expires) {
        return Text.mm("<newline><red><bold>⛔ DU WURDEST " + title + "</bold></red><newline><newline>"
                + "<gray>Grund <dark_gray>» <white>" + reason + "<newline>"
                + "<gray>Bis <dark_gray>» <white>"
                + (expires == 0 ? "<red>PERMANENT" : formatTime(expires) + " Uhr (Berlin)")
                + "<newline><newline><gray>Entbannungsantrag <dark_gray>» <aqua>discord.crafterteam.de");
    }

    /* ── Login-Check + IP-Tracking + Mute ─────────── */

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        String ip = event.getAddress().getHostAddress();
        try {
            Punishment ban = CrafterAPI.database().query("""
                    SELECT id, uuid, ip, type, reason, admin, created, expires, active
                    FROM ct_punishments
                    WHERE active = 1 AND type IN ('BAN','TEMPBAN','IPBAN')
                      AND (uuid = ? OR ip = ?)
                    ORDER BY id DESC LIMIT 1
                    """, rs -> rs.next() ? new Punishment(rs.getInt(1), rs.getString(2),
                    rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                    rs.getLong(7), rs.getLong(8), rs.getBoolean(9)) : null,
                    event.getUniqueId().toString(), ip).get();
            if (ban != null) {
                if (ban.expired()) {
                    CrafterAPI.database().update(
                            "UPDATE ct_punishments SET active = 0 WHERE id = ?", ban.id());
                } else {
                    event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                            banScreen("GEBANNT", ban.reason(), ban.expires()));
                }
            }
        } catch (Exception ignored) { }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        String ip = event.getPlayer().getAddress() == null ? "?"
                : event.getPlayer().getAddress().getAddress().getHostAddress();
        CrafterAPI.database().update("""
                INSERT INTO ct_ips (uuid, ip, last) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE last = VALUES(last)
                """, event.getPlayer().getUniqueId().toString(), ip, System.currentTimeMillis());
        CrafterAPI.database().query("""
                SELECT id, uuid, ip, type, reason, admin, created, expires, active
                FROM ct_punishments WHERE uuid = ? AND type = 'MUTE' AND active = 1
                ORDER BY id DESC LIMIT 1
                """, rs -> rs.next() ? new Punishment(rs.getInt(1), rs.getString(2),
                rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getLong(7), rs.getLong(8), rs.getBoolean(9)) : null,
                event.getPlayer().getUniqueId().toString()
        ).thenAccept(mute -> {
            if (mute != null && !mute.expired()) {
                muteCache.put(event.getPlayer().getUniqueId(), mute);
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Punishment mute = muteCache.get(event.getPlayer().getUniqueId());
        if (mute == null) return;
        if (mute.expired()) {
            muteCache.remove(event.getPlayer().getUniqueId());
            return;
        }
        event.setCancelled(true);
        event.getPlayer().sendMessage(Text.prefixed("<error>Du bist gemutet! <gray>Grund: <white>"
                + mute.reason() + " <dark_gray>(bis "
                + (mute.expires() == 0 ? "PERMANENT" : formatTime(mute.expires())) + ")"));
    }

    public void unmuteCache(UUID uuid) { muteCache.remove(uuid); }
}
