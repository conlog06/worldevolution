package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.EulerAngle;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 🤖 Minions (wie Hypixel) für Skyblock-Inseln ({@code /minions}): kleine Helfer, die Ressourcen sammeln.
 * Produktion wird beim Öffnen berechnet (kein Dauer-Tick → keine Lags), Lager mit Obergrenze, 5 Stufen.
 */
public final class Minions implements Feature, Listener {

    enum Type {
        BRUCHSTEIN("Bruchstein-Minion", Material.COBBLESTONE, Material.WOODEN_PICKAXE, 14, 10_000, Color.GRAY),
        KOHLE("Kohle-Minion", Material.COAL, Material.STONE_PICKAXE, 24, 25_000, Color.BLACK),
        EISEN("Eisen-Minion", Material.IRON_INGOT, Material.IRON_PICKAXE, 40, 60_000, Color.SILVER),
        HOLZ("Holz-Minion", Material.OAK_LOG, Material.IRON_AXE, 20, 15_000, Color.fromRGB(0x8B5A2B)),
        WEIZEN("Weizen-Minion", Material.WHEAT, Material.IRON_HOE, 18, 15_000, Color.YELLOW),
        ZUCKERROHR("Zuckerrohr-Minion", Material.SUGAR_CANE, Material.IRON_HOE, 22, 20_000, Color.LIME);

        final String label;
        final Material product, tool;
        final int seconds;
        final long price;
        final Color color;

        Type(String label, Material product, Material tool, int seconds, long price, Color color) {
            this.label = label;
            this.product = product;
            this.tool = tool;
            this.seconds = seconds;
            this.price = price;
            this.color = color;
        }

        Material head() {
            return switch (this) {
                case KOHLE -> Material.COAL_ORE;
                case EISEN -> Material.IRON_ORE;
                case WEIZEN -> Material.HAY_BLOCK;
                case ZUCKERROHR -> Material.MELON;
                default -> product;
            };
        }
    }

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey key, levelKey;

    public Minions(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.key = new NamespacedKey(plugin, "minion");
        this.levelKey = new NamespacedKey(plugin, "minion_level");
        var items = plugin.customItems();
        for (Type t : Type.values()) {
            String id = "minion_" + t.name().toLowerCase(Locale.ROOT);
            items.register(id, () -> items.tag(ItemBuilder.of(Material.ARMOR_STAND).name("<aqua><bold>🤖 " + t.label)
                    .lore("<gray>Sammelt <white>" + pretty(t.product) + "</white> auf deiner Insel.", "<gray>Rechtsklick auf einen Block deiner Insel", "<gray>zum Aufstellen.").glow(true).build(), id));
        }
    }

