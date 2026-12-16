package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 💎 Aether-Ausrüstung aus Himmelskristall (Amethyst im Aether abbauen) & Sternenstaub (Sternschnuppen).
 * Hergestellt in der {@code /schmiede}. Wirkt in Aether & Farmwelten:
 * <ul>
 *   <li>Himmelshelm – Nachtsicht · Himmelsharnisch – kein Fallschaden · Wolkenhose – Schleichen in der Luft = Schweben</li>
 *   <li>Himmelsstiefel – Doppelsprung · Himmelsklinge – schleudert Gegner hoch · Himmelshacke – Eile II + mehr Kristalle</li>
 *   <li>Volles Set – Tempo I</li>
 * </ul>
 */
public final class AetherGear implements Feature, Listener {

    private record Recipe(String id, int crystals, int stardust, long coins) {}

    private static final List<Recipe> RECIPES = List.of(
            new Recipe("himmelshelm", 8, 2, 5_000), new Recipe("himmelsharnisch", 14, 4, 12_000),
            new Recipe("wolkenhose", 12, 3, 9_000), new Recipe("himmelsstiefel", 8, 3, 7_000),
            new Recipe("himmelsklinge", 10, 3, 8_000), new Recipe("himmelshacke", 10, 2, 8_000));

    private final GameplayPlugin plugin;
    private final Set<UUID> doubleJumpReady = ConcurrentHashMap.newKeySet();

    public AetherGear(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        var items = plugin.customItems();
        items.register("himmelskristall", () -> items.tag(ItemBuilder.of(Material.AMETHYST_SHARD).model(1014)
                .name("<aqua>💎 Himmelskristall").lore("<gray>Aus Amethyst im <aqua>Aether</aqua>", "<gray>Für die /schmiede").build(), "himmelskristall"));
        items.register("sternenstaub", () -> items.tag(ItemBuilder.of(Material.GLOWSTONE_DUST).model(1015)
                .name("<yellow>✦ Sternenstaub").lore("<gray>Von Sternschnuppen (nachts)", "<gray>Für die /schmiede").glow(true).build(), "sternenstaub"));
        gear(items, "himmelshelm", Material.DIAMOND_HELMET, 1017, "<aqua><bold>Himmelshelm", "Nachtsicht");
        gear(items, "himmelsharnisch", Material.DIAMOND_CHESTPLATE, 1018, "<aqua><bold>Himmelsharnisch", "Kein Fallschaden");
        gear(items, "wolkenhose", Material.DIAMOND_LEGGINGS, 1019, "<aqua><bold>Wolkenhose", "Schleichen in der Luft = Schweben");
        gear(items, "himmelsstiefel", Material.DIAMOND_BOOTS, 1020, "<aqua><bold>Himmelsstiefel", "Doppelsprung");
        gear(items, "himmelsklinge", Material.DIAMOND_SWORD, 1021, "<aqua><bold>Himmelsklinge", "Schleudert Gegner in die Luft");
        gear(items, "himmelshacke", Material.DIAMOND_PICKAXE, 1022, "<aqua><bold>Himmelshacke", "Eile II + mehr Himmelskristalle");
    }

    private void gear(de.crafterteam.gameplay.items.CustomItemManager items, String id, Material m, int model, String name, String effect) {
        items.register(id, () -> items.tag(ItemBuilder.of(m).model(model).name(name)
                .lore("<gray>Effekt <dark_gray>» <white>" + effect, "<gray>Wirkt im <aqua>Aether</aqua> & in den Farmwelten",
                      "<dark_gray>Set-Bonus (4 Teile): Tempo I")
                .enchant(Enchantment.UNBREAKING, 3).glow(true).build(), id));
    }

    private boolean active(World w) {
        return w != null && (w.equals(plugin.aetherWorld()) || w.equals(plugin.wildWorld())
                || w.equals(plugin.wildNether()) || w.equals(plugin.wildEnd()));
    }

