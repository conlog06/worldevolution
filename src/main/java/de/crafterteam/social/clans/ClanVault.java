package de.crafterteam.social.clans;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.social.SocialPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🏦 Clantresor: 54 Slots, geteilt im Clan.
 * JEDER darf reinlegen – aber NUR Anführer & Offiziere dürfen rausnehmen.
 * Items werden pro Slot als Paper-ItemBytes in MySQL gespeichert (ct_clan_vault).
 */
public final class ClanVault implements Listener {

    /** Marker-Holder: identifiziert Tresor-Inventare eindeutig. */
    public static final class VaultHolder implements InventoryHolder {
        final int clanId;
        Inventory inventory;
        VaultHolder(int clanId) { this.clanId = clanId; }
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }

    private final SocialPlugin plugin;
    private final Map<Integer, Inventory> openVaults = new ConcurrentHashMap<>();

    public ClanVault(SocialPlugin plugin) {
        this.plugin = plugin;
    }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_clan_vault (
                    clan_id INT NOT NULL,
                    slot INT NOT NULL,
                    item_data BLOB NOT NULL,
                    PRIMARY KEY (clan_id, slot)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    /** Öffnet den Tresor (lädt ihn beim ersten Zugriff aus MySQL). */
    public void open(Player player, Clan clan) {
        Inventory cached = openVaults.get(clan.id());
        if (cached != null) {
            player.openInventory(cached);
            return;
        }
        CrafterAPI.database().query(
                "SELECT slot, item_data FROM ct_clan_vault WHERE clan_id = ?", rs -> {
                    Map<Integer, byte[]> items = new ConcurrentHashMap<>();
                    while (rs.next()) items.put(rs.getInt(1), rs.getBytes(2));
                    return items;
                }, clan.id()
        ).thenAccept(items -> plugin.getServer().getScheduler().runTask(plugin.plugin(), () -> {
            VaultHolder holder = new VaultHolder(clan.id());
            Inventory inv = Bukkit.createInventory(holder, 54,
                    Text.mm("<accent><bold>🏦 Clantresor</bold></accent> <dark_gray>┃ <gray>"
                            + clan.name()));
            holder.inventory = inv;
            items.forEach((slot, data) -> {
                try {
                    inv.setItem(slot, ItemStack.deserializeBytes(data));
                } catch (Exception ignored) { }
            });
            openVaults.put(clan.id(), inv);
            if (player.isOnline()) player.openInventory(inv);
        }));
    }

    /* ── Regeln: jeder rein, nur Leader/Offizier raus ── */

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof VaultHolder holder)) return;
        Player player = (Player) event.getWhoClicked();
        Clan clan = plugin.clans().byMember(player.getUniqueId()).orElse(null);
        if (clan == null || clan.id() != holder.clanId) {
            event.setCancelled(true);
            return;
        }
        Clan.Role role = clan.roleOf(player.getUniqueId());
        boolean canTake = role == Clan.Role.LEADER || role == Clan.Role.OFFICER;
        if (canTake) return;

        // Mitglieder: Klicks IM Tresor blockieren (rausnehmen), Reinlegen bleibt erlaubt
        boolean topClick = event.getClickedInventory() != null
                && event.getClickedInventory().getHolder(false) instanceof VaultHolder;
        boolean collect = event.getAction() == org.bukkit.event.inventory.InventoryAction.COLLECT_TO_CURSOR;
        if (topClick || collect) {
            ItemStack current = event.getCurrentItem();
            boolean placing = current == null || current.getType().isAir();
            if (!placing || collect) {
                event.setCancelled(true);
                player.sendMessage(Text.prefixed(
                        "<error>Nur Anführer & Offiziere dürfen aus dem Tresor nehmen!"));
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof VaultHolder holder)) return;
        save(holder.clanId, event.getInventory());
        // Cache freigeben, wenn niemand mehr reinschaut
        if (event.getInventory().getViewers().size() <= 1) {
            openVaults.remove(holder.clanId);
        }
    }

    private void save(int clanId, Inventory inventory) {
        var db = CrafterAPI.database();
        db.update("DELETE FROM ct_clan_vault WHERE clan_id = ?", clanId).thenRun(() -> {
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                ItemStack item = inventory.getItem(slot);
                if (item == null || item.getType().isAir()) continue;
                db.update("INSERT INTO ct_clan_vault (clan_id, slot, item_data) VALUES (?, ?, ?)",
                        clanId, slot, item.serializeAsBytes());
            }
        });
    }
}
