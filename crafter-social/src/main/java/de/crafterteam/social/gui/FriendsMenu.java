package de.crafterteam.social.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.PaginatedMenu;
import de.crafterteam.core.text.Text;
import de.crafterteam.social.SocialPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Comparator;
import java.util.UUID;

/** /friend – Freundesliste mit Online-Status. Rechtsklick entfernt. */
public final class FriendsMenu extends PaginatedMenu<UUID> {

    public FriendsMenu(SocialPlugin plugin, Player viewer) {
        super(viewer,
                "<accent><bold>ꜰʀᴇᴜɴᴅᴇ</bold></accent> <dark_gray>┃ <gray>"
                        + plugin.friends().friendsOf(viewer.getUniqueId()).size() + " Freunde", 6,
                plugin.friends().friendsOf(viewer.getUniqueId()).stream()
                        .sorted(Comparator.comparing(uuid -> Bukkit.getPlayer(uuid) == null))
                        .toList(),
                uuid -> {
                    OfflinePlayer friend = Bukkit.getOfflinePlayer(uuid);
                    boolean online = friend.isOnline();
                    return ItemBuilder.of(Material.PLAYER_HEAD).skull(friend)
                            .name((online ? "<success>● " : "<dark_gray>● ") + "<white>"
                                    + (friend.getName() != null ? friend.getName() : "Unbekannt"))
                            .lore("<primary>✦ <gray>Status <dark_gray>» "
                                            + (online ? "<success>Online" : "<gray>Offline"), "",
                                    "<error>▶ Rechtsklick zum Entfernen")
                            .glow(online).build();
                },
                (uuid, event) -> {
                    if (!event.isRightClick()) return;
                    Player clicker = (Player) event.getWhoClicked();
                    plugin.friends().remove(clicker.getUniqueId(), uuid);
                    clicker.sendMessage(Text.prefixed("<gray>Freund entfernt."));
                    new FriendsMenu(plugin, clicker).open();
                });
    }
}
