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
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;

/**
 * 🌀 Stapelbare Spawner ({@code /spawner}): ein Block für bis zu 16 Spawner gleicher Art, drei Tempo-Stufen.
 * Die Monster kommen als EIN Tier mit Zähler („12× Kuh“) – viel weniger Lag als eine volle Farm.
 */
public final class Spawners implements Feature, Listener {

    enum S {
        HUHN("Huhn", EntityType.CHICKEN, 40_000), SCHWEIN("Schwein", EntityType.PIG, 60_000), SCHAF("Schaf", EntityType.SHEEP, 60_000), KUH("Kuh", EntityType.COW, 80_000),
        SPINNE("Spinne", EntityType.SPIDER, 100_000), ZOMBIE("Zombie", EntityType.ZOMBIE, 100_000), SKELETT("Skelett", EntityType.SKELETON, 150_000),
        CREEPER("Creeper", EntityType.CREEPER, 200_000), BLAZE("Lohe", EntityType.BLAZE, 400_000);

        final String label;
        final EntityType type;
        final long price;

        S(String label, EntityType type, long price) {
            this.label = label;
            this.type = type;
            this.price = price;
        }

        String id() { return "spawner_" + name().toLowerCase(Locale.ROOT); }

        Material egg() { return Material.valueOf(type.name() + "_SPAWN_EGG"); }
    }

    private static final int MAX_STACK = 16, MAX_LEVEL = 3, MAX_MOBS = 128;

    private final GameplayPlugin plugin;
    private final NamespacedKey kind, stack, level, count;

    public Spawners(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        kind = new NamespacedKey(plugin, "spawner_kind");
        stack = new NamespacedKey(plugin, "spawner_stack");
        level = new NamespacedKey(plugin, "spawner_level");
        count = new NamespacedKey(plugin, "mob_count");
        var items = plugin.customItems();
        for (S s : S.values()) items.register(s.id(), () -> items.tag(ItemBuilder.of(Material.SPAWNER).name("<aqua><bold>🌀 Spawner:</bold></aqua> <white>" + s.label)
                .lore("<gray>Auf deiner Insel oder deinem Grundstück aufstellen.", "<gray>Gleiche Spawner lassen sich stapeln.").build(), s.id()));
    }

    private static int num(org.bukkit.persistence.PersistentDataHolder h, NamespacedKey k, int def) {
        Integer v = h.getPersistentDataContainer().get(k, PersistentDataType.INTEGER);
        return v == null ? def : v;
    }

    private S kindOf(CreatureSpawner c) {
        String s = c.getPersistentDataContainer().get(kind, PersistentDataType.STRING);
        return s == null ? null : S.valueOf(s);
    }

    private S kindOf(ItemStack it) {
        String id = it == null || it.isEmpty() ? null : plugin.customItems().idOf(it);
        if (id == null || !id.startsWith("spawner_")) return null;
        return S.valueOf(id.substring(8).toUpperCase(Locale.ROOT));
    }

    private void write(CreatureSpawner c, S s, int n, int l) {
        c.setSpawnedType(s.type);
        c.getPersistentDataContainer().set(kind, PersistentDataType.STRING, s.name());
        c.getPersistentDataContainer().set(stack, PersistentDataType.INTEGER, n);
        c.getPersistentDataContainer().set(level, PersistentDataType.INTEGER, l);
        int max = 900 - 200 * (l - 1), min = 450 - 100 * (l - 1);
        c.setMinSpawnDelay(0); // erst freimachen: min darf nie über max liegen
        c.setMaxSpawnDelay(max);
        c.setMinSpawnDelay(min);
        c.setSpawnCount(1);
        c.setMaxNearbyEntities(8);
        c.update(true, false);
    }

