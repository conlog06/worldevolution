package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.PaginatedMenu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.auction.AuctionManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** 🏛 Auktionshaus – paginierte Übersicht, Kaufen/Abbrechen per Klick. */
public final class AuctionMenu extends PaginatedMenu<AuctionManager.Auction> {

    public AuctionMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer,
                "<accent><bold>ᴀᴜᴋᴛɪᴏɴꜱʜᴀᴜꜱ</bold></accent> <dark_gray>┃ <gray>"
                        + plugin.auctions().browsable(viewer.getUniqueId()).size() + " Angebote", 6,
                plugin.auctions().browsable(viewer.getUniqueId()),
                auction -> render(plugin, viewer, auction),
                (auction, event) -> {
                    Player clicker = (Player) event.getWhoClicked();
                    boolean own = auction.seller.equals(clicker.getUniqueId());
                    if (own) {
                        plugin.auctions().cancel(clicker, auction.id);
                        new AuctionMenu(plugin, clicker).open();
                        return;
                    }
                    switch (plugin.auctions().buy(clicker, auction.id)) {
                        case OK -> new AuctionMenu(plugin, clicker).open();
                        case NO_MONEY -> clicker.sendMessage(Text.prefixed("<error>Nicht genug Bargeld."));
                        case GONE -> {
                            clicker.sendMessage(Text.prefixed("<error>Diese Auktion ist schon weg."));
                            new AuctionMenu(plugin, clicker).open();
                        }
                        case EXPIRED -> clicker.sendMessage(Text.prefixed("<error>Diese Auktion ist abgelaufen."));
                        default -> { }
                    }
                });
    }

    private static ItemStack render(GameplayPlugin plugin, Player viewer, AuctionManager.Auction auction) {
        String symbol = CrafterAPI.economy().map(e -> e.symbol()).orElse("⛁");
        boolean own = auction.seller.equals(viewer.getUniqueId());
        String sellerName = Bukkit.getOfflinePlayer(auction.seller).getName();
        long hoursLeft = Math.max(0, (auction.expiresAt - System.currentTimeMillis()) / 3_600_000L);

        ItemStack display = auction.item.clone();
        ItemMeta meta = display.getItemMeta();
        if (meta != null) {
            List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            lore.add(Text.item(""));
            lore.add(Text.item("<primary>✦ <gray>Preis <dark_gray>» <white>"
                    + String.format("%,d", auction.price) + " " + symbol));
            lore.add(Text.item("<primary>✦ <gray>Verkäufer <dark_gray>» <white>"
                    + (sellerName != null ? sellerName : "Unbekannt")));
            lore.add(Text.item("<primary>✦ <gray>Läuft ab <dark_gray>» <white>"
                    + (auction.expired() ? "<error>abgelaufen" : hoursLeft + "h")));
            lore.add(Text.item(""));
            lore.add(Text.item(own
                    ? (auction.expired() ? "<success>▶ Klicke zum Zurückholen"
                                         : "<error>▶ Klicke zum Abbrechen (Item zurück)")
                    : "<success>▶ Klicke zum Kaufen"));
            meta.lore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }
}