    private static String pretty(Material m) {
        String s = m.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static final int MAX_LEVEL = 5;

    private static long interval(Type t, int level) { return Math.max(4, Math.round(t.seconds * (1 - 0.15 * (level - 1)))) * 1000L; }

    private static int cap(int level) { return 64 * (2 + level * 2); }

    private long upgradeCost(Type t, int level) { return plugin.price(t.price / 2 * level); }

    /* ── Daten am ArmorStand: typ;level;last;stored ── */

    private record Data(Type type, int level, long last, int stored) {
        String encode() { return type.name() + ";" + level + ";" + last + ";" + stored; }

        static Data decode(String s) {
            String[] v = s.split(";");
            return new Data(Type.valueOf(v[0]), Integer.parseInt(v[1]), Long.parseLong(v[2]), Integer.parseInt(v[3]));
        }

        /** Produktion seit last nachrechnen */
        Data update() {
            long iv = interval(type, level), now = System.currentTimeMillis();
            long made = (now - last) / iv;
            if (made <= 0) return this;
            int st = (int) Math.min(cap(level), stored + made);
            return new Data(type, level, st >= cap(level) ? now : last + made * iv, st);
        }
    }

    private Data data(ArmorStand a) {
        String s = a.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        try {
            return s == null ? null : Data.decode(s);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void save(ArmorStand a, Data d) {
        a.getPersistentDataContainer().set(key, PersistentDataType.STRING, d.encode());
        a.customName(Text.mm("<aqua>🤖 " + d.type().label + " <gray>Lv." + d.level() + " <dark_gray>[" + d.stored() + "]"));
    }

    private Optional<Island> islandAt(Location l) {
        int sp = plugin.spacing();
        int cx = Math.round(l.getBlockX() / (float) sp) * sp, cz = Math.round(l.getBlockZ() / (float) sp) * sp;
        return plugin.islands().byCenter(cx, cz);
    }

    private int count(Island is) { return (int) features.store().globalLong("minions:" + is.id()); }

    private int maxPer(Player p) {
        int base = plugin.getConfig().getInt("minions.max-per-island", 5);
        base += Prestige.extraMinions(p.getUniqueId());
        return p.hasPermission("crafterteam.premium") ? base + plugin.getConfig().getInt("minions.premium-bonus", 3) : base;
    }

    /* ── Aufstellen ── */

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) return;
        ItemStack it = e.getItem();
        String id = plugin.customItems().idOf(it);
        if (id == null || !id.startsWith("minion_")) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.getWorld().equals(plugin.islandWorld())) { p.sendMessage(Text.prefixed("<error>Minions funktionieren nur auf deiner Skyblock-Insel.")); return; }
        Island is = islandAt(e.getClickedBlock().getLocation()).orElse(null);
        if (is == null || !is.canFarm(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Das ist nicht deine Insel.")); return; }
        if (count(is) >= maxPer(p)) { p.sendMessage(Text.prefixed("<error>Maximal " + maxPer(p) + " Minions pro Insel.")); return; }
        Type t = Type.valueOf(id.substring(7).toUpperCase(Locale.ROOT));
        Integer lvl = it.getItemMeta().getPersistentDataContainer().get(levelKey, PersistentDataType.INTEGER);
        Location at = e.getClickedBlock().getRelative(e.getBlockFace() == BlockFace.DOWN ? BlockFace.UP : e.getBlockFace()).getLocation().add(0.5, 0, 0.5);
        at.setYaw(p.getLocation().getYaw() + 180);
        ArmorStand a = at.getWorld().spawn(at, ArmorStand.class, s -> {
            s.setSmall(true);
            s.setArms(true);
            s.setBasePlate(false);
            s.setInvulnerable(true);
            s.setCustomNameVisible(true);
            s.setPersistent(true);
            s.getEquipment().setHelmet(new ItemStack(t.head()));
            ItemStack chest = new ItemStack(Material.LEATHER_CHESTPLATE);
            if (chest.getItemMeta() instanceof LeatherArmorMeta m) { m.setColor(t.color); chest.setItemMeta(m); }
            s.getEquipment().setChestplate(chest);
            s.getEquipment().setItemInMainHand(new ItemStack(t.tool));
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                try { s.addEquipmentLock(slot, ArmorStand.LockType.REMOVING_OR_CHANGING); } catch (IllegalArgumentException ignored) { }
            }
        });
        save(a, new Data(t, lvl == null ? 1 : lvl, System.currentTimeMillis(), 0));
        features.store().addGlobal("minions:" + is.id(), 1);
        it.setAmount(it.getAmount() - 1);
        p.sendMessage(Text.prefixed("<success>🤖 " + t.label + " arbeitet jetzt für dich! <gray>Rechtsklick zum Einsammeln."));
    }

    /* ── Menü ── */

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractAtEntityEvent e) {
        if (!(e.getRightClicked() instanceof ArmorStand a)) return;
        Data d = data(a);
        if (d == null) return;
        e.setCancelled(true);
        Island is = islandAt(a.getLocation()).orElse(null);
        if (is == null || !is.canFarm(e.getPlayer().getUniqueId())) { e.getPlayer().sendActionBar(Text.mm("<red>Fremder Minion.")); return; }
        new MinionMenu(e.getPlayer(), a).open();
    }

