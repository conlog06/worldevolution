package de.crafterteam.gameplay.fishing;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 🎣 Angelsystem mit 1000 einzigartigen Fischen:
 * 10 Arten × 10 Präfixe × 10 Suffixe, 5 Raritäten, Größen-Roll (beeinflusst den Wert),
 * Sammlung in MySQL (ct_fish), Verkauf per /fischverkauf, Collection-GUI /fische.
 */
public final class FishingManager implements Listener {

    public enum Rarity {
        COMMON("<white>", "Gewöhnlich", 25),
        RARE("<aqua>", "Selten", 80),
        EPIC("<light_purple>", "Episch", 250),
        LEGENDARY("<gold>", "Legendär", 900),
        MYTHIC("<gradient:#ff0055:#ffaa00>", "Mythisch", 4000);

        public final String color;
        public final String label;
        public final long baseValue;
        Rarity(String color, String label, long baseValue) {
            this.color = color; this.label = label; this.baseValue = baseValue;
        }
    }

    public record Fish(int id, String name, Rarity rarity, Material material, int minCm, int maxCm) {
        public long value(int cm) {
            double sizeFactor = 0.5 + (double) (cm - minCm) / Math.max(1, maxCm - minCm);
            return Math.round(rarity.baseValue * sizeFactor * (1 + (id % 7) * 0.08));
        }
    }

    private static final String[] SPECIES = {"Karpfen", "Barsch", "Hecht", "Lachs", "Wels",
            "Forelle", "Aal", "Zander", "Stör", "Kugelfisch"};
    private static final Material[] SPECIES_MAT = {Material.COD, Material.COD, Material.SALMON,
            Material.SALMON, Material.COD, Material.SALMON, Material.COD,
            Material.TROPICAL_FISH, Material.TROPICAL_FISH, Material.PUFFERFISH};
    private static final String[] PREFIX = {"", "Silber-", "Gold-", "Kristall-", "Schatten-",
            "Sturm-", "Frost-", "Glut-", "Geister-", "Ur-"};
    private static final String[] SUFFIX = {"", " der Tiefe", " des Nordens", " der Stille",
            " des Mondes", " der Strömung", " des Abgrunds", " der Dämmerung",
            " des Sturms", " der Legenden"};

    private final GameplayPlugin plugin;
    private final NamespacedKey idKey;
    private final NamespacedKey valueKey;
    private final List<Fish> fishes = new ArrayList<>(1000);
    private final Map<Rarity, List<Fish>> byRarity = new EnumMap<>(Rarity.class);
    private final Map<UUID, Set<Integer>> collection = new ConcurrentHashMap<>();

