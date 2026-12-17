package de.crafterteam.gameplay.path;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Sperrt Farmwelt, Nether, End & Aether für ALLE Wege (Warps, Playerwarps, /rtp, /tpa, Homes, Portale …),
 * solange das aktive Profil kein Citybuild-Grundstück hat. Bypass: crafterteam.farmworlds.bypass
 */
public final class FarmWorldGuard implements Listener {

    private final GameplayPlugin plugin;

    public FarmWorldGuard(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isFarmWorld(World w) {
        return w != null && (w.equals(plugin.wildWorld()) || w.equals(plugin.wildNether())
                || w.equals(plugin.wildEnd()) || w.equals(plugin.aetherWorld()));
    }

    /** Darf der Spieler in die Farmwelten? (gleiche Regel wie das Welten-Menü) */
    public boolean allowed(Player p) {
        return !plugin.getConfig().getBoolean("wild.require-plot", true)
                || p.hasPermission("crafterteam.farmworlds.bypass")
                || plugin.plots().byOwner(p.getUniqueId()).isPresent();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getTo() == null) return;
        World to = event.getTo().getWorld();
        if (!isFarmWorld(to)) return;
        // Zwischen Farmwelten (z. B. aus dem Aether fallen) immer erlaubt
        if (isFarmWorld(event.getFrom().getWorld())) return;
        Player p = event.getPlayer();
        if (allowed(p)) return;
        event.setCancelled(true);
        p.sendMessage(Text.prefixed("<error>🔒 Farmwelt, Nether, End & Aether öffnen erst mit deinem Citybuild-Grundstück. <gray>(/city)"));
    }
}
