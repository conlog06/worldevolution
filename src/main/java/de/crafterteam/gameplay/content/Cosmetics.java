package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🎩 Kosmetik ({@code /kosmetik}): 3D-Hüte & Rücken-Items aus dem Resource-Pack, Partikel-Spuren und Emotes.
 * Kaufen mit Coins; einige Teile nur mit Rang ({@code crafterteam.cosmetics.vip}).
 */
public final class Cosmetics implements Feature, Listener {

    enum Slot { HAT, BACK, TRAIL, EMOTE }

    record Item(String id, Slot slot, String name, Material icon, long price, boolean vip, int model) {}

    private static final List<Item> ITEMS = new ArrayList<>();

    static {
        String[][] hats = {{"zylinder", "Zylinder", "BLACK_WOOL", "8000"}, {"krone", "Krone", "GOLD_INGOT", "50000"}, {"wikinger", "Wikingerhelm", "IRON_HELMET", "20000"},
                {"zauberhut", "Zauberhut", "PURPLE_WOOL", "15000"}, {"partyhut", "Partyhut", "CAKE", "5000"}, {"cowboy", "Cowboyhut", "LEATHER", "10000"},
                {"heiligenschein", "Heiligenschein", "GLOWSTONE_DUST", "0"}, {"hasenohren", "Hasenohren", "RABBIT_FOOT", "7500"}};
        for (int i = 0; i < hats.length; i++)
            ITEMS.add(new Item(hats[i][0], Slot.HAT, hats[i][1], Material.valueOf(hats[i][2]), Long.parseLong(hats[i][3]), hats[i][3].equals("0"), 7000 + i));
        String[][] backs = {{"rucksack", "Lederrucksack", "BUNDLE", "6000"}, {"engelsfluegel", "Engelsflügel", "FEATHER", "0"},
                {"jetpack", "Jetpack", "FIREWORK_ROCKET", "40000"}, {"drachenfluegel", "Drachenflügel", "DRAGON_BREATH", "0"}};
        for (int i = 0; i < backs.length; i++)
            ITEMS.add(new Item(backs[i][0], Slot.BACK, backs[i][1], Material.valueOf(backs[i][2]), Long.parseLong(backs[i][3]), backs[i][3].equals("0"), 7008 + i));
        String[][] trails = {{"herzen", "Herzen", "RED_DYE", "5000"}, {"noten", "Musiknoten", "NOTE_BLOCK", "5000"}, {"flammen", "Flammen", "BLAZE_POWDER", "12000"},
                {"schnee", "Schneeflocken", "SNOWBALL", "8000"}, {"funken", "Funken", "FIREWORK_STAR", "10000"}, {"regenbogen", "Regenbogen", "PRISMARINE_CRYSTALS", "0"},
                {"seifenblasen", "Seifenblasen", "GLASS_BOTTLE", "6000"}, {"magie", "Magie", "ENCHANTED_BOOK", "15000"}};
        for (String[] t : trails) ITEMS.add(new Item(t[0], Slot.TRAIL, t[1], Material.valueOf(t[2]), Long.parseLong(t[3]), t[3].equals("0"), 0));
        String[][] emotes = {{"winken", "Winken", "PLAYER_HEAD", "0"}, {"herz", "Herz zeigen", "POPPY", "2000"}, {"jubeln", "Jubeln", "FIREWORK_ROCKET", "3000"},
                {"wut", "Wütend", "MAGMA_CREAM", "2000"}, {"schlafen", "Müde", "WHITE_BED", "2000"}, {"tanzen", "Tanzen", "MUSIC_DISC_CAT", "8000"}};
        for (String[] t : emotes) ITEMS.add(new Item(t[0], Slot.EMOTE, t[1], Material.valueOf(t[2]), Long.parseLong(t[3]), false, 0));
    }

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<UUID, ItemDisplay[]> shown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> emoteCd = new ConcurrentHashMap<>();
    private int tick;

    public Cosmetics(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private Item find(String id) {
        for (Item i : ITEMS) if (i.id().equals(id)) return i;
        return null;
    }

    private boolean owns(Player p, Item i) {
        if (i.vip() && p.hasPermission("crafterteam.cosmetics.vip")) return true;
        if (i.price() == 0 && !i.vip()) return true;
        return "1".equals(features.store().get(p.getUniqueId(), "cos:own:" + i.id(), "0"));
    }

    private Item equipped(Player p, Slot s) {
        return find(features.store().get(p.getUniqueId(), "cos:" + s.name().toLowerCase(Locale.ROOT), ""));
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 2L);
    }

