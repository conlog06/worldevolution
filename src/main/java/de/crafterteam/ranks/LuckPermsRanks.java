package de.crafterteam.ranks;

import de.crafterteam.core.economy.RankProvider;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;

import java.util.UUID;

/**
 * Netzwerk-Modus: Ränge kommen aus LuckPerms (wie im LobbySystem & BungeeSystem-Chat).
 * Das eigene Rangsystem bleibt dann aus, Scoreboard & Co. zeigen trotzdem den Rang.
 * Wird nur geladen, wenn LuckPerms installiert ist.
 */
public final class LuckPermsRanks implements RankProvider {

    private final LuckPerms api = LuckPermsProvider.get();

    private static String toMini(String legacy) {
        if (legacy == null || legacy.isEmpty()) return "";
        if (legacy.indexOf('&') < 0 && legacy.indexOf('§') < 0) return legacy; // schon MiniMessage
        var component = legacy.indexOf('§') >= 0
                ? LegacyComponentSerializer.legacySection().deserialize(legacy)
                : LegacyComponentSerializer.legacyAmpersand().deserialize(legacy);
        return MiniMessage.miniMessage().serialize(component);
    }

    @Override
    public String rankName(UUID uuid) {
        User user = api.getUserManager().getUser(uuid);
        if (user == null) return "<white>Spieler";
        Group group = api.getGroupManager().getGroup(user.getPrimaryGroup());
        String name = group == null ? user.getPrimaryGroup()
                : group.getDisplayName() != null ? group.getDisplayName() : group.getName();
        String prefix = prefix(uuid);
        // Farbe aus dem Prefix übernehmen, falls vorhanden
        String color = prefix.startsWith("<") ? prefix.substring(0, prefix.indexOf('>') + 1) : "<white>";
        return color + Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    @Override
    public String prefix(UUID uuid) {
        User user = api.getUserManager().getUser(uuid);
        if (user == null) return "";
        return toMini(user.getCachedData().getMetaData().getPrefix());
    }
}
