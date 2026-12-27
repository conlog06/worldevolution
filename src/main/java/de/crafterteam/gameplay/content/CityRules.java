package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.city.Plot;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityBreakDoorEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 🏙 Citybuild: Mob-Regeln, Tierschutz & Grundstücks-Einstellungen ({@code /plot}).
 * <ul>
 *   <li>Keine wild spawnenden Monster (Zombies, Skelette, Phantome …) auf Straßen & fremden Flächen – pro Grundstück einschaltbar</li>
 *   <li>Tiere, Villager, Rüstungsständer & Rahmen auf Grundstücken sind vor Fremden geschützt</li>
 *   <li>Keine Explosions-/Enderman-/Türschäden in der Stadt</li>
 *   <li>Tier-Limit pro Chunk (Performance, Farmen)</li>
 *   <li>Besucher aussperren, PvP pro Grundstück</li>
 * </ul>
 */
public final class CityRules implements Feature, Listener {

    private static final Set<CreatureSpawnEvent.SpawnReason> WILD = EnumSet.of(CreatureSpawnEvent.SpawnReason.NATURAL,
            CreatureSpawnEvent.SpawnReason.REINFORCEMENTS, CreatureSpawnEvent.SpawnReason.PATROL, CreatureSpawnEvent.SpawnReason.RAID,
            CreatureSpawnEvent.SpawnReason.VILLAGE_INVASION, CreatureSpawnEvent.SpawnReason.JOCKEY, CreatureSpawnEvent.SpawnReason.MOUNT,
            CreatureSpawnEvent.SpawnReason.LIGHTNING, CreatureSpawnEvent.SpawnReason.TRAP);
    private static final Set<CreatureSpawnEvent.SpawnReason> BRED = EnumSet.of(CreatureSpawnEvent.SpawnReason.BREEDING,
            CreatureSpawnEvent.SpawnReason.EGG, CreatureSpawnEvent.SpawnReason.SPAWNER_EGG, CreatureSpawnEvent.SpawnReason.DISPENSE_EGG,
            CreatureSpawnEvent.SpawnReason.SPAWNER, CreatureSpawnEvent.SpawnReason.TRIAL_SPAWNER, CreatureSpawnEvent.SpawnReason.BUILD_IRONGOLEM,
            CreatureSpawnEvent.SpawnReason.BUILD_SNOWMAN, CreatureSpawnEvent.SpawnReason.CURED, CreatureSpawnEvent.SpawnReason.OCELOT_BABY);

    enum Flag {
        MONSTER("Monster spawnen", Material.ZOMBIE_HEAD, false), PVP("PvP", Material.IRON_SWORD, false),
        BESUCHER("Besucher erlaubt", Material.OAK_DOOR, true), TIERE_FREI("Fremde dürfen Tiere nutzen", Material.LEAD, false);

        final String label;
        final Material icon;
        final boolean def;

        Flag(String label, Material icon, boolean def) {
            this.label = label;
            this.icon = icon;
            this.def = def;
        }
    }

    private final GameplayPlugin plugin;
    private final Features features;

    public CityRules(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private boolean city(World w) {
        return w != null && w.equals(plugin.cityWorld());
    }

    private Plot plotAt(Location l) {
        return plugin.plots() == null ? null : plugin.plots().plotAt(l.getBlockX(), l.getBlockZ());
    }

    public boolean flag(Plot plot, Flag f) {
        if (plot == null) return false;
        String v = features.store().global("plotflag:" + plot.cellIdx() + ":" + f.name(), "");
        return v.isBlank() ? f.def : v.equals("1");
    }

    private boolean member(Player p, Location l) {
        return p.hasPermission("crafterteam.city.bypass") || plugin.plots().canBuild(p.getUniqueId(), l.getBlockX(), l.getBlockZ());
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        return null;
    }

    private static boolean hostile(Entity e) {
        return e instanceof Monster || e instanceof Phantom || e instanceof Slime || e instanceof org.bukkit.entity.Ghast;
    }

    /* ── Spawns ───────────────────────────────────── */

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        Location l = e.getLocation();
        // Inselwelt: nur Tier-Limit pro Chunk (Farmen)
        if (l.getWorld().equals(plugin.islandWorld()) && BRED.contains(e.getSpawnReason())
                && (e.getEntity() instanceof Animals || e.getEntity() instanceof Villager)) {
            if (count(l.getChunk()) >= plugin.getConfig().getInt("city-rules.island-animals-per-chunk", 60)) e.setCancelled(true);
            return;
        }
        if (!city(l.getWorld())) return;
        LivingEntity en = e.getEntity();
        CreatureSpawnEvent.SpawnReason r = e.getSpawnReason();
        if (WILD.contains(r)) {
            Plot plot = plotAt(l);
            if (hostile(en)) {
                if (plot == null || !flag(plot, Flag.MONSTER)) e.setCancelled(true);
                return;
            }
            // wilde Tiere nur auf Grundstücken, nicht auf Straßen
            if (plot == null) { e.setCancelled(true); return; }
        }
        if ((WILD.contains(r) || BRED.contains(r)) && (en instanceof Animals || en instanceof Villager || en instanceof org.bukkit.entity.WaterMob)) {
            int limit = plugin.getConfig().getInt("city-rules.animals-per-chunk", 40);
            if (count(l.getChunk()) >= limit) e.setCancelled(true);
        }
    }

