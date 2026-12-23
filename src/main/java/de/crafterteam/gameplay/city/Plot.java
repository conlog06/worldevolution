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

    /** 🔗 Zusammengelegte Nachbar-Zellen (Merge) */
    private final Set<Integer> extraCells = ConcurrentHashMap.newKeySet();

    public Set<Integer> extraCells() { return extraCells; }

    private static int cx(int cell, int cellSize, int roadWidth) { return (cell % 1000) * cellSize + roadWidth + (cellSize - roadWidth) / 2; }
    private static int cz(int cell, int cellSize, int roadWidth) { return (cell / 1000) * cellSize + roadWidth + (cellSize - roadWidth) / 2; }

    public boolean contains(int x, int z, int cellSize, int roadWidth, int size) {
        int half = size / 2;
        if (Math.abs(x - centerX(cellSize, roadWidth)) <= half && Math.abs(z - centerZ(cellSize, roadWidth)) <= half) return true;
        if (extraCells.isEmpty()) return false;
        java.util.List<Integer> all = new java.util.ArrayList<>(extraCells);
        all.add(cellIdx);
        for (int a : all) {
            int ax = cx(a, cellSize, roadWidth), az = cz(a, cellSize, roadWidth);
            if (Math.abs(x - ax) <= half && Math.abs(z - az) <= half) return true;
            for (int b : all) { // Straße zwischen zwei zusammengelegten Nachbarn gehört dazu
                if (b <= a) continue;
                int dx = Math.abs(a % 1000 - b % 1000), dz = Math.abs(a / 1000 - b / 1000);
                if (dx + dz != 1) continue;
                int bx = cx(b, cellSize, roadWidth), bz = cz(b, cellSize, roadWidth);
                if (x >= Math.min(ax, bx) - half && x <= Math.max(ax, bx) + half && z >= Math.min(az, bz) - half && z <= Math.max(az, bz) + half) return true;
            }
        }
        return false;
    }
}
