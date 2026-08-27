package de.crafterteam.admin.punish;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * /ban [Spieler] [Grund] · /tempban [Spieler] [Dauer] [Grund] · /banip [Spieler]
 * /mute [Spieler] [Dauer] [Grund] · /unban /unbanip /unmute · /alts [Spieler]
 * /punish [Spieler] – GUI mit Vorlagen + Historie
 */
public final class PunishCommands {

    private PunishCommands() {}

    public static LiteralCommandNode<CommandSourceStack> ban(JavaPlugin plugin, PunishmentManager manager) {
        return Commands.literal("ban")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.ban"))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> { Bukkit.getOnlinePlayers().forEach(pl -> b.suggest(pl.getName())); return b.buildFuture(); })
                        .then(Commands.argument("grund", StringArgumentType.greedyString())
                                .executes(ctx -> apply(manager, ctx, "BAN", null,
                                        StringArgumentType.getString(ctx, "grund"))))
                        .executes(ctx -> apply(manager, ctx, "BAN", null, "Verstoß gegen die Regeln")))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> tempban(JavaPlugin plugin, PunishmentManager manager) {
        return Commands.literal("tempban")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.ban"))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> { Bukkit.getOnlinePlayers().forEach(pl -> b.suggest(pl.getName())); return b.buildFuture(); })
                        .then(Commands.argument("dauer", StringArgumentType.word())
                                .then(Commands.argument("grund", StringArgumentType.greedyString())
                                        .executes(ctx -> apply(manager, ctx, "TEMPBAN",
                                                StringArgumentType.getString(ctx, "dauer"),
                                                StringArgumentType.getString(ctx, "grund"))))
                                .executes(ctx -> apply(manager, ctx, "TEMPBAN",
                                        StringArgumentType.getString(ctx, "dauer"),
                                        "Verstoß gegen die Regeln"))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> banip(JavaPlugin plugin, PunishmentManager manager) {
        return Commands.literal("banip")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.banip"))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> { Bukkit.getOnlinePlayers().forEach(pl -> b.suggest(pl.getName())); return b.buildFuture(); })
                        .executes(ctx -> {
                            Player target = Bukkit.getPlayerExact(
                                    StringArgumentType.getString(ctx, "spieler"));
                            if (target == null || target.getAddress() == null) {
                                ctx.getSource().getSender().sendMessage(Text.prefixed(
                                        "<error>Spieler muss online sein (für die IP)."));
                                return Command.SINGLE_SUCCESS;
                            }
                            manager.punish(senderName(ctx), target.getUniqueId(),
                                    target.getAddress().getAddress().getHostAddress(),
                                    "IPBAN", "IP-Bann", 0);
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> mute(JavaPlugin plugin, PunishmentManager manager) {
        return Commands.literal("mute")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.mute"))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> { Bukkit.getOnlinePlayers().forEach(pl -> b.suggest(pl.getName())); return b.buildFuture(); })
                        .then(Commands.argument("dauer", StringArgumentType.word())
                                .then(Commands.argument("grund", StringArgumentType.greedyString())
                                        .executes(ctx -> apply(manager, ctx, "MUTE",
                                                StringArgumentType.getString(ctx, "dauer"),
                                                StringArgumentType.getString(ctx, "grund"))))
                                .executes(ctx -> apply(manager, ctx, "MUTE",
                                        StringArgumentType.getString(ctx, "dauer"), "Chat-Verstoß"))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> unban(JavaPlugin plugin, PunishmentManager manager) {
        return simplePardon(manager, "unban", "BAN");
    }

    public static LiteralCommandNode<CommandSourceStack> unmute(JavaPlugin plugin, PunishmentManager manager) {
        return simplePardon(manager, "unmute", "MUTE");
    }

    public static LiteralCommandNode<CommandSourceStack> unbanip(JavaPlugin plugin, PunishmentManager manager) {
        return Commands.literal("unbanip")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.banip"))
                .then(Commands.argument("ip", StringArgumentType.word())
                        .executes(ctx -> {
                            manager.pardonIp(StringArgumentType.getString(ctx, "ip"))
                                    .thenAccept(count -> ctx.getSource().getSender().sendMessage(
                                            Text.prefixed("<success>" + count + " IP-Bann(e) aufgehoben.")));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> alts(JavaPlugin plugin, PunishmentManager manager) {
        return Commands.literal("alts")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.alts"))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> { Bukkit.getOnlinePlayers().forEach(pl -> b.suggest(pl.getName())); return b.buildFuture(); })
                        .executes(ctx -> {
                            UUID uuid = Bukkit.getOfflinePlayer(
                                    StringArgumentType.getString(ctx, "spieler")).getUniqueId();
                            manager.alts(uuid).thenAccept(names ->
                                    ctx.getSource().getSender().sendMessage(Text.prefixed(
                                            names.isEmpty() ? "<gray>Keine Alt-Accounts gefunden."
                                                    : "<gray>Alt-Accounts <dark_gray>» <white>"
                                                            + String.join("<gray>, <white>", names))));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> punishGui(JavaPlugin plugin, PunishmentManager manager) {
        return Commands.literal("punish")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.ban"))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> { Bukkit.getOnlinePlayers().forEach(pl -> b.suggest(pl.getName())); return b.buildFuture(); })
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player admin)) {
                                return Command.SINGLE_SUCCESS;
                            }
                            String name = StringArgumentType.getString(ctx, "spieler");
                            new PunishMenu(plugin, manager, admin,
                                    Bukkit.getOfflinePlayer(name).getUniqueId(), name).open();
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    /* ── Helfer ───────────────────────────────────── */

    private static LiteralCommandNode<CommandSourceStack> simplePardon(
            PunishmentManager manager, String name, String type) {
        return Commands.literal(name)
                .requires(src -> src.getSender().hasPermission("crafterteam.admin."
                        + (type.equals("MUTE") ? "mute" : "ban")))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> { Bukkit.getOnlinePlayers().forEach(pl -> b.suggest(pl.getName())); return b.buildFuture(); })
                        .executes(ctx -> {
                            UUID uuid = Bukkit.getOfflinePlayer(
                                    StringArgumentType.getString(ctx, "spieler")).getUniqueId();
                            manager.pardon(uuid, type).thenAccept(count ->
                                    ctx.getSource().getSender().sendMessage(Text.prefixed(
                                            "<success>" + count + " Strafe(n) aufgehoben.")));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    private static int apply(PunishmentManager manager, CommandContext<CommandSourceStack> ctx,
                             String type, String duration, String reason) {
        String name = StringArgumentType.getString(ctx, "spieler");
        UUID uuid = Bukkit.getOfflinePlayer(name).getUniqueId();
        long expires = type.equals("BAN") ? 0 : PunishmentManager.parseDuration(duration);
        manager.punish(senderName(ctx), uuid, null, type, reason, expires);
        ctx.getSource().getSender().sendMessage(Text.prefixed("<success>" + type + " <gray>für <white>"
                + name + "</white> verhängt <dark_gray>(" + reason + ")"));
        return Command.SINGLE_SUCCESS;
    }

    private static String senderName(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getSender() instanceof Player p ? p.getName() : "Konsole";
    }
}
