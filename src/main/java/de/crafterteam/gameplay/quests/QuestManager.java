package de.crafterteam.gameplay.quests;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Daily Quests – täglich zurückgesetzt, Fortschritt in der Datenbank.
 * Typen: ONEBLOCK_BREAK, LUCKY_OPEN, PLOT_PLACE (leicht erweiterbar).
 */
public final class QuestManager {

    public enum Type { ONEBLOCK_BREAK, LUCKY_OPEN, PLOT_PLACE }

    public record QuestDef(String id, String name, Material icon, Type type, int target, long reward) {}

    /** Fortschritt eines Spielers für eine Quest (heute). */
    public static final class Progress {
        int value;
        boolean claimed;
        public int value() { return value; }
        public boolean claimed() { return claimed; }
    }

    private final GameplayPlugin plugin;
    private final List<QuestDef> quests = new ArrayList<>();
    private final Map<UUID, Map<String, Progress>> progress = new ConcurrentHashMap<>();

    public QuestManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        quests.clear();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("quests.daily");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection q = sec.getConfigurationSection(key);
            if (q == null) continue;
            quests.add(new QuestDef(key,
                    q.getString("name", key),
                    Material.valueOf(q.getString("icon", "PAPER")),
                    Type.valueOf(q.getString("type", "ONEBLOCK_BREAK")),
                    q.getInt("target", 10),
                    q.getLong("reward", 1000)));
        }
    }

    public List<QuestDef> all() { return quests; }

    private static String today() { return LocalDate.now().toString(); }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_quest_progress (
                    uuid CHAR(36) NOT NULL,
                    quest_id VARCHAR(32) NOT NULL,
                    qdate CHAR(10) NOT NULL,
                    progress INT NOT NULL DEFAULT 0,
                    claimed TINYINT NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, quest_id, qdate)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        return CrafterAPI.database().query(
                "SELECT quest_id, progress, claimed FROM ct_quest_progress WHERE uuid = ? AND qdate = ?",
                rs -> {
                    Map<String, Progress> map = new ConcurrentHashMap<>();
                    while (rs.next()) {
                        Progress p = new Progress();
                        p.value = rs.getInt(2);
                        p.claimed = rs.getBoolean(3);
                        map.put(rs.getString(1), p);
                    }
                    return map;
                }, uuid.toString(), today()
        ).thenAccept(map -> progress.put(uuid, map));
    }

    public void unload(UUID uuid) {
        progress.remove(uuid);
    }

    public Progress progressOf(UUID uuid, QuestDef quest) {
        return progress.computeIfAbsent(uuid, u -> new ConcurrentHashMap<>())
                .computeIfAbsent(quest.id(), q -> new Progress());
    }

    /** Von den Gameplay-Hooks aufgerufen. */
    public void increment(Player player, Type type, int amount) {
        for (QuestDef quest : quests) {
            if (quest.type() != type) continue;
            Progress p = progressOf(player.getUniqueId(), quest);
            if (p.claimed || p.value >= quest.target()) continue;
            p.value = Math.min(quest.target(), p.value + amount);
            persist(player.getUniqueId(), quest, p);
            if (p.value >= quest.target()) {
                player.sendMessage(Text.prefixed("<success>Quest abgeschlossen: " + quest.name()
                        + " <gray>– hol dir die Belohnung im <primary>/menu</primary>!"));
            }
        }
    }

    public boolean claim(Player player, QuestDef quest) {
        Progress p = progressOf(player.getUniqueId(), quest);
        if (p.claimed || p.value < quest.target()) return false;
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) return false;
        p.claimed = true;
        eco.deposit(player.getUniqueId(), quest.reward());
        persist(player.getUniqueId(), quest, p);
        player.sendMessage(Text.prefixed("<success>Belohnung erhalten: <white>+"
                + eco.format(quest.reward())));
        plugin.battlepass().addXp(player, 50);
        return true;
    }

    private void persist(UUID uuid, QuestDef quest, Progress p) {
        CrafterAPI.database().deferUpdate("quest:" + uuid + ":" + quest.id(), """
                INSERT INTO ct_quest_progress (uuid, quest_id, qdate, progress, claimed)
                VALUES (?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE progress = VALUES(progress), claimed = VALUES(claimed)
                """, uuid.toString(), quest.id(), today(), p.value, p.claimed);
    }

    /** Fortschrittsbalken für GUIs, z. B. ▰▰▰▱▱▱▱▱ */
    public static String bar(int value, int target) {
        int filled = target == 0 ? 8 : (int) Math.round(8.0 * value / target);
        return "<success>" + "▰".repeat(filled) + "<dark_gray>" + "▱".repeat(8 - filled);
    }
}
