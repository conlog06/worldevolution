package de.crafterteam.core.gui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Menü mit Seiten – ideal für Freundeslisten, Clan-Mitglieder, Shop-Kategorien.
 *
 * Beispiel:
 *   new PaginatedMenu<>(player, "<accent>Freunde</accent>", 6, friends,
 *       friend -> ItemBuilder.of(Material.PLAYER_HEAD).skull(friend).name(friend.getName()).build(),
 *       (friend, event) -> ...klick...
 *   ).open();
 */
public class PaginatedMenu<T> extends Menu {

    /** Innenfläche eines 6-Zeilen-Menüs (ohne Rahmen). */
    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final List<T> entries;
    private final Function<T, ItemStack> renderer;
    private final BiConsumer<T, InventoryClickEvent> clickHandler;
    private int page = 0;

    public PaginatedMenu(Player viewer, String title, int rows, List<T> entries,
                         Function<T, ItemStack> renderer,
                         BiConsumer<T, InventoryClickEvent> clickHandler) {
        super(viewer, title, rows);
        this.entries = entries;
        this.renderer = renderer;
        this.clickHandler = clickHandler;
    }

    @Override
    protected void build() {
        border();
        int perPage = CONTENT_SLOTS.length;
        int maxPage = Math.max(0, (entries.size() - 1) / perPage);
        page = Math.clamp(page, 0, maxPage);

        int start = page * perPage;
        for (int i = 0; i < perPage; i++) {
            int index = start + i;
            if (index >= entries.size()) break;
            T entry = entries.get(index);
            button(CONTENT_SLOTS[i], renderer.apply(entry),
                    event -> clickHandler.accept(entry, event));
        }

        // Navigation
        if (page > 0) {
            button(48, ItemBuilder.of(Material.ARROW)
                            .name("<primary>◀ Vorherige Seite")
                            .lore("<gray>Seite <white>" + page + "<gray>/<white>" + (maxPage + 1)).build(),
                    e -> { page--; refresh(); });
        }
        item(49, ItemBuilder.of(Material.PAPER)
                .name("<accent>Seite " + (page + 1) + " / " + (maxPage + 1) + "</accent>")
                .lore("<gray>" + entries.size() + " Einträge").build());
        if (page < maxPage) {
            button(50, ItemBuilder.of(Material.ARROW)
                            .name("<primary>Nächste Seite ▶")
                            .lore("<gray>Seite <white>" + (page + 2) + "<gray>/<white>" + (maxPage + 1)).build(),
                    e -> { page++; refresh(); });
        }
        closeButton(53);
    }
}
