package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 🎁 Gutschein-Codes: {@code /code <code>} löst ein, Team legt mit {@code /wecode} an.
 * Store global {@code code:<CODE>} = coins;max;bis;kiste;benutzt – pro Spieler {@code code:<CODE>} = 1.
 */
public final class Codes implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<UUID, long[]> tries = new HashMap<>();

    public Codes(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private static String norm(String s) { return s.toUpperCase(Locale.ROOT); }

    private static boolean valid(String s) { return s.matches("[A-Z0-9ÄÖÜ_-]{3,24}"); }

    private void redeem(Player p, String raw) {
        UUID u = p.getUniqueId();
        if (!features.store().loaded(u)) return;
        long now = System.currentTimeMillis();
        long[] t = tries.computeIfAbsent(u, k -> new long[2]); // {fensterende, fehlversuche}
        if (t[0] < now) { t[0] = now + 60_000; t[1] = 0; }
        if (t[1] >= 5) { p.sendMessage(Text.prefixed("<error>Zu viele falsche Codes. Warte eine Minute.")); return; }
        String c = norm(raw), v = valid(c) ? features.store().global("code:" + c, "") : "";
        if (v.isBlank()) { t[1]++; p.sendMessage(Text.prefixed("<error>Diesen Code gibt es nicht.")); return; }
        String[] a = v.split(";", -1);
        long coins = Long.parseLong(a[0]), max = Long.parseLong(a[1]), until = Long.parseLong(a[2]), used = Long.parseLong(a[4]);
        if (until > 0 && until < now) { p.sendMessage(Text.prefixed("<error>Dieser Code ist abgelaufen.")); return; }
        if (max > 0 && used >= max) { p.sendMessage(Text.prefixed("<error>Dieser Code wurde schon zu oft eingelöst.")); return; }
        if (features.store().getLong(u, "code:" + c) > 0) { p.sendMessage(Text.prefixed("<error>Diesen Code hast du schon eingelöst.")); return; }
        features.store().set(u, "code:" + c, "1");
        a[4] = String.valueOf(used + 1);
        features.store().setGlobal("code:" + c, String.join(";", a));
        if (coins > 0) CrafterAPI.economy().ifPresent(e -> e.deposit(u, coins));
        var crate = a[3].isBlank() ? null : plugin.crates().byId(a[3]);
        if (crate != null) plugin.crates().giveKey(p, crate, 1);
        p.sendMessage(Text.prefixed("<success>🎁 Code eingelöst!</success>" + (coins > 0 ? " <gold>+" + String.format("%,d", coins) + " ⛁</gold>" : "") + (crate != null ? " <gray>+ Schlüssel:</gray> " + crate.name() : "")));
        de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
        Ledger.log("code", u, null, coins, c);
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "code", List.of("gutschein", "redeem"), "Gutschein-Code einlösen", (p, a) -> {
            if (a.length == 0) { p.sendMessage(Text.prefixed("<gray>So löst du einen Code ein:</gray> <yellow>/code <code>")); return; }
            redeem(p, a[0]);
        });
        Cmd.register(r, "wecode", List.of(), "Gutschein-Codes verwalten", "crafterteam.code.admin", (s, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            if (sub.equals("erstellen") && a.length >= 3 && a[2].matches("\\d{1,9}")) {
                String c = norm(a[1]);
                long max = a.length > 3 && a[3].matches("\\d{1,6}") ? Long.parseLong(a[3]) : 0, days = a.length > 4 && a[4].matches("\\d{1,4}") ? Long.parseLong(a[4]) : 0;
                String crate = a.length > 5 ? a[5] : "";
                if (!valid(c)) { s.sendMessage(Text.raw("<red>3–24 Zeichen: Buchstaben, Zahlen, _ und -.")); return; }
                if (!features.store().global("code:" + c, "").isBlank()) { s.sendMessage(Text.raw("<red>Den Code gibt es schon.")); return; }
                if (!crate.isBlank() && plugin.crates().byId(crate) == null) { s.sendMessage(Text.raw("<red>Unbekannte Kiste.")); return; }
                features.store().setGlobal("code:" + c, a[2] + ";" + max + ";" + (days == 0 ? 0 : System.currentTimeMillis() + days * 86_400_000L) + ";" + crate + ";0");
                s.sendMessage(Text.raw("<green>🎁 Code <white>" + c + "</white> angelegt."));
            } else if (sub.equals("loeschen") && a.length == 2) {
                features.store().setGlobal("code:" + norm(a[1]), "");
                s.sendMessage(Text.raw("<gray>Code gelöscht."));
            } else if (sub.equals("liste")) {
                features.store().globalsWithPrefix("code:").forEach((k, v) -> {
                    if (v.isBlank()) return;
                    String[] x = v.split(";", -1);
                    s.sendMessage(Text.raw("<white>" + k.substring(5) + "</white> <gold>" + x[0] + " ⛁</gold> <gray>" + x[4] + "/" + (x[1].equals("0") ? "∞" : x[1]) + " · "
                            + (x[2].equals("0") ? "ohne Ablauf" : "bis " + PlotMarket.date(Long.parseLong(x[2]))) + (x[3].isBlank() ? "" : " · Kiste " + x[3])));
                });
            } else s.sendMessage(Text.raw("<gray>/wecode erstellen [code] [coins] [max. einlösungen, 0=∞] [tage, 0=∞] [kiste] · liste · loeschen [code]"));
        });
    }
}
