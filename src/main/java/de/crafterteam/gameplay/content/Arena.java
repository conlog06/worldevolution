package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ⚔ Kolosseum in der Spawn-Stadt:
 * <ul>
 *   <li>{@code /duell <spieler> [einsatz]} – 1-gegen-1 mit eigener Ausrüstung, nichts geht verloren, Sieger bekommt den Topf</li>
 *   <li>{@code /arena wellen} – bis zu 4 Spieler gegen immer stärkere Monster-Wellen (Belohnung pro Welle, Rekord)</li>
 *   <li>Zuschauer auf den Rängen, Rangliste, Clan-Punkte</li>
 * </ul>
 */
public final class Arena implements Feature, Listener {

    private enum Mode { NONE, DUEL, WAVES, TEAM }

    /** Clan-Krieg: Team je Spieler (0 = A, 1 = B) */
    private final Map<UUID, Integer> teamOf = new java.util.HashMap<>();
    private java.util.function.IntConsumer teamCallback;

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey mobKey;

    private Mode mode = Mode.NONE;
    private boolean countdown;
    private final Set<UUID> fighters = new LinkedHashSet<>();
    private final Set<UUID> alive = new LinkedHashSet<>();
    private final Map<UUID, Location> returnTo = new HashMap<>();
    private final Set<UUID> teleporting = ConcurrentHashMap.newKeySet();
    private long stake;
    private int wave;
    private final Set<UUID> mobs = new LinkedHashSet<>();
    private BukkitTask ticker;
    /** offene Duell-Anfragen: Ziel → (Herausforderer, Einsatz, Ablauf) */
    private final Map<UUID, Object[]> requests = new ConcurrentHashMap<>();
    /** Wellen-Lobby (15 s zum Beitreten) */
    private final Set<UUID> lobby = new LinkedHashSet<>();
    /** Rückmeldung an das Turnier (Sieger, Verlierer) */
    private java.util.function.BiConsumer<Player, Player> duelCallback;
    private BukkitTask lobbyTask;

    public Arena(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.mobKey = new NamespacedKey(plugin, "arena_mob");
    }

    /* ── Orte ─────────────────────────────────────── */

    private World world() {
        String name = plugin.getConfig().getString("arena.world", "");
        if (name != null && !name.isBlank()) return plugin.getServer().getWorld(name);
        Hub hub = features.get(Hub.class);
        return hub != null && hub.active() ? hub.world() : null;
    }

