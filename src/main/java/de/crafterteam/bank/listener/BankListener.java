package de.crafterteam.bank.listener;

import de.crafterteam.bank.BankPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class BankListener implements Listener {

    private final BankPlugin plugin;

    public BankListener(BankPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var uuid = event.getPlayer().getUniqueId();
        plugin.wallet().load(uuid);
        plugin.accounts().load(uuid);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        var uuid = event.getPlayer().getUniqueId();
        plugin.wallet().unload(uuid);
        plugin.accounts().unload(uuid);
    }
}
