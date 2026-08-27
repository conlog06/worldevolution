package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.PaginatedMenu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.stream.IntStream;

/** 🎫 Battlepass: alle Level mit Free-/Premium-Belohnung, Klick holt beide verfügbaren ab. */
public final class BattlepassMenu extends PaginatedMenu<Integer> {

    public BattlepassMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer,
                "<accent><bold>ʙᴀᴛᴛʟᴇᴘᴀꜱꜱ</bold></accent> <dark_gray>┃ <gray>Level "
                        + plugin.battlepass().levelOf(viewer.getUniqueId())
                        + (plugin.battlepass().stateOf(viewer.getUniqueId()).premium()
                                ? " <gold>★ Premium" : ""), 6,
                IntStream.rangeClosed(1, plugin.battlepass().maxLevel()).boxed().toList(),
                level -> render(plugin, viewer, level),
                (level, event) -> {
                    Player clicker = (Player) event.getWhoClicked();
                    boolean any = plugin.battlepass().claim(clicker, level, false);
                    any |= plugin.battlepass().claim(clicker, level, true);
                    if (any) {
                        clicker.sendMessage(Text.prefixed("<success>Level-" + level + "-Belohnung abgeholt!"));
                        new BattlepassMenu(plugin, clicker).open();
                    } else if (plugin.battlepass().levelOf(clicker.getUniqueId()) < level) {
                        clicker.sendMessage(Text.prefixed("<error>Level noch nicht erreicht. "
                                + "<gray>XP: OneBlock, LuckyBlocks, Quests & Job-Level."));
                    }
                });
    }

    private static ItemStack render(GameplayPlugin plugin, Player viewer, int level) {
        var bp = plugin.battlepass();
        int playerLevel = bp.levelOf(viewer.getUniqueId());
        boolean reached = playerLevel >= level;
        boolean premium = bp.stateOf(viewer.getUniqueId()).premium();
        boolean freeClaimed = bp.claimed(viewer.getUniqueId(), level, false);
        boolean premiumClaimed = bp.claimed(viewer.getUniqueId(), level, true);
        boolean claimable = reached && (!freeClaimed || (premium && !premiumClaimed));

        Material icon = !reached ? Material.GRAY_DYE
                : claimable ? Material.CHEST_MINECART : Material.MINECART;

        var builder = ItemBuilder.of(icon)
                .name("<accent><bold>Level " + level + "</bold></accent>"
                        + (reached ? "" : " <dark_gray>🔒"))
                .lore("<white>Free <dark_gray>» <gray>" + bp.rewardText(level, false)
                                + (freeClaimed ? " <success>✔" : ""),
                      "<gold>Premium <dark_gray>» <gray>" + bp.rewardText(level, true)
                                + (premiumClaimed ? " <success>✔"
                                        : premium ? "" : " <dark_gray>(kein Premium-Pass)"),
                      "", claimable ? "<success>▶ Klicke zum Abholen!"
                              : reached ? "<dark_gray>Alles abgeholt."
                                        : "<gray>Erreiche Level " + level + ".")
                .glow(claimable);
        if (level == 1 && !premium) {
            builder.lore("", "<gold>★ Premium-Pass <dark_gray>» <white>"
                    + String.format("%,d", bp.premiumPrice()) + " <gray>(/bp buy oder /rangshop)");
        }
        return builder.build();
    }
}
