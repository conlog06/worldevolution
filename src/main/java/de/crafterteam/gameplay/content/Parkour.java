package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🏃 Dach-Parkour: Strecken mit Start, Checkpoints & Ziel (Admin baut sie mit {@code /parkour erstellen|checkpoint|ziel}).
 * Spieler starten einfach durch Betreten des Startpunkts. Bestzeiten pro Spieler + Strecken-Rekord.
 */
public final class Parkour implements Feature, Listener {

    private record Course(String name, String world, List<double[]> points) {
        Location at(World w, int i) {
            double[] p = points.get(i);
            return new Location(w, p[0], p[1], p[2]);
        }
    }

    private static final class Run {
        final Course course;
        final long start = System.currentTimeMillis();
        int reached;

        Run(Course c) { course = c; }
    }

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<String, Course> courses = new ConcurrentHashMap<>();
    private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

    public Parkour(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private void load() {
        courses.clear();
        for (var e : features.store().globalsWithPrefix("parkour:course:").entrySet()) {
            String name = e.getKey().substring("parkour:course:".length());
            String[] parts = e.getValue().split("\\|");
            if (parts.length < 2) continue;
            List<double[]> pts = new ArrayList<>();
            for (int i = 1; i < parts.length; i++) {
                String[] c = parts[i].split(";");
                try { pts.add(new double[]{Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2])}); } catch (RuntimeException ignored) { }
            }
            if (!pts.isEmpty()) courses.put(name.toLowerCase(Locale.ROOT), new Course(name, parts[0], pts));
        }
    }

    private void save(Course c) {
        StringBuilder sb = new StringBuilder(c.world());
        for (double[] p : c.points()) sb.append('|').append(String.format(Locale.ROOT, "%.2f;%.2f;%.2f", p[0], p[1], p[2]));
        features.store().setGlobal("parkour:course:" + c.name(), sb.toString());
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskLater(plugin, this::load, 20L * 5);
        // Markierungen: Start grün, Checkpoints gelb, Ziel rot – nur für Spieler in der Nähe
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Course c : courses.values()) {
                World w = plugin.getServer().getWorld(c.world());
                if (w == null || w.getPlayers().isEmpty()) continue;
                for (int i = 0; i < c.points().size(); i++) {
                    Location l = c.at(w, i).add(0, 0.2, 0);
                    if (!w.isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) continue;
                    org.bukkit.Color col = i == 0 ? org.bukkit.Color.LIME : i == c.points().size() - 1 ? org.bukkit.Color.RED : org.bukkit.Color.YELLOW;
                    w.spawnParticle(Particle.DUST, l, 6, 0.35, 0.05, 0.35, 0, new Particle.DustOptions(col, 1.4f));
                }
            }
            for (var e : runs.entrySet()) {
                Player p = plugin.getServer().getPlayer(e.getKey());
                if (p != null) p.sendActionBar(Text.mm("<gold>🏃 " + e.getValue().course.name() + " <gray>· <white>" + time(System.currentTimeMillis() - e.getValue().start)
                        + " <gray>· Checkpoint " + e.getValue().reached + "/" + (e.getValue().course.points().size() - 1)));
            }
        }, 20L, 10L);
    }

    private static String time(long ms) {
        return String.format(Locale.ROOT, "%d:%02d.%02d", ms / 60000, (ms / 1000) % 60, (ms / 10) % 100);
    }

    private static boolean near(Location p, Location t) {
        return p.getWorld().equals(t.getWorld()) && Math.abs(p.getX() - t.getX()) < 1.1 && Math.abs(p.getZ() - t.getZ()) < 1.1 && Math.abs(p.getY() - t.getY()) < 1.6;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getBlockX() == e.getTo().getBlockX() && e.getFrom().getBlockY() == e.getTo().getBlockY()
                && e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;
        Player p = e.getPlayer();
        Location to = e.getTo();
        Run run = runs.get(p.getUniqueId());
        if (run != null) {
            World w = to.getWorld();
            if (p.isFlying() || p.isInsideVehicle()) { stop(p, "<red>Parkour abgebrochen (Fliegen/Reiten)."); return; }
            int next = run.reached + 1;
            Location last = run.course.at(w, run.reached);
            if (next < run.course.points().size() && near(to, run.course.at(w, next))) {
                run.reached = next;
                if (next == run.course.points().size() - 1) finish(p, run);
                else {
                    p.playSound(to, org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.4f);
                    p.sendActionBar(Text.mm("<yellow>✔ Checkpoint " + next));
                }
                return;
            }
            if (to.getY() < last.getY() - plugin.getConfig().getDouble("minigames.parkour-fall", 6)) {
                Location back = last.clone().add(0, 0.1, 0);
                back.setYaw(p.getLocation().getYaw());
                p.teleport(back, PlayerTeleportEvent.TeleportCause.PLUGIN);
                p.playSound(back, org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
            }
            return;
        }
        for (Course c : courses.values()) {
            if (!c.world().equals(to.getWorld().getName())) continue;
            if (near(to, c.at(to.getWorld(), 0))) {
                if (c.points().size() < 2) return;
                runs.put(p.getUniqueId(), new Run(c));
                p.sendMessage(Text.prefixed("<green>🏃 Parkour <white>" + c.name() + " <green>gestartet! <gray>(/parkour abbrechen)"));
                p.playSound(to, org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.6f);
                return;
            }
        }
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN) return;
        if (runs.containsKey(e.getPlayer().getUniqueId())) stop(e.getPlayer(), "<gray>Parkour abgebrochen.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        runs.remove(e.getPlayer().getUniqueId());
    }

    private void stop(Player p, String msg) {
        if (runs.remove(p.getUniqueId()) != null) p.sendMessage(Text.prefixed(msg));
    }

    private void finish(Player p, Run run) {
        runs.remove(p.getUniqueId());
        long ms = System.currentTimeMillis() - run.start;
        var store = features.store();
        String key = "parkour:best:" + run.course.name().toLowerCase(Locale.ROOT);
        long best = store.getLong(p.getUniqueId(), key);
        boolean first = best == 0;
        if (first || ms < best) store.set(p.getUniqueId(), key, Long.toString(ms));
        store.add(p.getUniqueId(), "parkour:finishes", 1);
        String recKey = "parkour:rec:" + run.course.name().toLowerCase(Locale.ROOT);
        String[] rec = store.global(recKey, "").split(";");
        boolean record = rec.length < 2 || ms < Long.parseLong(rec[0]);
        if (record) store.setGlobal(recKey, ms + ";" + p.getName());
        long reward = first ? plugin.getConfig().getLong("minigames.parkour-first-reward", 1000) : plugin.getConfig().getLong("minigames.parkour-reward", 100);
        CrafterAPI.economy().ifPresent(eco -> eco.deposit(p.getUniqueId(), reward));
        de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
        p.sendMessage(Text.prefixed("<gold>🏁 Ziel! <white>" + time(ms) + (first || ms < best ? " <green>(neue Bestzeit!)" : " <gray>(Bestzeit " + time(best) + ")")
                + " <gold>+" + reward + " Coins"));
        if (record) {
            plugin.getServer().broadcast(Text.prefixed("<gold>🏃 Neuer Parkour-Rekord auf <white>" + run.course.name() + "<gold>: <white>" + p.getName() + " – " + time(ms)));
            Discord.post(features, "rekorde", "🏃 Parkour-Rekord", run.course.name() + ": " + p.getName() + " – " + time(ms), 0x2ECC71);
        }
    }

    private final class CourseMenu extends Menu {
        CourseMenu(Player viewer) {
            super(viewer, "<green><bold>🏃 Parkour", 4);
        }

        @Override
        protected void build() {
            border();
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
            List<Course> list = new ArrayList<>(courses.values());
            if (list.isEmpty()) item(13, ItemBuilder.of(Material.BARRIER).name("<gray>Noch keine Strecken").lore("<gray>Admins bauen sie mit /parkour erstellen").build());
            for (int i = 0; i < list.size() && i < slots.length; i++) {
                Course c = list.get(i);
                String[] rec = features.store().global("parkour:rec:" + c.name().toLowerCase(Locale.ROOT), "").split(";");
                long best = features.store().getLong(viewer.getUniqueId(), "parkour:best:" + c.name().toLowerCase(Locale.ROOT));
                button(slots[i], ItemBuilder.of(Material.FEATHER).name("<green>" + c.name())
                        .lore("<gray>Checkpoints: <white>" + Math.max(0, c.points().size() - 2),
                              "<gray>Rekord: <white>" + (rec.length < 2 ? "–" : time(Long.parseLong(rec[0])) + " (" + rec[1] + ")"),
                              "<gray>Deine Bestzeit: <white>" + (best == 0 ? "–" : time(best)), "", "<primary>▶ Zum Start").build(), e -> {
                    World w = plugin.getServer().getWorld(c.world());
                    if (w == null) return;
                    viewer.closeInventory();
                    Location l = c.at(w, 0).add(0, 0.1, 2);
                    viewer.teleportAsync(l);
                });
            }
            closeButton(31);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "parkour", List.of("pk", "dachparkour"), "Dach-Parkour", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            boolean admin = p.hasPermission("crafterteam.minigames.admin");
            String name = a.length > 1 ? a[1] : null;
            Course c = name == null ? null : courses.get(name.toLowerCase(Locale.ROOT));
            Location l = p.getLocation();
            double[] here = {l.getBlockX() + 0.5, l.getY(), l.getBlockZ() + 0.5};
            switch (sub) {
                case "abbrechen", "stop" -> stop(p, "<gray>Parkour abgebrochen.");
                case "erstellen", "create" -> {
                    if (!admin || name == null) { p.sendMessage(Text.prefixed("<gray>/parkour erstellen <name> <dark_gray>(Startpunkt = deine Position)")); return; }
                    Course nc = new Course(name, p.getWorld().getName(), new ArrayList<>(List.<double[]>of(here)));
                    courses.put(name.toLowerCase(Locale.ROOT), nc);
                    save(nc);
                    p.sendMessage(Text.prefixed("<success>Strecke " + name + " erstellt. Jetzt <yellow>/parkour checkpoint " + name + "</yellow> und <yellow>/parkour ziel " + name));
                }
                case "checkpoint", "ziel", "finish" -> {
                    if (!admin || c == null) { p.sendMessage(Text.prefixed("<error>Strecke unbekannt.")); return; }
                    c.points().add(here);
                    save(c);
                    p.sendMessage(Text.prefixed("<success>Punkt " + (c.points().size() - 1) + " gesetzt. <gray>(Der letzte Punkt ist immer das Ziel.)"));
                }
                case "loeschen", "löschen", "delete" -> {
                    if (!admin || c == null) return;
                    courses.remove(name.toLowerCase(Locale.ROOT));
                    features.store().setGlobal("parkour:course:" + c.name(), "");
                    load();
                    p.sendMessage(Text.prefixed("<gray>Strecke gelöscht."));
                }
                default -> new CourseMenu(p).open();
            }
        });
    }
}
