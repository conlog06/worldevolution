package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;

/**
 * 🍲 Kochen & Brauen: eigene Gerichte an der Werkbank (siehe {@code /rezepte}), die beim Essen/Trinken Buffs geben.
 */
public final class Cooking implements Feature, Listener {

    private record Dish(String id, String name, Material base, String desc, List<Material> ingredients, PotionEffect... effects) {}

    private static final int MIN = 20 * 60;

    private static final List<Dish> DISHES = List.of(
            new Dish("bergmannseintopf", "<gold>⛏ Bergmannseintopf", Material.RABBIT_STEW, "Eile II · 5 min",
                    List.of(Material.BOWL, Material.BAKED_POTATO, Material.COOKED_BEEF, Material.CARROT, Material.COAL),
                    new PotionEffect(PotionEffectType.HASTE, 5 * MIN, 1)),
            new Dish("holzfaellerbrot", "<green>🪓 Holzfäller-Brot", Material.BREAD, "Stärke I · Eile I · 4 min",
                    List.of(Material.BREAD, Material.HONEY_BOTTLE, Material.APPLE),
                    new PotionEffect(PotionEffectType.STRENGTH, 4 * MIN, 0), new PotionEffect(PotionEffectType.HASTE, 4 * MIN, 0)),
            new Dish("fischerpfanne", "<aqua>🎣 Fischerpfanne", Material.COOKED_SALMON, "Glück I · Unterwasseratmung · 8 min",
                    List.of(Material.COOKED_SALMON, Material.COOKED_COD, Material.KELP, Material.LILY_PAD),
                    new PotionEffect(PotionEffectType.LUCK, 8 * MIN, 0), new PotionEffect(PotionEffectType.WATER_BREATHING, 8 * MIN, 0)),
            new Dish("sternensuppe", "<light_purple>✨ Sternensuppe", Material.BEETROOT_SOUP, "Nachtsicht · Tempo I · 6 min",
                    List.of(Material.BOWL, Material.GLOW_BERRIES, Material.GLOWSTONE_DUST, Material.BEETROOT),
                    new PotionEffect(PotionEffectType.NIGHT_VISION, 6 * MIN, 0), new PotionEffect(PotionEffectType.SPEED, 6 * MIN, 0)),
            new Dish("kriegerkeule", "<red>⚔ Krieger-Keule", Material.COOKED_PORKCHOP, "Resistenz I · Absorption II · 3 min",
                    List.of(Material.COOKED_PORKCHOP, Material.GOLDEN_CARROT, Material.BLAZE_POWDER),
                    new PotionEffect(PotionEffectType.RESISTANCE, 3 * MIN, 0), new PotionEffect(PotionEffectType.ABSORPTION, 3 * MIN, 1)),
            new Dish("gluehwein", "<dark_red>🍷 Glühwein", Material.HONEY_BOTTLE, "Regeneration I · Feuerresistenz · 3 min",
                    List.of(Material.GLASS_BOTTLE, Material.SWEET_BERRIES, Material.SWEET_BERRIES, Material.SUGAR, Material.BLAZE_POWDER),
                    new PotionEffect(PotionEffectType.REGENERATION, 3 * MIN, 0), new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 3 * MIN, 0)),
            new Dish("bauernfruehstueck", "<yellow>🌾 Bauernfrühstück", Material.MUSHROOM_STEW, "Sättigung · Sprungkraft I · 5 min",
                    List.of(Material.BOWL, Material.EGG, Material.BAKED_POTATO, Material.BROWN_MUSHROOM, Material.WHEAT),
                    new PotionEffect(PotionEffectType.SATURATION, 40, 1), new PotionEffect(PotionEffectType.JUMP_BOOST, 5 * MIN, 0)),
            new Dish("lebkuchenkakao", "<gold>☕ Lebkuchen-Kakao", Material.HONEY_BOTTLE, "Tempo II · Eile I · 4 min",
                    List.of(Material.GLASS_BOTTLE, Material.COCOA_BEANS, Material.MILK_BUCKET, Material.COOKIE),
                    new PotionEffect(PotionEffectType.SPEED, 4 * MIN, 1), new PotionEffect(PotionEffectType.HASTE, 4 * MIN, 0)));

    private final GameplayPlugin plugin;

    public Cooking(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        var items = plugin.customItems();
        for (Dish d : DISHES)
            items.register(d.id(), () -> items.tag(ItemBuilder.of(d.base()).name(d.name()).lore("<gray>" + d.desc(), "<dark_gray>Gericht · /rezepte").glow(true).build(), d.id()));
    }

    @Override
    public void enable() {
        for (Dish d : DISHES) {
            List<RecipeChoice> in = new ArrayList<>();
            for (Material m : d.ingredients()) in.add(new RecipeChoice.MaterialChoice(m));
            Recipes.shapeless(plugin, "Kochen & Brauen", "dish_" + d.id(), plugin.customItems().create(d.id()), in, d.desc());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        String id = plugin.customItems().idOf(e.getItem());
        if (id == null) return;
        for (Dish d : DISHES) {
            if (!d.id().equals(id)) continue;
            Player p = e.getPlayer();
            for (PotionEffect pe : d.effects()) p.addPotionEffect(pe);
            p.sendActionBar(Text.mm(d.name() + " <gray>– " + d.desc()));
            return;
        }
    }
}
