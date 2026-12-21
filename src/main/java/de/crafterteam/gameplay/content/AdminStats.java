package de.crafterteam.gameplay.content;

import de.crafterteam.gameplay.GameplayPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 📊 Admin-Statistik fürs Dashboard: Spieler online (alle 5 Min., 7 Tage), Coins im Umlauf, beliebteste Befehle/Features.
 * Abruf über {@code /api/admin?admin=<web-api.admin-token>}.
 */
public final class AdminStats implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;
    private final File file;

    public AdminStats(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.file = new File(plugin.getDataFolder(), "stats/online.csv");
    }

    @Override
    public void enable() {
        file.getParentFile().mkdirs();
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::sample, 20L * 60, 20L * 300);
    }

    private void sample() {
        int online = plugin.getServer().getOnlinePlayers().size();
        long now = System.currentTimeMillis();
        // Befehls-Nutzung sichern
        for (var e : Cmd.USAGE.entrySet()) {
            long n = e.getValue().getAndSet(0);
            if (n > 0) features.store().addGlobal("usage:" + e.getKey(), n);
        }
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<String> lines = file.exists() ? new ArrayList<>(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) : new ArrayList<>();
                lines.add(now + "," + online);
                int keep = 7 * 24 * 12;
                if (lines.size() > keep) lines = lines.subList(lines.size() - keep, lines.size());
                Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
            } catch (IOException e) {
                plugin.getLogger().fine("stats: " + e.getMessage());
            }
        });
    }

    /** JSON für /api/admin */
    public String json() {
        StringBuilder sb = new StringBuilder("{\"online\":[");
        try {
            if (file.exists()) {
                boolean first = true;
                for (String l : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                    String[] p = l.split(",");
                    if (p.length < 2) continue;
                    if (!first) sb.append(',');
                    first = false;
                    sb.append('[').append(p[0]).append(',').append(p[1]).append(']');
                }
            }
        } catch (IOException ignored) { }
        sb.append("],\"now\":").append(plugin.getServer().getOnlinePlayers().size());
        long[] coins = de.crafterteam.core.api.CrafterAPI.database().query("select coalesce(sum(balance),0), count(*) from ct_wallets",
                rs -> rs.next() ? new long[]{rs.getLong(1), rs.getLong(2)} : new long[2]).exceptionally(e -> new long[2]).join();
        sb.append(",\"coins\":").append(coins[0]).append(",\"wallets\":").append(coins[1]);
        Map<String, Long> usage = new TreeMap<>();
        for (var e : features.store().globalsWithPrefix("usage:").entrySet()) {
            try { usage.put(e.getKey().substring(6), Long.parseLong(e.getValue())); } catch (NumberFormatException ignored) { }
        }
        for (var e : Cmd.USAGE.entrySet()) usage.merge(e.getKey(), e.getValue().get(), Long::sum);
        sb.append(",\"usage\":{");
        boolean first = true;
        for (var e : usage.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(25).toList()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(e.getKey().replace("\"", "")).append("\":").append(e.getValue());
        }
        return sb.append("}}").toString();
    }
}
