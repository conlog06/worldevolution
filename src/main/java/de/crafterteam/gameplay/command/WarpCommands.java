package de.crafterteam.gameplay.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.gui.BoosterMenu;
import de.crafterteam.gameplay.gui.WarpsMenu;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

/** /warp [Ziel] · /setwarp · /delwarp · /pwarp set|delete|[Name] · /booster · /crystals give */
public final class WarpCommands {

    public static final SuggestionProvider<CommandSourceStack> ONLINE = (ctx, builder) -> {
        Bukkit.getOnlinePlayers().forEach(player -> builder.suggest(player.getName()));
        return builder.buildFuture();
    };

    private WarpCommands() {}

    public static LiteralCommandNode<CommandSourceStack> warp(GameplayPlugin plugin) {
        return Commands.literal("warp")
                .then(Commands.argument("ziel", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            b.suggest("farmwelt"); b.suggest("nether"); b.suggest("end"); b.suggest("aether");
                            plugin.warps().warps().forEach(warp -> b.suggest(warp.name()));
                            return b.buildFuture();
                        })
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            String target = StringArgumentType.getString(ctx, "ziel").toLowerCase();
                            World world = switch (target) {
                                case "farmwelt", "wild" -> plugin.wildWorld();
                                case "nether" -> plugin.wildNether();
                                case "end" -> plugin.wildEnd();
                                case "aether" -> plugin.aetherWorld();
                                default -> null;
                            };
                            if (world != null) {
                                if (plugin.plots().byOwner(player.getUniqueId()).isEmpty()
                                        && !player.hasPermission("crafterteam.city.bypass")) {
                                    player.sendMessage(Text.prefixed(
                                            "<error>Erst Citybuild-Grundstück claimen!"));
                                    return;
                                }
                                TeleportCommands.randomTeleport(plugin, player, world, 0);
                                return;
                            }
                            var warp = plugin.warps().byName(target);
                            if (warp == null || warp.location() == null) {
                                player.sendMessage(Text.prefixed("<error>Warp nicht gefunden."));
                                return;
                            }
                            player.teleportAsync(warp.location());
                            player.sendMessage(Text.prefixed("<success>🌀 Warp <white>"
                                    + warp.name() + "</white>!"));
                        })))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new WarpsMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> setwarp(GameplayPlugin plugin) {
        return Commands.literal("setwarp")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.warp"))
                .then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.warps().setWarp(player, StringArgumentType.getString(ctx, "name")))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> delwarp(GameplayPlugin plugin) {
        return Commands.literal("delwarp")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.warp"))
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            plugin.warps().warps().forEach(warp -> b.suggest(warp.name()));
                            return b.buildFuture();
                        })
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.warps().delWarp(player, StringArgumentType.getString(ctx, "name")))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> pwarp(GameplayPlugin plugin) {
        return Commands.literal("pwarp")
                .then(Commands.literal("set")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                        plugin.warps().createPlayerWarp(player,
                                                StringArgumentType.getString(ctx, "name"))))))
                .then(Commands.literal("delete")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                        plugin.warps().deletePlayerWarp(player,
                                                StringArgumentType.getString(ctx, "name"))))))
                .then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.warps().playerWarps().thenAccept(list -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    list.stream().filter(warp -> warp.name().equalsIgnoreCase(name))
                                            .findFirst().ifPresentOrElse(
                                                    warp -> plugin.getServer().getScheduler().runTask(
                                                            plugin, () -> plugin.warps().visit(player, warp)),
                                                    () -> player.sendMessage(Text.prefixed(
                                                            "<error>Playerwarp nicht gefunden.")));
                                }))))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        player.sendMessage(Text.prefixed(
                                "<gray>Nutzung: <primary>/pwarp set|delete [Name]</primary> oder /warp → ⭐"))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> booster(GameplayPlugin plugin) {
        return Commands.literal("booster")
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new BoosterMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> crystals(GameplayPlugin plugin) {
        return Commands.literal("crystals")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.eco"))
                .then(Commands.literal("give")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .suggests(ONLINE)
                                .then(Commands.argument("anzahl",
                                        com.mojang.brigadier.arguments.LongArgumentType.longArg(1))
                                        .executes(ctx -> {
                                            Player target = Bukkit.getPlayerExact(
                                                    StringArgumentType.getString(ctx, "spieler"));
                                            if (target != null) {
                                                plugin.boosters().addCrystals(target.getUniqueId(),
                                                        com.mojang.brigadier.arguments.LongArgumentType
                                                                .getLong(ctx, "anzahl"));
                                            }
                                            return Command.SINGLE_SUCCESS;
                                        }))))
                .build();
    }

    private static int asPlayer(CommandSourceStack source, Consumer<Player> action) {
        if (source.getSender() instanceof Player player) action.accept(player);
        else source.getSender().sendMessage(Text.prefixed("<error>Nur für Spieler."));
        return Command.SINGLE_SUCCESS;
    }
}
