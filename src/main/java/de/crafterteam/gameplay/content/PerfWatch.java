package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 📉 Performance-Wächter: prüft alle 30 s TPS/MSPT; bei Einbrüchen bekommen Admins (crafterteam.perf.alert) und Discord
 * eine Warnung mit dem vollsten Chunk. {@code /perf} zeigt Welten, Entities und die Top-Chunks (zum Hinteleportieren).
 */
public final class PerfWatch implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;
    private int low;
    private long lastAlert;

    public PerfWatch(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::check, 20L * 60, 20L * 30);
    }

    private record Hot(World world, int x, int z, int count, String top) {}

    private List<Hot> hottest(int n) {
        List<Hot> l = new ArrayList<>();
        for (World w : plugin.getServer().getWorlds()) {
            for (Chunk c : w.getLoadedChunks()) {
                Entity[] es = c.getEntities();
                if (es.length < 25) continue;
                Map<EntityType, Integer> m = new EnumMap<>(EntityType.class);
                for (Entity e : es) m.merge(e.getType(), 1, Integer::sum);
                var top = m.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
                l.add(new Hot(w, c.getX(), c.getZ(), es.length, top.getKey().name().toLowerCase(Locale.ROOT) + " ×" + top.getValue()));
            }
        }
        l.sort(Comparator.comparingInt(Hot::count).reversed());
        return l.size() > n ? l.subList(0, n) : l;
    }

    private void check() {
        double tps = plugin.getServer().getTPS()[0];
        double limit = plugin.getConfig().getDouble("perf.tps-warn", 16);
        low = tps < limit ? low + 1 : 0;
        if (low < 2 || System.currentTimeMillis() - lastAlert < 10 * 60_000L) return;
        lastAlert = System.currentTimeMillis();
        List<Hot> hot = hottest(1);
        String where = hot.isEmpty() ? "kein auffälliger Chunk" : hot.getFirst().world().getName() + " Chunk " + hot.getFirst().x() + "/" + hot.getFirst().z()
                + " (" + hot.getFirst().count() + " Entities, meist " + hot.getFirst().top() + ")";
        String msg = String.format(Locale.ROOT, "TPS %.1f, MSPT %.1f – %s", tps, plugin.getServer().getAverageTickTime(), where);
        for (Player p : plugin.getServer().getOnlinePlayers())
            if (p.hasPermission("crafterteam.perf.alert")) p.sendMessage(Text.prefixed("<red>📉 Lag-Warnung: <white>" + msg + " <click:run_command:'/perf'><aqua>[Details]</aqua></click>"));
        plugin.getLogger().warning("Lag-Warnung: " + msg);
        Discord.post(features, "mieten", "📉 Lag-Warnung", msg, 0xE74C3C);
    }

    @Override
    public void commands(Commands r) {
        Cmd.register(r, "perf", List.of("lag", "performance"), "Performance-Übersicht (Admin)", "crafterteam.perf.alert", (s, a) -> {
            double[] t = plugin.getServer().getTPS();
            s.sendMessage(Text.mm(String.format(Locale.ROOT, "<gold><bold>📉 Performance</bold> <gray>TPS <white>%.1f / %.1f / %.1f <gray>· MSPT <white>%.1f",
                    Math.min(20, t[0]), Math.min(20, t[1]), Math.min(20, t[2]), plugin.getServer().getAverageTickTime())));
            Runtime rt = Runtime.getRuntime();
            s.sendMessage(Text.mm("<gray>RAM: <white>" + (rt.totalMemory() - rt.freeMemory()) / 1048576 + " / " + rt.maxMemory() / 1048576 + " MB"));
            for (World w : plugin.getServer().getWorlds())
                s.sendMessage(Text.mm("<gray>• <white>" + w.getName() + " <gray>Chunks <white>" + w.getLoadedChunks().length + " <gray>· Entities <white>"
                        + w.getEntityCount() + " <gray>· Spieler <white>" + w.getPlayerCount()));
            s.sendMessage(Text.mm("<gray>3D-NPCs aktiv: <white>" + de.crafterteam.gameplay.npc.ModelNpcs.liveCount()));
            LagGuard lg = plugin.features().get(LagGuard.class);
            if (lg != null && lg.throttledChunks() > 0) s.sendMessage(Text.mm("<yellow>⚡ Redstone gedrosselt in <white>" + lg.throttledChunks() + "</white> Chunk(s)"));
            List<Hot> hot = hottest(5);
            if (hot.isEmpty()) s.sendMessage(Text.mm("<green>Keine vollen Chunks (≥25 Entities)."));
            for (Hot h : hot) {
                int bx = h.x() * 16 + 8, bz = h.z() * 16 + 8;
                s.sendMessage(Text.mm("<yellow>⚠ <white>" + h.world().getName() + " " + h.x() + "/" + h.z() + " <gray>– " + h.count() + " Entities (" + h.top() + ") "
                        + "<click:run_command:'/execute in " + h.world().getKey() + " run tp @s " + bx + " ~ " + bz + "'><aqua>[TP]</aqua></click>"));
            }
        });
    }
}
