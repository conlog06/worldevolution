package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 🏝 Insel-Extras:
 * <ul>
 *   <li>⭐ <b>Insel des Monats</b> ({@code /inselvote}): Inseln besuchen & 1–5 Sterne geben, Monatssieger bekommt Belohnung & Warp</li>
 *   <li>🌴 <b>Insel-Stil</b> ({@code /inselstil}): Biom (Wüste, Schnee, Pilz …), Wetter & Tageszeit der eigenen Insel</li>
 * </ul>
 * Inseln werden über ihren Raster-Index angesprochen (funktioniert auch, wenn der Besitzer offline ist).
 */
public final class IslandExtras implements Feature, Listener {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private final GameplayPlugin plugin;
    private final Features features;

    public IslandExtras(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private static String month() {
        LocalDate d = LocalDate.now(ZONE);
        return d.getYear() + "-" + d.getMonthValue();
    }

    private static String prevMonth() {
        LocalDate d = LocalDate.now(ZONE).minusMonths(1);
        return d.getYear() + "-" + d.getMonthValue();
    }

    /** Raster-Index der Insel an dieser Position (-1 = keine) */
    private int gridAt(Location l) {
        int sp = plugin.spacing();
        int gx = Math.round(l.getBlockX() / (float) sp), gz = Math.round(l.getBlockZ() / (float) sp);
        if (gx < 0 || gz < 0 || gx >= 1000) return -1;
        return gz * 1000 + gx;
    }

    private Island loaded(int grid) {
        int sp = plugin.spacing();
        return plugin.islands().byCenter((grid % 1000) * sp, (grid / 1000) * sp).orElse(null);
    }

    private Location home(int grid) {
        int sp = plugin.spacing();
        return new Location(plugin.islandWorld(), (grid % 1000) * sp + 0.5, plugin.islandY() + 1, (grid / 1000) * sp + 0.5);
    }

    /* ═══════════ Insel des Monats ═══════════ */

    @Override
    public void enable() {
        // Monatswechsel prüfen (stündlich)
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::checkMonth, 20L * 30, 20L * 3600);
    }

    private void checkMonth() {
        String prev = prevMonth();
        if (features.store().global("isotm:done", "").equals(prev)) return;
        features.store().setGlobal("isotm:done", prev);
        String prefix = "isvote:" + prev + ":";
        int best = -1;
        double bestScore = 0;
        int minVotes = plugin.getConfig().getInt("island-extras.min-votes", 3);
        for (var en : features.store().globalsWithPrefix(prefix).entrySet()) {
            String[] v = en.getValue().split(";");
            if (v.length < 2) continue;
            long sum = Long.parseLong(v[0]), cnt = Long.parseLong(v[1]);
            if (cnt < minVotes) continue;
            double score = sum / (double) cnt + Math.log10(cnt); // Schnitt + etwas Bonus für viele Stimmen
            if (score > bestScore) { bestScore = score; best = Integer.parseInt(en.getKey().substring(prefix.length())); }
        }
        if (best < 0) return;
        String owner = features.store().global("isowner:" + best, "");
        features.store().setGlobal("isotm:winner", best + ";" + owner + ";" + prev);
        long prize = plugin.getConfig().getLong("island-extras.prize", 100_000);
        if (!owner.isBlank()) CrafterAPI.economy().ifPresent(e -> e.deposit(UUID.fromString(owner), prize));
        String name = owner.isBlank() ? "?" : de.crafterteam.core.util.Names.of(UUID.fromString(owner));
        plugin.getServer().broadcast(Text.prefixed("<gold>⭐ Insel des Monats: <white>" + name + "</white>! <gray>(+" + String.format("%,d", prize)
                + " ⛁) <click:run_command:'/inselvote besuchen'><yellow>[Besuchen]</yellow></click>"));
    }

