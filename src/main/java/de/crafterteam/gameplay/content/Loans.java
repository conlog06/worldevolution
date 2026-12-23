package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/**
 * 🏦 Kredite ({@code /kredit}): Geld leihen (Rahmen wächst mit der Spielzeit), Gebühr einmalig,
 * Rückzahlung in Raten oder komplett. Ist die Laufzeit um, wird automatisch vom Geldbeutel abgebucht.
 * Store: {@code loan:debt}, {@code loan:due} (Fälligkeit in ms), {@code loan:history} (Anzahl zurückgezahlter Kredite)
 */
public final class Loans implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;

    public Loans(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private long limit(Player p) {
        long hours = p.getStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE) / 20 / 3600;
        long base = plugin.getConfig().getLong("loans.base-limit", 20_000);
        long perHour = plugin.getConfig().getLong("loans.per-hour", 500);
        long repaid = features.store().getLong(p.getUniqueId(), "loan:history");
        return Math.min(plugin.getConfig().getLong("loans.max-limit", 500_000), base + hours * perHour + repaid * base / 2);
    }

    private double fee() {
        return plugin.getConfig().getDouble("loans.fee-percent", 10) / 100.0;
    }

    private long debt(UUID u) { return features.store().getLong(u, "loan:debt"); }

    private static String fmt(long v) { return String.format("%,d", v); }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::collect, 20L * 60, 20L * 60 * 10);
    }

    @Override
    public void onLoaded(Player p) {
        long d = debt(p.getUniqueId());
        if (d > 0) {
            long due = features.store().getLong(p.getUniqueId(), "loan:due");
            p.sendMessage(Text.prefixed("<gold>🏦 Offener Kredit: <white>" + fmt(d) + " ⛁ <gray>– fällig " + (due < System.currentTimeMillis() ? "<red>jetzt" : "in " + (due - System.currentTimeMillis()) / 3_600_000 + " h") + " <dark_gray>(/kredit)"));
        }
    }

    /** Überfällige Kredite automatisch einziehen (so viel wie da ist) */
    private void collect() {
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) return;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            UUID u = p.getUniqueId();
            if (!features.store().loaded(u)) continue;
            long d = debt(u);
            if (d <= 0 || features.store().getLong(u, "loan:due") > System.currentTimeMillis()) continue;
            long have = eco.cachedBalance(u);
            long take = Math.min(d, have);
            if (take > 0 && eco.withdraw(u, take)) {
                pay(p, take);
                p.sendMessage(Text.prefixed("<red>🏦 Kredit überfällig – " + fmt(take) + " ⛁ automatisch abgebucht. <gray>Rest: " + fmt(debt(u)) + " ⛁"));
            }
        }
    }

    private void pay(Player p, long amount) {
        UUID u = p.getUniqueId();
        long rest = Math.max(0, debt(u) - amount);
        features.store().set(u, "loan:debt", Long.toString(rest));
        if (rest == 0) {
            features.store().add(u, "loan:history", 1);
            features.store().set(u, "loan:due", "0");
            p.sendMessage(Text.prefixed("<success>🏦 Kredit komplett zurückgezahlt! <gray>Dein Kreditrahmen steigt."));
        }
    }

    private final class LoanMenu extends Menu {
        LoanMenu(Player p) {
            super(p, "<gold><bold>🏦 Kredit", 3);
        }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            long d = debt(u), lim = limit(viewer);
            int days = plugin.getConfig().getInt("loans.days", 7);
            if (d > 0) {
                long due = features.store().getLong(u, "loan:due");
                item(4, ItemBuilder.of(Material.PAPER).name("<red>Offen: " + fmt(d) + " ⛁")
                        .lore("<gray>Fällig " + (due < System.currentTimeMillis() ? "<red>überfällig" : "in " + (due - System.currentTimeMillis()) / 3_600_000 + " h")).build());
                int slot = 11;
                for (long part : new long[]{1000, 10_000, d}) {
                    long amt = Math.min(part, d);
                    button(slot, ItemBuilder.of(part == d ? Material.EMERALD_BLOCK : Material.EMERALD).name("<green>" + fmt(amt) + " ⛁ zurückzahlen").build(), e -> {
                        if (!CrafterAPI.economy().map(ec -> ec.withdraw(u, amt)).orElse(false)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
                        pay(viewer, amt);
                        refresh();
                    });
                    slot += 2;
                }
            } else {
                item(4, ItemBuilder.of(Material.GOLD_INGOT).name("<gold>Kreditrahmen: " + fmt(lim) + " ⛁")
                        .lore("<gray>Gebühr " + Math.round(fee() * 100) + " % · Laufzeit " + days + " Tage", "<gray>Rahmen wächst mit Spielzeit & pünktlicher Rückzahlung").build());
                int slot = 10;
                for (double f : new double[]{0.1, 0.25, 0.5, 1.0}) {
                    long amt = Math.max(1000, Math.round(lim * f / 1000) * 1000);
                    if (amt > lim) continue;
                    long back = Math.round(amt * (1 + fee()));
                    button(slot, ItemBuilder.of(Material.GOLD_NUGGET).name("<yellow>" + fmt(amt) + " ⛁ leihen")
                            .lore("<gray>Zurück: <white>" + fmt(back) + " ⛁ <gray>in " + days + " Tagen").build(), e -> {
                        if (debt(u) > 0) return;
                        features.store().set(u, "loan:debt", Long.toString(back));
                        features.store().set(u, "loan:due", Long.toString(System.currentTimeMillis() + days * 86_400_000L));
                        CrafterAPI.economy().ifPresent(ec -> ec.deposit(u, amt));
                        viewer.sendMessage(Text.prefixed("<success>🏦 " + fmt(amt) + " ⛁ ausgezahlt. <gray>Zurück bis in " + days + " Tagen: " + fmt(back) + " ⛁"));
                        refresh();
                    });
                    slot += 2;
                }
            }
            closeButton(22);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "kredit", List.of("loan", "darlehen"), "Kredit aufnehmen & zurückzahlen", (p, a) -> {
            if (!features.store().loaded(p.getUniqueId())) return;
            new LoanMenu(p).open();
        });
    }
}
