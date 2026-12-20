package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 🎪 Stadt-Events in TempestCity (Wochenplan, Zeitzone Europe/Berlin):
 * <ul>
 *   <li><b>Markttag</b> – Spieler-Shops: Verkäufer bekommen einen Bonus obendrauf</li>
 *   <li><b>Erntefest</b> – Stadt-Aufträge zahlen mehr</li>
 *   <li><b>Turnier-Abend</b> – K.-o.-Turnier im Kolosseum ({@code /turnier})</li>
 * </ul>
 */
public final class CityEvents implements Feature {

    public enum Kind { MARKTTAG, ERNTEFEST }

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private final GameplayPlugin plugin;
    private final Features features;

    // Turnier-Zustand
    private boolean signup, running;
    private final Set<UUID> entrants = new LinkedHashSet<>();
    private List<UUID> round = new ArrayList<>();
    private final List<UUID> next = new ArrayList<>();
    private int roundNo;
    private UUID runnerUp;
    private String lastAutoStart = "";

    public CityEvents(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    /* ── Wochenplan ───────────────────────────────── */

    private List<DayOfWeek> days(String path, String def) {
        String raw = plugin.getConfig().getString(path);
        if (raw == null) raw = def;
        List<DayOfWeek> out = new ArrayList<>();
        for (String s : raw.split(",")) {
            try { out.add(DayOfWeek.valueOf(s.trim().toUpperCase(Locale.ROOT))); } catch (RuntimeException ignored) { }
        }
        return out;
    }

    public boolean active(Kind k) {
        DayOfWeek d = LocalDateTime.now(ZONE).getDayOfWeek();
        return switch (k) {
            case MARKTTAG -> days("city-events.markttag.days", "SATURDAY,SUNDAY").contains(d);
            case ERNTEFEST -> days("city-events.erntefest.days", "WEDNESDAY").contains(d);
        };
    }

    /** Bonus-Faktor für Spieler-Shop-Verkäufer am Markttag (z. B. 0.10) */
    public double marketBonus() {
        return active(Kind.MARKTTAG) ? plugin.getConfig().getDouble("city-events.markttag.seller-bonus", 0.10) : 0;
    }

    /** Multiplikator für Stadt-Aufträge am Erntefest */
    public double orderMultiplier() {
        return active(Kind.ERNTEFEST) ? plugin.getConfig().getDouble("city-events.erntefest.order-multiplier", 1.5) : 1;
    }

    private String dayNames(List<DayOfWeek> d) {
        return String.join(", ", d.stream().map(x -> x.getDisplayName(TextStyle.FULL, Locale.GERMAN)).toList());
    }

    @Override
    public void enable() {
        // Turnier-Abend automatisch starten
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            LocalDateTime now = LocalDateTime.now(ZONE);
            String at = plugin.getConfig().getString("city-events.turnier.time");
            if (at == null) at = "20:00";
            List<DayOfWeek> d = days("city-events.turnier.days", "FRIDAY");
            String stamp = now.toLocalDate().toString();
            if (d.contains(now.getDayOfWeek()) && now.toLocalTime().toString().startsWith(at) && !stamp.equals(lastAutoStart)) {
                lastAutoStart = stamp;
                if (!signup && !running) openSignup();
            }
        }, 20L * 30, 20L * 30);
        // Ankündigung beim Tageswechsel für Markttag/Erntefest
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::announceIfNew, 20L * 60, 20L * 60 * 5);
    }

    private void announceIfNew() {
        String today = LocalDateTime.now(ZONE).toLocalDate().toString();
        var store = features.store();
        if (today.equals(store.global("cityevents:announced", ""))) return;
        store.setGlobal("cityevents:announced", today);
        if (active(Kind.MARKTTAG)) broadcast("<gold>🏪 Heute ist <bold>Markttag</bold> in Tempest! <gray>Verkäufer in Spieler-Shops bekommen <white>+"
                + Math.round(marketBonus() * 100) + "% <gray>obendrauf.");
        if (active(Kind.ERNTEFEST)) broadcast("<gold>🌾 Heute ist <bold>Erntefest</bold>! <gray>Stadt-Aufträge zahlen <white>×" + orderMultiplier() + " <gray>– <aqua>/auftraege");
    }

    private void broadcast(String mm) {
        plugin.getServer().broadcast(Text.prefixed(mm));
    }

    /* ── Turnier ──────────────────────────────────── */

    private void openSignup() {
        Arena arena = features.get(Arena.class);
        if (arena == null) return;
        signup = true;
        entrants.clear();
        int secs = plugin.getConfig().getInt("city-events.turnier.signup-seconds", 180);
        broadcast("<gold><bold>⚔ TURNIER-ABEND!</bold> <gray>Anmeldung für das K.-o.-Turnier im Kolosseum ist offen ("
                + secs / 60 + " Min). <click:run_command:'/turnier beitreten'><green><bold>[Mitmachen]</bold></green></click>");
        for (Player p : plugin.getServer().getOnlinePlayers())
            p.playSound(Sound.sound(Key.key("minecraft", "event.raid.horn"), Sound.Source.MASTER, 0.5f, 1.2f));
        plugin.getServer().getScheduler().runTaskLater(plugin, this::startBracket, 20L * secs);
    }

    private void startBracket() {
        signup = false;
        entrants.removeIf(u -> plugin.getServer().getPlayer(u) == null);
        if (entrants.size() < 2) {
            broadcast("<gray>⚔ Turnier abgesagt – zu wenige Teilnehmer.");
            entrants.clear();
            return;
        }
        running = true;
        roundNo = 0;
        round = new ArrayList<>(entrants);
        Collections.shuffle(round);
        next.clear();
        nextRound();
    }

    private void nextRound() {
        round.removeIf(u -> plugin.getServer().getPlayer(u) == null);
        if (round.size() + next.size() <= 1 && round.size() <= 1) {
            List<UUID> all = new ArrayList<>(next);
            all.addAll(round);
            finish(all.isEmpty() ? null : all.getFirst());
            return;
        }
        roundNo++;
        broadcast("<gold>⚔ Turnier – Runde " + roundNo + " <gray>(" + round.size() + " Kämpfer)");
        playNext();
    }

    private void playNext() {
        round.removeIf(u -> plugin.getServer().getPlayer(u) == null);
        if (round.size() <= 1) {
            if (round.size() == 1) {
                Player bye = plugin.getServer().getPlayer(round.getFirst());
                if (bye != null) bye.sendMessage(Text.prefixed("<gray>Freilos – du bist eine Runde weiter."));
                next.add(round.getFirst());
            }
            round = new ArrayList<>(next);
            next.clear();
            if (round.size() <= 1) { finish(round.isEmpty() ? null : round.getFirst()); return; }
            nextRound();
            return;
        }
        Player a = plugin.getServer().getPlayer(round.removeFirst());
        Player b = plugin.getServer().getPlayer(round.removeFirst());
        Arena arena = features.get(Arena.class);
        if (arena == null || a == null || b == null) { if (a != null) next.add(a.getUniqueId()); if (b != null) next.add(b.getUniqueId()); playNext(); return; }
        if (!arena.idle()) {
            // Kolosseum belegt → gleich nochmal
            round.addFirst(b.getUniqueId());
            round.addFirst(a.getUniqueId());
            plugin.getServer().getScheduler().runTaskLater(plugin, this::playNext, 20L * 10);
            return;
        }
        arena.startDuel(a, b, (winner, loser) -> {
            if (winner != null) next.add(winner.getUniqueId());
            if (loser != null) runnerUp = loser.getUniqueId();
            plugin.getServer().getScheduler().runTaskLater(plugin, this::playNext, 20L * 5);
        });
    }

    private void finish(UUID champion) {
        running = false;
        entrants.clear();
        if (champion == null) { broadcast("<gray>⚔ Turnier beendet – kein Sieger."); return; }
        long prize = plugin.getConfig().getLong("city-events.turnier.prize", 10000);
        long second = plugin.getConfig().getLong("city-events.turnier.prize-second", 4000);
        CrafterAPI.economy().ifPresent(e -> {
            e.deposit(champion, prize);
            if (runnerUp != null && !runnerUp.equals(champion)) e.deposit(runnerUp, second);
        });
        var store = features.store();
        Player p = plugin.getServer().getPlayer(champion);
        if (p != null) {
            store.add(champion, "turnier:wins", 1);
            p.showTitle(Title.title(Text.mm("<gold><bold>TURNIERSIEGER!"), Text.mm("<gray>+" + String.format("%,d", prize) + " Coins")));
            ClanWars cw = features.get(ClanWars.class);
            if (cw != null) cw.addPoints(p, 200, "Turniersieg");
        } else store.addOffline(champion, "turnier:wins", 1);
        String name = plugin.getServer().getOfflinePlayer(champion).getName();
        store.setGlobal("turnier:last", name == null ? "?" : name);
        broadcast("<gold><bold>🏆 " + name + " gewinnt den Turnier-Abend!</bold> <gray>(+" + String.format("%,d", prize) + " Coins)");
        Discord.post(features, "turnier", "🏆 Turniersieger", name + " hat den Turnier-Abend im Kolosseum gewonnen!", 0xF1C40F);
        runnerUp = null;
    }

    private void status(CommandSender s) {
        s.sendMessage(Text.mm("<gold><bold>🎪 Stadt-Events</bold>"));
        s.sendMessage(Text.mm("<gray>🏪 Markttag: <white>" + dayNames(days("city-events.markttag.days", "SATURDAY,SUNDAY"))
                + (active(Kind.MARKTTAG) ? " <green>(heute!)" : "")));
        s.sendMessage(Text.mm("<gray>🌾 Erntefest: <white>" + dayNames(days("city-events.erntefest.days", "WEDNESDAY"))
                + (active(Kind.ERNTEFEST) ? " <green>(heute!)" : "")));
        String at = plugin.getConfig().getString("city-events.turnier.time");
        s.sendMessage(Text.mm("<gray>⚔ Turnier-Abend: <white>" + dayNames(days("city-events.turnier.days", "FRIDAY")) + " " + (at == null ? "20:00" : at)
                + (signup ? " <green>(Anmeldung offen – /turnier beitreten)" : running ? " <yellow>(läuft)" : "")));
        s.sendMessage(Text.mm("<gray>Letzter Turniersieger: <white>" + features.store().global("turnier:last", "–")));
    }

    @Override
    public void commands(Commands r) {
        Cmd.register(r, "events", List.of("stadtevents", "stadtfest"), "Stadt-Events in Tempest", null, (s, a) -> status(s));
        Cmd.player(r, "turnier", List.of("tournament"), "K.-o.-Turnier im Kolosseum", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "beitreten", "join" -> {
                    if (!signup) { p.sendMessage(Text.prefixed("<gray>Gerade ist keine Turnier-Anmeldung offen. <white>/events")); return; }
                    if (entrants.add(p.getUniqueId())) broadcast("<gold>⚔ <white>" + p.getName() + " <gray>tritt dem Turnier bei (" + entrants.size() + ").");
                }
                case "verlassen", "leave" -> {
                    if (signup && entrants.remove(p.getUniqueId())) p.sendMessage(Text.prefixed("<gray>Abgemeldet."));
                }
                case "start" -> {
                    if (!p.hasPermission("crafterteam.events.admin")) { p.sendMessage(Text.prefixed("<error>Keine Berechtigung.")); return; }
                    if (signup || running) { p.sendMessage(Text.prefixed("<error>Läuft bereits.")); return; }
                    openSignup();
                }
                default -> {
                    status(p);
                    p.sendMessage(Text.mm("<gray>/turnier beitreten · verlassen" + (p.hasPermission("crafterteam.events.admin") ? " · start" : "")));
                }
            }
        });
    }
}
