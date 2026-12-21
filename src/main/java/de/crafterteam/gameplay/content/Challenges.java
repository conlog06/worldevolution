package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerMoveEvent;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * 📋 Tägliche & wöchentliche Herausforderungen ({@code /challenges}): jeden Tag 3, jede Woche 3 – für alle gleich.
 * Alle 3 Tagesaufgaben geschafft = Serie +1 → Serien-Bonus (bis 7 Tage steigend).
 */
public final class Challenges implements Feature, Listener {

    enum Kind {
        BREAK("Baue %d Blöcke ab", Material.IRON_PICKAXE, 300, 3000), KILL("Besiege %d Monster", Material.IRON_SWORD, 40, 400),
        FISH("Angle %d Fische", Material.FISHING_ROD, 15, 120), PLACE("Platziere %d Blöcke", Material.BRICKS, 200, 2500),
        WALK("Laufe %d Blöcke", Material.LEATHER_BOOTS, 1500, 15000), HARVEST("Ernte %d reife Pflanzen", Material.WHEAT, 100, 1200),
        CRAFT("Stelle %d Items her", Material.CRAFTING_TABLE, 64, 640);

        final String text;
        final Material icon;
        final int daily, weekly;

        Kind(String text, Material icon, int daily, int weekly) {
            this.text = text;
            this.icon = icon;
            this.daily = daily;
            this.weekly = weekly;
        }
    }

    record Task(Kind kind, int target, long reward, String key) {}

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private final GameplayPlugin plugin;
    private final Features features;

