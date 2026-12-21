package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Light;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Locale;

/**
 * 🛋 Möbel aus dem Resource-Pack: beim Möbelhändler ({@code /moebel}) kaufen, mit Rechtsklick auf einen Block platzieren.
 * Rechtsklick = hinsetzen (Stühle, Sofa, Bank) · Shift+Rechtsklick = drehen · Shift+Linksklick = abbauen (Item zurück).
 * Platzieren nur dort, wo der Spieler bauen darf (Mietfläche, eigene Insel/Plot …).
 */
public final class Furniture implements Feature, Listener {

    /** Reihenfolge = tools/pack/furniture.py ORDER (custom_model_data 6000+i) */
    public enum Type {
        STUHL("Stuhl", 800, 0.45, 0, false), TISCH("Tisch", 1200, -1, 0, true), SOFA("Sofa", 3500, 0.5, 0, false),
        BETT("Bett", 4000, -1, 0, false), STEHLAMPE("Stehlampe", 1500, -1, 15, false), TISCHLAMPE("Tischlampe", 900, -1, 12, false),
        REGAL("Bücherregal", 2200, -1, 0, true), SCHRANK("Schrank", 2600, -1, 0, true), PFLANZE("Zimmerpflanze", 600, -1, 0, false),
        TEPPICH("Teppich", 1400, -1, 0, false), KAMIN("Kamin", 5000, -1, 14, true), FASS("Fass", 700, -1, 0, true),
        STANDUHR("Standuhr", 3200, -1, 0, true), BANK("Parkbank", 1800, 0.5, 0, false), LATERNE("Laterne", 1300, -1, 15, false),
        KISTE("Holzkiste", 500, -1, 0, true);

        final String label;
        final long price;
        final double seat;
        final int light;
        final boolean solid;

        Type(String label, long price, double seat, int light, boolean solid) {
            this.label = label;
            this.price = price;
            this.seat = seat;
            this.light = light;
            this.solid = solid;
        }

        int model() { return 6000 + ordinal(); }
    }

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey itemKey, partKey, seatKey;

    public Furniture(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.itemKey = new NamespacedKey(plugin, "furniture_item");
        this.partKey = new NamespacedKey(plugin, "furniture");
        this.seatKey = new NamespacedKey(plugin, "furniture_seat");
    }

