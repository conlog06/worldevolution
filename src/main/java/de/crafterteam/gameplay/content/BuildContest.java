package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.VoidGenerator;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 🏗 Bauwettbewerb ({@code /bauwettbewerb}): 2–12 Spieler, ein Thema, zehn Minuten Kreativmodus auf eigenen Flächen,
 * danach bewerten alle die Werke der anderen. Das echte Inventar ist währenddessen gesichert; aus dem Kreativmodus
 * kommt nichts heraus (keine Befehle, kein Fallenlassen, keine Endertruhe, beim Verlassen wird alles ersetzt).
 */
public final class BuildContest implements Feature, Listener {

    private static final int GAP = 64, HALF = 16, Y = 64, TOP = 40, MAX = 12;
    private static final List<String> THEMES = List.of("Burg", "Baumhaus", "Leuchtturm", "Drache", "Schiff", "Bahnhof", "Eisdiele", "Vulkan", "Märchenschloss",
            "Raumstation", "Windmühle", "Dschungeltempel", "Winterdorf", "Freizeitpark", "Unterwasserstadt", "Zauberturm", "Bauernhof", "Rennwagen",
            "Kuchen", "Riesenpilz", "Japanischer Garten", "Piratenbucht", "Bibliothek", "Lieblingstier");
    private static final Set<String> COMMANDS = Set.of("bauwettbewerb", "buildbattle", "msg", "tell", "r", "hilfe");
    private static final Material[] STARS = {Material.RED_CONCRETE, Material.ORANGE_CONCRETE, Material.YELLOW_CONCRETE, Material.LIME_CONCRETE, Material.DIAMOND_BLOCK};

    private enum State { IDLE, SIGNUP, PREPARE, BUILD, VOTE }

