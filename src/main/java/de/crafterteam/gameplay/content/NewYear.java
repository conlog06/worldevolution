package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 🎆 Silvester: Erinnerungen ab 23 Uhr, Countdown in den letzten 10 Sekunden, um Mitternacht großes Feuerwerk über dem Palast,
 * Raketen bei jedem Spieler und eine Neujahrs-Belohnung (einmal pro Jahr). Test: {@code /silvester test}.
 */
public final class NewYear implements Feature {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private final GameplayPlugin plugin;
    private final Features features;

    public NewYear(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    private static final int[] MARKS = {120, 60, 30, 10, 5};

    /** Merkt sich, was schon lief. Arbeitet mit „ist fällig“ statt „genau jetzt“ – ein Ruckler kann nichts mehr verschlucken. */
    static final class Clock {
        private int mark = Integer.MAX_VALUE;
        private boolean started;

        /** @return Minuten für eine Erinnerung, 0 = Countdown starten, -1 = nichts */
        int next(long secondsLeft) {
            if (secondsLeft > MARKS[0] * 60L) { mark = Integer.MAX_VALUE; started = false; return -1; }
            if (secondsLeft <= 10) {
                if (started) return -1;
                started = true;
                return 0;
            }
            for (int m : MARKS) if (m < mark && secondsLeft <= m * 60L && secondsLeft > m * 60L - 45) { mark = m; return m; }
            return -1;
        }
    }

    private final Clock clock = new Clock();

    private void tick() {
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(ZONE);
        if (now.getMonthValue() != 12 || now.getDayOfMonth() != 31) return;
        int year = now.getYear() + 1;
        long left = Duration.between(now, java.time.ZonedDateTime.of(year, 1, 1, 0, 0, 0, 0, ZONE)).toSeconds();
        int due = clock.next(left);
        if (due > 0) plugin.getServer().broadcast(Text.prefixed("<gold>🎆 Noch <white>" + due + " Minuten <gold>bis Neujahr! "
                + "Um Mitternacht gibt's ein Feuerwerk über dem Palast und eine Belohnung für alle Online-Spieler."));
        else if (due == 0) countdown(year, (int) Math.max(1, left));
    }

    /** Selbsttest: der ganze Abend mit unregelmäßigen Ticks (auch mit 3-Sekunden-Rucklern) */
    static boolean selfTest() {
        java.util.Random r = new java.util.Random(1);
        for (int run = 0; run < 200; run++) {
            Clock c = new Clock();
            int marks = 0, starts = 0;
            for (double left = 8000; left > 0; left -= r.nextInt(50) == 0 ? 3 : 1 + r.nextDouble() * 0.1) {
                int d = c.next((long) left);
                if (d > 0) marks++;
                if (d == 0) starts++;
            }
            if (marks != MARKS.length || starts != 1) return false;
        }
        return true;
    }

    private void countdown(int year, int from) {
        for (int i = from; i >= 1; i--) {
            int n = i;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                for (Player p : plugin.getServer().getOnlinePlayers()) {
                    p.showTitle(Title.title(Text.mm("<gold><bold>" + n), Text.mm("<gray>bis " + year),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(100))));
                    p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1f, n <= 3 ? 2f : 1.2f);
                }
            }, (from - i) * 20L);
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> midnight(year), from * 20L);
    }

    private void midnight(int year) {
        long reward = plugin.getConfig().getLong("new-year.reward", 2027);
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            p.showTitle(Title.title(Text.mm("<gradient:#ffd700:#ff4fd8><bold>FROHES NEUES " + year + "!"), Text.mm("<gray>Das CrafterTeam wünscht dir alles Gute 🎆")));
            de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.EVENT_FANFARE);
            String key = "silvester:" + year;
            if (features.store().loaded(p.getUniqueId()) && !"1".equals(features.store().get(p.getUniqueId(), key, "0"))) {
                features.store().set(p.getUniqueId(), key, "1");
                features.store().add(p.getUniqueId(), "silvester:anzahl", 1);
                CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), reward));
                p.sendMessage(Text.prefixed("<gold>🎁 Neujahrs-Belohnung: <white>+" + reward + " Coins"));
            }
            // Raketen um jeden Spieler
            CityTreasury.show(p.getLocation().add(0, 25, 0), 8, plugin);
        }
        Hub hub = features.get(Hub.class);
        if (hub != null && hub.active()) CityTreasury.show(new Location(hub.world(), 0.5, 100, -720.5), 150, plugin);
        plugin.getServer().broadcast(Text.prefixed("<gradient:#ffd700:#ff4fd8><bold>🎆 Frohes neues Jahr " + year + "!"));
        Discord.post(features, "turnier", "🎆 Frohes neues Jahr " + year + "!", "Das CrafterTeam wünscht allen ein frohes neues Jahr!", 0xFFD700);
    }

    @Override
    public void commands(Commands r) {
        Cmd.register(r, "silvester", List.of("neujahr"), "Silvester-Countdown testen (Admin)", "crafterteam.events.admin", (s, a) -> {
            if (a.length > 0 && a[0].equalsIgnoreCase("test")) {
                s.sendMessage(Text.prefixed("<gray>Countdown startet (Test, ohne Belohnung) …"));
                int year = LocalDateTime.now(ZONE).getYear() + 1;
                for (int i = 10; i >= 1; i--) {
                    int n = i;
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> plugin.getServer().getOnlinePlayers().forEach(p ->
                            p.showTitle(Title.title(Text.mm("<gold><bold>" + n), Text.mm("<gray>Test")))), (10 - i) * 20L);
                }
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    Hub hub = features.get(Hub.class);
                    if (hub != null && hub.active()) CityTreasury.show(new Location(hub.world(), 0.5, 100, -720.5), 60, plugin);
                    plugin.getServer().getOnlinePlayers().forEach(p -> p.showTitle(Title.title(Text.mm("<gold><bold>FROHES NEUES " + year + "!"), Text.mm("<gray>(Test)"))));
                }, 200L);
            } else s.sendMessage(Text.prefixed("<gray>Silvester läuft automatisch am 31.12. – <yellow>/silvester test"));
        });
    }
}
