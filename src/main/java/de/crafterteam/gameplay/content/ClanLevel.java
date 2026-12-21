package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.network.NetworkClans;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/**
 * 🛡 Clan-Level & Clan-Aufgaben ({@code /clanlevel}).
 * Clan-XP = alle jemals verdienten Clan-Punkte. Perks: Lv3 Bankzinsen 1 %/Tag · Lv5 Banner über dem HQ · Lv7 +10 % Clan-Punkte · Lv10 Zinsen 2 %/Tag.
 * Jede Woche 3 Clan-Aufgaben, an denen alle Mitglieder gemeinsam arbeiten.
 */
public final class ClanLevel implements Feature, Listener {

    private static final long[] XP = {0, 500, 1500, 3500, 7000, 12000, 20000, 32000, 50000, 75000};
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    enum Task {
        ERZE("Baut %s Erze ab", Material.IRON_ORE, 3000), MONSTER("Besiegt %s Monster", Material.ZOMBIE_HEAD, 1500),
        FISCHE("Angelt %s Fische", Material.COD, 500), BAUEN("Platziert %s Blöcke", Material.BRICKS, 15000),
        HOLZ("Fällt %s Stämme", Material.OAK_LOG, 4000), ERNTE("Erntet %s Pflanzen", Material.WHEAT, 6000);

        final String text;
        final Material icon;
        final int goal;

        Task(String text, Material icon, int goal) { this.text = text; this.icon = icon; this.goal = goal; }
    }

    private final GameplayPlugin plugin;
    private final Features features;
    private final List<TextDisplay> banners = new ArrayList<>();

