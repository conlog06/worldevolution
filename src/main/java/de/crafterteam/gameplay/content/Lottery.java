package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 🎟 Lotterie ({@code /lotterie}) mit Spielgeld: Ziehung jeden Sonntag 20 Uhr. 80 % der Lose gehen in den Jackpot, 20 % in die Stadtkasse.
 * War der Server zur Ziehung aus, wird sie beim nächsten Start nachgeholt. Store global: {@code lotto:jackpot}, {@code lotto:next}, {@code lotto:t:<uuid>}
 */
public final class Lottery implements Feature {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private final GameplayPlugin plugin;
    private final Features features;

    public Lottery(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private long cfg(String k, long def) { return plugin.getConfig().getLong("lottery." + k, def); }

    private long jackpot() { return cfg("base-jackpot", 10_000) + features.store().globalLong("lotto:jackpot"); }

    private static String fmt(long v) { return String.format("%,d", v); }

    private static long nextDraw() {
        ZonedDateTime n = ZonedDateTime.now(ZONE);
        ZonedDateTime d = n.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).withHour(20).withMinute(0).withSecond(0).withNano(0);
        return (d.isAfter(n) ? d : d.plusWeeks(1)).toInstant().toEpochMilli();
    }

    @Override
    public void enable() {
        // erst nach einer Minute: dann sind die gespeicherten Werte sicher geladen
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L * 60, 20L * 30);
    }

    private void tick() {
        long next = features.store().globalLong("lotto:next");
        if (next == 0) { features.store().setGlobal("lotto:next", String.valueOf(nextDraw())); return; }
        if (System.currentTimeMillis() >= next) {
            features.store().setGlobal("lotto:next", String.valueOf(nextDraw()));
            draw();
        }
    }

    private Map<UUID, Long> tickets() {
        Map<UUID, Long> m = new LinkedHashMap<>();
        features.store().globalsWithPrefix("lotto:t:").forEach((k, v) -> {
            long n = Long.parseLong(v);
            if (n > 0) m.put(UUID.fromString(k.substring(8)), n);
        });
        return m;
    }

    private void draw() {
        Map<UUID, Long> t = tickets();
        long total = t.values().stream().mapToLong(Long::longValue).sum();
        if (total == 0) {
            plugin.getServer().broadcast(Text.prefixed("<gold>🎟 Lotterie:</gold> <gray>Diese Woche hat niemand ein Los gekauft. Der Jackpot bleibt stehen.</gray>"));
            return;
        }
        long r = ThreadLocalRandom.current().nextLong(total);
        UUID winner = null;
        for (var e : t.entrySet()) {
            r -= e.getValue();
            if (r < 0) { winner = e.getKey(); break; }
        }
        long win = jackpot();
        UUID w = winner;
        for (UUID u : t.keySet()) features.store().setGlobal("lotto:t:" + u, "0");
        features.store().setGlobal("lotto:jackpot", "0");
        CrafterAPI.economy().ifPresent(e -> e.deposit(w, win));
        String name = plugin.getServer().getOfflinePlayer(w).getName();
        features.store().setGlobal("lotto:last", (name == null ? "?" : name) + ";" + win);
        plugin.getLogger().info("Lotterie: " + w + " gewinnt " + win + " (" + t.get(w) + " von " + total + " Losen)");
        plugin.getServer().broadcast(Text.prefixed("<gold><bold>🎟 LOTTERIE!</bold></gold> <white>" + name + "</white> <gray>gewinnt den Jackpot:</gray> <gold>" + fmt(win) + " ⛁"));
        Player p = plugin.getServer().getPlayer(w);
        if (p != null) de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.EVENT_FANFARE);
        else features.store().addOffline(w, "lotto:won", win);
    }

    @Override
    public void onLoaded(Player p) {
        long won = features.store().getLong(p.getUniqueId(), "lotto:won");
        if (won <= 0) return;
        features.store().set(p.getUniqueId(), "lotto:won", "0");
        p.sendMessage(Text.prefixed("<gold>🎟 Du hast in der Lotterie gewonnen, während du weg warst!</gold> <white>" + fmt(won) + " ⛁</white> <gray>liegen in deinem Geldbeutel.</gray>"));
    }

    private void buy(Player p, long n) {
        UUID u = p.getUniqueId();
        long have = features.store().globalLong("lotto:t:" + u), max = cfg("max-tickets", 50), price = cfg("ticket-price", 500);
        n = Math.min(n, max - have);
        if (n <= 0) { p.sendMessage(Text.prefixed("<error>Du hast schon die Höchstzahl an Losen.")); return; }
        long cost = n * price;
        if (!CrafterAPI.economy().map(e -> e.withdraw(u, cost)).orElse(false)) { p.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
        long city = cost * cfg("city-percent", 20) / 100;
        features.store().addGlobal("lotto:t:" + u, n);
        features.store().addGlobal("lotto:jackpot", cost - city);
        CityTreasury ct = features.get(CityTreasury.class);
        if (ct != null) ct.donate(city);
        p.sendMessage(Text.prefixed("<success>🎟 Lose gekauft:</success> <white>" + n + "</white> <gray>· Jackpot:</gray> <gold>" + fmt(jackpot()) + " ⛁"));
    }

    private final class View extends Menu {
        View(Player p) { super(p, "<gold><bold>🎟 Lotterie", 3); }

        @Override
        protected void build() {
            border();
            long mine = features.store().globalLong("lotto:t:" + viewer.getUniqueId());
            long total = tickets().values().stream().mapToLong(Long::longValue).sum(), price = cfg("ticket-price", 500);
            String[] last = features.store().global("lotto:last", "–;0").split(";");
            item(4, ItemBuilder.of(Material.GOLD_BLOCK).glow(true).name("<gold><bold>Jackpot:</bold></gold> <yellow>" + fmt(jackpot()) + " ⛁")
                    .lore("<gray>Ziehung:</gray> <white>" + PlotMarket.date(Math.max(features.store().globalLong("lotto:next"), System.currentTimeMillis())),
                            "<gray>Deine Lose:</gray> <white>" + mine + " / " + cfg("max-tickets", 50),
                            "<gray>Deine Chance:</gray> <white>" + (total == 0 ? "0" : String.format("%.1f", 100.0 * mine / total)) + " %",
                            "<gray>Letzter Gewinner:</gray> <white>" + last[0] + "</white> <gold>" + fmt(Long.parseLong(last[1])) + " ⛁").build());
            int slot = 11;
            for (int n : new int[]{1, 5, 10}) {
                button(slot, ItemBuilder.of(Material.PAPER).amount(n).name("<yellow>Lose kaufen:</yellow> <white>" + n).lore("<gold>" + fmt(n * price) + " ⛁").build(),
                        e -> { buy(viewer, n); refresh(); });
                slot += 2;
            }
            closeButton(22);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "lotterie", List.of("lotto", "lottery"), "Wöchentliche Lotterie mit Jackpot", (p, a) -> new View(p).open());
    }
}
