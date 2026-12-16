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

    private void spawnNpc(Location loc, String name, String action, String skin) {
        loc.getChunk().load();
        Entity npc;
        if (skin != null && !skin.isBlank()) {
            // Skin-NPC: Armorstand mit Spielerkopf (Skin lädt über den Namen)
            ArmorStand stand = loc.getWorld().spawn(loc, ArmorStand.class);
            stand.setArms(true);
            stand.setBasePlate(false);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(skin));
            head.setItemMeta(meta);
            stand.getEquipment().setHelmet(head);
            npc = stand;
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

    public void despawnAll() {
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
            default -> new MainMenu(plugin, player).open();
        }
    }
}
