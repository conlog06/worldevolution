package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 💾 Automatische Backups: jede Nacht (Standard 04:00 Berlin) alle Tabellen mit den Präfixen aus {@code backups.prefixes}
 * als CSV in ein ZIP unter {@code plugins/WorldEvolution/backups/} – plus die Mietflächen-Snapshots. Die letzten N bleiben.
 * Sofort: {@code /webackup}.
 */
public final class Backups implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;
    private volatile boolean running;

    public Backups(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            LocalDateTime now = LocalDateTime.now(ZoneId.of("Europe/Berlin"));
            int hour = plugin.getConfig().getInt("backups.hour", 4);
            String today = now.toLocalDate().toString();
            if (now.getHour() == hour && !today.equals(features.store().global("backup:last", ""))) {
                features.store().setGlobal("backup:last", today);
                run(null);
            }
        }, 20L * 60, 20L * 60 * 5);
    }

    private static String csv(Object o) {
        if (o == null) return "";
        String s = o.toString();
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    public void run(org.bukkit.command.CommandSender who) {
        if (running) { if (who != null) who.sendMessage(Text.prefixed("<error>Backup läuft schon.")); return; }
        running = true;
        List<String> prefixes = plugin.getConfig().getStringList("backups.prefixes");
        if (prefixes.isEmpty()) prefixes = List.of("we_", "ct_", "ls_");
        List<String> pf = prefixes;
        CrafterAPI.database().query("show tables", rs -> {
            List<String> t = new ArrayList<>();
            while (rs.next()) t.add(rs.getString(1));
            return t;
        }).thenAcceptAsync(tables -> {
            File dir = new File(plugin.getDataFolder(), "backups");
            dir.mkdirs();
            String stamp = LocalDateTime.now(ZoneId.of("Europe/Berlin")).format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm"));
            File tmp = new File(dir, "backup-" + stamp + ".zip.part");
            int n = 0;
            try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(tmp))) {
                for (String table : tables) {
                    if (pf.stream().noneMatch(table::startsWith) || !table.matches("[A-Za-z0-9_]+")) continue;
                    String data = CrafterAPI.database().query("select * from " + table, rs -> {
                        StringBuilder sb = new StringBuilder();
                        var md = rs.getMetaData();
                        int cols = md.getColumnCount();
                        for (int i = 1; i <= cols; i++) sb.append(i > 1 ? "," : "").append(md.getColumnName(i));
                        sb.append('\n');
                        while (rs.next()) {
                            for (int i = 1; i <= cols; i++) sb.append(i > 1 ? "," : "").append(csv(rs.getObject(i)));
                            sb.append('\n');
                        }
                        return sb.toString();
                    }).join();
                    zip.putNextEntry(new ZipEntry("db/" + table + ".csv"));
                    zip.write(data.getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                    n++;
                }
                File snaps = new File(plugin.getDataFolder(), "rentals");
                File[] files = snaps.listFiles();
                if (files != null) for (File f : files) {
                    if (!f.isFile()) continue;
                    zip.putNextEntry(new ZipEntry("rental-snapshots/" + f.getName()));
                    zip.write(Files.readAllBytes(f.toPath()));
                    zip.closeEntry();
                }
            } catch (IOException | RuntimeException e) {
                plugin.getLogger().warning("Backup fehlgeschlagen: " + e.getMessage());
                running = false;
                tmp.delete();
                if (who != null) who.sendMessage(Text.prefixed("<error>Backup fehlgeschlagen: " + e.getMessage()));
                return;
            }
            File done = new File(dir, "backup-" + stamp + ".zip");
            try {
                Files.move(tmp.toPath(), done.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                plugin.getLogger().warning("Backup: " + e.getMessage());
            }
            // alte löschen
            int keep = Math.max(1, plugin.getConfig().getInt("backups.keep", 14));
            File[] all = dir.listFiles((d, name) -> name.startsWith("backup-") && name.endsWith(".zip"));
            if (all != null && all.length > keep) {
                Arrays.sort(all, Comparator.comparing(File::getName));
                for (int i = 0; i < all.length - keep; i++) all[i].delete();
            }
            running = false;
            String msg = "Backup erstellt: " + done.getName() + " (" + n + " Tabellen, " + done.length() / 1024 + " KB)";
            plugin.getLogger().info(msg);
            if (who != null) who.sendMessage(Text.prefixed("<success>" + msg));
        }).exceptionally(e -> {
            running = false;
            plugin.getLogger().warning("Backup: " + e.getMessage());
            return null;
        });
    }

    @Override
    public void commands(Commands r) {
        Cmd.register(r, "webackup", List.of(), "Sofort ein Backup erstellen", "crafterteam.backup.admin", (s, a) -> {
            s.sendMessage(Text.prefixed("<gray>Backup läuft …"));
            run(s);
        });
    }
}
