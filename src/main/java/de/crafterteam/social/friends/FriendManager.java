package de.crafterteam.social.friends;

import de.crafterteam.core.api.CrafterAPI;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Freundesystem: Anfragen + beidseitige Freundschaften.
 * Freundschaften werden in beide Richtungen gespeichert (einfache Abfragen).
 */
public final class FriendManager {

    private final Map<UUID, Set<UUID>> friends = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> incomingRequests = new ConcurrentHashMap<>();

    public CompletableFuture<Void> createTables() {
        var db = CrafterAPI.database();
        return db.update("""
                CREATE TABLE IF NOT EXISTS ct_friends (
                    uuid CHAR(36) NOT NULL,
                    friend CHAR(36) NOT NULL,
                    PRIMARY KEY (uuid, friend)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_friend_requests (
                    sender CHAR(36) NOT NULL,
                    target CHAR(36) NOT NULL,
                    PRIMARY KEY (sender, target)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        var db = CrafterAPI.database();
        return db.query("SELECT friend FROM ct_friends WHERE uuid = ?", rs -> {
            Set<UUID> set = ConcurrentHashMap.newKeySet();
            while (rs.next()) set.add(UUID.fromString(rs.getString(1)));
            return set;
        }, uuid.toString()).thenCompose(set -> {
            friends.put(uuid, set);
            return db.query("SELECT sender FROM ct_friend_requests WHERE target = ?", rs -> {
                Set<UUID> requests = ConcurrentHashMap.newKeySet();
                while (rs.next()) requests.add(UUID.fromString(rs.getString(1)));
                return requests;
            }, uuid.toString());
        }).thenAccept(requests -> incomingRequests.put(uuid, requests));
    }

    public void unload(UUID uuid) {
        friends.remove(uuid);
        incomingRequests.remove(uuid);
    }

    public Set<UUID> friendsOf(UUID uuid) {
        return friends.getOrDefault(uuid, Set.of());
    }

    public Set<UUID> requestsOf(UUID uuid) {
        return incomingRequests.getOrDefault(uuid, Set.of());
    }

    public boolean areFriends(UUID a, UUID b) {
        return friendsOf(a).contains(b);
    }

    /** Anfrage senden (Ziel darf offline sein). */
    public void request(UUID sender, UUID target) {
        incomingRequests.computeIfAbsent(target, u -> ConcurrentHashMap.newKeySet()).add(sender);
        CrafterAPI.database().update(
                "INSERT IGNORE INTO ct_friend_requests (sender, target) VALUES (?, ?)",
                sender.toString(), target.toString());
    }

    /** target nimmt die Anfrage von sender an. */
    public boolean accept(UUID target, UUID sender) {
        Set<UUID> requests = incomingRequests.get(target);
        if (requests == null || !requests.remove(sender)) return false;

        friends.computeIfAbsent(target, u -> ConcurrentHashMap.newKeySet()).add(sender);
        friends.computeIfAbsent(sender, u -> ConcurrentHashMap.newKeySet()).add(target);

        var db = CrafterAPI.database();
        db.update("DELETE FROM ct_friend_requests WHERE sender = ? AND target = ?",
                sender.toString(), target.toString());
        db.update("INSERT IGNORE INTO ct_friends (uuid, friend) VALUES (?, ?), (?, ?)",
                target.toString(), sender.toString(), sender.toString(), target.toString());
        return true;
    }

    public boolean deny(UUID target, UUID sender) {
        Set<UUID> requests = incomingRequests.get(target);
        boolean removed = requests != null && requests.remove(sender);
        CrafterAPI.database().update(
                "DELETE FROM ct_friend_requests WHERE sender = ? AND target = ?",
                sender.toString(), target.toString());
        return removed;
    }

    public void remove(UUID a, UUID b) {
        friendsOf(a).remove(b);
        friendsOf(b).remove(a);
        CrafterAPI.database().update("""
                DELETE FROM ct_friends
                WHERE (uuid = ? AND friend = ?) OR (uuid = ? AND friend = ?)
                """, a.toString(), b.toString(), b.toString(), a.toString());
    }
}
