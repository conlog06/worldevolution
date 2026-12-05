package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** 🎁 Daily Rewards mit Streak-Anzeige. */
public final class RewardsMenu extends Menu {

    private final GameplayPlugin plugin;

    public RewardsMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ʀᴇᴡᴀʀᴅꜱ</bold></accent> <dark_gray>┃ <gray>Daily Streak", 5);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        var rewards = plugin.rewards();
        var state = rewards.stateOf(viewer.getUniqueId());
        boolean canClaim = rewards.canClaim(viewer.getUniqueId());
        String formatted = CrafterAPI.economy()
                .map(eco -> eco.format(rewards.nextReward(viewer.getUniqueId())))
                .orElse("–");

        item(4, ItemBuilder.of(Material.CLOCK)
                .name("<accent><bold>🎁 Daily Streak</bold></accent>")
                .lore("<primary>✦ <gray>Aktueller Streak <dark_gray>» <white>Tag " + state.streak(),
                      "<primary>✦ <gray>Nächste Belohnung <dark_gray>» <white>" + formatted, "",
                      "<gray>Jeden Tag abholen = Streak steigt.",
                      "<gray>Einen Tag verpasst = Reset auf Tag 1!")
                .glow(true).build());

        button(22, ItemBuilder.of(canClaim ? Material.CHEST_MINECART : Material.MINECART)
                        .name(canClaim ? "<success><bold>Belohnung abholen!</bold></success>"
                                       : "<gray>Heute schon abgeholt")
                        .lore(canClaim ? "<gray>Wert <dark_gray>» <white>" + formatted
                                       : "<gray>Komm morgen wieder für Tag " + (state.streak() + 1) + "!",
                              "", canClaim ? "<primary>▶ Klicke!" : "<dark_gray>Streak läuft weiter ✔")
                        .glow(canClaim).build(),
                e -> {
                    if (rewards.claim(viewer)) refresh();
                });

        button(36, ItemBuilder.of(Material.ARROW).name("<primary>◀ Hauptmenü").build(),
                e -> new MainMenu(plugin, viewer).open());
        closeButton(40);
        fill();
    }
}