    public Challenges(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    private static String week() {
        LocalDate d = today();
        return d.get(IsoFields.WEEK_BASED_YEAR) + "w" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    private List<Task> pick(long seed, boolean weekly, String prefix) {
        List<Kind> kinds = new ArrayList<>(List.of(Kind.values()));
        java.util.Collections.shuffle(kinds, new Random(seed));
        List<Task> out = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Kind k = kinds.get(i);
            int base = weekly ? k.weekly : k.daily;
            long reward = weekly ? plugin.getConfig().getLong("challenges.weekly-reward", 7500) : plugin.getConfig().getLong("challenges.daily-reward", 1000);
            out.add(new Task(k, base, reward, prefix + i));
        }
        return out;
    }

    List<Task> daily() {
        return pick(today().toEpochDay() * 31 + 7, false, "ch:d:" + today() + ":");
    }

    List<Task> weekly() {
        return pick(week().hashCode() * 17L + 3, true, "ch:w:" + week() + ":");
    }

    private void progress(Player p, Kind kind, int amount) {
        if (amount <= 0 || p.getGameMode() == GameMode.CREATIVE || !features.store().loaded(p.getUniqueId())) return;
        var store = features.store();
        for (List<Task> list : List.of(daily(), weekly())) {
            for (Task t : list) {
                if (t.kind() != kind || "1".equals(store.get(p.getUniqueId(), t.key() + ":ok", "0"))) continue;
                long v = store.add(p.getUniqueId(), t.key(), amount);
                if (v >= t.target()) complete(p, t, t.key().startsWith("ch:d:"));
            }
        }
    }

    private void complete(Player p, Task t, boolean isDaily) {
        var store = features.store();
        store.set(p.getUniqueId(), t.key() + ":ok", "1");
        store.add(p.getUniqueId(), "ch:done", 1);
        CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), t.reward()));
        de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
        p.sendMessage(Text.prefixed("<green>✔ " + (isDaily ? "Tagesaufgabe" : "Wochenaufgabe") + " geschafft: <white>"
                + String.format(t.kind().text, t.target()) + " <gold>+" + t.reward() + " Coins"));
        if (!isDaily) return;
        boolean all = daily().stream().allMatch(x -> "1".equals(store.get(p.getUniqueId(), x.key() + ":ok", "0")));
        if (!all) return;
        String yesterday = today().minusDays(1).toString();
        String last = store.get(p.getUniqueId(), "ch:lastday", "");
        long streak = last.equals(yesterday) ? store.getLong(p.getUniqueId(), "ch:streak") + 1 : 1;
        store.set(p.getUniqueId(), "ch:streak", Long.toString(streak));
        store.set(p.getUniqueId(), "ch:lastday", today().toString());
        if (streak > store.getLong(p.getUniqueId(), "ch:streak-best")) store.set(p.getUniqueId(), "ch:streak-best", Long.toString(streak));
        long bonus = Math.min(7, streak) * plugin.getConfig().getLong("challenges.streak-bonus", 500);
        CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), bonus));
        p.sendMessage(Text.prefixed("<gold>🔥 Alle Tagesaufgaben erledigt! Serie: <white>" + streak + " Tag(e) <gold>· Bonus +" + bonus + " Coins"));
    }

    /* ── Fortschritt ───────────────────────────── */

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        progress(e.getPlayer(), Kind.BREAK, 1);
        if (e.getBlock().getBlockData() instanceof Ageable a && a.getAge() == a.getMaximumAge()) progress(e.getPlayer(), Kind.HARVEST, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        progress(e.getPlayer(), Kind.PLACE, 1);
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        if (e.getEntity().getKiller() != null && e.getEntity() instanceof org.bukkit.entity.Monster) progress(e.getEntity().getKiller(), Kind.KILL, 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH) progress(e.getPlayer(), Kind.FISH, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && e.getCurrentItem() != null) progress(p, Kind.CRAFT, e.getCurrentItem().getAmount());
    }

    private final java.util.Map<java.util.UUID, Integer> walked = new java.util.concurrent.ConcurrentHashMap<>();

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getBlockX() == e.getTo().getBlockX() && e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;
        if (e.getPlayer().isFlying() || e.getPlayer().isInsideVehicle()) return;
        int n = walked.merge(e.getPlayer().getUniqueId(), 1, Integer::sum);
        if (n >= 25) {
            walked.put(e.getPlayer().getUniqueId(), 0);
            progress(e.getPlayer(), Kind.WALK, n);
        }
    }

    /* ── Menü ─────────────────────────────────── */

    private final class ChallengeMenu extends Menu {
        ChallengeMenu(Player viewer) {
            super(viewer, "<yellow><bold>📋 Herausforderungen", 5);
        }

        private org.bukkit.inventory.ItemStack icon(Task t, boolean weekly) {
            var store = features.store();
            long v = Math.min(t.target(), store.getLong(viewer.getUniqueId(), t.key()));
            boolean ok = "1".equals(store.get(viewer.getUniqueId(), t.key() + ":ok", "0"));
            int fill = (int) (v * 10 / Math.max(1, t.target()));
            return ItemBuilder.of(ok ? Material.LIME_DYE : t.kind().icon).glow(ok)
                    .name((ok ? "<green>✔ " : "<white>") + String.format(t.kind().text, t.target()))
                    .lore("<gray>Fortschritt: <white>" + String.format(Locale.GERMANY, "%,d / %,d", v, t.target()),
                          "<green>" + "■".repeat(fill) + "<dark_gray>" + "■".repeat(10 - fill),
                          "<gray>Belohnung: <gold>" + t.reward() + " Coins", weekly ? "<dark_gray>Wochenaufgabe" : "<dark_gray>Tagesaufgabe").build();
        }

        @Override
        protected void build() {
            border();
            var store = features.store();
            long streak = store.getLong(viewer.getUniqueId(), "ch:streak");
            String last = store.get(viewer.getUniqueId(), "ch:lastday", "");
            if (!last.equals(today().toString()) && !last.equals(today().minusDays(1).toString())) streak = 0;
            item(4, ItemBuilder.of(Material.BLAZE_POWDER).name("<gold><bold>🔥 Serie: " + streak + " Tag(e)")
                    .lore("<gray>Schaffe jeden Tag alle 3 Tagesaufgaben.", "<gray>Bonus steigt bis Tag 7.",
                          "<gray>Beste Serie: <white>" + store.getLong(viewer.getUniqueId(), "ch:streak-best")).build());
            item(10, ItemBuilder.of(Material.SUNFLOWER).name("<yellow><bold>Heute").lore("<gray>Neue Aufgaben um Mitternacht").build());
            List<Task> d = daily(), w = weekly();
            for (int i = 0; i < 3; i++) item(12 + i * 2, icon(d.get(i), false));
            item(28, ItemBuilder.of(Material.CLOCK).name("<aqua><bold>Diese Woche").lore("<gray>Neue Aufgaben am Montag").build());
            for (int i = 0; i < 3; i++) item(30 + i * 2, icon(w.get(i), true));
            closeButton(40);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "challenges", List.of("aufgaben", "herausforderungen"), "Tägliche & wöchentliche Herausforderungen",
                (p, a) -> new ChallengeMenu(p).open());
    }
}
