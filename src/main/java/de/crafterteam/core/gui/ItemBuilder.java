package de.crafterteam.core.gui;

import de.crafterteam.core.text.Text;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Fluent-Builder für GUI-Items im Suite-Design.
 *
 * Beispiel:
 *   ItemStack item = ItemBuilder.of(Material.GOLD_INGOT)
 *       .name("<accent><bold>Bank</bold></accent>")
 *       .lore("<gray>Verwalte deine Konten", "", "<primary>▶ Klicke zum Öffnen")
 *       .glow(true)
 *       .build();
 */
public final class ItemBuilder {

    private final ItemStack stack;
    private final List<String> lore = new ArrayList<>();
    private String name;
    private boolean glow;
    private Integer customModelData;
    private OfflinePlayer skullOwner;
    private final java.util.Map<org.bukkit.enchantments.Enchantment, Integer> enchants
            = new java.util.HashMap<>();

    private ItemBuilder(Material material) {
        this.stack = new ItemStack(material);
    }

    public static ItemBuilder of(Material material) {
        return new ItemBuilder(material);
    }

    public ItemBuilder name(String miniMessage) {
        this.name = miniMessage;
        return this;
    }

    public ItemBuilder lore(String... lines) {
        for (String line : lines) lore.add(line);
        return this;
    }

    public ItemBuilder lore(List<String> lines) {
        lore.addAll(lines);
        return this;
    }

    public ItemBuilder amount(int amount) {
        stack.setAmount(Math.max(1, amount));
        return this;
    }

    public ItemBuilder enchant(org.bukkit.enchantments.Enchantment enchantment, int level) {
        this.enchants.put(enchantment, level);
        return this;
    }

    public ItemBuilder glow(boolean glow) {
        this.glow = glow;
        return this;
    }

    /** Für das LuckyBlock-/Suite-Texturepack (Custom Model Data). */
    public ItemBuilder model(int customModelData) {
        this.customModelData = customModelData;
        return this;
    }

    /** Spielerkopf – Material muss PLAYER_HEAD sein. */
    public ItemBuilder skull(OfflinePlayer owner) {
        this.skullOwner = owner;
        return this;
    }

    public ItemStack build() {
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;

        if (name != null) meta.displayName(Text.item(name));
        if (!lore.isEmpty()) meta.lore(lore.stream().map(Text::item).toList());
        if (customModelData != null) {
            // Neue Component-API (setCustomModelData ist seit 1.21.5 deprecated)
            var component = meta.getCustomModelDataComponent();
            component.setFloats(java.util.List.of(customModelData.floatValue()));
            meta.setCustomModelDataComponent(component);
        }
        enchants.forEach((enchantment, level) -> meta.addEnchant(enchantment, level, true));
        if (glow) meta.setEnchantmentGlintOverride(true);
        if (skullOwner != null && meta instanceof SkullMeta skull) skull.setOwningPlayer(skullOwner);

        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        stack.setItemMeta(meta);
        return stack;
    }
}
