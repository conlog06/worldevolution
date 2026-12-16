package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ☁ Aether-Extras: Wolkenschafe (Scheren → Wolkenwolle = temporäre Wolkenplattform) und
 * ✦ Sternschnuppen nachts (fallen als Sternenstaub vom Himmel).
 */
public final class AetherExtras implements Feature, Listener {

    private final GameplayPlugin plugin;
    private final NamespacedKey cloudSheep;
    private final Set<Block> tempClouds = ConcurrentHashMap.newKeySet();

    public AetherExtras(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.cloudSheep = new NamespacedKey(plugin, "cloud_sheep");
        var items = plugin.customItems();
        items.register("wolkenwolle", () -> items.tag(ItemBuilder.of(Material.STRING).model(1016)
                .name("<white>☁ Wolkenwolle").lore("<gray>Rechtsklick <dark_gray>» <white>Wolke unter dir (10s)",
                        "<gray>Von <white>Wolkenschafen</white> im Aether").build(), "wolkenwolle"));
    }

    @Override
    public void enable() {
        long starTicks = 20L * Math.max(20, plugin.getConfig().getLong("aether-content.shooting-star-seconds", 90));
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::shootingStars, starTicks, starTicks);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::spawnSheep, 400L, 20L * 60);
    }

    /* ── Wolkenschafe ─────────────────────────────── */

    private void spawnSheep() {
        World aether = plugin.aetherWorld();
        if (aether == null || aether.getPlayers().isEmpty()) return;
        int max = plugin.getConfig().getInt("aether-content.cloud-sheep-per-player", 2) * aether.getPlayers().size();
        long current = aether.getEntitiesByClass(Sheep.class).stream()
                .filter(s -> s.getPersistentDataContainer().has(cloudSheep)).count();
        var rng = ThreadLocalRandom.current();
        for (Player p : aether.getPlayers()) {
            if (current >= max) return;
            int x = p.getLocation().getBlockX() + rng.nextInt(-24, 25), z = p.getLocation().getBlockZ() + rng.nextInt(-24, 25);
            if (!aether.isChunkLoaded(x >> 4, z >> 4)) continue;
            int y = aether.getHighestBlockYAt(x, z);
            if (y <= aether.getMinHeight() + 1) continue;
            Material ground = aether.getBlockAt(x, y, z).getType();
            if (ground != Material.GRASS_BLOCK && ground != Material.MOSS_BLOCK) continue;
            aether.spawn(new Location(aether, x + 0.5, y + 1, z + 0.5), Sheep.class, s -> {
                s.setColor(rng.nextInt(4) == 0 ? DyeColor.LIGHT_BLUE : DyeColor.WHITE);
                s.customName(Text.mm("<white>☁ Wolkenschaf"));
                s.setCustomNameVisible(false);
                s.getPersistentDataContainer().set(cloudSheep, PersistentDataType.BYTE, (byte) 1);
                s.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, PotionEffect.INFINITE_DURATION, 0, true, false));
            });
            current++;
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent event) {
        if (!(event.getEntity() instanceof Sheep s) || !s.getPersistentDataContainer().has(cloudSheep)) return;
        ItemStack wool = plugin.customItems().create("wolkenwolle");
        wool.setAmount(ThreadLocalRandom.current().nextInt(1, 4));
        s.getWorld().dropItemNaturally(s.getLocation(), wool);
        s.getWorld().spawnParticle(Particle.CLOUD, s.getLocation().add(0, 1, 0), 15, 0.4, 0.3, 0.4, 0.02);
        plugin.features().store().add(event.getPlayer().getUniqueId(), "story:sheep", 1);
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!"wolkenwolle".equals(plugin.customItems().idOf(event.getItem()))) return;
        event.setCancelled(true);
        Player p = event.getPlayer();
        World w = p.getWorld();
        if (!w.equals(plugin.aetherWorld()) && !w.equals(plugin.wildWorld())) {
            p.sendActionBar(Text.mm("<gray>Wolken halten nur im Aether & in der Farmwelt."));
            return;
        }
        Location base = p.getLocation().subtract(0, 1, 0);
        List<Block> placed = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Block b = base.clone().add(dx, 0, dz).getBlock();
                if (b.getType().isAir()) {
                    b.setType(Material.WHITE_WOOL, false);
                    tempClouds.add(b);
                    placed.add(b);
                }
            }
        }
        if (placed.isEmpty()) return;
        event.getItem().setAmount(event.getItem().getAmount() - 1);
        p.setFallDistance(0);
        p.playSound(Sound.sound(Key.key("minecraft", "block.wool.place"), Sound.Source.PLAYER, 1f, 0.6f));
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> placed.forEach(b -> {
            if (tempClouds.remove(b) && b.getType() == Material.WHITE_WOOL) {
                b.setType(Material.AIR, false);
                b.getWorld().spawnParticle(Particle.CLOUD, b.getLocation().add(0.5, 0.5, 0.5), 3, 0.2, 0.2, 0.2, 0);
            }
        }), 200L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (tempClouds.remove(event.getBlock())) event.setDropItems(false);
    }

    /* ── Sternschnuppen ───────────────────────────── */

    private void shootingStars() {
        shootingStarWave();
        Elections el = plugin.features().get(Elections.class);
        if (el != null && el.perkActive("sternennacht")) plugin.getServer().getScheduler().runTaskLater(plugin, this::shootingStarWave, 20L * 20);
    }

    private void shootingStarWave() {
        var rng = ThreadLocalRandom.current();
        for (World w : new World[]{plugin.aetherWorld(), plugin.wildWorld()}) {
            if (w == null || w.getPlayers().isEmpty()) continue;
            long time = w.getTime();
            boolean night = time > 13000 && time < 23000;
            if (!night && !w.equals(plugin.aetherWorld())) continue;
            if (!night && rng.nextInt(3) != 0) continue; // Aether: auch tagsüber selten
            Player p = w.getPlayers().get(rng.nextInt(w.getPlayers().size()));
            Location target = p.getLocation().add(rng.nextInt(-15, 16), 0, rng.nextInt(-15, 16));
            int ground = w.getHighestBlockYAt(target);
            if (ground <= w.getMinHeight() + 1) ground = p.getLocation().getBlockY();
            target.setY(ground + 1);
            fall(w, target.clone().add(-20, 40, -10), target, 0);
            for (Player near : w.getNearbyPlayers(target, 60)) {
                near.sendActionBar(Text.mm("<yellow>✦ Eine Sternschnuppe fällt in deiner Nähe!"));
            }
        }
    }

    private void fall(World w, Location from, Location to, int step) {
        final int steps = 30;
        if (step > steps) {
            w.spawnParticle(Particle.FIREWORK, to, 40, 0.3, 0.3, 0.3, 0.15);
            w.playSound(to, org.bukkit.Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1.2f, 1.2f);
            ItemStack dust = plugin.customItems().create("sternenstaub");
            dust.setAmount(ThreadLocalRandom.current().nextInt(1, 3));
            Item item = w.dropItem(to, dust);
            item.setGlowing(true);
            return;
        }
        double t = step / (double) steps;
        Location at = from.clone().add(to.clone().subtract(from).toVector().multiply(t));
        w.spawnParticle(Particle.DUST, at, 6, 0.1, 0.1, 0.1, 0, new Particle.DustOptions(Color.fromRGB(255, 240, 150), 1.6f));
        w.spawnParticle(Particle.END_ROD, at, 1, 0, 0, 0, 0);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> fall(w, from, to, step + 1), 1L);
    }
}
