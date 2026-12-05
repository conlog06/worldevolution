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

    @Override
    public void onLoad() {
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(RankCommand.create(this),
                    "Rang-Verwaltung", List.of("rang", "ranks"));
            event.registrar().register(
                    io.papermc.paper.command.brigadier.Commands.literal("rangshop")
                            .executes(ctx -> {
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

        CrafterAPI.registerRanks(ranks);
        getServer().getPluginManager().registerEvents(new RankListener(this), plugin());
        getLogger().info("CrafterRanks aktiviert – " + ranks.all().size() + " Ränge geladen.");
    }

    public RankManager ranks() { return ranks; }
}
