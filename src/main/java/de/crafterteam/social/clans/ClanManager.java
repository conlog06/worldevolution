package de.crafterteam.social.clans;

import de.crafterteam.bank.BankPlugin;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.social.SocialPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Clan-Verwaltung: alle Clans werden beim Start geladen.
 * Erstellt bei Bedarf automatisch die Clanbank (CrafterBank optional).
 */
public final class ClanManager {

    private final SocialPlugin plugin;
    private final Map<Integer, Clan> byId = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> byMember = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> invites = new ConcurrentHashMap<>(); // Ziel → Clan-ID

    public ClanManager(SocialPlugin plugin) {
        this.plugin = plugin;
    }

    public CompletableFuture<Void> createTables() {
        var db = CrafterAPI.database();
        return db.update("""
                CREATE TABLE IF NOT EXISTS ct_clans (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    tag VARCHAR(8) NOT NULL UNIQUE,
                    name VARCHAR(32) NOT NULL UNIQUE,
                    leader CHAR(36) NOT NULL,
                    created BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_clan_members (
                    clan_id INT NOT NULL,
                    uuid CHAR(36) PRIMARY KEY,
                    role VARCHAR(10) NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenApply(i -> null);
    }

    public CompletableFuture<Void> loadAll() {
        var db = CrafterAPI.database();
        return db.query("SELECT id, tag, name, leader FROM ct_clans", rs -> {
            byId.clear();
            while (rs.next()) {
                Clan clan = new Clan(rs.getInt(1), rs.getString(2), rs.getString(3),
                        UUID.fromString(rs.getString(4)));
                byId.put(clan.id(), clan);
            }
            return null;
        }).thenCompose(x -> db.query("SELECT clan_id, uuid, role FROM ct_clan_members", rs -> {
            byMember.clear();
            while (rs.next()) {
                Clan clan = byId.get(rs.getInt(1));
                if (clan == null) continue;
                UUID uuid = UUID.fromString(rs.getString(2));
                clan.members().put(uuid, Clan.Role.valueOf(rs.getString(3)));
                byMember.put(uuid, clan.id());
            }
            return null;
        })).thenAccept(x -> plugin.getLogger().info(byId.size() + " Clans geladen."));
    }

    public Optional<Clan> byMember(UUID uuid) {
        Integer id = byMember.get(uuid);
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
    }

    public boolean tagOrNameTaken(String tag, String name) {
        return byId.values().stream().anyMatch(c ->
                c.tag().equalsIgnoreCase(tag) || c.name().equalsIgnoreCase(name));
    }

    /* ── Erstellen / Beitreten / Verlassen ────────── */

    public CompletableFuture<Clan> create(Player leader, String tag, String name) {
        var db = CrafterAPI.database();
        UUID uuid = leader.getUniqueId();
        return db.update("INSERT INTO ct_clans (tag, name, leader, created) VALUES (?, ?, ?, ?)",
                        tag, name, uuid.toString(), System.currentTimeMillis())
                .thenCompose(i -> db.query("SELECT id FROM ct_clans WHERE tag = ?",
                        rs -> { rs.next(); return rs.getInt(1); }, tag))
                .thenCompose(id -> db.update(
                                "INSERT INTO ct_clan_members (clan_id, uuid, role) VALUES (?, ?, ?)",
                                id, uuid.toString(), Clan.Role.LEADER.name())
                        .thenApply(i -> {
                            Clan clan = new Clan(id, tag, name, uuid);
                            clan.members().put(uuid, Clan.Role.LEADER);
                            byId.put(id, clan);
                            byMember.put(uuid, id);
                            createClanBank(clan, uuid);
                            return clan;
                        }));
    }

    private void createClanBank(Clan clan, UUID founder) {
        if (!plugin.getConfig().getBoolean("clans.auto-clan-bank", true)) return;
        if (de.crafterteam.gameplay.GameplayPlugin.instance().bankModule() instanceof BankPlugin bank) {
            bank.bankApi().createClanAccount(clan.id(), clan.name(), founder);
        }
    }

    public void invite(UUID target, Clan clan) {
        invites.put(target, clan.id());
    }

    public Optional<Clan> pendingInvite(UUID target) {
        Integer id = invites.get(target);
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
    }

    public boolean join(Player player, Clan clan) {
        int max = plugin.getConfig().getInt("clans.max-members", 10);
        if (clan.members().size() >= max) return false;
        UUID uuid = player.getUniqueId();
        invites.remove(uuid);
        clan.members().put(uuid, Clan.Role.MEMBER);
        byMember.put(uuid, clan.id());
        CrafterAPI.database().update(
                "INSERT INTO ct_clan_members (clan_id, uuid, role) VALUES (?, ?, ?)",
                clan.id(), uuid.toString(), Clan.Role.MEMBER.name());

        // Zugriff auf die Clanbank gewähren (falls Bank + Anführer-Konten geladen)
        if (de.crafterteam.gameplay.GameplayPlugin.instance().bankModule() instanceof BankPlugin bank) {
            bank.bankApi().accountsOf(clan.leader()).stream()
                    .filter(a -> a.clanId() != null && a.clanId() == clan.id())
                    .findFirst()
                    .ifPresent(account -> bank.bankApi().addMember(account, clan.leader(), uuid));
        }
        return true;
    }

    /** Verlassen; der Anführer löst den Clan damit auf. */
    public void leave(UUID uuid) {
        Optional<Clan> clanOpt = byMember(uuid);
        if (clanOpt.isEmpty()) return;
        Clan clan = clanOpt.get();
        var db = CrafterAPI.database();

        if (clan.leader().equals(uuid)) {
            clan.members().keySet().forEach(byMember::remove);
            byId.remove(clan.id());
            db.update("DELETE FROM ct_clan_members WHERE clan_id = ?", clan.id());
            db.update("DELETE FROM ct_clans WHERE id = ?", clan.id());
        } else {
            clan.members().remove(uuid);
            byMember.remove(uuid);
            db.update("DELETE FROM ct_clan_members WHERE uuid = ?", uuid.toString());
        }
    }
}
