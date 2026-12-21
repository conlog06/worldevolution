package de.crafterteam.gameplay.npc;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.gui.AuctionMenu;
import de.crafterteam.gameplay.gui.MainMenu;
import de.crafterteam.gameplay.gui.ShopMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 🗿 NPC-System: unverwundbare Villager, die per Klick GUIs öffnen (MENU/SHOP/AH/BANK). */
public final class NpcManager implements Listener {

    private final GameplayPlugin plugin;
    private final NamespacedKey npcTag;
    private final List<Entity> spawned = new ArrayList<>();
    /** 3D-Modell-NPCs (ModelNpcs): id, Ort, Aktion */
    private record ModelRef(String id, Location loc, String action) {}
    private final List<ModelRef> models = new ArrayList<>();
    private int modelSeq;

    public NpcManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        this.npcTag = new NamespacedKey(plugin, "npc_action");
    }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_npcs (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    world VARCHAR(48) NOT NULL,
                    x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL,
                    yaw FLOAT NOT NULL,
                    name VARCHAR(64) NOT NULL,
                    action VARCHAR(16) NOT NULL,
                    skin VARCHAR(16) NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenCompose(i -> CrafterAPI.database()
                        .update("ALTER TABLE ct_npcs ADD COLUMN skin VARCHAR(16) NULL")
                        .exceptionally(ex -> 0))
                .thenApply(i -> null);
    }

    public CompletableFuture<Void> loadAll() {
        return CrafterAPI.database().query(
                "SELECT world, x, y, z, yaw, name, action, skin FROM ct_npcs", rs -> {
                    List<Object[]> rows = new ArrayList<>();
                    while (rs.next()) {
                        rows.add(new Object[]{rs.getString(1), rs.getDouble(2), rs.getDouble(3),
                                rs.getDouble(4), rs.getFloat(5), rs.getString(6), rs.getString(7),
                                rs.getString(8)});
                    }
                    return rows;
                }).thenAccept(rows -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            for (Object[] row : rows) {
                World world = Bukkit.getWorld((String) row[0]);
                if (world == null) continue;
                Location loc = new Location(world, (double) row[1], (double) row[2],
                        (double) row[3], (float) row[4], 0f);
                spawnNpc(loc, (String) row[5], (String) row[6], (String) row[7]);
            }
            plugin.getLogger().info(spawned.size() + " NPCs gespawnt.");
        }));
    }

    public void create(Player creator, String name, String action, String skin) {
        Location loc = creator.getLocation();
        CrafterAPI.database().update(
                "INSERT INTO ct_npcs (world, x, y, z, yaw, name, action, skin) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(),
                name, action, skin);
        spawnNpc(loc, name, action, skin);
        creator.sendMessage(Text.prefixed("<success>NPC erstellt <gray>(Aktion: <white>" + action
                + "</white>" + (skin != null ? ", Skin: <white>" + skin + "</white>" : "") + ")"));
    }

    /** NPC ohne Spieler anlegen (automatische Einrichtung der Spawn-Stadt). */
    public void createAt(Location loc, String name, String action, String skin) {
        CrafterAPI.database().update(
                "insert into ct_npcs (world, x, y, z, yaw, name, action, skin) values (?, ?, ?, ?, ?, ?, ?, ?)",
                loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), name, action, skin);
        spawnNpc(loc, name, action, skin);
    }

    public long countIn(World world) {
        return spawned.stream().filter(e -> e.isValid() && e.getWorld().equals(world)).count()
                + models.stream().filter(m -> world.equals(m.loc().getWorld())).count();
    }

    private void spawnNpc(Location loc, String name, String action, String skin) {
        // "-"/"pack" = eigenes 3D-Modell aus dem Ressourcenpaket (mit Animationen)
        if (skin != null && (skin.equals("-") || skin.equalsIgnoreCase("pack")) && plugin.getConfig().getBoolean("npcs.models", true)) {
            String id = "menu:" + (modelSeq++);
            String act = action.toUpperCase();
            ModelNpcs.register(id, loc, ModelNpcs.modelForAction(action), name + "\n<yellow>» Rechtsklick «",
                    hit -> hit.getPersistentDataContainer().set(npcTag, PersistentDataType.STRING, act));
            models.add(new ModelRef(id, loc.clone(), act));
            return;
        }
        loc.getChunk().load();
        Entity npc;
        if (skin != null && !skin.isBlank()) {
            // Skin-NPC: echte Spielerfigur (Mannequin) mit Skin des Spielernamens
            npc = loc.getWorld().spawn(loc, org.bukkit.entity.Mannequin.class, m -> {
                // "-"/"pack" = eigener Skin aus dem Ressourcenpaket passend zur Aktion, sonst Spielername
                m.setProfile(skin.equals("-") || skin.equalsIgnoreCase("pack")
                        ? de.crafterteam.gameplay.content.NpcSkins.forAction(action)
                        : io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name(skin).build());
                m.setImmovable(true);
                m.setGravity(false);
                m.setDescription(net.kyori.adventure.text.Component.empty());
            });
        } else {
            Villager villager = loc.getWorld().spawn(loc, Villager.class);
            villager.setAI(false);
            npc = villager;
        }
        npc.setInvulnerable(true);
        npc.setSilent(true);
        npc.setPersistent(true);
        npc.customName(Text.mm(name));
        npc.setCustomNameVisible(true);
        npc.getPersistentDataContainer().set(npcTag, PersistentDataType.STRING, action.toUpperCase());
        spawned.add(npc);
    }

    /** Kopf-Klau am Skin-NPC verhindern. */
    @EventHandler
    public void onManipulate(org.bukkit.event.player.PlayerArmorStandManipulateEvent event) {
        if (event.getRightClicked().getPersistentDataContainer()
                .has(npcTag, PersistentDataType.STRING)) {
            event.setCancelled(true);
        }
    }

    /** Entfernt den nächsten NPC im Umkreis von 4 Blöcken (Welt + DB). */
    public void removeNearest(Player p) {
        Entity best = null;
        double bestD = 16;
        for (Entity e : spawned) {
            if (!e.isValid() || !e.getWorld().equals(p.getWorld())) continue;
            double d = e.getLocation().distanceSquared(p.getLocation());
            if (d < bestD) { bestD = d; best = e; }
        }
        ModelRef bestModel = null;
        for (ModelRef m : models) {
            if (!p.getWorld().equals(m.loc().getWorld())) continue;
            double d = m.loc().distanceSquared(p.getLocation());
            if (d < bestD) { bestD = d; bestModel = m; best = null; }
        }
        if (best == null && bestModel == null) {
            p.sendMessage(Text.prefixed("<error>Kein NPC in deiner Nähe (4 Blöcke)."));
            return;
        }
        Location l = best != null ? best.getLocation() : bestModel.loc();
        if (bestModel != null) {
            ModelNpcs.unregister(bestModel.id());
            models.remove(bestModel);
        }
        CrafterAPI.database().update("delete from ct_npcs where world = ? and abs(x - ?) < 0.6 and abs(y - ?) < 0.6 and abs(z - ?) < 0.6",
                l.getWorld().getName(), l.getX(), l.getY(), l.getZ());
        if (best != null) {
            best.remove();
            spawned.remove(best);
        }
        p.sendMessage(Text.prefixed("<success>NPC entfernt."));
    }

    public void list(Player p) {
        StringBuilder sb = new StringBuilder("<gold><bold>NPCs</bold></gold>");
        for (Entity e : spawned) {
            if (!e.isValid()) continue;
            Location l = e.getLocation();
            sb.append("\n<gray>").append(e.getPersistentDataContainer().get(npcTag, PersistentDataType.STRING))
                    .append(" <dark_gray>» <white>").append(l.getWorld().getName()).append(" ")
                    .append(l.getBlockX()).append(" ").append(l.getBlockY()).append(" ").append(l.getBlockZ());
        }
        for (ModelRef m : models) {
            sb.append("\n<gray>").append(m.action()).append(" <aqua>(3D)</aqua> <dark_gray>» <white>").append(m.loc().getWorld().getName()).append(" ")
                    .append(m.loc().getBlockX()).append(" ").append(m.loc().getBlockY()).append(" ").append(m.loc().getBlockZ());
        }
        p.sendMessage(Text.mm(sb.toString()));
    }

    public void despawnAll() {
        ModelNpcs.unregisterPrefix("menu:");
        models.clear();
        spawned.forEach(Entity::remove);
        spawned.clear();
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        String action = event.getRightClicked().getPersistentDataContainer()
                .get(npcTag, PersistentDataType.STRING);
        if (action == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        switch (action) {
            case "SHOP" -> new ShopMenu(plugin, player).open();
            case "SKYBLOCK" -> plugin.paths().goTo(player, de.crafterteam.gameplay.path.PathManager.Target.SKYBLOCK);
            case "CITYBUILD" -> plugin.paths().goTo(player, de.crafterteam.gameplay.path.PathManager.Target.CITYBUILD);
            case "START" -> player.performCommand("start");
            case "MIETE", "MARKT" -> player.performCommand("miete");
            case "ARENA", "KOLOSSEUM" -> player.performCommand("arena");
            case "CLAN", "CLANS" -> player.performCommand("clans");
            case "STADT", "STADTFUEHRER" -> player.performCommand("stadt");
            case "AUFTRAEGE", "AUFTRAG" -> player.performCommand("auftraege");
            case "TITEL" -> player.performCommand("titel");
            case "WELTEN", "FARMWELT" -> new de.crafterteam.gameplay.gui.WorldsMenu(plugin, player).open();
            case "WARPS" -> new de.crafterteam.gameplay.gui.WarpsMenu(plugin, player).open();
            case "JOBS" -> player.performCommand("jobs");
            case "CRATES" -> player.performCommand("crates");
            case "AH" -> new AuctionMenu(plugin, player).open();
            case "BANK" -> player.performCommand("bank");
            case "STORY" -> player.performCommand("story");
            case "SKILLS" -> player.performCommand("skills");
            case "SCHMIEDE" -> player.performCommand("schmiede");
            case "EVENT", "EVENTSHOP" -> player.performCommand("eventshop");
            case "PETS" -> player.performCommand("pets");
            case "BOERSE" -> player.performCommand("boerse");
            case "CLANWAR" -> player.performCommand("clanwar");
            case "WAHL" -> player.performCommand("wahl");
            case "MOEBEL" -> player.performCommand("moebel");
            case "REISE", "KUTSCHE" -> player.performCommand("reise");
            case "BRETT" -> player.performCommand("brett");
            case "RENNEN" -> player.performCommand("rennen");
            case "PARKOUR" -> player.performCommand("parkour");
            case "SCHATZ" -> player.performCommand("schatz");
            case "ERFOLGE" -> player.performCommand("erfolge");
            case "CHALLENGES", "AUFGABEN" -> player.performCommand("challenges");
            case "SAMMELBUCH" -> player.performCommand("sammelbuch");
            default -> new MainMenu(plugin, player).open();
        }
    }
}
