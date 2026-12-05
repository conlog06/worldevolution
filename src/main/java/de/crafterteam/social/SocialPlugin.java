package de.crafterteam.social;

import de.crafterteam.social.clans.ClanManager;
import de.crafterteam.social.friends.FriendManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.List;

/**
 * CrafterSocial – Freunde & Clans mit GUI (Lobby-kompatibel: nur Core nötig).
 * Erstellt automatisch Clanbanken, wenn CrafterBank installiert ist.
 */
public final class SocialPlugin extends de.crafterteam.core.module.Module implements Listener {

    public SocialPlugin(org.bukkit.plugin.java.JavaPlugin plugin) {
        super(plugin, "Social", "social.yml", "CrafterSocial");
    }

    private FriendManager friends;
    private ClanManager clans;
    private de.crafterteam.social.clans.ClanVault vault;

    @Override
    public void onLoad() {
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(SocialCommands.friend(this),
                    "Freundesystem", List.of("freund", "friends"));
            event.registrar().register(SocialCommands.msg(this),
                    "Private Nachricht", java.util.List.of("tell", "w"));
            event.registrar().register(SocialCommands.reply(this),
                    "Antworten", java.util.List.of());
            event.registrar().register(SocialCommands.clan(this),
                    "Clansystem", List.of());
        });
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.friends = new FriendManager();
        this.clans = new ClanManager(this);
        this.vault = new de.crafterteam.social.clans.ClanVault(this);

        friends.createTables()
                .thenCompose(v -> clans.createTables())
                .thenCompose(v -> clans.loadAll())
                .exceptionally(ex -> {
                    getLogger().severe("Social-Tabellen konnten nicht erstellt werden: " + ex.getMessage());
                    return null;
                });

        getServer().getPluginManager().registerEvents(this, plugin());
        getServer().getPluginManager().registerEvents(vault, plugin());
        vault.createTables();
        getLogger().info("CrafterSocial aktiviert – Freunde & Clans bereit.");
    }

    private void notifyFriends(org.bukkit.entity.Player player, boolean joined) {
        for (var friendId : friends().friendsOf(player.getUniqueId())) {
            var friend = getServer().getPlayer(friendId);
            if (friend != null) {
                friend.sendMessage(de.crafterteam.core.text.Text.prefixed(
                        (joined ? "<success>● " : "<gray>○ ") + "<primary>" + player.getName()
                        + "</primary> <gray>ist jetzt " + (joined ? "online" : "offline")
                        + " <dark_gray>(Freund)"));
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        friends.load(event.getPlayer().getUniqueId()).thenRun(() ->
                getServer().getScheduler().runTask(plugin(), () -> {
                    if (event.getPlayer().isOnline()) notifyFriends(event.getPlayer(), true);
                }));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        notifyFriends(event.getPlayer(), false);
        friends.unload(event.getPlayer().getUniqueId());
    }

    public FriendManager friends() { return friends; }
    public ClanManager clans() { return clans; }
    public de.crafterteam.social.clans.ClanVault vault() { return vault; }
}
