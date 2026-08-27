package de.crafterteam.bank.model;

import org.bukkit.Material;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Ein Bankkonto – persönlich (teilbar) oder Clanbank. */
public final class Account {

    public enum Type { PERSONAL, CLAN }

    public enum Role {
        OWNER("<gold>Inhaber"), MEMBER("<gray>Mitglied");
        public final String display;
        Role(String display) { this.display = display; }
    }

    /** Kontorang aus der config.yml. */
    public record Tier(String id, String name, Material icon,
                       long maxBalance, double interest, long upgradeCost) {}

    private final int id;
    private final String name;
    private final Type type;
    private final Integer clanId; // nur bei Type.CLAN
    private int tier;
    private long balance;
    private final Map<UUID, Role> members = new ConcurrentHashMap<>();

    public Account(int id, String name, Type type, Integer clanId, int tier, long balance) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.clanId = clanId;
        this.tier = tier;
        this.balance = balance;
    }

    public int id() { return id; }
    public String name() { return name; }
    public Type type() { return type; }
    public Integer clanId() { return clanId; }
    public int tier() { return tier; }
    public long balance() { return balance; }
    public Map<UUID, Role> members() { return members; }

    public Role roleOf(UUID uuid) { return members.get(uuid); }
    public boolean isOwner(UUID uuid) { return members.get(uuid) == Role.OWNER; }

    /* Nur vom AccountManager aufzurufen (Cache-Autorität, Write-Through in DB). */
    public void setBalance(long balance) { this.balance = balance; }
    public void setTier(int tier) { this.tier = tier; }
}
