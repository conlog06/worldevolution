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
        update(player);
    }

    public void update(Player player) {
        Scoreboard board = player.getScoreboard();
        Objective obj = board.getObjective("crafterteam");
        if (obj == null) return;

        var islandOpt = plugin.islands().byOwner(player.getUniqueId());

        String phaseName = islandOpt.map(i -> plugin.oneBlock().phaseOf(i).name()).orElse("<dark_gray>–");
        String blocks = islandOpt.map(i -> "<white>" + i.broken()
                        + " <dark_gray>/ <white>" + plugin.oneBlock().phaseOf(i).blocksRequired())
                .orElse("<dark_gray>–");
        String level = islandOpt.map(i -> "<white>" + i.level()).orElse("<dark_gray>–");
        String rank = de.crafterteam.core.api.CrafterAPI.ranks()
                .map(r -> r.rankName(player.getUniqueId()))
                .orElse("<white>Spieler");
        String coins = de.crafterteam.core.api.CrafterAPI.economy()
                .map(eco -> "<white>" + eco.format(eco.cachedBalance(player.getUniqueId())))
                .orElse("<dark_gray>–");

        List<String> lines = List.of(
                "",
                "<accent><bold>ᴅᴇɪɴ ᴘʀᴏꜰɪʟ</bold></accent>",
                " <primary>✦ <gray>Rang <dark_gray>» " + rank,
                " <primary>✦ <gray>Stufe <dark_gray>» " + Progression.of(islandOpt).name(),
                " <primary>✦ <gray>Coins <dark_gray>» " + coins,
                " <primary>✦ <gray>Kristalle <dark_gray>» <light_purple>❖ "
                        + plugin.boosters().crystalsOf(player.getUniqueId()),
                " ",
                "<accent><bold>ᴅᴇɪɴᴇ ɪɴꜱᴇʟ</bold></accent>",
                " <primary>✦ <gray>Phase <dark_gray>» " + phaseName,
                " <primary>✦ <gray>Blöcke <dark_gray>» " + blocks,
                " <primary>✦ <gray>Level <dark_gray>» " + level,
                "  ",
                plugin.getConfig().getString("scoreboard.footer", "<gray>play.crafterteam.de")
        );

        // Feste unsichtbare Einträge, Anzeige per customName – kein Flackern
        for (int i = 0; i < lines.size(); i++) {
            String entry = "§" + Integer.toHexString(i) + "§r";
            var score = obj.getScore(entry);
            score.setScore(lines.size() - i);
            score.customName(Text.mm(lines.get(i)));
        }
    }
}