    public ClanLevel(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    public int level(String clanId) {
        long xp = features.store().globalLong("clanxp:" + clanId);
        int lvl = 1;
        while (lvl < XP.length && xp >= XP[lvl]) lvl++;
        return lvl;
    }

    private static String week() {
        LocalDate d = LocalDate.now(ZONE);
        return d.get(IsoFields.WEEK_BASED_YEAR) + "w" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    List<Task> tasks() {
        List<Task> l = new ArrayList<>(List.of(Task.values()));
        java.util.Collections.shuffle(l, new Random(week().hashCode() * 13L + 5));
        return l.subList(0, 3);
    }

    private Optional<NetworkClans.NetClan> clan(Player p) {
        ClanWars cw = features.get(ClanWars.class);
        return cw == null ? Optional.empty() : cw.cached(p.getUniqueId());
    }

    private void progress(Player p, Task t, int amount) {
        if (p.getGameMode() == GameMode.CREATIVE || !tasks().contains(t)) return;
        var c = clan(p).orElse(null);
        if (c == null) return;
        String key = "ctask:" + week() + ":" + c.id() + ":" + t.name();
        var store = features.store();
        if (store.globalLong(key + ":ok") > 0) return;
        long v = store.addGlobal(key, amount);
        if (v < t.goal) return;
        store.setGlobal(key + ":ok", "1");
        long reward = plugin.getConfig().getLong("clan-level.task-reward", 1500);
        long xp = plugin.getConfig().getLong("clan-level.task-xp", 750);
        store.addGlobal("clanxp:" + c.id(), xp);
        long bank = plugin.getConfig().getLong("clan-level.task-bank", 10000);
        CrafterAPI.database().update("insert into we_clan_bank (clan_id, balance) values (?, ?) on duplicate key update balance = balance + ?", c.id(), bank, bank);
        ClanWars cw = features.get(ClanWars.class);
        for (Player o : plugin.getServer().getOnlinePlayers()) {
            if (cw == null || !cw.cached(o.getUniqueId()).map(x -> x.id().equals(c.id())).orElse(false)) continue;
            CrafterAPI.economy().ifPresent(e -> e.deposit(o.getUniqueId(), reward));
            o.sendMessage(Text.prefixed("<gold>🛡 Clan-Aufgabe geschafft: <white>" + String.format(t.text, String.format(Locale.GERMANY, "%,d", t.goal))
                    + " <gold>+" + reward + " Coins · +" + xp + " Clan-XP · +" + bank + " Clanbank"));
            de.crafterteam.core.gui.Sfx.play(o, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        String n = e.getBlock().getType().name();
        if (n.endsWith("_ORE") || n.equals("ANCIENT_DEBRIS")) progress(e.getPlayer(), Task.ERZE, 1);
        else if (n.endsWith("_LOG") || n.endsWith("_STEM")) progress(e.getPlayer(), Task.HOLZ, 1);
        else if (e.getBlock().getBlockData() instanceof org.bukkit.block.data.Ageable a && a.getAge() == a.getMaximumAge()) progress(e.getPlayer(), Task.ERNTE, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        progress(e.getPlayer(), Task.BAUEN, 1);
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        if (e.getEntity().getKiller() != null && e.getEntity() instanceof org.bukkit.entity.Monster) progress(e.getEntity().getKiller(), Task.MONSTER, 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH) progress(e.getPlayer(), Task.FISCHE, 1);
    }

    @Override
    public void enable() {
        // Zinsen einmal am Tag
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            String today = LocalDate.now(ZONE).toString();
            var store = features.store();
            if (today.equals(store.global("clanlevel:interest", ""))) return;
            store.setGlobal("clanlevel:interest", today);
            for (String key : store.globalsWithPrefix("clanxp:").keySet()) {
                String id = key.substring("clanxp:".length());
                int lvl = level(id);
                if (lvl < 3) continue;
                double rate = lvl >= 10 ? 0.02 : 0.01;
                long cap = lvl >= 10 ? 20000 : 5000;
                CrafterAPI.database().update("update we_clan_bank set balance = balance + least(floor(balance * ?), ?) where clan_id = ?", rate, cap, id);
            }
        }, 20L * 90, 20L * 60 * 10);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::banners, 20L * 30, 20L * 60 * 5);
    }

    /** Lv5: schwebendes Clan-Banner über jedem Clan-HQ */
    private void banners() {
        banners.forEach(TextDisplay::remove);
        banners.clear();
        Rentals rentals = features.get(Rentals.class);
        Hub hub = features.get(Hub.class);
        if (rentals == null || hub == null || !hub.active()) return;
        World w = hub.world();
        for (var e : features.store().globalsWithPrefix("rent:clan:").entrySet()) {
            String clanId = e.getValue();
            if (clanId.isBlank() || level(clanId) < 5) continue;
            int id;
            try { id = Integer.parseInt(e.getKey().substring("rent:clan:".length())); } catch (NumberFormatException ex) { continue; }
            Location c = rentals.center(id);
            if (c == null || !c.getWorld().equals(w)) continue;
            String[] tn = features.store().global("cwn:" + clanId, "?|?").split("\\|", 2);
            Location at = c.clone();
            at.setY(w.getHighestBlockYAt(c) + 4);
            TextDisplay t = w.spawn(at, TextDisplay.class, d -> {
                d.text(Text.mm("<gold><bold>⚑ [" + tn[0] + "]</bold>\n<white>" + (tn.length > 1 ? tn[1] : "") + "\n<gray>Clan-HQ · Level " + level(clanId)));
                d.setBillboard(Display.Billboard.CENTER);
                d.setPersistent(false);
                d.setShadowed(true);
                d.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.Quaternionf(),
                        new org.joml.Vector3f(2.2f, 2.2f, 2.2f), new org.joml.Quaternionf()));
            });
            banners.add(t);
        }
    }

    public void disable() {
        banners.forEach(TextDisplay::remove);
    }

    private final class LevelMenu extends Menu {
        private final NetworkClans.NetClan clan;

        LevelMenu(Player viewer, NetworkClans.NetClan clan) {
            super(viewer, "<red><bold>🛡 Clan-Level", 5);
            this.clan = clan;
        }

