package de.crafterteam.gameplay.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * /rtp                – zufälliger Teleport in die Ressourcenwelt
 * /tpa [Spieler]      – Teleport-Anfrage
 * /tpaccept, /tpdeny  – Anfrage annehmen/ablehnen
 */
public final class TeleportCommands {

    private TeleportCommands() {}

    /* ── RTP ──────────────────────────────────────── */

    public static LiteralCommandNode<CommandSourceStack> rtp(GameplayPlugin plugin) {
        return Commands.literal("rtp")
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new de.crafterteam.gameplay.gui.WorldsMenu(plugin, player).open()))
                .build();
    }

    /** Vom Welten-GUI aufgerufen – Gate (Citybuild) wird dort geprüft. */
    public static void randomTeleport(GameplayPlugin plugin, Player player, World world, int attempt) {
        if (attempt >= 12) {
            player.sendMessage(Text.prefixed("<error>Kein sicherer Ort gefunden – versuch es nochmal."));
            return;
        }
        int radius = plugin.getConfig().getInt("wild.rtp-radius", 5000);
        var rng = ThreadLocalRandom.current();
        int x = rng.nextInt(-radius, radius + 1);
        int z = rng.nextInt(-radius, radius + 1);

        world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    Integer y = findSafeY(world, x, z);
                    // Aether: im geladenen Chunk nach einer Insel suchen statt sofort neu würfeln
                    if (y == null && world.equals(plugin.aetherWorld())) {
                        var rng2 = ThreadLocalRandom.current();
                        for (int tries = 0; tries < 12 && y == null; tries++) {
                            int ax = (x & ~15) + rng2.nextInt(16);
                            int az = (z & ~15) + rng2.nextInt(16);
                            for (int ay = 130; ay > 80; ay--) {
                                if (world.getBlockAt(ax, ay, az).getType().isSolid()
                                        && world.getBlockAt(ax, ay + 1, az).getType().isAir()
                                        && world.getBlockAt(ax, ay + 2, az).getType().isAir()) {
                                    player.teleportAsync(new Location(world, ax + 0.5, ay + 1, az + 0.5));
                                    player.sendMessage(Text.prefixed(
                                            "<success>Teleportiert! <gray>(<white>" + ax + " / " + az
                                            + "</white>) – hier kannst du frei farmen."));
                                    return;
                                }
                            }
                        }
                    }
                    if (y == null) {
                        randomTeleport(plugin, player, world, attempt + 1);
                        return;
                    }
                    player.teleportAsync(new Location(world, x + 0.5, y + 1, z + 0.5));
                    player.sendMessage(Text.prefixed("<success>Teleportiert! <gray>(<white>"
                            + x + " / " + z + "</white>) – hier kannst du frei farmen."));
                }));
    }

    /** Nether: Scan unter dem Dach; sonst höchster Block. Null = unsicher. */
    private static Integer findSafeY(World world, int x, int z) {
        if (world.getEnvironment() == World.Environment.NETHER) {
            for (int y = 96; y > 33; y--) {
                Material ground = world.getBlockAt(x, y, z).getType();
                if (ground.isSolid() && ground != Material.MAGMA_BLOCK
                        && world.getBlockAt(x, y + 1, z).getType().isAir()
                        && world.getBlockAt(x, y + 2, z).getType().isAir()) {
                    return y;
                }
            }
            return null;
        }
        int y = world.getHighestBlockYAt(x, z);
        if (y <= world.getMinHeight() + 1) return null; // End-Void
        Material ground = world.getBlockAt(x, y, z).getType();
        if (ground == Material.WATER || ground == Material.LAVA || !ground.isSolid()) return null;
        return y;
    }

    /* ── TPA ──────────────────────────────────────── */

    public static LiteralCommandNode<CommandSourceStack> tpa(GameplayPlugin plugin) {
        return Commands.literal("tpa")
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            Player target = Bukkit.getPlayerExact(
                                    StringArgumentType.getString(ctx, "spieler"));
                            if (target == null || target.equals(player)) {
                                player.sendMessage(Text.prefixed("<error>Spieler nicht gefunden."));
                                return;
                            }
                            plugin.tpa().request(player.getUniqueId(), target.getUniqueId());
                            player.sendMessage(Text.prefixed("<gray>Anfrage an <primary>"
                                    + target.getName() + "</primary> gesendet."));
                            target.sendMessage(Text.prefixed("<primary>" + player.getName()
                                    + "</primary> <gray>möchte sich zu dir teleportieren: "
                                    + "<click:run_command:'/tpaccept'><success>[Annehmen]</success></click> "
                                    + "<click:run_command:'/tpdeny'><error>[Ablehnen]</error></click>"));
                        })))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        player.sendMessage(Text.prefixed("<gray>Nutzung: <primary>/tpa [Spieler]"))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> tpaccept(GameplayPlugin plugin) {
        return Commands.literal("tpaccept")
                .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                    UUID requester = plugin.tpa().consume(player.getUniqueId());
                    Player other = requester == null ? null : Bukkit.getPlayer(requester);
                    if (other == null) {
                        player.sendMessage(Text.prefixed("<error>Keine offene Anfrage."));
                        return;
                    }
                    other.teleportAsync(player.getLocation());
                    player.sendMessage(Text.prefixed("<success>Anfrage angenommen."));
                    other.sendMessage(Text.prefixed("<success>Teleportiert zu <primary>"
                            + player.getName() + "</primary>."));
                }))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> tpdeny(GameplayPlugin plugin) {
        return Commands.literal("tpdeny")
                .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                    player.sendMessage(Text.prefixed(plugin.tpa().deny(player.getUniqueId())
                            ? "<gray>Anfrage abgelehnt."
                            : "<error>Keine offene Anfrage."));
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
