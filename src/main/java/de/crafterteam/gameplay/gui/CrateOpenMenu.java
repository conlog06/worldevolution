package de.crafterteam.gameplay.gui;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.crates.CrateManager;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;


/** 🎰 Crate-Roulette: Items rotieren, werden langsamer – Zeiger landet auf dem Gewinn. */
public final class CrateOpenMenu extends Menu {

    private final GameplayPlugin plugin;
    private final CrateManager.Crate crate;
    private final CrateManager.Loot result;
    private BukkitTask task;
    private boolean granted;

    public CrateOpenMenu(GameplayPlugin plugin, Player viewer, CrateManager.Crate crate) {
        super(viewer, "<accent><bold>🎰</bold></accent> <dark_gray>┃ " + crate.name(), 3);
        this.plugin = plugin;
        this.crate = crate;
        this.result = plugin.crates().pick(crate);
    }

    @Override
    protected void build() {
        border();
        item(4, ItemBuilder.of(Material.HOPPER).name("<accent>▼ ▼ ▼").build());
        item(13, plugin.crates().display(result));
        item(22, ItemBuilder.of(Material.HOPPER).name("<accent>▲ ▲ ▲").build());
        startAnimation();
    }

    private void startAnimation() {
        final int[] tick = {0};
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            tick[0]++;
            int step = tick[0];
            // Langsamer werden: erst jeden Tick, dann jeden 2., 3., 4.
            if (step < 20 || (step < 32 && step % 2 == 0)
                    || (step < 44 && step % 3 == 0) || (step < 56 && step % 4 == 0)) {
                inventory().setItem(13, plugin.crates().display(plugin.crates().pick(crate)));
                viewer.playSound(Sound.sound(Key.key("minecraft", "ui.button.click"),
                        Sound.Source.MASTER, 0.4f, 1f + step * 0.01f));
            }
            if (step >= 60) {
                task.cancel();
                inventory().setItem(13, plugin.crates().display(result));
                grant();
                viewer.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"),
                        Sound.Source.MASTER, 1f, 1.5f));
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    if (viewer.getOpenInventory().getTopInventory().equals(inventory())) {
                        viewer.closeInventory();
                    }
                }, 40L);
            }
        }, 2L, 1L);
    }

    private void grant() {
        if (granted) return;
        granted = true;
        plugin.crates().apply(viewer, crate, result);
    }

    @Override
    protected void onClose() {
        if (task != null && !task.isCancelled()) task.cancel();
        grant(); // Früh schließen = Gewinn trotzdem erhalten
    }
}
