package de.crafterteam.gameplay.city;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;

/**
 * Schutz der Citybuild-Welt:
 * Gebaut werden darf nur auf dem eigenen (oder getrusteten) Grundstück.
 * Straßen und fremde Grundstücke sind geschützt – Besuchen & Handeln bleibt frei.
 */
public final class CityListener implements Listener {

    private final GameplayPlugin plugin;

    public CityListener(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        check(event.getPlayer(), event.getBlock().getLocation(), () -> event.setCancelled(true));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        check(event.getPlayer(), event.getBlock().getLocation(), () -> event.setCancelled(true));
        if (!event.isCancelled() && event.getBlock().getWorld().equals(plugin.cityWorld())) {
            plugin.quests().increment(event.getPlayer(),
                    de.crafterteam.gameplay.quests.QuestManager.Type.PLOT_PLACE, 1);
            plugin.paths().progress().add(event.getPlayer(), de.crafterteam.gameplay.path.CityProgress.Stat.PLACED, 1);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent event) {
        check(event.getPlayer(), event.getBlock().getLocation(), () -> event.setCancelled(true));
    }

    private void check(Player player, Location loc, Runnable cancel) {
        if (!loc.getWorld().equals(plugin.cityWorld())) return;
        if (player.hasPermission("crafterteam.city.bypass")) return;
        if (plugin.plots().canBuild(player.getUniqueId(), loc.getBlockX(), loc.getBlockZ())) return;

        cancel.run();
        player.sendActionBar(Text.mm("<error>Hier hast du kein Baurecht!"));
    }
}
