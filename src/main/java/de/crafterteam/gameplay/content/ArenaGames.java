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
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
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
import java.util.concurrent.ThreadLocalRandom;

/**
 * ❄ Spleef & 🎯 Bogenschießen im Kolosseum.
 * Spleef: Schnee-Plattform über der Arena, Schaufeln, wer runterfällt ist raus – der Letzte gewinnt ({@code /spleef}).
 * Bogenschießen: 60 Sekunden, Zielscheiben tauchen rund um die Arena auf ({@code /bogenschiessen}). Ranglisten über Store.
 */
public final class ArenaGames implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Features features;

    // Spleef
    private boolean spleefSignup, spleefRunning;
    private final Set<UUID> spleefers = new LinkedHashSet<>();
    private final List<Block> platform = new ArrayList<>();
    private int floorY;
    private BukkitTask spleefTask;

    // Bogenschießen
    private UUID archer;
    private int score;
    private final List<Block> targets = new ArrayList<>();
    private BukkitTask archeryTask;

    public ArenaGames(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private Arena arena() {
        return features.get(Arena.class);
    }

    @Override
    public void enable() {
        Hub hub = features.get(Hub.class);
        if (hub != null) hub.allowBuild((p, l) -> spleefRunning && spleefers.contains(p.getUniqueId())
                && l.getBlock().getType() == Material.SNOW_BLOCK && platform.contains(l.getBlock()));
    }

    private boolean saveInv(Player p) {
        return SafeInventory.store(p);
    }

    private void restoreInv(Player p) {
        SafeInventory.restore(p);
    }

    /* ── Spleef ─────────────────────────────────── */

    private void spleefOpen(Player p) {
        Arena a = arena();
        if (spleefSignup || spleefRunning) { p.sendMessage(Text.prefixed("<error>Spleef läuft schon – <yellow>/spleef beitreten")); return; }
        if (a == null || !a.reserve("spleef")) { p.sendMessage(Text.prefixed("<error>Das Kolosseum ist belegt.")); return; }
        spleefSignup = true;
        spleefers.clear();
        spleefers.add(p.getUniqueId());
        plugin.getServer().broadcast(Text.prefixed("<aqua><bold>❄ SPLEEF</bold> <gray>im Kolosseum – Start in 45 s! <click:run_command:'/spleef beitreten'><green><bold>[Mitmachen]</bold></green></click>"));
        plugin.getServer().getScheduler().runTaskLater(plugin, this::spleefStart, 20L * 45);
    }

    private void spleefStart() {
        spleefSignup = false;
        Arena a = arena();
        spleefers.removeIf(u -> plugin.getServer().getPlayer(u) == null);
        if (spleefers.size() < 2) {
            plugin.getServer().broadcast(Text.prefixed("<gray>Spleef abgesagt – zu wenige Spieler."));
            a.release("spleef");
            return;
        }
        spleefers.removeIf(u -> !saveInv(plugin.getServer().getPlayer(u)));
        if (spleefers.size() < 2) {
            spleefers.forEach(u -> restoreInv(plugin.getServer().getPlayer(u)));
            spleefers.clear();
            a.release("spleef");
            return;
        }
        Location c = a.center();
        World w = c.getWorld();
        floorY = c.getBlockY() + plugin.getConfig().getInt("minigames.spleef-height", 6);
        int rad = plugin.getConfig().getInt("minigames.spleef-radius", 11);
        platform.clear();
        for (int dx = -rad; dx <= rad; dx++) for (int dz = -rad; dz <= rad; dz++) {
            if (dx * dx + dz * dz > rad * rad) continue;
            Block b = w.getBlockAt(c.getBlockX() + dx, floorY, c.getBlockZ() + dz);
            if (!b.getType().isAir()) continue;
            b.setType(Material.SNOW_BLOCK, false);
            platform.add(b);
        }
        int i = 0;
        for (UUID u : spleefers) {
            Player p = plugin.getServer().getPlayer(u);
            double ang = 2 * Math.PI * i++ / spleefers.size();
            Location l = new Location(w, c.getBlockX() + 0.5 + Math.cos(ang) * (rad - 3), floorY + 1, c.getBlockZ() + 0.5 + Math.sin(ang) * (rad - 3));
            l.setYaw((float) Math.toDegrees(Math.atan2(-(c.getX() - l.getX()), c.getZ() - l.getZ())));
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(l);
            p.getInventory().addItem(ItemBuilder.of(Material.DIAMOND_SHOVEL).name("<aqua>Spleef-Schaufel").build());
            p.showTitle(Title.title(Text.mm("<aqua><bold>SPLEEF"), Text.mm("<gray>Grab den anderen den Boden weg!")));
        }
        spleefRunning = true;
        spleefTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::spleefTick, 10L, 5L);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> { if (spleefRunning) spleefEnd(null); }, 20L * 240);
    }

    private void spleefTick() {
        for (UUID u : List.copyOf(spleefers)) {
            Player p = plugin.getServer().getPlayer(u);
            if (p == null || p.getLocation().getY() < floorY - 1.5) {
                spleefers.remove(u);
                if (p != null) {
                    restoreInv(p);
                    p.teleport(arena().spectatorPoint());
                    plugin.getServer().broadcast(Text.prefixed("<aqua>❄ <white>" + p.getName() + " <gray>ist raus! (" + spleefers.size() + " übrig)"));
                }
            }
        }
        if (spleefers.size() <= 1) spleefEnd(spleefers.isEmpty() ? null : spleefers.iterator().next());
    }

    private void spleefEnd(UUID winner) {
        spleefRunning = false;
        if (spleefTask != null) spleefTask.cancel();
        for (Block b : platform) if (b.getType() == Material.SNOW_BLOCK) b.setType(Material.AIR, false);
        platform.clear();
        for (UUID u : List.copyOf(spleefers)) {
            Player p = plugin.getServer().getPlayer(u);
            if (p != null) { restoreInv(p); p.teleport(arena().spectatorPoint()); }
        }
        spleefers.clear();
        arena().release("spleef");
        if (winner == null) return;
        Player p = plugin.getServer().getPlayer(winner);
        long prize = plugin.getConfig().getLong("minigames.spleef-prize", 750);
        CrafterAPI.economy().ifPresent(e -> e.deposit(winner, prize));
        features.store().add(winner, "spleef:wins", 1);
        plugin.getServer().broadcast(Text.prefixed("<aqua><bold>❄ " + (p == null ? "?" : p.getName()) + " gewinnt Spleef!</bold> <gray>(+" + prize + " Coins)"));
    }

    /* ── Bogenschießen ──────────────────────────── */

    private void archeryStart(Player p) {
        Arena a = arena();
        if (archer != null) { p.sendMessage(Text.prefixed("<error>Gerade schießt jemand – gleich nochmal.")); return; }
        if (a == null || !a.reserve("archery")) { p.sendMessage(Text.prefixed("<error>Das Kolosseum ist belegt.")); return; }
        if (!saveInv(p)) {
            a.release("archery");
            p.sendMessage(Text.prefixed("<error>Dein Inventar konnte nicht gesichert werden – bitte melde das dem Team."));
            return;
        }
        archer = p.getUniqueId();
        score = 0;
        Location c = a.center();
        p.teleport(c.clone().add(0, 0.1, 0));
        p.getInventory().addItem(ItemBuilder.of(Material.BOW).name("<gold>Wettkampfbogen").build(), new ItemStack(Material.ARROW, 64), new ItemStack(Material.ARROW, 64));
        for (int i = 0; i < 4; i++) spawnTarget();
        p.showTitle(Title.title(Text.mm("<gold><bold>🎯 60 Sekunden!"), Text.mm("<gray>Triff so viele Zielscheiben wie möglich")));
        long end = System.currentTimeMillis() + 60_000;
        archeryTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            Player x = plugin.getServer().getPlayer(archer);
            long left = end - System.currentTimeMillis();
            if (x == null || left <= 0) { archeryEnd(); return; }
            x.sendActionBar(Text.mm("<gold>🎯 " + score + " Punkte <gray>· noch " + left / 1000 + " s"));
        }, 10L, 10L);
    }

    private void spawnTarget() {
        Location c = arena().center();
        World w = c.getWorld();
        for (int tries = 0; tries < 20; tries++) {
            double ang = ThreadLocalRandom.current().nextDouble() * Math.PI * 2;
            double r = 12 + ThreadLocalRandom.current().nextDouble() * 8;
            Block b = w.getBlockAt((int) Math.floor(c.getX() + Math.cos(ang) * r), c.getBlockY() + 1 + ThreadLocalRandom.current().nextInt(6),
                    (int) Math.floor(c.getZ() + Math.sin(ang) * r));
            if (!b.getType().isAir()) continue;
            b.setType(Material.TARGET, false);
            targets.add(b);
            return;
        }
    }

    @EventHandler
    public void onHit(ProjectileHitEvent e) {
        if (archer == null || !(e.getEntity() instanceof Arrow arrow) || e.getHitBlock() == null) return;
        if (!(arrow.getShooter() instanceof Player p) || !p.getUniqueId().equals(archer)) return;
        Block b = e.getHitBlock();
        arrow.remove();
        if (!targets.remove(b)) return;
        b.setType(Material.AIR, false);
        double dist = p.getLocation().distance(b.getLocation());
        int pts = dist > 17 ? 3 : dist > 13 ? 2 : 1;
        score += pts;
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ARROW_HIT_PLAYER, 1f, 1.2f + pts * 0.1f);
        p.sendActionBar(Text.mm("<green>+" + pts + " <gold>🎯 " + score));
        spawnTarget();
    }

    private void archeryEnd() {
        if (archeryTask != null) archeryTask.cancel();
        for (Block b : targets) if (b.getType() == Material.TARGET) b.setType(Material.AIR, false);
        targets.clear();
        Player p = plugin.getServer().getPlayer(archer);
        UUID u = archer;
        archer = null;
        arena().release("archery");
        if (p == null) return;
        restoreInv(p);
        p.teleport(arena().spectatorPoint());
        long best = features.store().getLong(u, "bogen:best");
        if (score > best) features.store().set(u, "bogen:best", Integer.toString(score));
        String[] rec = features.store().global("bogen:rec", "0|-").split("\\|");
        boolean record = score > Long.parseLong(rec[0]);
        if (record) features.store().setGlobal("bogen:rec", score + "|" + p.getName());
        long coins = (long) score * plugin.getConfig().getLong("minigames.archery-coins-per-point", 15);
        CrafterAPI.economy().ifPresent(e -> e.deposit(u, coins));
        p.sendMessage(Text.prefixed("<gold>🎯 " + score + " Punkte <gray>(Bestwert " + Math.max(best, score) + ") <gold>+" + coins + " Coins"));
        if (record) plugin.getServer().broadcast(Text.prefixed("<gold>🎯 Neuer Bogenschieß-Rekord: <white>" + p.getName() + " – " + score + " Punkte!"));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        // Spleef: Schnee abbauen ohne Drops
        if (spleefRunning && spleefers.contains(e.getPlayer().getUniqueId()) && platform.contains(e.getBlock())) {
            e.setCancelled(false);
            e.setDropItems(false);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        if ((spleefers.remove(u) && spleefRunning) || u.equals(archer)) restoreInv(e.getPlayer());
        if (u.equals(archer)) archeryEnd();
    }

    public void disable() {
        if (spleefRunning) spleefEnd(null);
        if (archer != null) archeryEnd();
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "spleef", List.of(), "Spleef im Kolosseum", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            if (sub.equals("beitreten") || sub.equals("join")) {
                if (!spleefSignup) { p.sendMessage(Text.prefixed("<gray>Keine Anmeldung offen – starte eine mit <yellow>/spleef start")); return; }
                if (spleefers.add(p.getUniqueId())) plugin.getServer().broadcast(Text.prefixed("<aqua>❄ <white>" + p.getName() + " <gray>spielt mit (" + spleefers.size() + ")"));
            } else if (sub.equals("start")) spleefOpen(p);
            else p.sendMessage(Text.prefixed("<aqua>❄ Spleef <gray>– <yellow>/spleef start <gray>· <yellow>/spleef beitreten <gray>· Siege: <white>"
                    + features.store().getLong(p.getUniqueId(), "spleef:wins")));
        });
        Cmd.player(r, "bogenschiessen", List.of("bogen", "archery", "schiessstand"), "Bogenschießen im Kolosseum (60 s)", (p, a) -> {
            if (a.length > 0 && a[0].equalsIgnoreCase("top")) {
                String[] rec = features.store().global("bogen:rec", "0|-").split("\\|");
                p.sendMessage(Text.prefixed("<gold>🎯 Rekord: <white>" + rec[0] + " Punkte von " + rec[1] + " <gray>· dein Bestwert: <white>"
                        + features.store().getLong(p.getUniqueId(), "bogen:best")));
                return;
            }
            archeryStart(p);
        });
    }
}