    /** Selbsttest: Spawner schreiben, neu lesen, gestapeltes Tier sterben lassen → eins weniger */
    void selfTest(org.bukkit.World w, java.util.function.Consumer<Boolean> out) {
        Block b = w.getBlockAt(9, w.getMaxHeight() - 6, 9);
        w.addPluginChunkTicket(b.getX() >> 4, b.getZ() >> 4, plugin);
        b.setType(Material.SPAWNER, false);
        write((CreatureSpawner) b.getState(), S.KUH, 3, 2);
        write((CreatureSpawner) b.getState(), S.KUH, 5, 3);
        CreatureSpawner c = (CreatureSpawner) b.getState();
        boolean block = kindOf(c) == S.KUH && num(c, stack, 0) == 5 && num(c, level, 0) == 3 && c.getSpawnedType() == EntityType.COW && c.getMaxSpawnDelay() == 500 && c.getMinSpawnDelay() == 250;
        boolean items = java.util.Arrays.stream(S.values()).allMatch(s -> kindOf(plugin.customItems().create(s.id())) == s && s.egg() != null);
        Location l = b.getLocation().add(0.5, 1, 0.5);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            LivingEntity cow = (LivingEntity) w.spawnEntity(l, EntityType.COW, CreatureSpawnEvent.SpawnReason.CUSTOM);
            name(cow, 4);
            cow.setHealth(0);
        }, 20L);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            boolean mob = false;
            for (Entity e : l.getNearbyEntitiesByType(org.bukkit.entity.Cow.class, 60)) {
                if (!e.isDead() && num(e, count, 0) == 3) mob = true;
                if (e.getPersistentDataContainer().has(count, PersistentDataType.INTEGER)) e.remove();
            }
            b.setType(Material.AIR, false);
            w.removePluginChunkTicket(b.getX() >> 4, b.getZ() >> 4, plugin);
            plugin.getLogger().info("Spawner-Test: Block " + block + ", Items " + items + ", Stapel " + mob);
            out.accept(block && items && mob);
        }, 24L);
    }

    private boolean own(Player p, Location l) {
        if (l.getWorld().equals(plugin.cityWorld())) return plugin.plots().canBuild(p.getUniqueId(), l.getBlockX(), l.getBlockZ());
        if (!l.getWorld().equals(plugin.islandWorld())) return false;
        int sp = plugin.spacing();
        Island is = plugin.islands().byCenter(Math.round(l.getBlockX() / (float) sp) * sp, Math.round(l.getBlockZ() / (float) sp) * sp).orElse(null);
        return is != null && is.canFarm(p.getUniqueId());
    }

    /* ── Aufstellen, stapeln, abbauen ── */

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        S s = kindOf(e.getItemInHand());
        if (s == null) return;
        Player p = e.getPlayer();
        if (!own(p, e.getBlock().getLocation())) { e.setCancelled(true); p.sendMessage(Text.prefixed("<error>Spawner gehen nur auf deiner Insel oder deinem Grundstück.")); return; }
        int max = plugin.getConfig().getInt("spawners.per-chunk", 6);
        if (e.getBlock().getChunk().getTileEntities(b -> b.getType() == Material.SPAWNER, false).size() > max) {
            e.setCancelled(true);
            p.sendMessage(Text.prefixed("<error>Zu viele Spawner in diesem Chunk. Stapel sie lieber aufeinander."));
            return;
        }
        if (e.getBlock().getState() instanceof CreatureSpawner c) write(c, s, 1, 1);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null || e.getClickedBlock().getType() != Material.SPAWNER) return;
        if (!(e.getClickedBlock().getState() instanceof CreatureSpawner c)) return;
        S s = kindOf(c);
        if (s == null || e.getPlayer().isSneaking()) return;
        e.setCancelled(true); // auch: kein Umfärben per Spawn-Ei
        Player p = e.getPlayer();
        if (!own(p, c.getLocation())) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (kindOf(hand) == s) {
            int n = num(c, stack, 1);
            if (n >= MAX_STACK) { p.sendMessage(Text.prefixed("<error>Dieser Spawner ist voll gestapelt.")); return; }
            hand.setAmount(hand.getAmount() - 1);
            write(c, s, n + 1, num(c, level, 1));
            p.sendActionBar(Text.mm("<aqua>🌀 Gestapelt:</aqua> <white>" + (n + 1) + " / " + MAX_STACK));
            p.playSound(c.getLocation(), org.bukkit.Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.6f);
            return;
        }
        new View(p, c.getBlock()).open();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getBlock().getType() != Material.SPAWNER || !(e.getBlock().getState() instanceof CreatureSpawner c)) return;
        S s = kindOf(c);
        if (s == null) return;
        e.setDropItems(false);
        e.setExpToDrop(0);
        ItemStack it = plugin.customItems().create(s.id());
        it.setAmount(Math.min(64, num(c, stack, 1)));
        Location l = e.getBlock().getLocation().add(0.5, 0.3, 0.5);
        plugin.getServer().getScheduler().runTask(plugin, () -> l.getWorld().dropItem(l, it));
    }

    /** Teure Spawner überleben Creeper, TNT & Co. */
    private void protect(List<Block> blocks) {
        blocks.removeIf(b -> b.getType() == Material.SPAWNER && b.getState(false) instanceof CreatureSpawner c && kindOf(c) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(org.bukkit.event.entity.EntityExplodeEvent e) { protect(e.blockList()); }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(org.bukkit.event.block.BlockExplodeEvent e) { protect(e.blockList()); }

    /* ── Gestapelte Tiere ── */

    private void name(LivingEntity e, int n) {
        e.getPersistentDataContainer().set(count, PersistentDataType.INTEGER, n);
        e.customName(n > 1 ? Text.raw("<yellow>" + n + "×</yellow> <white><lang:" + e.getType().translationKey() + ">") : null);
        e.setCustomNameVisible(n > 1);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpawn(SpawnerSpawnEvent e) {
        if (e.getSpawner() == null || kindOf(e.getSpawner()) == null || !(e.getEntity() instanceof LivingEntity le)) return;
        int n = num(e.getSpawner(), stack, 1);
        for (Entity o : e.getSpawner().getLocation().getNearbyEntitiesByType(le.getClass(), 8)) {
            if (o == le || o.getType() != le.getType() || !o.isValid() || !o.getPersistentDataContainer().has(count, PersistentDataType.INTEGER)) continue;
            name((LivingEntity) o, Math.min(MAX_MOBS, num(o, count, 1) + n));
            e.setCancelled(true);
            return;
        }
        if (le instanceof Ageable a) a.setAdult();
        name(le, n);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        int n = num(e.getEntity(), count, 0);
        if (n <= 1) return;
        Location l = e.getEntity().getLocation();
        // das nächste Tier aus dem Stapel (gleiche Herkunft → zählt weiter als Spawner-Tier)
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (l.getWorld().spawnEntity(l, e.getEntityType(), CreatureSpawnEvent.SpawnReason.SPAWNER) instanceof LivingEntity le && le.isValid()) {
                if (le instanceof Ageable a) a.setAdult();
                name(le, n - 1);
            }
        });
    }

    /* ── Menüs ── */

    private final class View extends Menu {
        private final Block block;

        View(Player p, Block block) {
            super(p, "<aqua><bold>🌀 Spawner", 3);
            this.block = block;
        }

        @Override
        protected void build() {
            border();
            if (block.getState() instanceof CreatureSpawner c && kindOf(c) != null) {
                S s = kindOf(c);
                int n = num(c, stack, 1), l = num(c, level, 1);
                item(11, ItemBuilder.of(s.egg()).name("<white>" + s.label).lore("<gray>Gestapelt:</gray> <white>" + n + " / " + MAX_STACK, "<gray>Tempo-Stufe:</gray> <white>" + l + " / " + MAX_LEVEL,
                        "", "<gray>Mit einem gleichen Spawner in der Hand", "<gray>rechtsklicken, um zu stapeln.").build());
                if (l < MAX_LEVEL) {
                    long cost = plugin.price(s.price / 2) * l;
                    button(15, ItemBuilder.of(Material.CLOCK).name("<gold>Schneller machen").lore("<gray>Preis</gray> <dark_gray>»</dark_gray> <gold>" + String.format("%,d", cost) + " ⛁").build(), e -> {
                        if (!(block.getState() instanceof CreatureSpawner now) || kindOf(now) != s || num(now, level, 1) != l || !own(viewer, block.getLocation())) return;
                        if (!CrafterAPI.economy().map(ec -> ec.withdraw(viewer.getUniqueId(), cost)).orElse(false)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
                        write(now, s, num(now, stack, 1), l + 1);
                        de.crafterteam.core.gui.Sfx.play(viewer, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
                        refresh();
                    });
                } else item(15, ItemBuilder.of(Material.NETHER_STAR).name("<gold>Maximales Tempo").build());
                item(13, ItemBuilder.of(Material.IRON_PICKAXE).name("<yellow>Abbauen").lore("<gray>Du bekommst alle gestapelten Spawner zurück,", "<red>die Tempo-Stufe geht dabei verloren.").build());
            }
            closeButton(22);
            fill();
        }
    }

    private final class Shop extends Menu {
        Shop(Player p) { super(p, "<aqua><bold>🌀 Spawner kaufen", 4); }

        @Override
        protected void build() {
            border();
            int slot = 10;
            for (S s : S.values()) {
                if (slot == 17) slot = 19;
                long cost = plugin.price(s.price);
                button(slot++, ItemBuilder.of(s.egg()).name("<white>" + s.label).lore("<gray>Preis</gray> <dark_gray>»</dark_gray> <gold>" + String.format("%,d", cost) + " ⛁", "<dark_gray>Kein Job-Geld für Spawner-Tiere.").build(), e -> {
                    if (viewer.getInventory().firstEmpty() < 0) { viewer.sendMessage(Text.prefixed("<error>Inventar voll.")); return; }
                    if (!CrafterAPI.economy().map(ec -> ec.withdraw(viewer.getUniqueId(), cost)).orElse(false)) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Geld.")); return; }
                    plugin.customItems().give(viewer, s.id(), 1);
                    de.crafterteam.core.gui.Sfx.play(viewer, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
                });
            }
            closeButton(31);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "spawner", List.of("spawners"), "Stapelbare Spawner kaufen", (p, a) -> new Shop(p).open());
    }
}
