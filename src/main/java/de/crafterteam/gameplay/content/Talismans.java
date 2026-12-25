package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * 🧿 Talismane ({@code /talismane}): acht Dauerboni mit je fünf Stufen, drei gleichzeitig aktiv.
 * Hergestellt aus Splittern (Gruft, Bosse, neue Bestiarium-Stufen) & Geld. In Duellen und Kämpfen gegen Spieler wirkungslos.
 * Store: {@code talisman:<id>} = Stufe, {@code talisman:splitter}, {@code talisman:aktiv} = kommagetrennt.
 */
public final class Talismans implements Feature, Listener {

    enum T {
        BAER("Bären-Talisman", "+1 Herz pro Stufe", Material.HONEYCOMB),
        FALKE("Falken-Talisman", "+3 % Tempo pro Stufe", Material.FEATHER),
        DACHS("Dachs-Talisman", "+5 % Abbautempo pro Stufe", Material.FLINT),
        WOLF("Wolfs-Talisman", "+3 % Schaden gegen Monster pro Stufe", Material.BONE),
        SCHILDKROETE("Schildkröten-Talisman", "−3 % Schaden von Monstern pro Stufe", Material.TURTLE_SCUTE),
        FUCHS("Fuchs-Talisman", "+3 % Job-Geld pro Stufe", Material.SWEET_BERRIES),
        EULE("Eulen-Talisman", "+4 % Fähigkeiten-XP pro Stufe", Material.SPYGLASS),
        KATZE("Katzen-Talisman", "+1 Block sichere Fallhöhe pro Stufe", Material.RABBIT_FOOT);

        final String label, desc;
        final Material icon;

        T(String label, String desc, Material icon) {
            this.label = label;
            this.desc = desc;
            this.icon = icon;
        }

        String key() { return "talisman:" + name().toLowerCase(java.util.Locale.ROOT); }
    }

    private static final int MAX = 5, SLOTS = 3;
    private static Talismans instance;

    private final GameplayPlugin plugin;
    private final Features features;

    public Talismans(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        instance = this;
    }

    /** Splitter gutschreiben (Gruft, Bosse, Bestiarium) */
    public static void give(Player p, int n) {
        if (instance == null || n <= 0 || !instance.features.store().loaded(p.getUniqueId())) return;
        instance.features.store().add(p.getUniqueId(), "talisman:splitter", n);
        p.sendMessage(Text.prefixed("<light_purple>🧿 Talisman-Splitter:</light_purple> <white>+" + n + "</white> <gray>·</gray> <yellow>/talismane"));
    }

    private List<String> active(UUID u) {
        List<String> l = new ArrayList<>(Arrays.asList(features.store().get(u, "talisman:aktiv", "").split(",")));
        l.removeIf(String::isBlank);
        return l;
    }

    private boolean fighting(Player p) {
        Arena a = features.get(Arena.class);
        return SafeInventory.active(p) || (a != null && a.isFighter(p));
    }

    private int level(Player p, T t) {
        UUID u = p.getUniqueId();
        return active(u).contains(t.name()) ? (int) features.store().getLong(u, t.key()) : 0;
    }

    public static double jobFactor(Player p) { return instance == null ? 1 : 1 + 0.03 * instance.level(p, T.FUCHS); }

    public static double skillFactor(Player p) { return instance == null ? 1 : 1 + 0.04 * instance.level(p, T.EULE); }

    /* ── Wirkung ── */

    private void attribute(Player p, Attribute a, T t, double amount, AttributeModifier.Operation op) {
        var in = p.getAttribute(a);
        if (in == null) return;
        NamespacedKey k = new NamespacedKey(plugin, t.key().replace(':', '_'));
        var old = in.getModifier(k);
        if (old != null && old.getAmount() == amount) return;
        if (old != null) in.removeModifier(k);
        if (amount != 0) in.addTransientModifier(new AttributeModifier(k, amount, op));
    }

