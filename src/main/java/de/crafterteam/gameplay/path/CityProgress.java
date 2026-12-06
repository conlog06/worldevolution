package de.crafterteam.gameplay.path;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🏙 Stadt-Meilensteine: Citybuild-Starter schalten Skyblock nicht nur mit Geld frei, sondern über
 * Meilensteine (Grundstück ausbauen, bauen, in den Farmwelten abbauen & jagen, im Shop verdienen, einen Boss besiegen).
 * Fortschritt pro Profil in {@code ct_city_progress}, gebündelt geschrieben. Konfiguration: {@code paths.skyblock.milestones}.
 */
public final class CityProgress implements Listener {

    public enum Stat { PLOT_LEVEL, PLACED, MINED, MOBS, SOLD, BOSSES }

    public record Milestone(String id, Stat stat, long amount, String name, String icon) {}

    private final GameplayPlugin plugin;
    private final List<Milestone> milestones = new ArrayList<>();
    /** islandId → (Stat → Wert) */
    private final Map<Integer, Map<Stat, Long>> stats = new ConcurrentHashMap<>();

    public CityProgress(GameplayPlugin plugin) {
        this.plugin = plugin;
        load();
    }

    private void load() {
        milestones.clear();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("paths.skyblock.milestones");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection m = sec.getConfigurationSection(id);
            if (m == null) continue;
            try {
                milestones.add(new Milestone(id, Stat.valueOf(m.getString("stat", "PLACED").toUpperCase()),
                        Math.max(1, m.getLong("amount", 1)), m.getString("name", id), m.getString("icon", "PAPER")));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Meilenstein " + id + ": unbekannter stat " + m.getString("stat"));
            }
        }
    }

    public List<Milestone> milestones() {
        return milestones;
    }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_city_progress (
                    island_id INT NOT NULL,
                    stat VARCHAR(24) NOT NULL,
                    value BIGINT NOT NULL DEFAULT 0,
                    PRIMARY KEY (island_id, stat)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    /** Fortschritt eines Profils laden (beim Join / Profilwechsel). */
    public CompletableFuture<Void> load(int islandId) {
        if (stats.containsKey(islandId)) return CompletableFuture.completedFuture(null);
        return CrafterAPI.database().query("SELECT stat, value FROM ct_city_progress WHERE island_id = ?", rs -> {
            Map<Stat, Long> map = new ConcurrentHashMap<>();
            while (rs.next()) {
                try {
                    map.put(Stat.valueOf(rs.getString(1)), rs.getLong(2));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return map;
        }, islandId).thenAccept(map -> stats.putIfAbsent(islandId, map)).exceptionally(ex -> null);
    }

    public long value(Island island, Stat stat) {
        if (stat == Stat.PLOT_LEVEL) {
            return plugin.plots().byIsland(island.id()).map(p -> (long) p.sizeIndex() + 1).orElse(0L);
        }
        return stats.getOrDefault(island.id(), Map.of()).getOrDefault(stat, 0L);
    }

    public boolean done(Island island, Milestone m) {
        return value(island, m.stat()) >= m.amount();
    }

    public boolean allDone(Island island) {
        for (Milestone m : milestones) if (!done(island, m)) return false;
        return true;
    }

    public int doneCount(Island island) {
        int n = 0;
        for (Milestone m : milestones) if (done(island, m)) n++;
        return n;
    }

    /** Zählt nur für Citybuild-Starter, die Skyblock noch nicht haben. */
    public void add(Player player, Stat stat, long amount) {
        if (amount <= 0) return;
        Optional<Island> opt = plugin.islands().byOwner(player.getUniqueId());
        if (opt.isEmpty() || opt.get().skyUnlocked()) return;
        Island island = opt.get();
        Map<Stat, Long> map = stats.get(island.id());
        if (map == null) { // noch nicht geladen → laden, dieser Zähler zählt dann ab dem nächsten Mal
            load(island.id());
            return;
        }
        // vor dem Erhöhen merken, welche Meilensteine schon fertig waren
        List<Milestone> before = milestones.stream().filter(m -> m.stat() == stat && done(island, m)).toList();
        long value = map.merge(stat, amount, Long::sum);
        CrafterAPI.database().deferUpdate("city:" + island.id() + ":" + stat,
                "INSERT INTO ct_city_progress (island_id, stat, value) VALUES (?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE value = VALUES(value)", island.id(), stat.name(), value);
        for (Milestone m : milestones) {
            if (m.stat() == stat && !before.contains(m) && done(island, m)) announce(player, island, m);
        }
    }

    /** Grundstück vergrößert → Meilenstein prüfen. */
    public void onPlotUpgrade(Player player) {
        plugin.islands().byOwner(player.getUniqueId()).filter(i -> !i.skyUnlocked()).ifPresent(island -> {
            for (Milestone m : milestones) {
                if (m.stat() == Stat.PLOT_LEVEL && value(island, Stat.PLOT_LEVEL) == m.amount()) announce(player, island, m);
            }
        });
    }

    private void announce(Player player, Island island, Milestone m) {
        player.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"), Sound.Source.MASTER, 1f, 1.2f));
        player.sendMessage(Text.prefixed("<gold>🏙 Meilenstein geschafft: <white>" + m.name()
                + " <dark_gray>(<white>" + doneCount(island) + "/" + milestones.size() + "<dark_gray>)"));
        if (allDone(island)) {
            player.sendMessage(Text.prefixed("<aqua>☁ Alle Meilensteine geschafft! <gray>Schalte Skyblock frei: <primary>/skyblock"));
        }
    }

    /* ── Zähler ───────────────────────────────────── */

    private boolean farmWorld(World w) {
        return w != null && (w.equals(plugin.wildWorld()) || w.equals(plugin.wildNether())
                || w.equals(plugin.wildEnd()) || w.equals(plugin.aetherWorld()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (farmWorld(event.getBlock().getWorld())) add(event.getPlayer(), Stat.MINED, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer != null && event.getEntity() instanceof Monster && farmWorld(event.getEntity().getWorld())) {
            add(killer, Stat.MOBS, 1);
        }
    }
}
