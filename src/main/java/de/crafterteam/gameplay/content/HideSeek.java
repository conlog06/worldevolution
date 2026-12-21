package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 🙈 Verstecken in der Stadt ({@code /verstecken}): ein Sucher, alle anderen verstecken sich im Umkreis um den Brunnen.
 * Wer gefunden (geschlagen) wird, sucht mit. Wer am Ende noch versteckt ist, gewinnt.
 */
public final class HideSeek implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Features features;
    private boolean signup, hiding, seeking;
    private final Set<UUID> players = new LinkedHashSet<>(), seekers = new LinkedHashSet<>();
    private BukkitTask task;
    private long endAt;

    public HideSeek(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private Location center() {
        Hub hub = features.get(Hub.class);
        World w = hub != null && hub.active() ? hub.world() : null;
        if (w == null) return null;
        double x = plugin.getConfig().getDouble("minigames.hide-x", 0.5), z = plugin.getConfig().getDouble("minigames.hide-z", 0.5);
        return new Location(w, x, w.getHighestBlockYAt((int) Math.floor(x), (int) Math.floor(z)) + 1, z);
    }

    private int radius() {
        return plugin.getConfig().getInt("minigames.hide-radius", 120);
    }

    @Override
    public void enable() {
        Hub hub = features.get(Hub.class);
        if (hub != null) hub.allowDamage(e -> seeking && e instanceof EntityDamageByEntityEvent be
                && be.getDamager() instanceof Player d && be.getEntity() instanceof Player v
                && seekers.contains(d.getUniqueId()) && players.contains(v.getUniqueId()) && !seekers.contains(v.getUniqueId()));
    }

    private void broadcast(String mm) {
        for (UUID u : players) { Player p = plugin.getServer().getPlayer(u); if (p != null) p.sendMessage(Text.prefixed(mm)); }
    }

    private void open(Player p) {
        if (signup || hiding || seeking) { p.sendMessage(Text.prefixed("<error>Es läuft schon eine Runde.")); return; }
        if (center() == null) return;
        signup = true;
        players.clear();
        seekers.clear();
        players.add(p.getUniqueId());
        plugin.getServer().broadcast(Text.prefixed("<green><bold>🙈 VERSTECKEN IN DER STADT</bold> <gray>– Start in 60 s! <click:run_command:'/verstecken beitreten'><green><bold>[Mitmachen]</bold></green></click>"));
        plugin.getServer().getScheduler().runTaskLater(plugin, this::start, 20L * 60);
    }

    private void start() {
        signup = false;
        players.removeIf(u -> plugin.getServer().getPlayer(u) == null);
        if (players.size() < plugin.getConfig().getInt("minigames.hide-min-players", 3)) {
            plugin.getServer().broadcast(Text.prefixed("<gray>Verstecken abgesagt – zu wenige Spieler."));
            players.clear();
            return;
        }
        List<UUID> l = new ArrayList<>(players);
        UUID first = l.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(l.size()));
        seekers.add(first);
        Location c = center();
        for (UUID u : players) {
            Player p = plugin.getServer().getPlayer(u);
            p.teleport(c);
            if (seekers.contains(u)) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 60, 0, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * 60, 10, false, false));
                p.showTitle(Title.title(Text.mm("<red><bold>Du suchst!"), Text.mm("<gray>In 60 s geht's los")));
            } else p.showTitle(Title.title(Text.mm("<green><bold>Versteck dich!"), Text.mm("<gray>60 s · max. " + radius() + " Blöcke vom Brunnen")));
        }
        hiding = true;
        broadcast("<gray>Sucher: <red>" + plugin.getServer().getPlayer(first).getName());
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            hiding = false;
            seeking = true;
            endAt = System.currentTimeMillis() + plugin.getConfig().getLong("minigames.hide-seconds", 300) * 1000L;
            broadcast("<red><bold>Die Suche beginnt!</bold> <gray>Sucher schlagen gefundene Spieler.");
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        }, 20L * 60);
    }

    private void tick() {
        Location c = center();
        long left = endAt - System.currentTimeMillis();
        int hidden = 0;
        for (UUID u : List.copyOf(players)) {
            Player p = plugin.getServer().getPlayer(u);
            if (p == null) { players.remove(u); seekers.remove(u); continue; }
            boolean seeker = seekers.contains(u);
            if (!seeker) hidden++;
            p.sendActionBar(Text.mm((seeker ? "<red>Suchen" : "<green>Versteckt") + " <gray>· noch <white>" + left / 1000 + " s <gray>· versteckt: <white>"
                    + (players.size() - seekers.size())));
            if (c != null && p.getWorld().equals(c.getWorld()) && Math.hypot(p.getX() - c.getX(), p.getZ() - c.getZ()) > radius()) {
                p.teleport(c);
                p.sendMessage(Text.prefixed("<error>Zu weit weg – zurück zum Brunnen!"));
            }
            // letzte 30 s: Versteckte leuchten
            if (!seeker && left < 30_000) p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 40, 0, false, false));
        }
        if (hidden == 0 || left <= 0 || seekers.isEmpty()) end();
    }

    @EventHandler
    public void onHit(EntityDamageByEntityEvent e) {
        if (!seeking || !(e.getDamager() instanceof Player d) || !(e.getEntity() instanceof Player v)) return;
        if (!seekers.contains(d.getUniqueId()) || !players.contains(v.getUniqueId()) || seekers.contains(v.getUniqueId())) return;
        e.setCancelled(true);
        seekers.add(v.getUniqueId());
        features.store().add(d.getUniqueId(), "verstecken:gefunden", 1);
        CrafterAPI.economy().ifPresent(eco -> eco.deposit(d.getUniqueId(), plugin.getConfig().getLong("minigames.hide-coins-per-find", 150)));
        v.showTitle(Title.title(Text.mm("<red><bold>Gefunden!"), Text.mm("<gray>Jetzt suchst du mit")));
        broadcast("<red>" + d.getName() + " <gray>hat <white>" + v.getName() + " <gray>gefunden!");
    }

    private void end() {
        seeking = false;
        if (task != null) task.cancel();
        List<String> winners = new ArrayList<>();
        long prize = plugin.getConfig().getLong("minigames.hide-prize", 1000);
        for (UUID u : players) {
            if (seekers.contains(u)) continue;
            Player p = plugin.getServer().getPlayer(u);
            if (p == null) continue;
            winners.add(p.getName());
            features.store().add(u, "verstecken:wins", 1);
            CrafterAPI.economy().ifPresent(eco -> eco.deposit(u, prize));
        }
        plugin.getServer().broadcast(Text.prefixed(winners.isEmpty() ? "<green>🙈 Verstecken: <gray>Alle wurden gefunden – die Sucher gewinnen!"
                : "<green>🙈 Verstecken: <white>" + String.join(", ", winners) + " <gray>blieben unentdeckt! <gold>+" + prize + " Coins"));
        players.clear();
        seekers.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        players.remove(e.getPlayer().getUniqueId());
        seekers.remove(e.getPlayer().getUniqueId());
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "verstecken", List.of("hideandseek", "versteckspiel"), "Verstecken in der Stadt", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            if (sub.equals("beitreten") || sub.equals("join")) {
                if (!signup) { p.sendMessage(Text.prefixed("<gray>Keine Anmeldung offen – <yellow>/verstecken start")); return; }
                if (players.add(p.getUniqueId())) plugin.getServer().broadcast(Text.prefixed("<green>🙈 <white>" + p.getName() + " <gray>spielt mit (" + players.size() + ")"));
            } else if (sub.equals("start")) open(p);
            else p.sendMessage(Text.prefixed("<green>🙈 Verstecken <gray>– <yellow>/verstecken start <gray>· <yellow>beitreten"));
        });
    }
}
