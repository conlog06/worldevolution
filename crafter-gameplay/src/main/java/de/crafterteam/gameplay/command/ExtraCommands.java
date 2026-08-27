package de.crafterteam.gameplay.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.gui.AuctionMenu;
import de.crafterteam.gameplay.gui.LeaderboardMenu;
import de.crafterteam.gameplay.gui.ShopMenu;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * /shop – Server-Shop-GUI
 * /top  – Leaderboards (Insel-Level, Reichste, Streaks) aus MySQL
 */
public final class ExtraCommands {

    private ExtraCommands() {}

    public static LiteralCommandNode<CommandSourceStack> shop(GameplayPlugin plugin) {
        return Commands.literal("shop")
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        new ShopMenu(plugin, player).open();
                    }
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> auction(GameplayPlugin plugin) {
        return Commands.literal("ah")
                .then(Commands.literal("sell")
                        .then(Commands.argument("preis", LongArgumentType.longArg(1))
                                .executes(ctx -> {
                                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                                        return Command.SINGLE_SUCCESS;
                                    }
                                    long price = LongArgumentType.getLong(ctx, "preis");
                                    switch (plugin.auctions().sell(player, price)) {
                                        case NO_ITEM -> player.sendMessage(Text.prefixed(
                                                "<error>Halte das Item in die Haupthand."));
                                        case TOO_MANY -> player.sendMessage(Text.prefixed(
                                                "<error>Du hast das Auktions-Limit erreicht ("
                                                        + plugin.getConfig().getInt("auction.max-listings", 5) + ")."));
                                        case NO_FEE -> player.sendMessage(Text.prefixed(
                                                "<error>Nicht genug Bargeld für die Einstellgebühr."));
                                        case NO_ECONOMY -> player.sendMessage(Text.prefixed(
                                                "<error>Economy nicht verfügbar."));
                                        default -> { }
                                    }
                                    return Command.SINGLE_SUCCESS;
                                })))
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        new AuctionMenu(plugin, player).open();
                    }
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> top(GameplayPlugin plugin) {
        return Commands.literal("top")
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                        return Command.SINGLE_SUCCESS;
                    }
                    player.sendMessage(Text.prefixed("<gray>Lade Leaderboards..."));
                    var db = CrafterAPI.database();
                    String symbol = CrafterAPI.economy().map(e -> e.symbol()).orElse("⛁");

                    CompletableFuture<List<LeaderboardMenu.Entry>> levels = db.query("""
                            SELECT i.owner, i.name,
                                   1 + i.phase * 10 + FLOOR(i.broken / 50) + COUNT(t.theme) * 5 AS lvl
                            FROM ct_islands i
                            LEFT JOIN ct_island_themes t ON t.island_id = i.id
                            GROUP BY i.id
                            ORDER BY lvl DESC LIMIT 10
                            """, rs -> {
                        List<LeaderboardMenu.Entry> list = new ArrayList<>();
                        while (rs.next()) {
                            list.add(new LeaderboardMenu.Entry(
                                    playerName(rs.getString(1)) + " <dark_gray>(" + rs.getString(2) + ")",
                                    "Level " + rs.getInt(3)));
                        }
                        return list;
                    }).exceptionally(ex -> List.of());

                    CompletableFuture<List<LeaderboardMenu.Entry>> richest = db.query(
                            "SELECT uuid, balance FROM ct_wallets ORDER BY balance DESC LIMIT 10",
                            rs -> {
                                List<LeaderboardMenu.Entry> list = new ArrayList<>();
                                while (rs.next()) {
                                    list.add(new LeaderboardMenu.Entry(playerName(rs.getString(1)),
                                            String.format("%,d %s", rs.getLong(2), symbol)));
                                }
                                return list;
                            }).exceptionally(ex -> List.of());

                    CompletableFuture<List<LeaderboardMenu.Entry>> streaks = db.query(
                            "SELECT uuid, streak FROM ct_daily ORDER BY streak DESC LIMIT 10",
                            rs -> {
                                List<LeaderboardMenu.Entry> list = new ArrayList<>();
                                while (rs.next()) {
                                    list.add(new LeaderboardMenu.Entry(playerName(rs.getString(1)),
                                            "Tag " + rs.getInt(2)));
                                }
                                return list;
                            }).exceptionally(ex -> List.of());

                    CompletableFuture.allOf(levels, richest, streaks).thenRun(() ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                if (player.isOnline()) {
                                    new LeaderboardMenu(plugin, player,
                                            levels.join(), richest.join(), streaks.join()).open();
                                }
                            }));
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    private static String playerName(String uuid) {
        String name = Bukkit.getOfflinePlayer(UUID.fromString(uuid)).getName();
        return name != null ? name : "Unbekannt";
    }
}
