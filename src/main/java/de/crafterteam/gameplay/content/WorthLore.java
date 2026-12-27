package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 💎 Itemwert in der Item-Beschreibung – NUR in der Anzeige: die Zeile wird erst beim Senden an den Client ergänzt,
 * die echten Items bleiben unverändert (stapeln, handeln & Rezepte funktionieren wie vorher).
 * Kreativmodus ist ausgenommen, weil der Client dort Items an den Server zurückschickt.
 * Passt die Server-Version nicht, schaltet sich die Anzeige beim Start selbst ab.
 */
final class WorthLore implements Listener {

    private static final String HANDLER = "worldevolution_worth";
    private static final List<String> PACKETS = List.of("ClientboundContainerSetSlotPacket", "ClientboundContainerSetContentPacket",
            "ClientboundSetCursorItemPacket", "ClientboundSetPlayerInventoryPacket");

    private final GameplayPlugin plugin;
    private final Worth worth;
    private final Features features;

    private Class<?> nmsItem;
    private Method asCopy, asNms;
    private final Map<Class<?>, Shape> shapes = new ConcurrentHashMap<>();
    /** Spieler, bei denen gerade nichts ergänzt wird (Menü offen, Kreativmodus, ausgeschaltet) */
    private final Set<UUID> menuOpen = ConcurrentHashMap.newKeySet(), creative = ConcurrentHashMap.newKeySet(), off = ConcurrentHashMap.newKeySet();
    private volatile boolean broken;

    private record Shape(Field[] fields, Constructor<?> ctor) {}

    WorthLore(GameplayPlugin plugin, Features features, Worth worth) {
        this.plugin = plugin;
        this.features = features;
        this.worth = worth;
    }

    boolean start() {
        try {
            nmsItem = Class.forName("net.minecraft.world.item.ItemStack");
            Class<?> craft = Class.forName(plugin.getServer().getClass().getPackageName() + ".inventory.CraftItemStack");
            asCopy = find(craft, "asBukkitCopy", nmsItem);
            asNms = find(craft, "asNMSCopy", ItemStack.class);
            for (String n : PACKETS) {
                Class<?> c = Class.forName("net.minecraft.network.protocol.game." + n);
                shapes.put(c, shape(c));
            }
            // Selbsttest: echtes Paket bauen, umschreiben und die Beschreibung prüfen
            Class<?> slot = Class.forName("net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket");
            Object packet = shapes.get(slot).ctor().newInstance(0, 0, 36, asNms.invoke(null, new ItemStack(Material.DIAMOND, 5)));
            Object out = rewrite(packet);
            ItemStack shown = null;
            for (Field f : shapes.get(slot).fields()) if (f.getType() == nmsItem) shown = (ItemStack) asCopy.invoke(null, f.get(out));
            if (out == packet || shown == null || shown.lore() == null || shown.lore().isEmpty() || shown.getAmount() != 5)
                throw new IllegalStateException("Selbsttest ohne Ergebnis");
            plugin.getServer().getPluginManager().registerEvents(this, plugin);
            plugin.getServer().getOnlinePlayers().forEach(this::inject);
            plugin.getLogger().info("Itemwert in der Beschreibung bereit ✔ (" + shapes.size() + " Pakete)");
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("Itemwert in der Beschreibung passt nicht zu dieser Server-Version, bleibt aus: " + t);
            return false;
        }
    }

    /** Statische Methode mit einem Parameter, der diesen Typ annimmt (Paper ändert die genaue Signatur zwischen Versionen) */
    private static Method find(Class<?> c, String name, Class<?> arg) throws NoSuchMethodException {
        for (Method m : c.getMethods())
            if (m.getName().equals(name) && Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(arg)) return m;
        throw new NoSuchMethodException(c.getName() + "." + name);
    }

    private static Shape shape(Class<?> c) throws NoSuchMethodException {
        List<Field> fields = new ArrayList<>();
        for (Field f : c.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            fields.add(f);
        }
        Constructor<?> k = c.getDeclaredConstructor(fields.stream().map(Field::getType).toArray(Class<?>[]::new));
        k.setAccessible(true);
        return new Shape(fields.toArray(Field[]::new), k);
    }

    /** Paket mit ergänzten Beschreibungen (oder dasselbe Objekt, wenn nichts zu tun ist) */
    private Object rewrite(Object packet) throws ReflectiveOperationException {
        Shape s = shapes.get(packet.getClass());
        if (s == null) return packet;
        Object[] args = new Object[s.fields().length];
        boolean changed = false;
        for (int i = 0; i < args.length; i++) {
            Object v = s.fields()[i].get(packet);
            Object n = v;
            if (nmsItem.isInstance(v)) n = decorate(v);
            else if (v instanceof List<?> list) {
                List<Object> copy = new ArrayList<>(list.size());
                boolean any = false;
                for (Object o : list) {
                    Object d = nmsItem.isInstance(o) ? decorate(o) : o;
                    any |= d != o;
                    copy.add(d);
                }
                if (any) n = copy;
            }
            changed |= n != v;
            args[i] = n;
        }
        return changed ? s.ctor().newInstance(args) : packet;
    }

