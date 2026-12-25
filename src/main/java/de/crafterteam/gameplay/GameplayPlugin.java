package de.crafterteam.gameplay;

import de.crafterteam.gameplay.achievements.AchievementManager;
import de.crafterteam.gameplay.auction.AuctionManager;
import de.crafterteam.gameplay.battlepass.BattlepassManager;
import de.crafterteam.gameplay.jobs.JobManager;
import de.crafterteam.gameplay.cosmetics.CosmeticsManager;
import de.crafterteam.gameplay.crates.CrateManager;
import de.crafterteam.gameplay.npc.BossManager;
import de.crafterteam.gameplay.npc.NpcManager;
import de.crafterteam.gameplay.city.CityGenerator;
import de.crafterteam.gameplay.city.CityListener;
import de.crafterteam.gameplay.city.PlotManager;
import de.crafterteam.gameplay.command.CityCommand;
import de.crafterteam.gameplay.command.IslandCommand;
import de.crafterteam.gameplay.command.MenuCommand;
import de.crafterteam.gameplay.command.TeleportCommands;
import de.crafterteam.gameplay.island.IslandManager;
import de.crafterteam.gameplay.island.ThemeIslands;
import de.crafterteam.gameplay.island.VoidGenerator;
import de.crafterteam.gameplay.listener.GameplayListener;
import de.crafterteam.gameplay.luckyblock.LuckyBlockManager;
import de.crafterteam.gameplay.oneblock.OneBlockManager;
import de.crafterteam.gameplay.quests.DailyRewards;
import de.crafterteam.gameplay.quests.QuestManager;
import de.crafterteam.gameplay.scoreboard.GameScoreboard;
import de.crafterteam.gameplay.util.TpaManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * CrafterGameplay – der Spielmodus "CrafterWorld":
 * OneBlock als Start ▸ Insel wächst zum Skyblock ▸ LuckyBlocks & Phasen ▸ gemeinsame Citybuild-Stadt.
 */
public final class GameplayPlugin extends JavaPlugin {

    /* ── Module (früher eigene Plugins) ───────────── */

    private static GameplayPlugin instance;
    private final java.util.List<de.crafterteam.core.module.Module> modules = new java.util.ArrayList<>();
    private de.crafterteam.core.CrafterCorePlugin coreModule;
    private de.crafterteam.bank.BankPlugin bankModule;
    private de.crafterteam.ranks.RankPlugin rankModule;
    private de.crafterteam.social.SocialPlugin socialModule;
    private de.crafterteam.admin.AdminPlugin adminModule;
    private de.crafterteam.anticheat.AntiCheatPlugin antiCheatModule;
    private de.crafterteam.gameplay.network.NetworkHooks network;
    private de.crafterteam.gameplay.path.PathManager paths;

    public static GameplayPlugin instance() { return instance; }

    /**
     * Welche Module laufen? modules.&lt;name&gt;: true | false | auto.
     * auto: Social & Strafen aus, wenn das Netzwerk (BungeeSystem/LobbySystem) sie übernimmt; Ränge aus, wenn LuckPerms da ist.
     */
    private boolean moduleOn(String key, boolean autoValue) {
        String v = String.valueOf(getConfig().get("modules." + key, "auto")).toLowerCase();
        return switch (v) {
            case "true", "on", "an" -> true;
            case "false", "off", "aus" -> false;
            default -> autoValue;
        };
    }

    /** Netzwerk-Modus: Freunde/Clans/Strafen/Chat laufen über BungeeSystem + LobbySystem. */
    public boolean networkMode() {
        String v = getConfig().getString("network.mode", "auto").toLowerCase();
        if (v.equals("on") || v.equals("true")) return true;
        if (v.equals("off") || v.equals("false")) return false;
        var pm = getServer().getPluginManager();
        return pm.getPlugin("BungeeSystemAddon") != null || pm.getPlugin("LobbySystem") != null;
    }

    /** Generator-Version des Aethers – bei einer neuen Version wird die alte Farmwelt einmal neu erzeugt. */
    private static final int AETHER_VERSION = 2;

