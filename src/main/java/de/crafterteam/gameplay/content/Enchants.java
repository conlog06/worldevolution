package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.TileState;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 📘 Eigene Verzauberungen ({@code /verzaubern}): Holzfäller, Bohrer, Schmelzer, Magnet, Erntehelfer, Lebensraub, Weisheit.
 * Gespeichert als unsichtbare Daten am Item (überleben Amboss & Handel) plus eine Zeile in der Beschreibung.
 * Zusätzliche Blöcke werden ganz normal vom Spieler abgebaut – Schutz, Log & Haltbarkeit gelten also wie immer.
 */
public final class Enchants implements Feature, Listener {

    private enum Kind { AXE, DIG, TOOL, HOE, SWORD, ANY }

    enum E {
        HOLZFAELLER("Holzfäller", "Fällt den ganzen Baum. Beim Schleichen nicht.", Material.IRON_AXE, 1, 40_000, 20, Kind.AXE),
        BOHRER("Bohrer", "Baut 3×3 Blöcke ab. Beim Schleichen nicht.", Material.DIAMOND_PICKAXE, 1, 80_000, 30, Kind.DIG),
        SCHMELZER("Schmelzer", "Erze kommen direkt geschmolzen heraus.", Material.BLAST_FURNACE, 1, 30_000, 20, Kind.DIG),
        MAGNET("Magnet", "Abgebautes landet direkt im Inventar.", Material.HOPPER, 1, 20_000, 15, Kind.TOOL),
        ERNTEHELFER("Erntehelfer", "Pflanzt reifes Getreide sofort nach.", Material.WHEAT, 1, 15_000, 10, Kind.HOE),
        LEBENSRAUB("Lebensraub", "Heilt dich bei Treffern gegen Monster.", Material.REDSTONE, 3, 30_000, 20, Kind.SWORD),
        WEISHEIT("Weisheit", "Mehr Erfahrung, solange du es in der Hand hältst.", Material.EXPERIENCE_BOTTLE, 3, 20_000, 15, Kind.ANY);

        final String label, desc;
        final Material icon;
        final int max, levels;
        final long price;
        final Kind kind;

        E(String label, String desc, Material icon, int max, long price, int levels, Kind kind) {
            this.label = label;
            this.desc = desc;
            this.icon = icon;
            this.max = max;
            this.price = price;
            this.levels = levels;
            this.kind = kind;
        }

        String line(int l) { return "<aqua>✦ " + label + (max > 1 ? " " + "I".repeat(l) : "") + "</aqua>"; }
    }

    private static final Map<Material, Material> SMELT = new EnumMap<>(Map.of(Material.RAW_IRON, Material.IRON_INGOT, Material.RAW_GOLD, Material.GOLD_INGOT,
            Material.RAW_COPPER, Material.COPPER_INGOT, Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP));
    private static final Map<Material, Material> CROPS = new EnumMap<>(Map.of(Material.WHEAT, Material.WHEAT_SEEDS, Material.CARROTS, Material.CARROT,
            Material.POTATOES, Material.POTATO, Material.BEETROOTS, Material.BEETROOT_SEEDS, Material.NETHER_WART, Material.NETHER_WART));

    /** Spieler, für die gerade Zusatzblöcke abgebaut werden */
    private static final Set<UUID> EXTRA = new HashSet<>();

    private final GameplayPlugin plugin;
    private final Map<E, NamespacedKey> keys = new EnumMap<>(E.class);

    public Enchants(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        for (E e : E.values()) keys.put(e, new NamespacedKey(plugin, "ench_" + e.name().toLowerCase(java.util.Locale.ROOT)));
    }

    /** true, während Bohrer/Holzfäller zusätzliche Blöcke abbaut (kein Job-Geld, kein FastBreak-Alarm) */
    public static boolean extra(Player p) { return EXTRA.contains(p.getUniqueId()); }

