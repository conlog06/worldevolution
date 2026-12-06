package de.crafterteam.gameplay.path;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Profilwechsel ist kein Knopfdruck mehr (config {@code profiles.switch}):
 * <ul>
 *   <li>Abklingzeit zwischen zwei Wechseln (Standard 60 min, gespeichert in {@code ct_profile_switch})</li>
 *   <li>Mindest-Spielzeit auf dem aktuellen Profil (Standard 20 min seit dem letzten Wechsel)</li>
 *   <li>Kosten (Coins) – das Zielprofil muss nicht abgeschlossen sein, aber der Wechsel kostet</li>
 *   <li>5 s stillstehen (Bewegung/Schaden bricht ab)</li>
 * </ul>
 */
public final class ProfileSwitch {

    private final GameplayPlugin plugin;
    /** uuid → Zeitpunkt des letzten Wechsels */
    private final Map<UUID, Long> lastSwitch = new ConcurrentHashMap<>();
    /** uuid → Online-Spielzeit (ms) seit dem letzten Wechsel */
    private final Map<UUID, Long> played = new ConcurrentHashMap<>();
    private final Map<UUID, Long> joined = new ConcurrentHashMap<>();
    private final Set<UUID> warming = ConcurrentHashMap.newKeySet();

    public ProfileSwitch(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    private long cfg(String key, long def) {
        return plugin.getConfig().getLong("profiles.switch." + key, def);
    }

    public void createTable() {
        CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_profile_switch (
                    uuid CHAR(36) NOT NULL PRIMARY KEY,
                    last_switch BIGINT NOT NULL DEFAULT 0,
                    played BIGINT NOT NULL DEFAULT 0
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).exceptionally(ex -> 0);
    }

    public void onJoin(UUID uuid) {
        joined.put(uuid, System.currentTimeMillis());
        CrafterAPI.database().query("SELECT last_switch, played FROM ct_profile_switch WHERE uuid = ?",
                rs -> rs.next() ? new long[]{rs.getLong(1), rs.getLong(2)} : null, uuid.toString())
                .thenAccept(row -> {
                    if (row == null) return;
                    lastSwitch.put(uuid, row[0]);
                    played.merge(uuid, row[1], Long::sum);
                }).exceptionally(ex -> null);
    }

    public void onQuit(UUID uuid) {
        Long start = joined.remove(uuid);
        if (start != null) played.merge(uuid, System.currentTimeMillis() - start, Long::sum);
        persist(uuid);
        played.remove(uuid);
        lastSwitch.remove(uuid);
        warming.remove(uuid);
    }

    private long playedNow(UUID uuid) {
        long p = played.getOrDefault(uuid, 0L);
        Long start = joined.get(uuid);
        return start == null ? p : p + System.currentTimeMillis() - start;
    }

    private void persist(UUID uuid) {
        CrafterAPI.database().deferUpdate("switch:" + uuid,
                "INSERT INTO ct_profile_switch (uuid, last_switch, played) VALUES (?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE last_switch = VALUES(last_switch), played = VALUES(played)",
                uuid.toString(), lastSwitch.getOrDefault(uuid, 0L), playedNow(uuid));
    }

    /** Was fehlt noch? null = Wechsel erlaubt. */
    public String blocker(Player player) {
        if (player.hasPermission("crafterteam.profiles.bypass")) return null;
        UUID uuid = player.getUniqueId();
        long cooldown = cfg("cooldown-minutes", 60) * 60_000;
        long since = System.currentTimeMillis() - lastSwitch.getOrDefault(uuid, 0L);
        if (since < cooldown) return "Abklingzeit: noch " + ((cooldown - since) / 60_000 + 1) + " min";
        long need = cfg("min-playtime-minutes", 20) * 60_000;
        if (lastSwitch.containsKey(uuid) && playedNow(uuid) < need) {
            return "Spiele noch " + ((need - playedNow(uuid)) / 60_000 + 1) + " min auf diesem Profil";
        }
        long cost = cfg("cost", 5000);
        if (cost > 0 && !CrafterAPI.economy().map(e -> e.has(uuid, cost)).orElse(true)) {
            return "Wechsel kostet " + CrafterAPI.economy().map(e -> e.format(cost)).orElse(String.valueOf(cost));
        }
        return null;
    }

    public long cost() {
        return cfg("cost", 5000);
    }

    /** Wechsel anfragen: prüfen, 5 s stillstehen, bezahlen, wechseln. */
    public void request(Player player, Island target) {
        String blocked = blocker(player);
        if (blocked != null) {
            player.sendMessage(Text.prefixed("<error>Profilwechsel nicht möglich: <gray>" + blocked));
            return;
        }
        if (!warming.add(player.getUniqueId())) return;
        Location start = player.getLocation().clone();
        double health = player.getHealth();
        int seconds = (int) cfg("warmup-seconds", 5);
        new org.bukkit.scheduler.BukkitRunnable() {
            int left = seconds;

            @Override
            public void run() {
                if (!player.isOnline() || player.getLocation().distanceSquared(start) > 0.5 || player.getHealth() < health) {
                    warming.remove(player.getUniqueId());
                    if (player.isOnline()) player.sendActionBar(Text.mm("<error>✖ Profilwechsel abgebrochen"));
                    cancel();
                    return;
                }
                if (left > 0) {
                    player.showTitle(Title.title(Text.mm("<accent>" + target.name()),
                            Text.mm("<gray>Wechsel in <white>" + left + "s <dark_gray>– nicht bewegen"),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ZERO)));
                    left--;
                    return;
                }
                warming.remove(player.getUniqueId());
                cancel();
                long cost = cost();
                if (cost > 0 && !player.hasPermission("crafterteam.profiles.bypass")
                        && !CrafterAPI.economy().map(e -> e.withdraw(player.getUniqueId(), cost)).orElse(true)) {
                    player.sendMessage(Text.prefixed("<error>Nicht genug Coins für den Wechsel."));
                    return;
                }
                lastSwitch.put(player.getUniqueId(), System.currentTimeMillis());
                played.put(player.getUniqueId(), 0L);
                joined.put(player.getUniqueId(), System.currentTimeMillis());
                persist(player.getUniqueId());
                plugin.islands().switchTo(player, target, true);
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }
}
