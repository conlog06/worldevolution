package de.crafterteam.gameplay.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * /kopf [Spieler]  – Spielerkopf kaufen (kostenpflichtig)
 * /sign [Text]     – Item in der Hand signieren (nur EINMAL möglich, kostenpflichtig)
 * /unsign          – Signatur entfernen (nur der Signierer selbst)
 */
public final class SignCommands {

    private SignCommands() {}

    private static NamespacedKey signKey(GameplayPlugin plugin) {
        return new NamespacedKey(plugin, "signed_by");
    }

    public static LiteralCommandNode<CommandSourceStack> kopf(GameplayPlugin plugin) {
        return Commands.literal("kopf")
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                buyHead(plugin, player, StringArgumentType.getString(ctx, "spieler")))))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        buyHead(plugin, player, player.getName())))
                .build();
    }

    private static void buyHead(GameplayPlugin plugin, Player player, String targetName) {
        long cost = plugin.getConfig().getLong("extras.head-cost", 25_000);
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null || !eco.withdraw(player.getUniqueId(), cost)) {
            player.sendMessage(Text.prefixed("<error>Nicht genug Coins <gray>("
                    + (eco == null ? "?" : eco.format(cost)) + ")"));
            return;
        }
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(Bukkit.getOfflinePlayer(targetName));
        meta.displayName(Text.item("<accent>Kopf von " + targetName));
        head.setItemMeta(meta);
        player.getInventory().addItem(head).values().forEach(rest ->
                player.getWorld().dropItemNaturally(player.getLocation(), rest));
        player.sendMessage(Text.prefixed("<success>Kopf von <white>" + targetName
                + "</white> gekauft <gray>(" + eco.format(cost) + ")"));
    }

    public static LiteralCommandNode<CommandSourceStack> sign(GameplayPlugin plugin) {
        return Commands.literal("sign")
                .then(Commands.argument("text", StringArgumentType.greedyString())
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            ItemStack item = player.getInventory().getItemInMainHand();
                            if (item.getType() == Material.AIR) {
                                player.sendMessage(Text.prefixed("<error>Halte ein Item in die Haupthand."));
                                return;
                            }
                            var meta = item.getItemMeta();
                            if (meta.getPersistentDataContainer()
                                    .has(signKey(plugin), PersistentDataType.STRING)) {
                                player.sendMessage(Text.prefixed(
                                        "<error>Dieses Item ist bereits signiert – nur EINMAL möglich!"));
                                return;
                            }
                            long cost = plugin.getConfig().getLong("extras.sign-cost", 10_000);
                            var eco = CrafterAPI.economy().orElse(null);
                            if (eco == null || !eco.withdraw(player.getUniqueId(), cost)) {
                                player.sendMessage(Text.prefixed("<error>Nicht genug Coins <gray>("
                                        + (eco == null ? "?" : eco.format(cost)) + ")"));
                                return;
                            }
                            String text = StringArgumentType.getString(ctx, "text");
                            List<Component> lore = meta.lore() == null
                                    ? new ArrayList<>() : new ArrayList<>(meta.lore());
                            lore.add(Text.item(""));
                            lore.add(Text.item("<gold>✒ Signiert von <white>" + player.getName()));
                            lore.add(Text.item("<gray>„" + text + "\u201C"));
                            meta.lore(lore);
                            meta.getPersistentDataContainer().set(signKey(plugin),
                                    PersistentDataType.STRING, player.getUniqueId().toString());
                            item.setItemMeta(meta);
                            player.sendMessage(Text.prefixed("<success>Item signiert! <gray>(" + eco.format(cost) + ")"));
                        })))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        player.sendMessage(Text.prefixed("<gray>Nutzung: <primary>/sign [Text]"))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> unsign(GameplayPlugin plugin) {
        return Commands.literal("unsign")
                .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                    ItemStack item = player.getInventory().getItemInMainHand();
                    if (item.getType() == Material.AIR || !item.hasItemMeta()) {
                        player.sendMessage(Text.prefixed("<error>Halte das signierte Item in die Haupthand."));
                        return;
                    }
                    var meta = item.getItemMeta();
                    String signer = meta.getPersistentDataContainer()
                            .get(signKey(plugin), PersistentDataType.STRING);
                    if (signer == null) {
                        player.sendMessage(Text.prefixed("<error>Dieses Item ist nicht signiert."));
                        return;
                    }
                    if (!signer.equals(player.getUniqueId().toString())) {
                        player.sendMessage(Text.prefixed("<error>Nur der Signierer kann die Signatur entfernen."));
                        return;
                    }
                    List<Component> lore = meta.lore() == null
                            ? new ArrayList<>() : new ArrayList<>(meta.lore());
                    if (lore.size() >= 3) {
                        lore.subList(lore.size() - 3, lore.size()).clear();
                    }
                    meta.lore(lore.isEmpty() ? null : lore);
                    meta.getPersistentDataContainer().remove(signKey(plugin));
                    item.setItemMeta(meta);
                    player.sendMessage(Text.prefixed("<success>Signatur entfernt."));
                }))
                .build();
    }

    private static int asPlayer(CommandSourceStack source, Consumer<Player> action) {
        if (source.getSender() instanceof Player player) {
            action.accept(player);
        } else {
            source.getSender().sendMessage(Text.prefixed("<error>Nur für Spieler."));
        }
        return Command.SINGLE_SUCCESS;
    }
}
