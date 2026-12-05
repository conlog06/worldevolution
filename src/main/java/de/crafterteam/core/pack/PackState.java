package de.crafterteam.core.pack;

import de.crafterteam.core.text.Text;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.Plugin;

import java.net.URI;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hat der Spieler das Ressourcenpaket? Nur dann werden eigene Schrift-Glyphen (WE-Coin, Kristall, Rang-Badges) benutzt –
 * sonst normale Zeichen. Items brauchen das nicht: sie nutzen custom_model_data und fallen ohne Pack aufs Vanilla-Item zurück.
 * <ul>
 *   <li>Netzwerk: das Netzwerk-Pack (LobbySystem-Pack inkl. WorldEvolution-Items) verteilt das BungeeSystem.
 *       Ist es in der Sitzung schon geladen, meldet der Proxy das per PACK-Nachricht ({@link #markLoaded}).</li>
 *   <li>Allein: {@code core.yml → resourcepack.url} (+ sha1) – dann schickt WorldEvolution das Pack selbst.</li>
 * </ul>
 */
public final class PackState implements Listener {

    /** gleiche ID wie im LobbySystem/Addon → der Client lädt das Pack nur einmal */
    public static final UUID PACK_ID = UUID.nameUUIDFromBytes("lobbysystem-pack".getBytes());

    private static final Set<UUID> LOADED = ConcurrentHashMap.newKeySet();

    private final Plugin plugin;
    private final ConfigurationSection cfg;

    public PackState(Plugin plugin, ConfigurationSection cfg) {
        this.plugin = plugin;
        this.cfg = cfg;
    }

    public static boolean has(Player player) {
        return player != null && LOADED.contains(player.getUniqueId());
    }

    public static void markLoaded(UUID uuid) {
        LOADED.add(uuid);
    }

    /** Glyphe mit Pack, sonst Ersatzzeichen. */
    public static String glyph(Player player, char glyph, String fallback) {
        return has(player) ? "<white>" + glyph + "</white>" : fallback;
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent event) {
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED -> LOADED.add(event.getPlayer().getUniqueId());
            case DECLINED, FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD, DISCARDED -> LOADED.remove(event.getPlayer().getUniqueId());
            default -> { }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (cfg == null) return;
        String url = cfg.getString("url", "").trim();
        String sha1 = cfg.getString("sha1", "").trim().toLowerCase();
        if (url.isEmpty() || !sha1.matches("[0-9a-f]{40}")) return;
        // Im Netzwerk schickt das BungeeSystem/Addon das Pack – nur senden, wenn das ausdrücklich gewollt ist
        boolean network = Bukkit.getPluginManager().getPlugin("BungeeSystemAddon") != null
                || Bukkit.getPluginManager().getPlugin("LobbySystem") != null;
        if (network && !cfg.getBoolean("send-in-network", false)) return;
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || has(player)) return;
            try {
                player.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                        .packs(ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(url), sha1))
                        .required(cfg.getBoolean("required", false))
                        .replace(false)
                        .prompt(Text.mm(cfg.getString("prompt", "<gray>Für eigene Items & Icons bitte annehmen.")))
                        .build());
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Ressourcenpaket konnte nicht gesendet werden: " + e.getMessage());
            }
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        LOADED.remove(event.getPlayer().getUniqueId());
    }
}