    public ItemStack furnitureItem(Type t) {
        ItemStack it = ItemBuilder.of(Material.PAPER).model(t.model()).name("<gold>🛋 " + t.label)
                .lore("<gray>Rechtsklick auf einen Block: platzieren", "<dark_gray>Shift+Rechtsklick drehen · Shift+Linksklick abbauen").build();
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, t.name());
        it.setItemMeta(m);
        return it;
    }

    private Type typeOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        String s = it.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
        try { return s == null ? null : Type.valueOf(s); } catch (IllegalArgumentException e) { return null; }
    }

    /** Darf der Spieler an dieser Stelle bauen? (Spawn-Stadt: Mietfläche · sonst: Schutz-Plugins über ein Probe-Event) */
    private boolean mayBuild(Player p, Block b, Block against) {
        if (p.hasPermission("crafterteam.furniture.admin")) return true;
        Hub hub = features.get(Hub.class);
        if (hub != null && hub.isHub(b.getWorld())) {
            Rentals r = features.get(Rentals.class);
            return r != null && r.canBuild(p, b.getLocation());
        }
        BlockPlaceEvent probe = new BlockPlaceEvent(b, b.getState(), against, new ItemStack(Material.STONE), p, true, EquipmentSlot.HAND);
        plugin.getServer().getPluginManager().callEvent(probe);
        return !probe.isCancelled() && probe.canBuild();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) return;
        Type t = typeOf(e.getItem());
        if (t == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Block b = e.getClickedBlock().getRelative(e.getBlockFace() == null ? BlockFace.UP : e.getBlockFace());
        if (!b.getType().isAir() && b.getType() != Material.LIGHT) { p.sendActionBar(Text.mm("<red>Hier ist kein Platz.")); return; }
        if (!b.getWorld().getNearbyEntities(b.getLocation().add(0.5, 0.5, 0.5), 0.4, 0.4, 0.4, en -> en.getPersistentDataContainer().has(partKey)).isEmpty()) {
            p.sendActionBar(Text.mm("<red>Hier steht schon ein Möbelstück."));
            return;
        }
        if (!mayBuild(p, b, e.getClickedBlock())) { p.sendActionBar(Text.mm("<red>Hier darfst du keine Möbel aufstellen.")); return; }
        float yaw = Math.round((p.getLocation().getYaw() + 180) / 90f) * 90f;
        spawn(b, t, yaw);
        ItemStack hand = p.getInventory().getItemInMainHand();
        hand.setAmount(hand.getAmount() - 1);
        p.playSound(b.getLocation(), org.bukkit.Sound.BLOCK_WOOD_PLACE, 1f, 1f);
    }

    private void spawn(Block b, Type t, float yaw) {
        World w = b.getWorld();
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        c.setYaw(yaw);
        String tag = t.name() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
        ItemDisplay d = w.spawn(c, ItemDisplay.class, x -> {
            ItemStack it = ItemBuilder.of(Material.PAPER).model(t.model()).build();
            x.setItemStack(it);
            x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            x.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf()));
            x.setRotation(yaw, 0);
            x.setPersistent(true);
            x.getPersistentDataContainer().set(partKey, PersistentDataType.STRING, tag);
        });
        w.spawn(b.getLocation().add(0.5, -0.02, 0.5), Interaction.class, x -> {
            x.setInteractionWidth(1.04f);
            x.setInteractionHeight(t == Type.TEPPICH ? 0.15f : 1.04f);
            x.setResponsive(true);
            x.setPersistent(true);
            x.getPersistentDataContainer().set(partKey, PersistentDataType.STRING, tag + ";" + d.getUniqueId());
        });
        if (t.light > 0) {
            b.setType(Material.LIGHT, false);
            if (b.getBlockData() instanceof Light l) {
                l.setLevel(t.light);
                b.setBlockData(l, false);
            }
        } else if (t.solid) b.setType(Material.BARRIER, false);
    }

    private void remove(Entity hit, Player p) {
        String tag = hit.getPersistentDataContainer().get(partKey, PersistentDataType.STRING);
        if (tag == null) return;
        String[] s = tag.split(";");
        Type t;
        try { t = Type.valueOf(s[0]); } catch (IllegalArgumentException e) { return; }
        Block b = hit.getWorld().getBlockAt(Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3]));
        if (s.length > 4) {
            Entity d = plugin.getServer().getEntity(java.util.UUID.fromString(s[4]));
            if (d != null) d.remove();
        }
        for (Entity en : hit.getPassengers()) en.remove();
        hit.remove();
        if (b.getType() == Material.LIGHT || b.getType() == Material.BARRIER) b.setType(Material.AIR, false);
        if (p != null) {
            var left = p.getInventory().addItem(furnitureItem(t));
            left.values().forEach(x -> p.getWorld().dropItemNaturally(p.getLocation(), x));
            p.playSound(b.getLocation(), org.bukkit.Sound.BLOCK_WOOD_BREAK, 1f, 1f);
        }
    }

    /** Alle Möbel in einem Bereich entfernen (z. B. wenn eine Mietfläche zurückgesetzt wird). */
    public void clear(World w, int x1, int y1, int z1, int x2, int y2, int z2) {
        org.bukkit.util.BoundingBox box = new org.bukkit.util.BoundingBox(x1, y1, z1, x2 + 1, y2 + 1, z2 + 1);
        for (Entity en : w.getNearbyEntities(box, en -> en.getPersistentDataContainer().has(partKey))) en.remove();
    }

    @EventHandler(ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent e) {
        Entity en = e.getAttacked();
        if (!(en instanceof Interaction) || !en.getPersistentDataContainer().has(partKey)) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.isSneaking()) { p.sendActionBar(Text.mm("<gray>Shift+Linksklick = Möbelstück abbauen")); return; }
        Block b = en.getLocation().getBlock();
        if (!mayBuild(p, b, b.getRelative(BlockFace.DOWN))) { p.sendActionBar(Text.mm("<red>Das ist nicht dein Möbelstück.")); return; }
        remove(en, p);
    }

    @EventHandler
    public void onUse(PlayerInteractEntityEvent e) {
        Entity en = e.getRightClicked();
        if (!(en instanceof Interaction) || !en.getPersistentDataContainer().has(partKey)) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        String[] s = en.getPersistentDataContainer().get(partKey, PersistentDataType.STRING).split(";");
        Type t;
        try { t = Type.valueOf(s[0]); } catch (IllegalArgumentException ex) { return; }
        if (p.isSneaking()) {
            Block b = en.getLocation().getBlock();
            if (!mayBuild(p, b, b.getRelative(BlockFace.DOWN))) return;
            Entity d = s.length > 4 ? plugin.getServer().getEntity(java.util.UUID.fromString(s[4])) : null;
            if (d != null) d.setRotation(d.getLocation().getYaw() + 90, 0);
            return;
        }
        if (t.seat >= 0 && !p.isInsideVehicle()) {
            Location seat = en.getLocation().add(0, t.seat - 0.35, 0);
            ArmorStand st = en.getWorld().spawn(seat, ArmorStand.class, a -> {
                a.setMarker(true);
                a.setInvisible(true);
                a.setGravity(false);
                a.setSmall(true);
                a.setPersistent(false);
                a.getPersistentDataContainer().set(seatKey, PersistentDataType.BYTE, (byte) 1);
            });
            st.addPassenger(p);
        }
    }

    @EventHandler
    public void onDismount(EntityDismountEvent e) {
        if (e.getDismounted().getPersistentDataContainer().has(seatKey)) {
            Entity seat = e.getDismounted();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                seat.remove();
                e.getEntity().teleport(e.getEntity().getLocation().add(0, 0.6, 0));
            });
        }
    }

    private final class Shop extends Menu {
        Shop(Player viewer) {
            super(viewer, "<gold><bold>🛋 Möbelhändler", 5);
        }

        @Override
        protected void build() {
            border();
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29};
            Type[] all = Type.values();
            for (int i = 0; i < all.length && i < slots.length; i++) {
                Type t = all[i];
                List<String> lore = new java.util.ArrayList<>();
                lore.add("<gray>Preis: <gold>" + String.format(Locale.GERMANY, "%,d", t.price) + " Coins");
                if (t.seat >= 0) lore.add("<aqua>🪑 Man kann sich hinsetzen");
                if (t.light > 0) lore.add("<yellow>💡 Leuchtet");
                lore.add("");
                lore.add("<primary>▶ Klicken zum Kaufen");
                button(slots[i], ItemBuilder.of(Material.PAPER).model(t.model()).name("<gold>" + t.label).lore(lore).build(), e -> {
                    var eco = CrafterAPI.economy().orElse(null);
                    if (eco == null || !eco.has(viewer.getUniqueId(), t.price)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Coins.")); return; }
                    eco.withdraw(viewer.getUniqueId(), t.price);
                    var left = viewer.getInventory().addItem(furnitureItem(t));
                    left.values().forEach(x -> viewer.getWorld().dropItemNaturally(viewer.getLocation(), x));
                    de.crafterteam.core.gui.Sfx.play(viewer, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
                    features.store().add(viewer.getUniqueId(), "moebel:gekauft", 1);
                    features.store().set(viewer.getUniqueId(), "moebel:typ:" + t.name().toLowerCase(Locale.ROOT), "1");
                });
            }
            item(40, ItemBuilder.of(Material.BOOK).name("<white>So geht's").lore("<gray>Rechtsklick auf einen Block = aufstellen",
                    "<gray>Rechtsklick auf Möbel = hinsetzen", "<gray>Shift+Rechtsklick = drehen", "<gray>Shift+Linksklick = abbauen",
                    "", "<gray>In der Spawn-Stadt nur auf deiner Mietfläche.").build());
            closeButton(44);
            fill();
        }
    }

    public void openShop(Player p) {
        new Shop(p).open();
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "moebel", List.of("möbel", "furniture", "einrichtung"), "Möbel kaufen & aufstellen", (p, a) -> openShop(p));
    }
}
