package de.crafterteam.admin;

import de.crafterteam.core.api.CrafterAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/** Schreibt Offline-Inventar-Bearbeitungen und Rüstungs-Edits beim Schließen zurück. */
public final class OfflineEditListener implements Listener {

    public static final class OfflineHolder implements InventoryHolder {
        public final UUID target;
        public final String column;
        public Inventory inventory;
        public OfflineHolder(UUID target, String column) { this.target = target; this.column = column; }
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }

    public static final class ArmorHolder implements InventoryHolder {
        public final UUID target;
        public Inventory inventory;
        public ArmorHolder(UUID target) { this.target = target; }
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder(false) instanceof OfflineHolder holder) {
            ItemStack[] items = new ItemStack[holder.column.equals("ec") ? 27 : 41];
            for (int i = 0; i < Math.min(items.length, event.getInventory().getSize()); i++) {
                items[i] = event.getInventory().getItem(i);
            }
            CrafterAPI.sync().saveOfflinePart(holder.target, holder.column, items);
        } else if (event.getInventory().getHolder(false) instanceof ArmorHolder holder) {
            Player target = Bukkit.getPlayer(holder.target);
            if (target == null) return;
            var inv = event.getInventory();
            target.getInventory().setHelmet(inv.getItem(0));
            target.getInventory().setChestplate(inv.getItem(1));
            target.getInventory().setLeggings(inv.getItem(2));
            target.getInventory().setBoots(inv.getItem(3));
            target.getInventory().setItemInOffHand(inv.getItem(5));
        }
    }
}