    private Location point(String key, String def) {
        World w = world();
        if (w == null) return null;
        String v = features.store().global("arena:" + key, "");
        if (v.isBlank()) v = plugin.getConfig().getString("arena." + key, def);
        String[] p = v.split(";");
        try {
            return new Location(w, Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                    p.length > 3 ? Float.parseFloat(p[3]) : 0, p.length > 4 ? Float.parseFloat(p[4]) : 0);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public Location center() { return point("center", "248.5;71;123.5"); }
    private Location spawnA() { return point("spawn-a", "226.5;71;123.5;-90;0"); }
    private Location spawnB() { return point("spawn-b", "270.5;71;123.5;90;0"); }
    public Location spectatorPoint() { return spectator(); }

    private Location spectator() { return point("spectator", "248.5;86;159.5;180;10"); }

    private double radius() {
        return plugin.getConfig().getDouble("arena.radius", 34);
    }

    public boolean available() {
        return world() != null && center() != null;
    }

    private boolean inArena(Location l) {
        Location c = center();
        return c != null && l.getWorld() != null && l.getWorld().equals(c.getWorld())
                && Math.hypot(l.getX() - c.getX(), l.getZ() - c.getZ()) <= radius() && Math.abs(l.getY() - c.getY()) < 25;
    }

    public boolean isFighter(Entity e) {
        return e instanceof Player p && alive.contains(p.getUniqueId()) && mode != Mode.NONE;
    }

    private boolean isMob(Entity e) {
        return e != null && e.getPersistentDataContainer().has(mobKey);
    }

    /* ── Schaden (von der Spawn-Stadt gefragt) ────── */

    /** true = dieser Schaden ist ein Kolosseum-Kampf und darf passieren */
    public boolean allowDamage(EntityDamageEvent e) {
        if (mode == Mode.NONE || countdown) return false;
        Entity victim = e.getEntity();
        Entity damager = e instanceof EntityDamageByEntityEvent be ? source(be.getDamager()) : null;
        if (isMob(victim)) return damager == null || isFighter(damager);
        if (!isFighter(victim)) return false;
        if (damager == null) return true; // Feuer, Fall usw. im Kampf
        if (isMob(damager)) return true;
        if (mode == Mode.TEAM) return isFighter(damager) && !java.util.Objects.equals(teamOf.get(damager.getUniqueId()), teamOf.get(victim.getUniqueId()));
        return mode == Mode.DUEL && isFighter(damager) && !damager.equals(victim);
    }

    private Entity source(Entity damager) {
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Entity s) return s;
        return damager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLethal(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !isFighter(p)) return;
        if (e.getFinalDamage() < p.getHealth()) return;
        e.setCancelled(true);
        Player killer = null;
        if (e instanceof EntityDamageByEntityEvent be && source(be.getDamager()) instanceof Player k) killer = k;
        knockedOut(p, killer);
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        if (!isMob(e.getEntity())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        mobs.remove(e.getEntity().getUniqueId());
        if (mode == Mode.WAVES && mobs.isEmpty() && !alive.isEmpty()) waveCleared();
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        // Arena-Monster greifen nur Kämpfer an
        if (isMob(e.getEntity()) && e.getTarget() != null && !isFighter(e.getTarget())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!isFighter(p)) return;
        if (countdown && (e.getFrom().getX() != e.getTo().getX() || e.getFrom().getZ() != e.getTo().getZ())) {
            Location back = e.getFrom().clone();
            back.setYaw(e.getTo().getYaw());
            back.setPitch(e.getTo().getPitch());
            e.setTo(back);
            return;
        }
        if (!inArena(e.getTo())) {
            e.setTo(e.getFrom());
            p.sendActionBar(Text.mm("<red>Du kannst den Kampf nicht verlassen! <gray>(/arena verlassen = aufgeben)"));
        }
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (!isFighter(p) || teleporting.contains(p.getUniqueId())) return;
        if (e.getTo() != null && inArena(e.getTo())) return;
        // /spawn, /home usw. mitten im Kampf = aufgeben
        plugin.getServer().getScheduler().runTask(plugin, () -> knockedOut(p, null));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        requests.remove(u);
        lobby.remove(u);
        if (isFighter(e.getPlayer())) knockedOut(e.getPlayer(), null);
        returnTo.remove(u);
    }

    /* ── Ablauf ───────────────────────────────────── */

    private void tp(Player p, Location l) {
        teleporting.add(p.getUniqueId());
        p.teleportAsync(l).whenComplete((ok, ex) -> teleporting.remove(p.getUniqueId()));
    }

    private void prepare(Player p) {
        returnTo.putIfAbsent(p.getUniqueId(), p.getLocation());
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.setFallDistance(0);
        for (PotionEffect eff : p.getActivePotionEffects()) p.removePotionEffect(eff.getType());
    }

    private void startCountdown(Runnable go) {
        countdown = true;
        int[] n = {5};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            if (mode == Mode.NONE) { task.cancel(); return; }
            for (UUID u : alive) {
                Player p = plugin.getServer().getPlayer(u);
                if (p == null) continue;
                if (n[0] > 0) {
                    p.showTitle(Title.title(Text.mm("<gold><bold>" + n[0]), Text.mm("<gray>Mach dich bereit!"),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ZERO)));
                    p.playSound(Sound.sound(Key.key("minecraft", "block.note_block.hat"), Sound.Source.PLAYER, 1f, 1f));
                } else {
                    p.showTitle(Title.title(Text.mm("<red><bold>KAMPF!"), Text.mm(""),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(1000), Duration.ofMillis(300))));
                    p.playSound(Sound.sound(Key.key("minecraft", "entity.ender_dragon.growl"), Sound.Source.PLAYER, 0.6f, 1.3f));
                }
            }
            if (n[0]-- <= 0) {
                task.cancel();
                countdown = false;
                go.run();
            }
        }, 0L, 20L);
    }

    private void knockedOut(Player p, Player killer) {
        UUID u = p.getUniqueId();
        if (!alive.remove(u)) return;
        prepare(p);
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.05);
        if (mode == Mode.DUEL) {
            Player winner = alive.isEmpty() ? null : plugin.getServer().getPlayer(alive.iterator().next());
            finishDuel(winner, p);
        } else if (mode == Mode.TEAM) {
            p.sendMessage(Text.prefixed("<red>Du bist raus!"));
            if (p.isOnline()) tp(p, spectator());
            long aLeft = alive.stream().filter(x -> teamOf.getOrDefault(x, -1) == 0).count();
            long bLeft = alive.stream().filter(x -> teamOf.getOrDefault(x, -1) == 1).count();
            broadcastHub("<gold>⚔ Clan-Krieg: <white>" + (killer != null ? killer.getName() + " <gray>schaltet <white>" : "") + p.getName()
                    + " <gray>aus – Stand <white>" + aLeft + " : " + bLeft);
            if (aLeft == 0 || bLeft == 0) finishTeam(aLeft > 0 ? 0 : bLeft > 0 ? 1 : -1);
        } else if (mode == Mode.WAVES) {
            p.sendMessage(Text.prefixed("<red>Du bist raus! <gray>Erreicht: Welle <white>" + wave));
            if (p.isOnline()) tp(p, spectator());
            if (alive.isEmpty()) finishWaves();
        }
    }

    private void endAll() {
        for (UUID u : mobs) {
            Entity m = plugin.getServer().getEntity(u);
            if (m != null) m.remove();
        }
        mobs.clear();
        for (UUID u : fighters) {
            Player p = plugin.getServer().getPlayer(u);
            Location back = returnTo.remove(u);
            if (p != null) {
                if (mode == Mode.TEAM) p.setGlowing(false);
                prepare(p);
                tp(p, back != null ? back : spectator());
            }
        }
        fighters.clear();
        alive.clear();
        mode = Mode.NONE;
        duelCallback = null;
        teamOf.clear();
        teamCallback = null;
        countdown = false;
        stake = 0;
        wave = 0;
        if (ticker != null) ticker.cancel();
        ticker = null;
    }

    /* ── Duell ────────────────────────────────────── */

    private void challenge(Player from, Player to, long bet) {
        if (!available()) { from.sendMessage(Text.prefixed("<error>Das Kolosseum ist nicht eingerichtet.")); return; }
        if (from.equals(to)) return;
        if (bet > 0 && !CrafterAPI.economy().map(e -> e.has(from.getUniqueId(), bet)).orElse(false)) {
            from.sendMessage(Text.prefixed("<error>So viele Coins hast du nicht."));
            return;
        }
        requests.put(to.getUniqueId(), new Object[]{from.getUniqueId(), bet, System.currentTimeMillis() + 60_000});
        from.sendMessage(Text.prefixed("<gold>⚔ Herausforderung an <white>" + to.getName() + " <gold>gesendet"
                + (bet > 0 ? " <gray>(Einsatz <yellow>" + String.format("%,d", bet) + "</yellow>)" : "") + "."));
        to.sendMessage(Text.prefixed("<gold>⚔ <white>" + from.getName() + " <gold>fordert dich im Kolosseum heraus"
                + (bet > 0 ? " <gray>– Einsatz <yellow>" + String.format("%,d", bet) + " Coins" : "") + "! "
                + "<click:run_command:'/duell annehmen'><green><bold>[Annehmen]</bold></green></click> "
                + "<click:run_command:'/duell ablehnen'><red>[Ablehnen]</red></click>"));
        de.crafterteam.core.gui.Sfx.play(to, de.crafterteam.core.gui.Sfx.S.ARENA_HORN);
    }

    private void accept(Player p) {
        Object[] req = requests.remove(p.getUniqueId());
        if (req == null || (long) req[2] < System.currentTimeMillis()) {
            p.sendMessage(Text.prefixed("<gray>Keine offene Herausforderung."));
            return;
        }
        Player from = plugin.getServer().getPlayer((UUID) req[0]);
        if (from == null) { p.sendMessage(Text.prefixed("<gray>Der Herausforderer ist offline.")); return; }
        if (mode != Mode.NONE || reservedBy != null) { p.sendMessage(Text.prefixed("<error>Im Kolosseum wird gerade gekämpft – gleich nochmal versuchen (/arena zuschauen).")); return; }
        long bet = (long) req[1];
        if (bet > 0) {
            var eco = CrafterAPI.economy().orElse(null);
            if (eco == null || !eco.withdraw(p.getUniqueId(), bet)) { p.sendMessage(Text.prefixed("<error>Dir fehlen Coins für den Einsatz.")); return; }
            if (!eco.withdraw(from.getUniqueId(), bet)) {
                eco.deposit(p.getUniqueId(), bet);
                p.sendMessage(Text.prefixed("<error>" + from.getName() + " hat nicht mehr genug Coins."));
                return;
            }
        }
        startFight(from, p, bet, null);
    }

    /** Freies Kolosseum? (für das Turnier) */
    public boolean idle() {
        return available() && mode == Mode.NONE && lobbyTask == null && reservedBy == null;
    }

    /** Kolosseum für ein anderes Minispiel (Spleef, Bogenschießen) belegen */
    private volatile String reservedBy;

    public boolean reserve(String who) {
        if (!idle()) return false;
        reservedBy = who;
        return true;
    }

    public void release(String who) {
        if (who.equals(reservedBy)) reservedBy = null;
    }

    /** Turnier-Duell ohne Einsatz – callback(sieger, verlierer); bei Unentschieden entscheidet das Los. */
    public boolean startDuel(Player a, Player b, java.util.function.BiConsumer<Player, Player> callback) {
        if (!idle()) return false;
        startFight(a, b, 0, callback);
        return true;
    }

    private void startFight(Player from, Player p, long bet, java.util.function.BiConsumer<Player, Player> callback) {
        duelCallback = callback;
        mode = Mode.DUEL;
        stake = bet;
        fighters.clear();
        alive.clear();
        fighters.add(from.getUniqueId());
        fighters.add(p.getUniqueId());
        alive.addAll(fighters);
        prepare(from);
        prepare(p);
        tp(from, spawnA());
        tp(p, spawnB());
        broadcastHub("<gold>⚔ Kolosseum: <white>" + from.getName() + " <gray>gegen <white>" + p.getName()
                + (bet > 0 ? " <gray>um <yellow>" + String.format("%,d", bet * 2) + " Coins" : "") + "! "
                + "<click:run_command:'/arena zuschauen'><aqua>[Zuschauen]</aqua></click>");
        startCountdown(() -> { });
        // Sicherheitsnetz: nach 5 Minuten unentschieden
        ticker = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (mode == Mode.DUEL) {
                broadcastHub("<gray>⚔ Unentschieden – Zeit abgelaufen.");
                if (stake > 0) for (UUID u : fighters) CrafterAPI.economy().ifPresent(eco -> eco.deposit(u, stake));
                var cb = duelCallback;
                List<Player> both = new ArrayList<>();
                for (UUID u : fighters) { Player x = plugin.getServer().getPlayer(u); if (x != null) both.add(x); }
                endAll();
                if (cb != null) {
                    java.util.Collections.shuffle(both);
                    cb.accept(both.isEmpty() ? null : both.get(0), both.size() > 1 ? both.get(1) : null);
                }
            }
        }, 20L * 300);
    }

    private void finishDuel(Player winner, Player loser) {
        var store = features.store();
        if (winner != null) {
            long pot = stake * 2;
            long prize = Math.round(pot * 0.95) + plugin.getConfig().getLong("arena.duel-reward", 500);
            CrafterAPI.economy().ifPresent(e -> e.deposit(winner.getUniqueId(), prize));
            store.add(winner.getUniqueId(), "arena:wins", 1);
            winner.showTitle(Title.title(Text.mm("<gold><bold>SIEG!"), Text.mm("<gray>+" + String.format("%,d", prize) + " Coins")));
            de.crafterteam.core.gui.Sfx.play(winner, de.crafterteam.core.gui.Sfx.S.ARENA_WIN);
            de.crafterteam.core.gui.Sfx.at(center(), de.crafterteam.core.gui.Sfx.S.ARENA_CROWD, 60);
            Skills skills = features.get(Skills.class);
            if (skills != null) skills.addXp(winner, Skills.Skill.KAMPF, 120);
            ClanWars cw = features.get(ClanWars.class);
            if (cw != null) cw.addPoints(winner, 50, "Kolosseum-Sieg");
            broadcastHub("<gold>⚔ <white>" + winner.getName() + " <gold>besiegt <white>" + loser.getName() + " <gold>im Kolosseum!");
        }
        if (loser != null && store.loaded(loser.getUniqueId())) store.add(loser.getUniqueId(), "arena:losses", 1);
        if (loser != null) loser.showTitle(Title.title(Text.mm("<red><bold>Niederlage"), Text.mm("<gray>Nächstes Mal!")));
        var cb = duelCallback;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            endAll();
            if (cb != null) cb.accept(winner, loser);
        }, 40L);
    }

    /* ── Clan-Krieg (Team gegen Team) ─────────────── */

    /** Startet Team A gegen Team B. callback(0|1 = Siegerteam, -1 = unentschieden). */
    public boolean startTeamFight(List<Player> a, List<Player> b, String nameA, String nameB, java.util.function.IntConsumer callback) {
        if (!idle() || a.isEmpty() || b.isEmpty()) return false;
        mode = Mode.TEAM;
        stake = 0;
        fighters.clear();
        alive.clear();
        teamOf.clear();
        teamCallback = callback;
        Location sa = spawnA(), sb = spawnB();
        for (int i = 0; i < a.size(); i++) join(a.get(i), 0, sa, i);
        for (int i = 0; i < b.size(); i++) join(b.get(i), 1, sb, i);
        broadcastHub("<gold><bold>⚔ CLAN-KRIEG:</bold> <white>" + nameA + " <gray>(" + a.size() + ") gegen <white>" + nameB + " <gray>(" + b.size() + ")! "
                + "<click:run_command:'/arena zuschauen'><aqua>[Zuschauen]</aqua></click>");
        startCountdown(() -> { });
        ticker = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (mode != Mode.TEAM) return;
            long aLeft = alive.stream().filter(x -> teamOf.getOrDefault(x, -1) == 0).count();
            long bLeft = alive.stream().filter(x -> teamOf.getOrDefault(x, -1) == 1).count();
            finishTeam(aLeft == bLeft ? -1 : aLeft > bLeft ? 0 : 1);
        }, 20L * 420);
        return true;
    }

    private void join(Player p, int team, Location base, int i) {
        fighters.add(p.getUniqueId());
        alive.add(p.getUniqueId());
        teamOf.put(p.getUniqueId(), team);
        prepare(p);
        Location l = base.clone();
        // nebeneinander aufstellen (quer zur Blickrichtung)
        double side = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 2.0;
        double yaw = Math.toRadians(base.getYaw());
        l.add(Math.cos(yaw) * side, 0, Math.sin(yaw) * side);
        tp(p, l);
        p.setGlowing(true);
    }

    private void finishTeam(int winner) {
        var cb = teamCallback;
        for (UUID u : fighters) {
            Player p = plugin.getServer().getPlayer(u);
            if (p == null) continue;
            p.setGlowing(false);
            int t = teamOf.getOrDefault(u, -1);
            if (winner < 0) p.showTitle(Title.title(Text.mm("<yellow><bold>Unentschieden"), Text.mm("<gray>Zeit abgelaufen")));
            else if (t == winner) {
                p.showTitle(Title.title(Text.mm("<gold><bold>SIEG!"), Text.mm("<gray>Dein Clan gewinnt den Krieg")));
                de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.ARENA_WIN);
                features.store().add(u, "clankrieg:wins", 1);
            } else p.showTitle(Title.title(Text.mm("<red><bold>Niederlage"), Text.mm("<gray>Nächstes Mal!")));
        }
        if (winner >= 0) de.crafterteam.core.gui.Sfx.at(center(), de.crafterteam.core.gui.Sfx.S.ARENA_CROWD, 60);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            endAll();
            if (cb != null) cb.accept(winner);
        }, 40L);
    }

    /* ── Wellen ───────────────────────────────────── */

    private void openWaveLobby(Player starter) {
        if (!available()) { starter.sendMessage(Text.prefixed("<error>Das Kolosseum ist nicht eingerichtet.")); return; }
        if (mode != Mode.NONE || lobbyTask != null || reservedBy != null) { starter.sendMessage(Text.prefixed("<error>Das Kolosseum ist gerade belegt.")); return; }
        lobby.clear();
        lobby.add(starter.getUniqueId());
        broadcastHub("<gold>⚔ <white>" + starter.getName() + " <gold>startet die Kolosseum-Wellen in 15 Sekunden! "
                + "<click:run_command:'/arena beitreten'><green><bold>[Mitmachen]</bold></green></click> <gray>(max. 4)");
        lobbyTask = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            lobbyTask = null;
            List<Player> players = new ArrayList<>();
            for (UUID u : lobby) {
                Player p = plugin.getServer().getPlayer(u);
                if (p != null) players.add(p);
            }
            lobby.clear();
            if (players.isEmpty() || mode != Mode.NONE) return;
            startWaves(players);
        }, 20L * 15);
    }

    private void startWaves(List<Player> players) {
        mode = Mode.WAVES;
        wave = 0;
        fighters.clear();
        alive.clear();
        Location c = center();
        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            fighters.add(p.getUniqueId());
            prepare(p);
            double ang = Math.PI * 2 * i / players.size();
            Location l = c.clone().add(Math.cos(ang) * 4, 0, Math.sin(ang) * 4);
            l.setDirection(c.toVector().subtract(l.toVector()).multiply(-1));
            tp(p, l);
        }
        alive.addAll(fighters);
        startCountdown(this::nextWave);
        ticker = plugin.getServer().getScheduler().runTaskTimer(plugin, this::waveTick, 40L, 40L);
    }

    private static final EntityType[][] WAVE_MOBS = {
            {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER},
            {EntityType.ZOMBIE, EntityType.HUSK, EntityType.SKELETON, EntityType.STRAY},
            {EntityType.HUSK, EntityType.STRAY, EntityType.WITCH, EntityType.CAVE_SPIDER},
            {EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.WITCH, EntityType.BOGGED},
            {EntityType.VINDICATOR, EntityType.PIGLIN_BRUTE, EntityType.WITHER_SKELETON, EntityType.BLAZE}};

    private void nextWave() {
        if (mode != Mode.WAVES || alive.isEmpty()) return;
        wave++;
        World w = world();
        Location c = center();
        int count = Math.min(24, 2 + wave + (alive.size() - 1) * 2);
        EntityType[] pool = WAVE_MOBS[Math.min(WAVE_MOBS.length - 1, (wave - 1) / 3)];
        var rng = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            double ang = rng.nextDouble(Math.PI * 2), r = radius() - 6;
            Location l = c.clone().add(Math.cos(ang) * r, 0.2, Math.sin(ang) * r);
            EntityType type = pool[rng.nextInt(pool.length)];
            spawnMob(w, l, type, 1 + (wave - 1) * 0.12);
        }
        if (wave % 5 == 0) {
            spawnMob(w, c.clone().add(0, 0.5, 0), wave >= 15 ? EntityType.RAVAGER : EntityType.IRON_GOLEM, 2 + wave * 0.1);
        }
        for (UUID u : alive) {
            Player p = plugin.getServer().getPlayer(u);
            if (p == null) continue;
            p.showTitle(Title.title(Text.mm("<red><bold>Welle " + wave), Text.mm("<gray>" + count + (wave % 5 == 0 ? " + Champion" : "") + " Gegner"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1500), Duration.ofMillis(400))));
        }
    }

    private void spawnMob(World w, Location l, EntityType type, double strength) {
        Entity e = w.spawnEntity(l, type, org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM, en -> {
            en.getPersistentDataContainer().set(mobKey, PersistentDataType.BYTE, (byte) 1);
            en.setPersistent(false);
            if (en instanceof LivingEntity le) {
                le.setRemoveWhenFarAway(false);
                var hp = le.getAttribute(Attribute.MAX_HEALTH);
                if (hp != null) {
                    hp.setBaseValue(hp.getBaseValue() * strength);
                    le.setHealth(hp.getValue());
                }
                var dmg = le.getAttribute(Attribute.ATTACK_DAMAGE);
                if (dmg != null) dmg.setBaseValue(dmg.getBaseValue() * Math.min(3, 0.8 + strength * 0.4));
                le.setCanPickupItems(false);
            }
            if (en instanceof org.bukkit.entity.IronGolem g) g.setPlayerCreated(false);
        });
        mobs.add(e.getUniqueId());
    }

    private void waveTick() {
        if (mode != Mode.WAVES) return;
        Location c = center();
        List<Player> targets = new ArrayList<>();
        for (UUID u : alive) {
            Player p = plugin.getServer().getPlayer(u);
            if (p != null) targets.add(p);
        }
        for (UUID u : List.copyOf(mobs)) {
            Entity e = plugin.getServer().getEntity(u);
            if (e == null || !e.isValid()) { mobs.remove(u); continue; }
            if (!inArena(e.getLocation())) e.teleport(c);
            if (e instanceof Mob m && !targets.isEmpty() && (m.getTarget() == null || !isFighter(m.getTarget()))) {
                m.setTarget(targets.get(ThreadLocalRandom.current().nextInt(targets.size())));
            }
        }
        if (mobs.isEmpty() && !alive.isEmpty() && !countdown) waveCleared();
    }

    private boolean clearing;

    private void waveCleared() {
        if (clearing) return;
        clearing = true;
        long reward = plugin.getConfig().getLong("arena.wave-reward", 300) * wave;
        for (UUID u : alive) {
            Player p = plugin.getServer().getPlayer(u);
            if (p == null) continue;
            CrafterAPI.economy().ifPresent(e -> e.deposit(u, reward));
            p.sendActionBar(Text.mm("<green>Welle " + wave + " geschafft! <gold>+" + String.format("%,d", reward) + " Coins"));
            p.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"), Sound.Source.PLAYER, 0.7f, 1.2f));
            var hp = p.getAttribute(Attribute.MAX_HEALTH);
            p.setHealth(Math.min(hp == null ? 20 : hp.getValue(), p.getHealth() + 6));
            Skills skills = features.get(Skills.class);
            if (skills != null) skills.addXp(p, Skills.Skill.KAMPF, 15L * wave);
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            clearing = false;
            nextWave();
        }, 60L);
    }

    private void finishWaves() {
        var store = features.store();
        int reached = wave;
        long record = store.globalLong("arena:record");
        for (UUID u : fighters) {
            if (store.loaded(u) && store.getLong(u, "arena:bestwave") < reached) store.set(u, "arena:bestwave", String.valueOf(reached));
        }
        String names = String.join(", ", fighters.stream().map(u -> {
            String n = plugin.getServer().getOfflinePlayer(u).getName();
            return n == null ? "?" : n;
        }).toList());
        if (reached > record) {
            store.setGlobal("arena:record", String.valueOf(reached));
            store.setGlobal("arena:record-by", names);
            broadcastHub("<gold>🏆 NEUER KOLOSSEUM-REKORD: <white>Welle " + reached + " <gray>von <white>" + names + "!");
            Discord.post(features, "rekorde", "🏆 Neuer Kolosseum-Rekord", "Welle " + reached + " – " + names, 0xE67E22);
        } else {
            broadcastHub("<gold>⚔ <white>" + names + " <gray>haben Welle <white>" + reached + " <gray>erreicht.");
        }
        ClanWars cw = features.get(ClanWars.class);
        if (cw != null) for (UUID u : fighters) {
            Player p = plugin.getServer().getPlayer(u);
            if (p != null && reached >= 5) cw.addPoints(p, reached * 10L, "Kolosseum-Wellen");
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, this::endAll, 20L);
    }

    private void broadcastHub(String msg) {
        World w = world();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (w == null || p.getWorld().equals(w)) p.sendMessage(Text.prefixed(msg));
        }
    }

    /* ── Menü & Befehle ───────────────────────────── */

    private final class ArenaMenu extends Menu {
        ArenaMenu(Player viewer) {
            super(viewer, "<red><bold>⚔ Kolosseum</bold></red>", 6);
        }

        @Override
        protected String background() {
            return "arena";
        }

        @Override
        protected void build() {
            border();
            var store = features.store();
            UUID u = viewer.getUniqueId();
            item(22, ItemBuilder.of(Material.NETHERITE_SWORD).name("<red><bold>Kolosseum")
                    .lore("<gray>Status <dark_gray>» " + (mode == Mode.NONE ? "<green>frei" : mode == Mode.DUEL ? "<gold>Duell läuft" : "<gold>Welle " + wave),
                          "", "<gray>Deine Siege <dark_gray>» <white>" + store.getLong(u, "arena:wins"),
                          "<gray>Niederlagen <dark_gray>» <white>" + store.getLong(u, "arena:losses"),
                          "<gray>Beste Welle <dark_gray>» <white>" + store.getLong(u, "arena:bestwave"),
                          "<gray>Rekord <dark_gray>» <gold>" + store.globalLong("arena:record") + " <gray>(" + store.global("arena:record-by", "–") + ")").build());
            button(38, ItemBuilder.of(Material.IRON_SWORD).name("<gold><bold>Duell")
                    .lore("<gray>1 gegen 1 mit deiner Ausrüstung.", "<gray>Nichts geht verloren.", "",
                          "<white>/duell <spieler> [einsatz]", "", "<primary>▶ Spieler wählen").build(), e -> new PickMenu(viewer).open());
            button(40, ItemBuilder.of(Material.ZOMBIE_HEAD).name("<red><bold>Monster-Wellen")
                    .lore("<gray>Bis zu 4 Spieler gegen immer", "<gray>stärkere Wellen – jede Welle gibt Coins.", "",
                          "<primary>▶ Starten (15 s zum Mitmachen)").build(), e -> {
                viewer.closeInventory();
                openWaveLobby(viewer);
            });
            button(42, ItemBuilder.of(Material.SPYGLASS).name("<aqua><bold>Zuschauen")
                    .lore("<gray>Auf die Ränge teleportieren").build(), e -> {
                viewer.closeInventory();
                Location s = spectator();
                if (s != null) viewer.teleportAsync(s);
            });
            button(49, ItemBuilder.of(Material.GOLDEN_HELMET).name("<gold>Rangliste").lore("<gray>/arena top").build(), e -> {
                viewer.closeInventory();
                top(viewer);
            });
            fill();
        }
    }

    private final class PickMenu extends Menu {
        PickMenu(Player viewer) {
            super(viewer, "<gold><bold>Wen herausfordern?", 6);
        }

        @Override
        protected void build() {
            int slot = 0;
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (p.equals(viewer) || slot >= 54) continue;
                var head = ItemBuilder.of(Material.PLAYER_HEAD).name("<white>" + p.getName())
                        .lore("<yellow>Klick <gray>» ohne Einsatz", "<yellow>Shift-Klick <gray>» 1.000 Coins Einsatz").build();
                if (head.getItemMeta() instanceof SkullMeta sm) {
                    sm.setOwningPlayer(p);
                    head.setItemMeta(sm);
                }
                button(slot++, head, e -> {
                    viewer.closeInventory();
                    challenge(viewer, p, e.isShiftClick() ? 1000 : 0);
                });
            }
            if (slot == 0) item(22, ItemBuilder.of(Material.BARRIER).name("<gray>Niemand sonst online").build());
        }
    }

    private void top(Player p) {
        CrafterAPI.database().query("select uuid, cast(v as signed) w from we_data where k = 'arena:wins' order by w desc limit 10", rs -> {
            StringBuilder sb = new StringBuilder("<red><bold>⚔ Kolosseum – meiste Siege</bold></red>");
            int i = 1;
            while (rs.next()) {
                String n = plugin.getServer().getOfflinePlayer(UUID.fromString(rs.getString(1))).getName();
                sb.append("\n<gray>").append(i++).append(". <white>").append(n == null ? "?" : n).append(" <dark_gray>» <gold>").append(rs.getLong(2));
            }
            return sb.toString();
        }).thenAccept(m -> plugin.getServer().getScheduler().runTask(plugin, () -> p.sendMessage(Text.mm(m))));
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "arena", List.of("kolosseum", "colosseum"), "Kolosseum: Duelle & Monster-Wellen", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "" -> new ArenaMenu(p).open();
                case "wellen", "waves" -> openWaveLobby(p);
                case "beitreten", "join" -> {
                    if (lobbyTask == null) { p.sendMessage(Text.prefixed("<gray>Gerade startet keine Runde.")); return; }
                    if (lobby.size() >= 4) { p.sendMessage(Text.prefixed("<error>Schon voll (4).")); return; }
                    lobby.add(p.getUniqueId());
                    p.sendMessage(Text.prefixed("<green>Du bist dabei!"));
                }
                case "zuschauen", "spectate" -> {
                    Location s = spectator();
                    if (s != null) p.teleportAsync(s);
                }
                case "verlassen", "leave" -> {
                    if (isFighter(p)) knockedOut(p, null);
                    else lobby.remove(p.getUniqueId());
                }
                case "top" -> top(p);
                case "setze", "set" -> {
                    if (!p.hasPermission("crafterteam.arena.admin") || a.length < 2) {
                        p.sendMessage(Text.prefixed("<gray>/arena setze <mitte|a|b|zuschauer>"));
                        return;
                    }
                    String key = switch (a[1].toLowerCase(Locale.ROOT)) {
                        case "mitte", "center" -> "center";
                        case "a" -> "spawn-a";
                        case "b" -> "spawn-b";
                        case "zuschauer", "spectator" -> "spectator";
                        default -> null;
                    };
                    if (key == null) return;
                    Location l = p.getLocation();
                    features.store().setGlobal("arena:" + key, String.format(Locale.ROOT, "%.2f;%.2f;%.2f;%.1f;%.1f",
                            l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch()));
                    p.sendMessage(Text.prefixed("<success>Kolosseum-Punkt „" + key + "“ gesetzt."));
                }
                case "stop" -> {
                    if (!p.hasPermission("crafterteam.arena.admin")) return;
                    if (stake > 0) for (UUID u : fighters) CrafterAPI.economy().ifPresent(eco -> eco.deposit(u, stake));
                    endAll();
                    p.sendMessage(Text.prefixed("<success>Kampf beendet."));
                }
                default -> new ArenaMenu(p).open();
            }
        });
        Cmd.player(r, "duell", List.of("duel"), "Spieler im Kolosseum herausfordern", (p, a) -> {
            if (a.length == 0) { new PickMenu(p).open(); return; }
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "annehmen", "accept" -> accept(p);
                case "ablehnen", "deny" -> {
                    Object[] req = requests.remove(p.getUniqueId());
                    if (req != null) {
                        Player from = plugin.getServer().getPlayer((UUID) req[0]);
                        if (from != null) from.sendMessage(Text.prefixed("<gray>" + p.getName() + " hat abgelehnt."));
                    }
                }
                default -> {
                    Player t = plugin.getServer().getPlayerExact(a[0]);
                    if (t == null) { p.sendMessage(Text.prefixed("<error>Spieler nicht online.")); return; }
                    long bet = 0;
                    if (a.length > 1) {
                        try { bet = Math.max(0, Long.parseLong(a[1].replace(".", ""))); } catch (NumberFormatException ignored) { }
                    }
                    challenge(p, t, bet);
                }
            }
        });
    }

    public void disable() {
        if (mode != Mode.NONE) {
            if (stake > 0) for (UUID u : fighters) CrafterAPI.economy().ifPresent(eco -> eco.deposit(u, stake));
            endAll();
        }
    }
}