    private int level(ItemStack it, E e) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) return 0;
        Integer l = it.getItemMeta().getPersistentDataContainer().get(keys.get(e), PersistentDataType.INTEGER);
        return l == null ? 0 : l;
    }

    private static boolean fits(ItemStack it, Kind k) {
        Material m = it.getType();
        boolean pick = Tag.ITEMS_PICKAXES.isTagged(m), shovel = Tag.ITEMS_SHOVELS.isTagged(m), axe = Tag.ITEMS_AXES.isTagged(m), hoe = Tag.ITEMS_HOES.isTagged(m), sword = Tag.ITEMS_SWORDS.isTagged(m);
        return switch (k) {
            case AXE -> axe;
            case DIG -> pick || shovel;
            case TOOL -> pick || shovel || axe || hoe;
            case HOE -> hoe;
            case SWORD -> sword || axe;
            case ANY -> pick || shovel || axe || hoe || sword;
        };
    }

    void apply(ItemStack it, E e, int level) {
        List<Component> lore = it.lore() == null ? new ArrayList<>() : new ArrayList<>(it.lore());
        String old = "✦ " + e.label;
        lore.removeIf(c -> Text.plain(c).startsWith(old));
        lore.add(Text.item(e.line(level)));
        it.editMeta(m -> {
            m.getPersistentDataContainer().set(keys.get(e), PersistentDataType.INTEGER, level);
            m.lore(lore);
        });
    }

    @Override
    public void enable() {
        ItemStack t = new ItemStack(Material.DIAMOND_SWORD);
        apply(t, E.LEBENSRAUB, 1);
        apply(t, E.LEBENSRAUB, 2);
        ItemStack c = ItemStack.deserializeBytes(t.serializeAsBytes());
        if (level(c, E.LEBENSRAUB) == 2 && c.lore() != null && c.lore().size() == 1) plugin.getLogger().info("Verzauberungen bereit ✔");
        else plugin.getLogger().warning("Verzauberungen: Selbsttest fehlgeschlagen");
    }

    /* ── Wirkung ── */

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (extra(p) || p.getGameMode() != GameMode.SURVIVAL || p.isSneaking()) return;
        ItemStack tool = p.getInventory().getItemInMainHand();
        Block b = e.getBlock();
        if (level(tool, E.HOLZFAELLER) > 0 && Tag.LOGS.isTagged(b.getType())) later(p, tree(b));
        else if (level(tool, E.BOHRER) > 0 && b.isPreferredTool(tool)) later(p, cube(p, b, tool));
    }

    private void later(Player p, List<Block> blocks) {
        if (blocks.isEmpty()) return;
        ItemStack before = p.getInventory().getItemInMainHand();
        Material type = before.getType();
        // einen Tick später: der ursprüngliche Block ist dann fertig abgebaut
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            EXTRA.add(p.getUniqueId());
            try {
                for (Block b : blocks) {
                    ItemStack t = p.getInventory().getItemInMainHand();
                    if (t.getType() != type) break; // Werkzeug kaputt oder gewechselt
                    if (t.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable d && !d.isUnbreakable() && d.getDamage() >= type.getMaxDurability() - 2) break; // nicht bis zum Bruch
                    if (!b.isEmpty()) p.breakBlock(b);
                }
            } finally {
                EXTRA.remove(p.getUniqueId());
            }
        });
    }

    /** Zusammenhängende Stämme derselben Art, nur echte Bäume (mit Laub daran) – keine Holzhäuser */
    private static List<Block> tree(Block start) {
        Material type = start.getType();
        Set<Block> seen = new HashSet<>(Set.of(start));
        ArrayDeque<Block> q = new ArrayDeque<>(List.of(start));
        List<Block> out = new ArrayList<>();
        boolean leaves = false;
        while (!q.isEmpty() && out.size() < 96) {
            Block b = q.poll();
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                Block n = b.getRelative(x, y, z);
                if (n.getBlockData() instanceof org.bukkit.block.data.type.Leaves l && !l.isPersistent()) leaves = true;
                if (Tag.WART_BLOCKS.isTagged(n.getType())) leaves = true;
                if (n.getType() != type || n.getY() < start.getY() || Math.abs(n.getX() - start.getX()) > 6 || Math.abs(n.getZ() - start.getZ()) > 6 || !seen.add(n)) continue;
                q.add(n);
                out.add(n);
            }
        }
        return leaves ? out : List.of();
    }

    private static List<Block> cube(Player p, Block c, ItemStack tool) {
        BlockFace f = p.getTargetBlockFace(6);
        if (f == null) f = Math.abs(p.getPitch()) > 50 ? BlockFace.UP : p.getFacing();
        float hard = c.getType().getHardness();
        List<Block> out = new ArrayList<>();
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            if (a == 0 && b == 0) continue;
            Block n = f.getModY() != 0 ? c.getRelative(a, 0, b) : f.getModX() != 0 ? c.getRelative(0, a, b) : c.getRelative(a, b, 0);
            float h = n.getType().getHardness();
            // nichts Unzerstörbares, keine Kisten & nichts deutlich Härteres (Obsidian neben Stein)
            if (n.isEmpty() || n.isLiquid() || h < 0 || h > hard + 3 || !n.isPreferredTool(tool) || n.getState(false) instanceof TileState) continue;
            out.add(n);
        }
        return out;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (level(tool, E.ERNTEHELFER) > 0) replant(e);
        if (level(tool, E.SCHMELZER) > 0) for (Item i : e.getItems()) {
            Material to = SMELT.get(i.getItemStack().getType());
            // Ancient Debris nur, wenn der Block selbst abgebaut wurde (nicht der Inhalt einer Kiste)
            if (to != null && !(e.getBlockState() instanceof org.bukkit.block.Container)) i.setItemStack(new ItemStack(to, i.getItemStack().getAmount()));
        }
        if (level(tool, E.MAGNET) > 0) e.getItems().removeIf(i -> {
            var rest = p.getInventory().addItem(i.getItemStack());
            if (rest.isEmpty()) return true;
            i.setItemStack(rest.values().iterator().next());
            return false;
        });
    }

    private void replant(BlockDropItemEvent e) {
        Material crop = e.getBlockState().getType(), seed = CROPS.get(crop);
        if (seed == null || !(e.getBlockState().getBlockData() instanceof Ageable a) || a.getAge() < a.getMaximumAge()) return;
        for (Item i : e.getItems()) {
            ItemStack s = i.getItemStack();
            if (s.getType() != seed) continue;
            Block b = e.getBlock();
            if (s.getAmount() > 1) { s.setAmount(s.getAmount() - 1); i.setItemStack(s); }
            else e.getItems().remove(i);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                Material soil = b.getRelative(BlockFace.DOWN).getType();
                if (b.isEmpty() && soil == (crop == Material.NETHER_WART ? Material.SOUL_SAND : Material.FARMLAND)) b.setType(crop);
            });
            return;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || e.getEntity() instanceof Player || !(e.getEntity() instanceof LivingEntity v) || v instanceof org.bukkit.entity.ArmorStand) return;
        int l = level(p.getInventory().getItemInMainHand(), E.LEBENSRAUB);
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        if (l > 0 && max != null && p.getHealth() > 0) p.setHealth(Math.min(max.getValue(), p.getHealth() + Math.min(e.getFinalDamage(), 20) * 0.04 * l));
    }

    @EventHandler(ignoreCancelled = true)
    public void onExp(PlayerExpChangeEvent e) {
        int l = level(e.getPlayer().getInventory().getItemInMainHand(), E.WEISHEIT);
        if (l > 0 && e.getAmount() > 0) e.setAmount((int) Math.ceil(e.getAmount() * (1 + 0.2 * l)));
    }

    /* ── Menü ── */

    private final class View extends Menu {
        View(Player p) { super(p, "<aqua><bold>📘 Verzaubern", 4); }

        @Override
        protected void build() {
            border();
            ItemStack hand = viewer.getInventory().getItemInMainHand();
            boolean ok = !hand.isEmpty() && fits(hand, Kind.ANY) && plugin.customItems().idOf(hand) == null;
            item(4, ok ? hand.clone() : ItemBuilder.of(Material.BARRIER).name("<red>Nimm ein Werkzeug oder Schwert in die Hand").build());
            int slot = 10;
            for (E e : E.values()) {
                int l = level(hand, e);
                boolean fit = ok && fits(hand, e.kind);
                long cost = plugin.price(e.price) * (l + 1);
                int xp = e.levels + 5 * l;
                button(slot++, ItemBuilder.of(e.icon).glow(l > 0).name((fit ? "<aqua>" : "<dark_gray>") + e.label)
                        .lore("<gray>" + e.desc, e.max > 1 ? "<gray>Stufe:</gray> <white>" + l + " / " + e.max : "", l >= e.max ? "<green>✔ Vorhanden"
                                        : !fit ? "<red>Passt nicht auf dieses Item" : "<gray>Preis</gray> <dark_gray>»</dark_gray> <gold>" + String.format("%,d", cost) + " ⛁",
                                l < e.max && fit ? "<gray>Erfahrungslevel:</gray> <green>" + xp : "").build(), c -> {
                    ItemStack now = viewer.getInventory().getItemInMainHand();
                    if (!fit || l >= e.max || !now.isSimilar(hand) || now.getAmount() != 1) return;
                    if (viewer.getLevel() < xp) { viewer.sendMessage(Text.prefixed("<error>Du hast zu wenig Erfahrungslevel.")); return; }
                    if (!CrafterAPI.economy().map(ec -> ec.withdraw(viewer.getUniqueId(), cost)).orElse(false)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
                    viewer.setLevel(viewer.getLevel() - xp);
                    apply(now, e, l + 1);
                    viewer.getInventory().setItemInMainHand(now);
                    viewer.playSound(viewer.getLocation(), org.bukkit.Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1f);
                    refresh();
                });
            }
            closeButton(31);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "verzaubern", List.of("verzauberungen", "enchants"), "Eigene Verzauberungen: Holzfäller, Bohrer, Magnet …", (p, a) -> {
            if (p.getGameMode() == GameMode.CREATIVE) return;
            new View(p).open();
        });
    }
}
