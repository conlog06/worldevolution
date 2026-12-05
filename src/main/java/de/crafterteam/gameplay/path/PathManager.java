package de.crafterteam.gameplay.path;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.city.Plot;
import de.crafterteam.gameplay.gui.PathMenu;
import de.crafterteam.gameplay.island.Island;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Startwahl: Jedes Profil startet ENTWEDER als Skyblock (OneBlock-Insel) ODER als Citybuild (Grundstück).
 * Die jeweils andere Welt muss freigeschaltet werden:
 * <ul>
 *   <li>Skyblock-Starter → Citybuild: X Themen-Inseln + Grundstückspreis (wie bisher)</li>
 *   <li>Citybuild-Starter → Skyblock: Grundstück auf Stufe X ausgebaut + Freischaltkosten</li>
 * </ul>
 * Alles in der config.yml unter {@code paths:}.
 */
public final class PathManager {

    public enum Target { CONTINUE, SKYBLOCK, CITYBUILD;
        public static Target parse(String s) {
            if (s == null) return CONTINUE;
            return switch (s.trim().toLowerCase()) {
                case "skyblock", "sky", "sb", "island", "insel" -> SKYBLOCK;
                case "citybuild", "city", "cb", "stadt" -> CITYBUILD;
                default -> CONTINUE;
            };
        }
    }

    private final GameplayPlugin plugin;
    /** Ziel, das vom Proxy/der Lobby kam, bevor das Profil geladen war. */
    private final Map<UUID, Target> pending = new ConcurrentHashMap<>();

    public PathManager(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    /* ── Config ───────────────────────────────────── */

    public boolean choiceEnabled() {
        return plugin.getConfig().getBoolean("paths.enabled", true);
    }

    /** Themen-Inseln, die ein Skyblock-Starter für Citybuild braucht. */
    public int cityRequiredThemes() {
        return plugin.getConfig().getInt("paths.city.required-themes", plugin.getConfig().getInt("city.required-themes", 4));
    }

    /** Grundstücks-Stufe (0 = Start, 1 = erstes Upgrade …), die ein Citybuild-Starter für Skyblock braucht. */
    public int skyRequiredPlotLevel() {
        return plugin.getConfig().getInt("paths.skyblock.required-plot-level", 1);
    }

    public long skyUnlockCost() {
        return plugin.getConfig().getLong("paths.skyblock.unlock-cost", 25_000);
    }

    public boolean freeStartPlot() {
        return plugin.getConfig().getBoolean("paths.city.free-start-plot", true);
    }

    /* ── Tabellen / Migration ─────────────────────── */

    /** Wer schon ein Grundstück hat, hat Citybuild natürlich freigeschaltet. */
    public CompletableFuture<Void> migrate() {
        return CrafterAPI.database().update("""
                        UPDATE ct_islands i JOIN ct_plots p ON p.island_id = i.id
                        SET i.city_unlocked = 1 WHERE i.city_unlocked = 0
                        """)
                .exceptionally(ex -> 0).thenApply(i -> null);
    }

    /* ── Abfragen ─────────────────────────────────── */

    public boolean canClaimCity(Island island) {
        return island.cityUnlocked() || island.themes().size() >= cityRequiredThemes();
    }

    public enum SkyCheck { OK, ALREADY, NOT_OWNER, NO_PLOT, PLOT_LEVEL, NO_MONEY, NO_ECONOMY }

    public SkyCheck checkSkyUnlock(Player player, Island island) {
        if (island.skyUnlocked()) return SkyCheck.ALREADY;
        if (!island.owner().equals(player.getUniqueId())) return SkyCheck.NOT_OWNER;
        Optional<Plot> plot = plugin.plots().byIsland(island.id());
        if (plot.isEmpty()) return SkyCheck.NO_PLOT;
        if (plot.get().sizeIndex() < skyRequiredPlotLevel()) return SkyCheck.PLOT_LEVEL;
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) return SkyCheck.NO_ECONOMY;
        if (!eco.has(player.getUniqueId(), skyUnlockCost())) return SkyCheck.NO_MONEY;
        return SkyCheck.OK;
    }

    /* ── Aktionen ─────────────────────────────────── */

    /** Neues Citybuild-Profil: gleich das erste Grundstück (gratis) beanspruchen. */
    public void onCityStart(Player player, Island island) {
        var result = plugin.plots().claim(player, freeStartPlot());
        if (result != de.crafterteam.gameplay.city.PlotManager.ClaimResult.OK) {
            teleportCity(player, island);
            player.sendMessage(Text.prefixed("<gray>Beanspruche dein Grundstück mit <primary>/city</primary>."));
        }
        player.showTitle(Title.title(Text.mm("<gold><bold>🏙 Citybuild</bold></gold>"),
                Text.mm("<gray>Willkommen in der Stadt – <primary>bau los!</primary>")));
        player.sendMessage(Text.prefixed("<gray>Skyblock schaltest du später frei: <primary>/skyblock"));
    }

