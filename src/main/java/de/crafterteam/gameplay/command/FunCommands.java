package de.crafterteam.gameplay.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.gui.AchievementsMenu;
import de.crafterteam.gameplay.gui.CosmeticsMenu;
import de.crafterteam.gameplay.gui.BattlepassMenu;
import de.crafterteam.gameplay.gui.CratesMenu;
import de.crafterteam.gameplay.gui.FishMenu;
import de.crafterteam.gameplay.gui.HomesMenu;
import de.crafterteam.gameplay.gui.JobsMenu;
import de.crafterteam.gameplay.gui.StatsMenu;
import de.crafterteam.gameplay.trade.TradeSession;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** /trade, /crates, /crate give, /cosmetics, /achievements, /npc create, /boss spawn */
public final class FunCommands {

    private static final Map<UUID, UUID> tradeRequests = new ConcurrentHashMap<>(); // Ziel → Anfragender

    private FunCommands() {}

    public static LiteralCommandNode<CommandSourceStack> trade(GameplayPlugin plugin) {
        return Commands.literal("trade")
                .then(Commands.literal("accept")
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            UUID requester = tradeRequests.remove(player.getUniqueId());
                            Player other = requester == null ? null : Bukkit.getPlayer(requester);
                            if (other == null) {
                                player.sendMessage(Text.prefixed("<error>Keine offene Trade-Anfrage."));
                                return;
                            }
                            new TradeSession(plugin, other, player).start();
                        })))
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests(onlinePlayers())
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            Player target = Bukkit.getPlayerExact(
                                    StringArgumentType.getString(ctx, "spieler"));
                            if (target == null || target.equals(player)) {
                                player.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
                                return;
                            }
                            tradeRequests.put(target.getUniqueId(), player.getUniqueId());
                            player.sendMessage(Text.prefixed("<gray>Trade-Anfrage an <primary>"
                                    + target.getName() + "</primary> gesendet."));
                            target.sendMessage(Text.prefixed("<primary>" + player.getName()
                                    + "</primary> <gray>möchte mit dir traden: "
                                    + "<click:run_command:'/trade accept'><success>[Annehmen]</success></click>"));
                        })))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        player.sendMessage(Text.prefixed("<gray>Nutzung: <primary>/trade [Spieler]"))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> crates(GameplayPlugin plugin) {
        return Commands.literal("crates")
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new CratesMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> crateGive(GameplayPlugin plugin) {
        return Commands.literal("crate")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.crates"))
                .then(Commands.literal("give")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .then(Commands.argument("crate", StringArgumentType.word())
                                        .suggests((ctx, b) -> {
                                            plugin.crates().all().forEach(c -> b.suggest(c.id()));
                                            return b.buildFuture();
                                        })
                                        .then(Commands.argument("anzahl", IntegerArgumentType.integer(1, 64))
                                                .executes(ctx -> {
                                                    Player target = Bukkit.getPlayerExact(
                                                            StringArgumentType.getString(ctx, "spieler"));
                                                    var crate = plugin.crates().byId(
                                                            StringArgumentType.getString(ctx, "crate"));
                                                    if (target == null || crate == null) {
                                                        ctx.getSource().getSender().sendMessage(Text.prefixed(
                                                                "<error>Spieler oder Crate nicht gefunden."));
                                                        return Command.SINGLE_SUCCESS;
                                                    }
                                                    plugin.crates().giveKey(target, crate,
                                                            IntegerArgumentType.getInteger(ctx, "anzahl"));
                                                    return Command.SINGLE_SUCCESS;
                                                })))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> cosmetics(GameplayPlugin plugin) {
        return Commands.literal("cosmetics")
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new CosmeticsMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> achievements(GameplayPlugin plugin) {
        return Commands.literal("achievements")
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new AchievementsMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> jobs(GameplayPlugin plugin) {
        return Commands.literal("jobs")
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new JobsMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> battlepass(GameplayPlugin plugin) {
        return Commands.literal("bp")
                .then(Commands.literal("buy")
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            if (plugin.battlepass().buyPremium(player)) {
                                new BattlepassMenu(plugin, player).open();
                            }
                        })))
                .then(Commands.literal("give")
                        .requires(src -> src.getSender().hasPermission("crafterteam.admin.bp"))
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .then(Commands.argument("xp", IntegerArgumentType.integer(1))
                                        .executes(ctx -> {
                                            Player target = Bukkit.getPlayerExact(
                                                    StringArgumentType.getString(ctx, "spieler"));
                                            if (target != null) {
                                                plugin.battlepass().addXp(target,
                                                        IntegerArgumentType.getInteger(ctx, "xp"));
                                                ctx.getSource().getSender().sendMessage(Text.prefixed(
                                                        "<success>BP-XP vergeben."));
                                            }
                                            return Command.SINGLE_SUCCESS;
                                        }))))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new BattlepassMenu(plugin, player).open()))
                .build();
    }

    /** Online-Spieler-Vorschläge für Tab-Vervollständigung. */
    public static com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> onlinePlayers() {
        return (ctx, b) -> {
            Bukkit.getOnlinePlayers().forEach(p -> b.suggest(p.getName()));
            return b.buildFuture();
        };
    }

    public static LiteralCommandNode<CommandSourceStack> home(GameplayPlugin plugin) {
        return Commands.literal("home")
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            if (ctx.getSource().getSender() instanceof Player player) {
                                plugin.homes().homesOf(player.getUniqueId()).keySet().forEach(b::suggest);
                            }
                            return b.buildFuture();
                        })
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            var home = plugin.homes().homesOf(player.getUniqueId())
                                    .get(StringArgumentType.getString(ctx, "name").toLowerCase());
                            if (home == null) {
                                player.sendMessage(Text.prefixed("<error>Home nicht gefunden."));
                                return;
                            }
                            plugin.homes().teleport(player, home);
                        })))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new HomesMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> sethome(GameplayPlugin plugin) {
        return Commands.literal("sethome")
                .then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.homes().set(player,
                                        StringArgumentType.getString(ctx, "name")))))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        plugin.homes().set(player, "home")))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> delhome(GameplayPlugin plugin) {
        return Commands.literal("delhome")
                .then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> asPlayer(ctx.getSource(), player ->
                                plugin.homes().delete(player,
                                        StringArgumentType.getString(ctx, "name")))))
                .build();
    }

    /** Admin: /isadmin delete|setphase|addlevel [Spieler] ... */
    public static LiteralCommandNode<CommandSourceStack> isadmin(GameplayPlugin plugin) {
        return Commands.literal("isadmin")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.island"))
                .then(Commands.literal("delete")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(ctx -> {
                                    Player target = Bukkit.getPlayerExact(
                                            StringArgumentType.getString(ctx, "spieler"));
                                    var sender = ctx.getSource().getSender();
                                    if (target == null) {
                                        sender.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
                                        return Command.SINGLE_SUCCESS;
                                    }
                                    plugin.islands().byOwner(target.getUniqueId()).ifPresentOrElse(island ->
                                            plugin.islands().deleteProfile(island).thenRun(() ->
                                                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                                                        sender.sendMessage(Text.prefixed(
                                                                "<success>Aktives Profil von <white>"
                                                                + target.getName() + "</white> gelöscht."));
                                                        target.sendMessage(Text.prefixed(
                                                                "<error>Dein aktives Profil wurde von einem Admin gelöscht."));
                                                        plugin.islands().load(target.getUniqueId());
                                                    })),
                                            () -> sender.sendMessage(Text.prefixed("<error>Kein aktives Profil.")));
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(Commands.literal("setphase")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .then(Commands.argument("phase", IntegerArgumentType.integer(0, 3))
                                        .executes(ctx -> adminIsland(plugin, ctx, island -> {
                                            while (island.phase() < IntegerArgumentType
                                                    .getInteger(ctx, "phase")) {
                                                island.advancePhase();
                                            }
                                            plugin.islands().save(island);
                                        })))))
                .then(Commands.literal("addlevel")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .then(Commands.argument("level", IntegerArgumentType.integer(1, 1000))
                                        .executes(ctx -> adminIsland(plugin, ctx, island -> {
                                            // 1 Level = 50 abgebaute Blöcke
                                            for (int i = 0; i < IntegerArgumentType
                                                    .getInteger(ctx, "level") * 50; i++) {
                                                island.incrementBroken();
                                            }
                                            plugin.islands().save(island);
                                        })))))
                .build();
    }

    private static int adminIsland(GameplayPlugin plugin,
                                   com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx,
                                   java.util.function.Consumer<de.crafterteam.gameplay.island.Island> action) {
        Player target = Bukkit.getPlayerExact(StringArgumentType.getString(ctx, "spieler"));
        var sender = ctx.getSource().getSender();
        if (target == null) {
            sender.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
            return Command.SINGLE_SUCCESS;
        }
        plugin.islands().byOwner(target.getUniqueId()).ifPresentOrElse(island -> {
            action.accept(island);
            plugin.scoreboard().update(target);
            sender.sendMessage(Text.prefixed("<success>Profil von <white>" + target.getName()
                    + "</white> angepasst <dark_gray>(Phase " + island.phase()
                    + ", Level " + island.level() + ")"));
        }, () -> sender.sendMessage(Text.prefixed("<error>Kein aktives Profil.")));
        return Command.SINGLE_SUCCESS;
    }

    public static LiteralCommandNode<CommandSourceStack> stats(GameplayPlugin plugin) {
        return Commands.literal("stats")
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests(onlinePlayers())
                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                            Player target = Bukkit.getPlayerExact(
                                    StringArgumentType.getString(ctx, "spieler"));
                            if (target == null) {
                                player.sendMessage(Text.prefixed("<error>Spieler muss online sein."));
                                return;
                            }
                            new StatsMenu(plugin, player, target).open();
                        })))
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new StatsMenu(plugin, player, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> citem(GameplayPlugin plugin) {
        return Commands.literal("citem")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.citem"))
                .then(Commands.literal("give")
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .then(Commands.argument("item", StringArgumentType.word())
                                        .suggests((ctx, b) -> {
                                            plugin.customItems().ids().forEach(b::suggest);
                                            return b.buildFuture();
                                        })
                                        .executes(ctx -> {
                                            Player target = Bukkit.getPlayerExact(
                                                    StringArgumentType.getString(ctx, "spieler"));
                                            var item = plugin.customItems().create(
                                                    StringArgumentType.getString(ctx, "item"));
                                            if (target == null || item == null) {
                                                ctx.getSource().getSender().sendMessage(Text.prefixed(
                                                        "<error>Spieler oder Item nicht gefunden."));
                                                return Command.SINGLE_SUCCESS;
                                            }
                                            target.getInventory().addItem(item);
                                            target.sendMessage(Text.prefixed(
                                                    "<success>CustomItem erhalten!"));
                                            return Command.SINGLE_SUCCESS;
                                        }))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> fische(GameplayPlugin plugin) {
        return Commands.literal("fische")
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        new FishMenu(plugin, player).open()))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> fischverkauf(GameplayPlugin plugin) {
        return Commands.literal("fischverkauf")
                .executes(ctx -> asPlayer(ctx.getSource(), player ->
                        plugin.fishing().sellAll(player)))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> npc(GameplayPlugin plugin) {
        return Commands.literal("npc")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.npc"))
                .executes(ctx -> {
                    ctx.getSource().getSender().sendMessage(de.crafterteam.core.text.Text.mm(
                            "<gold><bold>/npc</bold></gold>\n<yellow>/npc create <aktion> [skin:<name>|skin:-] <name> <gray>– NPC hier (skin:- = 3D-Modell)"
                            + "\n<yellow>/npc list <gray>– alle NPCs\n<yellow>/npc remove <gray>– nächsten NPC entfernen"
                            + "\n<yellow>/storynpc list <gray>– Story-NPCs"));
                    return 1;
                })
                .then(Commands.literal("remove").executes(ctx -> asPlayer(ctx.getSource(), p -> plugin.npcs().removeNearest(p))))
                .then(Commands.literal("list").executes(ctx -> asPlayer(ctx.getSource(), p -> plugin.npcs().list(p))))
                .then(Commands.literal("create")
                        .then(Commands.argument("aktion", StringArgumentType.word())
                                .suggests((ctx, b) -> {
                                    for (String a : new String[]{"SKYBLOCK", "CITYBUILD", "START", "MENU", "SHOP", "AH", "BANK", "STORY",
                                            "SKILLS", "SCHMIEDE", "EVENTSHOP", "PETS", "BOERSE", "CLANWAR", "WAHL", "WELTEN", "WARPS", "JOBS", "CRATES", "MOEBEL", "REISE", "BRETT", "RENNEN", "PARKOUR", "SCHATZ", "ERFOLGE", "CHALLENGES", "SAMMELBUCH"}) b.suggest(a);
                                    return b.buildFuture();
                                })
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(ctx -> asPlayer(ctx.getSource(), player -> {
                                            String name = StringArgumentType.getString(ctx, "name");
                                            String skin = null;
                                            // Optional: "skin:Notch Mein NPC-Name"
                                            if (name.startsWith("skin:")) {
                                                int space = name.indexOf(' ');
                                                if (space > 5) {
                                                    skin = name.substring(5, space);
                                                    name = name.substring(space + 1);
                                                }
                                            }
                                            plugin.npcs().create(player, name,
                                                    StringArgumentType.getString(ctx, "aktion"), skin);
                                        })))))
                .build();
    }

    public static LiteralCommandNode<CommandSourceStack> boss(GameplayPlugin plugin) {
        return Commands.literal("boss")
                .requires(src -> src.getSender().hasPermission("crafterteam.admin.boss"))
                .then(Commands.literal("spawn")
                        .executes(ctx -> {
                            plugin.boss().spawnBoss();
                            ctx.getSource().getSender().sendMessage(Text.prefixed("<success>Welt-Boss gespawnt."));
                            return Command.SINGLE_SUCCESS;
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
