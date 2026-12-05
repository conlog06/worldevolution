package de.crafterteam.gameplay.luckyblock;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.util.WeightedList;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.concurrent.ThreadLocalRandom;

/**
 * LuckyBlock-Mechanik: Beim Brechen passiert ein zufälliges Event –
 * von Diamant-Regen bis TNT-Falle.
 */
public final class LuckyBlockManager {

    private enum Outcome { LOOT, DIAMOND_RAIN, MONEY, XP_BURST, BUFF, DEBUFF, MOB_TRAP, TNT, JACKPOT, CRATE_KEY, SUPER_TOOL, LIGHTNING, FIREWORKS }

    /** World Evolution: Common → Mythic mit Belohnungs-Multiplikator. */
    public record Rarity(String id, String display, int weight, double multiplier) {}

    private final GameplayPlugin plugin;
    private final WeightedList<Outcome> outcomes = new WeightedList<>();
    private final WeightedList<Rarity> rarities = new WeightedList<>();

    private static final ItemStack[] LOOT_POOL = {
            new ItemStack(Material.GOLDEN_APPLE, 2),
            new ItemStack(Material.IRON_BLOCK),
            new ItemStack(Material.ENDER_PEARL, 4),
            new ItemStack(Material.ENCHANTED_BOOK),
            new ItemStack(Material.EMERALD, 8),
            new ItemStack(Material.OBSIDIAN, 6),
            new ItemStack(Material.NAME_TAG)
    };

