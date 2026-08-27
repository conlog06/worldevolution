package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.crates.CrateManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** 🎁 Crates öffnen – zeigt deine Keys, Klick öffnet. */
public final class CratesMenu extends Menu {

    private static final int[] SLOTS = {11, 13, 15};

    private final GameplayPlugin plugin;

    public CratesMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴄʀᴀᴛᴇꜱ</bold></accent> <dark_gray>┃ <gray>Deine Keys", 4);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        item(4, ItemBuilder.of(Material.TRIPWIRE_HOOK)
                .name("<accent><bold>🎁 Crates & Keys</bold></accent>")
                .lore("<gray>Keys gibt's aus <light_purple>Mythic-LuckyBlocks</light_purple>,",
                      "<gray>vom <red>Welt-Boss</red> <gray>und bei Events!")
                .glow(true).build());

        List<CrateManager.Crate> crates = plugin.crates().all().stream().toList();
        for (int i = 0; i < crates.size() && i < SLOTS.length; i++) {
            CrateManager.Crate crate = crates.get(i);
            int keys = plugin.crates().countKeys(viewer, crate);
            button(SLOTS[i], ItemBuilder.of(crate.icon())
                            .name(crate.name())
                            .lore("<primary>✦ <gray>Deine Keys <dark_gray>» <white>" + keys, "",
                                  keys > 0 ? "<success>▶ Klicke zum Öffnen!"
                                           : "<gray>Kein Key vorhanden.")
                            .glow(keys > 0).build(),
                    e -> {
                        if (plugin.crates().consumeKey(viewer, crate)) {
                            new CrateOpenMenu(plugin, viewer, crate).open();
                        }
                    });
        }

        closeButton(31);
        fill();
    }
}
