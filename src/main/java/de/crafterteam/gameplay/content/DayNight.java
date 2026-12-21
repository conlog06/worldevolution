package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Light;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 🌙 Tag & Nacht in der Spawn-Stadt: Straßenlaternen gehen abends an (Licht-Punkte, mit {@code /laterne} setzen),
 * Bewohner gehen nachts heim, Nachtwächter laufen Streife (siehe {@link Citizens}). Optional echte Uhrzeit (Europe/Berlin).
 */
public final class DayNight implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;
    private Boolean lit;

    public DayNight(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private World world() {
        Hub hub = features.get(Hub.class);
        return hub != null && hub.active() ? hub.world() : null;
    }

    private List<int[]> lamps() {
        List<int[]> l = new ArrayList<>();
        for (String s : features.store().global("daynight:lamps", "").split("\\|")) {
            String[] p = s.split(";");
            if (p.length == 3) try { l.add(new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])}); } catch (NumberFormatException ignored) { }
        }
        return l;
    }

    private void save(List<int[]> l) {
        features.store().setGlobal("daynight:lamps", String.join("|", l.stream().map(a -> a[0] + ";" + a[1] + ";" + a[2]).toList()));
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L * 10, 20L * 10);
    }

    private void tick() {
        World w = world();
        if (w == null) return;
        if (plugin.getConfig().getBoolean("daynight.realtime", false)) {
            // 0:00 = 18000 Ticks, 6:00 = 0
            LocalTime now = LocalTime.now(ZoneId.of("Europe/Berlin"));
            long ticks = (long) (((now.toSecondOfDay() / 3600.0) - 6 + 24) % 24 * 1000);
            w.setTime(ticks);
        }
        boolean night = Citizens.night(w) || (w.getTime() >= 12300 && w.getTime() < 23500);
        if (lit != null && lit == night) return;
        lit = night;
        for (int[] a : lamps()) {
            if (!w.isChunkLoaded(a[0] >> 4, a[2] >> 4)) continue;
            set(w.getBlockAt(a[0], a[1], a[2]), night);
        }
    }

    private void set(Block b, boolean on) {
        if (on && b.getType().isAir()) {
            b.setType(Material.LIGHT, false);
            if (b.getBlockData() instanceof Light l) {
                l.setLevel(15);
                b.setBlockData(l, false);
            }
        } else if (!on && b.getType() == Material.LIGHT) b.setType(Material.AIR, false);
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "laterne", List.of("lamp", "strassenlaterne"), "Straßenlaternen der Spawn-Stadt (Admin)", (p, a) -> {
            if (!p.hasPermission("crafterteam.daynight.admin")) { p.sendMessage(Text.prefixed("<error>Keine Berechtigung.")); return; }
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            List<int[]> l = lamps();
            switch (sub) {
                case "setzen", "add" -> {
                    Block target = p.getTargetBlockExact(6);
                    if (target == null) { p.sendMessage(Text.prefixed("<error>Schau auf die Laterne (max. 6 Blöcke).")); return; }
                    Block air = target.getRelative(org.bukkit.block.BlockFace.DOWN).getType().isAir() ? target.getRelative(org.bukkit.block.BlockFace.DOWN)
                            : target.getRelative(org.bukkit.block.BlockFace.UP);
                    l.add(new int[]{air.getX(), air.getY(), air.getZ()});
                    save(l);
                    lit = null;
                    p.sendMessage(Text.prefixed("<success>Licht-Punkt gesetzt (" + l.size() + " insgesamt)."));
                }
                case "entfernen", "remove" -> {
                    int before = l.size();
                    l.removeIf(x -> p.getLocation().distanceSquared(new org.bukkit.Location(p.getWorld(), x[0], x[1], x[2])) < 25);
                    save(l);
                    set(p.getWorld().getBlockAt(p.getLocation()), false);
                    p.sendMessage(Text.prefixed("<gray>" + (before - l.size()) + " Licht-Punkt(e) in 5 Blöcken entfernt."));
                }
                case "nacht", "tag" -> {
                    p.getWorld().setTime(sub.equals("nacht") ? 14000 : 1000);
                    p.sendMessage(Text.prefixed("<gray>Zeit gesetzt."));
                }
                default -> p.sendMessage(Text.prefixed("<gray>/laterne setzen <dark_gray>(auf Laterne schauen) <gray>· entfernen · nacht · tag — "
                        + l.size() + " Licht-Punkte"));
            }
        });
    }
}
