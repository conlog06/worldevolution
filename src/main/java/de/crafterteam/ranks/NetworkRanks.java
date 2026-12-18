package de.crafterteam.ranks;

import de.crafterteam.core.economy.RankProvider;
import de.crafterteam.core.pack.PackState;
import de.crafterteam.core.text.Text;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Netzwerk-Rangsystem – dieselben Ränge wie im LobbySystem:
 * Rang = erster Eintrag aus {@code ranks.yml → network.ranks}, dessen Permission ({@code lobbysystem.rank.<x>}) der Spieler hat.
 * Vergeben wird über LuckPerms bzw. den Rangshop der Lobby – WorldEvolution liest nur.
 * <ul>
 *   <li>Vorteile: {@code perks} verweist auf einen WE-Rang aus {@code ranks:} → dessen Permissions (Insel-Fly, Profile …)</li>
 *   <li>Tab: Rang-Badge aus dem Netzwerk-Pack (gleiche Glyphen wie die Lobby) + Clantag vom BungeeSystem, sortiert nach Rang</li>
 *   <li>Scoreboard/Menüs bekommen den Rang über den {@link RankProvider}</li>
 * </ul>
 */
public final class NetworkRanks implements RankProvider, Listener {

    public record NetRank(String id, String permission, String display, String prefix, String color, String badge,
                          String perks, int weight) {}

    /** Reihenfolge der Badge-Glyphen im Netzwerk-Pack ( + Index) – identisch mit dem LobbySystem. */
    private static final List<String> BADGES = List.of("owner", "leitung", "admin", "dev", "mod", "sup", "builder", "content",
            "youtuber", "premiumplus", "premium", "vip", "spieler", "team", "elite", "legende", "kek", "srmod", "mallaga");

    private final RankPlugin plugin;
    private final List<NetRank> ranks = new ArrayList<>();
    private final Map<UUID, NetRank> current = new ConcurrentHashMap<>();
    private final Map<UUID, PermissionAttachment> attachments = new ConcurrentHashMap<>();
    private final Map<UUID, String> clans = new ConcurrentHashMap<>();
    /** Clan-Farbe (MiniMessage, z. B. "yellow" / "#00c6ff") vom BungeeSystem */
    private final Map<UUID, String> clanColors = new ConcurrentHashMap<>();

    private String clanTag(UUID uuid) {
        String tag = clans.get(uuid);
        if (tag == null || tag.isBlank()) return "";
        String c = clanColors.getOrDefault(uuid, "");
        String esc = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(tag);
        String colored = c.matches("[a-z_]+|#[0-9a-fA-F]{6}") ? "<" + c + ">" + esc + "</" + c + ">" : esc;
        return plugin.getConfig().getString("network.clan-format", " <dark_gray>[<yellow>{tag}<dark_gray>]").replace("{tag}", colored);
    }
    private final Map<UUID, String> lastTab = new ConcurrentHashMap<>();

    public NetworkRanks(RankPlugin plugin) {
        this.plugin = plugin;
        load();
    }