    public SkyCheck unlockSkyblock(Player player, Island island) {
        SkyCheck check = checkSkyUnlock(player, island);
        if (check != SkyCheck.OK) return check;
        var eco = CrafterAPI.economy().orElseThrow();
        if (!eco.withdraw(player.getUniqueId(), skyUnlockCost())) return SkyCheck.NO_MONEY;
        island.setSkyUnlocked(true);
        plugin.islands().savePath(island);
        plugin.islands().placeStartBlock(island);
        plugin.islands().teleportHome(player, island);
        player.playSound(Sound.sound(Key.key("minecraft", "ui.toast.challenge_complete"), Sound.Source.MASTER, 1f, 1f));
        player.showTitle(Title.title(Text.mm("<aqua><bold>☁ Skyblock</bold></aqua>"),
                Text.mm("<gray>freigeschaltet – <primary>ein Block</primary>...")));
        plugin.getServer().broadcast(Text.prefixed("<primary>" + player.getName()
                + "</primary> <gray>hat <aqua>Skyblock</aqua> freigeschaltet!"));
        plugin.scoreboard().update(player);
        return SkyCheck.OK;
    }

    /** Wird von PlotManager nach dem ersten Grundstück aufgerufen. */
    public void onCityUnlocked(Player player, Island island) {
        if (island.cityUnlocked()) return;
        island.setCityUnlocked(true);
        plugin.islands().savePath(island);
        if (island.startPath() == StartPath.SKYBLOCK) {
            plugin.getServer().broadcast(Text.prefixed("<primary>" + player.getName()
                    + "</primary> <gray>hat <gold>Citybuild</gold> freigeschaltet!"));
        }
    }

    /** Zum Grundstück des Profils – sonst Stadt-Spawn. */
    public void teleportCity(Player player, Island island) {
        plugin.plots().byIsland(island.id()).ifPresentOrElse(
                plot -> plugin.plots().teleportHome(player, plot),
                () -> player.teleportAsync(plugin.cityWorld().getSpawnLocation()));
    }

    /**
     * Ziel aus Lobby/Proxy (/skyblock, /citybuild) oder Befehl. Ohne Profil öffnet sich die Startwahl.
     */
    public void goTo(Player player, Target target) {
        Optional<Island> islandOpt = plugin.islands().byOwner(player.getUniqueId());
        if (islandOpt.isEmpty()) {
            // Ziel schon gewählt (Lobby-Auswahl, /skyblock, /citybuild) → direkt so starten, sonst Startwahl
            if (!choiceEnabled() || target == Target.SKYBLOCK) PathMenu.start(plugin, player, StartPath.SKYBLOCK);
            else if (target == Target.CITYBUILD) PathMenu.start(plugin, player, StartPath.CITY);
            else new PathMenu(plugin, player).open();
            return;
        }
        Island island = islandOpt.get();
        switch (target) {
            case SKYBLOCK -> {
                if (island.skyUnlocked()) plugin.islands().teleportHome(player, island);
                else new PathMenu(plugin, player).open();
            }
            case CITYBUILD -> {
                if (plugin.plots().byIsland(island.id()).isPresent()) teleportCity(player, island);
                else new de.crafterteam.gameplay.gui.CityMenu(plugin, player).open();
            }
            case CONTINUE -> plugin.islands().teleportHome(player, island);
        }
    }

    /* ── Netzwerk: Ziel merken, bis das Profil geladen ist ── */

    /**
     * LobbySystem-Navigator (WorldEvolution-Menü) speichert das Ziel in ls_game_joins (gleiche Datenbank):
     * lobby_id 1 = Skyblock, 2 = Citybuild, -1 = weiterspielen. Fehlt die Tabelle, passiert einfach nichts.
     */
    public CompletableFuture<Void> fetchLobbyTarget(UUID uuid) {
        var db = CrafterAPI.database();
        return db.query("SELECT lobby_id FROM ls_game_joins WHERE uuid = ? AND game = 'worldevolution' AND created > ?",
                        rs -> rs.next() ? rs.getInt(1) : null, uuid.toString(), System.currentTimeMillis() - 120_000L)
                .thenAccept(id -> {
                    if (id == null) return;
                    pending.putIfAbsent(uuid, switch (id) {
                        case 1 -> Target.SKYBLOCK;
                        case 2 -> Target.CITYBUILD;
                        default -> Target.CONTINUE;
                    });
                    db.update("DELETE FROM ls_game_joins WHERE uuid = ? AND game = 'worldevolution'", uuid.toString());
                })
                .exceptionally(ex -> null);
    }

    public void request(UUID uuid, Target target) {
        Player player = plugin.getServer().getPlayer(uuid);
        if (player != null && loaded.contains(uuid)) {
            plugin.getServer().getScheduler().runTask(plugin, () -> goTo(player, target));
        } else {
            pending.put(uuid, target);
        }
    }

    private final java.util.Set<UUID> loaded = ConcurrentHashMap.newKeySet();

    /** Nach dem Laden der Profile beim Join (Main-Thread). */
    public void onLoaded(Player player) {
        loaded.add(player.getUniqueId());
        Target target = pending.remove(player.getUniqueId());
        boolean hasProfile = plugin.islands().byOwner(player.getUniqueId()).isPresent();
        if (target != null) {
            goTo(player, target);
        } else if (!hasProfile && choiceEnabled()) {
            // Neuer Spieler: Startwahl
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && plugin.islands().byOwner(player.getUniqueId()).isEmpty()) {
                    new PathMenu(plugin, player).open();
                }
            }, 20L);
        } else if (hasProfile && plugin.getConfig().getBoolean("paths.teleport-on-join", false)) {
            plugin.islands().byOwner(player.getUniqueId()).ifPresent(island -> plugin.islands().teleportHome(player, island));
        }
    }

    public void onQuit(UUID uuid) {
        loaded.remove(uuid);
        pending.remove(uuid);
    }
}
