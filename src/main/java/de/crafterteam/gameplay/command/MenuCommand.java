package de.crafterteam.gameplay.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.gui.MainMenu;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

/** /menu – World-Evolution-Hauptmenü. */
public final class MenuCommand {

    private MenuCommand() {}

    public static LiteralCommandNode<CommandSourceStack> create(GameplayPlugin plugin) {
        return Commands.literal("menu")
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        new MainMenu(plugin, player).open();
                    } else {
                        ctx.getSource().getSender().sendMessage(Text.prefixed("<error>Nur für Spieler."));
                    }
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }
}