    private ItemDisplay display(Location at, int model, float scale) {
        return at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(ItemBuilder.of(Material.PAPER).model(model).build());
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setPersistent(false);
            d.setTeleportDuration(2);
            d.setBillboard(Display.Billboard.FIXED);
            d.setTransformation(new Transformation(new Vector3f(0, scale * 0.5f, 0), new Quaternionf(), new Vector3f(scale, scale, scale), new Quaternionf()));
        });
    }

    /** angezeigte Modelle je Spieler {Hut, Rücken} – spart das Auslesen der Items alle zwei Ticks */
    private final Map<UUID, int[]> models = new ConcurrentHashMap<>();

    private void tick() {
        tick++;
        float sign = (float) plugin.getConfig().getDouble("cosmetics.pitch-sign", 1);
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (!features.store().loaded(p.getUniqueId())) continue;
            boolean hidden = p.isInvisible() || p.getGameMode() == GameMode.SPECTATOR || p.isDead();
            Item hat = hidden ? null : equipped(p, Slot.HAT), back = hidden ? null : equipped(p, Slot.BACK);
            ItemDisplay[] d = shown.get(p.getUniqueId());
            Item trail = hidden ? null : equipped(p, Slot.TRAIL);
            if (hat == null && back == null && d == null && trail == null) continue; // die meisten Spieler: nichts zu tun
            if (d == null) shown.put(p.getUniqueId(), d = new ItemDisplay[2]);
            int[] m = models.computeIfAbsent(p.getUniqueId(), k -> new int[2]);
            float yaw = p.getBodyYaw();
            // Hut dreht um den Hals: Position = Hals, Neigung über die Transformation (folgt dem Kopf)
            double neck = p.isSneaking() ? 1.2 : p.isSwimming() || p.isGliding() ? 0.3 : 1.5;
            Location head = p.getLocation().add(0, neck, 0);
            head.setYaw(p.getLocation().getYaw());
            head.setPitch(0);
            float pitch = p.isSwimming() || p.isGliding() ? 0 : p.getLocation().getPitch();
            Vector dir = new Vector(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
            Location backAt = p.getLocation().add(0, (p.isSneaking() ? 0.95 : 1.15), 0).subtract(dir.multiply(0.32));
            backAt.setYaw(yaw);
            backAt.setPitch(0);
            d[0] = place(d[0], hat, head, 1.0f, m, 0);
            if (d[0] != null) tilt(d[0], pitch, sign);
            d[1] = place(d[1], back, backAt, 1.0f, m, 1);
            // Spuren
            if (trail != null && tick % 2 == 0) {
                Vector v = p.getVelocity();
                boolean moving = v.getX() * v.getX() + v.getZ() * v.getZ() > 0.001 || tick % 10 == 0;
                if (moving) trail(p, trail.id());
            }
        }
    }

    /** Hut-Neigung: um den Hals drehen, Hut sitzt 0,3 Blöcke über dem Hals (Kopfoberseite) */
    private void tilt(ItemDisplay d, float pitch, float sign) {
        Quaternionf q = new Quaternionf().rotateX((float) Math.toRadians(pitch) * sign);
        Vector3f offset = q.transform(new Vector3f(0, 0.3f + 0.5f, 0));
        Transformation now = d.getTransformation();
        if (now.getLeftRotation().equals(q, 0.01f)) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(2);
        d.setTransformation(new Transformation(offset, q, new Vector3f(1, 1, 1), new Quaternionf()));
    }

    private ItemDisplay place(ItemDisplay d, Item item, Location at, float scale, int[] models, int slot) {
        if (item == null) {
            if (d != null) d.remove();
            return null;
        }
        if (d == null || !d.isValid() || !d.getWorld().equals(at.getWorld()) || d.getLocation().distanceSquared(at) > 36 || models[slot] != item.model()) {
            models[slot] = item.model();
            if (d != null) d.remove();
            return display(at, item.model(), scale);
        }
        d.teleport(at);
        return d;
    }

    private void trail(Player p, String id) {
        Location l = p.getLocation().add(0, 0.15, 0);
        var w = p.getWorld();
        switch (id) {
            case "herzen" -> w.spawnParticle(Particle.HEART, l.add(0, 0.4, 0), 1, 0.2, 0.1, 0.2, 0);
            case "noten" -> w.spawnParticle(Particle.NOTE, l.add(0, 0.5, 0), 1, 0.25, 0.1, 0.25, 1);
            case "flammen" -> w.spawnParticle(Particle.FLAME, l, 3, 0.15, 0.02, 0.15, 0.01);
            case "schnee" -> w.spawnParticle(Particle.SNOWFLAKE, l.add(0, 0.3, 0), 3, 0.2, 0.1, 0.2, 0.01);
            case "funken" -> w.spawnParticle(Particle.FIREWORK, l, 2, 0.15, 0.05, 0.15, 0.02);
            case "regenbogen" -> {
                float hue = (tick % 60) / 60f;
                java.awt.Color c = java.awt.Color.getHSBColor(hue, 1f, 1f);
                w.spawnParticle(Particle.DUST, l, 3, 0.2, 0.05, 0.2, 0, new Particle.DustOptions(Color.fromRGB(c.getRed(), c.getGreen(), c.getBlue()), 1.2f));
            }
            case "seifenblasen" -> w.spawnParticle(Particle.BUBBLE_POP, l.add(0, 0.6, 0), 2, 0.25, 0.2, 0.25, 0.01);
            case "magie" -> w.spawnParticle(Particle.ENCHANT, l.add(0, 1, 0), 6, 0.3, 0.4, 0.3, 0.5);
            default -> { }
        }
    }

    private void emote(Player p, Item e) {
        long now = System.currentTimeMillis();
        if (emoteCd.getOrDefault(p.getUniqueId(), 0L) > now) { p.sendActionBar(Text.mm("<gray>Kurz warten …")); return; }
        emoteCd.put(p.getUniqueId(), now + 3000);
        Location l = p.getLocation().add(0, 2.2, 0);
        var w = p.getWorld();
        String text = switch (e.id()) {
            case "winken" -> "winkt 👋";
            case "herz" -> "zeigt ein Herz ❤";
            case "jubeln" -> "jubelt 🎉";
            case "wut" -> "ist wütend 💢";
            case "schlafen" -> "ist müde 💤";
            case "tanzen" -> "tanzt 💃";
            default -> "…";
        };
        switch (e.id()) {
            case "winken" -> { p.swingMainHand(); plugin.getServer().getScheduler().runTaskLater(plugin, p::swingMainHand, 6L); }
            case "herz" -> w.spawnParticle(Particle.HEART, l, 8, 0.4, 0.3, 0.4, 0);
            case "jubeln" -> { w.spawnParticle(Particle.FIREWORK, l, 30, 0.3, 0.3, 0.3, 0.12); w.playSound(l, org.bukkit.Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.8f, 1.2f); }
            case "wut" -> w.spawnParticle(Particle.ANGRY_VILLAGER, l, 6, 0.3, 0.2, 0.3, 0);
            case "schlafen" -> w.spawnParticle(Particle.CLOUD, l, 10, 0.3, 0.2, 0.3, 0.01);
            case "tanzen" -> {
                for (int i = 0; i < 8; i++) {
                    int k = i;
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                        if (!p.isOnline()) return;
                        Location r = p.getLocation();
                        r.setYaw(r.getYaw() + 45);
                        p.setRotation(r.getYaw(), r.getPitch());
                        w.spawnParticle(Particle.NOTE, p.getLocation().add(0, 2.1, 0), 2, 0.4, 0.2, 0.4, 1);
                        if (k % 2 == 0) p.swingOffHand(); else p.swingMainHand();
                    }, i * 4L);
                }
            }
            default -> { }
        }
        for (Player o : w.getPlayers()) if (o.getLocation().distanceSquared(p.getLocation()) < 20 * 20)
            o.sendMessage(Text.mm("<dark_gray>* <gray><i>" + p.getName() + " " + text));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        models.remove(e.getPlayer().getUniqueId());
        ItemDisplay[] d = shown.remove(e.getPlayer().getUniqueId());
        if (d != null) for (ItemDisplay x : d) if (x != null) x.remove();
    }

    public void disable() {
        shown.values().forEach(d -> { for (ItemDisplay x : d) if (x != null) x.remove(); });
        shown.clear();
    }

    private final class Shop extends Menu {
        private final Slot slot;

        Shop(Player viewer, Slot slot) {
            super(viewer, "<light_purple><bold>🎩 Kosmetik", 6);
            this.slot = slot;
        }

        @Override
        protected void build() {
            border();
            Slot[] tabs = Slot.values();
            String[] names = {"🎩 Hüte", "🎒 Rücken", "✨ Spuren", "😀 Emotes"};
            Material[] icons = {Material.LEATHER_HELMET, Material.BUNDLE, Material.BLAZE_POWDER, Material.PLAYER_HEAD};
            for (int i = 0; i < tabs.length; i++) {
                Slot t = tabs[i];
                button(1 + i * 2, ItemBuilder.of(icons[i]).name((t == slot ? "<green><bold>" : "<gray>") + names[i]).glow(t == slot).build(),
                        e -> new Shop(viewer, t).open());
            }
            int[] slots = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
            int k = 0;
            Item on = slot == Slot.EMOTE ? null : equipped(viewer, slot);
            for (Item it : ITEMS) {
                if (it.slot() != slot || k >= slots.length) continue;
                boolean own = owns(viewer, it), active = it.equals(on);
                List<String> lore = new ArrayList<>();
                if (it.vip()) lore.add("<gold>⭐ Nur mit Rang");
                if (!own && !it.vip()) lore.add("<gray>Preis: <gold>" + String.format(Locale.GERMANY, "%,d", it.price()) + " Coins");
                lore.add("");
                lore.add(slot == Slot.EMOTE ? (own ? "<primary>▶ Ausführen" : "<primary>▶ Kaufen")
                        : active ? "<green>✔ Angelegt – klicken zum Ablegen" : own ? "<primary>▶ Anlegen" : it.vip() ? "<gray>Gesperrt" : "<primary>▶ Kaufen");
                ItemBuilder b = it.model() > 0 ? ItemBuilder.of(Material.PAPER).model(it.model()) : ItemBuilder.of(it.icon());
                button(slots[k++], b.name((active ? "<green>" : own ? "<white>" : "<gray>") + it.name()).lore(lore).glow(active).build(), e -> click(viewer, it));
            }
            closeButton(49);
            fill();
        }
    }

    private void click(Player p, Item it) {
        var store = features.store();
        if (!owns(p, it)) {
            if (it.vip()) { p.sendMessage(Text.prefixed("<error>Nur mit Rang erhältlich.")); return; }
            var eco = CrafterAPI.economy().orElse(null);
            if (eco == null || !eco.has(p.getUniqueId(), it.price())) { p.sendMessage(Text.prefixed("<error>Nicht genug Coins.")); return; }
            eco.withdraw(p.getUniqueId(), it.price());
            store.set(p.getUniqueId(), "cos:own:" + it.id(), "1");
            de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
            p.sendMessage(Text.prefixed("<success>" + it.name() + " gekauft!"));
        } else if (it.slot() == Slot.EMOTE) {
            p.closeInventory();
            emote(p, it);
            return;
        } else {
            String key = "cos:" + it.slot().name().toLowerCase(Locale.ROOT);
            store.set(p.getUniqueId(), key, it.equals(equipped(p, it.slot())) ? "" : it.id());
        }
        new Shop(p, it.slot()).open();
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "kosmetik", List.of("garderobe", "hut", "hats"), "Hüte, Rücken-Items, Spuren & Emotes", (p, a) -> new Shop(p, Slot.HAT).open());
        Cmd.player(r, "emote", List.of("em"), "Emote ausführen", (p, a) -> {
            Item it = a.length == 0 ? null : find(a[0].toLowerCase(Locale.ROOT));
            if (it == null || it.slot() != Slot.EMOTE) { new Shop(p, Slot.EMOTE).open(); return; }
            if (!owns(p, it)) { p.sendMessage(Text.prefixed("<error>Dieses Emote hast du noch nicht. <gray>/kosmetik")); return; }
            emote(p, it);
        });
    }
}
