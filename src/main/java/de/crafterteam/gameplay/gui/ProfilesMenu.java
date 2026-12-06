package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * 👤 Profile (Hypixel-Skyblock-Stil):
 * Jeder Slot = ein Profil (eigenes oder Co-op). Ein neues gibt es erst, wenn das aktuelle abgeschlossen ist.
 * Standard 2 Slots, per Rang bis 5 (crafterteam.profiles.3/4/5).
 */
public final class ProfilesMenu extends Menu {

    private static final int[] SLOTS = {11, 12, 13, 14, 15};

    private final GameplayPlugin plugin;

    public ProfilesMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴘʀᴏꜰɪʟᴇ</bold></accent> <dark_gray>┃ <gray>Deine Slots", 4);
        this.plugin = plugin;
    }

    @Override
    protected String background() {
        return "profiles";
    }

    @Override
    protected void build() {
        border();
        var islands = plugin.islands();
        List<Island> list = islands.profilesOf(viewer.getUniqueId());
        int max = islands.maxProfiles(viewer);
        Island activeIsland = islands.byOwner(viewer.getUniqueId()).orElse(null);

        item(4, ItemBuilder.of(Material.TOTEM_OF_UNDYING)
                .name("<accent><bold>👤 Deine Profile</bold></accent>")
                .lore("<primary>✦ <gray>Belegt <dark_gray>» <white>" + list.size()
                                + " <dark_gray>/ <white>" + max,
                      "<gray>Jedes Profil = kompletter Neuanfang.",
                      "<gray>Co-op-Einladungen belegen einen Slot!",
                      "<gray>Einladen <dark_gray>» <primary>/is invite [Spieler]")
                .glow(true).build());

        for (int slot = 0; slot < SLOTS.length; slot++) {
            if (slot < list.size()) {
                Island island = list.get(slot);
                boolean own = island.owner().equals(viewer.getUniqueId());
                boolean isActive = activeIsland != null && activeIsland.id() == island.id();
                var ownerPlayer = Bukkit.getOfflinePlayer(island.owner());

                var builder = (own ? ItemBuilder.of(Material.GRASS_BLOCK)
                                   : ItemBuilder.of(Material.PLAYER_HEAD).skull(ownerPlayer))
                        .name("<accent><bold>" + island.name() + "</bold></accent>"
                                + (isActive ? " <success>● Aktiv" : ""))
                        .lore("<primary>✦ <gray>Typ <dark_gray>» " + (own ? "<white>Eigenes Profil"
                                        : "<secondary>Co-op <gray>bei <white>" + ownerPlayer.getName()),
                              "<primary>✦ <gray>Phase <dark_gray>» "
                                        + plugin.oneBlock().phaseOf(island).name(),
                              "<primary>✦ <gray>Level <dark_gray>» <white>" + island.level(),
                              "<primary>✦ <gray>Status <dark_gray>» " + (island.completed() ? "<success>✔ Abgeschlossen"
                                      : island.owner().equals(viewer.getUniqueId()) ? "<yellow>in Arbeit" : "<gray>Co-op"),
                              "<primary>✦ <gray>Co-op <dark_gray>» <white>"
                                        + island.members().size() + " Mitglieder", "",
                              isActive ? "<gray>Dieses Profil ist aktiv."
                                       : plugin.paths().switcher().blocker(viewer) != null
                                               ? "<error>🔒 " + plugin.paths().switcher().blocker(viewer)
                                               : "<primary>▶ Klicke zum Wechseln <dark_gray>(" + CrafterAPI.economy()
                                                       .map(x -> x.format(plugin.paths().switcher().cost())).orElse("") + ", 5s)")
                        .glow(isActive);

                Island target = island;
                button(SLOTS[slot], builder.build(), e -> {
                    if (activeIsland == null || activeIsland.id() != target.id()) {
                        viewer.closeInventory();
                        plugin.paths().switcher().request(viewer, target);
                    }
                });
            } else if (slot < max && plugin.paths().unfinishedProfile(viewer.getUniqueId()).isPresent()) {
                Island open = plugin.paths().unfinishedProfile(viewer.getUniqueId()).get();
                var paths = plugin.paths();
                item(SLOTS[slot], ItemBuilder.of(Material.CLOCK)
                        .name("<gold><bold>Neues Profil</bold></gold> <dark_gray>🔒")
                        .lore("<gray>Schließe erst <white>" + open.name() + "</white> ab:", "",
                              (open.skyUnlocked() ? "<success>✔" : "<error>✖") + " <gray>Skyblock freigeschaltet",
                              (open.cityUnlocked() ? "<success>✔" : "<error>✖") + " <gray>Citybuild freigeschaltet",
                              (open.level() >= paths.completeIslandLevel() ? "<success>✔" : "<error>✖")
                                      + " <gray>Insel-Level <white>" + paths.completeIslandLevel() + " <dark_gray>(" + open.level() + ")",
                              (plugin.plots().byIsland(open.id()).map(p -> p.sizeIndex() + 1).orElse(0) >= paths.completePlotLevel()
                                      ? "<success>✔" : "<error>✖") + " <gray>Grundstück Stufe <white>" + paths.completePlotLevel(), "",
                              "<gold>Belohnung <dark_gray>» <white>Coins, Kristalle & Mythic-Key").build());
            } else if (slot < max) {
                button(SLOTS[slot], ItemBuilder.of(Material.LIME_DYE)
                                .name("<success><bold>+ Neues Profil</bold></success>")
                                .lore("<gray>Starte komplett von vorne:",
                                      "<gray>neuer OneBlock, neue Inselwelt.", "",
                                      "<primary>▶ Klicke zum Erstellen").build(),
                        e -> PathMenu.newProfile(plugin, viewer).open());
            } else {
                item(SLOTS[slot], ItemBuilder.of(Material.IRON_BARS)
                        .name("<error><bold>Gesperrter Slot</bold></error> <dark_gray>🔒")
                        .lore("<gray>Höhere Ränge schalten bis zu",
                              "<gray><white>5 Profile</white> frei!", "",
                              "<gray>Slot " + (slot + 1) + " <dark_gray>» <gold>Premium+").build());
            }
        }

        closeButton(31);
        fill();
    }
}
