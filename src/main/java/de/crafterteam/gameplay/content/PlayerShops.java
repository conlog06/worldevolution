package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.UUID;

/**
 * 🏪 Spieler-Shops (Schild an Truhe/Fass):
 * <pre>
 *   [Shop]        ← Zeile 1
 *   16            ← Menge
 *   K 500         ← K = Spieler kaufen bei dir, V = Spieler verkaufen an dich
 * </pre>
 * Das erste Item in der Truhe legt die Ware fest. Einnahmen landen sofort bzw. beim nächsten Login auf dem Konto.
 */
public final class PlayerShops implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey ownerKey, itemKey, amountKey, priceKey, modeKey;

    public PlayerShops(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.ownerKey = new NamespacedKey(plugin, "shop_owner");
        this.itemKey = new NamespacedKey(plugin, "shop_item");
        this.amountKey = new NamespacedKey(plugin, "shop_amount");
        this.priceKey = new NamespacedKey(plugin, "shop_price");
        this.modeKey = new NamespacedKey(plugin, "shop_mode");
    }

    private boolean allowedWorld(Player p, Block b) {
        var w = b.getWorld();
        Hub hub = features.get(Hub.class);
        if (hub != null && hub.isHub(w)) {
            // Spawn-Stadt: nur im eigenen (gemieteten) Marktstand bzw. auf der eigenen Mietfläche
            Rentals rentals = features.get(Rentals.class);
            return rentals != null && rentals.canBuild(p, b.getLocation());
        }
        return w.equals(plugin.cityWorld()) || w.getName().equals(plugin.getConfig().getString("world.name", "crafter_islands"))
                || plugin.getConfig().getStringList("player-shops.worlds").contains(w.getName());
    }

    private Container attached(Block sign) {
        Block behind;
        if (sign.getBlockData() instanceof WallSign ws) behind = sign.getRelative(ws.getFacing().getOppositeFace());
        else behind = sign.getRelative(BlockFace.DOWN);
        return behind.getState() instanceof Container c ? c : null;
    }

    private static String plain(net.kyori.adventure.text.Component c) {
        return c == null ? "" : PlainTextComponentSerializer.plainText().serialize(c).trim();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreate(SignChangeEvent e) {
        if (!plain(e.line(0)).equalsIgnoreCase("[shop]")) return;
        Player p = e.getPlayer();
        Block b = e.getBlock();
        Container c = attached(b);
        if (c == null || !allowedWorld(p, b)) {
            p.sendMessage(Text.prefixed("<error>Shops nur an Truhen/Fässern in der Stadt, auf Inseln oder in deinem gemieteten Marktstand (/miete)."));
            return;
        }
        int amount;
        long price;
        String mode;
        try {
            amount = Integer.parseInt(plain(e.line(1)));
            String[] pr = plain(e.line(2)).split("\\s+");
            mode = pr[0].toUpperCase();
            price = Long.parseLong(pr[1].replace(".", ""));
        } catch (Exception ex) {
            p.sendMessage(Text.prefixed("<error>Format: <white>[Shop] / Menge / K 500 <gray>(K=kaufen, V=verkaufen)"));
            return;
        }
        if (amount < 1 || amount > 64 * 9 || price < 1 || !(mode.equals("K") || mode.equals("V"))) {
            p.sendMessage(Text.prefixed("<error>Ungültige Menge/Preis."));
            return;
        }
        ItemStack template = null;
        for (ItemStack it : c.getInventory().getContents()) if (it != null && !it.getType().isAir()) { template = it.clone(); break; }
        if (template == null) {
            p.sendMessage(Text.prefixed("<error>Lege zuerst ein Item der Ware in die Truhe."));
            return;
        }
        template.setAmount(1);
        String itemName = template.getItemMeta().hasDisplayName() ? plain(template.getItemMeta().displayName()) : template.getType().name().toLowerCase().replace('_', ' ');
        e.line(0, Text.mm(mode.equals("K") ? "<dark_green><bold>[Verkauf]" : "<dark_blue><bold>[Ankauf]"));
        e.line(1, Text.mm("<black>" + amount + "x " + (itemName.length() > 12 ? itemName.substring(0, 12) : itemName)));
        e.line(2, Text.mm("<dark_red>" + String.format("%,d", price) + " Coins"));
        e.line(3, Text.mm("<dark_gray>" + p.getName()));
        final ItemStack tpl = template;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!(b.getState() instanceof Sign sign)) return;
            PersistentDataContainer pdc = sign.getPersistentDataContainer();
            pdc.set(ownerKey, PersistentDataType.STRING, p.getUniqueId().toString());
            pdc.set(itemKey, PersistentDataType.BYTE_ARRAY, tpl.serializeAsBytes());
            pdc.set(amountKey, PersistentDataType.INTEGER, amount);
            pdc.set(priceKey, PersistentDataType.LONG, price);
            pdc.set(modeKey, PersistentDataType.STRING, mode);
            sign.setWaxed(true);
            sign.update();
        });
        p.sendMessage(Text.prefixed("<success>Shop erstellt! <gray>(" + (mode.equals("K") ? "Spieler kaufen bei dir" : "Spieler verkaufen an dich") + ")"));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (!(e.getClickedBlock().getState() instanceof Sign sign)) return;
        PersistentDataContainer pdc = sign.getPersistentDataContainer();
        if (!pdc.has(ownerKey)) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        UUID owner = UUID.fromString(pdc.get(ownerKey, PersistentDataType.STRING));
        if (owner.equals(p.getUniqueId())) {
            p.sendMessage(Text.prefixed("<gray>Das ist dein eigener Shop."));
            return;
        }
        Container c = attached(e.getClickedBlock());
        if (c == null) return;
        ItemStack tpl = ItemStack.deserializeBytes(pdc.get(itemKey, PersistentDataType.BYTE_ARRAY));
        int amount = pdc.get(amountKey, PersistentDataType.INTEGER);
        long price = pdc.get(priceKey, PersistentDataType.LONG);
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) return;
        if ("K".equals(pdc.get(modeKey, PersistentDataType.STRING))) {
            if (count(c.getInventory(), tpl) < amount) { p.sendMessage(Text.prefixed("<error>Der Shop ist leer.")); return; }
            if (!fits(p.getInventory(), tpl, amount)) { p.sendMessage(Text.prefixed("<error>Dein Inventar ist voll.")); return; }
            if (!eco.withdraw(p.getUniqueId(), price)) { p.sendMessage(Text.prefixed("<error>Nicht genug Coins.")); return; }
            remove(c.getInventory(), tpl, amount);
            give(p.getInventory(), tpl, amount);
            pay(owner, price, p.getName() + " kaufte " + amount + "x");
            p.sendMessage(Text.prefixed("<success>Gekauft: <white>" + amount + "x für " + eco.format(price)));
        } else {
            if (count(p.getInventory(), tpl) < amount) { p.sendMessage(Text.prefixed("<error>Du hast nicht genug davon.")); return; }
            if (!fits(c.getInventory(), tpl, amount)) { p.sendMessage(Text.prefixed("<error>Die Shop-Truhe ist voll.")); return; }
            Player ownerOnline = plugin.getServer().getPlayer(owner);
            if (ownerOnline == null || !eco.withdraw(owner, price)) {
                p.sendMessage(Text.prefixed("<error>Der Besitzer ist offline oder hat nicht genug Coins."));
                return;
            }
            remove(p.getInventory(), tpl, amount);
            give(c.getInventory(), tpl, amount);
            eco.deposit(p.getUniqueId(), price);
            ownerOnline.sendActionBar(Text.mm("<aqua>🏪 " + p.getName() + " hat dir " + amount + "x verkauft (-" + eco.format(price) + ")"));
            p.sendMessage(Text.prefixed("<success>Verkauft: <white>" + amount + "x für " + eco.format(price)));
        }
    }

    private void pay(UUID owner, long base, String what) {
        CityEvents ev = features.get(CityEvents.class);
        CityTreasury ct = features.get(CityTreasury.class);
        long tax = ct == null ? 0 : ct.taxShop(base);
        long amount = base - tax + (ev == null ? 0 : Math.round(base * ev.marketBonus())) + (ct != null && ct.boostActive("shop") ? Math.round(base * 0.1) : 0);
        if (amount > base) what += " <gold>+Markttag";
        Player o = plugin.getServer().getPlayer(owner);
        Story story = features.get(Story.class);
        if (o != null && story != null) story.bump(o, "story:shop_sales", 1);
        else if (o == null) features.store().addOffline(owner, "story:shop_sales", 1);
        if (o != null) {
            CrafterAPI.economy().ifPresent(e -> e.deposit(owner, amount));
            o.sendActionBar(Text.mm("<green>🏪 " + what + " <gray>(+" + amount + ")"));
        } else {
            features.store().addOffline(owner, "shop:pending", amount);
        }
    }

    @Override
    public void onLoaded(Player p) {
        long pending = features.store().getLong(p.getUniqueId(), "shop:pending");
        if (pending <= 0) return;
        features.store().set(p.getUniqueId(), "shop:pending", "0");
        CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), pending));
        p.sendMessage(Text.prefixed("<green>🏪 Deine Shops haben verdient, während du weg warst: <white>" + pending + " Coins"));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!(e.getBlock().getState() instanceof Sign sign) || !sign.getPersistentDataContainer().has(ownerKey)) return;
        String owner = sign.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        if (!e.getPlayer().getUniqueId().toString().equals(owner) && !e.getPlayer().hasPermission("worldevolution.admin")) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(Text.prefixed("<error>Das ist nicht dein Shop."));
        }
    }

    /* ── Inventar-Helfer ──────────────────────────── */

    private static int count(Inventory inv, ItemStack tpl) {
        int n = 0;
        for (ItemStack it : inv.getStorageContents()) if (it != null && it.isSimilar(tpl)) n += it.getAmount();
        return n;
    }

    private static boolean fits(Inventory inv, ItemStack tpl, int amount) {
        int space = 0;
        for (ItemStack it : inv.getStorageContents()) {
            if (it == null || it.getType() == Material.AIR) space += tpl.getMaxStackSize();
            else if (it.isSimilar(tpl)) space += tpl.getMaxStackSize() - it.getAmount();
        }
        return space >= amount;
    }

    private static void remove(Inventory inv, ItemStack tpl, int amount) {
        ItemStack[] c = inv.getStorageContents();
        for (int i = 0; i < c.length && amount > 0; i++) {
            if (c[i] == null || !c[i].isSimilar(tpl)) continue;
            int take = Math.min(amount, c[i].getAmount());
            c[i].setAmount(c[i].getAmount() - take);
            amount -= take;
        }
        inv.setStorageContents(c);
    }

    private static void give(Inventory inv, ItemStack tpl, int amount) {
        while (amount > 0) {
            ItemStack s = tpl.clone();
            int n = Math.min(amount, tpl.getMaxStackSize());
            s.setAmount(n);
            inv.addItem(s);
            amount -= n;
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "shophilfe", List.of("spielershop"), "So erstellst du einen Spieler-Shop", (p, a) -> p.sendMessage(Text.mm(
                "<gold><bold>🏪 Spieler-Shop</bold></gold>\n<gray>1. Ware in eine Truhe legen\n<gray>2. Schild an die Truhe:\n"
                        + "<white>   [Shop]\n   16\n   K 500  <gray>(K = Spieler kaufen, V = Spieler verkaufen an dich)")));
    }
}
