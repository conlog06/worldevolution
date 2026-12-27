package de.crafterteam.gameplay.island;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Profil-/Inselverwaltung (Hypixel-Skyblock-Stil):
 *  – jeder Spieler hat mehrere Profile (Standard 2, per Rang bis 5)
 *  – Co-op: Einladungen belegen einen Profil-Slot des Eingeladenen
 *  – ein Profil ist "aktiv" (Scoreboard, /is home, Progression)
 */
public final class IslandManager {

    private final GameplayPlugin plugin;
    private final Map<Integer, Island> byId = new ConcurrentHashMap<>();
    private final Map<UUID, List<Island>> profiles = new ConcurrentHashMap<>();
    private final Map<UUID, Island> active = new ConcurrentHashMap<>();
    private final Map<Long, Island> byCenter = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> coopInvites = new ConcurrentHashMap<>(); // Ziel → Insel-ID

    public IslandManager(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    /* ── Tabellen (inkl. Migration von der 1-Insel-Version) ── */

    public CompletableFuture<Void> createTables() {
        var db = CrafterAPI.database();
        return db.update("""
                CREATE TABLE IF NOT EXISTS ct_islands (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    owner CHAR(36) NOT NULL,
                    name VARCHAR(32) NULL,
                    grid_idx INT NOT NULL UNIQUE,
                    phase INT NOT NULL DEFAULT 0,
                    broken INT NOT NULL DEFAULT 0,
                    created BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)
                // Migration bestehender Installationen (Fehler werden ignoriert)
                .thenCompose(i -> db.update("ALTER TABLE ct_islands ADD COLUMN name VARCHAR(32) NULL")
                        .exceptionally(ex -> 0))
                .thenCompose(i -> db.update("ALTER TABLE ct_islands DROP INDEX owner")
                        .exceptionally(ex -> 0))
                // Startwahl (Skyblock/Citybuild) – bestehende Profile sind Skyblock-Starter
                .thenCompose(i -> db.update("ALTER TABLE ct_islands ADD COLUMN start_path VARCHAR(8) NOT NULL DEFAULT 'SKYBLOCK'")
                        .exceptionally(ex -> 0))
                .thenCompose(i -> db.update("ALTER TABLE ct_islands ADD COLUMN sky_unlocked TINYINT(1) NOT NULL DEFAULT 1")
                        .exceptionally(ex -> 0))
                .thenCompose(i -> db.update("ALTER TABLE ct_islands ADD COLUMN city_unlocked TINYINT(1) NOT NULL DEFAULT 0")
                        .exceptionally(ex -> 0))
                .thenCompose(i -> db.update("ALTER TABLE ct_islands ADD COLUMN completed TINYINT(1) NOT NULL DEFAULT 0")
                        .exceptionally(ex -> 0))
                .thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_island_members (
                    island_id INT NOT NULL,
                    uuid CHAR(36) NOT NULL,
                    PRIMARY KEY (island_id, uuid)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """))
                .thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_active_island (
                    uuid CHAR(36) PRIMARY KEY,
                    island_id INT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """))
                .thenApply(i -> null);
    }

    /* ── Profil-Slots ─────────────────────────────── */

    public int maxProfiles(Player player) {
        for (int i = 5; i >= 3; i--) {
            if (player.hasPermission("crafterteam.profiles." + i)) return i;
        }
        return plugin.getConfig().getInt("profiles.default", 2);
    }

    public List<Island> profilesOf(UUID uuid) {
        return profiles.getOrDefault(uuid, List.of());
    }

    public int usedSlots(UUID uuid) {
        return profilesOf(uuid).size();
    }

    /** Aktives Profil des Spielers (Kompatibilitäts-Name: byOwner). */
    public Optional<Island> byOwner(UUID uuid) {
        return Optional.ofNullable(active.get(uuid));
    }

    public Optional<Island> islandById(int id) {
        return Optional.ofNullable(byId.get(id));
    }

    public Optional<Island> byCenter(int x, int z) {
        return Optional.ofNullable(byCenter.get(Island.packKey(x, z)));
    }

    /* ── Laden / Entladen ─────────────────────────── */

    public CompletableFuture<Optional<Island>> load(UUID uuid) {
        var db = CrafterAPI.database();
        return db.query("""
                SELECT DISTINCT i.id, i.owner, i.name, i.grid_idx, i.phase, i.broken,
                       i.start_path, i.sky_unlocked, i.city_unlocked, i.completed
                FROM ct_islands i
                LEFT JOIN ct_island_members m ON i.id = m.island_id
                WHERE i.owner = ? OR m.uuid = ?
                ORDER BY i.id
                """, rs -> {
            List<Island> list = new ArrayList<>();
            while (rs.next()) {
                Island island = new Island(rs.getInt(1), UUID.fromString(rs.getString(2)),
                        rs.getString(3), rs.getInt(4), rs.getInt(5), rs.getInt(6));
                island.setPath(de.crafterteam.gameplay.path.StartPath.parse(rs.getString(7)),
                        rs.getBoolean(8), rs.getBoolean(9));
                island.setCompleted(rs.getBoolean(10));
                list.add(island);
            }
            return list;
        }, uuid.toString(), uuid.toString()).thenCompose(list -> {
            List<Island> cached = new ArrayList<>();
            List<CompletableFuture<?>> loads = new ArrayList<>();
            for (Island island : list) {
                Island existing = byId.putIfAbsent(island.id(), island);
                Island target = existing != null ? existing : island;
                cached.add(target);
                if (existing == null) {
                    byCenter.put(Island.packKey(
                            target.centerX(plugin.spacing()), target.centerZ(plugin.spacing())), target);
                    loads.add(plugin.themes().loadUnlocks(target));
                    loads.add(loadMembers(target));
                }
            }
            profiles.put(uuid, cached);
            return CompletableFuture.allOf(loads.toArray(CompletableFuture[]::new))
                    .thenCompose(v -> db.query(
                            "SELECT island_id FROM ct_active_island WHERE uuid = ?",
                            rs -> rs.next() ? rs.getInt(1) : -1, uuid.toString()))
                    .thenApply(activeId -> {
                        Island chosen = cached.stream()
                                .filter(island -> island.id() == activeId).findFirst()
                                .orElse(cached.isEmpty() ? null : cached.getFirst());
                        if (chosen != null) {
                            active.put(uuid, chosen);
                            // aktives Profil immer speichern (LobbySystem liest es für das WorldEvolution-Menü)
                            if (chosen.id() != activeId) {
                                db.update("INSERT INTO ct_active_island (uuid, island_id) VALUES (?, ?) "
                                        + "ON DUPLICATE KEY UPDATE island_id = VALUES(island_id)", uuid.toString(), chosen.id());
                            }
                            plugin.paths().progress().load(chosen.id());
                        }
                        return Optional.ofNullable(chosen);
                    });
        });
    }

    private CompletableFuture<Void> loadMembers(Island island) {
        return CrafterAPI.database().query(
                "SELECT uuid FROM ct_island_members WHERE island_id = ?",
                rs -> {
                    island.members().clear();
                    while (rs.next()) island.members().add(UUID.fromString(rs.getString(1)));
                    return null;
                }, island.id()).thenApply(x -> null);
    }

    public void unload(UUID uuid) {
        active.remove(uuid);
        List<Island> list = profiles.remove(uuid);
        if (list == null) return;
        for (Island island : list) {
            save(island);
            boolean stillNeeded = profiles.values().stream()
                    .anyMatch(other -> other.stream().anyMatch(i -> i.id() == island.id()));
            if (!stillNeeded) {
                byId.remove(island.id());
                byCenter.remove(Island.packKey(
                        island.centerX(plugin.spacing()), island.centerZ(plugin.spacing())));
            }
        }
    }

    /* ── Profil erstellen / wechseln ──────────────── */

    public CompletableFuture<Island> create(Player player) {
        return create(player, de.crafterteam.gameplay.path.StartPath.SKYBLOCK);
    }

    public CompletableFuture<Island> create(Player player, de.crafterteam.gameplay.path.StartPath path) {
        String name = "Profil " + (usedSlots(player.getUniqueId()) + 1);
        return create(player, name, path);
    }

    public CompletableFuture<Island> create(Player player, String name) {
        return create(player, name, de.crafterteam.gameplay.path.StartPath.SKYBLOCK);
    }

    /** Neues Profil – startet als Skyblock (OneBlock-Insel) ODER Citybuild (Grundstück in der Stadt). */
    public CompletableFuture<Island> create(Player player, String name, de.crafterteam.gameplay.path.StartPath path) {
        UUID uuid = player.getUniqueId();
        var db = CrafterAPI.database();
        boolean sky = path == de.crafterteam.gameplay.path.StartPath.SKYBLOCK;

        return db.query("SELECT COALESCE(MAX(grid_idx), -1) + 1 FROM ct_islands",
                        rs -> { rs.next(); return rs.getInt(1); })
                .thenCompose(gridIdx -> db.update(
                                "INSERT INTO ct_islands (owner, name, grid_idx, created, start_path, sky_unlocked, city_unlocked) "
                                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                                uuid.toString(), name, gridIdx, System.currentTimeMillis(), path.name(), sky, !sky)
                        .thenCompose(i -> db.query(
                                "SELECT id FROM ct_islands WHERE grid_idx = ?",
                                rs -> { rs.next(); return rs.getInt(1); }, gridIdx))
                        .thenApply(id -> {
                            Island island = new Island(id, uuid, name, gridIdx, 0, 0);
                            island.setPath(path, sky, !sky);
                            byId.put(id, island);
                            byCenter.put(Island.packKey(
                                    island.centerX(plugin.spacing()), island.centerZ(plugin.spacing())), island);
                            profiles.computeIfAbsent(uuid, u -> new ArrayList<>()).add(island);
                            return island;
                        }))
                .thenApply(island -> {
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) return;
                        if (sky) placeStartBlock(island);
                        switchTo(player, island, false);
                        if (sky) {
                            player.showTitle(Title.title(
                                    Text.mm("<accent><bold>" + island.name() + "</bold></accent>"),
                                    Text.mm("<gray>Ein neuer Anfang – <primary>ein Block</primary>...")));
                        } else {
                            plugin.paths().onCityStart(player, island);
                        }
                        player.sendMessage(Text.prefixed("<success>Profil <white>" + island.name()
                                + "</white> erstellt! <dark_gray>(" + path.display + "<dark_gray>)"));
                    });
                    return island;
                });
    }

    /** Freischaltung speichern (Skyblock/Citybuild). */
    public void savePath(Island island) {
        CrafterAPI.database().update(
                "UPDATE ct_islands SET start_path = ?, sky_unlocked = ?, city_unlocked = ?, completed = ? WHERE id = ?",
                island.startPath().name(), island.skyUnlocked(), island.cityUnlocked(), island.completed(), island.id());
    }

    /** Aktives Profil wechseln (+ optional Teleport). */
    public void switchTo(Player player, Island island, boolean announce) {
        active.put(player.getUniqueId(), island);
        plugin.paths().progress().load(island.id());
        CrafterAPI.database().update("""
                INSERT INTO ct_active_island (uuid, island_id) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE island_id = VALUES(island_id)
                """, player.getUniqueId().toString(), island.id());
        teleportHome(player, island);
        if (announce) {
            player.sendMessage(Text.prefixed("<gray>Aktives Profil: <primary>" + island.name()
                    + "</primary> <dark_gray>(" + (island.owner().equals(player.getUniqueId())
                    ? "dein Profil" : "Co-op") + ")"));
        }
        plugin.scoreboard().update(player);
    }

    /* ── Co-op-Einladungen (belegen einen Slot!) ──── */

    public void invite(Player owner, Player target, Island island) {
        coopInvites.put(target.getUniqueId(), island.id());
        owner.sendMessage(Text.prefixed("<gray>Co-op-Einladung an <primary>"
                + target.getName() + "</primary> gesendet."));
        target.sendMessage(Text.prefixed("<primary>" + owner.getName()
                + "</primary> <gray>lädt dich auf Profil <white>" + island.name()
                + "</white> ein <dark_gray>(belegt einen Profil-Slot!)<gray>: "
                + "<click:run_command:'/is accept'><success>[Annehmen]</success></click>"));
    }

    public void acceptInvite(Player player) {
        Integer islandId = coopInvites.remove(player.getUniqueId());
        Island island = islandId == null ? null : byId.get(islandId);
        if (island == null) {
            player.sendMessage(Text.prefixed("<error>Keine offene Co-op-Einladung."));
            return;
        }
        if (usedSlots(player.getUniqueId()) >= maxProfiles(player)) {
            player.sendMessage(Text.prefixed("<error>Alle deine Profil-Slots sind belegt! "
                    + "<gray>Höhere Ränge haben bis zu 5 Slots."));
            return;
        }
        island.members().add(player.getUniqueId());
        profiles.computeIfAbsent(player.getUniqueId(), u -> new ArrayList<>()).add(island);
        CrafterAPI.database().update(
                "INSERT IGNORE INTO ct_island_members (island_id, uuid) VALUES (?, ?)",
                island.id(), player.getUniqueId().toString());
        player.sendMessage(Text.prefixed("<success>Du bist dem Profil <white>" + island.name()
                + "</white> beigetreten!"));
        switchTo(player, island, true);
    }

    /** Admin: Profil komplett löschen (DB + Caches); bei Online-Spielern wird neu geladen. */
    public CompletableFuture<Void> deleteProfile(Island island) {
        var db = CrafterAPI.database();
        byId.remove(island.id());
        byCenter.remove(Island.packKey(
                island.centerX(plugin.spacing()), island.centerZ(plugin.spacing())));
        profiles.values().forEach(list -> list.removeIf(i -> i.id() == island.id()));
        active.entrySet().removeIf(entry -> entry.getValue().id() == island.id());
        return db.update("DELETE FROM ct_islands WHERE id = ?", island.id())
                .thenCompose(i -> db.update("DELETE FROM ct_island_members WHERE island_id = ?", island.id()))
                .thenCompose(i -> db.update("DELETE FROM ct_island_themes WHERE island_id = ?", island.id()))
                .thenCompose(i -> db.update("DELETE FROM ct_active_island WHERE island_id = ?", island.id()))
                .thenApply(i -> null);
    }

    /* ── Persistenz & Welt ────────────────────────── */

    public void save(Island island) {
        if (!island.dirty()) return;
        island.markSaved();
        int phase = island.phase(), broken = island.broken();
        CrafterAPI.database().ordered("island:" + island.id(), () -> CrafterAPI.database().update(
                "UPDATE ct_islands SET phase = ?, broken = ? WHERE id = ?", phase, broken, island.id()));
    }

    public void saveAll() {
        byId.values().forEach(this::save);
    }

    public void placeStartBlock(Island island) {
        World world = plugin.islandWorld();
        Location center = island.center(world, plugin.spacing(), plugin.islandY());
        if (center.getBlock().getType().isAir()) {
            center.getBlock().setType(Material.GRASS_BLOCK);
        }
    }

    public void teleportHome(Player player, Island island) {
        if (!island.skyUnlocked()) {
            // Citybuild-Starter ohne Skyblock-Freischaltung → in die Stadt statt auf die Insel
            plugin.paths().teleportCity(player, island);
            return;
        }
        player.teleportAsync(island.home(plugin.islandWorld(), plugin.spacing(), plugin.islandY()));
    }
}