    private static int count(Chunk c) {
        int n = 0;
        for (Entity x : c.getEntities()) if (x instanceof Animals || x instanceof Villager || x instanceof org.bukkit.entity.WaterMob) n++;
        return n;
    }

    /* ── Schutz ──────────────────────────────────── */

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Entity v = e.getEntity();
        if (!city(v.getWorld())) return;
        Player a = attacker(e.getDamager());
        if (a == null) return;
        if (v instanceof Player victim) {
            Plot pa = plotAt(a.getLocation()), pv = plotAt(victim.getLocation());
            if (!(flag(pa, Flag.PVP) && flag(pv, Flag.PVP))) {
                e.setCancelled(true);
                a.sendActionBar(Text.mm("<red>PvP ist hier aus."));
            }
            return;
        }
        if (hostile(v)) return; // Monster darf jeder hauen
        Plot plot = plotAt(v.getLocation());
        if (plot == null || member(a, v.getLocation())) return;
        if (v instanceof Animals || v instanceof Villager || v instanceof ArmorStand || v instanceof org.bukkit.entity.Allay
                || v instanceof org.bukkit.entity.Golem || v instanceof org.bukkit.entity.WaterMob || v instanceof Hanging) {
            e.setCancelled(true);
            a.sendActionBar(Text.mm("<red>Die Tiere hier gehören jemand anderem."));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent e) {
        Entity v = e.getRightClicked();
        if (!city(v.getWorld()) || v instanceof Player || v instanceof Villager) return; // Handeln bleibt erlaubt
        if (v.getPersistentDataContainer().getKeys().stream().anyMatch(k -> k.getNamespace().equals(plugin.getName().toLowerCase(Locale.ROOT)))) return;
        Plot plot = plotAt(v.getLocation());
        if (plot == null || member(e.getPlayer(), v.getLocation()) || flag(plot, Flag.TIERE_FREI)) return;
        e.setCancelled(true);
        e.getPlayer().sendActionBar(Text.mm("<red>Das gehört dem Grundstücksbesitzer."));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent e) {
        if (!city(e.getEntity().getWorld())) return;
        Plot plot = plotAt(e.getEntity().getLocation());
        if (plot != null && !member(e.getPlayer(), e.getEntity().getLocation()) && !flag(plot, Flag.TIERE_FREI)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (city(e.getRightClicked().getWorld()) && plotAt(e.getRightClicked().getLocation()) != null && !member(e.getPlayer(), e.getRightClicked().getLocation()))
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHanging(HangingBreakByEntityEvent e) {
        if (!city(e.getEntity().getWorld())) return;
        Player a = e.getRemover() == null ? null : attacker(e.getRemover());
        if (a == null) { e.setCancelled(true); return; } // Explosionen o. ä.
        if (!member(a, e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        if (city(e.getLocation().getWorld()) && !plugin.getConfig().getBoolean("city-rules.explosions", false)) e.blockList().clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent e) {
        if (!city(e.getBlock().getWorld()) || e.getEntity() instanceof Player || e.getEntity() instanceof org.bukkit.entity.FallingBlock) return;
        if (e.getEntity() instanceof Animals) return; // Schafe fressen Gras, Hasen Karotten
        e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDoor(EntityBreakDoorEvent e) {
        if (city(e.getBlock().getWorld())) e.setCancelled(true);
    }

    /* ── Besucher ────────────────────────────────── */

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedBlock() || !city(e.getTo().getWorld())) return;
        Plot to = plotAt(e.getTo());
        Plot before = plotAt(e.getFrom());
        if ((to == null ? -1 : to.cellIdx()) != (before == null ? -1 : before.cellIdx())) enter(e.getPlayer(), to);
        if (to == null || flag(to, Flag.BESUCHER) && !banned(to, e.getPlayer().getUniqueId())) return;
        if (member(e.getPlayer(), e.getTo())) return;
        Plot from = plotAt(e.getFrom());
        if (from != null && from.cellIdx() == to.cellIdx()) {
            // steht schon drin (z. B. per Teleport) → zum Stadt-Spawn
            e.getPlayer().teleport(e.getTo().getWorld().getSpawnLocation());
            e.getPlayer().sendActionBar(Text.mm("<red>Dieses Grundstück ist für Besucher geschlossen."));
            return;
        }
        e.setCancelled(true);
        e.getPlayer().sendActionBar(Text.mm("<red>Dieses Grundstück ist für Besucher geschlossen."));
    }

    /** Teleport rein/raus: PlayerMoveEvent feuert dabei nicht – sonst bliebe z. B. die Nacht eines Grundstücks überall hängen */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(org.bukkit.event.player.PlayerTeleportEvent e) {
        boolean from = city(e.getFrom().getWorld()), to = city(e.getTo().getWorld());
        if (!from && !to) return;
        Plot a = from ? plotAt(e.getFrom()) : null, b = to ? plotAt(e.getTo()) : null;
        if (from && to && (a == null ? -1 : a.cellIdx()) == (b == null ? -1 : b.cellIdx())) return;
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> { if (p.isOnline()) enter(p, b); });
    }

    @Override
    public void onLoaded(Player p) {
        if (city(p.getWorld())) enter(p, plotAt(p.getLocation()));
    }

    /** Betreten: Begrüßung & Grundstücks-Zeit */
    private void enter(Player p, Plot plot) {
        if (plot == null) { p.resetPlayerTime(); return; }
        String owner = de.crafterteam.core.util.Names.of(plot.owner());
        String greet = features.store().global("plotgreet:" + plot.cellIdx(), "");
        p.sendActionBar(Text.mm("<green>🏙 Grundstück von <white>" + owner + (greet.isBlank() ? "" : " <dark_gray>– <gray>" + greet)));
        String time = features.store().global("plottime:" + plot.cellIdx(), "");
        switch (time) {
            case "tag" -> p.setPlayerTime(6000, false);
            case "nacht" -> p.setPlayerTime(18000, false);
            case "abend" -> p.setPlayerTime(12500, false);
            default -> p.resetPlayerTime();
        }
    }

    private boolean banned(Plot plot, UUID u) {
        return features.store().global("plotban:" + plot.cellIdx(), "").contains(u.toString());
    }

    /* ── Aufräumen bestehender Monster (Bugfix: Zombie-Plagen) ──── */

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::sweep, 20L * 30, 20L * 30);
    }

