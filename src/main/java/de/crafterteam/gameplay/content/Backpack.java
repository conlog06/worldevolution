package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🎒 Rucksack ({@code /rucksack}): tragbarer Zusatzspeicher, 9 bis 54 Plätze. Dazu Kisten sortieren:
 * Shift + Rechtsklick auf ein leeres Feld oder {@code /sortieren} fürs eigene Inventar.
 * Inhalt in {@code we_backpack}; gespeichert wird bei jedem Schließen, zusammen mit den Spielerdaten.
 */
public final class Backpack implements Feature, Listener {

    static final class Holder implements InventoryHolder {
        final UUID owner;
        Inventory inv;

        Holder(UUID owner) { this.owner = owner; }

        @Override
        public Inventory getInventory() { return inv; }
    }

    private static final long[] COSTS = {5_000, 15_000, 40_000, 100_000, 250_000, 600_000};

    private final GameplayPlugin plugin;
    private final Features features;
    /** laufende Speichervorgänge – erst danach darf wieder geladen werden */
    private final Map<UUID, CompletableFuture<?>> saving = new ConcurrentHashMap<>();
    private final Map<UUID, Holder> open = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> loading = ConcurrentHashMap.newKeySet();

    public Backpack(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        CrafterAPI.database().update("""
                create table if not exists we_backpack (
                    uuid char(36) not null primary key,
                    items mediumblob not null
                ) engine=InnoDB default charset=utf8mb4
                """).thenRun(() -> plugin.getLogger().info("Rucksack bereit ✔")).exceptionally(ex -> { plugin.getLogger().warning("Rucksack: " + ex); return null; });
        // Selbsttest: Sortieren darf nie Items verlieren
        ItemStack[] in = {new ItemStack(Material.STONE, 40), null, new ItemStack(Material.DIRT, 3), new ItemStack(Material.STONE, 40), new ItemStack(Material.DIAMOND_SWORD), new ItemStack(Material.ENDER_PEARL, 16), new ItemStack(Material.ENDER_PEARL, 2)};
        ItemStack[] out = sorted(in);
        if (out != null && count(in) == count(out) && out.length == in.length) plugin.getLogger().info("Sortieren bereit ✔");
        else plugin.getLogger().warning("Sortieren: Selbsttest fehlgeschlagen");
    }

    @Override
    public void disable() {
        for (Holder h : List.copyOf(open.values())) {
            Player p = plugin.getServer().getPlayer(h.owner);
            save(h);
            if (p != null) p.saveData();
        }
        open.clear();
    }

    private int level(UUID u) { return (int) Math.min(COSTS.length, features.store().getLong(u, "rucksack")); }

    private static boolean blocked(Player p, Features features) {
        Arena a = features.get(Arena.class);
        return p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || SafeInventory.active(p) || (a != null && a.isFighter(p));
    }

