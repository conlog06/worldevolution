package de.crafterteam.ranks;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.economy.RankProvider;
import de.crafterteam.core.text.Text;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rang-Verwaltung: Config-Ränge, DB-Zuordnung, Bukkit-Permissions,
 * Tablist-Anzeige. Registriert sich als RankProvider im Core.
 */
public final class RankManager implements RankProvider {

    public record Rank(String id, String display, String prefix, int weight,
                       boolean isDefault, List<String> permissions) {}

    private final RankPlugin plugin;
    private final Map<String, Rank> ranks = new LinkedHashMap<>();
    private final Map<UUID, String> assigned = new ConcurrentHashMap<>();
    private final Map<UUID, PermissionAttachment> attachments = new ConcurrentHashMap<>();
    private Rank defaultRank;

    public RankManager(RankPlugin plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        ranks.clear();
        defaultRank = null;
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("ranks");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection r = sec.getConfigurationSection(key);
            if (r == null) continue;
            Rank rank = new Rank(key,
                    r.getString("display", key),
                    r.getString("prefix", key),
                    r.getInt("weight", 0),
                    r.getBoolean("default", false),
                    r.getStringList("permissions"));
            ranks.put(key, rank);
            if (rank.isDefault() && defaultRank == null) defaultRank = rank;
        }
        if (defaultRank == null && !ranks.isEmpty()) {
            defaultRank = ranks.values().iterator().next();
        }
    }

    public Collection<Rank> all() { return ranks.values(); }
    public Optional<Rank> byId(String id) { return Optional.ofNullable(ranks.get(id)); }

    public Rank rankOf(UUID uuid) {
        return ranks.getOrDefault(assigned.get(uuid), defaultRank);
    }

    /* ── Persistenz ───────────────────────────────── */

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_ranks (
                    uuid CHAR(36) PRIMARY KEY,
                    rank_id VARCHAR(32) NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        return CrafterAPI.database().query(
                "SELECT rank_id FROM ct_ranks WHERE uuid = ?",
                rs -> rs.next() ? rs.getString(1) : null,
                uuid.toString()
        ).thenAccept(rankId -> {
            if (rankId != null && ranks.containsKey(rankId)) {
                assigned.put(uuid, rankId);
            }
        });
    }

    public void unload(Player player) {
        assigned.remove(player.getUniqueId());
        PermissionAttachment attachment = attachments.remove(player.getUniqueId());
        if (attachment != null) player.removeAttachment(attachment);
    }

    /* ── Zuweisung & Anwendung ────────────────────── */

    public void assign(Player target, Rank rank) {
        assigned.put(target.getUniqueId(), rank.id());
        CrafterAPI.database().update("""
                INSERT INTO ct_ranks (uuid, rank_id) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE rank_id = VALUES(rank_id)
                """, target.getUniqueId().toString(), rank.id());
        apply(target);
    }

    /** Permissions + Tablist-Name + Header/Footer setzen. */
    public void apply(Player player) {
        Rank rank = rankOf(player.getUniqueId());

        PermissionAttachment old = attachments.remove(player.getUniqueId());
        if (old != null) player.removeAttachment(old);
        PermissionAttachment attachment = player.addAttachment(plugin.plugin());
        for (String permission : rank.permissions()) {
            attachment.setPermission(permission, true);
        }
        attachments.put(player.getUniqueId(), attachment);

        player.playerListName(Text.mm(rank.prefix() + " <dark_gray>┃ <white>" + player.getName()));
        sortTablist(player, rank);
        player.sendPlayerListHeaderAndFooter(
                Text.mm(plugin.getConfig().getString("tablist.header", "")),
                Text.mm(plugin.getConfig().getString("tablist.footer", "")));
    }

    /** Tablist-Sortierung über die Paper-API: höheres Gewicht = weiter OBEN. */
    private void sortTablist(org.bukkit.entity.Player player, Rank rank) {
        player.setPlayerListOrder(rank.weight());
    }

    /* ── RankProvider (Core-Schnittstelle) ────────── */

    @Override
    public String rankName(UUID uuid) {
        return rankOf(uuid).display();
    }

    @Override
    public String prefix(UUID uuid) {
        return rankOf(uuid).prefix();
    }
}
