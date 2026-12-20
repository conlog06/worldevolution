package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 🐎 Stadtpferd ({@code /pferd}): schnelles Leih-Pferd in Spawn-Stadt & Stadtwelt – verschwindet beim Absteigen. */
public final class Mounts implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey key;
    private final Map<UUID, UUID> horses = new ConcurrentHashMap<>();

    public Mounts(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.key = new NamespacedKey(plugin, "city_horse");
    }

    private boolean allowed(World w) {
        Hub hub = features.get(Hub.class);
        return (hub != null && hub.isHub(w)) || w.equals(plugin.cityWorld());
    }

    private void remove(UUID owner) {
        UUID id = horses.remove(owner);
        if (id == null) return;
        Entity e = plugin.getServer().getEntity(id);
        if (e != null) e.remove();
    }

    private void call(Player p) {
        if (!allowed(p.getWorld())) {
            p.sendMessage(Text.prefixed("<error>Das Stadtpferd gibt es nur in der Spawn-Stadt und der Stadtwelt."));
            return;
        }
        if (p.isInsideVehicle()) return;
        remove(p.getUniqueId());
        Horse h = p.getWorld().spawn(p.getLocation(), Horse.class, horse -> {
            horse.setTamed(true);
            horse.setOwner(p);
            horse.setAdult();
            horse.setPersistent(false);
            horse.setInvulnerable(true);
            Horse.Color[] colors = Horse.Color.values();
            horse.setColor(colors[Math.abs(p.getUniqueId().hashCode()) % colors.length]);
            horse.setStyle(Horse.Style.WHITE_DOTS);
            horse.getInventory().setSaddle(new ItemStack(Material.SADDLE));
            var speed = horse.getAttribute(Attribute.MOVEMENT_SPEED);
            if (speed != null) speed.setBaseValue(plugin.getConfig().getDouble("mounts.speed", 0.34));
            var jump = horse.getAttribute(Attribute.JUMP_STRENGTH);
            if (jump != null) jump.setBaseValue(0.8);
            horse.customName(Text.mm("<gold>Stadtpferd von " + p.getName()));
            horse.getPersistentDataContainer().set(key, PersistentDataType.STRING, p.getUniqueId().toString());
        });
        h.addPassenger(p);
        horses.put(p.getUniqueId(), h.getUniqueId());
        p.sendActionBar(Text.mm("<gold>🐎 Absteigen = Pferd geht zurück in den Stall"));
    }

    @EventHandler
    public void onDismount(EntityDismountEvent e) {
        if (!(e.getDismounted() instanceof AbstractHorse h) || !h.getPersistentDataContainer().has(key)) return;
        String owner = h.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (h.getPassengers().isEmpty()) {
                horses.remove(UUID.fromString(owner));
                h.remove();
            }
        }, 2L);
    }

    @EventHandler
    public void onHorseDamage(EntityDamageEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(key)) e.setCancelled(true);
    }

    @EventHandler
    public void onInv(InventoryOpenEvent e) {
        if (e.getInventory().getHolder() instanceof AbstractHorse h && h.getPersistentDataContainer().has(key)) e.setCancelled(true);
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        remove(e.getPlayer().getUniqueId());
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "pferd", List.of("horse", "reittier", "mount"), "Stadtpferd rufen", (p, a) -> call(p));
    }

    public void disable() {
        List.copyOf(horses.keySet()).forEach(this::remove);
    }
}
