package de.crafterteam.gameplay.booster;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🚀 Booster-System mit eigener Währung ❖ Kristalle (ct_crystals):
 *  BREAK (Haste I–III) · FLY (Insel+City) · XP (Job-&BP-XP ×1.5/×2/×3)
 *  Jeder Booster läuft 30 Min, Stufe 1/2/3 kostet 10/25/50 ❖.
 *  Kristalle: Boss-Kills +5, Achievements +10, /crystals give (Admin).
 */
public final class BoosterManager {

    public enum Type { BREAK, FLY, XP }
    public record Active(Type type, int tier, long until) {
        public boolean expired() { return System.currentTimeMillis() > until; }
    }

    private final GameplayPlugin plugin;
    private final Map<UUID, Long> crystals = new ConcurrentHashMap<>();
    private final Map<UUID, Map<Type, Active>> active = new ConcurrentHashMap<>();

    public BoosterManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        // Ablauf-Task + Effekt-Refresh
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                Map<Type, Active> mine = active.get(player.getUniqueId());
                if (mine == null) continue;
                mine.values().removeIf(booster -> {
                    if (!booster.expired()) return false;
                    onExpire(player, booster);
                    return true;
                });
                Active breakBooster = mine.get(Type.BREAK);
                if (breakBooster != null) {
                    player.addPotionEffect(new PotionEffect(PotionEffectType.HASTE,
                            140, breakBooster.tier() - 1, true, false));
                }
                // FLY: nur in erlaubten Welten (Stufe 1 Insel · 2 +City · 3 überall)
                Active flyBooster = mine.get(Type.FLY);
                if (flyBooster != null && !player.hasPermission("crafterteam.admin.fly")) {
                    boolean allowed = flyAllowedHere(player);
                    if (player.getAllowFlight() != allowed) {
                        player.setAllowFlight(allowed);
                        if (!allowed) player.setFlying(false);
                    }
                }
            }
        }, 100L, 100L);
    }

    private void onExpire(Player player, Active booster) {
        player.sendMessage(Text.prefixed("<gray>Dein <white>" + booster.type()
                + "</white>-Booster ist abgelaufen."));
        if (booster.type() == Type.FLY && !player.hasPermission("crafterteam.admin.fly")) {
            player.setAllowFlight(false);
            player.setFlying(false);
        }
    }

    public long tierPrice(int tier) { return switch (tier) { case 2 -> 25; case 3 -> 50; default -> 10; }; }
    public long crystalsOf(UUID uuid) { return crystals.getOrDefault(uuid, 0L); }
    public Active activeOf(UUID uuid, Type type) {
        Active booster = active.getOrDefault(uuid, Map.of()).get(type);
        return booster != null && !booster.expired() ? booster : null;
    }

    public double xpMultiplier(Player player) { return xpMultiplier(player.getUniqueId()); }

    /** XP-Multiplikator für Jobs & Battlepass: Stufe 1=1.5x, 2=2x, 3=3x. */
    public double xpMultiplier(UUID uuid) {
        Active booster = activeOf(uuid, Type.XP);
        return booster == null ? 1.0 : switch (booster.tier()) { case 2 -> 2.0; case 3 -> 3.0; default -> 1.5; };
    }

    public boolean flyAllowedHere(Player player) {
        Active booster = activeOf(player.getUniqueId(), Type.FLY);
        if (booster == null) return false;
        var world = player.getWorld();
        return world.equals(plugin.islandWorld())
                || (booster.tier() >= 2 && world.equals(plugin.cityWorld()))
                || booster.tier() >= 3;
    }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_crystals (
                    uuid CHAR(36) PRIMARY KEY, amount BIGINT NOT NULL DEFAULT 0
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        return CrafterAPI.database().query(
                "SELECT amount FROM ct_crystals WHERE uuid = ?",
                rs -> rs.next() ? rs.getLong(1) : 0L, uuid.toString()
        ).thenAccept(amount -> crystals.put(uuid, amount));
    }

    public void unload(UUID uuid) { crystals.remove(uuid); active.remove(uuid); }

    public void addCrystals(UUID uuid, long amount) {
        crystals.merge(uuid, amount, Long::sum);
        CrafterAPI.database().update("""
                INSERT INTO ct_crystals (uuid, amount) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE amount = amount + VALUES(amount)
                """, uuid.toString(), amount);
        Player player = plugin.getServer().getPlayer(uuid);
        if (player != null && amount > 0) {
            player.sendMessage(Text.prefixed("<light_purple>❖ +" + amount + " Kristalle!"));
            plugin.scoreboard().update(player);
        }
    }

    public boolean spend(Player player, long amount) {
        long balance = crystalsOf(player.getUniqueId());
        if (balance < amount) return false;
        crystals.put(player.getUniqueId(), balance - amount);
        CrafterAPI.database().update(
                "UPDATE ct_crystals SET amount = amount - ? WHERE uuid = ?",
                amount, player.getUniqueId().toString());
        plugin.scoreboard().update(player);
        return true;
    }

    public boolean activate(Player player, Type type, int tier) {
        if (activeOf(player.getUniqueId(), type) != null) {
            player.sendMessage(Text.prefixed("<error>Dieser Booster läuft bereits."));
            return false;
        }
        if (!spend(player, tierPrice(tier))) {
            player.sendMessage(Text.prefixed("<error>Nicht genug Kristalle <gray>(❖ "
                    + tierPrice(tier) + ")"));
            return false;
        }
        active.computeIfAbsent(player.getUniqueId(), u -> new ConcurrentHashMap<>())
                .put(type, new Active(type, tier, System.currentTimeMillis() + 30 * 60_000L));
        if (type == Type.FLY) player.setAllowFlight(true);
        player.sendMessage(Text.prefixed("<success>🚀 <white>" + type + " " + "I".repeat(tier)
                + "</white>-Booster aktiv <gray>(30 Min)!"));
        return true;
    }
}
