package de.crafterteam.gameplay.city;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Verwaltet alle Citybuild-Grundstücke.
 * Alle Plots werden beim Start komplett geladen (Schutz gilt auch für Offline-Besitzer).
 */
public final class PlotManager {

    private final GameplayPlugin plugin;
    private final Map<Integer, Plot> byCell = new ConcurrentHashMap<>();
    private final Map<Integer, Plot> byIsland = new ConcurrentHashMap<>();

    public PlotManager(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    /* ── Config-Shortcuts ─────────────────────────── */

    public int cellSize() { return plugin.getConfig().getInt("city.cell-size", 320); }
    public int roadWidth() { return plugin.getConfig().getInt("city.road-width", 12); }
    public int groundY() { return plugin.getConfig().getInt("city.ground-y", 64); }
    public int requiredThemes() { return plugin.getConfig().getInt("city.required-themes", 4); }
    public long claimCost() { return plugin.price(plugin.getConfig().getLong("city.claim-cost", 25_000)); }
    public List<Integer> sizes() { return plugin.getConfig().getIntegerList("city.sizes"); }

    public int sizeOf(Plot plot) {
        List<Integer> sizes = sizes();
        return sizes.get(Math.min(plot.sizeIndex(), sizes.size() - 1));
    }

    public Optional<Long> upgradeCost(Plot plot) {
        List<Long> costs = plugin.getConfig().getLongList("city.upgrade-costs");
        return plot.sizeIndex() < costs.size() ? Optional.of(plugin.price(costs.get(plot.sizeIndex()))) : Optional.empty();
    }

    /* ── Persistenz ───────────────────────────────── */

    public CompletableFuture<Void> createTables() {
        // Migration: Plots werden Profilen (Inseln) zugeordnet
        CrafterAPI.database().update("ALTER TABLE ct_plots ADD COLUMN island_id INT NULL")
                .exceptionally(ex -> 0)
                .thenCompose(i -> CrafterAPI.database().update("""
                        UPDATE ct_plots p
                        LEFT JOIN ct_active_island a ON a.uuid = p.owner
                        LEFT JOIN (SELECT owner o, MIN(id) mid FROM ct_islands GROUP BY owner) f ON f.o = p.owner
                        SET p.island_id = COALESCE(a.island_id, f.mid)
                        WHERE p.island_id IS NULL
                        """).exceptionally(ex -> 0));
        return createTablesInternal();
    }

    private CompletableFuture<Void> createTablesInternal() {
        var db = CrafterAPI.database();
        return db.update("""
                CREATE TABLE IF NOT EXISTS ct_plots (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    owner CHAR(36) NOT NULL,
                    island_id INT NULL,
                    cell_idx INT NOT NULL UNIQUE,
                    size_index INT NOT NULL DEFAULT 0,
                    created BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_plot_merge (
                    cell_idx INT PRIMARY KEY,
                    main_cell INT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_plot_trust (
                    plot_id INT NOT NULL,
                    uuid CHAR(36) NOT NULL,
                    PRIMARY KEY (plot_id, uuid)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenApply(i -> null);
    }

    /** Beim Serverstart: ALLE Grundstücke laden – Schutz auch für Offline-Spieler. */
    public CompletableFuture<Void> loadAll() {
        var db = CrafterAPI.database();
        return db.query("SELECT id, owner, cell_idx, size_index, COALESCE(island_id, -1) FROM ct_plots", rs -> {
            byCell.clear();
            byIsland.clear();
            while (rs.next()) {
                Plot plot = new Plot(rs.getInt(1), UUID.fromString(rs.getString(2)),
                        rs.getInt(5), rs.getInt(3), rs.getInt(4));
                byCell.put(plot.cellIdx(), plot);
                if (plot.islandId() > 0) byIsland.put(plot.islandId(), plot);
            }
            return null;
        }).thenCompose(x -> db.query("SELECT cell_idx, main_cell FROM ct_plot_merge", rs -> {
            while (rs.next()) {
                Plot main = byCell.get(rs.getInt(2));
                if (main != null && !byCell.containsKey(rs.getInt(1))) {
                    main.extraCells().add(rs.getInt(1));
                    byCell.put(rs.getInt(1), main);
                }
            }
            return null;
        }).exceptionally(ex -> null)).thenCompose(x -> db.query("SELECT plot_id, uuid FROM ct_plot_trust", rs -> {
            while (rs.next()) {
                Plot plot = byCellById(rs.getInt(1));
                if (plot != null) plot.trusted().add(UUID.fromString(rs.getString(2)));
            }
            return null;
        })).thenAccept(x ->
                plugin.getLogger().info(byCell.size() + " Citybuild-Grundstücke geladen."));
    }

    private Plot byCellById(int plotId) {
        return byCell.values().stream().filter(p -> p.id() == plotId).findFirst().orElse(null);
    }

    /** Alle Grundstücke (ohne Duplikate durch Merge) */
    public java.util.Collection<Plot> all() {
        return new java.util.LinkedHashSet<>(byCell.values());
    }

    public boolean cellFree(int cell) {
        return cell >= 0 && cell % 1000 >= 0 && !byCell.containsKey(cell);
    }

    /** Freie Nachbar-Zellen eines Grundstücks (N/S/O/W), für Merge */
    public List<Integer> freeNeighbours(Plot plot) {
        java.util.Set<Integer> cells = new java.util.LinkedHashSet<>(plot.extraCells());
        cells.add(plot.cellIdx());
        List<Integer> out = new java.util.ArrayList<>();
        for (int c : cells) {
            int x = c % 1000, z = c / 1000;
            int[][] n = {{x + 1, z}, {x - 1, z}, {x, z + 1}, {x, z - 1}};
            for (int[] p : n) {
                if (p[0] < 0 || p[1] < 0 || p[0] >= 1000) continue;
                int idx = p[1] * 1000 + p[0];
                if (cellFree(idx) && !out.contains(idx)) out.add(idx);
            }
        }
        return out;
    }

    /** 🔗 Nachbar-Zelle an das Grundstück anhängen (Straße dazwischen wird bebaubar) */
    public boolean merge(Plot plot, int cell) {
        if (!cellFree(cell) || !freeNeighbours(plot).contains(cell)) return false;
        plot.extraCells().add(cell);
        byCell.put(cell, plot);
        CrafterAPI.database().update("INSERT INTO ct_plot_merge (cell_idx, main_cell) VALUES (?, ?)", cell, plot.cellIdx());
        return true;
    }

    /** Grundstück an einen neuen Besitzer (dessen aktives Profil) übertragen – Trust wird geleert */
    public Plot transfer(Plot plot, UUID newOwner, int islandId) {
        Plot neu = new Plot(plot.id(), newOwner, islandId, plot.cellIdx(), plot.sizeIndex());
        neu.extraCells().addAll(plot.extraCells());
        byCell.put(plot.cellIdx(), neu);
        for (int c : plot.extraCells()) byCell.put(c, neu);
        byIsland.remove(plot.islandId());
        byIsland.put(islandId, neu);
        CrafterAPI.database().update("UPDATE ct_plots SET owner = ?, island_id = ?, created = ? WHERE cell_idx = ?",
                newOwner.toString(), islandId, System.currentTimeMillis(), plot.cellIdx());
        CrafterAPI.database().update("DELETE t FROM ct_plot_trust t JOIN ct_plots p ON p.id = t.plot_id WHERE p.cell_idx = ?", plot.cellIdx());
        return neu;
    }

    /** Plot des AKTIVEN Profils – wechselt automatisch mit /is profiles! */
    public Optional<Plot> byOwner(UUID uuid) {
        return plugin.islands().byOwner(uuid).flatMap(island -> byIsland(island.id()));
    }

    public Optional<Plot> byIsland(int islandId) { return Optional.ofNullable(byIsland.get(islandId)); }

    /* ── Claim / Upgrade ──────────────────────────── */

    public enum ClaimResult { OK, ALREADY_OWNED, PROGRESSION_LOCKED, NO_MONEY, NO_ECONOMY }

    public ClaimResult claim(Player player) {
        return claim(player, false);
    }

    /** @param free erstes Grundstück eines Citybuild-Starters (keine Kosten) */
    public ClaimResult claim(Player player, boolean free) {
        UUID uuid = player.getUniqueId();
        var islandOpt = plugin.islands().byOwner(uuid);
        if (islandOpt.isEmpty()) return ClaimResult.PROGRESSION_LOCKED;
        var island = islandOpt.get();
        if (!island.owner().equals(uuid)) return ClaimResult.PROGRESSION_LOCKED; // nur Profil-Besitzer claimt
        if (byIsland.containsKey(island.id())) return ClaimResult.ALREADY_OWNED; // PRO PROFIL EINE CITY

        // Citybuild-Starter haben Citybuild sofort, Skyblock-Starter brauchen X Themen-Inseln
        if (!plugin.paths().canClaimCity(island)) return ClaimResult.PROGRESSION_LOCKED;
        boolean gratis = free && island.startPath() == de.crafterteam.gameplay.path.StartPath.CITY;

        if (!gratis) {
            var eco = CrafterAPI.economy().orElse(null);
            if (eco == null) return ClaimResult.NO_ECONOMY;
            if (!eco.withdraw(uuid, claimCost())) return ClaimResult.NO_MONEY;
        }

        // erste freie Zelle in Reihe 0 (Lücken durch freigegebene Grundstücke werden wiederverwendet)
        int cellIdx = 0;
        while (byCell.containsKey(cellIdx)) cellIdx++;
        Plot plot = new Plot(-1, uuid, island.id(), cellIdx, 0);
        byCell.put(cellIdx, plot);
        byIsland.put(island.id(), plot);

        CrafterAPI.database().update(
                "INSERT INTO ct_plots (owner, island_id, cell_idx, size_index, created) VALUES (?, ?, ?, 0, ?)",
                uuid.toString(), island.id(), cellIdx, System.currentTimeMillis());
        plugin.paths().onCityUnlocked(player, island);

        teleportHome(player, plot);
        player.playSound(Sound.sound(Key.key("minecraft", "ui.toast.challenge_complete"),
                Sound.Source.MASTER, 1f, 1f));
        player.sendMessage(Text.prefixed("<success>Grundstück beansprucht! <gray>Größe: <white>"
                + sizeOf(plot) + "x" + sizeOf(plot) + " <gray>– baue deine Stadt!"));
        return ClaimResult.OK;
    }

    public enum UpgradeResult { OK, MAX, NO_MONEY }

    public UpgradeResult upgrade(Player player, Plot plot) {
        Optional<Long> cost = upgradeCost(plot);
        if (cost.isEmpty()) return UpgradeResult.MAX;
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null || !eco.withdraw(player.getUniqueId(), cost.get())) {
            return UpgradeResult.NO_MONEY;
        }
        plot.setSizeIndex(plot.sizeIndex() + 1);
        // nur DIESES Profil-Grundstück (früher: alle Grundstücke des Besitzers)
        CrafterAPI.database().update(
                "UPDATE ct_plots SET size_index = ? WHERE island_id = ?",
                plot.sizeIndex(), plot.islandId());
        plugin.paths().progress().onPlotUpgrade(player);
        return UpgradeResult.OK;
    }

    /* ── Trust ────────────────────────────────────── */

    public void trust(Plot plot, UUID target, boolean add) {
        if (add) {
            plot.trusted().add(target);
            CrafterAPI.database().update(
                    "INSERT IGNORE INTO ct_plot_trust (plot_id, uuid) SELECT id, ? FROM ct_plots WHERE island_id = ?",
                    target.toString(), plot.islandId());
        } else {
            plot.trusted().remove(target);
            CrafterAPI.database().update("""
                    DELETE t FROM ct_plot_trust t
                    JOIN ct_plots p ON p.id = t.plot_id
                    WHERE p.island_id = ? AND t.uuid = ?
                    """, plot.islandId(), target.toString());
        }
    }

    /* ── Schutz & Teleport ────────────────────────── */

    /** Grundstück an (x, z) – nur innerhalb der Grundstücksfläche (nicht Straße) */
    public Plot plotAt(int x, int z) {
        int cellX = Math.floorDiv(x, cellSize());
        int cellZ = Math.floorDiv(z, cellSize());
        if (cellX < 0 || cellZ < 0) return null;
        Plot plot = byCell.get(cellZ * 1000 + cellX);
        if (plot == null || !plot.contains(x, z, cellSize(), roadWidth(), sizeOf(plot))) return null;
        return plot;
    }

    private java.util.function.BiPredicate<Plot, UUID> tenantCheck;

    /** Zusätzliche Baurechte (Mieter eines Grundstücks) */
    public void tenantCheck(java.util.function.BiPredicate<Plot, UUID> check) { this.tenantCheck = check; }

    /** Darf uuid an (x, z) in der Stadtwelt bauen? */
    public boolean canBuild(UUID uuid, int x, int z) {
        int cellX = Math.floorDiv(x, cellSize());
        int cellZ = Math.floorDiv(z, cellSize());
        if (cellX < 0 || cellZ < 0) return false;
        Plot plot = byCell.get(cellZ * 1000 + cellX);
        if (plot == null) return false;
        if (!plot.contains(x, z, cellSize(), roadWidth(), sizeOf(plot))) return false;
        if (plot.canBuild(uuid)) return true;
        if (tenantCheck != null && tenantCheck.test(plot, uuid)) return true; // 🔑 Mieter
        // Co-op: Profil-Mitglieder haben automatisch Trust auf der City des Profils
        return plugin.islands().islandById(plot.islandId())
                .map(island -> island.canFarm(uuid)).orElse(false);
    }

    public Location home(Plot plot) {
        return new Location(plugin.cityWorld(),
                plot.centerX(cellSize(), roadWidth()) + 0.5,
                groundY() + 1,
                plot.centerZ(cellSize(), roadWidth()) + 0.5);
    }

    public void teleportHome(Player player, Plot plot) {
        player.teleportAsync(home(plot));
    }
}
