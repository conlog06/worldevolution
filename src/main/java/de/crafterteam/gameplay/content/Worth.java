package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 💎 Itemwert wie auf SMP-Servern: jedes Item hat einen Wert (Shop-Verkaufspreis, Grundwerte
 * oder aus den Rezepten berechnet). Anzeige in der Actionbar beim Halten, {@code /wert} und {@code /wert inv}.
 */
public final class Worth implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Map<Material, Double> base = new EnumMap<>(Material.class);
    private final Map<Material, Double> cache = new EnumMap<>(Material.class);
    private final Map<Material, List<Recipe>> recipes = new EnumMap<>(Material.class);
    private static Worth instance;
    private final Features features;
    private WorthLore lore;

    public Worth(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        instance = this;
    }

    /** Wert eines Items (pro Stück) – 0 = kein Wert. Für andere Features. */
    public static double of(ItemStack it) {
        return instance == null || it == null ? 0 : instance.worth(it.getType());
    }

    private static final Object[][] DEFAULTS = {
            {Material.COBBLESTONE, 0.5}, {Material.STONE, 1}, {Material.DIRT, 0.2}, {Material.GRASS_BLOCK, 1}, {Material.SAND, 1},
            {Material.GRAVEL, 0.5}, {Material.CLAY_BALL, 1}, {Material.NETHERRACK, 0.2}, {Material.END_STONE, 2}, {Material.DEEPSLATE, 1},
            {Material.COBBLED_DEEPSLATE, 0.5}, {Material.OAK_LOG, 2}, {Material.SPRUCE_LOG, 2}, {Material.BIRCH_LOG, 2}, {Material.JUNGLE_LOG, 2},
            {Material.ACACIA_LOG, 2}, {Material.DARK_OAK_LOG, 2}, {Material.MANGROVE_LOG, 2}, {Material.CHERRY_LOG, 2.5}, {Material.CRIMSON_STEM, 3},
            {Material.WARPED_STEM, 3}, {Material.PALE_OAK_LOG, 3}, {Material.BAMBOO, 0.3}, {Material.COAL, 3}, {Material.RAW_IRON, 8},
            {Material.IRON_INGOT, 10}, {Material.RAW_GOLD, 15}, {Material.GOLD_INGOT, 18}, {Material.RAW_COPPER, 3}, {Material.COPPER_INGOT, 4},
            {Material.REDSTONE, 4}, {Material.LAPIS_LAZULI, 5}, {Material.DIAMOND, 150}, {Material.EMERALD, 100}, {Material.QUARTZ, 4},
            {Material.NETHERITE_SCRAP, 600}, {Material.ANCIENT_DEBRIS, 650}, {Material.AMETHYST_SHARD, 3}, {Material.GLOWSTONE_DUST, 3},
            {Material.WHEAT, 2}, {Material.CARROT, 2}, {Material.POTATO, 2}, {Material.BEETROOT, 2}, {Material.SUGAR_CANE, 3},
            {Material.PUMPKIN, 4}, {Material.MELON_SLICE, 1}, {Material.COCOA_BEANS, 2}, {Material.CACTUS, 2}, {Material.NETHER_WART, 3},
            {Material.SWEET_BERRIES, 1}, {Material.APPLE, 3}, {Material.EGG, 1}, {Material.FEATHER, 1}, {Material.LEATHER, 4},
            {Material.STRING, 2}, {Material.BONE, 2}, {Material.GUNPOWDER, 4}, {Material.SPIDER_EYE, 3}, {Material.ROTTEN_FLESH, 0.5},
            {Material.ENDER_PEARL, 40}, {Material.BLAZE_ROD, 20}, {Material.GHAST_TEAR, 40}, {Material.SLIME_BALL, 6}, {Material.MAGMA_CREAM, 8},
            {Material.PRISMARINE_SHARD, 4}, {Material.PRISMARINE_CRYSTALS, 5}, {Material.INK_SAC, 2}, {Material.GLOW_INK_SAC, 5},
            {Material.BEEF, 3}, {Material.PORKCHOP, 3}, {Material.CHICKEN, 2}, {Material.MUTTON, 2}, {Material.RABBIT, 3}, {Material.COD, 2},
            {Material.SALMON, 3}, {Material.WHITE_WOOL, 3}, {Material.SHULKER_SHELL, 250}, {Material.NETHER_STAR, 5000}, {Material.DRAGON_EGG, 25000},
            {Material.ELYTRA, 15000}, {Material.TOTEM_OF_UNDYING, 2500}, {Material.TRIDENT, 3000}, {Material.HEART_OF_THE_SEA, 2000},
            {Material.ECHO_SHARD, 300}, {Material.ENCHANTED_GOLDEN_APPLE, 4000}, {Material.SPONGE, 300}, {Material.WITHER_SKELETON_SKULL, 1500},
            {Material.OBSIDIAN, 10}, {Material.ICE, 2}, {Material.SNOWBALL, 0.2}, {Material.HONEYCOMB, 5}, {Material.HONEY_BOTTLE, 6},
            {Material.BREEZE_ROD, 30}, {Material.HEAVY_CORE, 4000}, {Material.TURTLE_SCUTE, 50}, {Material.ARMADILLO_SCUTE, 20}, {Material.PHANTOM_MEMBRANE, 25},
            {Material.FLINT, 1}, {Material.SEA_PICKLE, 2}, {Material.KELP, 0.5}, {Material.MOSS_BLOCK, 2}, {Material.CHORUS_FRUIT, 3},
            {Material.WATER_BUCKET, 12}, {Material.LAVA_BUCKET, 15}, {Material.MILK_BUCKET, 12},
    };

    @Override
    public void enable() {
        for (Object[] d : DEFAULTS) base.put((Material) d[0], ((Number) d[1]).doubleValue());
        ConfigurationSection shop = plugin.getConfig().getConfigurationSection("shop.categories");
        if (shop != null) for (String cat : shop.getKeys(false)) {
            ConfigurationSection items = shop.getConfigurationSection(cat + ".items");
            if (items == null) continue;
            for (String m : items.getKeys(false)) {
                Material mat = Material.matchMaterial(m);
                long sell = items.getLong(m + ".sell", 0);
                if (mat != null && sell > 0) base.put(mat, (double) sell);
            }
        }
        ConfigurationSection over = plugin.getConfig().getConfigurationSection("worth.overrides");
        if (over != null) for (String m : over.getKeys(false)) {
            Material mat = Material.matchMaterial(m);
            if (mat != null) base.put(mat, over.getDouble(m));
        }
        var it = plugin.getServer().recipeIterator();
        while (it.hasNext()) {
            Recipe r = it.next();
            if (r == null || r.getResult().getType().isAir()) continue;
            if (!(r instanceof ShapedRecipe || r instanceof ShapelessRecipe || r instanceof CookingRecipe<?>)) continue;
            if (r instanceof org.bukkit.Keyed k && !k.getKey().getNamespace().equals("minecraft")) continue;
            recipes.computeIfAbsent(r.getResult().getType(), k -> new ArrayList<>()).add(r);
        }
        // alle Werte einmal vorberechnen → danach nur noch Lesezugriffe (auch aus Netzwerk-Threads)
        for (Material m : Material.values()) if (!m.isLegacy() && m.isItem()) worth(m);
        if (plugin.getConfig().getBoolean("worth.lore", true)) {
            lore = new WorthLore(plugin, features, this);
            if (!lore.start()) lore = null;
        }
    }

    @Override
    public void onLoaded(Player p) {
        if (lore != null) lore.inject(p);
    }

    @Override
    public void disable() {
        if (lore != null) lore.stop();
    }

    public double worth(Material m) {
        Double c = cache.get(m);
        if (c != null) return c;
        double v = compute(m, new HashSet<>());
        cache.put(m, v);
        return v;
    }

    private double compute(Material m, Set<Material> visiting) {
        Double b = base.get(m);
        if (b != null) return b;
        Double c = cache.get(m);
        if (c != null) return c;
        if (!visiting.add(m) || visiting.size() > 12) return 0;
        double best = 0;
        for (Recipe r : recipes.getOrDefault(m, List.of())) {
            double sum = 0;
            boolean ok = true;
            List<RecipeChoice> choices = new ArrayList<>();
            if (r instanceof ShapedRecipe s) {
                Map<Character, Integer> counts = new HashMap<>();
                for (String row : s.getShape()) for (char ch : row.toCharArray()) if (ch != ' ') counts.merge(ch, 1, Integer::sum);
                for (var e : counts.entrySet()) {
                    RecipeChoice rc = s.getChoiceMap().get(e.getKey());
                    if (rc != null) for (int i = 0; i < e.getValue(); i++) choices.add(rc);
                }
            } else if (r instanceof ShapelessRecipe s) choices.addAll(s.getChoiceList());
            else if (r instanceof CookingRecipe<?> s) { choices.add(s.getInputChoice()); sum += 0.5; }
            for (RecipeChoice rc : choices) {
                double v = choice(rc, visiting);
                if (v <= 0) { ok = false; break; }
                sum += v;
            }
            if (!ok) continue;
            double per = sum / Math.max(1, r.getResult().getAmount());
            if (best == 0 || per < best) best = per; // günstigstes Rezept zählt
        }
        visiting.remove(m);
        if (best > 0) cache.put(m, best);
        return best;
    }

    private double choice(RecipeChoice rc, Set<Material> visiting) {
        double best = 0;
        List<Material> mats = new ArrayList<>();
        if (rc instanceof RecipeChoice.MaterialChoice mc) mats.addAll(mc.getChoices());
        else if (rc instanceof RecipeChoice.ExactChoice ec) for (ItemStack i : ec.getChoices()) mats.add(i.getType());
        for (Material mm : mats) {
            double v = compute(mm, visiting);
            if (v > 0 && (best == 0 || v < best)) best = v;
        }
        return best;
    }

    static String fmt(double v) {
        return v >= 100 || v == Math.floor(v) ? String.format("%,d", Math.round(v)) : String.format("%,.1f", v);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) {
        if (!plugin.getConfig().getBoolean("worth.actionbar", true)) return;
        ItemStack it = e.getPlayer().getInventory().getItem(e.getNewSlot());
        if (it == null || it.getType().isAir() || plugin.customItems().idOf(it) != null) return;
        double w = worth(it.getType());
        if (w <= 0) return;
        e.getPlayer().sendActionBar(Text.mm("<gray>Wert <dark_gray>» <gold>" + fmt(w) + " ⛁" + (it.getAmount() > 1
                ? " <dark_gray>· <gray>Stack <gold>" + fmt(w * it.getAmount()) + " ⛁" : "")));
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "wert", List.of("worth", "itemwert"), "Wert des Items in der Hand (/wert inv = ganzes Inventar)", (p, a) -> {
            if (a.length > 0 && a[0].equalsIgnoreCase("anzeige")) {
                if (lore == null) { p.sendMessage(Text.prefixed("<gray>Die Anzeige in der Beschreibung ist auf diesem Server aus.")); return; }
                p.sendMessage(Text.prefixed(lore.toggle(p) ? "<success>💎 Itemwert in der Beschreibung: an" : "<gray>💎 Itemwert in der Beschreibung: aus"));
                return;
            }
            if (a.length > 0 && (a[0].equalsIgnoreCase("inv") || a[0].equalsIgnoreCase("inventar"))) {
                double total = 0;
                Map<Material, Double> top = new EnumMap<>(Material.class);
                for (ItemStack it : p.getInventory().getContents()) {
                    if (it == null || plugin.customItems().idOf(it) != null) continue;
                    double v = worth(it.getType()) * it.getAmount();
                    total += v;
                    if (v > 0) top.merge(it.getType(), v, Double::sum);
                }
                p.sendMessage(Text.prefixed("<gray>Inventarwert: <gold>" + fmt(total) + " ⛁"));
                top.entrySet().stream().sorted(Map.Entry.<Material, Double>comparingByValue().reversed()).limit(5).forEach(en ->
                        p.sendMessage(Text.mm("  <dark_gray>• <white>" + en.getKey().name().toLowerCase().replace('_', ' ') + " <gray>» <gold>" + fmt(en.getValue()) + " ⛁")));
                return;
            }
            ItemStack it = p.getInventory().getItemInMainHand();
            if (it.getType().isAir()) { p.sendMessage(Text.prefixed("<gray>Nimm ein Item in die Hand. <dark_gray>(/wert inv für alles)")); return; }
            double w = worth(it.getType());
            p.sendMessage(Text.prefixed(w <= 0 ? "<gray>Dieses Item hat keinen festen Wert."
                    : "<white>" + it.getType().name().toLowerCase().replace('_', ' ') + " <gray>» <gold>" + fmt(w) + " ⛁ <gray>pro Stück"
                    + (it.getAmount() > 1 ? " <dark_gray>· <gold>" + fmt(w * it.getAmount()) + " ⛁ <gray>für " + it.getAmount() : "")));
        });
    }
}
