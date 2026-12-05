package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.PaginatedMenu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.achievements.AchievementManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** 🏆 Achievements-Übersicht (freigeschaltet = leuchtend). */
public final class AchievementsMenu extends PaginatedMenu<AchievementManager.Def> {

    public AchievementsMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴀᴄʜɪᴇᴠᴇᴍᴇɴᴛꜱ</bold></accent> <dark_gray>┃ <gray>Erfolge", 6,
                plugin.achievements().all(),
                def -> render(plugin, viewer, def),
                (def, event) -> { });
    }

    private static ItemStack render(GameplayPlugin plugin, Player viewer, AchievementManager.Def def) {
        boolean done = plugin.achievements().has(viewer.getUniqueId(), def.id());
        String symbol = CrafterAPI.economy().map(e -> e.symbol()).orElse("⛁");
        return de.crafterteam.core.gui.ItemBuilder.of(done ? def.icon() : Material.GRAY_DYE)
                .name(def.name() + (done ? " <success>✔" : " <dark_gray>🔒"))
                .lore("<primary>✦ <gray>Belohnung <dark_gray>» <white>"
                                + String.format("%,d", def.reward()) + " " + symbol, "",
                      done ? "<success>Freigeschaltet!" : "<gray>Noch nicht erreicht.")
                .glow(done).build();
    }
}
