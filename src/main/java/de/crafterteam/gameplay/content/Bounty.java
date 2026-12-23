package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.List;
import java.util.UUID;

/**
 * 💀 Kopfgeld ({@code /kopfgeld <spieler> <betrag>}): Geld auf einen Spieler aussetzen – wer ihn im PvP
 * (Arena, Clan-Kämpfe, PvP-Grundstücke, Farmwelt) besiegt, kassiert. Wer das Kopfgeld gesetzt hat, kann es nicht selbst einlösen.
 * Store global: {@code bounty:<uuid>} = Summe, {@code bountyby:<uuid>} = Auftraggeber (kommagetrennt)
 */
public final class Bounty implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Features features;

    public Bounty(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private static String fmt(long v) { return String.format("%,d", v); }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity(), killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        String key = "bounty:" + victim.getUniqueId();
        long sum = features.store().globalLong(key);
        if (sum <= 0) return;
        if (features.store().global("bountyby:" + victim.getUniqueId(), "").contains(killer.getUniqueId().toString())) return;
        // gleiche IP / gleicher Clan → kein Kopfgeld (Missbrauchsschutz)
        if (killer.getAddress() != null && victim.getAddress() != null
                && killer.getAddress().getAddress().equals(victim.getAddress().getAddress())) return;
        features.store().setGlobal(key, "0");
        features.store().setGlobal("bountyby:" + victim.getUniqueId(), "");
        CrafterAPI.economy().ifPresent(ec -> ec.deposit(killer.getUniqueId(), sum));
        features.store().add(killer.getUniqueId(), "bounty:claimed", sum);
        plugin.getServer().broadcast(Text.prefixed("<red>💀 <white>" + killer.getName() + " <gray>hat das Kopfgeld auf <white>" + victim.getName()
                + " <gray>kassiert: <gold>" + fmt(sum) + " ⛁"));
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "kopfgeld", List.of("bounty"), "Kopfgeld auf einen Spieler aussetzen / Liste", (p, a) -> {
            if (a.length < 2) {
                p.sendMessage(Text.prefixed("<red>💀 Höchste Kopfgelder <gray>(/kopfgeld <spieler> <betrag>):"));
                features.store().globalsWithPrefix("bounty:").entrySet().stream()
                        .filter(en -> !en.getValue().isBlank() && !en.getValue().equals("0"))
                        .sorted((x, y) -> Long.compare(Long.parseLong(y.getValue()), Long.parseLong(x.getValue()))).limit(8)
                        .forEach(en -> {
                            OfflinePlayer o = plugin.getServer().getOfflinePlayer(UUID.fromString(en.getKey().substring(7)));
                            p.sendMessage(Text.mm("  <dark_gray>• <white>" + o.getName() + " <gray>» <gold>" + fmt(Long.parseLong(en.getValue())) + " ⛁"
                                    + (o.isOnline() ? " <green>● online" : "")));
                        });
                return;
            }
            OfflinePlayer target = plugin.getServer().getOfflinePlayerIfCached(a[0]);
            if (target == null || target.getUniqueId().equals(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Spieler unbekannt.")); return; }
            long amount;
            try { amount = Long.parseLong(a[1].replace(".", "")); } catch (NumberFormatException ex) { amount = 0; }
            long min = plugin.getConfig().getLong("bounty.min", 1000);
            if (amount < min) { p.sendMessage(Text.prefixed("<error>Mindestens " + fmt(min) + " ⛁.")); return; }
            long fee = amount * plugin.getConfig().getLong("bounty.fee-percent", 10) / 100;
            long total = amount + fee;
            if (!CrafterAPI.economy().map(ec -> ec.withdraw(p.getUniqueId(), total)).orElse(false)) { p.sendMessage(Text.prefixed("<error>Nicht genug Geld (" + fmt(total) + " ⛁ inkl. Gebühr).")); return; }
            long sum = features.store().addGlobal("bounty:" + target.getUniqueId(), amount);
            String by = features.store().global("bountyby:" + target.getUniqueId(), "");
            if (!by.contains(p.getUniqueId().toString())) features.store().setGlobal("bountyby:" + target.getUniqueId(), by + (by.isBlank() ? "" : ",") + p.getUniqueId());
            plugin.getServer().broadcast(Text.prefixed("<red>💀 Auf <white>" + target.getName() + " <gray>ist ein Kopfgeld ausgesetzt: <gold>" + fmt(sum) + " ⛁"));
        });
    }
}
