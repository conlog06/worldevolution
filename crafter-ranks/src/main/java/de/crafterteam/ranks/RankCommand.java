package de.crafterteam.ranks;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * /rank                       – eigener Rang
 * /rank list                  – alle Ränge
 * /rank set [Spieler] [Rang]  – Rang setzen (crafterteam.rank.admin)
 */
public final class RankCommand {

    private RankCommand() {}

    public static LiteralCommandNode<CommandSourceStack> create(RankPlugin plugin) {
        SuggestionProvider<CommandSourceStack> rankSuggestions = (ctx, builder) -> {
            plugin.ranks().all().forEach(rank -> builder.suggest(rank.id()));
            return builder.buildFuture();
        };

        return Commands.literal("rank")
                .then(Commands.literal("list")
                        .executes(ctx -> {
                            var sender = ctx.getSource().getSender();
                            sender.sendMessage(Text.prefixed("<gray>Verfügbare Ränge:"));
                            plugin.ranks().all().forEach(rank -> sender.sendMessage(Text.mm(
                                    " <primary>✦ " + rank.display()
                                            + " <dark_gray>(<gray>" + rank.id()
                                            + "<dark_gray>, Gewicht <gray>" + rank.weight() + "<dark_gray>)")));
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("set")
                        .requires(src -> src.getSender().hasPermission("crafterteam.rank.admin"))
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .then(Commands.argument("rang", StringArgumentType.word())
                                        .suggests(rankSuggestions)
                                        .executes(ctx -> {
                                            var sender = ctx.getSource().getSender();
                                            Player target = Bukkit.getPlayerExact(
                                                    StringArgumentType.getString(ctx, "spieler"));
                                            if (target == null) {
                                                sender.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
                                                return Command.SINGLE_SUCCESS;
                                            }
                                            var rank = plugin.ranks().byId(
                                                    StringArgumentType.getString(ctx, "rang"));
                                            if (rank.isEmpty()) {
                                                sender.sendMessage(Text.prefixed("<error>Unbekannter Rang. <gray>/rank list"));
                                                return Command.SINGLE_SUCCESS;
                                            }
                                            plugin.ranks().assign(target, rank.get());
                                            sender.sendMessage(Text.prefixed("<success>Rang gesetzt: <white>"
                                                    + target.getName() + " <dark_gray>» " + rank.get().display()));
                                            target.sendMessage(Text.prefixed("<gray>Dein Rang ist jetzt " + rank.get().display() + "<gray>!"));
                                            return Command.SINGLE_SUCCESS;
                                        }))))
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        var rank = plugin.ranks().rankOf(player.getUniqueId());
                        player.sendMessage(Text.prefixed("<gray>Dein Rang: " + rank.display()));
                    }
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }
}
