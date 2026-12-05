package de.crafterteam.gameplay.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.gui.PathMenu;
import de.crafterteam.gameplay.path.PathManager;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

/**
 * /skyblock (/sb)  – zur Insel · ohne Profil: Startwahl · gesperrt: Freischalt-Menü
 * /citybuild (/cb) – zum Grundstück · ohne Grundstück: Citybuild-Menü
 * /skyblock menu   – beide Welten im Überblick
 * Im Netzwerk fängt der Proxy (BungeeSystem) die Befehle ab, verbindet auf WorldEvolution und schickt das Ziel hierher.
 */
public final class PathCommands {

    private PathCommands() {}

    public static LiteralCommandNode<CommandSourceStack> skyblock(GameplayPlugin plugin) {
        return Commands.literal("skyblock")
                .then(Commands.literal("menu").executes(ctx -> run(ctx.getSource(), p -> new PathMenu(plugin, p).open())))
                .executes(ctx -> run(ctx.getSource(), p -> plugin.paths().goTo(p, PathManager.Target.SKYBLOCK)))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> citybuild(GameplayPlugin plugin) {
        return Commands.literal("citybuild")
                .then(Commands.literal("menu").executes(ctx -> run(ctx.getSource(), p -> new PathMenu(plugin, p).open())))
                .executes(ctx -> run(ctx.getSource(), p -> plugin.paths().goTo(p, PathManager.Target.CITYBUILD)))
                .build();
    }

    private static int run(CommandSourceStack source, java.util.function.Consumer<Player> action) {
        if (source.getSender() instanceof Player player) {
            action.accept(player);
        } else {
            source.getSender().sendMessage(Text.prefixed("<error>Nur für Spieler."));
        }
        return Command.SINGLE_SUCCESS;
    }
}
