package de.crafterteam.core.sync;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 🔄 Sync-System: Inventar, Enderchest, XP, Leben & Hunger werden bei jedem
 * Quit in MySQL gespeichert und beim Join angewendet (Multi-Server-ready).
 * Der Spieler sieht die Bestätigung in der HOTBAR (Actionbar).
 * Bonus: Admins können darüber auch OFFLINE-Inventare bearbeiten.
 */
public final class SyncManager implements Listener {

    public record SyncData(ItemStack[] inventory, ItemStack[] enderchest,
                           int xpLevel, float xpProgress, double health, int food) {}

    private final JavaPlugin plugin;

    public SyncManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_sync (
                    uuid CHAR(36) PRIMARY KEY,
                    inv MEDIUMBLOB NULL,
                    ec MEDIUMBLOB NULL,
                    xp_level INT NOT NULL DEFAULT 0,
                    xp_progress FLOAT NOT NULL DEFAULT 0,
                    health DOUBLE NOT NULL DEFAULT 20,
                    food INT NOT NULL DEFAULT 20,
                    updated BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    /* ── Serialisierung (null-sicher) ─────────────── */

    private byte[] serialize(ItemStack[] items) {
        ItemStack[] safe = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            safe[i] = items[i] == null ? ItemStack.empty() : items[i];
        }
        return ItemStack.serializeItemsAsBytes(safe);
    }

    private ItemStack[] deserialize(byte[] data, int size) {
        ItemStack[] result = new ItemStack[size];
        if (data == null) return result;
        try {
            ItemStack[] items = ItemStack.deserializeItemsFromBytes(data);
            for (int i = 0; i < Math.min(size, items.length); i++) {
                result[i] = items[i] != null && !items[i].isEmpty() ? items[i] : null;
            }
        } catch (Exception ignored) { }
        return result;
    }

    /* ── Speichern / Laden ────────────────────────── */

    public void save(Player player) {
        CrafterAPI.database().update("""
                INSERT INTO ct_sync (uuid, inv, ec, xp_level, xp_progress, health, food, updated)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE inv = VALUES(inv), ec = VALUES(ec),
                    xp_level = VALUES(xp_level), xp_progress = VALUES(xp_progress),
                    health = VALUES(health), food = VALUES(food), updated = VALUES(updated)
                """, player.getUniqueId().toString(),
                serialize(player.getInventory().getContents()),
                serialize(player.getEnderChest().getContents()),
                player.getLevel(), player.getExp(), player.getHealth(),
                player.getFoodLevel(), System.currentTimeMillis());
    }

    public CompletableFuture<SyncData> load(UUID uuid) {
        return CrafterAPI.database().query("""
                SELECT inv, ec, xp_level, xp_progress, health, food FROM ct_sync WHERE uuid = ?
                """, rs -> {
            if (!rs.next()) return null;
            return new SyncData(deserialize(rs.getBytes(1), 41),
                    deserialize(rs.getBytes(2), 27),
                    rs.getInt(3), rs.getFloat(4), rs.getDouble(5), rs.getInt(6));
        }, uuid.toString());
    }

    /** Für Offline-Bearbeitung durch Admins: nur Inventar bzw. EC zurückschreiben. */
    public void saveOfflinePart(UUID uuid, String column, ItemStack[] items) {
        CrafterAPI.database().update(
                "UPDATE ct_sync SET " + ("ec".equals(column) ? "ec" : "inv")
                        + " = ?, updated = ? WHERE uuid = ?",
                serialize(items), System.currentTimeMillis(), uuid.toString());
    }

    /* ── Join/Quit ────────────────────────────────── */

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        load(player.getUniqueId()).thenAccept(data ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (data != null) {
                        player.getInventory().setContents(data.inventory());
                        player.getEnderChest().setContents(data.enderchest());
                        player.setLevel(data.xpLevel());
                        player.setExp(Math.min(0.999f, Math.max(0f, data.xpProgress())));
                        var attr = player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                        player.setHealth(Math.min(attr != null ? attr.getValue() : 20,
                                Math.max(0.5, data.health())));
                        player.setFoodLevel(data.food());
                    }
                    // ✔ Bestätigung in der Hotbar (Actionbar)
                    player.sendActionBar(Text.mm(
                            "<success>✔ <gray>Deine Daten wurden <success>synchronisiert</success> <dark_gray>(MySQL)"));
                }));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        save(event.getPlayer());
    }
}
