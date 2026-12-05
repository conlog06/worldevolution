package de.crafterteam.bank.gui;

import de.crafterteam.bank.BankPlugin;
import de.crafterteam.bank.model.Account;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.PaginatedMenu;
import de.crafterteam.core.text.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;

/** Mitgliederverwaltung eines geteilten Kontos. */
public final class MembersMenu extends PaginatedMenu<Map.Entry<UUID, Account.Role>> {

    public MembersMenu(BankPlugin plugin, Player viewer, Account account) {
        super(viewer,
                "<accent><bold>ʙᴀɴᴋ</bold></accent> <dark_gray>┃ <gray>Mitglieder", 6,
                account.members().entrySet().stream().toList(),
                entry -> {
                    OfflinePlayer member = Bukkit.getOfflinePlayer(entry.getKey());
                    return ItemBuilder.of(Material.PLAYER_HEAD).skull(member)
                            .name("<accent>" + (member.getName() != null ? member.getName() : "Unbekannt"))
                            .lore("<primary>✦ <gray>Rolle <dark_gray>» " + entry.getValue().display,
                                  "", entry.getValue() == Account.Role.OWNER
                                            ? "<gray>Der Inhaber kann nicht entfernt werden."
                                            : "<error>▶ Klicke zum Entfernen")
                            .build();
                },
                (entry, event) -> {
                    if (entry.getValue() == Account.Role.OWNER) return;
                    Player clicker = (Player) event.getWhoClicked();
                    plugin.accounts().removeMember(account, clicker.getUniqueId(), entry.getKey())
                            .thenAccept(ok -> {
                                if (ok) {
                                    clicker.sendMessage(Text.prefixed("<success>Mitglied entfernt."));
                                    plugin.getServer().getScheduler().runTask(plugin.plugin(),
                                            () -> new MembersMenu(plugin, clicker, account).open());
                                }
                            });
                });
    }
}
