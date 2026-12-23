package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * 🗳 Vote-Belohnungen: {@code /vote} zeigt die Seiten aus {@code votes.links}. Votes kommen automatisch über (Nu)Votifier
 * oder per Konsole {@code wevote <spieler> [seite]}. Serie = +10 % pro Tag (max. +100 %), alle X Votes Vote-Party für alle online.
 */
public final class Votes implements Feature, Listener {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private final GameplayPlugin plugin;
    private final Features features;

    public Votes(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void enable() {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            for (String name : new String[]{"Votifier", "NuVotifier"}) {
                Plugin v = plugin.getServer().getPluginManager().getPlugin(name);
                if (v == null || !v.isEnabled()) continue;
                try {
                    Class<? extends Event> type = (Class<? extends Event>) Class.forName("com.vexsoftware.votifier.model.VotifierEvent", true, v.getClass().getClassLoader());
                    var getVote = type.getMethod("getVote");
                    plugin.getServer().getPluginManager().registerEvent(type, this, EventPriority.NORMAL, (l, e) -> {
                        if (!type.isInstance(e)) return;
                        try {
                            Object vote = getVote.invoke(e);
                            String user = String.valueOf(vote.getClass().getMethod("getUsername").invoke(vote));
                            String site = String.valueOf(vote.getClass().getMethod("getServiceName").invoke(vote));
                            plugin.getServer().getScheduler().runTask(plugin, () -> vote(user, site));
                        } catch (ReflectiveOperationException ex) {
                            plugin.getLogger().warning("Vote nicht lesbar: " + ex);
                        }
                    }, plugin);
                    plugin.getLogger().info("Votes über " + name + " verbunden ✔");
                    return;
                } catch (ReflectiveOperationException ex) {
                    plugin.getLogger().warning("Votifier gefunden, aber nicht verbunden: " + ex);
                }
            }
        }, 40L);
    }

    /** @return false = Spieler unbekannt */
    private boolean vote(String user, String site) {
        if (!user.matches("[A-Za-z0-9_.]{1,17}")) return false;
        OfflinePlayer off = plugin.getServer().getPlayerExact(user);
        if (off == null) off = plugin.getServer().getOfflinePlayerIfCached(user);
        if (off == null) return false;
        plugin.getLogger().info("Vote von " + off.getName() + " über " + site);
        Player p = off.getPlayer();
        if (p != null && features.store().loaded(p.getUniqueId())) reward(p, 1);
        else features.store().addOffline(off.getUniqueId(), "vote:pending", 1);
        plugin.getServer().broadcast(Text.prefixed("<green>🗳 <white>" + off.getName() + "</white> <gray>hat für den Server gevotet!</gray> <yellow>/vote</yellow>"));
        long goal = Math.max(1, plugin.getConfig().getLong("votes.party-goal", 50));
        long n = features.store().addGlobal("vote:party", 1);
        if (n >= goal) {
            features.store().setGlobal("vote:party", "0");
            long coins = plugin.getConfig().getLong("votes.party-coins", 2500);
            plugin.getServer().broadcast(Text.prefixed("<gold><bold>🎉 VOTE-PARTY!</bold></gold> <gray>Alle online bekommen</gray> <gold>" + String.format("%,d", coins) + " ⛁"));
            for (Player o : plugin.getServer().getOnlinePlayers()) {
                CrafterAPI.economy().ifPresent(e -> e.deposit(o.getUniqueId(), coins));
                giveKey(o, plugin.getConfig().getString("votes.party-crate", "common"));
                de.crafterteam.core.gui.Sfx.play(o, de.crafterteam.core.gui.Sfx.S.EVENT_FANFARE);
            }
        }
        return true;
    }

    private void giveKey(Player p, String crateId) {
        var c = crateId == null || crateId.isBlank() ? null : plugin.crates().byId(crateId);
        if (c != null) plugin.crates().giveKey(p, c, 1);
    }

    private void reward(Player p, long count) {
        UUID u = p.getUniqueId();
        LocalDate today = LocalDate.now(ZONE);
        String last = features.store().get(u, "vote:day", "");
        long streak = features.store().getLong(u, "vote:streak");
        if (!last.equals(today.toString())) {
            streak = last.equals(today.minusDays(1).toString()) ? streak + 1 : 1;
            features.store().set(u, "vote:day", today.toString());
            features.store().set(u, "vote:streak", String.valueOf(streak));
        }
        features.store().add(u, "vote:total", count);
        long coins = Math.round(count * plugin.getConfig().getLong("votes.coins", 1000) * (1 + 0.1 * Math.min(10, Math.max(0, streak - 1))));
        CrafterAPI.economy().ifPresent(e -> e.deposit(u, coins));
        for (int i = 0; i < Math.min(count, 10); i++) giveKey(p, plugin.getConfig().getString("votes.crate", "common"));
        p.sendMessage(Text.prefixed("<success>🗳 Danke fürs Voten!</success> <gold>+" + String.format("%,d", coins) + " ⛁</gold> <gray>· Serie:</gray> <white>" + streak + "</white>"));
    }

    @Override
    public void onLoaded(Player p) {
        long n = features.store().getLong(p.getUniqueId(), "vote:pending");
        if (n <= 0) return;
        features.store().set(p.getUniqueId(), "vote:pending", "0");
        reward(p, n);
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "vote", List.of("voten"), "Für den Server voten & Belohnung holen", (p, a) -> {
            p.sendMessage(Text.prefixed("<green>🗳 Voten</green> <gray>– pro Vote gibt es Geld und einen Kisten-Schlüssel:</gray>"));
            List<String> links = plugin.getConfig().getStringList("votes.links");
            if (links.isEmpty()) p.sendMessage(Text.mm("<gray>Es sind noch keine Vote-Seiten eingetragen.</gray>"));
            for (String l : links) {
                if (!l.matches("https?://[^\\s'<>]+")) continue;
                p.sendMessage(Text.mm("  <dark_gray>•</dark_gray> <click:open_url:'" + l + "'><aqua><u>" + l.replaceFirst("https?://(www\\.)?", "") + "</u></aqua></click>"));
            }
            p.sendMessage(Text.mm("<gray>Vote-Party:</gray> <gold>" + features.store().globalLong("vote:party") + " / " + plugin.getConfig().getLong("votes.party-goal", 50)
                    + "</gold> <gray>· Deine Votes:</gray> <white>" + features.store().getLong(p.getUniqueId(), "vote:total")));
        });
        Cmd.register(r, "wevote", List.of(), "Vote gutschreiben (Konsole): /wevote <spieler> [seite]", "crafterteam.vote.admin", (s, a) -> {
            if (a.length == 0) { s.sendMessage(Text.raw("<gray>/wevote [spieler] [seite]")); return; }
            s.sendMessage(Text.raw(vote(a[0], a.length > 1 ? a[1] : "manuell") ? "<green>Vote gutgeschrieben." : "<red>Spieler unbekannt."));
        });
    }
}
