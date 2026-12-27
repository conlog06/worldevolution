package de.crafterteam.gameplay.items;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ⚒ CustomItems (nützliche!):
 *  hammer      – baut 3×3 ab
 *  erntehelfer – erntet 3×3 Felder UND pflanzt neu
 *  blitzstab   – Rechtsklick: Blitz auf Zielblock (30s CD)
 *  heilstab    – Rechtsklick: +8 ❤ (60s CD)
 *  magnet      – zieht Item-Drops im 6er-Radius an (im Inventar tragen)
 * Plus: 🛗 Fahrstuhl über Tageslichtsensoren (Springen = hoch, Schleichen = runter).
 */
public final class CustomItemManager implements Listener {

    private final GameplayPlugin plugin;
    private final NamespacedKey itemKey;
    private final Map<UUID, Map<String, Long>> cooldowns = new ConcurrentHashMap<>();
    private boolean chainBreak; // verhindert Hammer-Rekursion

    public CustomItemManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "citem");
        // Magnet-Task: Drops anziehen
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                if (!hasItem(player, "magnet")) continue;
                player.getWorld().getNearbyEntities(player.getLocation(), 6, 4, 6).stream()
                        .filter(e -> e instanceof org.bukkit.entity.Item i && i.getPickupDelay() < 200) // keine Deko-Items
                        .forEach(item -> pull(item, player.getLocation().toVector(), 0.35));
            }
        }, 10L, 10L);
    }

    /** Item zum Ziel ziehen. Liegt es genau dort, gäbe normalize() NaN und damit einen Fehler im Server-Log */
    public static void pull(org.bukkit.entity.Entity item, org.bukkit.util.Vector to, double speed) {
        var v = to.subtract(item.getLocation().toVector());
        if (v.lengthSquared() > 0.01) item.setVelocity(v.normalize().multiply(speed));
    }

    /** Weitere Items aus anderen Features (Aether-Ausrüstung, Event-Items …) */
    private final Map<String, java.util.function.Supplier<ItemStack>> extras = new java.util.LinkedHashMap<>();

    public void register(String id, java.util.function.Supplier<ItemStack> factory) {
        extras.put(id, factory);
    }

    public Set<String> ids() {
        Set<String> all = new java.util.LinkedHashSet<>(Set.of("hammer", "erntehelfer", "blitzstab", "heilstab", "magnet",
                "bosssiegel", "himmelsfeder"));
        all.addAll(extras.keySet());
        return all;
    }

    /** Spieler hat das Item (id) im Inventar? Anzahl. */
    public int count(Player player, String id) {
        int n = 0;
        for (ItemStack it : player.getInventory().getContents()) if (id.equals(idOf(it))) n += it.getAmount();
        return n;
    }

    /** n Stück entfernen; false wenn nicht genug. */
    public boolean take(Player player, String id, int amount) {
        if (count(player, id) < amount) return false;
        int left = amount;
        for (ItemStack it : player.getInventory().getContents()) {
            if (left <= 0) break;
            if (!id.equals(idOf(it))) continue;
            int t = Math.min(left, it.getAmount());
            it.setAmount(it.getAmount() - t);
            left -= t;
        }
        return true;
    }

    public void give(Player player, String id, int amount) {
        ItemStack item = create(id);
        if (item == null) return;
        item.setAmount(Math.max(1, amount));
        player.getInventory().addItem(item).values().forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
    }

    public ItemStack create(String id) {
        return switch (id) {
            case "hammer" -> tag(ItemBuilder.of(Material.NETHERITE_PICKAXE).model(1001)
                    .name("<gold><bold>⚒ Hammer</bold></gold>")
                    .lore("<gray>Baut <white>3×3</white> Blöcke gleichzeitig ab!")
                    .enchant(Enchantment.EFFICIENCY, 4).glow(true).build(), id);
            case "erntehelfer" -> tag(ItemBuilder.of(Material.GOLDEN_HOE).model(1002)
                    .name("<green><bold>🌾 Erntehelfer</bold></green>")
                    .lore("<gray>Erntet <white>3×3</white> Felder und",
                          "<gray>pflanzt automatisch neu!")
                    .enchant(Enchantment.UNBREAKING, 3).glow(true).build(), id);
            case "blitzstab" -> tag(ItemBuilder.of(Material.BLAZE_ROD).model(1003)
                    .name("<yellow><bold>⚡ Blitzstab</bold></yellow>")
                    .lore("<gray>Rechtsklick <dark_gray>» <white>Blitzschlag",
                          "<gray>Cooldown <dark_gray>» <white>30s").glow(true).build(), id);
            case "heilstab" -> tag(ItemBuilder.of(Material.END_ROD).model(1004)
                    .name("<red><bold>✚ Heilstab</bold></red>")
                    .lore("<gray>Rechtsklick <dark_gray>» <white>+8 ❤",
                          "<gray>Cooldown <dark_gray>» <white>60s").glow(true).build(), id);
            case "magnet" -> tag(ItemBuilder.of(Material.LODESTONE).model(1005)
                    .name("<aqua><bold>🧲 Magnet</bold></aqua>")
                    .lore("<gray>Zieht Drops im <white>6er</white>-Radius an,",
                          "<gray>solange er im Inventar liegt.").glow(true).build(), id);
            case "bosssiegel" -> tag(ItemBuilder.of(Material.ECHO_SHARD).model(1006)
                    .name("<light_purple><bold>🔮 Boss-Siegel</bold></light_purple>")
                    .lore("<gray>Rechtsklick auf einen <white>Boss-Altar</white>",
                          "<gray>(Strukturen in Farmwelten & Aether)",
                          "<gray>beschwört den Boss dieser Welt.").glow(true).build(), id);
            case "himmelsfeder" -> tag(ItemBuilder.of(Material.FEATHER).model(1007)
                    .name("<aqua><bold>🪶 Himmelsfeder</bold></aqua>")
                    .lore("<gray>Rechtsklick <dark_gray>» <white>Sanfter Fall + Sprungkraft",
                          "<gray>Perfekt für den <aqua>Aether</aqua>",
                          "<gray>Cooldown <dark_gray>» <white>45s").glow(true).build(), id);
            default -> extras.containsKey(id) ? extras.get(id).get() : null;
        };
    }

    public ItemStack tag(ItemStack item, String id) {
        var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }

    public String idOf(ItemStack item) {
        if (item == null || item.isEmpty()) return null;
        return item.getPersistentDataContainer().get(itemKey, PersistentDataType.STRING); // liest direkt, ohne die ganze ItemMeta zu kopieren
    }

    private boolean hasItem(Player player, String id) {
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (id.equals(idOf(stack))) return true;
        }
        return false;
    }

    private boolean onCooldown(Player player, String id, long millis) {
        Map<String, Long> mine = cooldowns.computeIfAbsent(player.getUniqueId(),
                u -> new ConcurrentHashMap<>());
        long now = System.currentTimeMillis();
        Long last = mine.get(id);
        if (last != null && now - last < millis) {
            player.sendMessage(Text.prefixed("<error>Noch " + ((millis - (now - last)) / 1000 + 1) + "s Cooldown."));
            return true;
        }
        mine.put(id, now);
        return false;
    }

    /* ── Hammer & Erntehelfer ─────────────────────── */

    private static final Set<Material> CROPS = Set.of(Material.WHEAT, Material.CARROTS,
            Material.POTATOES, Material.BEETROOTS, Material.NETHER_WART);

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (chainBreak) return;
        Player player = event.getPlayer();
        String id = idOf(player.getInventory().getItemInMainHand());
        if (id == null) return;
        Block center = event.getBlock();

        if (id.equals("hammer")) {
            chainBreak = true;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Block other = center.getRelative(dx, dy, dz);
                        if (other.getType().isSolid() && other.getType().getHardness() >= 0
                                && other.getType().getHardness() <= 50) {
                            player.breakBlock(other);
                        }
                    }
                }
            }
            chainBreak = false;
        } else if (id.equals("erntehelfer") && CROPS.contains(center.getType())) {
            chainBreak = true;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Block other = center.getRelative(dx, 0, dz);
                    if (!CROPS.contains(other.getType())) continue;
                    Material crop = other.getType();
                    if (!(dx == 0 && dz == 0)) player.breakBlock(other);
                    // Neu einpflanzen (nächster Tick, nachdem der Drop raus ist)
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (other.getType().isAir()) other.setType(crop);
                    });
                }
            }
            chainBreak = false;
        }
    }

    /* ── Blitz- & Heilstab ────────────────────────── */

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        String id = idOf(event.getItem());
        if (id == null) return;

        switch (id) {
            case "blitzstab" -> {
                if (onCooldown(player, id, 30_000)) return;
                Block target = player.getTargetBlockExact(40);
                if (target == null) return;
                Location loc = target.getLocation().add(0.5, 1, 0.5);
                player.getWorld().strikeLightningEffect(loc);
                player.getWorld().getNearbyEntities(loc, 3, 3, 3).stream()
                        .filter(e -> e instanceof Monster)
                        .forEach(monster -> ((Monster) monster).damage(10, player));
                player.sendMessage(Text.prefixed("<yellow>⚡ Zapp!"));
            }
            case "himmelsfeder" -> {
                if (onCooldown(player, id, 45_000)) return;
                player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOW_FALLING, 400, 0));
                player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST, 400, 2));
                player.sendMessage(Text.prefixed("<aqua>🪶 Leicht wie eine Feder!"));
            }
            case "heilstab" -> {
                if (onCooldown(player, id, 60_000)) return;
                var attr = player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                player.setHealth(Math.min(attr != null ? attr.getValue() : 20,
                        player.getHealth() + 16));
                player.sendMessage(Text.prefixed("<red>✚ Geheilt!"));
            }
            default -> { }
        }
    }

    /* ── 🛗 Tageslichtsensor-Fahrstuhl ────────────── */

    @EventHandler
    public void onJump(PlayerJumpEvent event) {
        elevator(event.getPlayer(), 1);
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.isSneaking()) elevator(event.getPlayer(), -1);
    }

    private void elevator(Player player, int direction) {
        Block below = player.getLocation().subtract(0, 1, 0).getBlock();
        if (below.getType() != Material.DAYLIGHT_DETECTOR) return;
        var world = player.getWorld();
        int x = below.getX(), z = below.getZ();
        for (int y = below.getY() + direction;
             y > world.getMinHeight() && y < world.getMaxHeight(); y += direction) {
            if (world.getBlockAt(x, y, z).getType() == Material.DAYLIGHT_DETECTOR
                    && world.getBlockAt(x, y + 1, z).getType().isAir()
                    && world.getBlockAt(x, y + 2, z).getType().isAir()) {
                Location target = player.getLocation();
                target.setY(y + 1);
                player.teleportAsync(target);
                player.playSound(net.kyori.adventure.sound.Sound.sound(
                        net.kyori.adventure.key.Key.key("minecraft", "entity.enderman.teleport"),
                        net.kyori.adventure.sound.Sound.Source.MASTER, 0.6f, 1.4f));
                return;
            }
        }
    }
}
