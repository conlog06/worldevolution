package de.crafterteam.admin;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;

import java.util.function.BiConsumer;

/**
 * /invsee [Spieler]   – Inventar LIVE öffnen (editierbar, synchronisiert)
 * /ecsee [Spieler]    – Enderchest LIVE öffnen
 * /armorsee [Spieler] – Rüstung + Offhand ansehen (GUI)
 * /heal /feed /fly [Spieler]
 */
public final class AdminCommands {

    private AdminCommands() {}

    public static LiteralCommandNode<CommandSourceStack> invsee(AdminPlugin plugin) {
        return offlineCapable(plugin, "invsee", "inv",
                target -> target.getInventory(), 41);
    }

    public static LiteralCommandNode<CommandSourceStack> ecsee(AdminPlugin plugin) {
        return offlineCapable(plugin, "ecsee", "ec",
                target -> target.getEnderChest(), 27);
    }

    /** Online: LIVE-Inventar. Offline: Sync-Daten aus MySQL bearbeiten (greift beim nächsten Join). */
    private static LiteralCommandNode<CommandSourceStack> offlineCapable(
            AdminPlugin plugin, String name, String column,
            java.util.function.Function<Player, org.bukkit.inventory.Inventory> live, int size) {
        return Commands.literal(name)
                .requires(src -> src.getSender().hasPermission("crafterteam.admin." + name))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests(allPlayers())
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player admin)) {
                                return com.mojang.brigadier.Command.SINGLE_SUCCESS;
                            }
                            String targetName = StringArgumentType.getString(ctx, "spieler");
                            Player online = Bukkit.getPlayerExact(targetName);
                            if (online != null) {
                                plugin.log(admin, name.toUpperCase(), online);
                                admin.openInventory(live.apply(online));
                                admin.sendMessage(Text.prefixed("<gray>Geöffnet <dark_gray>(live & editierbar)"));
                                return com.mojang.brigadier.Command.SINGLE_SUCCESS;
                            }
                            // OFFLINE über das Sync-System
                            java.util.UUID uuid = Bukkit.getOfflinePlayer(targetName).getUniqueId();
                            de.crafterteam.core.api.CrafterAPI.sync().load(uuid).thenAccept(data ->
                                    plugin.getServer().getScheduler().runTask(plugin.plugin(), () -> {
                                        if (data == null) {
                                            admin.sendMessage(Text.prefixed(
                                                    "<error>Keine Sync-Daten – Spieler war noch nie online."));
                                            return;
                                        }
                                        var holder = new OfflineEditListener.OfflineHolder(uuid, column);
                                        var inv = Bukkit.createInventory(holder, ((size + 8) / 9) * 9,
                                                Text.mm("<accent><bold>OFFLINE</bold></accent> <dark_gray>┃ <gray>"
                                                        + targetName + " <dark_gray>(" + column + ")"));
                                        holder.inventory = inv;
                                        var items = column.equals("ec") ? data.enderchest() : data.inventory();
                                        for (int i = 0; i < Math.min(items.length, inv.getSize()); i++) {
                                            inv.setItem(i, items[i]);
                                        }
                                        admin.openInventory(inv);
                                        admin.sendMessage(Text.prefixed(
                                                "<gray>OFFLINE-Bearbeitung – Änderungen greifen beim nächsten Join."));
                                    }));
                            return com.mojang.brigadier.Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> armorsee(AdminPlugin plugin) {
        return targeted(plugin, "armorsee", (admin, target) -> {
            plugin.log(admin, "ARMORSEE", target);
            var holder = new OfflineEditListener.ArmorHolder(target.getUniqueId());
            var inv = Bukkit.createInventory(holder, 9,
                    Text.mm("<accent><bold>ʀüꜱᴛᴜɴɢ</bold></accent> <dark_gray>┃ <gray>"
                            + target.getName() + " <dark_gray>(editierbar)"));
            holder.inventory = inv;
            var equipment = target.getInventory();
            inv.setItem(0, equipment.getHelmet());
            inv.setItem(1, equipment.getChestplate());
            inv.setItem(2, equipment.getLeggings());
            inv.setItem(3, equipment.getBoots());
            inv.setItem(5, equipment.getItemInOffHand());
            admin.openInventory(inv);
        });
    }

    public static LiteralCommandNode<CommandSourceStack> heal(AdminPlugin plugin) {
        return targeted(plugin, "heal", (admin, target) -> {
            plugin.log(admin, "HEAL", target);
            var maxHealth = target.getAttribute(Attribute.MAX_HEALTH);
            target.setHealth(maxHealth != null ? maxHealth.getValue() : 20.0);
            target.setFireTicks(0);
            target.sendMessage(Text.prefixed("<success>Du wurdest geheilt."));
            admin.sendMessage(Text.prefixed("<success><white>" + target.getName() + "</white> geheilt."));
        });
    }

    public static LiteralCommandNode<CommandSourceStack> feed(AdminPlugin plugin) {
        return targeted(plugin, "feed", (admin, target) -> {
            plugin.log(admin, "FEED", target);
            target.setFoodLevel(20);
            target.setSaturation(20f);
            target.sendMessage(Text.prefixed("<success>Du wurdest gesättigt."));
            admin.sendMessage(Text.prefixed("<success><white>" + target.getName() + "</white> gesättigt."));
        });
    }

    public static LiteralCommandNode<CommandSourceStack> fly(AdminPlugin plugin) {
        return targeted(plugin, "fly", (admin, target) -> {
            plugin.log(admin, "FLY", target);
            boolean enabled = !target.getAllowFlight();
            target.setAllowFlight(enabled);
            if (!enabled) target.setFlying(false);
            target.sendMessage(Text.prefixed("<gray>Flugmodus: "
                    + (enabled ? "<success>AN" : "<error>AUS")));
            if (!admin.equals(target)) {
                admin.sendMessage(Text.prefixed("<gray>Flugmodus für <white>" + target.getName()
                        + "</white>: " + (enabled ? "<success>AN" : "<error>AUS")));
            }
        });
    }

    /* ── Tab-Vervollständigung ────────────────────── */

    /** Online-Spieler (normale Admin-Befehle). */
    private static com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> online() {
        return (ctx, b) -> {
            Bukkit.getOnlinePlayers().forEach(p -> b.suggest(p.getName()));
            return b.buildFuture();
        };
    }

    /** ALLE bekannten Spieler (für Sync-Befehle wie /invsee & /ecsee, die offline können). */
    private static com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> allPlayers() {
        return (ctx, b) -> {
            int count = 0;
            for (var offline : Bukkit.getOfflinePlayers()) {
                if (offline.getName() != null && count++ < 80) b.suggest(offline.getName());
            }
            Bukkit.getOnlinePlayers().forEach(p -> b.suggest(p.getName()));
            return b.buildFuture();
        };
    }

    /* ── Gemeinsames Gerüst: /befehl [Spieler] mit Permission ── */

    private static LiteralCommandNode<CommandSourceStack> targeted(
            AdminPlugin plugin, String name, BiConsumer<Player, Player> action) {
        return Commands.literal(name)
                .requires(src -> src.getSender().hasPermission("crafterteam.admin." + name))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests(online())
                        .executes(ctx -> run(ctx, action, false)))
                .executes(ctx -> run(ctx, action, true))
                .build();
    }

    private static int run(CommandContext<CommandSourceStack> ctx,
                           BiConsumer<Player, Player> action, boolean self) {
        if (!(ctx.getSource().getSender() instanceof Player admin)) {
            ctx.getSource().getSender().sendMessage(Text.prefixed("<error>Nur für Spieler."));
            return Command.SINGLE_SUCCESS;
        }
        Player target = self ? admin
                : Bukkit.getPlayerExact(StringArgumentType.getString(ctx, "spieler"));
        if (target == null) {
            admin.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
            return Command.SINGLE_SUCCESS;
        }
        action.accept(admin, target);
        return Command.SINGLE_SUCCESS;
    }

}
