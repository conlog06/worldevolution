package de.crafterteam.core.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Spielernamen mit Zwischenspeicher – getOfflinePlayer(..).getName() liest bei Offline-Spielern sonst jedes Mal von der Festplatte. */
public final class Names {

    private static final Map<UUID, String> CACHE = new ConcurrentHashMap<>();

    private Names() {}

    /** @return Name oder null, wenn der Spieler nie da war */
    public static String of(UUID uuid) {
        if (uuid == null) return null;
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) return p.getName();
        String n = CACHE.computeIfAbsent(uuid, u -> {
            String x = Bukkit.getOfflinePlayer(u).getName();
            return x == null ? "" : x;
        });
        return n.isEmpty() ? null : n;
    }

    public static void put(Player p) { CACHE.put(p.getUniqueId(), p.getName()); }
}
