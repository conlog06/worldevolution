package de.crafterteam.social.clans;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Ein Spieler-Clan mit Rollen. */
public final class Clan {

    public enum Role {
        LEADER("<gold>Anführer"), OFFICER("<aqua>Offizier"), MEMBER("<gray>Mitglied");
        public final String display;
        Role(String display) { this.display = display; }
    }

    private final int id;
    private final String tag;
    private final String name;
    private final UUID leader;
    private final Map<UUID, Role> members = new ConcurrentHashMap<>();

    public Clan(int id, String tag, String name, UUID leader) {
        this.id = id;
        this.tag = tag;
        this.name = name;
        this.leader = leader;
    }

    public int id() { return id; }
    public String tag() { return tag; }
    public String name() { return name; }
    public UUID leader() { return leader; }
    public Map<UUID, Role> members() { return members; }
    public Role roleOf(UUID uuid) { return members.get(uuid); }
}
