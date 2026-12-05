package de.crafterteam.gameplay.city;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Ein riesiges Spieler-Grundstück in der gemeinsamen Citybuild-Welt. */
public final class Plot {

    private final int id;
    private final UUID owner;
    private final int islandId; // Das Profil, zu dem diese City gehört
    private final int cellIdx;
    private int sizeIndex; // Index in city.sizes (100 → 150 → 200 → 300)
    private final Set<UUID> trusted = ConcurrentHashMap.newKeySet();

    public Plot(int id, UUID owner, int islandId, int cellIdx, int sizeIndex) {
        this.id = id;
        this.owner = owner;
        this.islandId = islandId;
        this.cellIdx = cellIdx;
        this.sizeIndex = sizeIndex;
    }

    public int id() { return id; }
    public UUID owner() { return owner; }
    public int islandId() { return islandId; }
    public int cellIdx() { return cellIdx; }
    public int sizeIndex() { return sizeIndex; }
    public Set<UUID> trusted() { return trusted; }

    public void setSizeIndex(int sizeIndex) { this.sizeIndex = sizeIndex; }

    public boolean canBuild(UUID uuid) {
        return owner.equals(uuid) || trusted.contains(uuid);
    }

    public int cellX() { return cellIdx % 1000; }
    public int cellZ() { return cellIdx / 1000; }

    /** Grundstücks-Mittelpunkt: mittig in der bebaubaren Fläche (hinter der Straße). */
    public int centerX(int cellSize, int roadWidth) {
        return cellX() * cellSize + roadWidth + (cellSize - roadWidth) / 2;
    }

    public int centerZ(int cellSize, int roadWidth) {
        return cellZ() * cellSize + roadWidth + (cellSize - roadWidth) / 2;
    }

    public boolean contains(int x, int z, int cellSize, int roadWidth, int size) {
        int half = size / 2;
        return Math.abs(x - centerX(cellSize, roadWidth)) <= half
                && Math.abs(z - centerZ(cellSize, roadWidth)) <= half;
    }
}