    private boolean wearing(Player p, String id) {
        for (ItemStack it : p.getInventory().getArmorContents()) if (id.equals(plugin.customItems().idOf(it))) return true;
        return false;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (!active(p.getWorld())) {
                    // Doppelsprung-Flug nur dort, wo er gilt (nicht auf Inseln/in der Stadt mitnehmen)
                    if (doubleJumpReady.remove(p.getUniqueId()) && !p.isFlying()) p.setAllowFlight(false);
                    continue;
                }
                if (wearing(p, "himmelshelm")) p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 300, 0, true, false));
                if ("himmelshacke".equals(plugin.customItems().idOf(p.getInventory().getItemInMainHand()))) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, 1, true, false));
                }
                if (wearing(p, "himmelshelm") && wearing(p, "himmelsharnisch") && wearing(p, "wolkenhose") && wearing(p, "himmelsstiefel")) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0, true, false));
                }
                if (wearing(p, "wolkenhose") && p.isSneaking() && !p.isOnGround()) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 30, 0, true, false));
                }
                // Doppelsprung vorbereiten
                boolean boots = wearing(p, "himmelsstiefel") && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
                if (boots && p.isOnGround() && !p.getAllowFlight()) {
                    p.setAllowFlight(true);
                    doubleJumpReady.add(p.getUniqueId());
                } else if (!boots && doubleJumpReady.remove(p.getUniqueId()) && !p.isFlying()) {
                    p.setAllowFlight(false);
                }
            }
        }, 20L, 10L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDoubleJump(PlayerToggleFlightEvent event) {
        Player p = event.getPlayer();
        if (!doubleJumpReady.remove(p.getUniqueId()) || !event.isFlying()) return;
        event.setCancelled(true);
        p.setAllowFlight(false);
        p.setVelocity(p.getLocation().getDirection().multiply(0.6).setY(0.9));
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 12, 0.3, 0.05, 0.3, 0.02);
        p.playSound(Sound.sound(Key.key("minecraft", "entity.breeze.jump"), Sound.Source.PLAYER, 0.6f, 1.4f));
    }

    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && event.getEntity() instanceof Player p
                && active(p.getWorld()) && wearing(p, "himmelsharnisch")) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player p && event.getEntity() instanceof LivingEntity target
                && active(p.getWorld()) && "himmelsklinge".equals(plugin.customItems().idOf(p.getInventory().getItemInMainHand()))) {
            plugin.getServer().getScheduler().runTask(plugin, () -> target.setVelocity(target.getVelocity().setY(0.9)));
        }
    }

    /** Amethyst im Aether → Himmelskristall. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMine(BlockBreakEvent event) {
        if (event.getBlock().getType() != Material.AMETHYST_BLOCK || !event.getBlock().getWorld().equals(plugin.aetherWorld())) return;
        boolean pick = "himmelshacke".equals(plugin.customItems().idOf(event.getPlayer().getInventory().getItemInMainHand()));
        int n = 1 + (pick && ThreadLocalRandom.current().nextBoolean() ? 1 : 0);
        ItemStack drop = plugin.customItems().create("himmelskristall");
        drop.setAmount(n);
        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation().add(0.5, 0.5, 0.5), drop);
    }

    /* ── Schmiede ─────────────────────────────────── */

    private final class ForgeMenu extends Menu {
        ForgeMenu(Player viewer) {
            super(viewer, "<aqua><bold>⚒ Aether-Schmiede</bold></aqua>", 4);
        }

        @Override
        protected void build() {
            border();
            int crystals = plugin.customItems().count(viewer, "himmelskristall");
            int dust = plugin.customItems().count(viewer, "sternenstaub");
            item(4, ItemBuilder.of(Material.AMETHYST_SHARD).name("<aqua>Deine Materialien")
                    .lore("<aqua>💎 " + crystals + " Himmelskristall", "<yellow>✦ " + dust + " Sternenstaub",
                          "", "<gray>Kristalle: Amethyst im Aether abbauen", "<gray>Sternenstaub: Sternschnuppen (nachts)").build());
            int[] slots = {19, 20, 21, 23, 24, 25};
            for (int i = 0; i < RECIPES.size(); i++) {
                Recipe r = RECIPES.get(i);
                ItemStack preview = plugin.customItems().create(r.id()).clone();
                var meta = preview.getItemMeta();
                List<net.kyori.adventure.text.Component> lore = new java.util.ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
                lore.add(Text.mm(""));
                lore.add(Text.mm((crystals >= r.crystals() ? "<success>✔ " : "<error>✖ ") + "<aqua>" + r.crystals() + " Himmelskristall"));
                lore.add(Text.mm((dust >= r.stardust() ? "<success>✔ " : "<error>✖ ") + "<yellow>" + r.stardust() + " Sternenstaub"));
                lore.add(Text.mm("<gray>+ " + CrafterAPI.economy().map(e -> e.format(r.coins())).orElse(r.coins() + "")));
                lore.add(Text.mm("<primary>▶ Klicke zum Schmieden"));
                meta.lore(lore);
                preview.setItemMeta(meta);
                button(slots[i], preview, e -> forge(viewer, r));
            }
            fill();
        }
    }

    private void forge(Player p, Recipe r) {
        var items = plugin.customItems();
        if (items.count(p, "himmelskristall") < r.crystals() || items.count(p, "sternenstaub") < r.stardust()) {
            p.sendMessage(Text.prefixed("<error>Dir fehlen Materialien."));
            return;
        }
        if (!CrafterAPI.economy().map(e -> e.withdraw(p.getUniqueId(), r.coins())).orElse(false)) {
            p.sendMessage(Text.prefixed("<error>Nicht genug Coins."));
            return;
        }
        items.take(p, "himmelskristall", r.crystals());
        items.take(p, "sternenstaub", r.stardust());
        items.give(p, r.id(), 1);
        plugin.features().store().add(p.getUniqueId(), "story:forged", 1);
        p.playSound(Sound.sound(Key.key("minecraft", "block.anvil.use"), Sound.Source.BLOCK, 0.8f, 1.2f));
        p.sendMessage(Text.prefixed("<aqua>⚒ Geschmiedet!"));
        new ForgeMenu(p).open();
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "schmiede", List.of("aetherschmiede"), "Aether-Schmiede (Himmelskristall-Ausrüstung)", (p, a) -> new ForgeMenu(p).open());
    }
}
