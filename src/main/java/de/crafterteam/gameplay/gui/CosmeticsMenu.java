package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.cosmetics.CosmeticsManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** ✨ Cosmetics: Trails (Reihe 1) & Pets (Reihe 2), Klick = an/aus. */
public final class CosmeticsMenu extends Menu {

    private static final int[] TRAIL_SLOTS = {10, 11, 12, 13, 14, 15, 16};
    private static final int[] PET_SLOTS = {28, 29, 30, 31, 32, 33, 34};

    private final GameplayPlugin plugin;

    public CosmeticsMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴄᴏꜱᴍᴇᴛɪᴄꜱ</bold></accent> <dark_gray>┃ <gray>Trails & Pets", 6);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        CosmeticsManager cosmetics = plugin.cosmetics();

        item(4, ItemBuilder.of(Material.NETHER_STAR)
                .name("<accent><bold>✨ Cosmetics</bold></accent>")
                .lore("<gray>Reihe 1 <dark_gray>» <white>Partikel-Trails",
                      "<gray>Reihe 2 <dark_gray>» <white>Pets (folgen dir überall hin)",
                      "<gray>Klick <dark_gray>» <white>auswählen / abwählen").glow(true).build());

        List<CosmeticsManager.Trail> trails = cosmetics.trails().stream().toList();
        for (int i = 0; i < trails.size() && i < TRAIL_SLOTS.length; i++) {
            CosmeticsManager.Trail trail = trails.get(i);
            boolean active = trail.id().equals(cosmetics.trailOf(viewer.getUniqueId()));
            button(TRAIL_SLOTS[i], ItemBuilder.of(trail.icon())
                            .name(trail.name() + (active ? " <success>✔" : ""))
                            .lore("<gray>Trail", "",
                                  active ? "<error>▶ Klicke zum Abwählen"
                                         : "<primary>▶ Klicke zum Auswählen")
                            .glow(active).build(),
                    e -> {
                        cosmetics.selectTrail(viewer, active ? null : trail);
                        refresh();
                    });
        }

        List<CosmeticsManager.PetDef> pets = cosmetics.pets().stream().toList();
        for (int i = 0; i < pets.size() && i < PET_SLOTS.length; i++) {
            CosmeticsManager.PetDef pet = pets.get(i);
            boolean active = pet.id().equals(cosmetics.petOf(viewer.getUniqueId()));
            button(PET_SLOTS[i], ItemBuilder.of(pet.icon())
                            .name(pet.name() + (active ? " <success>✔" : ""))
                            .lore("<gray>Pet", "",
                                  active ? "<error>▶ Klicke zum Abwählen"
                                         : "<primary>▶ Klicke zum Auswählen")
                            .glow(active).build(),
                    e -> {
                        cosmetics.selectPet(viewer, active ? null : pet);
                        refresh();
                    });
        }

        closeButton(49);
        fill();
    }
}
