package de.crafterteam.gameplay.crates;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.util.WeightedList;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** 🎁 Crates & Keys – Keys sind PDC-markierte Items, Loot ist gewichtet. */
public final class CrateManager {

    private final GameplayPlugin plugin;

    public record Loot(String type, Material material, int amount, long min, long max, String customId) {}
    public record Crate(String id, String name, Material icon, WeightedList<Loot> loot) {}

    private final NamespacedKey keyTag;
    private final Map<String, Crate> crates = new LinkedHashMap<>();

    public CrateManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        this.keyTag = new NamespacedKey(plugin, "crate_key");
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("crates");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection c = sec.getConfigurationSection(id);
            if (c == null) continue;
            WeightedList<Loot> loot = new WeightedList<>();
            for (Map<?, ?> entry : c.getMapList("loot")) {
                String type = String.valueOf(entry.get("type"));
                int weight = entry.get("weight") == null ? 10 : ((Number) entry.get("weight")).intValue();
                if (type.equals("MONEY")) {
                    loot.add(new Loot("MONEY", null, 0,
                            ((Number) entry.get("min")).longValue(),
                            ((Number) entry.get("max")).longValue(), null), weight);
                } else if (type.equals("CUSTOM")) {
                    loot.add(new Loot("CUSTOM", null, 1, 0, 0,
                            String.valueOf(entry.get("id"))), weight);
                } else {
                    loot.add(new Loot("ITEM", Material.valueOf(String.valueOf(entry.get("material"))),
                            entry.get("amount") == null ? 1 : ((Number) entry.get("amount")).intValue(),
                            0, 0, null), weight);
                }
            }
            crates.put(id, new Crate(id, c.getString("name", id),
                    Material.valueOf(c.getString("icon", "CHEST")), loot));
        }
    }

    public Collection<Crate> all() { return crates.values(); }
    public Crate byId(String id) { return crates.get(id); }

    public ItemStack keyItem(Crate crate, int amount) {
        // eigenes Key-Modell im Ressourcenpaket (ohne Pack: normaler Haken)
        int model = switch (crate.id().toLowerCase()) {
            case "epic" -> 2002;
            case "mythic" -> 2003;
            default -> 2001;
        };
        ItemStack key = ItemBuilder.of(Material.TRIPWIRE_HOOK).model(model)
                .name(crate.name() + " <white>Key")
                .lore("<gray>Öffnet 1x " + crate.name(),
                      "<primary>▶ /crates zum Öffnen")
                .glow(true).amount(amount).build();
        var meta = key.getItemMeta();
        meta.getPersistentDataContainer().set(keyTag, PersistentDataType.STRING, crate.id());
        key.setItemMeta(meta);
        return key;
    }

    public void giveKey(Player player, Crate crate, int amount) {
        player.getInventory().addItem(keyItem(crate, amount)).values().forEach(rest ->
                player.getWorld().dropItemNaturally(player.getLocation(), rest));
        player.sendMessage(Text.prefixed("<success>Du hast <white>" + amount + "x</white> "
                + crate.name() + " <white>Key</white> erhalten!"));
    }

    public int countKeys(Player player, Crate crate) {
        int count = 0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (isKey(stack, crate)) count += stack.getAmount();
        }
        return count;
    }

    private boolean isKey(ItemStack stack, Crate crate) {
        if (stack == null || stack.getType() != Material.TRIPWIRE_HOOK || !stack.hasItemMeta()) return false;
        String id = stack.getItemMeta().getPersistentDataContainer()
                .get(keyTag, PersistentDataType.STRING);
        return crate.id().equals(id);
    }

    /** Verbraucht einen Key (true = Animation darf starten). */
    public boolean consumeKey(Player player, Crate crate) {
        for (ItemStack stack : player.getInventory().getContents()) {
            if (isKey(stack, crate)) {
                stack.setAmount(stack.getAmount() - 1);
                player.playSound(Sound.sound(Key.key("minecraft", "block.chest.open"),
                        Sound.Source.MASTER, 1f, 1f));
                return true;
            }
        }
        player.sendMessage(Text.prefixed("<error>Du hast keinen " + crate.name() + " <error>Key."));
        return false;
    }

    public Loot pick(Crate crate) {
        return crate.loot().pick();
    }

    /** Anzeige-Item für die Roulette-Animation. */
    public ItemStack display(Loot loot) {
        if (loot.type().equals("CUSTOM")) {
            ItemStack custom = plugin.customItems().create(loot.customId());
            if (custom != null) return custom;
        }
        if (loot.type().equals("MONEY")) {
            return ItemBuilder.of(Material.GOLD_INGOT)
                    .name("<gold><bold>" + String.format("%,d", loot.min()) + " – "
                            + String.format("%,d", loot.max()) + " ⛁</bold></gold>").build();
        }
        return new ItemStack(loot.material(), loot.amount());
    }

    /** Gewinn tatsächlich auszahlen. */
    public void apply(Player player, Crate crate, Loot loot) {
        if (loot.type().equals("CUSTOM")) {
            ItemStack custom = plugin.customItems().create(loot.customId());
            if (custom != null) {
                player.getInventory().addItem(custom).values().forEach(rest ->
                        player.getWorld().dropItemNaturally(player.getLocation(), rest));
                player.sendMessage(Text.prefixed("<success>" + crate.name()
                        + " <gray>» <gold>CustomItem!"));
                return;
            }
        }
        if (loot.type().equals("MONEY")) {
            long amount = ThreadLocalRandom.current().nextLong(loot.min(), loot.max() + 1);
            CrafterAPI.economy().ifPresent(eco -> {
                eco.deposit(player.getUniqueId(), amount);
                player.sendMessage(Text.prefixed("<success>" + crate.name()
                        + " <gray>» <white>+" + eco.format(amount)));
            });
        } else {
            player.getInventory().addItem(new ItemStack(loot.material(), loot.amount()))
                    .values().forEach(rest ->
                            player.getWorld().dropItemNaturally(player.getLocation(), rest));
            player.sendMessage(Text.prefixed("<success>" + crate.name() + " <gray>» <white>"
                    + loot.amount() + "x " + loot.material().name()));
        }
    }
}
