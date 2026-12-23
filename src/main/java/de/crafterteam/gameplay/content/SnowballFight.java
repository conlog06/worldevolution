package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.title.Title;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * ☃ Schneeballschlacht im Kolosseum ({@code /schneeballschlacht}): Team Rot gegen Team Blau,
 * jeder Treffer = 1 Punkt, wer zuerst {@code minigames.snowball-target} Punkte hat (oder nach 3 Minuten vorne liegt), gewinnt.
 */
public final class SnowballFight implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Features features;
    private boolean signup, running;
    private final Set<UUID> players = new LinkedHashSet<>();
    private final Map<UUID, Boolean> team = new HashMap<>(); // true = rot
    private int red, blue;
    private BukkitTask task;
    private long end;

    public SnowballFight(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private Arena arena() {
        return features.get(Arena.class);
    }

    private void open(Player p) {
        if (signup || running) { p.sendMessage(Text.prefixed("<error>Läuft schon – <yellow>/schneeballschlacht beitreten")); return; }
        Arena a = arena();
        if (a == null || !a.reserve("snowball")) { p.sendMessage(Text.prefixed("<error>Das Kolosseum ist belegt.")); return; }
        signup = true;
        players.clear();
        players.add(p.getUniqueId());
        plugin.getServer().broadcast(Text.prefixed("<white><bold>☃ SCHNEEBALLSCHLACHT</bold> <gray>im Kolosseum – Start in 45 s! "
                + "<click:run_command:'/schneeballschlacht beitreten'><green><bold>[Mitmachen]</bold></green></click>"));
        plugin.getServer().getScheduler().runTaskLater(plugin, this::start, 20L * 45);
    }

    private void start() {
        signup = false;
        players.removeIf(u -> plugin.getServer().getPlayer(u) == null);
        if (players.size() < 2) {
            plugin.getServer().broadcast(Text.prefixed("<gray>Schneeballschlacht abgesagt – zu wenige Spieler."));
            arena().release("snowball");
            return;
        }
        // Inventare zuerst sichern – wer nicht gesichert werden kann, spielt nicht mit
        players.removeIf(u -> !SafeInventory.store(plugin.getServer().getPlayer(u)));
        if (players.size() < 2) {
            players.forEach(u -> SafeInventory.restore(plugin.getServer().getPlayer(u)));
            players.clear();
            arena().release("snowball");
            return;
        }
        Location c = arena().center();
        List<UUID> list = new ArrayList<>(players);
        java.util.Collections.shuffle(list);
        red = blue = 0;
        for (int i = 0; i < list.size(); i++) {
            Player p = plugin.getServer().getPlayer(list.get(i));
            boolean isRed = i % 2 == 0;
            team.put(p.getUniqueId(), isRed);
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(c.clone().add(isRed ? -10 : 10, 0.2, (i / 2) * 2 - list.size() / 2.0));
            p.getInventory().setHelmet(new ItemStack(isRed ? Material.RED_WOOL : Material.BLUE_WOOL));
            p.getInventory().addItem(new ItemStack(Material.SNOWBALL, 16), new ItemStack(Material.SNOWBALL, 16));
            p.showTitle(Title.title(Text.mm(isRed ? "<red><bold>TEAM ROT" : "<blue><bold>TEAM BLAU"), Text.mm("<gray>Triff die Gegner mit Schneebällen!")));
        }
        running = true;
        end = System.currentTimeMillis() + 180_000;
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    private void tick() {
        int target = plugin.getConfig().getInt("minigames.snowball-target", 30);
        if (red >= target || blue >= target || System.currentTimeMillis() > end || players.size() < 2) { finish(); return; }
        long left = (end - System.currentTimeMillis()) / 1000;
        for (UUID u : players) {
            Player p = plugin.getServer().getPlayer(u);
            if (p == null) continue;
            p.sendActionBar(Text.mm("<red>Rot " + red + " <dark_gray>: <blue>" + blue + " Blau <gray>· Ziel " + target + " · " + left + " s"));
            if (left % 8 == 0 && !p.getInventory().containsAtLeast(new ItemStack(Material.SNOWBALL), 32)) p.getInventory().addItem(new ItemStack(Material.SNOWBALL, 8));
        }
    }

    @EventHandler
    public void onHit(ProjectileHitEvent e) {
        if (!running || !(e.getEntity() instanceof Snowball s) || !(s.getShooter() instanceof Player shooter)) return;
        if (!(e.getHitEntity() instanceof Player victim)) return;
        Boolean ts = team.get(shooter.getUniqueId()), tv = team.get(victim.getUniqueId());
        if (ts == null || tv == null || ts.equals(tv) || !players.contains(victim.getUniqueId())) return;
        if (ts) red++; else blue++;
        features.store().add(shooter.getUniqueId(), "snowball:hits", 1);
        victim.setVelocity(s.getVelocity().normalize().multiply(0.6).setY(0.35));
        victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1, 0), 25, 0.3, 0.5, 0.3, 0.05);
        shooter.playSound(shooter.getLocation(), org.bukkit.Sound.ENTITY_ARROW_HIT_PLAYER, 0.8f, 1.6f);
    }

    private void finish() {
        running = false;
        if (task != null) task.cancel();
        Boolean winRed = red == blue ? null : red > blue;
        long prize = plugin.getConfig().getLong("minigames.snowball-prize", 500);
        for (UUID u : List.copyOf(players)) {
            Player p = plugin.getServer().getPlayer(u);
            if (p == null) continue;
            SafeInventory.restore(p);
            p.teleport(arena().spectatorPoint());
            if (winRed != null && winRed.equals(team.get(u))) {
                CrafterAPI.economy().ifPresent(ec -> ec.deposit(u, prize));
                features.store().add(u, "snowball:wins", 1);
            }
        }
        plugin.getServer().broadcast(Text.prefixed("<white>☃ Schneeballschlacht vorbei: <red>Rot " + red + " <dark_gray>: <blue>" + blue + " Blau <gray>– "
                + (winRed == null ? "Unentschieden!" : (winRed ? "<red>Team Rot" : "<blue>Team Blau") + " <gray>gewinnt! (+" + prize + " Coins je Spieler)")));
        players.clear();
        team.clear();
        arena().release("snowball");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        if (players.remove(u)) {
            if (running) SafeInventory.restore(e.getPlayer());
        }
    }

    @Override
    public void disable() {
        if (running) finish();
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "schneeballschlacht", List.of("schneeball", "snowball"), "Schneeballschlacht im Kolosseum (Rot gegen Blau)", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            if (sub.equals("beitreten") || sub.equals("join")) {
                if (!signup) { p.sendMessage(Text.prefixed("<gray>Keine Anmeldung offen – <yellow>/schneeballschlacht start")); return; }
                if (players.add(p.getUniqueId())) plugin.getServer().broadcast(Text.prefixed("<white>☃ " + p.getName() + " <gray>macht mit (" + players.size() + ")"));
            } else if (sub.equals("start")) open(p);
            else p.sendMessage(Text.prefixed("<white>☃ Schneeballschlacht <gray>– <yellow>/schneeballschlacht start <gray>· <yellow>beitreten <gray>· Siege <white>"
                    + features.store().getLong(p.getUniqueId(), "snowball:wins") + " <gray>· Treffer <white>" + features.store().getLong(p.getUniqueId(), "snowball:hits")));
        });
    }
}