    private void resetOldAether(String name) {
        java.io.File folder = new java.io.File(getServer().getWorldContainer(), name);
        java.io.File marker = new java.io.File(folder, "worldevolution-aether.txt");
        if (!folder.isDirectory() || !getConfig().getBoolean("aether.reset-on-update", true)) return;
        int version = 1;
        try {
            if (marker.isFile()) version = Integer.parseInt(java.nio.file.Files.readString(marker.toPath()).trim());
        } catch (Exception ignored) {
        }
        if (version >= AETHER_VERSION) return;
        getLogger().warning("Neuer Aether (Version " + AETHER_VERSION + ") – alte Farmwelt '" + name + "' wird neu erzeugt.");
        try (var walk = java.nio.file.Files.walk(folder.toPath())) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (Exception e) {
            getLogger().warning("Alter Aether konnte nicht gelöscht werden: " + e.getMessage());
        }
    }

    private void markAetherVersion(World world) {
        try {
            java.nio.file.Files.writeString(new java.io.File(world.getWorldFolder(), "worldevolution-aether.txt").toPath(),
                    String.valueOf(AETHER_VERSION));
        } catch (Exception ignored) {
        }
        world.setSpawnFlags(true, true);
    }

    /** config-version 2/3: neue Welt-/Dungeon-/Event-Bosse und neue Bereiche aus den Defaults übernehmen. */
    private void migrateConfig() {
        int version = getConfig().isSet("config-version") ? getConfig().getInt("config-version") : 1;
        if (version >= 3) return;
        var defaults = getConfig().getDefaults();
        var bossTypes = defaults == null ? null : defaults.getConfigurationSection("boss.types");
        if (bossTypes != null) {
            if (version < 2) getConfig().set("boss.types", null);
            for (String key : bossTypes.getKeys(false)) {
                if (getConfig().isSet("boss.types." + key)) continue;
                var sec = bossTypes.getConfigurationSection(key);
                if (sec != null) getConfig().createSection("boss.types." + key, sec.getValues(true));
            }
        }
        getConfig().set("config-version", 3);
        saveConfig();
        getLogger().info("config.yml aktualisiert (Version 3): neue Bosse (Dungeons, Frostkönig).");
    }

    /** Bereiche, in denen neue Einstellungen einzeln nachgetragen werden (eigene Werte bleiben unangetastet). */
    private static final java.util.List<String> MERGE = java.util.List.of("features", "hub", "story", "npcs", "rentals", "arena", "events",
            "aether-content", "elections", "stock-market", "skills", "web-api", "player-shops", "city-events", "discord", "houses", "citizens", "mounts", "help", "boss", "travel", "daynight", "board", "clan-fight", "minigames", "treasure", "challenges", "backups", "admin-stats", "merchant", "city-treasury", "siege", "new-year", "post", "perf", "lang", "clan-level", "city-rules", "cosmetics", "npcs", "economy", "worth", "plot-market", "minions", "loans", "island-extras", "bounty", "lag-guard", "tutorial", "afk", "lottery", "votes", "wedding", "prestige", "crypt", "ledger", "block-log", "talismans", "spawners", "build-contest", "wild", "aether");

    /** Fehlende Einstellungen aus der mitgelieferten config ergänzen – ganz neue Bereiche komplett, bekannte Bereiche Schlüssel für Schlüssel. */
    private void completeConfig() {
        var defaults = getConfig().getDefaults();
        if (defaults == null) return;
        int added = 0;
        for (String top : defaults.getKeys(false)) {
            if (!getConfig().isSet(top)) {
                getConfig().set(top, defaults.get(top));
                added++;
                continue;
            }
            if (!MERGE.contains(top) || !defaults.isConfigurationSection(top)) continue;
            for (String key : defaults.getConfigurationSection(top).getKeys(true)) {
                String path = top + "." + key;
                if (defaults.isConfigurationSection(path) || getConfig().isSet(path)) continue;
                getConfig().set(path, defaults.get(path));
                added++;
            }
        }
        if (added > 0) {
            saveConfig();
            getLogger().info("config.yml: " + added + " neue Einstellung(en) ergänzt.");
        }
    }

    private void migrateLegacyConfig() {
        java.io.File target = new java.io.File(getDataFolder(), "config.yml");
        java.io.File legacy = new java.io.File(getDataFolder().getParentFile(), "CrafterGameplay/config.yml");
        if (!target.exists() && legacy.isFile()) {
            try {
                getDataFolder().mkdirs();
                java.nio.file.Files.copy(legacy.toPath(), target.toPath());
                getLogger().info("CrafterGameplay/config.yml → WorldEvolution/config.yml übernommen.");
            } catch (java.io.IOException e) {
                getLogger().warning("Alte Config konnte nicht übernommen werden: " + e.getMessage());
            }
        }
    }

