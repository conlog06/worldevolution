package de.crafterteam.gameplay.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.gui.IslandMenu;
import de.crafterteam.gameplay.gui.ProfilesMenu;
import org.bukkit.Bukkit;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

/**
 * /is           – Insel-GUI
 * /is home      – direkt teleportieren
 * /is create    – Insel ohne GUI erstellen
 */
public final class IslandCommand {

    private IslandCommand() {}

    public static LiteralCommandNode<CommandSourceStack> create(GameplayPlugin plugin) {
        return Commands.literal("is")
                .then(Commands.literal("home")
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.islands().byOwner(player.getUniqueId()).ifPresentOrElse(
                                        island -> plugin.islands().teleportHome(player, island),
                                        () -> player.sendMessage(Text.prefixed(
                                                "<error>Du hast noch keine Insel. <gray>Nutze <primary>/is"))))))
                .then(Commands.literal("profiles")
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                new ProfilesMenu(plugin, player).open())))
                .then(Commands.literal("invite")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                                    Player target = Bukkit.getPlayerExact(
                                            StringArgumentType.getString(ctx, "spieler"));
                                    if (target == null || target.equals(player)) {
                                        player.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
                                        return;
                                    }
                                    plugin.islands().byOwner(player.getUniqueId()).ifPresentOrElse(island -> {
                                        if (!island.owner().equals(player.getUniqueId())) {
                                            player.sendMessage(Text.prefixed(
                                                    "<error>Nur der Profil-Besitzer kann einladen."));
                                            return;
                                        }
                                        plugin.islands().invite(player, target, island);
                                    }, () -> player.sendMessage(Text.prefixed("<error>Kein aktives Profil.")));
                                }))))
                .then(Commands.literal("accept")
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.islands().acceptInvite(player))))
                .then(Commands.literal("create")
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            if (plugin.islands().byOwner(player.getUniqueId()).isPresent()) {
                                player.sendMessage(Text.prefixed("<error>Du hast bereits eine Insel."));
                                return;
                            }
                            new de.crafterteam.gameplay.gui.PathMenu(plugin, player).open();
                        })))
                .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                    var island = plugin.islands().byOwner(player.getUniqueId());
                    // ohne Profil → Startwahl, Citybuild-Starter ohne Skyblock → Freischalt-Menü
                    if (island.isEmpty() || !island.get().skyUnlocked()) {
                        new de.crafterteam.gameplay.gui.PathMenu(plugin, player).open();
                    } else {
                        new IslandMenu(plugin, player).open();
                    }
                }))
                .build();
    }

    private static int asPlayer(CommandSourceStack source, java.util.function.Consumer<Player> action) {
        if (source.getSender() instanceof Player player) {
            action.accept(player);
        } else {
            source.getSender().sendMessage(Text.prefixed("<error>Nur für Spieler."));
        }
        return Command.SINGLE_SUCCESS;
    }
}