    private void open(Player p) {
        UUID u = p.getUniqueId();
        if (blocked(p, features)) { p.sendMessage(Text.prefixed("<error>Hier kannst du den Rucksack nicht benutzen.")); return; }
        if (open.containsKey(u) || !loading.add(u)) return;
        saving.getOrDefault(u, CompletableFuture.completedFuture(null)).handle((x, ex) -> null)
                .thenCompose(x -> CrafterAPI.database().query("select items from we_backpack where uuid = ?", rs -> rs.next() ? rs.getBytes(1) : new byte[0], u.toString()))
                .whenComplete((data, ex) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                    loading.remove(u);
                    if (!p.isOnline()) return;
                    if (ex != null) { p.sendMessage(Text.prefixed("<error>Der Rucksack ließ sich nicht laden.")); plugin.getLogger().warning("Rucksack " + p.getName() + ": " + ex); return; }
                    if (blocked(p, features) || open.containsKey(u)) return;
                    Holder h = new Holder(u);
                    h.inv = plugin.getServer().createInventory(h, level(u) * 9, Text.mm("<gold><bold>🎒 Rucksack"));
                    if (data.length > 0) {
                        ItemStack[] items = ItemStack.deserializeItemsFromBytes(data);
                        for (int i = 0; i < items.length; i++) {
                            if (items[i] == null || items[i].isEmpty()) continue;
                            if (i < h.inv.getSize()) h.inv.setItem(i, items[i]);
                            else p.getInventory().addItem(items[i]).values().forEach(r -> p.getWorld().dropItem(p.getLocation(), r));
                        }
                    }
                    open.put(u, h);
                    if (p.openInventory(h.inv) == null) open.remove(u);
                }));
    }

    private void save(Holder h) {
        byte[] data = ItemStack.serializeItemsAsBytes(h.inv.getContents());
        var f = CrafterAPI.database().update("insert into we_backpack (uuid, items) values (?, ?) on duplicate key update items = values(items)", h.owner.toString(), data);
        saving.put(h.owner, f);
        f.whenComplete((x, ex) -> {
            if (ex != null) plugin.getLogger().severe("Rucksack von " + h.owner + " nicht gespeichert: " + ex + " – Inhalt: " + java.util.Base64.getEncoder().encodeToString(data));
            saving.remove(h.owner, f);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Holder h) || open.remove(h.owner) == null) return;
        save(h);
        if (e.getPlayer() instanceof Player p) p.saveData(); // Rucksack & Inventar immer auf demselben Stand
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        Holder h = open.remove(e.getPlayer().getUniqueId());
        if (h != null) save(h);
    }

    /* ── Sortieren ── */

    private static long count(ItemStack[] items) {
        long n = 0;
        for (ItemStack i : items) if (i != null) n += i.getAmount();
        return n;
    }

    /** Gleiche Items zusammenlegen & nach Art sortieren. @return null, wenn es nicht ohne Verlust geht */
    static ItemStack[] sorted(ItemStack[] in) {
        List<ItemStack> l = new ArrayList<>();
        for (ItemStack it : in) {
            if (it == null || it.isEmpty()) continue;
            ItemStack rest = it.clone();
            for (ItemStack o : l) {
                if (rest.getAmount() == 0) break;
                if (!o.isSimilar(rest) || o.getAmount() >= o.getMaxStackSize()) continue;
                int m = Math.min(rest.getAmount(), o.getMaxStackSize() - o.getAmount());
                o.setAmount(o.getAmount() + m);
                rest.setAmount(rest.getAmount() - m);
            }
            if (rest.getAmount() > 0) l.add(rest);
        }
        l.sort(Comparator.comparing((ItemStack i) -> !i.getType().isBlock()).thenComparing(i -> i.getType().name()).thenComparing(i -> -i.getAmount()));
        ItemStack[] out = new ItemStack[in.length];
        if (l.size() > in.length) return null;
        for (int i = 0; i < l.size(); i++) out[i] = l.get(i);
        return count(in) == count(out) ? out : null;
    }

    private void sort(Player p, Inventory inv) {
        if (inv.getType() == InventoryType.PLAYER) {
            ItemStack[] all = inv.getStorageContents(), main = sorted(java.util.Arrays.copyOfRange(all, 9, 36)); // Schnellleiste bleibt
            if (main == null) return;
            System.arraycopy(main, 0, all, 9, 27);
            inv.setStorageContents(all);
        } else {
            ItemStack[] s = sorted(inv.getContents());
            if (s == null) return;
            inv.setContents(s);
        }
        p.playSound(p.getLocation(), org.bukkit.Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, 1.4f);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (e.getClick() != ClickType.SHIFT_RIGHT || e.getClickedInventory() == null || !(e.getWhoClicked() instanceof Player p)) return;
        if (e.getCurrentItem() != null && !e.getCurrentItem().isEmpty() || !e.getCursor().isEmpty()) return;
        InventoryHolder top = e.getView().getTopInventory().getHolder(false);
        if (top instanceof Menu) return;
        Inventory inv = e.getClickedInventory();
        boolean ok = inv.getHolder(false) instanceof Holder || switch (inv.getType()) {
            case CHEST, BARREL, SHULKER_BOX -> inv.getLocation() != null;
            case ENDER_CHEST -> true;
            case PLAYER -> e.getSlot() >= 9 && e.getSlot() < 36;
            default -> false;
        };
        if (!ok) return;
        e.setCancelled(true);
        sort(p, inv);
    }

    private final class Shop extends Menu {
        Shop(Player p) { super(p, "<gold><bold>🎒 Rucksack", 3); }

        @Override
        protected void build() {
            border();
            int l = level(viewer.getUniqueId());
            if (l > 0) button(11, ItemBuilder.of(Material.CHEST).name("<green>Öffnen").lore("<gray>Plätze:</gray> <white>" + l * 9).build(), e -> { viewer.closeInventory(); plugin.getServer().getScheduler().runTask(plugin, () -> Backpack.this.open(viewer)); });
            if (l < COSTS.length) {
                long cost = plugin.price(COSTS[l]);
                button(15, ItemBuilder.of(Material.LEATHER).name(l == 0 ? "<gold>Rucksack kaufen" : "<gold>Vergrößern")
                        .lore("<gray>Plätze:</gray> <white>" + (l + 1) * 9, "<gray>Preis</gray> <dark_gray>»</dark_gray> <gold>" + String.format("%,d", cost) + " ⛁").build(), e -> {
                    UUID u = viewer.getUniqueId();
                    if (!features.store().loaded(u) || level(u) != l) return;
                    if (!CrafterAPI.economy().map(ec -> ec.withdraw(u, cost)).orElse(false)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
                    features.store().set(u, "rucksack", String.valueOf(l + 1));
                    de.crafterteam.core.gui.Sfx.play(viewer, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
                    refresh();
                });
            } else item(15, ItemBuilder.of(Material.NETHER_STAR).name("<gold>Maximale Größe erreicht").build());
            item(13, ItemBuilder.of(Material.HOPPER).name("<aqua>Tipp: Sortieren").lore("<gray>Shift + Rechtsklick auf ein leeres Feld", "<gray>sortiert Kisten, Rucksack & Inventar.").build());
            closeButton(22);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "rucksack", List.of("backpack"), "Rucksack öffnen (/rucksack ausbauen)", (p, a) -> {
            if (a.length > 0 || level(p.getUniqueId()) == 0) new Shop(p).open();
            else open(p);
        });
        Cmd.player(r, "sortieren", List.of("sort"), "Eigenes Inventar sortieren", (p, a) -> { if (p.getGameMode() != GameMode.CREATIVE) sort(p, p.getInventory()); });
    }
}