    private void loadModules() {
        boolean network = networkMode();
        coreModule = new de.crafterteam.core.CrafterCorePlugin(this);
        modules.add(coreModule);
        if (moduleOn("bank", true)) modules.add(bankModule = new de.crafterteam.bank.BankPlugin(this));
        if (moduleOn("ranks", true)) modules.add(rankModule = new de.crafterteam.ranks.RankPlugin(this));
        if (moduleOn("social", !network)) modules.add(socialModule = new de.crafterteam.social.SocialPlugin(this));
        if (moduleOn("admin", true)) {
            adminModule = new de.crafterteam.admin.AdminPlugin(this);
            adminModule.setPunish(moduleOn("punish", !network));
            modules.add(adminModule);
        }
        if (moduleOn("anticheat", true)) modules.add(antiCheatModule = new de.crafterteam.anticheat.AntiCheatPlugin(this));
        StringBuilder list = new StringBuilder();
        for (var m : modules) list.append(list.isEmpty() ? "" : ", ").append(m.name());
        getLogger().info("Module: " + list + (network ? " · Netzwerk-Modus (BungeeSystem/LobbySystem)" : ""));
    }

    public de.crafterteam.core.CrafterCorePlugin coreModule() { return coreModule; }
    public de.crafterteam.bank.BankPlugin bankModule() { return bankModule; }
    public de.crafterteam.ranks.RankPlugin rankModule() { return rankModule; }
    public de.crafterteam.social.SocialPlugin socialModule() { return socialModule; }
    public de.crafterteam.admin.AdminPlugin adminModule() { return adminModule; }
    public de.crafterteam.anticheat.AntiCheatPlugin antiCheatModule() { return antiCheatModule; }
    public de.crafterteam.gameplay.network.NetworkHooks network() { return network; }
    private de.crafterteam.gameplay.network.NetworkClans netClans;
    public de.crafterteam.gameplay.network.NetworkClans netClans() { return netClans; }
    public de.crafterteam.gameplay.path.PathManager paths() { return paths; }

    private World islandWorld;
    private World cityWorld;
    private World wildWorld;
    private World wildNether;
    private World wildEnd;
    private World aetherWorld;
    private TpaManager tpa;
    private QuestManager quests;
    private DailyRewards rewards;
    private AuctionManager auctions;
    private AchievementManager achievements;
    private CrateManager crates;
    private CosmeticsManager cosmetics;
    private NpcManager npcs;
    private BossManager boss;
    private JobManager jobs;
    private BattlepassManager battlepass;
    private de.crafterteam.gameplay.fishing.FishingManager fishing;
    private de.crafterteam.gameplay.premium.PremiumPerks premium;
    private de.crafterteam.gameplay.items.CustomItemManager customItems;
    private de.crafterteam.gameplay.homes.HomeManager homes;
    private de.crafterteam.gameplay.warp.WarpManager warps;
    private de.crafterteam.gameplay.booster.BoosterManager boosters;
    private PlotManager plots;
    private IslandManager islands;
    private ThemeIslands themes;
    private OneBlockManager oneBlock;
    private LuckyBlockManager luckyBlocks;
    private GameScoreboard scoreboard;