    public void load() {
        ranks.clear();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("network.ranks");
        if (sec == null) return;
        // Migration: Rang Mallaga direkt unter Owner einfügen
        if (!sec.contains("mallaga", true) && sec.contains("owner", true)) {
            java.util.LinkedHashMap<String, Map<String, Object>> old = new java.util.LinkedHashMap<>();
            for (String k : sec.getKeys(false)) {
                ConfigurationSection r = sec.getConfigurationSection(k);
                if (r != null) old.put(k, r.getValues(false));
            }
            plugin.getConfig().set("network.ranks", null);
            for (var e : old.entrySet()) {
                plugin.getConfig().createSection("network.ranks." + e.getKey(), e.getValue());
                if (e.getKey().equals("owner")) {
                    plugin.getConfig().createSection("network.ranks.mallaga", Map.of("permission", "lobbysystem.rank.mallaga",
                            "badge", "mallaga", "color", "aqua", "perks", "owner",
                            "display", "<gradient:#00c6ff:#0072ff>Mallaga</gradient>",
                            "prefix", "<gradient:#00c6ff:#0072ff><b>ᴍᴀʟʟᴀɢᴀ</b></gradient> <dark_gray>•</dark_gray> "));
                }
            }
            plugin.saveConfig();
            sec = plugin.getConfig().getConfigurationSection("network.ranks");
            if (sec == null) return;
        }
        List<String> keys = new ArrayList<>(sec.getKeys(false));
        for (int i = 0; i < keys.size(); i++) {
            ConfigurationSection r = sec.getConfigurationSection(keys.get(i));
            if (r == null) continue;
            ranks.add(new NetRank(keys.get(i), r.getString("permission", ""), r.getString("display", keys.get(i)),
                    r.getString("prefix", ""), r.getString("color", "white"), r.getString("badge", "none"),
                    r.getString("perks", ""), (keys.size() - i) * 10));
        }
    }

    public void start() {
        long seconds = Math.max(5, plugin.getConfig().getLong("network.refresh-seconds", 30));
        Bukkit.getScheduler().runTaskTimer(plugin.plugin(), () -> Bukkit.getOnlinePlayers().forEach(p -> apply(p, false)),
                20L * seconds, 20L * seconds);
        Bukkit.getOnlinePlayers().forEach(p -> apply(p, true));
    }

    public List<NetRank> all() {
        return ranks;
    }

    /** Rang wie im LobbySystem: erster Eintrag mit passender Permission, sonst der letzte (Spieler). */
    public NetRank resolve(Player player) {
        for (NetRank r : ranks) {
            if (r.permission().isBlank() || player.hasPermission(r.permission())) return r;
        }
        return ranks.isEmpty() ? new NetRank("spieler", "", "<gray>Spieler", "<gray>", "gray", "none", "", 0)
                : ranks.getLast();
    }

    public NetRank rankOf(UUID uuid) {
        NetRank r = current.get(uuid);
        if (r != null) return r;
        Player p = Bukkit.getPlayer(uuid);
        return p != null ? resolve(p) : (ranks.isEmpty() ? null : ranks.getLast());
    }

    /** Badge-Glyphe aus dem Netzwerk-Pack oder Text-Prefix. */
    public String badge(NetRank rank) {
        if (badgesEnabled() && rank.badge() != null && !rank.badge().equalsIgnoreCase("none")) {
            int idx = BADGES.indexOf(rank.badge().toLowerCase());
            if (idx >= 0) return "<white>" + (char) (0xE100 + idx) + "</white> ";
        }
        return rank.prefix();
    }

    /** Badges nur, wenn das Netzwerk-Pack verteilt wird (LobbySystem/BungeeSystemAddon) oder in der Config erzwungen. */
    private boolean badgesEnabled() {
        String v = String.valueOf(plugin.getConfig().get("network.badges", "auto")).toLowerCase();
        if (v.equals("true")) return true;
        if (v.equals("false")) return false;
        var pm = Bukkit.getPluginManager();
        return pm.getPlugin("LobbySystem") != null || pm.getPlugin("BungeeSystemAddon") != null;
    }

    /** Rang prüfen und Vorteile/Tab nur bei Änderung neu setzen (force = immer). */
    public void apply(Player player, boolean force) {
        if (!player.isOnline()) return;
        NetRank rank = resolve(player);
        NetRank old = current.put(player.getUniqueId(), rank);
        if (force || old == null || !old.id().equals(rank.id())) {
            PermissionAttachment prev = attachments.remove(player.getUniqueId());
            if (prev != null) player.removeAttachment(prev);
            PermissionAttachment attachment = player.addAttachment(plugin.plugin());
            plugin.ranks().byId(rank.perks()).ifPresent(we -> we.permissions().forEach(p -> attachment.setPermission(p, true)));
            attachments.put(player.getUniqueId(), attachment);
            player.setPlayerListOrder(rank.weight());
            player.sendPlayerListHeaderAndFooter(
                    Text.mm(plugin.getConfig().getString("tablist.header", "")),
                    Text.mm(plugin.getConfig().getString("tablist.footer", "")));
            if (old != null && !old.id().equals(rank.id())) {
                player.sendMessage(Text.prefixed("<gray>Dein Rang: " + rank.display()));
            }
        }
        updateTab(player, rank);
    }

