package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.title.Title;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/**
 * 🌟 Prestige ({@code /prestige}): Hat der OneBlock die letzte Phase komplett geschafft, startet er wieder bei Phase 1 –
 * Gebäude, Kisten, Themen-Inseln & Geld bleiben. Dafür gibt es dauerhaft mehr Job-Geld und Platz für Minions.
 * Gilt pro Spieler über alle Profile. Store: {@code prestige}
 */
public final class Prestige implements Feature {

    private static Prestige instance;
    private final GameplayPlugin plugin;
    private final Features features;

    public Prestige(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        instance = this;
    }

    public static int level(UUID u) {
        return instance == null ? 0 : (int) instance.features.store().getLong(u, "prestige");
    }

    /** Faktor auf Job-Geld */
    public static double jobFactor(UUID u) {
        return instance == null ? 1 : 1 + level(u) * instance.plugin.getConfig().getDouble("prestige.job-bonus-percent", 5) / 100;
    }

    /** Zusätzliche Minions */
    public static int extraMinions(UUID u) {
        return instance == null ? 0 : level(u) * instance.plugin.getConfig().getInt("prestige.minions", 1);
    }

    private int max() { return plugin.getConfig().getInt("prestige.max", 10); }

    private long coins(int next) { return plugin.getConfig().getLong("prestige.coins", 50_000) * next; }

    /** Blöcke, die in der letzten Phase insgesamt nötig sind */
    private int need() {
        return plugin.getConfig().getInt("prestige.last-phase-blocks", 0);
    }

    private boolean ready(Island is) {
        if (is.phase() < plugin.oneBlock().phaseCount() - 1) return false;
        int req = Math.max(need(), plugin.oneBlock().phaseOf(is).blocksRequired());
        return is.broken() >= req;
    }

    private void run(Player p) {
        UUID u = p.getUniqueId();
        Island is = plugin.islands().byOwner(u).orElse(null);
        if (is == null || !is.owner().equals(u) || !features.store().loaded(u) || !ready(is) || level(u) >= max()) return;
        is.restartPhases();
        plugin.islands().save(is);
        int now = (int) features.store().add(u, "prestige", 1);
        long coins = coins(now);
        CrafterAPI.economy().ifPresent(e -> e.deposit(u, coins));
        p.showTitle(Title.title(Text.mm("<gradient:#ffd700:#ff8c00><bold>🌟 PRESTIGE " + now), Text.mm("<gray>Dein OneBlock beginnt von vorn")));
        de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.EVENT_FANFARE);
        plugin.getServer().broadcast(Text.prefixed("<gold>🌟 <white>" + p.getName() + "</white> <gray>erreicht Prestige</gray> <gold><bold>" + now + "</bold></gold>"));
    }

    private final class View extends Menu {
        private boolean confirm;

        View(Player p) { super(p, "<gold><bold>🌟 Prestige", 3); }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            int l = level(u);
            Island is = plugin.islands().byOwner(u).orElse(null);
            double pct = plugin.getConfig().getDouble("prestige.job-bonus-percent", 5);
            item(11, ItemBuilder.of(Material.NETHER_STAR).name("<gold>Dein Prestige:</gold> <white>" + l + " / " + max())
                    .lore("<gray>Job-Geld:</gray> <green>+" + Math.round(l * pct) + " %", "<gray>Zusätzliche Minions:</gray> <green>+" + extraMinions(u)).build());
            if (is == null || !is.owner().equals(u) || !is.skyUnlocked()) {
                item(13, ItemBuilder.of(Material.BARRIER).name("<red>Nur für Besitzer einer Skyblock-Insel").build());
            } else if (l >= max()) {
                item(13, ItemBuilder.of(Material.DRAGON_EGG).name("<gold>Höchstes Prestige erreicht").build());
            } else if (!ready(is)) {
                item(13, ItemBuilder.of(Material.GRAY_DYE).name("<yellow>Noch nicht bereit")
                        .lore("<gray>Schaffe die letzte OneBlock-Phase komplett.", "<gray>Phase:</gray> <white>" + (is.phase() + 1) + " / " + plugin.oneBlock().phaseCount(),
                                "<gray>Blöcke:</gray> <white>" + is.broken() + " / " + Math.max(need(), plugin.oneBlock().phaseOf(is).blocksRequired())).build());
            } else {
                button(13, ItemBuilder.of(confirm ? Material.LIME_CONCRETE : Material.BEACON).glow(true)
                        .name(confirm ? "<green><bold>Wirklich? Noch einmal klicken" : "<gold><bold>Prestige aufsteigen")
                        .lore("<gray>Dein OneBlock startet wieder bei Phase 1.", "<green>Gebäude, Kisten & Themen-Inseln bleiben.", "",
                                "<gray>Du bekommst:</gray> <gold>+" + String.format("%,d", coins(l + 1)) + " ⛁",
                                "<gray>Job-Geld:</gray> <green>+" + Math.round(pct) + " %").build(), e -> {
                    if (!confirm) { confirm = true; refresh(); return; }
                    viewer.closeInventory();
                    run(viewer);
                });
            }
            item(15, ItemBuilder.of(Material.BOOK).name("<yellow>So funktioniert es").lore("<gray>Letzte Phase schaffen, neu starten,", "<gray>dauerhafte Boni behalten.", "<gray>Gilt für alle deine Profile.").build());
            closeButton(22);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "prestige", List.of(), "OneBlock neu starten für dauerhafte Boni", (p, a) -> new View(p).open());
    }
}
