package de.crafterteam.gameplay.achievements;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** 🏆 Achievements – Bedingungen werden periodisch geprüft, Freischaltung dauerhaft. */
public final class AchievementManager {

    public enum Type { PHASE, LEVEL, THEMES, PLOT, STREAK }
    public record Def(String id, String name, Material icon, Type type, int value, long reward) {}

    private final GameplayPlugin plugin;
    private final List<Def> defs = new ArrayList<>();
    private final Map<UUID, Set<String>> unlocked = new ConcurrentHashMap<>();

    public AchievementManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("achievements");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection a = sec.getConfigurationSection(key);
                if (a == null) continue;
                defs.add(new Def(key, a.getString("name", key),
                        Material.valueOf(a.getString("icon", "PAPER")),
                        Type.valueOf(a.getString("type", "LEVEL")),
                        a.getInt("value", 1), a.getLong("reward", 1000)));
            }
        }
    }

    public List<Def> all() { return defs; }
    public boolean has(UUID uuid, String id) { return unlocked.getOrDefault(uuid, Set.of()).contains(id); }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_achievements (
                    uuid CHAR(36) NOT NULL,
                    achievement VARCHAR(32) NOT NULL,
                    ts BIGINT NOT NULL,
                    PRIMARY KEY (uuid, achievement)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        return CrafterAPI.database().query(
                "SELECT achievement FROM ct_achievements WHERE uuid = ?", rs -> {
                    Set<String> set = ConcurrentHashMap.newKeySet();
                    while (rs.next()) set.add(rs.getString(1));
                    return set;
                }, uuid.toString()).thenAccept(set -> unlocked.put(uuid, set));
    }

    public void unload(UUID uuid) { unlocked.remove(uuid); }

    /** Prüft alle Bedingungen und schaltet Neues frei (läuft im Check-Task). */
    public void check(Player player) {
        UUID uuid = player.getUniqueId();
        Set<String> mine = unlocked.computeIfAbsent(uuid, u -> ConcurrentHashMap.newKeySet());
        var island = plugin.islands().byOwner(uuid);

        for (Def def : defs) {
            if (mine.contains(def.id())) continue;
            boolean met = switch (def.type()) {
                case PHASE -> island.map(i -> i.phase() >= def.value()).orElse(false);
                case LEVEL -> island.map(i -> i.level() >= def.value()).orElse(false);
                case THEMES -> island.map(i -> i.themes().size() >= def.value()).orElse(false);
                case PLOT -> plugin.plots().byOwner(uuid).isPresent();
                case STREAK -> plugin.rewards().stateOf(uuid).streak() >= def.value();
            };
            if (!met) continue;
            mine.add(def.id());
            CrafterAPI.database().update(
                    "INSERT IGNORE INTO ct_achievements (uuid, achievement, ts) VALUES (?, ?, ?)",
                    uuid.toString(), def.id(), System.currentTimeMillis());
            CrafterAPI.economy().ifPresent(eco -> eco.deposit(uuid, def.reward()));
            plugin.boosters().addCrystals(uuid, 10);
            plugin.getServer().broadcast(Text.prefixed("<gold>🏆 <primary>" + player.getName()
                    + "</primary> <gray>hat das Achievement " + def.name() + " <gray>freigeschaltet!"));
        }
    }
}
