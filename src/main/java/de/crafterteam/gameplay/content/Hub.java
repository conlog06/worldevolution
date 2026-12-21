package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.generator.ChunkGenerator;

import java.util.List;
import java.util.Locale;

/**
 * 🏰 Spawn-Stadt (z. B. „TempestCity“): eigene, geschützte Welt als Start-Spawn & Citybuild-Spawn.
 * <ul>
 *   <li>config {@code hub.world} = Ordnername der Map im Server-Verzeichnis</li>
 *   <li>{@code /setspawn} (Admin) setzt den Spawnpunkt, {@code /spawn} bringt jeden dorthin</li>
 *   <li>beim Join landet man hier (außer mit Ziel aus der Lobby-Auswahl)</li>
 *   <li>geschützt: kein Bauen, kein Schaden, kein Hunger, keine Monster</li>
 * </ul>
 */
public final class Hub implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final Features features;
    private final World world;

    public Hub(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        String name = plugin.getConfig().getString("hub.world", "");
        World w = null;
        if (name != null && !name.isBlank()) {
            w = plugin.getServer().getWorld(name);
            if (w == null) {
                java.io.File container = plugin.getServer().getWorldContainer();
                String levelName = plugin.getServer().getWorlds().isEmpty() ? "world" : plugin.getServer().getWorlds().getFirst().getName();
                // alt (Server-Ordner/<name>/level.dat → Paper wandelt beim Laden um) oder schon im 26.x-Format
                boolean legacy = new java.io.File(container, name + "/level.dat").exists();
                boolean dims = new java.io.File(container, levelName + "/dimensions/minecraft/" + name.toLowerCase(Locale.ROOT) + "/region").isDirectory()
                        || new java.io.File(container, levelName + "/dimensions/minecraft/" + name + "/region").isDirectory();
                if (legacy || dims) {
                    // Leerer Generator: außerhalb der Map entsteht nur Luft
                    w = new WorldCreator(name).generator(new ChunkGenerator() { }).createWorld();
                } else {
                    plugin.getLogger().warning("Spawn-Welt '" + name + "' nicht gefunden – Map-Ordner (mit level.dat) ins Server-Hauptverzeichnis legen.");
                }
            }
            if (w != null) {
                int border = plugin.getConfig().getInt("hub.border", 0);
                if (border > 0) {
                    w.getWorldBorder().setCenter(w.getSpawnLocation());
                    w.getWorldBorder().setSize(border);
                }
                // NORMAL, damit Kolosseum-Monster bleiben – natürliches Spawnen wird unten verhindert
                w.setDifficulty(org.bukkit.Difficulty.NORMAL);
                w.setAutoSave(true);
                plugin.getLogger().info("Spawn-Welt geladen: " + name);
            }
        }
        this.world = w;
    }

    public boolean active() {
        return world != null;
    }

    public World world() {
        return world;
    }

    public boolean isHub(World w) {
        return world != null && world.equals(w);
    }

    public Location spawn() {
        if (world == null) return null;
        String v = features.store().global("hub:spawn", "");
        String[] p = v.split(";");
        if (p.length == 5) {
            try {
                return new Location(world, Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                        Float.parseFloat(p[3]), Float.parseFloat(p[4]));
            } catch (NumberFormatException ignored) { }
        }
        String def = java.util.Objects.requireNonNullElse(plugin.getConfig().getString("hub.default-spawn"), "");
        if (def != null && !def.isBlank()) {
            String[] d = def.split(";");
            try {
                return new Location(world, Double.parseDouble(d[0]), Double.parseDouble(d[1]), Double.parseDouble(d[2]),
                        d.length > 3 ? Float.parseFloat(d[3]) : 0, d.length > 4 ? Float.parseFloat(d[4]) : 0);
            } catch (RuntimeException ignored) { }
        }
        Location l = world.getSpawnLocation().add(0.5, 0, 0.5);
        // Spawnpunkt im Boden (häufig bei heruntergeladenen Maps)? → auf die Oberfläche
        if (l.getBlock().getType().isSolid() || l.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
            l.setY(world.getHighestBlockYAt(l) + 1);
        }
        return l;
    }

    public void teleport(Player p) {
        Location s = spawn();
        if (s == null) return;
        p.setFallDistance(0);
        p.teleportAsync(s);
    }

    public boolean teleportOnJoin() {
        return active() && plugin.getConfig().getBoolean("hub.teleport-on-join", true);
    }

    /* ── Schutz ───────────────────────────────────── */

    private boolean bypass(Player p) {
        return p.hasPermission("crafterteam.hub.build") && p.getGameMode() == org.bukkit.GameMode.CREATIVE;
    }

    /** Bauen erlaubt: Admin im Kreativ oder eigene/geteilte Mietfläche */
    /** Minispiele dürfen hier Ausnahmen eintragen (z. B. Spleef: Schnee abbauen, Belagerung: Kampf) */
    private final java.util.List<java.util.function.BiPredicate<Player, Location>> buildHooks = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<java.util.function.Predicate<EntityDamageEvent>> damageHooks = new java.util.concurrent.CopyOnWriteArrayList<>();

    public void allowBuild(java.util.function.BiPredicate<Player, Location> hook) {
        buildHooks.add(hook);
    }

    public void allowDamage(java.util.function.Predicate<EntityDamageEvent> hook) {
        damageHooks.add(hook);
    }

    private boolean allowed(Player p, Location l) {
        if (bypass(p)) return true;
        for (var h : buildHooks) if (h.test(p, l)) return true;
        Rentals rentals = features.get(Rentals.class);
        return rentals != null && rentals.canBuild(p, l);
    }

    private Arena arena() {
        return features.get(Arena.class);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (isHub(e.getBlock().getWorld()) && !allowed(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (isHub(e.getBlock().getWorld()) && !allowed(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (isHub(e.getBlock().getWorld()) && !allowed(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(org.bukkit.event.player.PlayerBucketFillEvent e) {
        if (isHub(e.getBlock().getWorld()) && !allowed(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (!isHub(e.getPlayer().getWorld()) || bypass(e.getPlayer())) return;
        if (e.getAction() == Action.PHYSICAL) {
            e.setCancelled(true); // Ackerboden zertrampeln, Druckplatten-Fallen
            return;
        }
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            if (allowed(e.getPlayer(), e.getClickedBlock().getLocation())) return; // eigene Mietfläche: alles erlaubt
            String type = e.getClickedBlock().getType().name();
            // Türen, Tore, Knöpfe & Hebel erlaubt – Truhen, Öfen usw. nicht
            boolean ok = type.endsWith("_DOOR") || type.endsWith("_GATE") || type.endsWith("_BUTTON")
                    || type.equals("LEVER") || type.endsWith("_TRAPDOOR") || type.endsWith("_SIGN");
            if (!ok && e.getClickedBlock().getType().isInteractable()) e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            // Hacken, Pfade, Entrinden, Knochenmehl, Feuer, Spawn-Eier usw. außerhalb der eigenen Fläche verhindern
            if (e.getItem() != null) {
                String item = e.getItem().getType().name();
                if (item.endsWith("_HOE") || item.endsWith("_SHOVEL") || item.endsWith("_AXE") || item.equals("BONE_MEAL")
                        || item.equals("FLINT_AND_STEEL") || item.equals("FIRE_CHARGE") || item.endsWith("_SPAWN_EGG")
                        || item.equals("ARMOR_STAND") || item.endsWith("ITEM_FRAME") || item.equals("PAINTING")
                        || item.endsWith("_BOAT") || item.endsWith("MINECART") || item.equals("END_CRYSTAL") || item.endsWith("_DYE")
                        || item.equals("HONEYCOMB") || item.equals("INK_SAC") || item.equals("GLOW_INK_SAC")) {
                    e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent e) {
        if (!isHub(e.getPlayer().getWorld()) || allowed(e.getPlayer(), e.getRightClicked().getLocation())) return;
        var type = e.getRightClicked().getType();
        if (type == org.bukkit.entity.EntityType.ITEM_FRAME || type == org.bukkit.entity.EntityType.GLOW_ITEM_FRAME
                || type == org.bukkit.entity.EntityType.ARMOR_STAND) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStand(org.bukkit.event.player.PlayerArmorStandManipulateEvent e) {
        if (isHub(e.getPlayer().getWorld()) && !allowed(e.getPlayer(), e.getRightClicked().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHanging(HangingBreakEvent e) {
        if (!isHub(e.getEntity().getWorld())) return;
        if (e instanceof org.bukkit.event.hanging.HangingBreakByEntityEvent be && be.getRemover() instanceof Player p
                && allowed(p, e.getEntity().getLocation())) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(org.bukkit.event.hanging.HangingPlaceEvent e) {
        if (isHub(e.getEntity().getWorld()) && (e.getPlayer() == null || !allowed(e.getPlayer(), e.getEntity().getLocation()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityPlace(org.bukkit.event.entity.EntityPlaceEvent e) {
        if (isHub(e.getEntity().getWorld()) && (e.getPlayer() == null || !allowed(e.getPlayer(), e.getEntity().getLocation()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!isHub(e.getEntity().getWorld())) return;
        Arena arena = arena();
        if (arena != null && arena.allowDamage(e)) return; // Kolosseum-Kämpfe
        for (var h : damageHooks) if (h.test(e)) return; // Minispiele / Belagerung
        // eigene Tiere auf der Mietfläche schlachten
        if (e instanceof org.bukkit.event.entity.EntityDamageByEntityEvent be && !(e.getEntity() instanceof Player)
                && be.getDamager() instanceof Player p && allowed(p, e.getEntity().getLocation())
                && !(e.getEntity() instanceof org.bukkit.entity.Mannequin)) return;
        e.setCancelled(true);
        if (e.getEntity() instanceof Player p && e.getCause() == EntityDamageEvent.DamageCause.VOID) teleport(p);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (isHub(e.getEntity().getWorld()) && e.getFoodLevel() < e.getEntity().getFoodLevel()) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (isHub(e.getPlayer().getWorld()) && !allowed(e.getPlayer(), e.getPlayer().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!isHub(e.getLocation().getWorld())) return;
        switch (e.getSpawnReason()) {
            case NATURAL, SPAWNER, REINFORCEMENTS, PATROL, RAID, CHUNK_GEN -> e.setCancelled(true);
            default -> { }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedBlock() || !isHub(e.getTo().getWorld())) return;
        if (e.getTo().getY() < world.getMinHeight() - 5) teleport(e.getPlayer());
    }

    /* ── Direkt in der Spawn-Stadt erscheinen (kein kurzes Aufblitzen in der Inselwelt) ── */

    @EventHandler
    public void onSpawnLocation(io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent e) {
        if (!teleportOnJoin()) return;
        Location s = cachedSpawn; // async → nur den auf dem Main-Thread berechneten Wert nutzen
        if (s != null) e.setSpawnLocation(s.clone());
    }

    private volatile Location cachedSpawn;

    @Override
    public void enable() {
        if (!active()) return;
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> cachedSpawn = spawn(), 40L, 100L);
    }

    /** Tod ohne Bett/Anker → zurück in die Spawn-Stadt */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(org.bukkit.event.player.PlayerRespawnEvent e) {
        if (!active() || !plugin.getConfig().getBoolean("hub.respawn", true)) return;
        if (e.isBedSpawn() || e.isAnchorSpawn()) return;
        Location s = spawn();
        if (s != null) e.setRespawnLocation(s);
    }

    /* ── Befehle ──────────────────────────────────── */

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "spawn", List.of("hub", "stadtspawn"), "Zum Spawn", (p, a) -> {
            if (!active()) {
                p.sendMessage(Text.prefixed("<error>Es ist keine Spawn-Welt eingerichtet. <gray>(config: hub.world)"));
                return;
            }
            teleport(p);
        });
        Cmd.player(r, "start", List.of("startwahl"), "Deinen Weg wählen (Skyblock oder Citybuild)", (p, a) -> {
            if (plugin.islands().byOwner(p.getUniqueId()).isPresent()) plugin.paths().goTo(p, de.crafterteam.gameplay.path.PathManager.Target.CONTINUE);
            else new de.crafterteam.gameplay.gui.PathMenu(plugin, p).open();
        });
        Cmd.register(r, "setspawn", List.of("sethub"), "Spawnpunkt der Spawn-Stadt setzen", "crafterteam.hub.admin", (s, a) -> {
            if (!(s instanceof Player p)) return;
            if (!isHub(p.getWorld())) {
                p.sendMessage(Text.prefixed("<error>Du musst in der Spawn-Welt stehen <gray>(" + plugin.getConfig().getString("hub.world", "–") + ")"));
                return;
            }
            Location l = p.getLocation();
            features.store().setGlobal("hub:spawn", String.format(Locale.ROOT, "%.2f;%.2f;%.2f;%.1f;%.1f",
                    l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch()));
            world.setSpawnLocation(l);
            cachedSpawn = spawn();
            p.sendMessage(Text.prefixed("<success>Spawn gesetzt."));
        });
        Cmd.register(r, "hubwelt", List.of(), "In die Spawn-Welt (auch ohne Spawnpunkt)", "crafterteam.hub.admin", (s, a) -> {
            if (s instanceof Player p && active()) p.teleportAsync(world.getSpawnLocation());
        });
    }
}
