package de.crafterteam.core.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.CrafterCorePlugin;
import de.crafterteam.core.gui.DemoMenu;
import de.crafterteam.core.text.Text;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

/**
 * /ccore – moderner Brigadier-Befehl (Paper Command API).
 *   /ccore info    – Status der Suite
 *   /ccore demo    – GUI-Framework-Demo öffnen
 *   /ccore reload  – Konfiguration neu laden (crafterteam.admin)
 */
public final class CoreCommand {

    private CoreCommand() {}

    public static LiteralCommandNode<CommandSourceStack> create(CrafterCorePlugin plugin) {
        return Commands.literal("ccore")
                .then(Commands.literal("info")
                        .executes(ctx -> {
                            var sender = ctx.getSource().getSender();
                            sender.sendMessage(Text.prefixed(
                                    "<accent><bold>CrafterCore</bold></accent> <gray>v" +
                                    plugin.plugin().getPluginMeta().getVersion()));
                            sender.sendMessage(Text.prefixed("<gray>Datenbank: " +
                                    (plugin.database().isConnected()
                                            ? "<success>verbunden</success>"
                                            : "<error>getrennt</error>")));
                            sender.sendMessage(Text.prefixed(
                                    "<gray>Module: <primary>Core</primary> <dark_gray>(Bank, Ranks, Social, Gameplay folgen)"));
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("demo")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(
                                        Text.prefixed(plugin.coreConfig().message("players-only")));
                                return Command.SINGLE_SUCCESS;
                            }
                            new DemoMenu(player).open();
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("reload")
                        .requires(src -> src.getSender().hasPermission("crafterteam.admin"))
                        .executes(ctx -> {
                            plugin.reload();
                            ctx.getSource().getSender().sendMessage(
                                    Text.prefixed(plugin.coreConfig().message("reloaded")));
                            return Command.SINGLE_SUCCESS;
                        }))
                .executes(ctx -> {
                    ctx.getSource().getSender().sendMessage(Text.prefixed(
                            "<gray>Nutze <primary>/ccore info</primary><gray>, <primary>/ccore demo</primary> <gray>oder <primary>/ccore reload</primary>"));
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }
}
