package de.crafterteam.gameplay.premium;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.Location;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * ★ 10 Premium-Features (crafterteam.premium.*):
 * 1 Insel-Fly (/islandfly)  2 mobile Enderchest (/ec)  3 mobile Werkbank (/wb)
 * 4 tägliches Kit (/kit)    5 +1 aktiver Job           6 10 statt 5 Auktionen
 * 7 doppelte Daily-Rewards  8 10% Shop-Rabatt          9 /hat
 * 10 3-5 Profil-Slots (crafterteam.profiles.*)
 */
public final class PremiumPerks implements Listener {

    private final GameplayPlugin plugin;
    private final Map<UUID, Long> kitCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> healCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Location> lastDeath = new ConcurrentHashMap<>();

    public PremiumPerks(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    /* ── /islandfly: Fliegen nur in der Inselwelt ── */

    public LiteralCommandNode<CommandSourceStack> islandfly() {
        return perk("islandfly", "crafterteam.premium.islandfly", player -> {
            if (!player.getWorld().equals(plugin.islandWorld())) {
                player.sendMessage(Text.prefixed("<error>Insel-Fly geht nur in der Inselwelt."));
                return;
            }
            boolean enabled = !player.getAllowFlight();
            player.setAllowFlight(enabled);
            if (!enabled) player.setFlying(false);
            player.sendMessage(Text.prefixed("<gray>Insel-Fly: "
                    + (enabled ? "<success>AN" : "<error>AUS")));
        });
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        // Insel-Fly endet beim Verlassen der Inselwelt (Admin-Fly bleibt unberührt)
        if (event.getFrom().equals(plugin.islandWorld())
                && player.hasPermission("crafterteam.premium.islandfly")
                && !player.hasPermission("crafterteam.admin.fly")
                && player.getGameMode() == org.bukkit.GameMode.SURVIVAL) {
            player.setAllowFlight(false);
            player.setFlying(false);
        }
    }

    /* ── Mobile GUIs & Kit & Hat ──────────────────── */

    public LiteralCommandNode<CommandSourceStack> enderchest() {
        return perk("ec", "crafterteam.premium.enderchest",
                player -> player.openInventory(player.getEnderChest()));
    }

    public LiteralCommandNode<CommandSourceStack> workbench() {
        return perk("wb", "crafterteam.premium.workbench",
                player -> player.openInventory(
                        org.bukkit.inventory.MenuType.CRAFTING.create(player,
                                Text.mm("<accent>Werkbank"))));
    }

    public LiteralCommandNode<CommandSourceStack> hat() {
        return perk("hat", "crafterteam.premium.hat", player -> {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType() == Material.AIR) {
                player.sendMessage(Text.prefixed("<error>Halte ein Item in die Haupthand."));
                return;
            }
            ItemStack helmet = player.getInventory().getHelmet();
            player.getInventory().setHelmet(hand);
            player.getInventory().setItemInMainHand(helmet);
            player.sendMessage(Text.prefixed("<success>Neuer Hut aufgesetzt! 🎩"));
        });
    }

    public LiteralCommandNode<CommandSourceStack> kit() {
        return perk("kit", "crafterteam.premium.kit", player -> {
            long cooldown = plugin.getConfig().getLong("premium.kit-cooldown-hours", 24) * 3_600_000L;
            long last = kitCooldown.getOrDefault(player.getUniqueId(), 0L);
            long now = System.currentTimeMillis();
            if (now - last < cooldown) {
                long hours = (cooldown - (now - last)) / 3_600_000L + 1;
                player.sendMessage(Text.prefixed("<error>Premium-Kit erst wieder in ~" + hours + "h."));
                return;
            }
            kitCooldown.put(player.getUniqueId(), now);
            player.getInventory().addItem(
                    new ItemStack(Material.GOLDEN_APPLE, 8),
                    new ItemStack(Material.COOKED_BEEF, 32),
                    new ItemStack(Material.EXPERIENCE_BOTTLE, 16)
            ).values().forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
            var crate = plugin.crates().byId("common");
            if (crate != null) plugin.crates().giveKey(player, crate, 1);
            CrafterAPI.economy().ifPresent(eco -> eco.deposit(player.getUniqueId(), 2500));
            player.sendMessage(Text.prefixed("<success>★ Premium-Kit erhalten!"));
        });
    }

    /** VIP+: /heilen – Selbstheilung mit 10min Cooldown. */
    public LiteralCommandNode<CommandSourceStack> selfheal() {
        return perk("heilen", "crafterteam.premium.selfheal", player -> {
            long now = System.currentTimeMillis();
            Long last = healCooldown.get(player.getUniqueId());
            if (last != null && now - last < 600_000) {
                player.sendMessage(Text.prefixed("<error>Noch "
                        + ((600_000 - (now - last)) / 60_000 + 1) + " Min. Cooldown."));
                return;
            }
            healCooldown.put(player.getUniqueId(), now);
            var attr = player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            player.setHealth(attr != null ? attr.getValue() : 20.0);
            player.setFoodLevel(20);
            player.setFireTicks(0);
            player.sendMessage(Text.prefixed("<success>★ Vollständig geheilt!"));
        });
    }

