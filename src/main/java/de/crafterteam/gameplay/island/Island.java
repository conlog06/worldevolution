package de.crafterteam.gameplay.island;

import org.bukkit.Location;
import org.bukkit.World;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ein PROFIL im World-Evolution-Modus (wie Hypixel Skyblock):
 * Jedes Profil ist eine eigene Insel mit eigenem OneBlock-Fortschritt,
 * eigenen Themen-Inseln und Co-op-Mitgliedern.
 */
public final class Island {

    private final int id;
    private final UUID owner;
    private final String name;
    private final int gridIndex;
    private int phase;
    private int broken;
    private boolean luckyPending;
    private boolean dirty;
    private final Set<String> themes = ConcurrentHashMap.newKeySet();
    private final Set<UUID> members = ConcurrentHashMap.newKeySet(); // Co-op-Mitglieder

    /* ── Startwahl: Skyblock ODER Citybuild – die andere Welt wird freigeschaltet ── */
    private de.crafterteam.gameplay.path.StartPath startPath = de.crafterteam.gameplay.path.StartPath.SKYBLOCK;
    private boolean skyUnlocked = true;
    private boolean cityUnlocked;

    public de.crafterteam.gameplay.path.StartPath startPath() { return startPath; }
    public boolean skyUnlocked() { return skyUnlocked; }
    public boolean cityUnlocked() { return cityUnlocked; }

    public void setPath(de.crafterteam.gameplay.path.StartPath startPath, boolean skyUnlocked, boolean cityUnlocked) {
        this.startPath = startPath;
        this.skyUnlocked = skyUnlocked;
        this.cityUnlocked = cityUnlocked;
    }

    public void setSkyUnlocked(boolean skyUnlocked) { this.skyUnlocked = skyUnlocked; }

    /** Profil abgeschlossen (beide Welten + Ziele) – erst dann gibt es ein neues Profil */
    private boolean completed;
    public boolean completed() { return completed; }
    public void setCompleted(boolean completed) { this.completed = completed; }
    public void setCityUnlocked(boolean cityUnlocked) { this.cityUnlocked = cityUnlocked; }

    public Island(int id, UUID owner, String name, int gridIndex, int phase, int broken) {
        this.id = id;
        this.owner = owner;
        this.name = name == null ? "Profil" : name;
        this.gridIndex = gridIndex;
        this.phase = phase;
        this.broken = broken;
    }

    public int id() { return id; }
    public UUID owner() { return owner; }
    public String name() { return name; }
    public int gridIndex() { return gridIndex; }
    public int phase() { return phase; }
    public int broken() { return broken; }
    public boolean luckyPending() { return luckyPending; }
    public boolean dirty() { return dirty; }
    public Set<String> themes() { return themes; }
    public Set<UUID> members() { return members; }

    /** Darf am OneBlock farmen & auf der Insel bauen: Besitzer + Co-op. */
    public boolean canFarm(UUID uuid) {
        return owner.equals(uuid) || members.contains(uuid);
    }

    public void setLuckyPending(boolean luckyPending) { this.luckyPending = luckyPending; }
    public void markSaved() { this.dirty = false; }

    public void incrementBroken() {
        broken++;
        dirty = true;
    }

    public void advancePhase() {
        phase++;
        dirty = true;
    }

    /** 🌟 Prestige: OneBlock wieder ab Phase 1 (Gebäude & Themen-Inseln bleiben) */
    public void restartPhases() {
        phase = 0;
        broken = 0;
        dirty = true;
    }

    public int level() {
        return 1 + phase * 10 + broken / 50 + themes.size() * 5;
    }

    /* ── Grid-Mathematik ───────────────────────────── */

    public int centerX(int spacing) { return (gridIndex % 1000) * spacing; }
    public int centerZ(int spacing) { return (gridIndex / 1000) * spacing; }

    public Location center(World world, int spacing, int y) {
        return new Location(world, centerX(spacing), y, centerZ(spacing));
    }

    public Location home(World world, int spacing, int y) {
        return new Location(world, centerX(spacing) + 0.5, y + 1, centerZ(spacing) + 0.5);
    }

    public static long packKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }
}
