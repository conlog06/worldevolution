package de.crafterteam.ranks;

import de.crafterteam.core.api.CrafterAPI;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;

import java.util.List;

/**
 * CrafterRanks – Rank- & Permissionsystem mit Tablist und Chat-Format.
 * Registriert sich als RankProvider: Scoreboard & Co. zeigen den Rang automatisch.
 */
public final class RankPlugin extends de.crafterteam.core.module.Module {

    public RankPlugin(org.bukkit.plugin.java.JavaPlugin plugin) {
        super(plugin, "Ränge", "ranks.yml", "CrafterRanks");
    }

    private RankManager ranks;
    /** Netzwerk-Ränge (wie LobbySystem) – null = eigenes Rangsystem */
    private NetworkRanks network;

    public NetworkRanks network() { return network; }

    /** Netzwerk-Modus? mode: auto | own | network (ranks.yml) */
    private boolean useNetwork() {
        String mode = getConfig().getString("mode", "auto").toLowerCase();
        if (mode.equals("network")) return true;
        if (mode.equals("own")) return false;
        var pm = getServer().getPluginManager();
        return pm.getPlugin("LobbySystem") != null || pm.getPlugin("BungeeSystemAddon") != null
                || pm.getPlugin("LuckPerms") != null;
    }

    /** Im Netzwerk werden Ränge in der Lobby gekauft und über LuckPerms vergeben. */
    public boolean networkBlocked(org.bukkit.command.CommandSender sender) {
        if (network == null) return false;
        sender.sendMessage(de.crafterteam.core.text.Text.prefixed(
                "<gray>Ränge gelten im ganzen Netzwerk: kaufen im <primary>Rang-Shop der Lobby</primary> (/hub), "
                        + "vergeben über <primary>LuckPerms</primary>. Deine Vorteile hier: <primary>/rank"));
        return true;
    }

    @Override
    public void onLoad() {
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(RankCommand.create(this),
                    "Rang-Verwaltung", List.of("rang", "ranks"));
            event.registrar().register(
                    io.papermc.paper.command.brigadier.Commands.literal("rangshop")
                            .executes(ctx -> {
                                if (networkBlocked(ctx.getSource().getSender())) return com.mojang.brigadier.Command.SINGLE_SUCCESS;
                                if (ctx.getSource().getSender() instanceof org.bukkit.entity.Player player) {
                                    new RankShopMenu(this, player).open();
                                }
                                return com.mojang.brigadier.Command.SINGLE_SUCCESS;
                            }).build(),
                    "Rangshop", List.of("rankshop", "buyrank"));
        });
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.ranks = new RankManager(this);

        ranks.createTables().exceptionally(ex -> {
            getLogger().severe("Rank-Tabelle konnte nicht erstellt werden: " + ex.getMessage());
            return null;
        });

        if (useNetwork()) {
            // gleiche Ränge wie im LobbySystem (lobbysystem.rank.*), WE-Vorteile über "perks"
            network = new NetworkRanks(this);
            CrafterAPI.registerRanks(network);
            getServer().getPluginManager().registerEvents(network, plugin());
            network.start();
            getLogger().info("Netzwerk-Ränge aktiv (wie LobbySystem) – " + network.all().size() + " Ränge.");
            return;
        }
        CrafterAPI.registerRanks(ranks);
        getServer().getPluginManager().registerEvents(new RankListener(this), plugin());
        getLogger().info("CrafterRanks aktiviert – " + ranks.all().size() + " Ränge geladen.");
    }

    public RankManager ranks() { return ranks; }
}
