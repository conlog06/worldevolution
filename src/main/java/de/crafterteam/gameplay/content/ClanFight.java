package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.network.NetworkClans;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * ⚔ Clan-Krieg im Kolosseum: Team gegen Team (bis zu 5 gegen 5).
 * Leader/Moderator fordert heraus → anderer Clan nimmt an → 60 s Anmeldung → Kampf. Sieger bekommen Wettbewerbs-Punkte.
 */
public final class ClanFight implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;

    private NetworkClans.NetClan challenger, target;
    private long challengeUntil;
    private boolean signup;
    private final Set<UUID> teamA = new LinkedHashSet<>(), teamB = new LinkedHashSet<>();

    public ClanFight(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private Optional<NetworkClans.NetClan> clan(Player p) {
        ClanWars cw = features.get(ClanWars.class);
        return cw == null ? Optional.empty() : cw.cached(p.getUniqueId());
    }

    private int maxTeam() {
        return Math.max(1, plugin.getConfig().getInt("clan-fight.max-team", 5));
    }

    private void msg(Player p, String m) {
        p.sendMessage(Text.prefixed(m));
    }

    private void challenge(Player p, String tag) {
        var own = clan(p).orElse(null);
        if (own == null) { msg(p, "<error>Du bist in keinem Clan."); return; }
        if (own.role() < NetworkClans.MODERATOR) { msg(p, "<error>Nur Leader und Moderatoren können herausfordern."); return; }
        if (signup || (challenger != null && System.currentTimeMillis() < challengeUntil)) { msg(p, "<error>Es läuft schon eine Herausforderung."); return; }
        Arena arena = features.get(Arena.class);
        if (arena == null || !arena.idle()) { msg(p, "<error>Das Kolosseum ist gerade belegt."); return; }
        NetworkClans.NetClan other = null;
        List<Player> otherOnline = new ArrayList<>();
        for (Player x : plugin.getServer().getOnlinePlayers()) {
            var c = clan(x).orElse(null);
            if (c != null && c.tag().equalsIgnoreCase(tag)) { other = c; otherOnline.add(x); }
        }
        if (other == null) { msg(p, "<error>Von [" + tag.toUpperCase(Locale.ROOT) + "] ist niemand auf diesem Server online."); return; }
        if (other.id().equals(own.id())) { msg(p, "<error>Du kannst deinen eigenen Clan nicht herausfordern."); return; }
        challenger = own;
        target = other;
        challengeUntil = System.currentTimeMillis() + 120_000;
        msg(p, "<success>Herausforderung an [" + other.tag() + "] gesendet.");
        for (Player x : otherOnline) {
            x.sendMessage(Text.prefixed("<gold>⚔ Der Clan <white>[" + own.tag() + "] " + own.name() + " <gold>fordert euch zum <bold>Clan-Krieg</bold> heraus! "
                    + "<click:run_command:'/clankrieg annehmen'><green><bold>[Annehmen]</bold></green></click> <gray>(Leader/Moderator, 2 Min)"));
        }
    }

    private void accept(Player p) {
        var own = clan(p).orElse(null);
        if (target == null || own == null || !own.id().equals(target.id()) || System.currentTimeMillis() > challengeUntil) {
            msg(p, "<error>Keine offene Herausforderung für deinen Clan.");
            return;
        }
        if (own.role() < NetworkClans.MODERATOR) { msg(p, "<error>Nur Leader und Moderatoren können annehmen."); return; }
        signup = true;
        teamA.clear();
        teamB.clear();
        int secs = plugin.getConfig().getInt("clan-fight.signup-seconds", 60);
        plugin.getServer().broadcast(Text.prefixed("<gold><bold>⚔ CLAN-KRIEG</bold> <white>[" + challenger.tag() + "] <gray>gegen <white>[" + target.tag()
                + "] <gray>– Mitglieder melden sich an (" + secs + " s): <click:run_command:'/clankrieg beitreten'><green><bold>[Beitreten]</bold></green></click>"));
        plugin.getServer().getScheduler().runTaskLater(plugin, this::start, 20L * secs);
    }

    private void join(Player p) {
        if (!signup) { msg(p, "<gray>Gerade läuft keine Clan-Krieg-Anmeldung."); return; }
        var own = clan(p).orElse(null);
        Set<UUID> team = own == null ? null : own.id().equals(challenger.id()) ? teamA : own.id().equals(target.id()) ? teamB : null;
        if (team == null) { msg(p, "<error>Dein Clan kämpft nicht mit."); return; }
        if (team.size() >= maxTeam()) { msg(p, "<error>Euer Team ist voll (" + maxTeam() + ")."); return; }
        if (team.add(p.getUniqueId())) msg(p, "<success>Du kämpfst mit! <gray>(" + team.size() + "/" + maxTeam() + ")");
    }

    private List<Player> online(Set<UUID> ids) {
        List<Player> l = new ArrayList<>();
        for (UUID u : ids) { Player x = plugin.getServer().getPlayer(u); if (x != null) l.add(x); }
        return l;
    }

    private void start() {
        signup = false;
        List<Player> a = online(teamA), b = online(teamB);
        var ca = challenger;
        var cb = target;
        challenger = null;
        target = null;
        if (a.isEmpty() || b.isEmpty()) {
            plugin.getServer().broadcast(Text.prefixed("<gray>⚔ Clan-Krieg abgesagt – ein Team hat keine Kämpfer."));
            return;
        }
        // faire Teamgröße
        int n = Math.min(a.size(), b.size());
        a = new ArrayList<>(a.subList(0, n));
        b = new ArrayList<>(b.subList(0, n));
        Arena arena = features.get(Arena.class);
        List<Player> fa = a, fb = b;
        if (arena == null || !arena.startTeamFight(a, b, "[" + ca.tag() + "]", "[" + cb.tag() + "]", winner -> {
            if (winner < 0) {
                plugin.getServer().broadcast(Text.prefixed("<yellow>⚔ Clan-Krieg [" + ca.tag() + "] gegen [" + cb.tag() + "] endet unentschieden."));
                return;
            }
            var w = winner == 0 ? ca : cb;
            List<Player> winners = winner == 0 ? fa : fb;
            long pts = plugin.getConfig().getLong("clan-fight.points", 150);
            ClanWars cw = features.get(ClanWars.class);
            for (Player x : winners) if (x.isOnline() && cw != null) cw.addPoints(x, pts, "Clan-Krieg-Sieg");
            features.store().addGlobal("clankrieg:" + w.tag(), 1);
            plugin.getServer().broadcast(Text.prefixed("<gold><bold>🏆 [" + w.tag() + "] " + w.name() + " gewinnt den Clan-Krieg!"));
            Discord.post(features, "turnier", "⚔ Clan-Krieg", "[" + w.tag() + "] " + w.name() + " hat den Clan-Krieg gegen ["
                    + (winner == 0 ? cb.tag() : ca.tag()) + "] gewonnen!", 0xC0392B);
        })) {
            plugin.getServer().broadcast(Text.prefixed("<gray>⚔ Clan-Krieg abgesagt – das Kolosseum ist belegt."));
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "clankrieg", List.of("clanwarfight", "ckrieg"), "Clan gegen Clan im Kolosseum", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "herausfordern", "challenge" -> {
                    if (a.length < 2) msg(p, "<gray>/clankrieg herausfordern <Clan-Tag>");
                    else challenge(p, a[1]);
                }
                case "annehmen", "accept" -> accept(p);
                case "beitreten", "join" -> join(p);
                default -> {
                    p.sendMessage(Text.mm("<gold><bold>⚔ Clan-Krieg</bold> <gray>– bis zu " + maxTeam() + " gegen " + maxTeam() + " im Kolosseum"));
                    p.sendMessage(Text.mm("<yellow>/clankrieg herausfordern <Tag> <gray>· <yellow>annehmen <gray>· <yellow>beitreten"));
                }
            }
        });
    }
}
