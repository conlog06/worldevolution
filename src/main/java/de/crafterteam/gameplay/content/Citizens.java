package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.npc.ModelNpcs;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 🚶 Stadtbewohner: 3D-Figuren laufen die Alleen der Spawn-Stadt auf und ab, winken, wenn man ihnen begegnet,
 * und sagen etwas beim Anklicken. Die Position folgt nur der Uhrzeit – sie kosten nichts, solange keiner in der Nähe ist.
 */
public final class Citizens implements Feature, Listener {

    private static final String[] LOOKS = {"npc_default", "npc_start", "npc_shop", "npc_miete", "npc_stadt", "npc_skyblock",
            "npc_citybuild", "npc_pets", "npc_boerse", "npc_bank", "marla", "jorin", "wren", "selma"};
    private static final String[] LINES = {
            "Schönes Wetter heute, nicht?", "Hast du schon den Markt gesehen? Selma hat neue Ware!",
            "Im Kolosseum soll heute Abend gekämpft werden.", "Ich habe gehört, im Aether gibt es schwebende Tempel …",
            "Der Bürgermeister? Ach, der hat genug um die Ohren.", "Die Felder im Südosten tragen dieses Jahr gut.",
            "Hüte dich vor dem Frostkönig, wenn es schneit!", "Am Palast sucht Archivar Eldrin nach Abenteurern.",
            "Ein eigenes Haus in Tempest – das wär's …", "Die Börse? Viel zu riskant für mich.",
            "Mein Pferd ist schneller als deins!", "Grüß dich, Reisender!"};

    private record Route(double x1, double z1, double x2, double z2) {
        double length() { return Math.hypot(x2 - x1, z2 - z1); }
    }

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey key;
    private final List<String> ids = new ArrayList<>();

    public Citizens(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.key = new NamespacedKey(plugin, "citizen");
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskLater(plugin, this::setup, 20L * 8);
    }

    private void setup() {
        Hub hub = features.get(Hub.class);
        if (hub == null || !hub.active() || !plugin.getConfig().getBoolean("citizens.enabled", true)) return;
        World w = hub.world();
        List<Route> routes = new ArrayList<>();
        for (String s : plugin.getConfig().getStringList("citizens.routes")) {
            String[] p = s.split(";");
            try {
                routes.add(new Route(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3])));
            } catch (RuntimeException ignored) { }
        }
        if (routes.isEmpty()) return;
        double y = plugin.getConfig().getDouble("citizens.y", 71);
        double speed = plugin.getConfig().getDouble("citizens.speed", 1.3);
        int perRoute = Math.max(1, plugin.getConfig().getInt("citizens.per-route", 3));
        Random rnd = new Random(42);
        boolean nightMode = plugin.getConfig().getBoolean("daynight.citizens-sleep", true);
        int n = 0;
        for (Route r : routes) {
            for (int i = 0; i < perRoute; i++) {
                double phase = rnd.nextDouble();
                double lane = (rnd.nextBoolean() ? 1 : -1) * (1.5 + rnd.nextDouble() * 2);
                double sp = speed * (0.8 + rnd.nextDouble() * 0.4);
                int idx = n;
                String id = "citizen:" + (n++);
                ids.add(id);
                // nachts gehen 2 von 3 Bewohnern heim
                ModelNpcs.registerWalker(id, LOOKS[rnd.nextInt(LOOKS.length)],
                        () -> nightMode && night(w) && idx % 3 != 0 ? null : position(w, r, phase, lane, sp, y),
                        hit -> hit.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1));
            }
        }
        // 🏮 Nachtwächter: nur nachts, auf den Hauptstraßen
        int watch = Math.min(routes.size(), plugin.getConfig().getInt("daynight.watchmen", 6));
        for (int i = 0; i < watch; i++) {
            Route r = routes.get(i);
            double phase = rnd.nextDouble();
            String id = "watch:" + i;
            ids.add(id);
            watchmen.add(new double[]{i, phase});
            ModelNpcs.registerWalker(id, "npc_waechter", "<gray>🏮 Nachtwächter", () -> night(w) ? position(w, r, phase, 0.5, speed * 0.7, y) : null,
                    hit -> hit.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 2));
        }
        this.routes = routes;
        this.world = w;
        this.y = y;
        this.speed = speed;
        if (watch > 0) plugin.getServer().getScheduler().runTaskTimer(plugin, this::callOut, 20L * 25, 20L * 25);
        plugin.getLogger().info("Stadtbewohner unterwegs: " + n + " (+" + watch + " Nachtwächter)");
    }

    private List<Route> routes = List.of();
    private final List<double[]> watchmen = new ArrayList<>();
    private World world;
    private double y, speed;
    private static final String[] CALLS = {"Hört, ihr Leut', und lasst euch sagen: Die Glock' hat Mitternacht geschlagen!",
            "Bewahrt das Feuer und das Licht, dass Tempest kein Schaden geschicht!", "Alles ruhig in den Gassen von Tempest …",
            "Geht heim, Bürger – die Nacht ist kalt!", "Wer da? Ach, nur ein Reisender. Gute Nacht!"};

    public static boolean night(World w) {
        long t = w.getTime();
        return t >= 13000 && t < 23000;
    }

    private void callOut() {
        if (world == null || !night(world)) return;
        for (double[] wm : watchmen) {
            Location l = position(world, routes.get((int) wm[0]), wm[1], 0.5, speed * 0.7, y);
            String line = CALLS[(int) (Math.random() * CALLS.length)];
            for (Player p : world.getPlayers()) {
                if (p.getLocation().distanceSquared(l) < 14 * 14) p.sendMessage(Text.mm("<dark_gray>[<gold>Nachtwächter<dark_gray>] <yellow><i>" + line));
            }
        }
    }

    /** Hin & her auf der Strecke, abhängig von der Uhrzeit (kein Zustand nötig). */
    private static Location position(World w, Route r, double phase, double lane, double speed, double y) {
        double len = r.length();
        double period = 2 * len / speed;
        double t = ((System.currentTimeMillis() / 1000.0) / period + phase) % 1.0;
        boolean back = t > 0.5;
        double f = back ? 2 - 2 * t : 2 * t;
        double dx = (r.x2() - r.x1()) / len, dz = (r.z2() - r.z1()) / len;
        double dir = back ? -1 : 1;
        // rechts gehen (je Richtung andere Straßenseite)
        double ox = -dz * lane * dir, oz = dx * lane * dir;
        Location l = new Location(w, r.x1() + (r.x2() - r.x1()) * f + ox, y, r.z1() + (r.z2() - r.z1()) * f + oz);
        l.setYaw((float) Math.toDegrees(Math.atan2(-dx * dir, dz * dir)));
        return l;
    }

    @EventHandler
    public void onClick(PlayerInteractEntityEvent e) {
        if (!e.getRightClicked().getPersistentDataContainer().has(key)) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Byte kind = e.getRightClicked().getPersistentDataContainer().get(key, PersistentDataType.BYTE);
        if (kind != null && kind == 2) p.sendMessage(Text.mm("<dark_gray>[<gold>Nachtwächter<dark_gray>] <yellow>" + CALLS[(int) (Math.random() * CALLS.length)]));
        else p.sendMessage(Text.mm("<dark_gray>[<gray>Bürger<dark_gray>] <white>" + LINES[(int) (Math.random() * LINES.length)]));
    }

    public void disable() {
        ids.forEach(ModelNpcs::unregister);
        ids.clear();
    }
}
