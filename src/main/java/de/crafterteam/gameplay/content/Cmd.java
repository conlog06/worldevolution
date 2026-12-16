package de.crafterteam.gameplay.content;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import de.crafterteam.core.text.Text;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.BiConsumer;

/** Kurzform für einfache Befehle: /name [args …] → handler(sender, args). */
public final class Cmd {

    private Cmd() {}

    public static void register(Commands registrar, String name, List<String> aliases, String description,
                                String permission, BiConsumer<CommandSender, String[]> handler) {
        var node = Commands.literal(name)
                .requires(src -> permission == null || src.getSender().hasPermission(permission))
                .executes(ctx -> run(ctx.getSource(), "", handler))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .executes(ctx -> run(ctx.getSource(), StringArgumentType.getString(ctx, "args"), handler)))
                .build();
        registrar.register(node, description, aliases);
    }

    /** Nur für Spieler. */
    public static void player(Commands registrar, String name, List<String> aliases, String description,
                              BiConsumer<Player, String[]> handler) {
        register(registrar, name, aliases, description, null, (sender, args) -> {
            if (sender instanceof Player p) handler.accept(p, args);
            else sender.sendMessage(Text.prefixed("<error>Nur für Spieler."));
        });
    }

    private static int run(CommandSourceStack src, String raw, BiConsumer<CommandSender, String[]> handler) {
        String[] args = raw.isBlank() ? new String[0] : raw.trim().split("\\s+");
        handler.accept(src.getSender(), args);
        return Command.SINGLE_SUCCESS;
    }
}
