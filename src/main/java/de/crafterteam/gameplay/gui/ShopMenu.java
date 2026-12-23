package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.economy.EconomyProvider;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 🛒 Server-Shop:
 *  Linksklick = 1x kaufen · Shift-Links = 64x kaufen
 *  Rechtsklick = 1x verkaufen · Shift-Rechts = ALLE verkaufen
 */
public final class ShopMenu extends Menu {

    public record ShopItem(Material material, long buy, long sell) {}
    public record Category(String id, String name, Material icon, List<ShopItem> items) {}

    private static final int[] CATEGORY_SLOTS = {11, 13, 15, 20, 22, 24, 29, 31, 33};

    private final GameplayPlugin plugin;

    public ShopMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ꜱʜᴏᴘ</bold></accent> <dark_gray>┃ <gray>Kategorien", 5);
        this.plugin = plugin;
    }

    public static List<Category> loadCategories(GameplayPlugin plugin) {
        List<Category> categories = new ArrayList<>();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("shop.categories");
        if (sec == null) return categories;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection c = sec.getConfigurationSection(key);
            if (c == null) continue;
            List<ShopItem> items = new ArrayList<>();
            ConfigurationSection itemSec = c.getConfigurationSection("items");
            if (itemSec != null) {
                for (String mat : itemSec.getKeys(false)) {
                    items.add(new ShopItem(Material.valueOf(mat),
                            plugin.price(itemSec.getLong(mat + ".buy", 0)),
                            itemSec.getLong(mat + ".sell", 0)));
                }
            }
            categories.add(new Category(key,
                    c.getString("name", key),
                    Material.valueOf(c.getString("icon", "CHEST")), items));
        }
        return categories;
    }

    @Override
    protected void build() {
        border();
        var eco = CrafterAPI.economy().orElse(null);

        item(4, ItemBuilder.of(Material.EMERALD)
                .name("<accent><bold>🛒 Server-Shop</bold></accent>")
                .lore("<primary>✦ <gray>Dein Bargeld <dark_gray>» <white>"
                        + (eco == null ? "–" : eco.format(eco.cachedBalance(viewer.getUniqueId()))))
                .glow(true).build());

        List<Category> categories = loadCategories(plugin);
        for (int i = 0; i < categories.size() && i < CATEGORY_SLOTS.length; i++) {
            Category category = categories.get(i);
            button(CATEGORY_SLOTS[i], ItemBuilder.of(category.icon())
                            .name("<accent><bold>" + category.name() + "</bold></accent>")
                            .lore("<gray>" + category.items().size() + " Artikel", "",
                                  "<primary>▶ Klicke").build(),
                    e -> new ShopCategoryMenu(plugin, viewer, category).open());
        }

        closeButton(40);
        fill();
    }
}

/** Artikel einer Kategorie mit Kauf/Verkauf-Logik. */
final class ShopCategoryMenu extends Menu {

    private static final int[] SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private final GameplayPlugin plugin;
    private final ShopMenu.Category category;

    ShopCategoryMenu(GameplayPlugin plugin, Player viewer, ShopMenu.Category category) {
        super(viewer, "<accent><bold>ꜱʜᴏᴘ</bold></accent> <dark_gray>┃ " + category.name(), 6);
        this.plugin = plugin;
        this.category = category;
    }

    @Override
    protected void build() {
        border();
        EconomyProvider eco = CrafterAPI.economy().orElse(null);
        String symbol = eco == null ? "⛁" : eco.symbol();

        for (int i = 0; i < category.items().size() && i < SLOTS.length; i++) {
            ShopMenu.ShopItem item = category.items().get(i);
            List<String> lore = new ArrayList<>();
            if (item.buy() > 0) lore.add("<success>Kaufen <dark_gray>» <white>"
                    + String.format("%,d", item.buy()) + " " + symbol + " <dark_gray>/Stück");
            if (item.sell() > 0) lore.add("<error>Verkaufen <dark_gray>» <white>"
                    + String.format("%,d", item.sell()) + " " + symbol + " <dark_gray>/Stück");
            lore.add("");
            if (item.buy() > 0) lore.add("<gray>Links <dark_gray>» <white>1x <gray>· Shift-Links <dark_gray>» <white>64x");
            if (item.sell() > 0) lore.add("<gray>Rechts <dark_gray>» <white>1x <gray>· Shift-Rechts <dark_gray>» <white>Alles");

            button(SLOTS[i], ItemBuilder.of(item.material()).lore(lore).build(), e -> {
                if (eco == null) {
                    viewer.sendMessage(Text.prefixed("<error>Economy nicht verfügbar."));
                    return;
                }
                if (e.isLeftClick() && item.buy() > 0) {
                    buy(eco, item, e.isShiftClick() ? 64 : 1);
                } else if (e.isRightClick() && item.sell() > 0) {
                    sell(eco, item, e.isShiftClick() ? Integer.MAX_VALUE : 1);
                }
            });
        }

        button(45, ItemBuilder.of(Material.ARROW).name("<primary>◀ Kategorien").build(),
                e -> new ShopMenu(plugin, viewer).open());
        closeButton(53);
        fill();
    }

    private void buy(EconomyProvider eco, ShopMenu.ShopItem item, int amount) {
        long cost = item.buy() * amount;
        if (viewer.hasPermission("crafterteam.premium.discount")) {
            cost = cost * (100 - plugin.getConfig().getInt("premium.shop-discount-percent", 10)) / 100;
        }
        if (!eco.withdraw(viewer.getUniqueId(), cost)) {
            viewer.sendMessage(Text.prefixed("<error>Nicht genug Bargeld <gray>("
                    + eco.format(cost) + ")"));
            return;
        }
        Map<Integer, ItemStack> leftover = viewer.getInventory()
                .addItem(new ItemStack(item.material(), amount));
        leftover.values().forEach(rest ->
                viewer.getWorld().dropItemNaturally(viewer.getLocation(), rest));
        viewer.sendMessage(Text.prefixed("<success>Gekauft: <white>" + amount + "x "
                + item.material().name() + " <gray>für <white>" + eco.format(cost)));
    }

    private void sell(EconomyProvider eco, ShopMenu.ShopItem item, int maxAmount) {
        int available = 0;
        for (ItemStack stack : viewer.getInventory().getStorageContents()) {
            if (stack != null && stack.getType() == item.material()) available += stack.getAmount();
        }
        int amount = Math.min(available, maxAmount);
        if (amount <= 0) {
            viewer.sendMessage(Text.prefixed("<error>Du hast nichts davon im Inventar."));
            return;
        }
        viewer.getInventory().removeItem(new ItemStack(item.material(), amount));
        long earned = item.sell() * amount;
        if (viewer.hasPermission("crafterteam.premium.sellboost")) earned = earned * 110 / 100;
        eco.deposit(viewer.getUniqueId(), earned);
        plugin.paths().progress().add(viewer, de.crafterteam.gameplay.path.CityProgress.Stat.SOLD, earned);
        viewer.sendMessage(Text.prefixed("<success>Verkauft: <white>" + amount + "x "
                + item.material().name() + " <gray>für <white>" + eco.format(earned)));
    }
}
