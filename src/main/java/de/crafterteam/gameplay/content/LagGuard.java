package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockRedstoneEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * 🧹 Lag-Schutz:
 * <ul>
 *   <li>Herumliegende Items werden regelmäßig entfernt – mit Vorwarnung (60 s / 10 s), frische Drops (&lt; 1 min) bleiben</li>
 *   <li>Trichter-Limit pro Chunk</li>
 *   <li>Redstone-Bremse: Chunks mit zu vielen Redstone-Updates pro Sekunde werden kurz gedrosselt</li>
 * </ul>
 */
public final class LagGuard implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Map<Long, Integer> redstone = new HashMap<>();
    private final Map<Long, Long> throttled = new HashMap<>();

    public LagGuard(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
    }

    /** Eindeutig je Welt & Chunk, ohne den Chunk selbst anzufassen (Redstone feuert tausendfach) */
    private static long key(World w, int cx, int cz) {
        return (((long) w.getUID().hashCode()) << 44) ^ ((cx & 0x3FFFFFL) << 22) ^ (cz & 0x3FFFFFL);
    }

    private static long key(Chunk c) {
        return key(c.getWorld(), c.getX(), c.getZ());
    }

    @Override
    public void enable() {
        int minutes = plugin.getConfig().getInt("lag-guard.clear-minutes", 15);
        if (minutes > 0) {
            long period = 20L * 60 * minutes;
            plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
                if (!worthIt()) return;
                plugin.getServer().broadcast(Text.prefixed("<yellow>🧹 Herumliegende Items werden in <white>60 Sekunden</white> entfernt!"));
                plugin.getServer().getScheduler().runTaskLater(plugin, () ->
                        plugin.getServer().broadcast(Text.prefixed("<yellow>🧹 Items werden in <white>10 Sekunden</white> entfernt!")), 20L * 50);
                plugin.getServer().getScheduler().runTaskLater(plugin, this::clear, 20L * 60);
            }, period, period);
        }
        // Redstone-Zähler jede Sekunde zurücksetzen
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            int limit = plugin.getConfig().getInt("lag-guard.redstone-per-second", 600);
            long now = System.currentTimeMillis();
            redstone.forEach((k, v) -> {
                if (v > limit && !throttled.containsKey(k)) throttled.put(k, now + 10_000);
            });
            redstone.clear();
            throttled.values().removeIf(t -> t < now);
        }, 20L, 20L);
    }

    /** Älter als 1 Minute und kein Deko-/Ausstellungsstück */
    private static boolean clearable(Item it) {
        return it.getTicksLived() >= 20 * 60 && !it.isUnlimitedLifetime() && it.getPickupDelay() < 1000;
    }

    /** Lohnt sich das Aufräumen? Unter X Items bleibt der Chat still */
    private boolean worthIt() {
        int min = plugin.getConfig().getInt("lag-guard.min-items", 150), n = 0;
        for (World w : plugin.getServer().getWorlds()) n += w.getEntitiesByClass(Item.class).size();
        return n >= min;
    }

    private void clear() {
        int items = 0, orbs = 0;
        for (World w : plugin.getServer().getWorlds()) {
            for (Item it : w.getEntitiesByClass(Item.class)) {
                if (!clearable(it) || it.customName() != null || plugin.customItems().idOf(it.getItemStack()) != null) continue;
                it.remove();
                items++;
            }
            for (ExperienceOrb o : w.getEntitiesByClass(ExperienceOrb.class)) {
                if (o.getTicksLived() < 20 * 60) continue;
                o.remove();
                orbs++;
            }
        }
        plugin.getServer().broadcast(Text.prefixed("<green>🧹 " + items + " Items" + (orbs > 0 ? " & " + orbs + " XP-Kugeln" : "") + " entfernt."));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Material m = e.getBlockPlaced().getType();
        if (m != Material.HOPPER && m != Material.OBSERVER && m != Material.PISTON && m != Material.STICKY_PISTON) return;
        if (e.getPlayer().hasPermission("crafterteam.lag.bypass")) return;
        int limit = plugin.getConfig().getInt("lag-guard." + (m == Material.HOPPER ? "hoppers" : m == Material.OBSERVER ? "observers" : "pistons") + "-per-chunk",
                m == Material.HOPPER ? 32 : 48);
        int n = 0;
        if (m == Material.HOPPER) {
            for (BlockState s : e.getBlockPlaced().getChunk().getTileEntities(b -> b.getType() == Material.HOPPER, false)) n++;
        } else {
            Chunk c = e.getBlockPlaced().getChunk();
            var snap = c.getChunkSnapshot(false, false, false);
            int y0 = Math.max(c.getWorld().getMinHeight(), e.getBlockPlaced().getY() - 48), y1 = Math.min(c.getWorld().getMaxHeight() - 1, e.getBlockPlaced().getY() + 48);
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = y0; y <= y1; y++) {
                Material t = snap.getBlockType(x, y, z);
                if (t == m || (m == Material.PISTON && t == Material.STICKY_PISTON) || (m == Material.STICKY_PISTON && t == Material.PISTON)) n++;
            }
        }
        if (n > limit) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(Text.mm("<red>🧹 Limit erreicht: max. " + limit + " " + m.name().toLowerCase().replace('_', ' ') + " pro Chunk."));
        }
    }

    @EventHandler
    public void onRedstone(BlockRedstoneEvent e) {
        long k = key(e.getBlock().getWorld(), e.getBlock().getX() >> 4, e.getBlock().getZ() >> 4);
        if (throttled.containsKey(k)) {
            e.setNewCurrent(0);
            return;
        }
        redstone.merge(k, 1, Integer::sum);
    }

    /** Für /perf: Anzahl gedrosselter Redstone-Chunks */
    public int throttledChunks() {
        return throttled.size();
    }
}