    private void vote(Player p, int stars) {
        if (!p.getWorld().equals(plugin.islandWorld())) { p.sendMessage(Text.prefixed("<error>Stell dich auf die Insel, die du bewerten willst.")); return; }
        int grid = gridAt(p.getLocation());
        Island is = grid < 0 ? null : loaded(grid);
        var own = plugin.islands().byOwner(p.getUniqueId()).orElse(null);
        if (grid < 0 || (own != null && own.gridIndex() == grid) || (is != null && is.canFarm(p.getUniqueId()))) {
            p.sendMessage(Text.prefixed("<error>Deine eigene Insel kannst du nicht bewerten."));
            return;
        }
        String m = month();
        String mine = "isvoted:" + m + ":" + grid;
        if (features.store().getLong(p.getUniqueId(), mine) > 0) { p.sendMessage(Text.prefixed("<gray>Du hast diese Insel diesen Monat schon bewertet.")); return; }
        features.store().set(p.getUniqueId(), mine, Integer.toString(stars));
        String key = "isvote:" + m + ":" + grid;
        String[] v = features.store().global(key, "0;0").split(";");
        long sum = Long.parseLong(v[0]) + stars, cnt = Long.parseLong(v[1]) + 1;
        features.store().setGlobal(key, sum + ";" + cnt);
        if (is != null) features.store().setGlobal("isowner:" + grid, is.owner().toString());
        p.sendMessage(Text.prefixed("<gold>⭐ ".repeat(1) + "<white>Danke! <gray>Du gibst dieser Insel " + "★".repeat(stars) + "☆".repeat(5 - stars)));
        if (is != null) {
            Player o = plugin.getServer().getPlayer(is.owner());
            if (o != null) o.sendMessage(Text.prefixed("<gold>⭐ " + p.getName() + " hat deine Insel mit " + stars + " Sternen bewertet!"));
        }
    }

    private void top(Player p) {
        String prefix = "isvote:" + month() + ":";
        p.sendMessage(Text.prefixed("<gold>⭐ Insel des Monats – aktueller Stand:"));
        features.store().globalsWithPrefix(prefix).entrySet().stream()
                .map(en -> {
                    String[] v = en.getValue().split(";");
                    long sum = Long.parseLong(v[0]), cnt = Long.parseLong(v[1]);
                    return Map.entry(en.getKey().substring(prefix.length()), new double[]{sum / (double) Math.max(1, cnt), cnt});
                })
                .sorted((a, b) -> Double.compare(b.getValue()[0] + Math.log10(b.getValue()[1]), a.getValue()[0] + Math.log10(a.getValue()[1])))
                .limit(5).forEach(en -> {
                    String owner = features.store().global("isowner:" + en.getKey(), "");
                    String name = owner.isBlank() ? "?" : de.crafterteam.core.util.Names.of(UUID.fromString(owner));
                    p.sendMessage(Text.mm(String.format(Locale.ROOT, "  <dark_gray>• <white>%s <gold>%.1f ★ <gray>(%d Stimmen)", name, en.getValue()[0], (long) en.getValue()[1])));
                });
        String w = features.store().global("isotm:winner", "");
        if (!w.isBlank()) {
            String[] v = w.split(";");
            String name = v.length > 1 && !v[1].isBlank() ? de.crafterteam.core.util.Names.of(UUID.fromString(v[1])) : "?";
            p.sendMessage(Text.mm("<gray>Letzter Sieger: <gold>" + name + " <click:run_command:'/inselvote besuchen'><yellow>[Besuchen]</yellow></click>"));
        }
    }

    /* ═══════════ Insel-Stil ═══════════ */

    private record Style(String label, Material icon, Biome biome) {}

    private static final List<Style> BIOMES = List.of(
            new Style("Ebene", Material.GRASS_BLOCK, Biome.PLAINS), new Style("Wüste", Material.SAND, Biome.DESERT),
            new Style("Schnee", Material.SNOW_BLOCK, Biome.SNOWY_PLAINS), new Style("Dschungel", Material.JUNGLE_LOG, Biome.JUNGLE),
            new Style("Pilzinsel", Material.MYCELIUM, Biome.MUSHROOM_FIELDS), new Style("Kirschhain", Material.CHERRY_LOG, Biome.CHERRY_GROVE),
            new Style("Savanne", Material.ACACIA_LOG, Biome.SAVANNA), new Style("Sumpf", Material.LILY_PAD, Biome.SWAMP),
            new Style("Ozean-Riff", Material.BRAIN_CORAL_BLOCK, Biome.WARM_OCEAN));