    public FishingManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        this.idKey = new NamespacedKey(plugin, "fish_id");
        this.valueKey = new NamespacedKey(plugin, "fish_value");
        for (Rarity rarity : Rarity.values()) byRarity.put(rarity, new ArrayList<>());
        // Deterministische Generierung aller 1000 Fische
        for (int species = 0; species < 10; species++) {
            for (int prefix = 0; prefix < 10; prefix++) {
                for (int suffix = 0; suffix < 10; suffix++) {
                    int id = species * 100 + prefix * 10 + suffix;
                    Rarity rarity = id % 250 == 249 ? Rarity.MYTHIC
                            : id % 50 == 17 ? Rarity.LEGENDARY
                            : id % 20 == 3 ? Rarity.EPIC
                            : id % 5 == 1 ? Rarity.RARE : Rarity.COMMON;
                    int minCm = 10 + species * 8 + prefix;
                    int maxCm = minCm + 30 + suffix * 5 + rarity.ordinal() * 20;
                    Fish fish = new Fish(id, PREFIX[prefix] + SPECIES[species] + SUFFIX[suffix],
                            rarity, SPECIES_MAT[species], minCm, maxCm);
                    fishes.add(fish);
                    byRarity.get(rarity).add(fish);
                }
            }
        }
    }

    public List<Fish> all() { return fishes; }
    public Set<Integer> collectionOf(UUID uuid) { return collection.getOrDefault(uuid, Set.of()); }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_fish (
                    uuid CHAR(36) NOT NULL,
                    fish_id INT NOT NULL,
                    PRIMARY KEY (uuid, fish_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> load(UUID uuid) {
        return CrafterAPI.database().query(
                "SELECT fish_id FROM ct_fish WHERE uuid = ?", rs -> {
                    Set<Integer> set = ConcurrentHashMap.newKeySet();
                    while (rs.next()) set.add(rs.getInt(1));
                    return set;
                }, uuid.toString()).thenAccept(set -> collection.put(uuid, set));
    }

    public void unload(UUID uuid) { collection.remove(uuid); }

    /* ── Fang ─────────────────────────────────────── */

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(event.getCaught() instanceof Item caught)) return;
        Player player = event.getPlayer();
        var rng = ThreadLocalRandom.current();

        // Rarität nach Config-Gewichten würfeln
        Map<String, Object> weights = plugin.getConfig()
                .getConfigurationSection("fishing.weights").getValues(false);
        int total = weights.values().stream().mapToInt(v -> ((Number) v).intValue()).sum();
        int roll = rng.nextInt(total);
        Rarity rarity = Rarity.COMMON;
        for (Rarity candidate : Rarity.values()) {
            roll -= ((Number) weights.getOrDefault(candidate.name(), 0)).intValue();
            if (roll < 0) { rarity = candidate; break; }
        }
        List<Fish> pool = byRarity.get(rarity);
        Fish fish = pool.get(rng.nextInt(pool.size()));
        int cm = rng.nextInt(fish.minCm(), fish.maxCm() + 1);
        long value = fish.value(cm);

        caught.setItemStack(buildFishItem(fish, cm, value));

        // 🎵 Sound & Partikel je nach Rarität
        float pitch = 0.8f + fish.rarity().ordinal() * 0.15f;
        player.playSound(net.kyori.adventure.sound.Sound.sound(
                net.kyori.adventure.key.Key.key("minecraft", "entity.experience_orb.pickup"),
                net.kyori.adventure.sound.Sound.Source.MASTER, 0.8f, pitch));
        player.getWorld().spawnParticle(org.bukkit.Particle.SPLASH,
                caught.getLocation(), 20, 0.3, 0.3, 0.3, 0.1);
        if (fish.rarity().ordinal() >= Rarity.EPIC.ordinal()) {
            player.getWorld().spawnParticle(org.bukkit.Particle.END_ROD,
                    caught.getLocation(), 15, 0.3, 0.5, 0.3, 0.05);
            player.playSound(net.kyori.adventure.sound.Sound.sound(
                    net.kyori.adventure.key.Key.key("minecraft", "entity.player.levelup"),
                    net.kyori.adventure.sound.Sound.Source.MASTER, 0.7f, 1.3f));
        }

        // Sammlung (erster Fang = Broadcast bei Legendary+)
        Set<Integer> mine = collection.computeIfAbsent(player.getUniqueId(),
                u -> ConcurrentHashMap.newKeySet());
        if (mine.add(fish.id())) {
            CrafterAPI.database().update(
                    "INSERT IGNORE INTO ct_fish (uuid, fish_id) VALUES (?, ?)",
                    player.getUniqueId().toString(), fish.id());
            player.sendMessage(Text.prefixed("<success>🎣 NEU in deiner Sammlung: "
                    + rarity.color + fish.name() + " <dark_gray>(" + mine.size() + "/1000)"));
            if (rarity.ordinal() >= Rarity.LEGENDARY.ordinal()) {
                plugin.getServer().broadcast(Text.prefixed("<gold>🎣 <primary>" + player.getName()
                        + "</primary> <gray>hat " + rarity.color + fish.name()
                        + " <gray>gefangen! <dark_gray>(" + rarity.label + ", " + cm + "cm)"));
            }
            player.showTitle(net.kyori.adventure.title.Title.title(
                    Text.mm(rarity.color + "<bold>" + fish.name() + "</bold>"),
                    Text.mm("<gray>NEU! <dark_gray>┃ <white>" + cm + " cm <dark_gray>┃ "
                            + rarity.color + rarity.label),
                    net.kyori.adventure.title.Title.Times.times(
                            java.time.Duration.ofMillis(200), java.time.Duration.ofMillis(1800),
                            java.time.Duration.ofMillis(400))));
        } else {
            // Bekannte Fische landen dezent in der Actionbar statt im Chat
            player.sendActionBar(Text.mm("🎣 " + rarity.color + fish.name()
                    + " <dark_gray>┃ <gray>" + cm + "cm <dark_gray>┃ <white>"
                    + String.format("%,d", value) + " ⛁"));
        }
        plugin.battlepass().addXp(player, plugin.getConfig().getInt("fishing.bp-xp", 5));
    }

    private ItemStack buildFishItem(Fish fish, int cm, long value) {
        ItemStack item = ItemBuilder.of(fish.material())
                .name(fish.rarity().color + "<bold>" + fish.name() + "</bold>")
                .lore("<primary>✦ <gray>Nr. <dark_gray>» <white>#" + String.format("%03d", fish.id()),
                      "<primary>✦ <gray>Rarität <dark_gray>» " + fish.rarity().color + fish.rarity().label,
                      "<primary>✦ <gray>Größe <dark_gray>» <white>" + cm + " cm",
                      "<primary>✦ <gray>Wert <dark_gray>» <white>" + String.format("%,d", value) + " ⛁",
                      "", "<gray>Verkaufen <dark_gray>» <primary>/fischverkauf")
                .glow(fish.rarity().ordinal() >= Rarity.EPIC.ordinal()).build();
        var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.INTEGER, fish.id());
        meta.getPersistentDataContainer().set(valueKey, PersistentDataType.LONG, value);
        item.setItemMeta(meta);
        return item;
    }

    /** Verkauft alle Custom-Fische im Inventar. */
    public void sellAll(Player player) {
        long total = 0;
        int count = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack == null || !stack.hasItemMeta()) continue;
            Long value = stack.getItemMeta().getPersistentDataContainer()
                    .get(valueKey, PersistentDataType.LONG);
            if (value == null) continue;
            total += value * stack.getAmount();
            count += stack.getAmount();
            player.getInventory().remove(stack);
        }
        if (count == 0) {
            player.sendMessage(Text.prefixed("<error>Keine Fische im Inventar."));
            return;
        }
        long finalTotal = total;
        int finalCount = count;
        CrafterAPI.economy().ifPresent(eco -> {
            eco.deposit(player.getUniqueId(), finalTotal);
            player.sendMessage(Text.prefixed("<success>🎣 <white>" + finalCount
                    + "</white> Fische verkauft für <white>"
                    + String.format("%,d", finalTotal) + " ⛁"));
        });
    }
}
