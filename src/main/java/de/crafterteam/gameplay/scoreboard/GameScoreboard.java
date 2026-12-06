package de.crafterteam.gameplay.scoreboard;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.util.Progression;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.List;

/**
 * Modernes Sidebar-Scoreboard:
 *  – MiniMessage-Titel mit Gradient
 *  – KEINE roten Zahlen rechts (NumberFormat.blank, Paper-API)
 *  – flackerfrei durch feste Score-Einträge mit customName
 */
public final class GameScoreboard {

    private final GameplayPlugin plugin;

    public GameScoreboard(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    public void startTask() {
        long ticks = plugin.getConfig().getLong("scoreboard.update-ticks", 40);
        plugin.getServer().getScheduler().runTaskTimer(plugin, () ->
                plugin.getServer().getOnlinePlayers().forEach(this::update), ticks, ticks);
    }

    public void show(Player player) {
        Scoreboard board = plugin.getServer().getScoreboardManager().getNewScoreboard();
        Objective obj = board.registerNewObjective("crafterteam", Criteria.DUMMY,
                Text.mm(plugin.getConfig().getString("scoreboard.title", "<accent><bold>ᴄʀᴀꜰᴛᴇʀᴛᴇᴀᴍ</bold></accent>")));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        obj.numberFormat(NumberFormat.blank());
        player.setScoreboard(board);
        lastLines.remove(player.getUniqueId());
        update(player);
    }

    /** zuletzt gesendete Zeilen pro Spieler – nur Änderungen werden neu gerendert & verschickt (Performance) */
    private final java.util.Map<java.util.UUID, String[]> lastLines = new java.util.concurrent.ConcurrentHashMap<>();

    public void forget(java.util.UUID uuid) {
        lastLines.remove(uuid);
    }

    public void update(Player player) {
        Scoreboard board = player.getScoreboard();
        Objective obj = board.getObjective("crafterteam");
        if (obj == null) return;

        var islandOpt = plugin.islands().byOwner(player.getUniqueId());
        String rank = de.crafterteam.core.api.CrafterAPI.ranks()
                .map(r -> r.rankName(player.getUniqueId()))
                .orElse("<white>Spieler");
        String coins = de.crafterteam.core.api.CrafterAPI.economy()
                .map(eco -> de.crafterteam.core.pack.PackState.has(player)
                        // mit Pack: WE-Coin-Glyphe statt Symbol (sonst doppelt)
                        ? "<white>" + String.format(java.util.Locale.GERMANY, "%,d", eco.cachedBalance(player.getUniqueId()))
                                + " " + de.crafterteam.core.pack.PackState.glyph(player, '\uE300', "")
                        : "<white>" + eco.format(eco.cachedBalance(player.getUniqueId())))
                .orElse("<dark_gray>–");

        List<String> world;
        if (islandOpt.isPresent() && !islandOpt.get().skyUnlocked()) {
            // Citybuild-Starter: Grundstück statt Insel
            var plot = plugin.plots().byIsland(islandOpt.get().id());
            world = List.of(
                    "<gold><bold>ᴅᴇɪɴᴇ ꜱᴛᴀᴅᴛ</bold></gold>",
                    " <primary>✦ <gray>Grundstück <dark_gray>» " + plot.map(p -> "<white>" + plugin.plots().sizeOf(p)
                            + "x" + plugin.plots().sizeOf(p)).orElse("<dark_gray>–"),
                    " <primary>✦ <gray>Vertraute <dark_gray>» " + plot.map(p -> "<white>" + p.trusted().size()).orElse("<dark_gray>–"),
                    " <primary>✦ <gray>Skyblock <dark_gray>» <red>🔒 <gray>/skyblock");
        } else {
            String phaseName = islandOpt.map(i -> plugin.oneBlock().phaseOf(i).name()).orElse("<dark_gray>–");
            String blocks = islandOpt.map(i -> "<white>" + i.broken()
                            + " <dark_gray>/ <white>" + plugin.oneBlock().phaseOf(i).blocksRequired())
                    .orElse("<dark_gray>–");
            String level = islandOpt.map(i -> "<white>" + i.level()).orElse("<dark_gray>–");
            world = List.of(
                    "<accent><bold>ᴅᴇɪɴᴇ ɪɴꜱᴇʟ</bold></accent>",
                    " <primary>✦ <gray>Phase <dark_gray>» " + phaseName,
                    " <primary>✦ <gray>Blöcke <dark_gray>» " + blocks,
                    " <primary>✦ <gray>Level <dark_gray>» " + level);
        }

        List<String> lines = new java.util.ArrayList<>(List.of(
                "",
                "<accent><bold>ᴅᴇɪɴ ᴘʀᴏꜰɪʟ</bold></accent>",
                " <primary>✦ <gray>Rang <dark_gray>» " + rank,
                " <primary>✦ <gray>Stufe <dark_gray>» " + Progression.of(islandOpt).name(),
                " <primary>✦ <gray>Coins <dark_gray>» " + coins,
                " <primary>✦ <gray>Kristalle <dark_gray>» " + de.crafterteam.core.pack.PackState.glyph(player, '\uE301', "<light_purple>❖") + " <light_purple>"
                        + plugin.boosters().crystalsOf(player.getUniqueId()),
                " "));
        lines.addAll(world);
        lines.add("  ");
        lines.add(plugin.getConfig().getString("scoreboard.footer", "<gray>play.crafterteam.de"));

        // Feste unsichtbare Einträge, Anzeige per customName – kein Flackern.
        // Nur geänderte Zeilen neu parsen & senden (spart MiniMessage-Parsing und Pakete).
        String[] last = lastLines.get(player.getUniqueId());
        boolean fresh = last == null || last.length != lines.size();
        if (fresh) last = new String[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (!fresh && line.equals(last[i])) continue;
            String entry = "§" + Integer.toHexString(i) + "§r";
            var score = obj.getScore(entry);
            if (fresh) {
                score.setScore(lines.size() - i);
                score.numberFormat(io.papermc.paper.scoreboard.numbers.NumberFormat.blank()); // keine roten Zahlen
            }
            score.customName(Text.mm(line));
            last[i] = line;
        }
        lastLines.put(player.getUniqueId(), last);
    }
}
