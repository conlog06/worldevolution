package de.crafterteam.gameplay.npc;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ⚔ Welt-Bosse: mehrere Typen mit FÄHIGKEITEN (Diener rufen, Blitze, Feuer),
 * zufällige Auswahl beim Spawn, Kill = Geld + Crate-Key (per Typ konfigurierbar).
 */
public final class BossManager implements Listener {

    private record BossType(String id, String name, EntityType entity, double health,
                            long money, String crate, String ability) {}

    private final GameplayPlugin plugin;
    private final NamespacedKey bossTag;
    private final List<BossType> types = new ArrayList<>();
    private final List<LivingEntity> alive = new ArrayList<>();

    public BossManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        this.bossTag = new NamespacedKey(plugin, "world_boss");
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("boss.types");
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection b = sec.getConfigurationSection(id);
                if (b == null) continue;
                types.add(new BossType(id, b.getString("name", id),
                        EntityType.valueOf(b.getString("entity", "ZOMBIE")),
                        b.getDouble("health", 300), b.getLong("money", 5000),
                        b.getString("crate", "epic"), b.getString("ability", "MINIONS")));
            }
        }
    }

    public void startTask() {
        long interval = 20L * 60 * plugin.getConfig().getLong("boss.interval-minutes", 90);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::spawnBoss, interval, interval);
        // Fähigkeiten alle 10 Sekunden
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickAbilities, 200L, 200L);
    }

    public void spawnBoss() {
        if (types.isEmpty()) return;
        World world = plugin.wildWorld();
        if (world == null) return;
        BossType type = types.get(ThreadLocalRandom.current().nextInt(types.size()));
        var rng = ThreadLocalRandom.current();
        int x = rng.nextInt(-150, 151);
        int z = rng.nextInt(-150, 151);
        world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    int y = world.getHighestBlockYAt(x, z);
                    LivingEntity boss = (LivingEntity) world.spawnEntity(
                            new Location(world, x + 0.5, y + 1, z + 0.5), type.entity());
                    var attr = boss.getAttribute(Attribute.MAX_HEALTH);
                    if (attr != null) attr.setBaseValue(type.health());
                    boss.setHealth(type.health());
                    boss.setGlowing(true);
                    boss.setPersistent(true);
                    boss.setRemoveWhenFarAway(false);
                    if (boss instanceof Zombie zombie) zombie.setAdult();
                    boss.customName(Text.mm(type.name()));
                    boss.setCustomNameVisible(true);
                    boss.getPersistentDataContainer().set(bossTag, PersistentDataType.STRING, type.id());
                    alive.add(boss);
                    plugin.getServer().broadcast(Text.prefixed(type.name()
                            + " <gray>ist in der Farmwelt erschienen! <dark_gray>(<white>"
                            + x + " / " + z + "</white>)"));
                }));
    }

    /** Boss-Fähigkeiten: MINIONS, LIGHTNING, FIRE. */
    private void tickAbilities(){
        Iterator<LivingEntity> iterator = alive.iterator();
        while (iterator.hasNext()) {
            LivingEntity boss = iterator.next();
            if (!boss.isValid() || boss.isDead()) {
                iterator.remove();
                continue;
            }
            String typeId = boss.getPersistentDataContainer().get(bossTag, PersistentDataType.STRING);
            BossType type = types.stream().filter(t -> t.id().equals(typeId)).findFirst().orElse(null);
            if (type == null) continue;
            List<Player> nearby = boss.getWorld().getNearbyPlayers(boss.getLocation(), 12).stream().toList();
            if (nearby.isEmpty()) continue;
            switch (type.ability()) {
                case "MINIONS" -> {
                    for (int i = 0; i < 3; i++) {
                        Mob minion = (Mob) boss.getWorld().spawnEntity(boss.getLocation()
                                .add(ThreadLocalRandom.current().nextDouble(-3, 3), 0,
                                     ThreadLocalRandom.current().nextDouble(-3, 3)),
                                EntityType.ZOMBIE);
                        minion.setTarget(nearby.getFirst());
                    }
                    boss.getWorld().getPlayers().stream()
                            .filter(p -> p.getLocation().distanceSquared(boss.getLocation()) < 400)
                            .forEach(p -> p.sendMessage(Text.prefixed("<red>⚔ Der Boss ruft Diener!")));
                }
                case "LIGHTNING" -> nearby.forEach(target -> {
                    boss.getWorld().strikeLightningEffect(target.getLocation());
                    target.damage(3, boss);
                });
                case "FIRE" -> nearby.forEach(target -> target.setFireTicks(60));
                default -> { }
            }
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        String typeId = event.getEntity().getPersistentDataContainer()
                .get(bossTag, PersistentDataType.STRING);
        if (typeId == null) return;
        BossType type = types.stream().filter(t -> t.id().equals(typeId)).findFirst().orElse(null);
        Player killer = event.getEntity().getKiller();
        if (type == null || killer == null) return;
        CrafterAPI.economy().ifPresent(eco -> eco.deposit(killer.getUniqueId(), type.money()));
        plugin.boosters().addCrystals(killer.getUniqueId(), 5);
        var crate = plugin.crates().byId(type.crate());
        if (crate != null) plugin.crates().giveKey(killer, crate, 1);
        plugin.getServer().broadcast(Text.prefixed("<gold>⚔ <primary>" + killer.getName()
                + "</primary> <gray>hat " + type.name() + " <gray>besiegt! <dark_gray>(+"
                + String.format("%,d", type.money()) + " ⛁ + " + type.crate() + "-Key)"));
    }
}
