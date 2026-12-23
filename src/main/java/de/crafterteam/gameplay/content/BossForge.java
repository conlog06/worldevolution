package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Monster;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.RecipeChoice;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 🔮 Boss-Siegel nur noch per Rezept: 4 Siegel-Fragmente (Ecken) + 4 Goldblöcke + 1 Diamantblock.
 * Fragmente gibt es selten von Monstern in den Farmwelten, aus Struktur-Truhen, Aether-Dungeons & Bossen.
 */
public final class BossForge implements Feature, Listener {

    private final GameplayPlugin plugin;

    public BossForge(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        var items = plugin.customItems();
        items.register("siegelfragment", () -> items.tag(ItemBuilder.of(Material.AMETHYST_SHARD)
                .name("<light_purple>🔹 Siegel-Fragment")
                .lore("<gray>Ein Splitter uralter Boss-Magie.", "", "<white>4× <gray>davon + 4 Goldblöcke + 1 Diamantblock",
                        "<gray>ergeben ein <light_purple>🔮 Boss-Siegel</light_purple> <dark_gray>(/rezepte)").glow(true).build(), "siegelfragment"));
    }

    @Override
    public void enable() {
        var items = plugin.customItems();
        Recipes.shaped(plugin, "Boss", "bosssiegel", items.create("bosssiegel"), new String[]{"FGF", "GDG", "FGF"},
                Map.of('F', new RecipeChoice.ExactChoice(items.create("siegelfragment")),
                        'G', new RecipeChoice.MaterialChoice(Material.GOLD_BLOCK),
                        'D', new RecipeChoice.MaterialChoice(Material.DIAMOND_BLOCK)),
                "Boss-Siegel → Rechtsklick auf einen Boss-Altar");
    }

    private boolean farm(World w) {
        return w != null && (w.equals(plugin.wildWorld()) || w.equals(plugin.wildNether()) || w.equals(plugin.wildEnd()) || w.equals(plugin.aetherWorld()));
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Monster) || e.getEntity().getKiller() == null || !farm(e.getEntity().getWorld())) return;
        if (plugin.boss() != null && plugin.boss().isBoss(e.getEntity())) return;
        if (e.getEntity().getEntitySpawnReason() == org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.SPAWNER) return; // keine Spawner-Farmen
        if (ThreadLocalRandom.current().nextDouble() < plugin.getConfig().getDouble("boss.fragment-mob-chance", 0.004))
            e.getDrops().add(plugin.customItems().create("siegelfragment"));
    }
}
