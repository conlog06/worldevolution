package de.crafterteam.gameplay.battlepass;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🎫 Battlepass: 50 Level, Free- & Premium-Track.
 * XP-Quellen: OneBlock (+2), LuckyBlock (+10), Quest (+50), Job-Level-Up (+25).
 * Premium: im /rangshop oder per /bp buy kaufbar.
 */
public final class BattlepassManager {

    public static final class State {
        int xp;
        boolean premium;
        final Set<String> claimed = ConcurrentHashMap.newKeySet(); // "level:TRACK"
        public boolean premium() { return premium; }
    }

    private final GameplayPlugin plugin;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();

    public BattlepassManager(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    public int maxLevel() { return plugin.getConfig().getInt("battlepass.max-level", 50); }
    public int xpPerLevel() { return plugin.getConfig().getInt("battlepass.xp-per-level", 500); }
    public long premiumPrice() { return plugin.getConfig().getLong("battlepass.premium-price", 500_000); }

    public State stateOf(UUID uuid) { return states.computeIfAbsent(uuid, u -> new State()); }
    public int levelOf(UUID uuid) { return Math.min(maxLevel(), stateOf(uuid).xp / xpPerLevel() + 1); }
    public int xpIntoLevel(UUID uuid) { return stateOf(uuid).xp % xpPerLevel(); }

    /* ── Belohnungs-Formel ────────────────────────── */

    public String rewardText(int level, boolean premium) {
        String symbol = CrafterAPI.economy().map(e -> e.symbol()).orElse("⛁");
        long money = level * (premium ? 400L : 200L);
        String text = String.format("%,d %s", money, symbol);
        if (level % 10 == 0) text += premium ? " + Mythic-Key" : " + Epic-Key";
        else if (level % 5 == 0) text += premium ? " + Epic-Key" : " + Common-Key";
        return text;
    }

    private void payReward(Player player, int level, boolean premium) {
        CrafterAPI.economy().ifPresent(eco ->
                eco.deposit(player.getUniqueId(), level * (premium ? 400L : 200L)));
        String crateId = level % 10 == 0 ? (premium ? "mythic" : "epic")
                : level % 5 == 0 ? (premium ? "epic" : "common") : null;
        if (crateId != null) {
            var crate = plugin.crates().byId(crateId);
            if (crate != null) plugin.crates().giveKey(player, crate, 1);
        }
    }

    /* ── Persistenz ───────────────────────────────── */

    public CompletableFuture<Void> createTables() {
        var db = CrafterAPI.database();
        return db.update("""
                CREATE TABLE IF NOT EXISTS ct_battlepass (
                    uuid CHAR(36) PRIMARY KEY,
                    xp INT NOT NULL DEFAULT 0,
                    premium TINYINT NOT NULL DEFAULT 0
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_bp_claims (
                    uuid CHAR(36) NOT NULL,
                    level INT NOT NULL,
                    track VARCHAR(8) NOT NULL,
                    PRIMARY KEY (uuid, level, track)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        var db = CrafterAPI.database();
        return db.query("SELECT xp, premium FROM ct_battlepass WHERE uuid = ?",
                rs -> {
                    State state = new State();
                    if (rs.next()) {
                        state.xp = rs.getInt(1);
                        state.premium = rs.getBoolean(2);
                    }
                    return state;
                }, uuid.toString()
        ).thenCompose(state -> {
            states.put(uuid, state);
            return db.query("SELECT level, track FROM ct_bp_claims WHERE uuid = ?", rs -> {
                while (rs.next()) state.claimed.add(rs.getInt(1) + ":" + rs.getString(2));
                return null;
            }, uuid.toString());
        }).thenApply(x -> null);
    }

    public void unload(UUID uuid) { states.remove(uuid); }

    private void persist(UUID uuid) {
        State state = stateOf(uuid);
        CrafterAPI.database().deferUpdate("bp:" + uuid, """
                INSERT INTO ct_battlepass (uuid, xp, premium) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE xp = VALUES(xp), premium = VALUES(premium)
                """, uuid.toString(), state.xp, state.premium);
    }

    /* ── Aktionen ─────────────────────────────────── */

    public void addXp(Player player, int amount) {
        if (player.hasPermission("crafterteam.premium.bpboost")) {
            amount = (int) Math.ceil(amount * 1.25);
        }
        amount = (int) Math.ceil(amount * plugin.boosters().xpMultiplier(player.getUniqueId()));
        State state = stateOf(player.getUniqueId());
        int before = levelOf(player.getUniqueId());
        state.xp = Math.min(maxLevel() * xpPerLevel(), state.xp + amount);
        persist(player.getUniqueId());
        int after = levelOf(player.getUniqueId());
        if (after > before) {
            player.sendMessage(Text.prefixed("<success>🎫 Battlepass-Level <white>" + after
                    + "</white> erreicht! <gray>Belohnung im <primary>/bp</primary> abholen."));
        }
    }

    public boolean buyPremium(Player player) {
        State state = stateOf(player.getUniqueId());
        if (state.premium) {
            player.sendMessage(Text.prefixed("<error>Du hast den Premium-Pass bereits."));
            return false;
        }
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null || !eco.withdraw(player.getUniqueId(), premiumPrice())) {
            player.sendMessage(Text.prefixed("<error>Nicht genug Coins <gray>("
                    + (eco == null ? "?" : eco.format(premiumPrice())) + ")"));
            return false;
        }
        state.premium = true;
        persist(player.getUniqueId());
        plugin.getServer().broadcast(Text.prefixed("<gold>🎫 <primary>" + player.getName()
                + "</primary> <gray>hat den <gold>Premium-Battlepass</gold> <gray>gekauft!"));
        return true;
    }

    public boolean claim(Player player, int level, boolean premiumTrack) {
        State state = stateOf(player.getUniqueId());
        if (levelOf(player.getUniqueId()) < level) return false;
        if (premiumTrack && !state.premium) return false;
        String key = level + ":" + (premiumTrack ? "PREMIUM" : "FREE");
        if (!state.claimed.add(key)) return false;
        CrafterAPI.database().update(
                "INSERT IGNORE INTO ct_bp_claims (uuid, level, track) VALUES (?, ?, ?)",
                player.getUniqueId().toString(), level, premiumTrack ? "PREMIUM" : "FREE");
        payReward(player, level, premiumTrack);
        return true;
    }

    public boolean claimed(UUID uuid, int level, boolean premiumTrack) {
        return stateOf(uuid).claimed.contains(level + ":" + (premiumTrack ? "PREMIUM" : "FREE"));
    }
}
