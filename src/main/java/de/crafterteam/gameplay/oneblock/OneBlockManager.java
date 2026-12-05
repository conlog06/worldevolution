package de.crafterteam.gameplay.oneblock;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import de.crafterteam.gameplay.util.WeightedList;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herzstück des Modus: Der OneBlock regeneriert sich, wechselt Phasen,
 * spawnt LuckyBlocks, Loot-Kisten und Mobs.
 */
public final class OneBlockManager {

    public record Phase(String name, int blocksRequired,
                        WeightedList<Material> materials, List<EntityType> mobs) {}

    private final GameplayPlugin plugin;
    private final List<Phase> phases = new ArrayList<>();
    private final WeightedList<Material> chestLoot = new WeightedList<>();

    private double luckyChance;
    private double chestChance;
    private double mobChance;
    private Material luckyMaterial;

    public OneBlockManager(GameplayPlugin plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        phases.clear();
        var cfg = plugin.getConfig();

        luckyChance = cfg.getDouble("oneblock.luckyblock-chance", 0.05);
        chestChance = cfg.getDouble("oneblock.chest-chance", 0.03);
        mobChance = cfg.getDouble("oneblock.mob-chance", 0.06);
        luckyMaterial = Material.valueOf(cfg.getString("oneblock.luckyblock-material", "SPONGE"));

        ConfigurationSection phaseSec = cfg.getConfigurationSection("oneblock.phases");
        if (phaseSec != null) {
            for (String key : phaseSec.getKeys(false)) {
                ConfigurationSection p = phaseSec.getConfigurationSection(key);
                if (p == null) continue;

                WeightedList<Material> materials = new WeightedList<>();
                ConfigurationSection matSec = p.getConfigurationSection("materials");
                if (matSec != null) {
                    for (String mat : matSec.getKeys(false)) {
                        materials.add(Material.valueOf(mat), matSec.getInt(mat));
                    }
                }
                List<EntityType> mobs = p.getStringList("mobs").stream()
                        .map(EntityType::valueOf).toList();

                phases.add(new Phase(p.getString("name", key), p.getInt("blocks", 100), materials, mobs));
            }
        }

        ConfigurationSection lootSec = cfg.getConfigurationSection("oneblock.chest-loot");
        if (lootSec != null) {
            for (String mat : lootSec.getKeys(false)) {
                chestLoot.add(Material.valueOf(mat), lootSec.getInt(mat));
            }
        }
    }

    public Material luckyMaterial() { return luckyMaterial; }

    public Phase phaseOf(Island island) {
        return phases.get(Math.min(island.phase(), phases.size() - 1));
    }

    public int phaseCount() { return phases.size(); }

    /** Vom Listener aufgerufen, NACHDEM der OneBlock gebrochen wurde. */
    public void onBlockBroken(Player player, Island island, Location center) {
        island.incrementBroken();

        Phase current = phaseOf(island);
        if (island.broken() >= current.blocksRequired() && island.phase() < phases.size() - 1) {
            island.advancePhase();
            Phase next = phaseOf(island);
            player.showTitle(Title.title(
                    Text.mm("<accent><bold>ᴘʜᴀꜱᴇ " + (island.phase() + 1) + "</bold></accent>"),
                    Text.mm(next.name())));
            player.playSound(Sound.sound(Key.key("minecraft", "ui.toast.challenge_complete"),
                    Sound.Source.MASTER, 1f, 1f));
            player.sendMessage(Text.prefixed("<gray>Neue Phase erreicht: " + next.name()
                    + " <dark_gray>– <gray>neue Blöcke, Erze & Mobs!"));
        }

        // Regeneration 2 Ticks später (nach den Drops)
        // Sofort ersetzen – der Break wurde gecancelt, es gibt keinen Luft-Frame
        regenerate(player, island, center);
    }

    private void regenerate(Player player, Island island, Location center) {
        Block block = center.getBlock();
        double roll = ThreadLocalRandom.current().nextDouble();
        Phase phase = phaseOf(island);

        if (roll < luckyChance) {
            block.setType(luckyMaterial);
            island.setLuckyPending(true);
            player.playSound(Sound.sound(Key.key("minecraft", "block.amethyst_block.chime"),
                    Sound.Source.MASTER, 1f, 0.7f));
        } else if (roll < luckyChance + chestChance) {
            block.setType(Material.CHEST);
            if (block.getState() instanceof Chest chest) {
                int items = ThreadLocalRandom.current().nextInt(3, 7);
                for (int i = 0; i < items; i++) {
                    int slot = ThreadLocalRandom.current().nextInt(27);
                    chest.getInventory().setItem(slot, new ItemStack(chestLoot.pick(),
                            ThreadLocalRandom.current().nextInt(1, 4)));
                }
            }
        } else {
            block.setType(phase.materials().pick());
        }

        // Zusatz-Mob der Phase
        if (!phase.mobs().isEmpty() && ThreadLocalRandom.current().nextDouble() < mobChance) {
            EntityType type = phase.mobs().get(ThreadLocalRandom.current().nextInt(phase.mobs().size()));
            center.getWorld().spawnEntity(center.clone().add(0.5, 1, 0.5), type);
        }
    }
}
