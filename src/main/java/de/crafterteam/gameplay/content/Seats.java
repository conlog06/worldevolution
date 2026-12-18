package de.crafterteam.gameplay.content;

import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

/** 🪑 Sitzen auf Treppen & Stufen (Rechtsklick mit leerer Hand) – in der Spawn-Stadt und der Stadtwelt. */
public final class Seats implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey seatKey;

    public Seats(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.seatKey = new NamespacedKey(plugin, "seat");
    }

    private boolean allowedWorld(org.bukkit.World w) {
        Hub hub = features.get(Hub.class);
        return (hub != null && hub.isHub(w)) || w.equals(plugin.cityWorld());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getItem() != null) return;
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        if (b == null || p.isSneaking() || p.isInsideVehicle() || !allowedWorld(b.getWorld())) return;
        boolean stairs = b.getBlockData() instanceof Stairs st && st.getHalf() == Bisected.Half.BOTTOM;
        boolean slab = b.getBlockData() instanceof Slab sl && sl.getType() == Slab.Type.BOTTOM;
        if (!stairs && !slab) return;
        if (!b.getRelative(0, 1, 0).getType().isAir() || p.getLocation().distanceSquared(b.getLocation().add(0.5, 0.5, 0.5)) > 9) return;
        e.setCancelled(true);
        Location at = b.getLocation().add(0.5, 0.3, 0.5);
        if (b.getBlockData() instanceof Stairs st) {
            // Blick weg von der Lehne
            at.setYaw(switch (st.getFacing()) {
                case NORTH -> 0f;
                case SOUTH -> 180f;
                case WEST -> -90f;
                default -> 90f;
            });
        } else {
            at.setYaw(p.getLocation().getYaw());
        }
        ArmorStand seat = b.getWorld().spawn(at.clone().subtract(0, 0.0, 0), ArmorStand.class, a -> {
            a.setInvisible(true);
            a.setMarker(true);
            a.setSmall(true);
            a.setGravity(false);
            a.setInvulnerable(true);
            a.setPersistent(false);
            a.getPersistentDataContainer().set(seatKey, PersistentDataType.BYTE, (byte) 1);
        });
        seat.addPassenger(p);
    }

    @EventHandler
    public void onDismount(EntityDismountEvent e) {
        Entity seat = e.getDismounted();
        if (!seat.getPersistentDataContainer().has(seatKey)) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            seat.remove();
            if (e.getEntity() instanceof Player p && p.isOnline()) p.teleport(p.getLocation().add(0, 0.6, 0));
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Entity v = e.getPlayer().getVehicle();
        if (v != null && v.getPersistentDataContainer().has(seatKey)) v.remove();
    }

    @Override
    public void enable() {
        // verwaiste Sitze nach Abstürzen entfernen
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (var w : plugin.getServer().getWorlds()) {
                if (!allowedWorld(w)) continue;
                for (ArmorStand a : w.getEntitiesByClass(ArmorStand.class)) {
                    if (a.getPersistentDataContainer().has(seatKey) && a.getPassengers().isEmpty()) a.remove();
                }
            }
        }, 20L * 30, 20L * 30);
    }
}