    private void setBiome(Player p, Island is, Style st) {
        World w = plugin.islandWorld();
        int r = plugin.getConfig().getInt("island-extras.biome-radius", 96);
        int cx = is.centerX(plugin.spacing()), cz = is.centerZ(plugin.spacing());
        int y0 = Math.max(w.getMinHeight(), plugin.islandY() - 64), y1 = Math.min(w.getMaxHeight() - 1, plugin.islandY() + 120);
        AtomicInteger col = new AtomicInteger(-r);
        p.sendMessage(Text.prefixed("<gray>Biom wird gesetzt…"));
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            for (int n = 0; n < 4 && col.get() <= r; n++) {
                int x = cx + col.getAndAdd(4);
                for (int z = cz - r; z <= cz + r; z += 4)
                    for (int y = y0; y <= y1; y += 4) w.setBiome(x, y, z, st.biome());
            }
            if (col.get() > r) {
                task.cancel();
                features.store().setGlobal("isbiome:" + is.gridIndex(), st.label());
                p.sendMessage(Text.prefixed("<success>🌴 Biom „" + st.label() + "“ gesetzt! <gray>Sichtbar nach erneutem Betreten der Insel (z. B. /is home)."));
            }
        }, 1L, 1L);
    }

    private final class StyleMenu extends Menu {
        private final Island is;

        StyleMenu(Player p, Island is) {
            super(p, "<green><bold>🌴 Insel-Stil", 5);
            this.is = is;
        }

        @Override
        protected void build() {
            border();
            long cost = plugin.price(plugin.getConfig().getLong("island-extras.biome-cost", 25_000));
            String cur = features.store().global("isbiome:" + is.gridIndex(), "Ebene");
            int slot = 10;
            for (Style st : BIOMES) {
                if (slot % 9 == 8) slot += 2;
                boolean active = st.label().equals(cur);
                button(slot++, ItemBuilder.of(st.icon()).glow(active).name((active ? "<green>✔ " : "<white>") + st.label())
                        .lore(active ? "<gray>aktiv" : "<gray>Preis <dark_gray>» <gold>" + String.format("%,d", cost) + " ⛁", "", "<primary>▶ Biom setzen").build(), e -> {
                    if (active) return;
                    if (!CrafterAPI.economy().map(ec -> ec.withdraw(viewer.getUniqueId(), cost)).orElse(false)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
                    viewer.closeInventory();
                    setBiome(viewer, is, st);
                });
            }
            String weather = features.store().global("isweather:" + is.gridIndex(), "");
            button(29, ItemBuilder.of(weather.equals("regen") ? Material.WATER_BUCKET : Material.SUNFLOWER).name("<aqua>Wetter: <white>" + (weather.isBlank() ? "normal" : weather))
                    .lore("<gray>Alle auf deiner Insel sehen dieses Wetter", "", "<primary>▶ Umschalten").build(), e -> {
                features.store().setGlobal("isweather:" + is.gridIndex(), switch (weather) { case "" -> "klar"; case "klar" -> "regen"; default -> ""; });
                apply(viewer);
                refresh();
            });
            String time = features.store().global("istime:" + is.gridIndex(), "");
            button(33, ItemBuilder.of(Material.CLOCK).name("<gold>Tageszeit: <white>" + (time.isBlank() ? "normal" : time))
                    .lore("<gray>Alle auf deiner Insel sehen diese Zeit", "", "<primary>▶ Umschalten").build(), e -> {
                features.store().setGlobal("istime:" + is.gridIndex(), switch (time) { case "" -> "tag"; case "tag" -> "abend"; case "abend" -> "nacht"; default -> ""; });
                apply(viewer);
                refresh();
            });
            closeButton(40);
            fill();
        }
    }

    /** Wetter & Zeit der Insel, auf der der Spieler steht */
    private void apply(Player p) {
        if (!p.getWorld().equals(plugin.islandWorld())) return;
        int grid = gridAt(p.getLocation());
        if (grid >= 0) {
            Island is = loaded(grid);
            if (is != null && features.store().global("isowner:" + grid, "").isBlank()) features.store().setGlobal("isowner:" + grid, is.owner().toString());
        }
        String weather = grid < 0 ? "" : features.store().global("isweather:" + grid, "");
        String time = grid < 0 ? "" : features.store().global("istime:" + grid, "");
        switch (weather) {
            case "klar" -> p.setPlayerWeather(WeatherType.CLEAR);
            case "regen" -> p.setPlayerWeather(WeatherType.DOWNFALL);
            default -> p.resetPlayerWeather();
        }
        switch (time) {
            case "tag" -> p.setPlayerTime(6000, false);
            case "abend" -> p.setPlayerTime(12500, false);
            case "nacht" -> p.setPlayerTime(18000, false);
            default -> p.resetPlayerTime();
        }
    }

    @Override
    public void onLoaded(Player p) { apply(p); }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getBlockX() >> 4 == e.getTo().getBlockX() >> 4 && e.getFrom().getBlockZ() >> 4 == e.getTo().getBlockZ() >> 4) return;
        if (!e.getTo().getWorld().equals(plugin.islandWorld())) return;
        if (gridAt(e.getFrom()) != gridAt(e.getTo())) apply(e.getPlayer());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        if (e.getPlayer().getWorld().equals(plugin.islandWorld())) plugin.getServer().getScheduler().runTaskLater(plugin, () -> apply(e.getPlayer()), 5L);
        else if (e.getFrom().equals(plugin.islandWorld())) { e.getPlayer().resetPlayerWeather(); e.getPlayer().resetPlayerTime(); }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "inselvote", List.of("inseldesmonats", "isvote"), "Insel des Monats: Inseln bewerten (1–5) & Rangliste", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            if (sub.matches("[1-5]")) { vote(p, Integer.parseInt(sub)); return; }
            if (sub.equals("besuchen")) {
                String w = features.store().global("isotm:winner", "");
                if (w.isBlank()) { p.sendMessage(Text.prefixed("<gray>Noch keine Insel des Monats.")); return; }
                p.teleportAsync(home(Integer.parseInt(w.split(";")[0])));
                return;
            }
            if (sub.equals("top")) { top(p); return; }
            p.sendMessage(Text.prefixed("<gold>⭐ Insel des Monats <gray>– auf einer fremden Insel: <yellow>/inselvote 1-5 <gray>· <yellow>/inselvote top <gray>· <yellow>/inselvote besuchen"));
            if (p.getWorld().equals(plugin.islandWorld()) && gridAt(p.getLocation()) >= 0)
                p.sendMessage(Text.mm("<gray>Diese Insel bewerten: " + "<click:run_command:'/inselvote 1'><yellow>[1★]</yellow></click> <click:run_command:'/inselvote 2'><yellow>[2★]</yellow></click> "
                        + "<click:run_command:'/inselvote 3'><yellow>[3★]</yellow></click> <click:run_command:'/inselvote 4'><yellow>[4★]</yellow></click> <click:run_command:'/inselvote 5'><gold>[5★]</gold></click>"));
        });
        Cmd.player(r, "inselstil", List.of("inselbiom", "islandstyle"), "Biom, Wetter & Tageszeit deiner Insel", (p, a) -> {
            Island is = plugin.islands().byOwner(p.getUniqueId()).orElse(null);
            if (is == null || !is.owner().equals(p.getUniqueId()) || !is.skyUnlocked()) { p.sendMessage(Text.prefixed("<error>Nur der Insel-Besitzer (Skyblock).")); return; }
            features.store().setGlobal("isowner:" + is.gridIndex(), is.owner().toString());
            new StyleMenu(p, is).open();
        });
    }
}
