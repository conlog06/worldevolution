package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.PaginatedMenu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.fishing.FishingManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Set;

/** 🎣 Fisch-Sammlung: alle 1000 Fische, entdeckt = farbig, unbekannt = grau. */
public final class FishMenu extends PaginatedMenu<FishingManager.Fish> {

    public FishMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ꜰɪꜱᴄʜᴇ</bold></accent> <dark_gray>┃ <gray>Sammlung: "
                        + plugin.fishing().collectionOf(viewer.getUniqueId()).size() + " / 1000", 6,
                plugin.fishing().all().stream()
                        .sorted(java.util.Comparator
                                .comparing((FishingManager.Fish f) -> f.rarity().ordinal()).reversed()
                                .thenComparing(FishingManager.Fish::id)).toList(),
                fish -> render(plugin.fishing().collectionOf(viewer.getUniqueId()), fish),
                (fish, event) -> { });
    }

    private static ItemStack render(Set<Integer> owned, FishingManager.Fish fish) {
        boolean found = owned.contains(fish.id());
        return ItemBuilder.of(found ? fish.material() : Material.GRAY_DYE)
                .name(found ? fish.rarity().color + fish.name()
                            : "<dark_gray>#" + String.format("%03d", fish.id()) + " ???")
                .lore(found
                        ? new String[]{"<primary>✦ <gray>Rarität <dark_gray>» "
                                + fish.rarity().color + fish.rarity().label,
                                "<primary>✦ <gray>Größe <dark_gray>» <white>"
                                + fish.minCm() + "–" + fish.maxCm() + " cm",
                                "<success>✔ In deiner Sammlung"}
                        : new String[]{"<gray>Noch nicht gefangen."})
                .glow(found && fish.rarity().ordinal() >= 2).build();
    }
}
