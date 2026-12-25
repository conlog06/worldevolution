package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 📖 Bestiarium ({@code /bestiarium}): zählt besiegte Monster pro Art. Fünf Stufen je Art –
 * jede bringt Geld und dauerhaft +2 % Schaden gegen diese Art. Spawner-Monster zählen nicht.
 */
public final class Bestiary implements Feature, Listener {

    static final long[] GOALS = {10, 50, 250, 1000, 5000};
    private static final long[] COINS = {100, 400, 1500, 5000, 20_000};
    private static final List<EntityType> TYPES = new ArrayList<>();

    static {
        for (EntityType t : EntityType.values()) {
            if (t.getEntityClass() == null || !Enemy.class.isAssignableFrom(t.getEntityClass()) || egg(t) == null) continue;
            TYPES.add(t);
        }
    }

    private final GameplayPlugin plugin;
    private final Features features;

    public Bestiary(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private static Material egg(EntityType t) {
        return Material.matchMaterial(t.name() + "_SPAWN_EGG");
    }

    private static String key(EntityType t) { return "best:" + t.name().toLowerCase(java.util.Locale.ROOT); }

    private int level(UUID u, EntityType t) {
        long n = features.store().getLong(u, key(t));
        int l = 0;
        while (l < GOALS.length && n >= GOALS[l]) l++;
        return l;
    }

    public int total(UUID u) {
        int s = 0;
        for (EntityType t : TYPES) s += level(u, t);
        return s;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        EntityType t = e.getEntityType();
        if (p == null || !TYPES.contains(t) || Afk.is(p) || !features.store().loaded(p.getUniqueId())) return;
        CreatureSpawnEvent.SpawnReason r = e.getEntity().getEntitySpawnReason();
        if (e.getEntity().getPersistentDataContainer().has(new org.bukkit.NamespacedKey(plugin, "mob_count")) || r == CreatureSpawnEvent.SpawnReason.SPAWNER || r == CreatureSpawnEvent.SpawnReason.SPAWNER_EGG || r == CreatureSpawnEvent.SpawnReason.SLIME_SPLIT) return;
        UUID u = p.getUniqueId();
        int before = level(u, t);
        features.store().add(u, key(t), 1);
        int after = level(u, t);
        if (after <= before) return;
        long coins = COINS[after - 1];
        Talismans.give(p, after);
        CrafterAPI.economy().ifPresent(ec -> ec.deposit(u, coins));
        p.sendMessage(Text.prefixed("<gold>📖 Bestiarium:</gold> <white><lang:" + t.translationKey() + "></white> <yellow>Stufe " + after + "</yellow> <gold>+" + coins
                + " ⛁</gold> <gray>·</gray> <red>+" + after * 2 + " %</red> <gray>Schaden gegen diese Art</gray>"));
        de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Enemy)) return;
        Player p = e.getDamager() instanceof Player x ? x : e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player y ? y : null;
        if (p == null) return;
        int l = level(p.getUniqueId(), e.getEntityType());
        if (l > 0) e.setDamage(e.getDamage() * (1 + 0.02 * l));
    }

    private final class View extends Menu {
        private int page;

        View(Player p) { super(p, "<gold><bold>📖 Bestiarium", 6); }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            int per = 28, pages = Math.max(1, (TYPES.size() + per - 1) / per);
            page = Math.floorMod(page, pages);
            int slot = 10;
            for (int i = page * per; i < Math.min(TYPES.size(), (page + 1) * per); i++) {
                if (slot % 9 == 8) slot += 2;
                EntityType t = TYPES.get(i);
                long n = features.store().getLong(u, key(t));
                int l = level(u, t);
                item(slot++, ItemBuilder.of(n == 0 ? Material.GRAY_DYE : egg(t)).glow(l == GOALS.length)
                        .name((l == GOALS.length ? "<gold>" : n == 0 ? "<dark_gray>" : "<white>") + (n == 0 ? "???" : "<lang:" + t.translationKey() + ">"))
                        .lore("<gray>Besiegt:</gray> <white>" + n + (l < GOALS.length ? " / " + GOALS[l] : ""), "<gray>Stufe:</gray> <yellow>" + "★".repeat(l) + "<dark_gray>" + "☆".repeat(GOALS.length - l),
                                l == 0 ? "" : "<red>+" + l * 2 + " %</red> <gray>Schaden gegen diese Art</gray>",
                                l == GOALS.length ? "<gold>Vollständig!" : "<gray>Nächste Stufe:</gray> <gold>+" + COINS[l] + " ⛁").build());
            }
            item(4, ItemBuilder.of(Material.WRITTEN_BOOK).name("<gold>Gesamtstufe:</gold> <white>" + total(u) + " / " + TYPES.size() * GOALS.length)
                    .lore("<gray>Monster aus Spawnern zählen nicht.").build());
            if (pages > 1) {
                button(45, ItemBuilder.of(Material.ARROW).name("<yellow>◀ Zurück").build(), e -> { page--; refresh(); });
                button(53, ItemBuilder.of(Material.ARROW).name("<yellow>Weiter ▶").build(), e -> { page++; refresh(); });
            }
            closeButton(49);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "bestiarium", List.of("bestiary", "monsterbuch"), "Bestiarium: besiegte Monster & Schadensboni", (p, a) -> new View(p).open());
    }
}
