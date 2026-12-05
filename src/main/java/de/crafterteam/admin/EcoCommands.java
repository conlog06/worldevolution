package de.crafterteam.admin;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

/**
 * /eco give|take|set [Spieler] [Betrag]  – Economy verwalten (crafterteam.admin.eco)
 * /gm [0|1|2|3] [Spieler]                – Gamemode (crafterteam.admin.gm)
 * /broadcast [Text]                      – Server-Broadcast (crafterteam.admin.broadcast)
 * /clearchat                             – Chat leeren (crafterteam.admin.clearchat)
 */
public final class EcoCommands {

    private EcoCommands() {}

    public static LiteralCommandNode<CommandSourceStack> eco(AdminPlugin plugin) {
        return Commands.literal("eco")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.eco"))
                .then(sub(plugin, "give"))
                .then(sub(plugin, "take"))
                .then(sub(plugin, "set"))
                .executes(ctx -> {
                    ctx.getSource().getSender().sendMessage(Text.prefixed(
                            "<gray>Nutzung: <primary>/eco give|take|set [Spieler] [Betrag]"));
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> sub(
            AdminPlugin plugin, String mode) {
        return Commands.literal(mode)
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> { Bukkit.getOnlinePlayers().forEach(pl -> b.suggest(pl.getName())); return b.buildFuture(); })
                        .then(Commands.argument("betrag", LongArgumentType.longArg(0))
                                .executes(ctx -> execute(plugin, ctx, mode))));
    }

    private static int execute(AdminPlugin plugin, CommandContext<CommandSourceStack> ctx, String mode) {
        var sender = ctx.getSource().getSender();
        Player target = Bukkit.getPlayerExact(StringArgumentType.getString(ctx, "spieler"));
        long amount = LongArgumentType.getLong(ctx, "betrag");
        var eco = CrafterAPI.economy().orElse(null);
        if (target == null || eco == null) {
            sender.sendMessage(Text.prefixed("<error>Spieler offline oder Economy fehlt."));
            return Command.SINGLE_SUCCESS;
        }
        switch (mode) {
            case "give" -> eco.deposit(target.getUniqueId(), amount);
            case "take" -> eco.withdraw(target.getUniqueId(), amount);
            case "set" -> {
                long current = eco.cachedBalance(target.getUniqueId());
                if (current > amount) eco.withdraw(target.getUniqueId(), current - amount);
                else eco.deposit(target.getUniqueId(), amount - current);
            }
            default -> { }
        }
        if (sender instanceof Player admin) plugin.log(admin, "ECO_" + mode.toUpperCase(), target);
        sender.sendMessage(Text.prefixed("<success>Economy <white>" + mode + "</white> <dark_gray>» <white>"
                + target.getName() + " <dark_gray>» <white>" + eco.format(amount)
                + " <dark_gray>(neu: " + eco.format(eco.cachedBalance(target.getUniqueId())) + ")"));
        return Command.SINGLE_SUCCESS;
    }

    public static LiteralCommandNode<CommandSourceStack> gm(AdminPlugin plugin) {
        return Commands.literal("gm")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.gm"))
                .then(Commands.argument("modus", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            b.suggest("0"); b.suggest("1"); b.suggest("2"); b.suggest("3");
                            return b.buildFuture();
                        })
                        .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> { Bukkit.getOnlinePlayers().forEach(pl -> b.suggest(pl.getName())); return b.buildFuture(); })
                                .executes(ctx -> setGm(plugin, ctx, false)))
                        .executes(ctx -> setGm(plugin, ctx, true)))
                .build();
    }

    private static int setGm(AdminPlugin plugin, CommandContext<CommandSourceStack> ctx, boolean self) {
        var sender = ctx.getSource().getSender();
        Player target = self ? (sender instanceof Player p ? p : null)
                : Bukkit.getPlayerExact(StringArgumentType.getString(ctx, "spieler"));
        if (target == null) {
            sender.sendMessage(Text.prefixed("<error>Spieler nicht gefunden."));
            return Command.SINGLE_SUCCESS;
        }
        GameMode gamemode = switch (StringArgumentType.getString(ctx, "modus")) {
            case "1", "creative", "c" -> GameMode.CREATIVE;
            case "2", "adventure", "a" -> GameMode.ADVENTURE;
            case "3", "spectator", "sp" -> GameMode.SPECTATOR;
            default -> GameMode.SURVIVAL;
        };
        target.setGameMode(gamemode);
        if (sender instanceof Player admin) plugin.log(admin, "GAMEMODE", target);
        target.sendMessage(Text.prefixed("<gray>Gamemode <dark_gray>» <white>" + gamemode.name()));
        return Command.SINGLE_SUCCESS;
    }

    public static LiteralCommandNode<CommandSourceStack> broadcast(AdminPlugin plugin) {
        return Commands.literal("broadcast")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.broadcast"))
                .then(Commands.argument("text", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            Bukkit.broadcast(Text.mm("<newline><accent><bold>📢 ᴀɴᴋüɴᴅɪɢᴜɴɢ</bold></accent><newline><gray>"
                                    + StringArgumentType.getString(ctx, "text") + "<newline>"));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> clearchat(AdminPlugin plugin) {
        return Commands.literal("clearchat")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.clearchat"))
                .executes(ctx -> {
                    for (int i = 0; i < 100; i++) {
                        Bukkit.broadcast(net.kyori.adventure.text.Component.empty());
                    }
                    Bukkit.broadcast(Text.prefixed("<gray>Der Chat wurde geleert."));
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }
}
