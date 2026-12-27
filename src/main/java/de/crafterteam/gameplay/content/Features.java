package de.crafterteam.gameplay.content;

import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.List;

/** Registriert alle Inhalts-Features; jedes lässt sich unter {@code features.<name>: false} abschalten. */
public final class Features implements Listener {

    private final GameplayPlugin plugin;
    private final Store store = new Store();
    private final List<Feature> features = new ArrayList<>();

    public Features(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    public Store store() {
        return store;
    }

    private void add(String key, java.util.function.Supplier<Feature> factory) {
        if (!plugin.getConfig().getBoolean("features." + key, true)) return;
        try {
            Feature f = factory.get();
            features.add(f);
            if (f instanceof Listener l) plugin.getServer().getPluginManager().registerEvents(l, plugin);
        } catch (Throwable t) {
            plugin.getLogger().warning("Feature " + key + " konnte nicht starten: " + t);
        }
    }

    /** In onEnable (vor den Befehlen): Objekte anlegen. */
    public void create() {
        add("hub", () -> new Hub(plugin, this));
        add("rentals", () -> new Rentals(plugin, this));
        add("arena", () -> new Arena(plugin, this));
        add("city-guide", () -> new CityGuide(plugin, this));
        add("clans", () -> new ClanHub(plugin, this));
        add("orders", () -> new Orders(plugin, this));
        add("titles", () -> new Titles(plugin, this));
        add("seats", () -> new Seats(plugin, this));
        add("help", () -> new Help(plugin, this));
        add("citizens", () -> new Citizens(plugin, this));
        add("mounts", () -> new Mounts(plugin, this));
        add("city-events", () -> new CityEvents(plugin, this));
        add("discord", () -> new Discord(plugin));
        add("furniture", () -> new Furniture(plugin, this));
        add("fast-travel", () -> new FastTravel(plugin, this));
        add("daynight", () -> new DayNight(plugin, this));
        add("board", () -> new Board(plugin, this));
        add("clan-fight", () -> new ClanFight(plugin, this));
        features.add(new SafeInventory(plugin, this));
        plugin.getServer().getPluginManager().registerEvents((Listener) features.getLast(), plugin);
        add("minigames", () -> new Parkour(plugin, this));
        add("minigames", () -> new Races(plugin, this));
        add("treasure", () -> new Treasure(plugin, this));
        add("trophies", () -> new Trophies(plugin, this));
        add("challenges", () -> new Challenges(plugin, this));
        add("collection", () -> new Collection(plugin, this));
        add("backups", () -> new Backups(plugin, this));
        add("admin-stats", () -> new AdminStats(plugin, this));
        add("houses", () -> new Houses(plugin, this));
        add("merchant", () -> new Merchant(plugin, this));
        add("city-treasury", () -> new CityTreasury(plugin, this));
        add("siege", () -> new Siege(plugin, this));
        add("new-year", () -> new NewYear(plugin, this));
        add("event-plan", () -> new EventPlan(plugin, this));
        add("minigames", () -> new ArenaGames(plugin, this));
        add("minigames", () -> new HideSeek(plugin, this));
        add("minigames", () -> new Maze(plugin, this));
        add("cosmetics", () -> new Cosmetics(plugin, this));
        add("clan-level", () -> new ClanLevel(plugin, this));
        add("post", () -> new Post(plugin, this));
        add("discord", () -> new LiveStatus(plugin, this));
        add("perf", () -> new PerfWatch(plugin, this));
        add("city-rules", () -> new CityRules(plugin, this));
        add("recipes", () -> new Recipes(plugin, this));
        add("boss-forge", () -> new BossForge(plugin, this));
        add("worth", () -> new Worth(plugin, this));
        add("plot-market", () -> new PlotMarket(plugin, this));
        add("snowball-fight", () -> new SnowballFight(plugin, this));
        add("loans", () -> new Loans(plugin, this));
        add("minions", () -> new Minions(plugin, this));
        add("island-extras", () -> new IslandExtras(plugin, this));
        add("cooking", () -> new Cooking(plugin, this));
        add("bounty", () -> new Bounty(plugin, this));
        add("lag-guard", () -> new LagGuard(plugin, this));
        add("tutorial", () -> new Tutorial(plugin, this));
        add("afk", () -> new Afk(plugin, this));
        add("bestiary", () -> new Bestiary(plugin, this));
        add("museum", () -> new Museum(plugin, this));
        add("lottery", () -> new Lottery(plugin, this));
        add("votes", () -> new Votes(plugin, this));
        add("wedding", () -> new Wedding(plugin, this));
        add("prestige", () -> new Prestige(plugin, this));
        add("crypt", () -> new Crypt(plugin, this));
        add("self-test", () -> new SelfTest(plugin, this));
        add("ledger", () -> new Ledger(plugin, this));
        add("block-log", () -> new BlockLog(plugin, this));
        add("codes", () -> new Codes(plugin, this));
        add("backpack", () -> new Backpack(plugin, this));
        add("enchants", () -> new Enchants(plugin, this));
        add("talismans", () -> new Talismans(plugin, this));
        add("spawners", () -> new Spawners(plugin, this));
        add("build-contest", () -> new BuildContest(plugin, this));
        add("season-events", () -> new SeasonEvents(plugin, this));
        add("aether-gear", () -> new AetherGear(plugin, this));
        add("aether-dungeons", () -> new AetherDungeons(plugin, this));
        add("aether-extras", () -> new AetherExtras(plugin, this));
        add("clan-wars", () -> new ClanWars(plugin, this));
        add("skills", () -> new Skills(plugin, this));
        add("story", () -> new Story(plugin, this));
        add("pets", () -> new Pets(plugin, this));
        add("player-shops", () -> new PlayerShops(plugin, this));
        add("stock-market", () -> new StockMarket(plugin, this));
        add("elections", () -> new Elections(plugin, this));
        add("admin-tools", () -> new AdminTools(plugin, this));
        if (plugin.getConfig().getBoolean("web-api.enabled", false)) add("web-api", () -> new WebApi(plugin, this));
    }

    public void disable() {
        WebApi api = get(WebApi.class);
        if (api != null) api.stop();
        for (Feature f : features) {
            try {
                f.disable();
            } catch (Throwable t) {
                plugin.getLogger().warning("Beenden " + f.getClass().getSimpleName() + ": " + t);
            }
        }
    }

    public String names() {
        return String.join(", ", features.stream().map(f -> f.getClass().getSimpleName()).toList());
    }

    @SuppressWarnings("unchecked")
    public <T extends Feature> T get(Class<T> type) {
        for (Feature f : features) if (type.isInstance(f)) return (T) f;
        return null;
    }

    public void commands(Commands registrar) {
        for (Feature f : features) {
            try {
                f.commands(registrar);
            } catch (Throwable t) {
                plugin.getLogger().warning("Befehle von " + f.getClass().getSimpleName() + ": " + t);
            }
        }
    }

    public void enable() {
        store.createTables().exceptionally(ex -> {
            plugin.getLogger().warning("we_data: " + ex.getMessage());
            return null;
        });
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getPluginManager().registerEvents(new ChatPrompt(plugin), plugin);
        for (Feature f : features) {
            try {
                f.enable();
            } catch (Throwable t) {
                plugin.getLogger().warning("Feature " + f.getClass().getSimpleName() + ": " + t);
            }
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> MenuHub.check(plugin), 100L);
        plugin.getServer().getOnlinePlayers().forEach(p -> store.load(p.getUniqueId()));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        de.crafterteam.core.util.Names.put(player);
        store.load(player.getUniqueId()).thenRun(() -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            for (Feature f : features) {
                try {
                    f.onLoaded(player);
                } catch (Throwable t) {
                    plugin.getLogger().warning(f.getClass().getSimpleName() + ".onLoaded: " + t);
                }
            }
        }));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        store.unload(event.getPlayer().getUniqueId());
    }
}
