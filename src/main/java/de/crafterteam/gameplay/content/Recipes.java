package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 📜 Eigene Rezepte (Boss-Siegel, Gerichte …) – zentral registriert, im Rezeptbuch freigeschaltet
 * und unter {@code /rezepte} mit Zutaten anzeigbar. Eigene Items lassen sich NICHT in
 * Vanilla-Rezepten verbrauchen (z. B. Siegel-Fragment als Amethyst).
 */
public final class Recipes implements Feature, Listener {

    public record Entry(String category, NamespacedKey key, ItemStack result, List<ItemStack> ingredients, String hint) {}

    private static final List<Entry> ENTRIES = new ArrayList<>();
    private final GameplayPlugin plugin;

    public Recipes(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
    }

    private static ItemStack show(RecipeChoice c) {
        if (c instanceof RecipeChoice.ExactChoice e) return e.getItemStack().clone();
        if (c instanceof RecipeChoice.MaterialChoice m) return new ItemStack(m.getChoices().getFirst());
        return new ItemStack(Material.BARRIER);
    }

    /** Geformtes Rezept registrieren */
    public static void shaped(GameplayPlugin plugin, String category, String id, ItemStack result, String[] shape,
                              Map<Character, RecipeChoice> ingredients, String hint) {
        NamespacedKey key = new NamespacedKey(plugin, id);
        plugin.getServer().removeRecipe(key);
        ShapedRecipe r = new ShapedRecipe(key, result);
        r.shape(shape);
        ingredients.forEach(r::setIngredient);
        plugin.getServer().addRecipe(r);
        List<ItemStack> grid = new ArrayList<>();
        for (String row : shape) for (char c : row.toCharArray()) grid.add(c == ' ' ? null : show(ingredients.get(c)));
        ENTRIES.removeIf(e -> e.key().equals(key));
        ENTRIES.add(new Entry(category, key, result, grid, hint));
    }

    /** Formloses Rezept registrieren */
    public static void shapeless(GameplayPlugin plugin, String category, String id, ItemStack result, List<RecipeChoice> ingredients, String hint) {
        NamespacedKey key = new NamespacedKey(plugin, id);
        plugin.getServer().removeRecipe(key);
        ShapelessRecipe r = new ShapelessRecipe(key, result);
        ingredients.forEach(r::addIngredient);
        plugin.getServer().addRecipe(r);
        List<ItemStack> grid = new ArrayList<>();
        for (RecipeChoice c : ingredients) grid.add(show(c));
        ENTRIES.removeIf(e -> e.key().equals(key));
        ENTRIES.add(new Entry(category, key, result, grid, hint));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        for (Entry en : ENTRIES) e.getPlayer().discoverRecipe(en.key());
    }

    /** Eigene Items (Siegel-Fragment, Gerichte …) nicht in fremden Rezepten verbrauchen */
    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        Recipe r = e.getRecipe();
        if (r instanceof org.bukkit.Keyed k && k.getKey().getNamespace().equals(plugin.getName().toLowerCase(java.util.Locale.ROOT))) return;
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (it != null && plugin.customItems().idOf(it) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @Override
    public void disable() {
        for (Entry en : ENTRIES) plugin.getServer().removeRecipe(en.key());
    }

    private final class View extends Menu {
        private int page;

        View(Player p) {
            super(p, "<gold><bold>📜 Rezepte", 6);
        }

        @Override
        protected void build() {
            border();
            List<Entry> list = ENTRIES;
            if (list.isEmpty()) { closeButton(49); fill(); return; }
            page = Math.floorMod(page, list.size());
            Entry e = list.get(page);
            int[] grid = {10, 11, 12, 19, 20, 21, 28, 29, 30};
            for (int i = 0; i < grid.length; i++) {
                ItemStack it = i < e.ingredients().size() ? e.ingredients().get(i) : null;
                if (it != null) item(grid[i], it);
            }
            item(23, ItemBuilder.of(Material.CRAFTING_TABLE).name("<gray>→ Werkbank").build());
            item(25, e.result());
            item(4, ItemBuilder.of(Material.BOOK).name("<gold>" + e.category()).lore("<gray>" + e.hint(), "",
                    "<dark_gray>Rezept " + (page + 1) + " / " + list.size()).build());
            button(45, ItemBuilder.of(Material.ARROW).name("<yellow>◀ Zurück").build(), c -> { page--; refresh(); });
            button(53, ItemBuilder.of(Material.ARROW).name("<yellow>Weiter ▶").build(), c -> { page++; refresh(); });
            closeButton(49);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "rezepte", List.of("recipes", "rezept"), "Eigene Rezepte (Boss-Siegel, Gerichte …) ansehen", (p, a) -> new View(p).open());
    }
}
