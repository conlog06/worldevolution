package de.crafterteam.gameplay.gui;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.util.Progression;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * /menu – Hauptmenü von World Evolution.
 * Kategorien: Profil, OneBlock, Inseln, Citybuild, LuckyBlocks,
 * Quests, Achievements, Economy, Rewards, Einstellungen.
 */
public final class MainMenu extends Menu {

    private final GameplayPlugin plugin;

    public MainMenu(GameplayPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ᴡᴏʀʟᴅ ᴇᴠᴏʟᴜᴛɪᴏɴ</bold></accent> <dark_gray>┃ <gray>Menü", 6);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        var islandOpt = plugin.islands().byOwner(viewer.getUniqueId());
        Progression.Stage stage = Progression.of(islandOpt);
        String coins = CrafterAPI.economy()
                .map(eco -> eco.format(eco.cachedBalance(viewer.getUniqueId())))
                .orElse("–");

        // 👤 Profil (Klick öffnet Profil-Verwaltung)
        button(4, ItemBuilder.of(Material.PLAYER_HEAD).skull(viewer)
                .name("<accent><bold>👤 " + viewer.getName() + "</bold></accent>")
                .lore("<primary>✦ <gray>Stufe <dark_gray>» " + stage.name(),
                      "<primary>✦ <gray>Nächstes Ziel <dark_gray>» <white>" + stage.next(),
                      "<primary>✦ <gray>Coins <dark_gray>» <white>" + coins,
                      "<primary>✦ <gray>Insel-Level <dark_gray>» <white>"
                              + islandOpt.map(i -> String.valueOf(i.level())).orElse("–"),
                      "<primary>✦ <gray>Profile <dark_gray>» <white>"
                              + plugin.islands().usedSlots(viewer.getUniqueId())
                              + " <dark_gray>/ <white>" + plugin.islands().maxProfiles(viewer), "",
                      "<primary>▶ Klicke für die Profil-Verwaltung")
                .glow(true).build(),
                e -> new ProfilesMenu(plugin, viewer).open());

        // 🗂 Bereiche: alle weiteren Features als Knöpfe
        int[] areaSlots = {10, 11, 12, 14, 15, 16};
        for (int i = 0; i < areaSlots.length; i++) {
            var area = de.crafterteam.gameplay.content.MenuHub.AREAS.get(i);
            button(areaSlots[i], ItemBuilder.of(area.icon()).name(area.title())
                            .lore("<gray>" + area.desc(), "", "<primary>▶ Klicke").build(),
                    e -> new de.crafterteam.gameplay.content.MenuHub(plugin, viewer, area).open());
        }

        // ⚡ OneBlock
        button(19, ItemBuilder.of(Material.GRASS_BLOCK)
                        .name("<accent><bold>⚡ OneBlock</bold></accent>")
                        .lore("<gray>Zum Origin OneBlock teleportieren.",
                              islandOpt.map(i -> "<primary>✦ <gray>Phase <dark_gray>» "
                                      + plugin.oneBlock().phaseOf(i).name()).orElse("<gray>Noch keine Insel"),
                              "", "<primary>▶ Klicke").build(),
                e -> islandOpt.filter(island -> island.skyUnlocked()).ifPresentOrElse(island -> {
                    viewer.closeInventory();
                    plugin.islands().teleportHome(viewer, island);
                }, () -> new PathMenu(plugin, viewer).open()));

        // 🌍 Skyblock & Citybuild (Startwahl / Freischaltung)
        button(40, ItemBuilder.of(Material.COMPASS)
                        .name("<accent><bold>🌍 Skyblock & Citybuild</bold></accent>")
                        .lore(islandOpt.map(i -> "<primary>✦ <gray>Start <dark_gray>» " + i.startPath().display)
                                        .orElse("<gray>Wähle deinen Start!"),
                              islandOpt.map(i -> "<primary>✦ <gray>Skyblock " + (i.skyUnlocked() ? "<success>✔" : "<error>🔒")
                                      + " <dark_gray>· <gray>Citybuild " + (i.cityUnlocked() ? "<success>✔" : "<error>🔒")).orElse(""),
                              "", "<primary>▶ Klicke").glow(islandOpt.isEmpty()).build(),
                e -> new PathMenu(plugin, viewer).open());

        // 🏆 Achievements
        button(20, ItemBuilder.of(Material.GOLDEN_APPLE)
                        .name("<accent><bold>🏆 Achievements</bold></accent>")
                        .lore("<gray>Erfolge mit Coin-Belohnung.", "", "<primary>▶ Klicke").build(),
                e -> new AchievementsMenu(plugin, viewer).open());

        // 🏝 Inseln
        button(21, ItemBuilder.of(Material.HEART_OF_THE_SEA)
                        .name("<accent><bold>🏝 Inseln</bold></accent>")
                        .lore("<gray>8 Themen-Inseln freischalten:",
                              "<gray>Wald, Wüste, Vulkan, Eis,",
                              "<gray>Dschungel, Mine, Nether, End", "",
                              "<primary>▶ Klicke").build(),
                e -> new IslandsMenu(plugin, viewer).open());

        // ✨ Cosmetics
        button(22, ItemBuilder.of(Material.NETHER_STAR)
                        .name("<accent><bold>✨ Cosmetics</bold></accent>")
                        .lore("<gray>Trails & Pets für deinen Style.", "", "<primary>▶ Klicke").build(),
                e -> new CosmeticsMenu(plugin, viewer).open());

        // 🏙 Citybuild
        button(23, ItemBuilder.of(Material.BRICKS)
                        .name("<accent><bold>🏙 Citybuild</bold></accent>")
                        .lore("<gray>Die gemeinsame Welt mit riesigen",
                              "<gray>Grundstücken (100x100 ▸ 300x300).",
                              islandOpt.map(i -> i.cityUnlocked()).orElse(false) ? "<success>✔ <gray>Freigeschaltet"
                                      : "<gray>Freischaltung <dark_gray>» <white>" + plugin.paths().cityRequiredThemes()
                                              + " Themen-Inseln", "",
                              "<primary>▶ Klicke").build(),
                e -> new CityMenu(plugin, viewer).open());

        // 🍀 LuckyBlocks
        button(25, ItemBuilder.of(Material.SPONGE)
                        .name("<accent><bold>🍀 LuckyBlocks</bold></accent>")
                        .lore("<gray>Seltenheiten:",
                              "<white>Common <dark_gray>• <aqua>Rare <dark_gray>• <light_purple>Epic",
                              "<gold>Legendary <dark_gray>• <gradient:#ff0055:#ffaa00>Mythic</gradient>", "",
                              "<gray>Erscheinen am OneBlock – je seltener,",
                              "<gray>desto größer die Belohnung!").build(),
                e -> { });

        // 🎁 Crates
        button(24, ItemBuilder.of(Material.TRIPWIRE_HOOK)
                        .name("<accent><bold>🎁 Crates</bold></accent>")
                        .lore("<gray>Öffne Crates mit deinen Keys.",
                              "<gray>Trade <dark_gray>» <primary>/trade [Spieler]", "",
                              "<primary>▶ Klicke").build(),
                e -> new CratesMenu(plugin, viewer).open());

        // 💼 Jobs
        button(28, ItemBuilder.of(Material.IRON_PICKAXE)
                        .name("<accent><bold>💼 Jobs</bold></accent>")
                        .lore("<gray>6 Berufe – verdiene Geld & XP.", "", "<primary>▶ Klicke").build(),
                e -> new JobsMenu(plugin, viewer).open());

        // 🎫 Battlepass
        button(30, ItemBuilder.of(Material.NAME_TAG)
                        .name("<accent><bold>🎫 Battlepass</bold></accent>"
                                + (plugin.battlepass().stateOf(viewer.getUniqueId()).premium() ? " <gold>★" : ""))
                        .lore("<gray>Level <dark_gray>» <white>"
                                        + plugin.battlepass().levelOf(viewer.getUniqueId())
                                        + " <dark_gray>/ <white>" + plugin.battlepass().maxLevel(),
                              "<gray>50 Level, Free- & Premium-Track", "", "<primary>▶ Klicke").build(),
                e -> new BattlepassMenu(plugin, viewer).open());

        // 🛒 Shop
        button(29, ItemBuilder.of(Material.EMERALD)
                        .name("<accent><bold>🛒 Shop</bold></accent>")
                        .lore("<gray>Kaufen & verkaufen für Bargeld.", "",
                              "<primary>▶ Klicke").build(),
                e -> new ShopMenu(plugin, viewer).open());

        // 🌍 Welten (Farmwelten – erst ab Citybuild)
        button(31, ItemBuilder.of(Material.COMPASS)
                        .name("<accent><bold>🌍 Welten</bold></accent>")
                        .lore("<gray>Farmwelten für Ressourcen (/rtp).",
                              "<gray>Überwelt, Nether, End & Aether.",
                              "<gray>Freischaltung <dark_gray>» <white>Citybuild-Grundstück", "",
                              "<primary>▶ Klicke").build(),
                e -> new WorldsMenu(plugin, viewer).open());

        // 🏛 Auktionshaus
        button(33, ItemBuilder.of(Material.GOLDEN_HORSE_ARMOR)
                        .name("<accent><bold>🏛 Auktionshaus</bold></accent>")
                        .lore("<gray>Kaufe & verkaufe an andere Spieler.",
                              "<gray>Einstellen <dark_gray>» <primary>/ah sell [Preis]", "",
                              "<primary>▶ Klicke").build(),
                e -> new AuctionMenu(plugin, viewer).open());

        // 📜 Quests
        button(37, ItemBuilder.of(Material.WRITABLE_BOOK)
                        .name("<accent><bold>📜 Quests</bold></accent>")
                        .lore("<gray>Tägliche Aufgaben mit Coin-Belohnung.", "",
                              "<primary>▶ Klicke").build(),
                e -> new QuestsMenu(plugin, viewer).open());
        // 🏆 Leaderboards
        button(39, ItemBuilder.of(Material.GOLDEN_APPLE)
                        .name("<accent><bold>🏆 Leaderboards</bold></accent>")
                        .lore("<gray>Insel-Level, Reichste & Streaks.", "",
                              "<primary>▶ Klicke").build(),
                e -> {
                    viewer.closeInventory();
                    viewer.performCommand("top");
                });

        // 💰 Economy
        button(41, ItemBuilder.of(Material.GOLD_INGOT)
                        .name("<accent><bold>💰 Economy</bold></accent>")
                        .lore("<gray>Bank, Konten, Clanbank & <primary>/pay", "",
                              "<primary>▶ Klicke für die Bank").build(),
                e -> {
                    viewer.closeInventory();
                    viewer.performCommand("bank");
                });

        // 🎁 Rewards
        button(43, ItemBuilder.of(Material.CHEST_MINECART)
                        .name("<accent><bold>🎁 Rewards</bold></accent>")
                        .lore("<gray>Daily Reward mit Streak-Bonus!", "",
                              "<primary>▶ Klicke").build(),
                e -> new RewardsMenu(plugin, viewer).open());

        closeButton(49);
        fill();
    }
}
