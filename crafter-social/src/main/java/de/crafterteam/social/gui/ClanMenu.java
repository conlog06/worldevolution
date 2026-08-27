package de.crafterteam.social.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.social.SocialPlugin;
import de.crafterteam.social.clans.Clan;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /clan – Clan-Übersicht: Info, Mitglieder, Clanbank. */
public final class ClanMenu extends Menu {

    private static final int[] MEMBER_SLOTS = {28, 29, 30, 31, 32, 33, 34};

    private final SocialPlugin plugin;
    private final Clan clan;

    public ClanMenu(SocialPlugin plugin, Player viewer, Clan clan) {
        super(viewer, "<accent><bold>ᴄʟᴀɴ</bold></accent> <dark_gray>┃ <gray>[" + clan.tag() + "] " + clan.name(), 6);
        this.plugin = plugin;
        this.clan = clan;
    }

    @Override
    protected void build() {
        border();

        item(4, ItemBuilder.of(Material.WHITE_BANNER)
                .name("<accent><bold>[" + clan.tag() + "] " + clan.name() + "</bold></accent>")
                .lore("<primary>✦ <gray>Mitglieder <dark_gray>» <white>" + clan.members().size()
                                + " <dark_gray>/ <white>" + plugin.getConfig().getInt("clans.max-members", 10),
                        "<primary>✦ <gray>Deine Rolle <dark_gray>» "
                                + clan.roleOf(viewer.getUniqueId()).display,
                        "", "<gray>Einladen <dark_gray>» <primary>/clan invite [Spieler]")
                .glow(true).build());

        button(20, ItemBuilder.of(Material.GOLD_BLOCK)
                        .name("<accent><bold>Clanbank</bold></accent>")
                        .lore("<gray>Das gemeinsame Konto eures Clans.",
                                "<gray>Alle Mitglieder haben Zugriff.", "",
                                "<primary>▶ Klicke für die Bank").build(),
                e -> {
                    viewer.closeInventory();
                    viewer.performCommand("bank");
                });

        button(24, ItemBuilder.of(Material.OAK_DOOR)
                        .name("<error><bold>Clan verlassen</bold></error>")
                        .lore(clan.leader().equals(viewer.getUniqueId())
                                        ? "<error>Als Anführer löst du den Clan damit AUF!"
                                        : "<gray>Du verlässt den Clan.",
                                "", "<primary>▶ Klicke zum Bestätigen").build(),
                e -> {
                    plugin.clans().leave(viewer.getUniqueId());
                    viewer.closeInventory();
                    viewer.sendMessage(Text.prefixed("<gray>Du hast den Clan verlassen."));
                });

        List<Map.Entry<UUID, Clan.Role>> members = clan.members().entrySet().stream()
                .sorted((a, b) -> a.getValue().compareTo(b.getValue()))
                .toList();
        for (int i = 0; i < members.size() && i < MEMBER_SLOTS.length; i++) {
            var entry = members.get(i);
            var member = Bukkit.getOfflinePlayer(entry.getKey());
            boolean online = member.isOnline();
            item(MEMBER_SLOTS[i], ItemBuilder.of(Material.PLAYER_HEAD).skull(member)
                    .name((online ? "<success>● " : "<dark_gray>● ") + "<white>"
                            + (member.getName() != null ? member.getName() : "Unbekannt"))
                    .lore("<primary>✦ <gray>Rolle <dark_gray>» " + entry.getValue().display)
                    .glow(online).build());
        }

        // 🏦 Clantresor
        button(47, de.crafterteam.core.gui.ItemBuilder.of(org.bukkit.Material.ENDER_CHEST)
                        .name("<accent><bold>🏦 Clantresor</bold></accent>")
                        .lore("<gray>Geteilter Lager-Platz (54 Slots).",
                              "<gray>Jeder legt rein <dark_gray>» <gray>nur",
                              "<gray>Anführer & Offiziere nehmen raus!", "",
                              "<primary>▶ Klicke").build(),
                e -> {
                    viewer.closeInventory();
                    viewer.performCommand("clan vault");
                });

        closeButton(49);
        fill();
    }
}