        @Override
        protected void build() {
            border();
            int lvl = level(clan.id());
            long xp = features.store().globalLong("clanxp:" + clan.id());
            long next = lvl < XP.length ? XP[lvl] : xp;
            int fill = lvl >= XP.length ? 12 : (int) ((xp - XP[lvl - 1]) * 12 / Math.max(1, next - XP[lvl - 1]));
            item(4, ItemBuilder.of(Material.RED_BANNER).name("<gold><bold>[" + clan.tag() + "] " + clan.name() + " – Level " + lvl)
                    .lore("<gray>Clan-XP: <white>" + String.format(Locale.GERMANY, "%,d", xp) + (lvl < XP.length ? " / " + String.format(Locale.GERMANY, "%,d", next) : " <gold>MAX"),
                          "<green>" + "■".repeat(fill) + "<dark_gray>" + "■".repeat(12 - fill),
                          "<dark_gray>XP gibt's für Clan-Punkte (Wettbewerb, Clan-Krieg)", "<dark_gray>und Clan-Aufgaben.").build());
            String[][] perks = {{"3", "💰 Bankzinsen 1 %/Tag", "max. 5.000 Coins täglich", "GOLD_INGOT"},
                    {"5", "⚑ Banner über dem Clan-HQ", "schwebt über eurer /miete clan-Fläche", "WHITE_BANNER"},
                    {"7", "⚔ +10 % Clan-Punkte", "auf alle Punkte im Wettbewerb", "IRON_SWORD"},
                    {"10", "💎 Bankzinsen 2 %/Tag", "max. 20.000 Coins täglich", "DIAMOND"}};
            for (int i = 0; i < perks.length; i++) {
                int need = Integer.parseInt(perks[i][0]);
                boolean ok = lvl >= need;
                item(10 + i * 2 + (i >= 2 ? 1 : 0), ItemBuilder.of(ok ? Material.valueOf(perks[i][3]) : Material.GRAY_DYE).glow(ok)
                        .name((ok ? "<green>✔ " : "<gray>🔒 ") + perks[i][1]).lore("<gray>" + perks[i][2], "<dark_gray>ab Level " + need).build());
            }
            List<Task> ts = tasks();
            item(27, ItemBuilder.of(Material.CLOCK).name("<aqua><bold>Clan-Aufgaben dieser Woche").lore("<gray>Alle Mitglieder helfen zusammen.").build());
            for (int i = 0; i < ts.size(); i++) {
                Task t = ts.get(i);
                String key = "ctask:" + week() + ":" + clan.id() + ":" + t.name();
                long v = Math.min(t.goal, features.store().globalLong(key));
                boolean ok = features.store().globalLong(key + ":ok") > 0;
                int f = (int) (v * 10 / t.goal);
                item(29 + i * 2, ItemBuilder.of(ok ? Material.LIME_DYE : t.icon).glow(ok)
                        .name((ok ? "<green>✔ " : "<white>") + String.format(t.text, String.format(Locale.GERMANY, "%,d", t.goal)))
                        .lore("<gray>" + String.format(Locale.GERMANY, "%,d / %,d", v, t.goal), "<green>" + "■".repeat(f) + "<dark_gray>" + "■".repeat(10 - f),
                              "<gray>Belohnung: <gold>Coins für alle Online-Mitglieder,", "<gold>Clan-XP & Geld in die Clanbank").build());
            }
            closeButton(40);
            fill();
        }
    }

    public void open(Player p) {
        var c = clan(p).orElse(null);
        if (c == null) { p.sendMessage(Text.prefixed("<error>Du bist in keinem Clan.")); return; }
        new LevelMenu(p, c).open();
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "clanlevel", List.of("clanaufgaben", "clanxp"), "Clan-Level, Perks & Clan-Aufgaben", (p, a) -> open(p));
    }
}