    @Override
    public void onLoad() {
        instance = this;
        migrateLegacyConfig();
        saveDefaultConfig();
        loadModules();
        for (var m : modules) {
            try {
                m.onLoad();
            } catch (Exception e) {
                getLogger().log(java.util.logging.Level.SEVERE, "Modul " + m.name() + " konnte nicht laden", e);
            }
        }
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            if (features != null) features.commands(event.registrar()); // Events, Aether-Inhalte, Skills …
            // Netzwerk-Clans: Clanbank & Clantresor (BungeeSystem-Clans)
            if (networkMode() && !moduleOn("social", false)) {
                if (netClans == null) netClans = new de.crafterteam.gameplay.network.NetworkClans(this);
                event.registrar().register(netClans.bankCommand(), "Clanbank (WE-Geld)", List.of("cbank"));
                event.registrar().register(netClans.vaultCommand(), "Clantresor", List.of("ctresor", "clanvault"));
            }
            event.registrar().register(
                    IslandCommand.create(this),
                    "World Evolution Insel-Befehl",
                    List.of("island", "insel", "ob"));
            event.registrar().register(
                    MenuCommand.create(this),
                    "World Evolution Hauptmenü",
                    List.of("hauptmenu", "we"));
            event.registrar().register(
                    de.crafterteam.gameplay.command.PathCommands.skyblock(this),
                    "Zu deiner Skyblock-Insel (oder freischalten)",
                    List.of("sb"));
            event.registrar().register(
                    de.crafterteam.gameplay.command.PathCommands.citybuild(this),
                    "Zu deinem Citybuild-Grundstück (oder freischalten)",
                    List.of("cb"));
            event.registrar().register(
                    CityCommand.create(this),
                    "Citybuild-Grundstücke",
                    List.of("stadt", "plot"));
            event.registrar().register(TeleportCommands.rtp(this),
                    "Zufalls-Teleport in die Ressourcenwelt", List.of("wild"));
            event.registrar().register(TeleportCommands.tpa(this),
                    "Teleport-Anfrage senden", List.of());
            event.registrar().register(TeleportCommands.tpaccept(this),
                    "TPA annehmen", List.of("tpyes"));
            event.registrar().register(TeleportCommands.tpdeny(this),
                    "TPA ablehnen", List.of("tpno"));
            event.registrar().register(de.crafterteam.gameplay.command.ExtraCommands.shop(this),
                    "Server-Shop", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.ExtraCommands.top(this),
                    "Leaderboards", List.of("leaderboard", "bestenliste"));
            event.registrar().register(de.crafterteam.gameplay.command.ExtraCommands.auction(this),
                    "Auktionshaus", List.of("auktion", "auctionhouse"));
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.trade(this),
                    "Trade-System", List.of("tauschen"));
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.crates(this),
                    "Crates öffnen", List.of("kisten"));
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.crateGive(this),
                    "Crate-Keys vergeben (Admin)", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.cosmetics(this),
                    "Cosmetics: Trails & Pets (klassisch)", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.achievements(this),
                    "Skyblock-Achievements", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.npc(this),
                    "NPC-System (Admin)", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.boss(this),
                    "Welt-Boss (Admin)", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.jobs(this),
                    "Jobsystem", List.of("berufe"));
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.battlepass(this),
                    "Battlepass", List.of("battlepass"));
            event.registrar().register(de.crafterteam.gameplay.command.SignCommands.kopf(this),
                    "Spielerkopf kaufen", List.of("head"));
            event.registrar().register(de.crafterteam.gameplay.command.SignCommands.sign(this),
                    "Item signieren", List.of("signieren"));
            event.registrar().register(de.crafterteam.gameplay.command.SignCommands.unsign(this),
                    "Signatur entfernen", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.fische(this),
                    "Fisch-Sammlung", List.of("fishes", "sammlung"));
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.fischverkauf(this),
                    "Alle Fische verkaufen", List.of("sellfish"));
            event.registrar().register(premium.islandfly(), "Premium: Insel-Fly", List.of());
            event.registrar().register(premium.enderchest(), "Premium: Enderchest", List.of("enderchest"));
            event.registrar().register(premium.workbench(), "Premium: Werkbank", List.of("workbench", "craft"));
            event.registrar().register(premium.hat(), "Premium: Hut", List.of());
            event.registrar().register(premium.kit(), "Premium: Tages-Kit", List.of());
            event.registrar().register(premium.selfheal(), "Premium: Selbstheilung", List.of());
            event.registrar().register(premium.back(), "Premium: Zurück zum Todespunkt", List.of());
            event.registrar().register(premium.rename(), "Premium: Item umbenennen", List.of());
            event.registrar().register(premium.xpbottle(), "Premium: XP-Flaschen", List.of());
            event.registrar().register(premium.ptime(), "Premium: Persönliche Zeit", List.of());
            event.registrar().register(premium.cityfly(), "Premium: City-Fly", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.WarpCommands.warp(this),
                    "Warps (GUI)", List.of("warps"));
            event.registrar().register(de.crafterteam.gameplay.command.WarpCommands.setwarp(this),
                    "Warp setzen (Admin)", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.WarpCommands.delwarp(this),
                    "Warp löschen (Admin)", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.WarpCommands.pwarp(this),
                    "Playerwarps mit ⭐-Bewertung", List.of("playerwarp", "pw"));
            event.registrar().register(de.crafterteam.gameplay.command.WarpCommands.booster(this),
                    "Booster (❖ Kristalle)", List.of("boosters"));
            event.registrar().register(de.crafterteam.gameplay.command.WarpCommands.crystals(this),
                    "Kristalle vergeben (Admin)", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.stats(this),
                    "Spieler-Stats", List.of("statistik"));
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.citem(this),
                    "CustomItems vergeben (Admin)", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.home(this),
                    "Homes (GUI)", List.of("homes"));
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.sethome(this),
                    "Home setzen", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.delhome(this),
                    "Home löschen", List.of());
            event.registrar().register(de.crafterteam.gameplay.command.FunCommands.isadmin(this),
                    "Insel-Admin", List.of());
        });
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        migrateConfig();
        completeConfig();
        for (var m : modules) {
            try {
                m.onEnable();
            } catch (Exception e) {
                getLogger().log(java.util.logging.Level.SEVERE, "Modul " + m.name() + " konnte nicht starten", e);
            }
        }
        if (!de.crafterteam.core.api.CrafterAPI.database().isConnected()) {
            getLogger().severe("Ohne Datenbank kann WorldEvolution nicht laufen – bitte plugins/WorldEvolution/core.yml prüfen.");
        }

        // Inselwelt (Void) erstellen/laden
        String worldName = getConfig().getString("world.name", "crafter_islands");
        this.islandWorld = ensureGenerator(new WorldCreator(worldName).generator(new VoidGenerator()), VoidGenerator.class);

        // Citybuild-Welt (World Evolution Endstufe)
        this.plots = new PlotManager(this);
        this.cityWorld = ensureGenerator(new WorldCreator(getConfig().getString("city.world", "crafter_city"))
                .generator(new CityGenerator(plots.cellSize(), plots.roadWidth(), plots.groundY())), CityGenerator.class);

        // Ressourcenwelt (normale Generierung) für /rtp
        this.wildWorld = new WorldCreator(getConfig().getString("wild.world", "crafter_wild"))
                .createWorld();
        this.wildNether = new WorldCreator(getConfig().getString("wild.nether-world", "crafter_nether"))
                .environment(World.Environment.NETHER).createWorld();
        this.wildEnd = new WorldCreator(getConfig().getString("wild.end-world", "crafter_end"))
                .environment(World.Environment.THE_END).createWorld();
        this.tpa = new TpaManager(getConfig().getLong("tpa.timeout-seconds", 60));

        this.paths = new de.crafterteam.gameplay.path.PathManager(this);
        this.farmGuard = new de.crafterteam.gameplay.path.FarmWorldGuard(this);
        getServer().getPluginManager().registerEvents(farmGuard, this);
        this.islands = new IslandManager(this);
        this.themes = new ThemeIslands(this);
        this.oneBlock = new OneBlockManager(this);
        this.luckyBlocks = new LuckyBlockManager(this);
        this.scoreboard = new GameScoreboard(this);
        this.quests = new QuestManager(this);
        this.rewards = new DailyRewards(this);
        this.auctions = new AuctionManager(this);
        this.achievements = new AchievementManager(this);
        this.crates = new CrateManager(this);
        this.cosmetics = new CosmeticsManager(this);
        this.npcs = new NpcManager(this);
        this.boss = new BossManager(this);
        this.jobs = new JobManager(this);
        this.battlepass = new BattlepassManager(this);
        this.fishing = new de.crafterteam.gameplay.fishing.FishingManager(this);
        this.premium = new de.crafterteam.gameplay.premium.PremiumPerks(this);
        this.customItems = new de.crafterteam.gameplay.items.CustomItemManager(this);
        this.homes = new de.crafterteam.gameplay.homes.HomeManager(this);
        this.warps = new de.crafterteam.gameplay.warp.WarpManager(this);
        this.boosters = new de.crafterteam.gameplay.booster.BoosterManager(this);
        de.crafterteam.gameplay.npc.ModelNpcs.init(this, (float) getConfig().getDouble("npcs.model-yaw-offset", 0));
        this.features = new de.crafterteam.gameplay.content.Features(this);
        features.create();
        String aetherName = getConfig().getString("wild.aether-world", "crafter_aether");
        resetOldAether(aetherName);
        this.aetherWorld = new WorldCreator(aetherName)
                .generator(new de.crafterteam.gameplay.wild.AetherGenerator(oneBlock.luckyMaterial()))
                .createWorld();
        if (aetherWorld != null) {
            aetherWorld.getPopulators().add(new de.crafterteam.gameplay.wild.AetherDecorator());
            markAetherVersion(aetherWorld);
            var aetherListener = new de.crafterteam.gameplay.wild.AetherListener(this);
            getServer().getPluginManager().registerEvents(aetherListener, this);
            aetherListener.start();
        }

        islands.createTables()
                .thenCompose(v -> themes.createTables())
                .thenCompose(v -> plots.createTables())
                .thenCompose(v -> paths.migrate())
                .thenCompose(v -> quests.createTables())
                .thenCompose(v -> rewards.createTables())
                .thenCompose(v -> auctions.createTables())
                .thenCompose(v -> auctions.loadAll())
                .thenCompose(v -> achievements.createTables())
                .thenCompose(v -> cosmetics.createTables())
                .thenCompose(v -> npcs.createTables())
                .thenCompose(v -> npcs.loadAll())
                .thenCompose(v -> jobs.createTables())
                .thenCompose(v -> battlepass.createTables())
                .thenCompose(v -> fishing.createTables())
                .thenCompose(v -> homes.createTables())
                .thenCompose(v -> warps.createTables())
                .thenCompose(v -> boosters.createTables())
                .thenCompose(v -> plots.loadAll())
                .exceptionally(ex -> {
            getLogger().severe("Insel-Tabellen konnten nicht erstellt werden: " + ex.getMessage());
            return null;
        });

        getServer().getPluginManager().registerEvents(new GameplayListener(this), this);
        getServer().getPluginManager().registerEvents(new CityListener(this), this);
        getServer().getPluginManager().registerEvents(npcs, this);
        getServer().getPluginManager().registerEvents(boss, this);
        getServer().getPluginManager().registerEvents(jobs, this);
        getServer().getPluginManager().registerEvents(fishing, this);
        getServer().getPluginManager().registerEvents(premium, this);
        getServer().getPluginManager().registerEvents(customItems, this);
        // Seltene Strukturen in ALLEN Farmwelten (Überwelt/Nether/End je eigene Typen)
        var structures = new de.crafterteam.gameplay.wild.WildStructures(this);
        if (wildWorld != null) wildWorld.getPopulators().add(structures);
        if (wildNether != null) wildNether.getPopulators().add(structures);
        if (wildEnd != null) wildEnd.getPopulators().add(structures);
        if (aetherWorld != null) aetherWorld.getPopulators().add(structures); // ☁ Himmelstempel, Wolkenschrein, Sturmturm …
        cosmetics.startTask();
        boss.startTask();
        // Achievement-Check alle 5 Sekunden
        getServer().getScheduler().runTaskTimer(this,
                () -> getServer().getOnlinePlayers().forEach(achievements::check), 100L, 100L);
        scoreboard.startTask();

        // Netzwerk: BungeeSystem (/skyblock, /citybuild vom Proxy), LobbySystem (Stats), LuckPerms-Ränge
        this.network = new de.crafterteam.gameplay.network.NetworkHooks(this);
        network.start();
        if (networkMode() && !moduleOn("social", false)) {
            if (netClans == null) netClans = new de.crafterteam.gameplay.network.NetworkClans(this);
            netClans.start();
        }
        paths.start(); // Stadt-Meilensteine + Profil-Abschluss
        features.enable();

        // Autosave alle 5 Minuten
        getServer().getScheduler().runTaskTimerAsynchronously(this,
                () -> islands.saveAll(), 20L * 300, 20L * 300);

        getLogger().info("World Evolution geladen – OneBlock ▸ Inselwelt ▸ LuckyBlocks ▸ Citybuild (bald).");
    }

    /**
     * Paper 26 lädt Welten aus world/dimensions schon beim Serverstart – dann OHNE unseren Generator
     * (neue Chunks würden normale Landschaft/Ozean bekommen). Hier wird so eine Welt entladen und mit
     * dem richtigen Generator neu geladen. Bereits erzeugte Chunks bleiben, wie sie sind.
     */
    public World ensureGenerator(WorldCreator creator, Class<?> generatorType) {
        World w = getServer().getWorld(creator.name());
        if (w != null && (w.getGenerator() == null || !generatorType.isInstance(w.getGenerator()))) {
            getLogger().warning("Welt " + creator.name() + " wurde ohne " + generatorType.getSimpleName() + " geladen – lade sie neu …");
            w.getPlayers().forEach(p -> p.teleport(getServer().getWorlds().getFirst().getSpawnLocation()));
            if (!getServer().unloadWorld(w, true)) {
                getLogger().severe("Welt " + creator.name() + " konnte nicht entladen werden – neue Chunks bekommen normales Terrain! "
                        + "Lösung: in bukkit.yml unter worlds: " + creator.name() + ": generator: WorldEvolution eintragen oder die Welt aus world/dimensions entfernen.");
                return w;
            }
        }
        World created = creator.createWorld();
        if (created != null && created.getGenerator() != null && generatorType.isInstance(created.getGenerator()))
            getLogger().info("Welt " + creator.name() + " mit " + generatorType.getSimpleName() + " geladen ✔");
        return created;
    }

    /** bukkit.yml: worlds.<name>.generator: WorldEvolution */
    @Override
    public org.bukkit.generator.ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        if (worldName.equals(getConfig().getString("world.name", "crafter_islands"))) return new VoidGenerator();
        if (worldName.equals(getConfig().getString("minigames.maze-world", "crafter_maze"))) return new VoidGenerator();
        if (worldName.equals(getConfig().getString("crypt.world", "crafter_crypt"))) return new VoidGenerator();
        if (worldName.equals(getConfig().getString("build-contest.world", "crafter_build"))) return new VoidGenerator();
        if (worldName.equals(getConfig().getString("city.world", "crafter_city")) && plots != null)
            return new CityGenerator(plots.cellSize(), plots.roadWidth(), plots.groundY());
        return null;
    }

    @Override
    public void onDisable() {
        if (features != null) features.disable();
        de.crafterteam.gameplay.npc.ModelNpcs.shutdown();
        if (islands != null) islands.saveAll();
        if (npcs != null) npcs.despawnAll();
        if (network != null) network.stop();
        if (netClans != null) netClans.flush();
        for (int i = modules.size() - 1; i >= 0; i--) {
            try {
                modules.get(i).onDisable();
            } catch (Exception e) {
                getLogger().warning("Modul " + modules.get(i).name() + ": " + e.getMessage());
            }
        }
    }

    /* ── Zugriff für Manager & Listener ───────────── */

    public World islandWorld() { return islandWorld; }
    public World cityWorld() { return cityWorld; }
    public PlotManager plots() { return plots; }
    public World wildWorld() { return wildWorld; }
    public World wildNether() { return wildNether; }
    public World wildEnd() { return wildEnd; }
    public TpaManager tpa() { return tpa; }
    public QuestManager quests() { return quests; }
    public DailyRewards rewards() { return rewards; }
    public AuctionManager auctions() { return auctions; }
    public AchievementManager achievements() { return achievements; }
    public CrateManager crates() { return crates; }
    public CosmeticsManager cosmetics() { return cosmetics; }
    public NpcManager npcs() { return npcs; }
    public BossManager boss() { return boss; }

    /** 💰 Globaler Preis-Faktor für Käufe (Shop, Grundstücke, Themen-Inseln, Mieten …) – economy.price-multiplier */
    public long price(long base) {
        return Math.round(base * getConfig().getDouble("economy.price-multiplier", 2.0));
    }
    public JobManager jobs() { return jobs; }
    public BattlepassManager battlepass() { return battlepass; }
    public de.crafterteam.gameplay.fishing.FishingManager fishing() { return fishing; }
    public de.crafterteam.gameplay.items.CustomItemManager customItems() { return customItems; }
    public de.crafterteam.gameplay.homes.HomeManager homes() { return homes; }
    public de.crafterteam.gameplay.warp.WarpManager warps() { return warps; }
    public de.crafterteam.gameplay.booster.BoosterManager boosters() { return boosters; }
    public World aetherWorld() { return aetherWorld; }
    private de.crafterteam.gameplay.content.Features features;
    private de.crafterteam.gameplay.path.FarmWorldGuard farmGuard;
    public de.crafterteam.gameplay.path.FarmWorldGuard farmGuard() { return farmGuard; }
    public de.crafterteam.gameplay.content.Features features() { return features; }
    public IslandManager islands() { return islands; }
    public ThemeIslands themes() { return themes; }
    public OneBlockManager oneBlock() { return oneBlock; }
    public LuckyBlockManager luckyBlocks() { return luckyBlocks; }
    public GameScoreboard scoreboard() { return scoreboard; }

    public int spacing() { return getConfig().getInt("world.island-spacing", 512); }
    public int islandY() { return getConfig().getInt("world.island-y", 100); }
}