    private final GameplayPlugin plugin;
    private final Features features;
    private World world;
    private State state = State.IDLE;
    private final Set<UUID> signup = new java.util.LinkedHashSet<>();
    /** Spieler → Fläche (0 … n); bleibt auch nach dem Verlassen für die Wertung nicht erhalten */
    private final Map<UUID, Integer> plots = new LinkedHashMap<>();
    private final Map<UUID, Location> back = new HashMap<>();
    private final Map<UUID, Map<UUID, Integer>> votes = new HashMap<>();
    private final BossBar bar = BossBar.bossBar(Text.mm("<gold>🏗 Bauwettbewerb"), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
    private String theme = "";
    private long until;
    private List<UUID> order = List.of();
    private int showing;

    public BuildContest(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            world = plugin.ensureGenerator(new WorldCreator(plugin.getConfig().getString("build-contest.world", "crafter_build")).generator(new VoidGenerator()), VoidGenerator.class);
            if (world != null) world.setTime(6000);
        }, 20L * 21);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L * 25, 20L);
    }

    @Override
    public void disable() {
        for (UUID u : List.copyOf(plots.keySet())) out(u);
        plots.clear();
    }

    private Location center(int i) { return new Location(world, i * GAP + 0.5, Y + 1, 0.5); }

    private List<Player> online() {
        List<Player> l = new ArrayList<>();
        for (UUID u : plots.keySet()) { Player p = plugin.getServer().getPlayer(u); if (p != null) l.add(p); }
        return l;
    }

    /* ── Ablauf ── */

    private void open(Player p) {
        if (state != State.IDLE) { p.sendMessage(Text.prefixed("<gray>Es läuft schon ein Bauwettbewerb.")); return; }
        if (world == null) { p.sendMessage(Text.prefixed("<error>Die Bauwelt wird noch vorbereitet, versuch es gleich nochmal.")); return; }
        state = State.SIGNUP;
        until = System.currentTimeMillis() + 60_000;
        signup.clear();
        signup.add(p.getUniqueId());
        plugin.getServer().broadcast(Text.prefixed("<gold><bold>🏗 BAUWETTBEWERB!</bold></gold> <gray>Start in einer Minute.</gray> <click:run_command:'/bauwettbewerb beitreten'><green><bold>[Mitmachen]</bold></green></click>"));
    }

    private boolean ready(Player p) {
        Arena a = features.get(Arena.class);
        return p != null && !p.isDead() && p.getGameMode() == GameMode.SURVIVAL && !SafeInventory.active(p) && (a == null || !a.isFighter(p))
                && !p.getWorld().getName().endsWith(plugin.getConfig().getString("crypt.world", "crafter_crypt"));
    }

    private void prepare() {
        signup.removeIf(u -> !ready(plugin.getServer().getPlayer(u)));
        if (signup.size() < 2) {
            state = State.IDLE;
            plugin.getServer().broadcast(Text.prefixed("<gray>Bauwettbewerb abgesagt – zu wenige Spieler."));
            return;
        }
        state = State.PREPARE;
        List<UUID> group = signup.stream().limit(MAX).toList();
        clear(group.size(), () -> begin(group));
    }

    /** Flächen leeren & neu anlegen, 3 Scheiben pro Tick */
    private void clear(int n, Runnable done) {
        int[] i = {0, -HALF - 1};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            for (int k = 0; k < 3 && i[0] < n; k++) {
                int x = i[1];
                for (int z = -HALF - 1; z <= HALF + 1; z++) {
                    boolean edge = Math.abs(x) == HALF + 1 || Math.abs(z) == HALF + 1;
                    for (int y = Y - 2; y <= Y + TOP + 1; y++) {
                        Material m = y > Y ? Material.AIR : edge ? Material.POLISHED_ANDESITE : y == Y ? Material.GRASS_BLOCK : Material.DIRT;
                        Block b = world.getBlockAt(i[0] * GAP + x, y, z);
                        if (b.getType() != m) b.setType(m, false);
                    }
                }
                if (++i[1] > HALF + 1) { i[1] = -HALF - 1; i[0]++; }
            }
            if (i[0] < n) return;
            task.cancel();
            for (Entity e : world.getEntities()) if (!(e instanceof Player)) e.remove();
            done.run();
        }, 1L, 1L);
    }

    private void begin(List<UUID> group) {
        plots.clear();
        back.clear();
        votes.clear();
        theme = THEMES.get(ThreadLocalRandom.current().nextInt(THEMES.size()));
        for (UUID u : group) {
            Player p = plugin.getServer().getPlayer(u);
            if (!ready(p)) continue;
            p.closeInventory();
            p.leaveVehicle();
            Location from = p.getLocation();
            if (!SafeInventory.store(p)) { p.sendMessage(Text.prefixed("<error>Dein Inventar konnte nicht gesichert werden – bitte melde das dem Team.")); continue; }
            int i = plots.size();
            plots.put(u, i);
            back.put(u, from);
            if (!p.teleport(center(i))) { plots.remove(u); SafeInventory.restore(p); continue; }
            p.setGameMode(GameMode.CREATIVE);
            p.setFlying(true);
            p.showBossBar(bar);
            p.showTitle(Title.title(Text.mm("<gold><bold>" + theme), Text.mm("<gray>Du hast 10 Minuten – viel Spaß!")));
            de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.EVENT_FANFARE);
        }
        if (plots.size() < 2) { abort(); return; }
        until = System.currentTimeMillis() + plugin.getConfig().getLong("build-contest.minutes", 10) * 60_000;
        state = State.BUILD;
    }

    private void abort() {
        online().forEach(p -> p.sendMessage(Text.prefixed("<gray>Bauwettbewerb beendet – zu wenige Spieler.")));
        for (UUID u : List.copyOf(plots.keySet())) out(u);
        plots.clear();
        state = State.IDLE;
    }

    private void tick() {
        long left = until - System.currentTimeMillis();
        switch (state) {
            case SIGNUP -> { if (left <= 0) prepare(); }
            case BUILD -> {
                if (plots.size() < 2) { abort(); return; }
                long total = plugin.getConfig().getLong("build-contest.minutes", 10) * 60_000;
                bar.name(Text.mm("<gold>🏗 Thema:</gold> <white>" + theme + "</white> <gray>" + String.format("%d:%02d", Math.max(0, left) / 60_000, Math.max(0, left) / 1000 % 60)));
                bar.progress((float) Math.clamp(left / (double) total, 0, 1));
                for (Player p : online()) if (!inside(p.getLocation(), plots.get(p.getUniqueId()), 6)) { p.teleport(center(plots.get(p.getUniqueId()))); p.setFlying(true); }
                if (left <= 0) {
                    state = State.VOTE;
                    order = new ArrayList<>(plots.keySet());
                    Collections.shuffle(order);
                    showing = -1;
                    until = 0;
                    next();
                }
            }
            case VOTE -> {
                if (plots.size() < 2) { abort(); return; }
                bar.progress((float) Math.clamp(left / 20_000.0, 0, 1));
                if (left <= 0) next();
            }
            default -> { }
        }
    }

    /** Nächstes Werk zeigen oder auswerten */
    private void next() {
        do showing++; while (showing < order.size() && !plots.containsKey(order.get(showing)));
        if (showing >= order.size()) { finish(); return; }
        UUID who = order.get(showing);
        until = System.currentTimeMillis() + 20_000;
        bar.name(Text.mm("<gold>🏗 Bewerten:</gold> <white>" + theme));
        for (Player p : online()) {
            p.closeInventory();
            p.setGameMode(GameMode.ADVENTURE);
            p.setAllowFlight(true);
            p.teleport(center(plots.get(who)).add(0, 6, -HALF + 2));
            p.setFlying(true);
            p.getInventory().clear();
            if (p.getUniqueId().equals(who)) { p.sendActionBar(Text.mm("<gray>Das ist dein Werk – die anderen stimmen ab.")); continue; }
            for (int i = 0; i < 5; i++) p.getInventory().setItem(2 + i, ItemBuilder.of(STARS[i]).name("<yellow>" + "★".repeat(i + 1)).lore("<gray>Rechtsklick zum Bewerten").build());
            p.sendActionBar(Text.mm("<yellow>Rechtsklick mit einem Block bewertet das Werk."));
        }
    }

    private void vote(Player p, int stars) {
        if (state != State.VOTE || showing < 0 || showing >= order.size()) return;
        UUID who = order.get(showing);
        if (who.equals(p.getUniqueId()) || !plots.containsKey(p.getUniqueId())) return;
        votes.computeIfAbsent(who, k -> new HashMap<>()).put(p.getUniqueId(), stars);
        p.sendActionBar(Text.mm("<green>Deine Wertung:</green> <yellow>" + "★".repeat(stars) + "<dark_gray>" + "☆".repeat(5 - stars)));
        p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 0.8f + stars * 0.2f);
    }

    private double score(UUID u) {
        return votes.getOrDefault(u, Map.of()).values().stream().mapToInt(Integer::intValue).average().orElse(0);
    }

    private void finish() {
        state = State.PREPARE; // gesperrt, bis alle draußen sind
        List<UUID> rank = new ArrayList<>(plots.keySet());
        rank.sort(java.util.Comparator.comparingDouble(this::score).reversed());
        plugin.getServer().broadcast(Text.prefixed("<gold><bold>🏗 Bauwettbewerb:</bold></gold> <white>" + theme));
        long[] prize = {6_000, 3_000, 1_500};
        boolean pays = rank.size() >= plugin.getConfig().getInt("build-contest.min-players-for-prize", 3);
        for (int i = 0; i < Math.min(3, rank.size()); i++) {
            UUID u = rank.get(i);
            long coins = pays && score(u) > 0 ? prize[i] : 0;
            plugin.getServer().broadcast(Text.mm("  <gold>#" + (i + 1) + "</gold> <white>" + plugin.getServer().getOfflinePlayer(u).getName() + "</white> <yellow>" + String.format("%.1f", score(u)) + " ★</yellow>"
                    + (coins > 0 ? " <gold>+" + String.format("%,d", coins) + " ⛁" : "")));
            if (coins > 0) CrafterAPI.economy().ifPresent(e -> e.deposit(u, coins));
        }
        if (pays && score(rank.getFirst()) > 0) features.store().add(rank.getFirst(), "bau:wins", 1);
        for (UUID u : List.copyOf(plots.keySet())) out(u);
        plots.clear();
        state = State.IDLE;
    }

    /** Spieler herausnehmen: echtes Inventar zurück, Überlebensmodus, alter Ort */
    private void out(UUID u) {
        plots.remove(u);
        Player p = plugin.getServer().getPlayer(u);
        if (p == null) return;
        p.hideBossBar(bar);
        restore(p);
        Location b = back.remove(u);
        if (world.equals(p.getWorld()) && (b == null || b.getWorld() == null || !p.teleport(b))) home(p);
    }

    private void restore(Player p) {
        p.closeInventory();
        p.getInventory().clear();
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.setFallDistance(0);
        SafeInventory.restore(p);
    }

    private void home(Player p) {
        Hub hub = features.get(Hub.class);
        Location l = hub == null ? null : hub.spawn();
        p.teleport(l != null ? l : plugin.getServer().getWorlds().getFirst().getSpawnLocation());
    }

    /* ── Regeln ── */

    private boolean here(World w) { return world != null && world.equals(w); }

    private static boolean inside(Location l, int i, int extra) {
        double x = l.getX() - 0.5 - i * GAP, z = l.getZ() - 0.5;
        return Math.abs(x) <= HALF + 0.5 + extra && Math.abs(z) <= HALF + 0.5 + extra && l.getY() >= Y - 1 - extra && l.getY() <= Y + TOP + extra;
    }

    private boolean mayBuild(Player p, Block b) {
        Integer i = plots.get(p.getUniqueId());
        return state == State.BUILD && i != null && Math.abs(b.getX() - i * GAP) <= HALF && Math.abs(b.getZ()) <= HALF && b.getY() >= Y && b.getY() <= Y + TOP;
    }

    private static void no(boolean cond, Cancellable e) { if (cond) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true) public void onBreak(BlockBreakEvent e) { no(here(e.getBlock().getWorld()) && !mayBuild(e.getPlayer(), e.getBlock()), e); }
    @EventHandler(ignoreCancelled = true) public void onPlace(BlockPlaceEvent e) { no(here(e.getBlock().getWorld()) && !mayBuild(e.getPlayer(), e.getBlock()), e); }
    @EventHandler(ignoreCancelled = true) public void onBucket(PlayerBucketEmptyEvent e) { no(here(e.getBlock().getWorld()) && !mayBuild(e.getPlayer(), e.getBlock()), e); }
    @EventHandler(ignoreCancelled = true) public void onDrop(PlayerDropItemEvent e) { no(here(e.getPlayer().getWorld()), e); }
    @EventHandler(ignoreCancelled = true) public void onPortal(PlayerPortalEvent e) { no(here(e.getFrom().getWorld()), e); }
    @EventHandler(ignoreCancelled = true) public void onPortalMake(PortalCreateEvent e) { no(here(e.getWorld()), e); }
    @EventHandler(ignoreCancelled = true) public void onPiston(BlockPistonExtendEvent e) { no(here(e.getBlock().getWorld()), e); }
    @EventHandler(ignoreCancelled = true) public void onPiston(BlockPistonRetractEvent e) { no(here(e.getBlock().getWorld()), e); }
    @EventHandler(ignoreCancelled = true) public void onPrime(ExplosionPrimeEvent e) { no(here(e.getEntity().getWorld()), e); }
    @EventHandler(ignoreCancelled = true) public void onExplode(EntityExplodeEvent e) { no(here(e.getLocation().getWorld()), e); }
    @EventHandler(ignoreCancelled = true) public void onSpawn(CreatureSpawnEvent e) { no(here(e.getLocation().getWorld()) && e.getEntityType() != EntityType.ARMOR_STAND, e); }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (!here(e.getBlock().getWorld())) return;
        Block t = e.getToBlock();
        int x = Math.floorMod(t.getX() + GAP / 2, GAP) - GAP / 2;
        no(Math.abs(x) > HALF || Math.abs(t.getZ()) > HALF || t.getY() < Y, e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) { no(here(e.getEntity().getWorld()) && e.getEntity() instanceof Player, e); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpenInv(InventoryOpenEvent e) {
        no(here(e.getPlayer().getWorld()) && e.getInventory().getType() == InventoryType.ENDER_CHEST, e);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent e) {
        if (!here(e.getPlayer().getWorld()) || state == State.BUILD && plots.containsKey(e.getPlayer().getUniqueId())) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        ItemStack it = e.getItem();
        for (int i = 0; it != null && i < 5; i++) if (it.getType() == STARS[i]) vote(e.getPlayer(), i + 1);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!plots.containsKey(e.getPlayer().getUniqueId()) && !here(e.getPlayer().getWorld())) return;
        String c = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (COMMANDS.contains(c)) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(Text.prefixed("<error>Im Bauwettbewerb sind Befehle gesperrt.</error> <yellow>/bauwettbewerb verlassen"));
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (here(e.getFrom()) && plots.containsKey(p.getUniqueId())) { // irgendwie rausgekommen → sofort zurücksetzen
            plots.remove(p.getUniqueId());
            back.remove(p.getUniqueId());
            p.hideBossBar(bar);
            restore(p);
        } else if (here(p.getWorld()) && !plots.containsKey(p.getUniqueId()) && !p.hasPermission("crafterteam.build.admin")) {
            plugin.getServer().getScheduler().runTask(plugin, () -> { if (p.isOnline() && here(p.getWorld()) && !plots.containsKey(p.getUniqueId())) home(p); });
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        signup.remove(e.getPlayer().getUniqueId());
        if (plots.containsKey(e.getPlayer().getUniqueId())) out(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { // nach Absturz in der Bauwelt aufgewacht
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Player p = e.getPlayer();
            if (p.isOnline() && !plots.containsKey(p.getUniqueId()) && p.getWorld().getName().endsWith(plugin.getConfig().getString("build-contest.world", "crafter_build"))
                    && !p.hasPermission("crafterteam.build.admin")) home(p);
        }, 10L);
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "bauwettbewerb", List.of("buildbattle"), "Bauwettbewerb starten oder mitmachen", (p, a) -> {
            String s = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            switch (s) {
                case "start" -> open(p);
                case "beitreten", "join" -> {
                    if (state != State.SIGNUP) { p.sendMessage(Text.prefixed("<gray>Gerade ist keine Anmeldung offen.</gray> <yellow>/bauwettbewerb start")); return; }
                    if (signup.size() >= MAX) { p.sendMessage(Text.prefixed("<error>Alle Plätze sind belegt.")); return; }
                    if (signup.add(p.getUniqueId())) plugin.getServer().broadcast(Text.prefixed("<gold>🏗</gold> <white>" + p.getName() + "</white> <gray>macht mit:</gray> <white>" + signup.size() + " / " + MAX));
                }
                case "verlassen", "leave" -> {
                    signup.remove(p.getUniqueId());
                    if (plots.containsKey(p.getUniqueId())) out(p.getUniqueId());
                    p.sendMessage(Text.prefixed("<gray>Du bist nicht mehr im Bauwettbewerb."));
                }
                default -> p.sendMessage(Text.prefixed("<gold>🏗 Bauwettbewerb</gold> <click:run_command:'/bauwettbewerb start'><green>[Starten]</green></click> <click:run_command:'/bauwettbewerb beitreten'><yellow>[Mitmachen]</yellow></click> <gray>· Siege:</gray> <white>"
                        + features.store().getLong(p.getUniqueId(), "bau:wins")));
            }
        });
    }
}
