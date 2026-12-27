package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Einfacher Schlüssel/Wert-Speicher für neue Features (Skills, Events, Story, Haustiere …).
 * Pro Spieler: {@code we_data}, global: {@code we_global}. Beim Join geladen, gebündelt geschrieben.
 */
public final class Store {

    private final Map<UUID, Map<String, String>> players = new ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentSkipListMap<String, String> global = new java.util.concurrent.ConcurrentSkipListMap<>();

    public CompletableFuture<Void> createTables() {
        var db = CrafterAPI.database();
        return db.update("""
                        create table if not exists we_data (
                            uuid char(36) not null,
                            k varchar(64) not null,
                            v text not null,
                            primary key (uuid, k)
                        ) engine=InnoDB default charset=utf8mb4
                        """)
                .thenCompose(i -> db.update("""
                        create table if not exists we_global (
                            k varchar(96) not null primary key,
                            v mediumtext not null
                        ) engine=InnoDB default charset=utf8mb4
                        """))
                .thenCompose(i -> db.query("select k, v from we_global", rs -> {
                    while (rs.next()) global.put(rs.getString(1), rs.getString(2));
                    return null;
                })).thenApply(x -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        return CrafterAPI.database().query("select k, v from we_data where uuid = ?", rs -> {
            Map<String, String> map = new ConcurrentHashMap<>();
            while (rs.next()) map.put(rs.getString(1), rs.getString(2));
            return map;
        }, uuid.toString()).thenAccept(map -> players.put(uuid, map)).exceptionally(ex -> {
            org.bukkit.Bukkit.getLogger().warning("[WorldEvolution] Spielerdaten " + uuid + " konnten nicht geladen werden: " + ex.getMessage());
            return null;
        });
    }

    public void unload(UUID uuid) {
        players.remove(uuid);
    }

    public boolean loaded(UUID uuid) {
        return players.containsKey(uuid);
    }

    /* ── pro Spieler ── */

    public String get(UUID uuid, String key, String def) {
        Map<String, String> m = players.get(uuid);
        return m == null ? def : m.getOrDefault(key, def);
    }

    public long getLong(UUID uuid, String key) {
        try {
            return Long.parseLong(get(uuid, key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public void set(UUID uuid, String key, String value) {
        Map<String, String> m = players.get(uuid);
        if (m != null) m.put(key, value);
        CrafterAPI.database().deferUpdate("d:" + uuid + ":" + key,
                "insert into we_data (uuid, k, v) values (?, ?, ?) on duplicate key update v = values(v)",
                uuid.toString(), key, value);
    }

    public long add(UUID uuid, String key, long delta) {
        if (!players.containsKey(uuid)) {
            // (noch) nicht geladen: in der Datenbank addieren statt den gespeicherten Wert mit „0 + delta“ zu überschreiben
            addInDatabase(uuid, key, delta);
            return delta;
        }
        long v = getLong(uuid, key) + delta;
        set(uuid, key, String.valueOf(v));
        return v;
    }

    /* ── global ── */

    public String global(String key, String def) {
        return global.getOrDefault(key, def);
    }

    public void setGlobal(String key, String value) {
        global.put(key, value);
        CrafterAPI.database().deferUpdate("g:" + key,
                "insert into we_global (k, v) values (?, ?) on duplicate key update v = values(v)", key, value);
    }

    public long globalLong(String key) {
        try {
            return Long.parseLong(global(key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public long addGlobal(String key, long delta) {
        long v = globalLong(key) + delta;
        setGlobal(key, String.valueOf(v));
        return v;
    }

    /** Alle globalen Schlüssel mit Präfix (Ranglisten, Börse …). */
    public Map<String, String> globalsWithPrefix(String prefix) {
        // sortierte Map: nur der passende Bereich statt aller Schlüssel
        return new java.util.TreeMap<>(global.subMap(prefix, true, prefix + Character.MAX_VALUE, false));
    }

    /** Offline-Spieler: Wert direkt addieren (z. B. Clan-Punkte, Shop-Einnahmen). */
    public void addOffline(UUID uuid, String key, long delta) {
        if (players.containsKey(uuid)) {
            add(uuid, key, delta);
            return;
        }
        addInDatabase(uuid, key, delta);
    }

    private void addInDatabase(UUID uuid, String key, long delta) {
        // erst verzögerte Stände schreiben, sonst überschreibt ein älterer die Gutschrift
        CrafterAPI.database().flushAsync().thenCompose(x -> CrafterAPI.database().update("insert into we_data (uuid, k, v) values (?, ?, ?) "
                + "on duplicate key update v = cast(v as signed) + ?", uuid.toString(), key, String.valueOf(delta), delta)).exceptionally(ex -> {
            org.bukkit.Bukkit.getLogger().warning("[WorldEvolution] " + key + " für " + uuid + " nicht gespeichert: " + ex.getMessage());
            return 0;
        });
    }
}
