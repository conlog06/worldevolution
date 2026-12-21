package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.npc.ModelNpcs;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 🐎 Kutschenstationen: Schnellreise zwischen den Stadtvierteln. An jeder Station steht ein Kutscher (3D-NPC);
 * {@code /reise} funktioniert nur in der Nähe einer Station und kostet ein paar Coins.
 */
public final class FastTravel implements Feature, Listener {

    record Station(String name, Material icon, double x, double z, float yaw) {}

    private static final List<Station> TEMPEST = List.of(
            new Station("Palast-Vorplatz", Material.GOLD_BLOCK, 6.5, -690.5, 180),
            new Station("Marktplatz", Material.BARREL, 6.5, 22.5, 180),
            new Station("Kolosseum", Material.NETHERITE_SWORD, 254.5, 24.5, 0),
            new Station("Felder", Material.WHEAT, 606.5, 252.5, 0),
            new Station("Palastgarten", Material.FLOWERING_AZALEA, 6.5, -995.5, 180),
            new Station("Westtor", Material.OAK_FENCE_GATE, -940.5, 4.5, -90),
            new Station("Osttor", Material.SPRUCE_FENCE_GATE, 1094.5, 4.5, 90),
            new Station("Südtor", Material.BIRCH_FENCE_GATE, 6.5, 990.5, 180),
            new Station("Nordallee", Material.STONE_BRICKS, -246.5, -480.5, 0),
            new Station("Ostfelder", Material.HAY_BLOCK, 990.5, 500.5, 0));

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey key;
    private final List<Station> stations = new ArrayList<>();

    public FastTravel(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.key = new NamespacedKey(plugin, "travel");
    }

    private World world() {
        Hub hub = features.get(Hub.class);
        return hub != null && hub.active() ? hub.world() : null;
    }

    private Location loc(World w, Station s) {
        int y = w.getHighestBlockYAt((int) Math.floor(s.x()), (int) Math.floor(s.z())) + 1;
        Location l = new Location(w, s.x(), y, s.z(), s.yaw(), 0);
        return l;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskLater(plugin, this::setup, 20L * 10);
    }

