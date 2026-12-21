package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 📅 Event-Kalender ({@code /kalender}): Admins planen Events vorab ({@code /kalender add 31.12.2026 20:00 Titel}).
 * Erinnerung 1 Std. und 10 Min. vorher (Chat + Discord), Anzeige im Dashboard ({@code /api/events}).
 */
public final class EventPlan implements Feature {

    public record Planned(int id, long at, String title) {}

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final DateTimeFormatter IN = DateTimeFormatter.ofPattern("d.M.yyyy H:mm");
    private static final DateTimeFormatter OUT = DateTimeFormatter.ofPattern("EE dd.MM. HH:mm", Locale.GERMAN);
    private final GameplayPlugin plugin;
    private final Features features;

    public EventPlan(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    public List<Planned> upcoming() {
        List<Planned> l = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (var e : features.store().globalsWithPrefix("plan:").entrySet()) {
            String[] p = e.getValue().split("\\|", 2);
            if (p.length < 2) continue;
            try {
                long at = Long.parseLong(p[0]);
                if (at > now - 3_600_000L) l.add(new Planned(Integer.parseInt(e.getKey().substring(5)), at, p[1]));
            } catch (NumberFormatException ignored) { }
        }
        l.sort((a, b) -> Long.compare(a.at(), b.at()));
        return l;
    }

    private static String when(long ms) {
        return LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), ZONE).format(OUT);
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            for (Planned p : upcoming()) {
                long left = p.at() - now;
                for (long[] mark : new long[][]{{3_600_000L, 1}, {600_000L, 2}, {0L, 3}}) {
                    String k = "plan:done:" + p.id() + ":" + mark[1];
                    if (left <= mark[0] && left > mark[0] - 120_000L && features.store().global(k, "").isBlank()) {
                        features.store().setGlobal(k, "1");
                        String msg = mark[1] == 3 ? "<gold>📅 Jetzt: <white>" + p.title() + "</white>!" : "<gold>📅 In " + (mark[1] == 1 ? "einer Stunde" : "10 Minuten") + ": <white>" + p.title();
                        plugin.getServer().broadcast(Text.prefixed(msg));
                        Discord.post(features, "turnier", "📅 " + (mark[1] == 3 ? "Jetzt" : mark[1] == 1 ? "In 1 Stunde" : "In 10 Minuten"), p.title(), 0x8E44AD);
                    }
                }
            }
        }, 20L * 40, 20L * 60);
    }

    /** Für das Dashboard: geplante + wiederkehrende Events */
    public String json() {
        StringBuilder sb = new StringBuilder("{\"planned\":[");
        boolean first = true;
        for (Planned p : upcoming()) {
            if (!first) sb.append(',');
            first = false;
            sb.append("{\"at\":").append(p.at()).append(",\"title\":\"").append(p.title().replace("\\", "").replace("\"", "'")).append("\"}");
        }
        sb.append("],\"recurring\":[");
        List<String> rec = new ArrayList<>();
        rec.add("Markttag: " + plugin.getConfig().getString("city-events.markttag.days", "SATURDAY,SUNDAY"));
        rec.add("Erntefest: " + plugin.getConfig().getString("city-events.erntefest.days", "WEDNESDAY"));
        rec.add("Turnier-Abend: " + plugin.getConfig().getString("city-events.turnier.days", "FRIDAY") + " " + plugin.getConfig().getString("city-events.turnier.time", "20:00"));
        rec.add("Belagerung: " + plugin.getConfig().getString("siege.days", "SUNDAY") + " " + plugin.getConfig().getString("siege.time", "19:00"));
        rec.add("Schatzsuche & fahrender Händler: jeden Montag neu");
        for (int i = 0; i < rec.size(); i++) sb.append(i > 0 ? "," : "").append('"').append(rec.get(i)).append('"');
        return sb.append("]}").toString();
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "kalender", List.of("eventplan", "termine"), "Kommende Events", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            boolean admin = p.hasPermission("crafterteam.events.admin");
            if (admin && sub.equals("add") && a.length >= 4) {
                try {
                    LocalDateTime t = LocalDateTime.parse(a[1] + " " + a[2], IN);
                    long at = t.atZone(ZONE).toInstant().toEpochMilli();
                    String title = String.join(" ", java.util.Arrays.copyOfRange(a, 3, a.length));
                    long id = features.store().addGlobal("plan:counter", 1);
                    features.store().setGlobal("plan:" + id, at + "|" + title);
                    p.sendMessage(Text.prefixed("<success>Geplant (#" + id + "): " + when(at) + " – " + title));
                    Discord.post(features, "turnier", "📅 Neues Event geplant", when(at) + " – " + title, 0x8E44AD);
                } catch (RuntimeException e) {
                    p.sendMessage(Text.prefixed("<error>Format: /kalender add 31.12.2026 20:00 Titel"));
                }
                return;
            }
            if (admin && sub.equals("remove") && a.length >= 2) {
                features.store().setGlobal("plan:" + a[1], "");
                p.sendMessage(Text.prefixed("<gray>Entfernt."));
                return;
            }
            p.sendMessage(Text.mm("<gold><bold>📅 Kommende Events"));
            List<Planned> l = upcoming();
            if (l.isEmpty()) p.sendMessage(Text.mm("<gray>Keine geplanten Events."));
            for (Planned e : l) p.sendMessage(Text.mm("<yellow>" + when(e.at()) + " <white>" + e.title() + (admin ? " <dark_gray>#" + e.id() : "")));
            p.sendMessage(Text.mm("<gray>Regelmäßig: Markttag (Wochenende), Erntefest (Mi), Turnier-Abend (Fr), Belagerung (So) – <yellow>/events"));
            if (admin) p.sendMessage(Text.mm("<dark_gray>/kalender add <tt.mm.jjjj> <hh:mm> <titel> · remove <id>"));
        });
    }
}