    /** Crafter+: /back – zurück zum letzten Todespunkt. */
    public LiteralCommandNode<CommandSourceStack> back() {
        return perk("back", "crafterteam.premium.back", player -> {
            Location death = lastDeath.remove(player.getUniqueId());
            if (death == null) {
                player.sendMessage(Text.prefixed("<error>Kein Todespunkt gespeichert."));
                return;
            }
            player.teleportAsync(death);
            player.sendMessage(Text.prefixed("<success>Zurück am Todespunkt."));
        });
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        if (event.getPlayer().hasPermission("crafterteam.premium.back")) {
            lastDeath.put(event.getPlayer().getUniqueId(), event.getPlayer().getLocation());
            event.getPlayer().sendMessage(Text.prefixed("<gray>Todespunkt gespeichert <dark_gray>» <primary>/back"));
        }
    }

    /** VIP+: /rename – Item in der Hand umbenennen (MiniMessage-Farben!). */
    public LiteralCommandNode<CommandSourceStack> rename() {
        return Commands.literal("rename")
                .requires(src -> src.getSender().hasPermission("crafterteam.premium.rename"))
                .then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                return Command.SINGLE_SUCCESS;
                            }
                            ItemStack item = player.getInventory().getItemInMainHand();
                            if (item.getType() == Material.AIR) {
                                player.sendMessage(Text.prefixed("<error>Halte ein Item in die Haupthand."));
                                return Command.SINGLE_SUCCESS;
                            }
                            var meta = item.getItemMeta();
                            meta.displayName(Text.item(com.mojang.brigadier.arguments
                                    .StringArgumentType.getString(ctx, "name")));
                            item.setItemMeta(meta);
                            player.sendMessage(Text.prefixed("<success>Item umbenannt!"));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    /** Premium: /xpbottle – 10 Level in eine Erfahrungsflasche packen. */
    public LiteralCommandNode<CommandSourceStack> xpbottle() {
        return perk("xpbottle", "crafterteam.premium.xpbottle", player -> {
            if (player.getLevel() < 10) {
                player.sendMessage(Text.prefixed("<error>Du brauchst mindestens 10 Level."));
                return;
            }
            player.setLevel(player.getLevel() - 10);
            player.getInventory().addItem(new ItemStack(Material.EXPERIENCE_BOTTLE, 12))
                    .values().forEach(rest ->
                            player.getWorld().dropItemNaturally(player.getLocation(), rest));
            player.sendMessage(Text.prefixed("<success>10 Level <dark_gray>» <white>12 XP-Flaschen"));
        });
    }

    /** VIP+: /ptime day|night|reset – persönliche Tageszeit. */
    public LiteralCommandNode<CommandSourceStack> ptime() {
        return Commands.literal("ptime")
                .requires(src -> src.getSender().hasPermission("crafterteam.premium.ptime"))
                .then(Commands.argument("zeit", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            b.suggest("day"); b.suggest("night"); b.suggest("reset");
                            return b.buildFuture();
                        })
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                return Command.SINGLE_SUCCESS;
                            }
                            switch (com.mojang.brigadier.arguments.StringArgumentType
                                    .getString(ctx, "zeit")) {
                                case "day" -> player.setPlayerTime(6000, false);
                                case "night" -> player.setPlayerTime(18000, false);
                                default -> player.resetPlayerTime();
                            }
                            player.sendMessage(Text.prefixed("<success>Persönliche Zeit gesetzt."));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    /** VIP+: /cityfly – Fliegen auf dem eigenen City-Grundstück. */
    public LiteralCommandNode<CommandSourceStack> cityfly() {
        return perk("cityfly", "crafterteam.premium.cityfly", player -> {
            if (!player.getWorld().equals(plugin.cityWorld())
                    || plugin.plots().byOwner(player.getUniqueId()).isEmpty()) {
                player.sendMessage(Text.prefixed("<error>City-Fly geht nur auf deinem Grundstück."));
                return;
            }
            boolean enabled = !player.getAllowFlight();
            player.setAllowFlight(enabled);
            if (!enabled) player.setFlying(false);
            player.sendMessage(Text.prefixed("<gray>City-Fly: "
                    + (enabled ? "<success>AN" : "<error>AUS")));
        });
    }

    private LiteralCommandNode<CommandSourceStack> perk(String name, String perm, Consumer<Player> action) {
        return Commands.literal(name)
                .requires(src -> src.getSender().hasPermission(perm))
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) action.accept(player);
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }
}
