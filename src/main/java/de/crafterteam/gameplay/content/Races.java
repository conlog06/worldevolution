package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 🐎⛵ Pferde- & Bootsrennen mit Wetten. Strecken: Start + Checkpoints (Admin: {@code /rennen erstellen <name> pferd|boot},
 * {@code /rennen checkpoint <name>}). Jeder kann ein Rennen ausrufen ({@code /rennen start <name>}), Zuschauer wetten
 * während der Anmeldung ({@code /rennen wette <spieler> <betrag>}) – der Topf wird unter den richtigen Tipps aufgeteilt.
 */
public final class Races implements Feature, Listener {

    private record Track(String name, boolean boat, String world, List<double[]> points) {}

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<String, Track> tracks = new LinkedHashMap<>();

    private Track current;
    private boolean signup, running;
    private final Set<UUID> racers = new LinkedHashSet<>();
    private final Map<UUID, Integer> progress = new HashMap<>();
    private final Map<UUID, Entity> vehicles = new HashMap<>();
    private final Map<UUID, long[]> bets = new HashMap<>(); // wetter → [ziel-msb, ziel-lsb, betrag]
    private final List<UUID> finished = new ArrayList<>();
    private long startedAt;
    private BukkitTask ticker;

    public Races(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private void load() {
        tracks.clear();
        for (var e : features.store().globalsWithPrefix("race:track:").entrySet()) {
            String[] parts = e.getValue().split("\\|");
            if (parts.length < 3) continue;
            List<double[]> pts = new ArrayList<>();
            for (int i = 2; i < parts.length; i++) {
                String[] c = parts[i].split(";");
                try { pts.add(new double[]{Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2]), c.length > 3 ? Double.parseDouble(c[3]) : 0}); }
                catch (RuntimeException ignored) { }
            }
            String name = e.getKey().substring("race:track:".length());
            tracks.put(name.toLowerCase(Locale.ROOT), new Track(name, parts[0].equals("boot"), parts[1], pts));
        }
    }

    private void save(Track t) {
        StringBuilder sb = new StringBuilder(t.boat() ? "boot" : "pferd").append('|').append(t.world());
        for (double[] p : t.points()) sb.append('|').append(String.format(Locale.ROOT, "%.2f;%.2f;%.2f;%.1f", p[0], p[1], p[2], p[3]));
        features.store().setGlobal("race:track:" + t.name(), sb.toString());
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskLater(plugin, this::load, 20L * 5);
    }

    private Location point(Track t, int i) {
        World w = plugin.getServer().getWorld(t.world());
        double[] p = t.points().get(i);
        return new Location(w, p[0], p[1], p[2], (float) p[3], 0);
    }

    private double radius() {
        return plugin.getConfig().getDouble("minigames.race-checkpoint-radius", 6);
    }

    private void broadcast(String mm) {
        plugin.getServer().broadcast(Text.prefixed(mm));
    }

    /* ── Ablauf ─────────────────────────────────── */

    private void open(Player p, Track t) {
        if (signup || running) { p.sendMessage(Text.prefixed("<error>Es läuft schon ein Rennen.")); return; }
        if (t.points().size() < 2) { p.sendMessage(Text.prefixed("<error>Die Strecke hat noch keine Checkpoints.")); return; }
        current = t;
        signup = true;
        racers.clear();
        bets.clear();
        racers.add(p.getUniqueId());
        int secs = plugin.getConfig().getInt("minigames.race-signup-seconds", 60);
        broadcast("<gold><bold>" + (t.boat() ? "⛵ Bootsrennen" : "🐎 Pferderennen") + "</bold> <white>" + t.name() + " <gray>– Start in " + secs + " s! "
                + "<click:run_command:'/rennen beitreten'><green><bold>[Mitfahren]</bold></green></click> <gray>· Wetten: <yellow>/rennen wette <spieler> <betrag>");
        plugin.getServer().getScheduler().runTaskLater(plugin, this::start, 20L * secs);
    }

    private void start() {
        signup = false;
        racers.removeIf(u -> plugin.getServer().getPlayer(u) == null);
        if (racers.size() < plugin.getConfig().getInt("minigames.race-min-players", 2)) {
            broadcast("<gray>Rennen abgesagt – zu wenige Teilnehmer. Wetten werden erstattet.");
            refundBets();
            current = null;
            return;
        }
        running = true;
        finished.clear();
        progress.clear();
        Track t = current;
        Location s = point(t, 0);
        double yaw = Math.toRadians(s.getYaw());
        int i = 0;
        for (UUID u : racers) {
            Player p = plugin.getServer().getPlayer(u);
            double side = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 2.2;
            Location l = s.clone().add(Math.cos(yaw) * side, 0, Math.sin(yaw) * side);
            i++;
            Entity v;
            if (t.boat()) {
                v = s.getWorld().spawn(l, Boat.class, b -> b.setPersistent(false));
            } else {
                v = s.getWorld().spawn(l, Horse.class, h -> {
                    h.setTamed(true);
                    h.setOwner(p);
                    h.setAdult();
                    h.setPersistent(false);
                    h.setInvulnerable(true);
                    h.getInventory().setSaddle(new ItemStack(Material.SADDLE));
                    var sp = h.getAttribute(Attribute.MOVEMENT_SPEED);
                    if (sp != null) sp.setBaseValue(0.3);
                    var jp = h.getAttribute(Attribute.JUMP_STRENGTH);
                    if (jp != null) jp.setBaseValue(0.75);
                    h.setAI(false);
                });
            }
            vehicles.put(u, v);
            progress.put(u, 0);
            p.teleport(l);
            v.addPassenger(p);
        }
        // Countdown
        for (int c = 3; c >= 1; c--) {
            int n = c;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> racers.forEach(u -> {
                Player p = plugin.getServer().getPlayer(u);
                if (p != null) { p.showTitle(Title.title(Text.mm("<gold><bold>" + n), net.kyori.adventure.text.Component.empty())); p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f); }
            }), 20L * (4 - c));
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            startedAt = System.currentTimeMillis();
            vehicles.values().forEach(v -> { if (v instanceof Horse h) h.setAI(true); });
            racers.forEach(u -> {
                Player p = plugin.getServer().getPlayer(u);
                if (p != null) { p.showTitle(Title.title(Text.mm("<green><bold>LOS!"), net.kyori.adventure.text.Component.empty())); de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.ARENA_HORN); }
            });
            ticker = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
        }, 80L);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> { if (running) end(); }, 20L * plugin.getConfig().getInt("minigames.race-max-seconds", 300));
    }

    private void tick() {
        if (!running) return;
        Track t = current;
        for (UUID u : racers) {
            if (finished.contains(u)) continue;
            Player p = plugin.getServer().getPlayer(u);
            if (p == null) continue;
            int next = progress.getOrDefault(u, 0) + 1;
            Location cp = point(t, next);
            p.spawnParticle(Particle.HAPPY_VILLAGER, cp.clone().add(0, 1.5, 0), 12, 1.5, 1.2, 1.5, 0);
            if (p.getLocation().distanceSquared(cp) < radius() * radius()) {
                progress.put(u, next);
                if (next == t.points().size() - 1) {
                    finished.add(u);
                    long ms = System.currentTimeMillis() - startedAt;
                    broadcast("<gold>🏁 " + finished.size() + ". Platz: <white>" + p.getName() + " <gray>(" + String.format(Locale.ROOT, "%.1f", ms / 1000.0) + " s)");
                    if (finished.size() == 1) {
                        // Sieg: kurze Wartezeit für Platz 2/3, dann Ende
                        plugin.getServer().getScheduler().runTaskLater(plugin, () -> { if (running) end(); }, 20L * 20);
                    }
                    if (finished.size() == racers.size()) end();
                } else {
                    p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.3f);
                    p.sendActionBar(Text.mm("<yellow>Checkpoint " + next + "/" + (t.points().size() - 1)));
                }
            }
        }
    }

    private void end() {
        if (!running) return;
        running = false;
        if (ticker != null) ticker.cancel();
        Track t = current;
        current = null;
        vehicles.values().forEach(v -> { v.eject(); v.remove(); });
        vehicles.clear();
        if (finished.isEmpty()) {
            broadcast("<gray>Rennen beendet – niemand im Ziel. Wetten werden erstattet.");
            refundBets();
            return;
        }
        UUID winner = finished.getFirst();
        long prize = plugin.getConfig().getLong("minigames.race-prize", 2000);
        CrafterAPI.economy().ifPresent(e -> e.deposit(winner, prize));
        features.store().add(winner, "rennen:wins", 1);
        String name = plugin.getServer().getOfflinePlayer(winner).getName();
        broadcast("<gold><bold>🏆 " + name + " gewinnt das " + (t.boat() ? "Bootsrennen" : "Pferderennen") + " " + t.name() + "!</bold> <gray>(+" + prize + " Coins)");
        payBets(winner);
    }

    private void refundBets() {
        bets.forEach((u, b) -> CrafterAPI.economy().ifPresent(e -> e.deposit(u, b[2])));
        bets.clear();
    }

    private void payBets(UUID winner) {
        long pool = bets.values().stream().mapToLong(b -> b[2]).sum();
        long onWinner = bets.values().stream().filter(b -> new UUID(b[0], b[1]).equals(winner)).mapToLong(b -> b[2]).sum();
        if (pool == 0) return;
        if (onWinner == 0) {
            broadcast("<gray>Niemand hat auf den Sieger gewettet – alle Einsätze werden erstattet.");
            refundBets();
            return;
        }
        double payout = pool * 0.95;
        bets.forEach((u, b) -> {
            if (!new UUID(b[0], b[1]).equals(winner)) return;
            long win = Math.round(payout * b[2] / onWinner);
            CrafterAPI.economy().ifPresent(e -> e.deposit(u, win));
            Player p = plugin.getServer().getPlayer(u);
            if (p != null) p.sendMessage(Text.prefixed("<gold>💰 Deine Wette ging auf: <white>+" + win + " Coins"));
        });
        bets.clear();
    }

    @EventHandler
    public void onDismount(EntityDismountEvent e) {
        if (running && e.getEntity() instanceof Player p && racers.contains(p.getUniqueId()) && vehicles.get(p.getUniqueId()) == e.getDismounted()) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (running && e.getEntity() instanceof Player p && racers.contains(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Entity v = vehicles.remove(e.getPlayer().getUniqueId());
        if (v != null) v.remove();
        racers.remove(e.getPlayer().getUniqueId());
    }

    public void disable() {
        vehicles.values().forEach(Entity::remove);
        refundBets();
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "rennen", List.of("race", "pferderennen", "bootsrennen"), "Pferde- & Bootsrennen mit Wetten", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            boolean admin = p.hasPermission("crafterteam.minigames.admin");
            String name = a.length > 1 ? a[1] : null;
            Track t = name == null ? null : tracks.get(name.toLowerCase(Locale.ROOT));
            Location l = p.getLocation();
            switch (sub) {
                case "erstellen", "create" -> {
                    if (!admin || name == null || a.length < 3) { p.sendMessage(Text.prefixed("<gray>/rennen erstellen <name> pferd|boot <dark_gray>(Start = deine Position & Blickrichtung)")); return; }
                    Track nt = new Track(name, a[2].toLowerCase(Locale.ROOT).startsWith("b"), p.getWorld().getName(),
                            new ArrayList<>(List.<double[]>of(new double[]{l.getX(), l.getY(), l.getZ(), l.getYaw()})));
                    tracks.put(name.toLowerCase(Locale.ROOT), nt);
                    save(nt);
                    p.sendMessage(Text.prefixed("<success>Strecke angelegt. Jetzt der Reihe nach <yellow>/rennen checkpoint " + name + " <gray>(der letzte = Ziel)."));
                }
                case "checkpoint", "ziel" -> {
                    if (!admin || t == null) { p.sendMessage(Text.prefixed("<error>Strecke unbekannt.")); return; }
                    t.points().add(new double[]{l.getX(), l.getY(), l.getZ(), l.getYaw()});
                    save(t);
                    p.sendMessage(Text.prefixed("<success>Checkpoint " + (t.points().size() - 1) + " gesetzt."));
                }
                case "loeschen", "löschen" -> {
                    if (!admin || t == null) return;
                    tracks.remove(name.toLowerCase(Locale.ROOT));
                    features.store().setGlobal("race:track:" + t.name(), "");
                    p.sendMessage(Text.prefixed("<gray>Strecke gelöscht."));
                }
                case "start" -> {
                    if (t == null) { p.sendMessage(Text.prefixed("<gray>Strecken: <white>" + String.join(", ", tracks.values().stream().map(Track::name).toList()))); return; }
                    open(p, t);
                }
                case "beitreten", "join" -> {
                    if (!signup) { p.sendMessage(Text.prefixed("<gray>Gerade läuft keine Anmeldung.")); return; }
                    if (bets.containsKey(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Wer wettet, fährt nicht mit.")); return; }
                    if (racers.size() >= plugin.getConfig().getInt("minigames.race-max-players", 8)) { p.sendMessage(Text.prefixed("<error>Startfeld voll.")); return; }
                    if (racers.add(p.getUniqueId())) broadcast("<gray>🏁 <white>" + p.getName() + " <gray>fährt mit (" + racers.size() + ").");
                }
                case "wette", "bet" -> {
                    if (!signup) { p.sendMessage(Text.prefixed("<error>Wetten nur während der Anmeldung.")); return; }
                    if (a.length < 3) { p.sendMessage(Text.prefixed("<gray>/rennen wette <spieler> <betrag>")); return; }
                    if (racers.contains(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Fahrer dürfen nicht wetten.")); return; }
                    Player target = plugin.getServer().getPlayerExact(a[1]);
                    if (target == null || !racers.contains(target.getUniqueId())) { p.sendMessage(Text.prefixed("<error>" + a[1] + " fährt nicht mit.")); return; }
                    long amount;
                    try { amount = Long.parseLong(a[2]); } catch (NumberFormatException ex) { return; }
                    long max = plugin.getConfig().getLong("minigames.race-max-bet", 50000);
                    if (amount < 1 || amount > max) { p.sendMessage(Text.prefixed("<error>Einsatz 1–" + max)); return; }
                    if (bets.containsKey(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Du hast schon gewettet.")); return; }
                    var eco = CrafterAPI.economy().orElse(null);
                    if (eco == null || !eco.has(p.getUniqueId(), amount)) { p.sendMessage(Text.prefixed("<error>Nicht genug Coins.")); return; }
                    eco.withdraw(p.getUniqueId(), amount);
                    UUID tu = target.getUniqueId();
                    bets.put(p.getUniqueId(), new long[]{tu.getMostSignificantBits(), tu.getLeastSignificantBits(), amount});
                    long pool = bets.values().stream().mapToLong(b -> b[2]).sum();
                    p.sendMessage(Text.prefixed("<success>Wette: " + amount + " Coins auf " + target.getName() + ". <gray>Topf: " + pool));
                }
                default -> {
                    p.sendMessage(Text.mm("<gold><bold>🐎 Rennen</bold> <gray>– Strecken: <white>" + (tracks.isEmpty() ? "keine" : String.join(", ", tracks.values().stream()
                            .map(x -> x.name() + (x.boat() ? " ⛵" : " 🐎")).toList()))));
                    p.sendMessage(Text.mm("<yellow>/rennen start <strecke> <gray>· <yellow>beitreten <gray>· <yellow>wette <spieler> <betrag>"));
                }
            }
        });
    }
}