    @EventHandler(ignoreCancelled = true)
    public void onManipulate(PlayerArmorStandManipulateEvent e) {
        if (data(e.getRightClicked()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof ArmorStand a && data(a) != null) e.setCancelled(true);
    }

    private final class MinionMenu extends Menu {
        private final ArmorStand stand;

        MinionMenu(Player p, ArmorStand stand) {
            super(p, "<aqua><bold>🤖 Minion", 3);
            this.stand = stand;
        }

        /** Minion inzwischen (von jemand anderem) aufgehoben? Dann darf kein Knopf mehr wirken */
        private boolean gone() {
            if (stand.isValid()) return false;
            viewer.closeInventory();
            return true;
        }

        @Override
        protected void build() {
            border();
            if (!stand.isValid()) { closeButton(22); fill(); return; }
            Data d = data(stand).update();
            save(stand, d);
            item(4, ItemBuilder.of(d.type().head()).name("<aqua>" + d.type().label + " <gray>Stufe " + d.level())
                    .lore("<gray>Alle <white>" + interval(d.type(), d.level()) / 1000 + " s <gray>1× " + pretty(d.type().product),
                            "<gray>Lager <white>" + d.stored() + " / " + cap(d.level())).build());
            button(11, ItemBuilder.of(Material.CHEST).name("<green>Einsammeln (" + d.stored() + ")").build(), e -> {
                if (gone()) return;
                Data cur = data(stand).update();
                int left = cur.stored();
                while (left > 0) {
                    int n = Math.min(64, left);
                    var rest = viewer.getInventory().addItem(new ItemStack(cur.type().product, n));
                    int notFit = rest.values().stream().mapToInt(ItemStack::getAmount).sum();
                    left -= n - notFit;
                    if (notFit > 0) break;
                }
                save(stand, new Data(cur.type(), cur.level(), cur.last(), left));
                if (left > 0) viewer.sendMessage(Text.prefixed("<gray>Inventar voll – " + left + " bleiben im Minion."));
                refresh();
            });
            if (d.level() < MAX_LEVEL) {
                long cost = upgradeCost(d.type(), d.level());
                button(13, ItemBuilder.of(Material.EXPERIENCE_BOTTLE).name("<gold>Upgrade auf Stufe " + (d.level() + 1))
                        .lore("<gray>Schneller & größeres Lager", "<gray>Preis <dark_gray>» <gold>" + String.format("%,d", cost) + " ⛁").build(), e -> {
                    if (gone() || data(stand).level() != d.level()) return;
                    if (!CrafterAPI.economy().map(ec -> ec.withdraw(viewer.getUniqueId(), cost)).orElse(false)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
                    Data cur = data(stand).update();
                    save(stand, new Data(cur.type(), cur.level() + 1, cur.last(), cur.stored()));
                    de.crafterteam.core.gui.Sfx.play(viewer, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
                    refresh();
                });
            } else item(13, ItemBuilder.of(Material.NETHER_STAR).name("<gold>Maximale Stufe").build());
            button(15, ItemBuilder.of(Material.BARRIER).name("<red>Aufheben").lore("<gray>Lager wird vorher eingesammelt").build(), e -> {
                if (gone()) return;
                Data cur = data(stand).update();
                if (cur.stored() > 0) { viewer.sendMessage(Text.prefixed("<error>Erst einsammeln.")); return; }
                ItemStack it = plugin.customItems().create("minion_" + cur.type().name().toLowerCase(Locale.ROOT));
                var meta = it.getItemMeta();
                meta.getPersistentDataContainer().set(levelKey, PersistentDataType.INTEGER, cur.level());
                meta.lore(java.util.stream.Stream.concat(meta.lore() == null ? java.util.stream.Stream.empty() : meta.lore().stream(),
                        java.util.stream.Stream.of(Text.mm("<gold>Stufe " + cur.level()))).toList());
                it.setItemMeta(meta);
                viewer.getInventory().addItem(it).values().forEach(x -> viewer.getWorld().dropItem(viewer.getLocation(), x));
                islandAt(stand.getLocation()).ifPresent(is -> features.store().addGlobal("minions:" + is.id(), -1));
                stand.remove();
                viewer.closeInventory();
            });
            closeButton(22);
            fill();
        }
    }

    /* ── Animation: nur bei Spielern in der Nähe, alle 2 s ── */

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            var w = plugin.islandWorld();
            if (w == null) return;
            java.util.Set<Entity> seen = new java.util.HashSet<>();
            for (Player p : w.getPlayers()) {
                for (ArmorStand a : p.getLocation().getNearbyEntitiesByType(ArmorStand.class, 20)) {
                    if (!seen.add(a)) continue;
                    Data d = data(a);
                    if (d == null) continue;
                    boolean up = a.getRightArmPose().getX() > -0.5;
                    a.setRightArmPose(new EulerAngle(up ? -1.4 : -0.2, 0, 0));
                    if (!up) w.spawnParticle(Particle.BLOCK, a.getLocation().add(a.getLocation().getDirection().multiply(0.6)).add(0, 0.2, 0), 6, 0.1, 0.1, 0.1,
                            (d.type().head().isBlock() ? d.type().head() : Material.STONE).createBlockData());
                    if (ThreadLocalRandom.current().nextInt(5) == 0) save(a, d.update()); // Namensschild aktuell halten
                }
            }
        }, 40L, 40L);
    }

    private final class Shop extends Menu {
        Shop(Player p) {
            super(p, "<aqua><bold>🤖 Minions", 3);
        }

        @Override
        protected void build() {
            border();
            int slot = 10;
            for (Type t : Type.values()) {
                long price = plugin.price(t.price);
                button(slot++, ItemBuilder.of(t.head()).name("<aqua>" + t.label)
                        .lore("<gray>Produziert <white>" + pretty(t.product), "<gray>Stufe 1: alle " + interval(t, 1) / 1000 + " s · Lager " + cap(1),
                                "<gray>Stufe 5: alle " + interval(t, 5) / 1000 + " s · Lager " + cap(5), "",
                                "<gray>Preis <dark_gray>» <gold>" + String.format("%,d", price) + " ⛁", "<primary>▶ Kaufen").build(), e -> {
                    if (!CrafterAPI.economy().map(ec -> ec.withdraw(viewer.getUniqueId(), price)).orElse(false)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
                    plugin.customItems().give(viewer, "minion_" + t.name().toLowerCase(Locale.ROOT), 1);
                    viewer.sendMessage(Text.prefixed("<success>🤖 " + t.label + " gekauft – stell ihn auf deiner Insel auf!"));
                });
            }
            closeButton(22);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "minions", List.of("minion", "helfer"), "Minions kaufen (sammeln Ressourcen auf deiner Insel)", (p, a) -> new Shop(p).open());
    }

}
