package de.crafterteam.gameplay.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.gui.CityMenu;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * /city                  – Citybuild-GUI
 * /city home             – zum eigenen Grundstück
 * /city visit [Spieler]  – Grundstück eines Spielers besuchen
 * /city trust [Spieler]  – Baurecht vergeben
 * /city untrust [Spieler]– Baurecht entziehen
 */
public final class CityCommand {

    private CityCommand() {}

    public static LiteralCommandNode<CommandSourceStack> create(GameplayPlugin plugin) {
        return Commands.literal("city")
                .then(Commands.literal("home")
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.plots().byOwner(player.getUniqueId()).ifPresentOrElse(
                                        plot -> plugin.plots().teleportHome(player, plot),
                                        () -> player.sendMessage(Text.prefixed(
                                                "<error>Du hast noch kein Grundstück. <gray>Nutze <primary>/city"))))))
                .then(Commands.literal("visit")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(ctx -> withTarget(plugin, ctx, (player, target) ->
                                        plugin.plots().byOwner(target.getUniqueId()).ifPresentOrElse(
                                                plot -> {
                                                    plugin.plots().teleportHome(player, plot);
                                                    player.sendMessage(Text.prefixed("<gray>Du besuchst die Stadt von <primary>"
                                                            + target.getName() + "</primary>."));
                                                },
                                                () -> player.sendMessage(Text.prefixed(
                                                        "<error>Dieser Spieler hat kein Grundstück.")))))))
                .then(Commands.literal("trust")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(ctx -> withOwnPlot(plugin, ctx, (player, target) -> {
                                    plugin.plots().byOwner(player.getUniqueId()).ifPresent(plot -> {
                                        plugin.plots().trust(plot, target.getUniqueId(), true);
                                        player.sendMessage(Text.prefixed("<success>Baurecht vergeben an <white>"
                                                + target.getName() + "</white>."));
                                        target.sendMessage(Text.prefixed("<gray>Du darfst jetzt bei <primary>"
                                                + player.getName() + "</primary> bauen!"));
                                    });
                                }))))
                .then(Commands.literal("untrust")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(ctx -> withOwnPlot(plugin, ctx, (player, target) -> {
                                    plugin.plots().byOwner(player.getUniqueId()).ifPresent(plot -> {
                                        plugin.plots().trust(plot, target.getUniqueId(), false);
                                        player.sendMessage(Text.prefixed("<success>Baurecht entzogen: <white>"
                                                + target.getName() + "</white>."));
                                    });
                                }))))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new CityMenu(plugin, player).open()))
                .build();
    }

    private static int withTarget(GameplayPlugin plugin, CommandContext<CommandSourceStack> ctx,
                                  BiConsumer<Player, Player> action) {
        return asPlayer(ctx.getSource(), player -> {
            Player target = Bukkit.getPlayerExact(StringArgumentType.getString(ctx, "spieler"));
            if (target == null) {
                player.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
                return;
            }
            action.accept(player, target);
        });
    }

    private static int withOwnPlot(GameplayPlugin plugin, CommandContext<CommandSourceStack> ctx,
                                   BiConsumer<Player, Player> action) {
        return withTarget(plugin, ctx, (player, target) -> {
            if (plugin.plots().byOwner(player.getUniqueId()).isEmpty()) {
                player.sendMessage(Text.prefixed("<error>Du hast noch kein Grundstück."));
                return;
            }
            action.accept(player, target);
        });
    }

    private static int asPlayer(CommandSourceStack source, Consumer<Player> action) {
        if (source.getSender() instanceof Player player) {
            action.accept(player);
        } else {
            source.getSender().sendMessage(Text.prefixed("<error>Nur für Spieler."));
        }
        return Command.SINGLE_SUCCESS;
    }
}