    private record Plain(Material type, int amount) {}

    private final Map<Plain, Object> plain = new ConcurrentHashMap<>();
    private final Map<Material, Component> lines = new ConcurrentHashMap<>();

    private Object decorate(Object nms) throws ReflectiveOperationException {
        ItemStack it = (ItemStack) asCopy.invoke(null, nms);
        if (it == null || it.getType().isAir() || plugin.customItems().idOf(it) != null) return nms;
        double w = worth.worth(it.getType());
        if (w <= 0) return nms;
        // normale Items (Erde, Eisen …) nur einmal bauen – das sind fast alle beim Öffnen einer Kiste
        boolean simple = !it.hasItemMeta();
        Plain key = simple ? new Plain(it.getType(), it.getAmount()) : null;
        if (simple) {
            Object hit = plain.get(key);
            if (hit != null) return hit;
        }
        List<Component> lore = it.lore() == null ? new ArrayList<>() : new ArrayList<>(it.lore());
        // nur der Stückwert: ein Stapelwert würde gleiche Items für den Client unterschiedlich aussehen lassen
        lore.add(lines.computeIfAbsent(it.getType(), m -> Text.item("<gray>Wert:</gray> <gold>" + Worth.fmt(w) + " ⛁</gold>")));
        it.lore(lore);
        Object out = asNms.invoke(null, it);
        if (simple) plain.put(key, out);
        return out;
    }

    /* ── Verbindung ── */

    private static Channel channel(Player p) throws ReflectiveOperationException {
        Object handle = p.getClass().getMethod("getHandle").invoke(p);
        Object listener = handle.getClass().getField("connection").get(handle);
        Object con = listener.getClass().getField("connection").get(listener);
        return (Channel) con.getClass().getField("channel").get(con);
    }

    void inject(Player p) {
        UUID u = p.getUniqueId();
        if (p.getGameMode() == GameMode.CREATIVE) creative.add(u);
        if (features.store().get(u, "worth:lore", "1").equals("0")) off.add(u);
        try {
            Channel ch = channel(p);
            ch.eventLoop().execute(() -> {
                if (ch.pipeline().get(HANDLER) != null || ch.pipeline().get("packet_handler") == null) return;
                ch.pipeline().addBefore("packet_handler", HANDLER, new ChannelDuplexHandler() {
                    @Override
                    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
                        Object out = msg;
                        if (!broken && shapes.containsKey(msg.getClass()) && !menuOpen.contains(u) && !creative.contains(u) && !off.contains(u)) {
                            try {
                                out = rewrite(msg);
                            } catch (Throwable t) {
                                broken = true; // nie die Verbindung gefährden
                                plugin.getLogger().warning("Itemwert in der Beschreibung abgeschaltet: " + t);
                                out = msg;
                            }
                        }
                        super.write(ctx, out, promise);
                    }
                });
            });
            p.updateInventory();
        } catch (Throwable t) {
            plugin.getLogger().warning("Itemwert-Anzeige für " + p.getName() + " nicht aktiv: " + t);
        }
    }

    void stop() {
        broken = true;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            try {
                Channel ch = channel(p);
                ch.eventLoop().execute(() -> { if (ch.pipeline().get(HANDLER) != null) ch.pipeline().remove(HANDLER); });
            } catch (Throwable ignored) { }
        }
    }

    /** @return neuer Zustand (true = an) */
    boolean toggle(Player p) {
        boolean on = off.remove(p.getUniqueId());
        if (!on) off.add(p.getUniqueId());
        features.store().set(p.getUniqueId(), "worth:lore", on ? "1" : "0");
        p.updateInventory();
        return on;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        Inventory top = e.getInventory();
        boolean real = !(top.getHolder(false) instanceof Menu) && top.getType() != InventoryType.MERCHANT
                && (top.getLocation() != null || top.getType() == InventoryType.ENDER_CHEST);
        if (real) menuOpen.remove(e.getPlayer().getUniqueId());
        else menuOpen.add(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        if (!menuOpen.remove(e.getPlayer().getUniqueId()) || !(e.getPlayer() instanceof Player p)) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> { if (p.isOnline()) p.updateInventory(); });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMode(PlayerGameModeChangeEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        if (e.getNewGameMode() == GameMode.CREATIVE) creative.add(u);
        else creative.remove(u);
        e.getPlayer().updateInventory(); // Beschreibung vor bzw. nach dem Kreativmodus auffrischen
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        menuOpen.remove(u);
        creative.remove(u);
        off.remove(u);
    }
}