    private void apply(Player p) {
        boolean off = fighting(p);
        attribute(p, Attribute.MAX_HEALTH, T.BAER, off ? 0 : 2 * level(p, T.BAER), AttributeModifier.Operation.ADD_NUMBER);
        attribute(p, Attribute.MOVEMENT_SPEED, T.FALKE, off ? 0 : 0.03 * level(p, T.FALKE), AttributeModifier.Operation.ADD_SCALAR);
        attribute(p, Attribute.BLOCK_BREAK_SPEED, T.DACHS, off ? 0 : 0.05 * level(p, T.DACHS), AttributeModifier.Operation.ADD_SCALAR);
        attribute(p, Attribute.SAFE_FALL_DISTANCE, T.KATZE, off ? 0 : level(p, T.KATZE), AttributeModifier.Operation.ADD_NUMBER);
        var h = p.getAttribute(Attribute.MAX_HEALTH);
        if (h != null && !p.isDead() && p.getHealth() > h.getValue()) p.setHealth(h.getValue());
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : plugin.getServer().getOnlinePlayers()) if (features.store().loaded(p.getUniqueId())) apply(p);
        }, 40L, 40L);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Object d = e.getDamager() instanceof Projectile pr ? pr.getShooter() : e.getDamager();
        if (d instanceof Player p && e.getEntity() instanceof Enemy) e.setDamage(e.getDamage() * (1 + 0.03 * level(p, T.WOLF)));
        else if (d instanceof Enemy && e.getEntity() instanceof Player p) e.setDamage(e.getDamage() * (1 - 0.03 * level(p, T.SCHILDKROETE)));
    }

    /* ── Menü ── */

    private static int splitter(int next) { return 10 * next; }

    private long coins(int next) { return plugin.price(plugin.getConfig().getLong("talismans.coins", 5_000)) * next; }

    private final class View extends Menu {
        View(Player p) { super(p, "<light_purple><bold>🧿 Talismane", 5); }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            var store = features.store();
            List<String> act = active(u);
            long have = store.getLong(u, "talisman:splitter");
            item(4, ItemBuilder.of(Material.PRISMARINE_CRYSTALS).glow(true).name("<light_purple>Deine Splitter:</light_purple> <white>" + have)
                    .lore("<gray>Splitter bekommst du in der Gruft,", "<gray>von Bossen und für neue Bestiarium-Stufen.", "<gray>Aktiv:</gray> <white>" + act.size() + " / " + SLOTS).build());
            int[] slots = {10, 12, 14, 16, 28, 30, 32, 34};
            for (T t : T.values()) {
                int l = (int) store.getLong(u, t.key());
                boolean on = act.contains(t.name());
                List<String> lore = new ArrayList<>(List.of("<gray>" + t.desc, "<gray>Stufe:</gray> <white>" + l + " / " + MAX));
                if (l > 0) lore.add(on ? "<green>✔ Aktiv" : "<gray>Nicht aktiv");
                lore.add("");
                if (l > 0) lore.add(on ? "<yellow>Linksklick</yellow> <dark_gray>»</dark_gray> <white>Ablegen" : "<yellow>Linksklick</yellow> <dark_gray>»</dark_gray> <white>Anlegen");
                if (l < MAX) {
                    lore.add(l == 0 ? "<yellow>Rechtsklick</yellow> <dark_gray>»</dark_gray> <white>Herstellen" : "<yellow>Rechtsklick</yellow> <dark_gray>»</dark_gray> <white>Verbessern");
                    lore.add("<gray>Splitter:</gray> <light_purple>" + splitter(l + 1) + "</light_purple> <gray>·</gray> <gold>" + String.format("%,d", coins(l + 1)) + " ⛁");
                }
                button(slots[t.ordinal()], ItemBuilder.of(l == 0 ? Material.GRAY_DYE : t.icon).glow(on).name((l == 0 ? "<gray>" : "<light_purple>") + t.label).lore(lore).build(), e -> {
                    if (!store.loaded(u)) return;
                    if (e.isRightClick()) upgrade(t, l);
                    else if (l > 0) {
                        List<String> a = active(u);
                        if (!a.remove(t.name())) {
                            if (a.size() >= SLOTS) { viewer.sendMessage(Text.prefixed("<error>Du kannst höchstens drei Talismane gleichzeitig tragen.")); return; }
                            a.add(t.name());
                        }
                        store.set(u, "talisman:aktiv", String.join(",", a));
                        apply(viewer);
                    }
                    refresh();
                });
            }
            closeButton(40);
            fill();
        }

        private void upgrade(T t, int l) {
            UUID u = viewer.getUniqueId();
            var store = features.store();
            if (l >= MAX || store.getLong(u, t.key()) != l) return;
            if (store.getLong(u, "talisman:splitter") < splitter(l + 1)) { viewer.sendMessage(Text.prefixed("<error>Dir fehlen Splitter.")); return; }
            if (!CrafterAPI.economy().map(ec -> ec.withdraw(u, coins(l + 1))).orElse(false)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
            store.add(u, "talisman:splitter", -splitter(l + 1));
            store.set(u, t.key(), String.valueOf(l + 1));
            List<String> a = active(u);
            if (l == 0 && a.size() < SLOTS) { a.add(t.name()); store.set(u, "talisman:aktiv", String.join(",", a)); }
            apply(viewer);
            de.crafterteam.core.gui.Sfx.play(viewer, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "talismane", List.of("talisman", "talismans"), "Talismane: sammeln, verbessern & anlegen", (p, a) -> new View(p).open());
    }
}