    public LuckyBlockManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("luckyblock.outcomes");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                outcomes.add(Outcome.valueOf(key), sec.getInt(key));
            }
        }
        ConfigurationSection raritySec = plugin.getConfig().getConfigurationSection("luckyblock.rarities");
        if (raritySec != null) {
            for (String key : raritySec.getKeys(false)) {
                ConfigurationSection r = raritySec.getConfigurationSection(key);
                if (r == null) continue;
                rarities.add(new Rarity(key, r.getString("display", key),
                        r.getInt("weight", 10), r.getDouble("multiplier", 1.0)), r.getInt("weight", 10));
            }
        }
    }

    public void trigger(Player player, Location loc) {
        Location center = loc.clone().add(0.5, 0.5, 0.5);
        loc.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, center, 40, 0.4, 0.4, 0.4, 0.2);
        player.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"),
                Sound.Source.MASTER, 1f, 1.4f));

        var rng = ThreadLocalRandom.current();

        // Seltenheit würfeln – bestimmt den Belohnungs-Multiplikator
        Rarity rarity = rarities.isEmpty()
                ? new Rarity("COMMON", "<white>Common", 1, 1.0)
                : rarities.pick();
        double mult = rarity.multiplier();
        player.sendActionBar(Text.mm("<gray>LuckyBlock <dark_gray>» " + rarity.display()
                + " <dark_gray>(x" + String.format("%.1f", mult) + ")"));
        if (mult >= 8.0) {
            plugin.getServer().broadcast(Text.prefixed("<gradient:#ff0055:#ffaa00><bold>MYTHIC!</bold></gradient> "
                    + "<primary>" + player.getName() + "</primary> <gray>hat einen Mythic-LuckyBlock geöffnet!"));
        }

        plugin.battlepass().addXp(player, 10);
        Outcome outcome = outcomes.pick();
        // Legendary+ verwandelt Pech in Glück
        if (mult >= 4.0 && (outcome == Outcome.DEBUFF || outcome == Outcome.TNT)) {
            outcome = Outcome.LOOT;
        }

        switch (outcome) {
            case LOOT -> {
                int drops = (int) Math.ceil(rng.nextInt(2, 5) * mult);
                for (int i = 0; i < drops; i++) {
                    loc.getWorld().dropItemNaturally(center, LOOT_POOL[rng.nextInt(LOOT_POOL.length)].clone());
                }
                player.sendMessage(Text.prefixed("<success>Glück gehabt – wertvoller Loot!"));
            }
            case DIAMOND_RAIN -> {
                int diamonds = (int) Math.ceil(rng.nextInt(4, 9) * mult);
                for (int i = 0; i < diamonds; i++) {
                    loc.getWorld().dropItemNaturally(
                            center.clone().add(rng.nextDouble(-1.5, 1.5), 2, rng.nextDouble(-1.5, 1.5)),
                            new ItemStack(Material.DIAMOND));
                }
                player.sendMessage(Text.prefixed("<aqua>Diamant-Regen! <gray>(" + diamonds + "x)"));
            }
            case MONEY -> {
                long money = (long) (rng.nextLong(150, 600) * mult);
                de.crafterteam.core.api.CrafterAPI.economy().ifPresentOrElse(eco -> {
                    eco.deposit(player.getUniqueId(), money);
                    player.sendMessage(Text.prefixed("<success>Geldsegen! <white>+" + eco.format(money)));
                }, () -> loc.getWorld().dropItemNaturally(center,
                        new ItemStack(Material.GOLD_INGOT, 4)));
            }
            case XP_BURST -> {
                player.giveExp((int) (rng.nextInt(80, 200) * mult));
                player.sendMessage(Text.prefixed("<success>XP-Schub erhalten!"));
            }
            case BUFF -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 60, 1));
                player.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 20 * 60, 1));
                player.sendMessage(Text.prefixed("<success>Buff aktiviert: <primary>Speed & Eile <gray>(60s)"));
            }
            case DEBUFF -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 20 * 5, 0));
                player.sendMessage(Text.prefixed("<error>Uh oh... festhalten!"));
            }
            case MOB_TRAP -> {
                for (int i = 0; i < 3; i++) {
                    loc.getWorld().spawnEntity(center, EntityType.ZOMBIE);
                }
                if (loc.getWorld().spawnEntity(center, EntityType.CREEPER) instanceof Creeper creeper
                        && rng.nextBoolean()) {
                    creeper.setPowered(true);
                }
                player.sendMessage(Text.prefixed("<error>Mob-Falle! Kämpfe!"));
            }
            case TNT -> {
                if (loc.getWorld().spawnEntity(center, EntityType.TNT) instanceof TNTPrimed tnt) {
                    tnt.setFuseTicks(50);
                }
                player.sendMessage(Text.prefixed("<error><bold>TNT!</bold> <error>Lauf!"));
            }
            case CRATE_KEY -> {
                var crate = plugin.crates().byId(mult >= 2.5 ? "epic" : "common");
                if (crate != null) plugin.crates().giveKey(player, crate, 1);
            }
            case SUPER_TOOL -> {
                ItemStack pickaxe = new ItemStack(Material.DIAMOND_PICKAXE);
                pickaxe.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.EFFICIENCY, 5);
                pickaxe.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.UNBREAKING, 3);
                pickaxe.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.FORTUNE, mult >= 4 ? 3 : 2);
                loc.getWorld().dropItemNaturally(center, pickaxe);
                player.sendMessage(Text.prefixed("<success>Super-Werkzeug! <gray>Eff V, Unbr III, Glück "
                        + (mult >= 4 ? "III" : "II")));
            }
            case LIGHTNING -> {
                loc.getWorld().strikeLightningEffect(center);
                int gold = (int) Math.ceil(rng.nextInt(3, 7) * mult);
                for (int i = 0; i < gold; i++) {
                    loc.getWorld().dropItemNaturally(
                            center.clone().add(rng.nextDouble(-1.5, 1.5), 2, rng.nextDouble(-1.5, 1.5)),
                            new ItemStack(Material.GOLD_INGOT));
                }
                player.sendMessage(Text.prefixed("<yellow>⚡ Goldener Blitz! <gray>(+" + gold + " Gold)"));
            }
            case FIREWORKS -> {
                for (int i = 0; i < 3; i++) {
                    org.bukkit.entity.Firework firework = loc.getWorld().spawn(
                            center.clone().add(rng.nextDouble(-1, 1), 0, rng.nextDouble(-1, 1)),
                            org.bukkit.entity.Firework.class);
                    var meta = firework.getFireworkMeta();
                    meta.addEffect(org.bukkit.FireworkEffect.builder()
                            .withColor(org.bukkit.Color.fromRGB(rng.nextInt(0xFFFFFF)))
                            .with(org.bukkit.FireworkEffect.Type.BALL_LARGE)
                            .withTrail().withFlicker().build());
                    meta.setPower(rng.nextInt(1, 3));
                    firework.setFireworkMeta(meta);
                }
                player.giveExp((int) (rng.nextInt(40, 100) * mult));
                player.sendMessage(Text.prefixed("<success>🎆 Feuerwerk + XP!"));
            }
            case JACKPOT -> {
                var mythicCrate = plugin.crates().byId("mythic");
                if (mythicCrate != null) plugin.crates().giveKey(player, mythicCrate, 1);
                loc.getWorld().dropItemNaturally(center, new ItemStack(Material.NETHERITE_INGOT));
                loc.getWorld().dropItemNaturally(center, new ItemStack(Material.DIAMOND_BLOCK));
                plugin.getServer().broadcast(Text.prefixed(
                        "<accent><bold>JACKPOT!</bold></accent> <primary>" + player.getName()
                        + "</primary> <gray>hat den LuckyBlock-Hauptgewinn gezogen!"));
                player.playSound(Sound.sound(Key.key("minecraft", "ui.toast.challenge_complete"),
                        Sound.Source.MASTER, 1f, 1f));
            }
        }
    }
}
