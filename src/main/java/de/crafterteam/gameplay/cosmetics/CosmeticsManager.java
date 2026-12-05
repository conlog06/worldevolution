package de.crafterteam.gameplay.cosmetics;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** ✨ Cosmetics: Partikel-Trails + folgende Pets, Auswahl in MySQL. */
public final class CosmeticsManager {

    public record Trail(String id, String name, Material icon, Particle particle) {}
    public record PetDef(String id, String name, Material icon, EntityType type) {}

    private final GameplayPlugin plugin;
    private final NamespacedKey petTag;
    private final Map<String, Trail> trails = new LinkedHashMap<>();
    private final Map<String, PetDef> pets = new LinkedHashMap<>();
    private final Map<UUID, String> selectedTrail = new ConcurrentHashMap<>();
    private final Map<UUID, String> selectedPet = new ConcurrentHashMap<>();
    private final Map<UUID, Entity> spawnedPets = new ConcurrentHashMap<>();

    public CosmeticsManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        this.petTag = new NamespacedKey(plugin, "pet_owner");
        ConfigurationSection trailSec = plugin.getConfig().getConfigurationSection("cosmetics.trails");
        if (trailSec != null) {
            for (String id : trailSec.getKeys(false)) {
                ConfigurationSection t = trailSec.getConfigurationSection(id);
                if (t == null) continue;
                trails.put(id, new Trail(id, t.getString("name", id),
                        Material.valueOf(t.getString("icon", "BLAZE_POWDER")),
                        Particle.valueOf(t.getString("particle", "FLAME"))));
            }
        }
        ConfigurationSection petSec = plugin.getConfig().getConfigurationSection("cosmetics.pets");
        if (petSec != null) {
            for (String id : petSec.getKeys(false)) {
                ConfigurationSection t = petSec.getConfigurationSection(id);
                if (t == null) continue;
                pets.put(id, new PetDef(id, t.getString("name", id),
                        Material.valueOf(t.getString("icon", "BONE")),
                        EntityType.valueOf(t.getString("type", "CAT"))));
            }
        }
    }

    public Collection<Trail> trails() { return trails.values(); }
    public Collection<PetDef> pets() { return pets.values(); }
    public String trailOf(UUID uuid) { return selectedTrail.get(uuid); }
    public String petOf(UUID uuid) { return selectedPet.get(uuid); }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_cosmetics (
                    uuid CHAR(36) PRIMARY KEY,
                    trail VARCHAR(24) NULL,
                    pet VARCHAR(24) NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(Player player) {
        UUID uuid = player.getUniqueId();
        return CrafterAPI.database().query(
                "SELECT trail, pet FROM ct_cosmetics WHERE uuid = ?",
                rs -> rs.next() ? new String[]{rs.getString(1), rs.getString(2)} : new String[]{null, null},
                uuid.toString()
        ).thenAccept(sel -> {
            if (sel[0] != null && trails.containsKey(sel[0])) selectedTrail.put(uuid, sel[0]);
            if (sel[1] != null && pets.containsKey(sel[1])) {
                selectedPet.put(uuid, sel[1]);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) spawnPet(player, pets.get(sel[1]));
                });
            }
        });
    }

    public void unload(Player player) {
        UUID uuid = player.getUniqueId();
        selectedTrail.remove(uuid);
        selectedPet.remove(uuid);
        despawnPet(uuid);
    }

    public void selectTrail(Player player, Trail trail) {
        UUID uuid = player.getUniqueId();
        if (trail == null) selectedTrail.remove(uuid);
        else selectedTrail.put(uuid, trail.id());
        persist(uuid);
    }

    public void selectPet(Player player, PetDef pet) {
        UUID uuid = player.getUniqueId();
        despawnPet(uuid);
        if (pet == null) {
            selectedPet.remove(uuid);
        } else {
            selectedPet.put(uuid, pet.id());
            spawnPet(player, pet);
        }
        persist(uuid);
    }

    private void persist(UUID uuid) {
        CrafterAPI.database().update("""
                INSERT INTO ct_cosmetics (uuid, trail, pet) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE trail = VALUES(trail), pet = VALUES(pet)
                """, uuid.toString(), selectedTrail.get(uuid), selectedPet.get(uuid));
    }

    private void spawnPet(Player owner, PetDef def) {
        Entity entity = owner.getWorld().spawnEntity(owner.getLocation(), def.type());
        entity.setInvulnerable(true);
        entity.setSilent(true);
        entity.customName(de.crafterteam.core.text.Text.mm(def.name()
                + " <dark_gray>┃ <gray>" + owner.getName()));
        entity.setCustomNameVisible(true);
        entity.getPersistentDataContainer().set(petTag, PersistentDataType.STRING,
                owner.getUniqueId().toString());
        if (entity instanceof LivingEntity living) living.setCollidable(false);
        spawnedPets.put(owner.getUniqueId(), entity);
    }

    private void despawnPet(UUID uuid) {
        Entity pet = spawnedPets.remove(uuid);
        if (pet != null) pet.remove();
    }

    /** Trail-Partikel + Pet-Follow, alle 8 Ticks. */
    public void startTask() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                String trailId = selectedTrail.get(player.getUniqueId());
                if (trailId != null) {
                    Trail trail = trails.get(trailId);
                    player.getWorld().spawnParticle(trail.particle(),
                            player.getLocation().add(0, 0.3, 0), 3, 0.2, 0.1, 0.2, 0.01);
                }
                Entity pet = spawnedPets.get(player.getUniqueId());
                if (pet != null && (!pet.isValid()
                        || !pet.getWorld().equals(player.getWorld())
                        || pet.getLocation().distanceSquared(player.getLocation()) > 100)) {
                    pet.teleportAsync(player.getLocation());
                }
            }
        }, 8L, 8L);
    }
}