    private void sweep() {
        World w = plugin.cityWorld();
        if (w == null || w.getPlayers().isEmpty()) return;
        int removed = 0;
        for (LivingEntity en : w.getLivingEntities()) {
            if (!hostile(en) || en.customName() != null || en.isPersistent() && en.getEntitySpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER) continue;
            CreatureSpawnEvent.SpawnReason r = en.getEntitySpawnReason();
            if (!WILD.contains(r) && r != CreatureSpawnEvent.SpawnReason.DEFAULT && r != CreatureSpawnEvent.SpawnReason.CHUNK_GEN) continue;
            Plot plot = plotAt(en.getLocation());
            if (plot != null && flag(plot, Flag.MONSTER)) continue;
            en.remove();
            removed++;
        }
        if (removed > 0) plugin.getLogger().fine("Stadtwelt: " + removed + " wilde Monster entfernt.");
    }

    /* ── Menü ───────────────────────────────────── */

    private final class FlagMenu extends Menu {
        private final Plot plot;

        FlagMenu(Player viewer, Plot plot) {
            super(viewer, "<green><bold>🏙 Grundstück – Einstellungen", 5);
            this.plot = plot;
        }

        @Override
        protected void build() {
            border();
            int slot = 10;
            for (Flag f : Flag.values()) {
                boolean on = flag(plot, f);
                button(slot, ItemBuilder.of(f.icon).glow(on).name((on ? "<green>✔ " : "<red>✖ ") + "<white>" + f.label)
                        .lore(on ? "<green>an" : "<red>aus", "", "<primary>▶ Umschalten").build(), e -> {
                    features.store().setGlobal("plotflag:" + plot.cellIdx() + ":" + f.name(), on ? "0" : "1");
                    refresh();
                });
                slot += 2;
            }
            String bans = features.store().global("plotban:" + plot.cellIdx(), "");
            long n = bans.isBlank() ? 0 : bans.split(",").length;
            button(22, ItemBuilder.of(Material.BARRIER).name("<red>Gesperrte Spieler: " + n)
                    .lore("<yellow>/plot sperren <name>", "<yellow>/plot entsperren <name>").build(), e -> { });
            String time = features.store().global("plottime:" + plot.cellIdx(), "");
            button(20, ItemBuilder.of(Material.CLOCK).name("<gold>Zeit: <white>" + (time.isBlank() ? "normal" : time))
                    .lore("<gray>Besucher sehen diese Tageszeit", "", "<primary>▶ Umschalten").build(), e -> {
                String next = switch (time) { case "" -> "tag"; case "tag" -> "abend"; case "abend" -> "nacht"; default -> ""; };
                features.store().setGlobal("plottime:" + plot.cellIdx(), next);
                enter(viewer, plotAt(viewer.getLocation()));
                refresh();
            });
            String greet = features.store().global("plotgreet:" + plot.cellIdx(), "");
            button(24, ItemBuilder.of(Material.OAK_SIGN).name("<gold>Begrüßung").lore(greet.isBlank() ? "<gray>keine" : "<white>" + greet,
                    "", "<yellow>/plot gruss <text>").build(), e -> { });
            button(28, ItemBuilder.of(Material.GRASS_BLOCK).name("<aqua>🔗 Erweitern (Merge)").lore("<gray>Nachbarfläche dazukaufen", "<dark_gray>/plot merge").build(),
                    e -> PlotMarket.handle(viewer, new String[]{"merge"}));
            button(30, ItemBuilder.of(Material.OAK_DOOR).name("<green>🏠 Fertighäuser").lore("<gray>Haus kaufen & bauen lassen", "<dark_gray>/plot fertighaus").build(),
                    e -> PlotMarket.handle(viewer, new String[]{"fertighaus"}));
            button(32, ItemBuilder.of(Material.OAK_SIGN).name("<gold>🏷 Grundstücks-Markt").lore("<gray>Grundstücke kaufen", "<yellow>/plot verkaufen <preis>").build(),
                    e -> PlotMarket.handle(viewer, new String[]{"markt"}));
            button(34, ItemBuilder.of(Material.OAK_HANGING_SIGN).name("<aqua>🔑 Mieten & Vermieten").lore("<gray>Freie Grundstücke mieten", "<yellow>/plot vermieten <preis pro woche>").build(),
                    e -> PlotMarket.handle(viewer, new String[]{"miete"}));
            closeButton(40);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "plot", List.of("grundstueck", "plotflags"), "Grundstücks-Einstellungen (Monster, PvP, Besucher, Tiere)", (p, a) -> {
            if (PlotMarket.handle(p, a)) return;
            var own = plugin.plots().byOwner(p.getUniqueId()).orElse(null);
            if (own == null) { p.sendMessage(Text.prefixed("<error>Du hast noch kein Grundstück. <gray>(/plot markt · /plot beantragen)")); return; }
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            if (sub.equals("gruss") || sub.equals("gruß")) {
                String text = a.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)).replace("<", "") : "";
                if (text.length() > 60) text = text.substring(0, 60);
                features.store().setGlobal("plotgreet:" + own.cellIdx(), text);
                p.sendMessage(Text.prefixed(text.isBlank() ? "<gray>Begrüßung entfernt." : "<success>Begrüßung gesetzt: <white>" + text));
                return;
            }
            if (sub.equals("zeit")) {
                String t = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "normal";
                if (!List.of("tag", "nacht", "abend", "normal").contains(t)) { p.sendMessage(Text.prefixed("<gray>/plot zeit tag|abend|nacht|normal")); return; }
                features.store().setGlobal("plottime:" + own.cellIdx(), t.equals("normal") ? "" : t);
                enter(p, plotAt(p.getLocation()));
                p.sendMessage(Text.prefixed("<success>Zeit auf deinem Grundstück: " + t));
                return;
            }
            if ((sub.equals("sperren") || sub.equals("entsperren")) && a.length > 1) {
                var off = plugin.getServer().getOfflinePlayerIfCached(a[1]);
                if (off == null) { p.sendMessage(Text.prefixed("<error>Spieler unbekannt.")); return; }
                String key = "plotban:" + own.cellIdx();
                java.util.List<String> list = new java.util.ArrayList<>(List.of(features.store().global(key, "").split(",")));
                list.removeIf(String::isBlank);
                list.remove(off.getUniqueId().toString());
                if (sub.equals("sperren")) list.add(off.getUniqueId().toString());
                features.store().setGlobal(key, String.join(",", list));
                p.sendMessage(Text.prefixed("<success>" + off.getName() + (sub.equals("sperren") ? " ist ausgesperrt." : " darf wieder rein.")));
                return;
            }
            new FlagMenu(p, own).open();
        });
    }
}
