package de.crafterteam.gameplay.network;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.path.PathManager;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Anbindung an das CrafterTeam-Netzwerk:
 * <ul>
 *   <li><b>BungeeSystem</b> (Kanal {@value #CHANNEL}): {@code /skyblock} & {@code /citybuild} auf dem Proxy verbinden
 *       auf WorldEvolution und schicken {@code WE_GOTO(uuid, ziel)} → der Spieler landet direkt in der richtigen Welt.
 *       Freunde, Party, Clans, Strafen & Chat übernimmt der Proxy (die eigenen Module sind im Netzwerk-Modus aus).</li>
 *   <li><b>LobbySystem</b> (Game-Modus auf diesem Server): Spielmodus "worldevolution" + Insel-Level fürs Lobby-Profil
 *       und Bestenlisten ({@code /setleaderboard worldevolution_level}).</li>
 *   <li><b>LuckPerms</b>: Ränge im Scoreboard, wenn das eigene Rangsystem aus ist.</li>
 * </ul>
 * Alles optional – ohne die Plugins läuft WorldEvolution ganz normal allein.
 */
public final class NetworkHooks implements PluginMessageListener {

    public static final String CHANNEL = "crafterteam:bungee";

    private final GameplayPlugin plugin;
    private Object lobbyGame;
    private Method setLevel;
    private boolean lobbyTried;

    public NetworkHooks(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        var messenger = plugin.getServer().getMessenger();
        messenger.registerIncomingPluginChannel(plugin, CHANNEL, this);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL);

        // Ränge aus LuckPerms, wenn das eigene Rangsystem nicht läuft
        if (plugin.rankModule() == null && plugin.getServer().getPluginManager().getPlugin("LuckPerms") != null) {
            try {
                CrafterAPI.registerRanks(new de.crafterteam.ranks.LuckPermsRanks());
                plugin.getLogger().info("Ränge kommen aus LuckPerms.");
            } catch (Throwable t) {
                plugin.getLogger().warning("LuckPerms-Ränge nicht verfügbar: " + t.getMessage());
            }
        }

        // Insel-Level regelmäßig ins Lobby-Profil schreiben
        long interval = 20L * 60 * Math.max(1, plugin.getConfig().getLong("network.lobby-stats-minutes", 5));
        plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> plugin.getServer().getOnlinePlayers().forEach(this::pushLevel), interval, interval);
    }

    /** Befehl im Namen des Spielers auf dem Proxy ausführen (BungeeSystem, z. B. "clan invite Name"). */
    public boolean runProxy(Player p, String command) {
        if (p == null || !p.isOnline()) return false;
        try {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream out = new java.io.DataOutputStream(bytes);
            out.writeUTF("RUN");
            out.writeUTF(p.getUniqueId().toString());
            out.writeUTF(command);
            p.sendPluginMessage(plugin, CHANNEL, bytes.toByteArray());
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public void stop() {
        var messenger = plugin.getServer().getMessenger();
        messenger.unregisterIncomingPluginChannel(plugin, CHANNEL, this);
        messenger.unregisterOutgoingPluginChannel(plugin, CHANNEL);
    }

    /* ── LobbySystem (per Reflection, keine harte Abhängigkeit) ── */

    private boolean lobby() {
        if (lobbyGame != null) return true;
        if (lobbyTried) return false;
        lobbyTried = true;
        Plugin lobby = plugin.getServer().getPluginManager().getPlugin("LobbySystem");
        if (lobby == null || !plugin.getConfig().getBoolean("network.lobby-stats", true)) return false;
        try {
            ClassLoader cl = lobby.getClass().getClassLoader();
            Class<?> api = Class.forName("de.crafterteam.lobbysystem.api.LobbySystemAPI", true, cl);
            Class<?> gameApi = Class.forName("de.crafterteam.lobbysystem.api.GameAPI", true, cl);
            Object game = api.getMethod("game").invoke(null);
            gameApi.getMethod("setGame", String.class).invoke(game, "worldevolution");
            setLevel = gameApi.getMethod("setLevel", UUID.class, String.class, int.class);
            lobbyGame = game;
            plugin.getLogger().info("LobbySystem verbunden – Insel-Level erscheint im Lobby-Profil.");
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("LobbySystem-GameAPI nicht verfügbar (" + t.getClass().getSimpleName()
                    + "): " + t.getMessage());
            return false;
        }
    }

    /** Level fürs Lobby-Profil: Insel-Level, bei Citybuild-Startern Grundstücks-Stufe. */
    public void pushLevel(Player player) {
        if (!lobby()) return;
        plugin.islands().byOwner(player.getUniqueId()).ifPresent(island -> {
            int level = island.skyUnlocked() ? island.level()
                    : 1 + plugin.plots().byIsland(island.id()).map(p -> p.sizeIndex() * 10).orElse(0);
            try {
                setLevel.invoke(lobbyGame, player.getUniqueId(), player.getName(), level);
            } catch (Throwable t) {
                plugin.getLogger().fine("Lobby-Level: " + t.getMessage());
            }
        });
    }

    public void onQuit(Player player) {
        pushLevel(player);
    }

    /* ── BungeeSystem ─────────────────────────────── */

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player carrier, byte @NotNull [] message) {
        if (!CHANNEL.equals(channel)) return;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String type = in.readUTF();
            switch (type) {
                case "CLANTAG" -> {
                    // Clantag vom BungeeSystem → Tab (Netzwerk-Ränge)
                    UUID id = UUID.fromString(in.readUTF());
                    String tag = in.readUTF();
                    String color = in.available() > 0 ? in.readUTF() : null;
                    var ranks = plugin.rankModule();
                    if (ranks != null && ranks.network() != null) ranks.network().setClan(id, tag, color);
                    return;
                }
                case "PACK" -> {
                    // Netzwerk-Pack schon in dieser Sitzung geladen? → eigene Glyphen anzeigen
                    UUID id = UUID.fromString(in.readUTF());
                    in.readUTF(); in.readUTF(); in.readBoolean(); in.readUTF();
                    if (in.readBoolean()) de.crafterteam.core.pack.PackState.markLoaded(id);
                    return;
                }
                case "HELLO" -> {
                    // Antwort an den Proxy (nach LobbySystem/Addon, damit unsere Meldung zählt):
                    // WorldEvolution formatiert den Chat selbst (Rang-Badges) → Proxy formatiert hier nicht
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> reportServerInfo(carrier), 20L);
                    return;
                }
                case "WE_GOTO" -> { }
                default -> { return; } // alles andere gehört dem Addon/LobbySystem
            }
            UUID uuid = UUID.fromString(in.readUTF());
            String target = in.readUTF();
            if (!uuid.equals(carrier.getUniqueId())) return; // nur für den Spieler, über den die Nachricht kam
            plugin.paths().request(uuid, PathManager.Target.parse(target));
        } catch (IOException | IllegalArgumentException e) {
            plugin.getLogger().fine("Ungültige Proxy-Nachricht: " + e.getMessage());
        }
    }

    private void reportServerInfo(Player carrier) {
        if (!carrier.isOnline()) return;
        var ranks = plugin.rankModule();
        boolean ownChat = ranks != null && ranks.network() != null && ranks.network().chatEnabled();
        var db = plugin.coreModule().getConfig();
        try {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream out = new java.io.DataOutputStream(bytes);
            out.writeUTF("SERVER_INFO");
            out.writeUTF("WorldEvolution");
            out.writeUTF(plugin.getPluginMeta().getVersion());
            out.writeBoolean(ownChat);
            out.writeUTF("mysql");
            out.writeUTF(db.getString("database.host", "localhost") + ":" + db.getInt("database.port", 3306)
                    + "/" + db.getString("database.name", db.getString("database.database", "crafterteam")));
            out.writeUTF(carrier.getUniqueId().toString());
            carrier.sendPluginMessage(plugin, CHANNEL, bytes.toByteArray());
        } catch (IOException e) {
            plugin.getLogger().fine("SERVER_INFO: " + e.getMessage());
        }
    }
}