    private void updateTab(Player player, NetRank rank) {
        String clan = clanTag(player.getUniqueId());
        String line = plugin.getConfig().getString("network.tab-format", "{badge}<{color}>{name}{clan}")
                .replace("{badge}", badge(rank))
                .replace("{color}", rank.color())
                .replace("{name}", player.getName())
                .replace("{clan}", clan);
        if (line.equals(lastTab.put(player.getUniqueId(), line))) return; // unverändert → kein Paket
        player.playerListName(Text.mm(line));
    }

    /** Clantag vom BungeeSystem (CLANTAG-Nachricht). */
    public void setClan(UUID uuid, String tag) {
        setClan(uuid, tag, null);
    }

    public void setClan(UUID uuid, String tag, String color) {
        if (tag == null || tag.isBlank()) {
            clans.remove(uuid);
            clanColors.remove(uuid);
        } else {
            clans.put(uuid, tag);
            if (color != null && !color.isBlank()) clanColors.put(uuid, color.toLowerCase());
        }
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) updateTab(p, rankOf(uuid));
    }

    /** Chat mit Rang-Badge/Prefix + Clantag (der Proxy formatiert diesen Server dann nicht – SERVER_INFO ownChat). */
    public boolean chatEnabled() {
        return plugin.getConfig().getBoolean("network.chat.enabled", true);
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent event) {
        if (!chatEnabled()) return;
        Player player = event.getPlayer();
        NetRank rank = rankOf(player.getUniqueId());
        String clan = clanTag(player.getUniqueId());
        String fmt = plugin.getConfig().getString("network.chat.format", "{badge}<{color}>{name}</{color}>{clan} <dark_gray>»</dark_gray> ")
                .replace("{badge}", badge(rank)).replace("{color}", rank.color())
                .replace("{name}", "</" + rank.color() + ">" + ChatTitles.of(player.getUniqueId()) + "<" + rank.color() + ">" + player.getName()).replace("{clan}", clan);
        var head = Text.mm(fmt);
        // Team-Ränge dürfen Farben/Formatierung im Chat nutzen
        boolean colors = player.hasPermission("crafterteam.chat.color");
        event.renderer((source, displayName, message, viewer) -> {
            var body = colors ? Text.mm(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(message)) : message.colorIfAbsent(net.kyori.adventure.text.format.NamedTextColor.GRAY);
            return head.append(body);
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        apply(player, true);
        // LuckPerms lädt Rechte teils verzögert und das Addon setzt den Tab nach 1 s → nochmal anwenden
        Bukkit.getScheduler().runTaskLater(plugin.plugin(), () -> {
            lastTab.remove(player.getUniqueId());
            apply(player, false);
        }, 30L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        current.remove(uuid);
        lastTab.remove(uuid);
        clans.remove(uuid);
        clanColors.remove(uuid);
        PermissionAttachment a = attachments.remove(uuid);
        if (a != null) event.getPlayer().removeAttachment(a);
    }

    /* ── RankProvider ─────────────────────────────── */

    @Override
    public String rankName(UUID uuid) {
        NetRank r = rankOf(uuid);
        return r == null ? "<white>Spieler" : r.display();
    }

    @Override
    public String prefix(UUID uuid) {
        NetRank r = rankOf(uuid);
        return r == null ? "" : badge(r);
    }
}
