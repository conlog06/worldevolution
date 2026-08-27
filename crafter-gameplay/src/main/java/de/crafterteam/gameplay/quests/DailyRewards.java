package de.crafterteam.gameplay.quests;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Daily Rewards: tägliche Belohnung mit Streak-Bonus.
 * Streak läuft weiter, wenn gestern abgeholt wurde – sonst Reset auf Tag 1.
 */
public final class DailyRewards {

    public static final class State {
        long lastClaim; // epoch millis, 0 = nie
        int streak;
        public int streak() { return streak; }
    }

    private final GameplayPlugin plugin;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();

    public DailyRewards(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_daily (
                    uuid CHAR(36) PRIMARY KEY,
                    last_claim BIGINT NOT NULL DEFAULT 0,
                    streak INT NOT NULL DEFAULT 0
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        return CrafterAPI.database().query(
                "SELECT last_claim, streak FROM ct_daily WHERE uuid = ?",
                rs -> {
                    State state = new State();
                    if (rs.next()) {
                        state.lastClaim = rs.getLong(1);
                        state.streak = rs.getInt(2);
                    }
                    return state;
                }, uuid.toString()
        ).thenAccept(state -> states.put(uuid, state));
    }

    public void unload(UUID uuid) {
        states.remove(uuid);
    }

    public State stateOf(UUID uuid) {
        return states.computeIfAbsent(uuid, u -> new State());
    }

    private static LocalDate dateOf(long millis) {
        return java.time.Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    public boolean canClaim(UUID uuid) {
        State state = stateOf(uuid);
        return state.lastClaim == 0 || dateOf(state.lastClaim).isBefore(LocalDate.now());
    }

    /** Belohnung für den NÄCHSTEN Claim (mit aktuellem Streak). */
    public long nextReward(UUID uuid) {
        State state = stateOf(uuid);
        int nextStreak = nextStreak(state);
        long base = plugin.getConfig().getLong("rewards.daily.base", 500);
        long perStreak = plugin.getConfig().getLong("rewards.daily.per-streak", 250);
        int cap = plugin.getConfig().getInt("rewards.daily.max-streak-bonus", 7);
        return base + perStreak * Math.min(nextStreak - 1, cap - 1);
    }

    private int nextStreak(State state) {
        if (state.lastClaim == 0) return 1;
        LocalDate last = dateOf(state.lastClaim);
        if (last.equals(LocalDate.now().minusDays(1))) return state.streak + 1;
        if (last.equals(LocalDate.now())) return state.streak;
        return 1;
    }

    public boolean claim(Player player) {
        UUID uuid = player.getUniqueId();
        if (!canClaim(uuid)) return false;
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) return false;

        State state = stateOf(uuid);
        long reward = nextReward(uuid);
        if (player.hasPermission("crafterteam.premium.daily2x")) reward *= 2;
        plugin.boosters().addCrystals(uuid, 1);
        state.streak = nextStreak(state);
        state.lastClaim = System.currentTimeMillis();

        eco.deposit(uuid, reward);
        CrafterAPI.database().update("""
                INSERT INTO ct_daily (uuid, last_claim, streak) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE last_claim = VALUES(last_claim), streak = VALUES(streak)
                """, uuid.toString(), state.lastClaim, state.streak);

        player.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"),
                Sound.Source.MASTER, 1f, 1.3f));
        player.sendMessage(Text.prefixed("<success>Daily Reward abgeholt: <white>+" + eco.format(reward)
                + " <gray>(Streak: <primary>Tag " + state.streak + "</primary>)"));
        return true;
    }
}
