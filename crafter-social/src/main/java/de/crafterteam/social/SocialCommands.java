package de.crafterteam.social;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.social.gui.ClanMenu;
import de.crafterteam.social.gui.FriendsMenu;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * /friend                         – Freunde-GUI
 * /friend add|accept|deny|remove [Spieler]
 * /clan                           – Clan-GUI
 * /clan create [Tag] [Name] · invite [Spieler] · accept · leave
 */
public final class SocialCommands {

    private SocialCommands() {}

    public static LiteralCommandNode<CommandSourceStack> friend(SocialPlugin plugin) {
        return Commands.literal("friend")
                .then(Commands.literal("tp").then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            org.bukkit.entity.Player target = org.bukkit.Bukkit.getPlayerExact(
                                    StringArgumentType.getString(ctx, "spieler"));
                            if (target == null
                                    || !plugin.friends().areFriends(player.getUniqueId(), target.getUniqueId())) {
                                player.sendMessage(Text.prefixed(
                                        "<error>Spieler offline oder nicht dein Freund."));
                                return;
                            }
                            player.teleportAsync(target.getLocation());
                            player.sendMessage(Text.prefixed("<success>Zu <primary>" + target.getName()
                                    + "</primary> teleportiert."));
                            target.sendMessage(Text.prefixed("<gray>Dein Freund <primary>" + player.getName()
                                    + "</primary> <gray>ist zu dir teleportiert."));
                        }))))
                .then(Commands.literal("add").then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(ctx -> withTarget(ctx, (player, target) -> {
                            if (plugin.friends().areFriends(player.getUniqueId(), target.getUniqueId())) {
                                player.sendMessage(Text.prefixed("<error>Ihr seid bereits Freunde."));
                                return;
                            }
                            plugin.friends().request(player.getUniqueId(), target.getUniqueId());
                            player.sendMessage(Text.prefixed("<gray>Anfrage an <primary>"
                                    + target.getName() + "</primary> gesendet."));
                            target.sendMessage(Text.prefixed("<primary>" + player.getName()
                                    + "</primary> <gray>möchte dein Freund sein: "
                                    + "<click:run_command:'/friend accept " + player.getName()
                                    + "'><success>[Annehmen]</success></click> "
                                    + "<click:run_command:'/friend deny " + player.getName()
                                    + "'><error>[Ablehnen]</error></click>"));
                        }))))
                .then(Commands.literal("accept").then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(ctx -> withTarget(ctx, (player, target) -> {
                            if (plugin.friends().accept(player.getUniqueId(), target.getUniqueId())) {
                                player.sendMessage(Text.prefixed("<success>Ihr seid jetzt Freunde!"));
                                target.sendMessage(Text.prefixed("<success><white>" + player.getName()
                                        + "</white> hat deine Anfrage angenommen!"));
                            } else {
                                player.sendMessage(Text.prefixed("<error>Keine Anfrage von diesem Spieler."));
                            }
                        }))))
                .then(Commands.literal("deny").then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(ctx -> withTarget(ctx, (player, target) -> {
                            plugin.friends().deny(player.getUniqueId(), target.getUniqueId());
                            player.sendMessage(Text.prefixed("<gray>Anfrage abgelehnt."));
                        }))))
                .then(Commands.literal("remove").then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(ctx -> withTarget(ctx, (player, target) -> {
                            plugin.friends().remove(player.getUniqueId(), target.getUniqueId());
                            player.sendMessage(Text.prefixed("<gray>Freund entfernt."));
                        }))))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new FriendsMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> clan(SocialPlugin plugin) {
        return Commands.literal("clan")
                .then(Commands.literal("vault")
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.clans().byMember(player.getUniqueId()).ifPresentOrElse(
                                        clan -> plugin.vault().open(player, clan),
                                        () -> player.sendMessage(Text.prefixed("<error>Du bist in keinem Clan."))))))
                .then(Commands.literal("create")
                        .then(Commands.argument("tag", StringArgumentType.word())
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                                            String tag = StringArgumentType.getString(ctx, "tag");
                                            String name = StringArgumentType.getString(ctx, "name");
                                            if (plugin.clans().byMember(player.getUniqueId()).isPresent()) {
                                                player.sendMessage(Text.prefixed("<error>Du bist bereits in einem Clan."));
                                                return;
                                            }
                                            if (tag.length() > 6 || plugin.clans().tagOrNameTaken(tag, name)) {
                                                player.sendMessage(Text.prefixed(
                                                        "<error>Tag/Name vergeben oder Tag länger als 6 Zeichen."));
                                                return;
                                            }
                                            long cost = plugin.getConfig().getLong("clans.create-cost", 10_000);
                                            boolean paid = CrafterAPI.economy()
                                                    .map(eco -> eco.withdraw(player.getUniqueId(), cost))
                                                    .orElse(true);
                                            if (!paid) {
                                                player.sendMessage(Text.prefixed("<error>Nicht genug Coins <gray>("
                                                        + String.format("%,d", cost) + ")"));
                                                return;
                                            }
                                            plugin.clans().create(player, tag, name).thenAccept(clan ->
                                                    player.sendMessage(Text.prefixed(
                                                            "<success>Clan <white>[" + clan.tag() + "] " + clan.name()
                                                                    + "</white> gegründet – inkl. Clanbank!")));
                                        })))))
                .then(Commands.literal("invite").then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(ctx -> withTarget(ctx, (player, target) ->
                                plugin.clans().byMember(player.getUniqueId()).ifPresentOrElse(clan -> {
                                    plugin.clans().invite(target.getUniqueId(), clan);
                                    player.sendMessage(Text.prefixed("<gray>Einladung gesendet."));
                                    target.sendMessage(Text.prefixed("<gray>Einladung in Clan <primary>["
                                            + clan.tag() + "] " + clan.name() + "</primary>: "
                                            + "<click:run_command:'/clan accept'><success>[Beitreten]</success></click>"));
                                }, () -> player.sendMessage(Text.prefixed("<error>Du bist in keinem Clan.")))))))
                .then(Commands.literal("accept")
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.clans().pendingInvite(player.getUniqueId()).ifPresentOrElse(clan -> {
                                    if (plugin.clans().join(player, clan)) {
                                        player.sendMessage(Text.prefixed("<success>Willkommen im Clan <white>["
                                                + clan.tag() + "] " + clan.name() + "</white>!"));
                                    } else {
                                        player.sendMessage(Text.prefixed("<error>Der Clan ist voll."));
                                    }
                                }, () -> player.sendMessage(Text.prefixed("<error>Keine offene Einladung."))))))
                .then(Commands.literal("leave")
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            plugin.clans().leave(player.getUniqueId());
                            player.sendMessage(Text.prefixed("<gray>Du hast den Clan verlassen."));
                        })))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        plugin.clans().byMember(player.getUniqueId()).ifPresentOrElse(
                                clan -> new ClanMenu(plugin, player, clan).open(),
                                () -> player.sendMessage(Text.prefixed(
                                        "<gray>Du bist in keinem Clan. <primary>/clan create [Tag] [Name]")))))
                .build();
    }

    private static int withTarget(CommandContext<CommandSourceStack> ctx, BiConsumer<Player, Player> action) {
        return asPlayer(ctx.getSource(), player -> {
            Player target = Bukkit.getPlayerExact(StringArgumentType.getString(ctx, "spieler"));
            if (target == null || target.equals(player)) {
                player.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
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

    private static final java.util.Map<java.util.UUID, java.util.UUID> lastMessage =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static com.mojang.brigadier.tree.LiteralCommandNode<CommandSourceStack> msg(SocialPlugin plugin) {
        return Commands.literal("msg")
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            org.bukkit.Bukkit.getOnlinePlayers().forEach(p -> b.suggest(p.getName()));
                            return b.buildFuture();
                        })
                        .then(Commands.argument("nachricht", StringArgumentType.greedyString())
                                .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                                    org.bukkit.entity.Player target = org.bukkit.Bukkit.getPlayerExact(
                                            StringArgumentType.getString(ctx, "spieler"));
                                    if (target == null || target.equals(player)) {
                                        player.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
                                        return;
                                    }
                                    sendPrivate(player, target,
                                            StringArgumentType.getString(ctx, "nachricht"));
                                }))))
                .build();
    }

    public static com.mojang.brigadier.tree.LiteralCommandNode<CommandSourceStack> reply(SocialPlugin plugin) {
        return Commands.literal("r")
                .then(Commands.argument("nachricht", StringArgumentType.greedyString())
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            java.util.UUID lastId = lastMessage.get(player.getUniqueId());
                            org.bukkit.entity.Player target = lastId == null ? null
                                    : org.bukkit.Bukkit.getPlayer(lastId);
                            if (target == null) {
                                player.sendMessage(Text.prefixed("<error>Niemand zum Antworten online."));
                                return;
                            }
                            sendPrivate(player, target, StringArgumentType.getString(ctx, "nachricht"));
                        })))
                .build();
    }

    private static void sendPrivate(org.bukkit.entity.Player from,
                                    org.bukkit.entity.Player to, String message) {
        from.sendMessage(Text.mm("<dark_gray>[<gold>MSG</gold>] <gray>Du <dark_gray>→ <primary>"
                + to.getName() + "</primary> <dark_gray>» <white>" + message));
        to.sendMessage(Text.mm("<dark_gray>[<gold>MSG</gold>] <primary>" + from.getName()
                + "</primary> <dark_gray>→ <gray>Dir <dark_gray>» <white>" + message
                + " <dark_gray><click:suggest_command:'/r '>[Antworten]</click>"));
        lastMessage.put(to.getUniqueId(), from.getUniqueId());
        lastMessage.put(from.getUniqueId(), to.getUniqueId());
    }
}