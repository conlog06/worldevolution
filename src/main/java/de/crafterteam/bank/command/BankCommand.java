package de.crafterteam.bank.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.bank.BankPlugin;
import de.crafterteam.bank.gui.BankMainMenu;
import de.crafterteam.core.text.Text;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

/**
 * /bank                       – Bank-GUI
 * /bank share <konto> <name>  – Konto teilen (Mitglied hinzufügen, muss online sein)
 * /pay <name> <betrag>        – Bargeld senden (eigener Alias-Befehl)
 */
public final class BankCommand {

    private BankCommand() {}

    public static LiteralCommandNode<CommandSourceStack> bank(BankPlugin plugin) {
        return Commands.literal("bank")
                .then(Commands.literal("share")
                        .then(Commands.argument("konto", IntegerArgumentType.integer(1))
                                .then(Commands.argument("spieler", StringArgumentType.word())
                                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                                            int accountId = IntegerArgumentType.getInteger(ctx, "konto");
                                            String name = StringArgumentType.getString(ctx, "spieler");
                                            Player target = Bukkit.getPlayerExact(name);
                                            if (target == null) {
                                                player.sendMessage(Text.prefixed(
                                                        "<error>Spieler muss online sein."));
                                                return;
                                            }
                                            var account = plugin.accounts()
                                                    .accountsOf(player.getUniqueId()).stream()
                                                    .filter(a -> a.id() == accountId).findFirst();
                                            if (account.isEmpty()) {
                                                player.sendMessage(Text.prefixed("<error>Konto nicht gefunden. "
                                                        + "<gray>Die ID steht im Mitglieder-GUI."));
                                                return;
                                            }
                                            plugin.accounts().addMember(account.get(),
                                                            player.getUniqueId(), target.getUniqueId())
                                                    .thenAccept(ok -> {
                                                        if (ok) {
                                                            player.sendMessage(Text.prefixed("<success>Konto geteilt mit <white>"
                                                                    + target.getName() + "</white>."));
                                                            target.sendMessage(Text.prefixed("<gray>Du hast Zugriff auf das Konto <primary>"
                                                                    + account.get().name() + "</primary> erhalten!"));
                                                        } else {
                                                            player.sendMessage(Text.prefixed(
                                                                    "<error>Nur der Inhaber kann teilen (oder Spieler ist schon Mitglied)."));
                                                        }
                                                    });
                                        })))))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new BankMainMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> pay(BankPlugin plugin) {
        return Commands.literal("pay")
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .then(Commands.argument("betrag", LongArgumentType.longArg(1))
                                .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                                    String name = StringArgumentType.getString(ctx, "spieler");
                                    long amount = LongArgumentType.getLong(ctx, "betrag");
                                    Player target = Bukkit.getPlayerExact(name);
                                    if (target == null || target.equals(player)) {
                                        player.sendMessage(Text.prefixed("<error>Spieler nicht gefunden."));
                                        return;
                                    }
                                    if (!plugin.wallet().withdraw(player.getUniqueId(), amount)) {
                                        player.sendMessage(Text.prefixed("<error>Nicht genug Bargeld."));
                                        return;
                                    }
                                    plugin.wallet().deposit(target.getUniqueId(), amount);
                                    String formatted = plugin.wallet().format(amount);
                                    player.sendMessage(Text.prefixed("<success>Du hast <white>" + formatted
                                            + "</white> an <primary>" + target.getName() + "</primary> gesendet."));
                                    target.sendMessage(Text.prefixed("<success>Du hast <white>" + formatted
                                            + "</white> von <primary>" + player.getName() + "</primary> erhalten."));
                                }))))
                .executes(ctx -> {
                    ctx.getSource().getSender().sendMessage(Text.prefixed(
                            "<gray>Nutzung: <primary>/pay [Spieler] [Betrag]</primary>"));
                    return Command.SINGLE_SUCCESS;
                })
                .build();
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