    private void setup() {
        World w = world();
        if (w == null) return;
        stations.clear();
        for (String line : plugin.getConfig().getStringList("travel.stations")) {
            String[] p = line.split(";");
            try {
                Material m = Material.matchMaterial(p[1]);
                stations.add(new Station(p[0], m == null ? Material.SADDLE : m, Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                        p.length > 4 ? Float.parseFloat(p[4]) : 0));
            } catch (RuntimeException ignored) { }
        }
        if (stations.isEmpty() && w.getName().toLowerCase(Locale.ROOT).contains("tempest")) stations.addAll(TEMPEST);
        for (int i = 0; i < stations.size(); i++) {
            Station s = stations.get(i);
            Location l = loc(w, s);
            ModelNpcs.register("travel:" + i, l, "npc_kutscher", "<gold><bold>🐎 Kutschenstation</bold>\n<white>" + s.name() + "\n<yellow>» Rechtsklick «",
                    hit -> hit.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1));
        }
    }

    public void disable() {
        ModelNpcs.unregisterPrefix("travel:");
    }

    private Station nearest(Player p, double max) {
        World w = world();
        if (w == null || !p.getWorld().equals(w)) return null;
        Station best = null;
        double bd = max * max;
        for (Station s : stations) {
            double d = Math.pow(p.getX() - s.x(), 2) + Math.pow(p.getZ() - s.z(), 2);
            if (d < bd) { bd = d; best = s; }
        }
        return best;
    }

    /** Alle Stationen als [Name, x, z] (für den fahrenden Händler) */
    public List<String[]> stationList() {
        List<String[]> l = new ArrayList<>();
        for (Station s : stations) l.add(new String[]{s.name(), Double.toString(s.x()), Double.toString(s.z())});
        return l;
    }

    /** Name der nächsten Station (für Hinweise) */
    public String nearestName(double x, double z) {
        Station best = null;
        double bd = Double.MAX_VALUE;
        for (Station s : stations) {
            double d = Math.hypot(x - s.x(), z - s.z());
            if (d < bd) { bd = d; best = s; }
        }
        return best == null ? "einer Kutschenstation" : "der Kutschenstation " + best.name();
    }

    private long price(Station from, Station to) {
        double dist = Math.hypot(from.x() - to.x(), from.z() - to.z());
        return Math.max(plugin.getConfig().getLong("travel.min-price", 10), Math.round(dist * plugin.getConfig().getDouble("travel.price-per-block", 0.05)));
    }

    private void open(Player p) {
        Station here = nearest(p, plugin.getConfig().getDouble("travel.station-radius", 12));
        if (here == null && !p.hasPermission("crafterteam.travel.anywhere")) {
            Station n = nearest(p, 100000);
            p.sendMessage(Text.prefixed("<gray>Geh zu einer <gold>Kutschenstation</gold>" + (n == null ? "." : " – die nächste ist <white>" + n.name()
                    + " <gray>(" + Math.round(Math.hypot(p.getX() - n.x(), p.getZ() - n.z())) + " m)")));
            return;
        }
        new TravelMenu(p, here).open();
    }

    private void travel(Player p, Station from, Station to) {
        long cost = from == null ? 0 : price(from, to);
        var eco = CrafterAPI.economy().orElse(null);
        if (cost > 0 && (eco == null || !eco.has(p.getUniqueId(), cost))) { p.sendMessage(Text.prefixed("<error>Nicht genug Coins (" + cost + ").")); return; }
        if (cost > 0) eco.withdraw(p.getUniqueId(), cost);
        p.closeInventory();
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 0, false, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 4, false, false, false));
        p.showTitle(Title.title(Text.mm("<gold>🐎"), Text.mm("<gray>Kutschfahrt nach <white>" + to.name() + " <gray>…"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(2200), Duration.ofMillis(500))));
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_HORSE_GALLOP, 1f, 1f);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_HORSE_GALLOP, 1f, 0.9f), 20L);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            World w = world();
            if (w == null) return;
            Location l = loc(w, to);
            l.add(0, 0, to.yaw() == 180 ? 3 : -3);
            l.setY(w.getHighestBlockYAt(l.getBlockX(), l.getBlockZ()) + 1);
            p.teleportAsync(l);
            p.playSound(l, org.bukkit.Sound.ENTITY_HORSE_AMBIENT, 1f, 1f);
            features.store().add(p.getUniqueId(), "reise:fahrten", 1);
        }, 50L);
    }

    @EventHandler
    public void onClick(PlayerInteractEntityEvent e) {
        if (!e.getRightClicked().getPersistentDataContainer().has(key)) return;
        e.setCancelled(true);
        open(e.getPlayer());
    }

    private final class TravelMenu extends Menu {
        private final Station from;

        TravelMenu(Player viewer, Station from) {
            super(viewer, "<gold><bold>🐎 Kutschfahrt", 5);
            this.from = from;
        }

        @Override
        protected void build() {
            border();
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
            int k = 0;
            for (Station s : stations) {
                if (k >= slots.length) break;
                boolean here = s.equals(from);
                long cost = from == null ? 0 : price(from, s);
                if (here) {
                    item(slots[k++], ItemBuilder.of(s.icon()).name("<green>" + s.name()).lore("<gray>Du bist hier.").glow(true).build());
                    continue;
                }
                double dist = from == null ? 0 : Math.hypot(from.x() - s.x(), from.z() - s.z());
                button(slots[k++], ItemBuilder.of(s.icon()).name("<gold>" + s.name())
                        .lore("<gray>Entfernung: <white>" + Math.round(dist) + " m", "<gray>Fahrpreis: <gold>" + cost + " Coins", "", "<primary>▶ Einsteigen").build(),
                        e -> travel(viewer, from, s));
            }
            closeButton(40);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "reise", List.of("kutsche", "travel", "schnellreise"), "Kutschfahrt zu einer anderen Station", (p, a) -> open(p));
    }
}
