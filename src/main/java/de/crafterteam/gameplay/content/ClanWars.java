package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.network.NetworkClans;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ⚔ Clan-Wettbewerb (wöchentlich, Netzwerk-Clans aus dem BungeeSystem):
 * Mitglieder sammeln Punkte (Bosse, Dungeons, Skill-Level, Event-Geschenke);
 * Montags werden die Top 3 in die Clanbank ausgezahlt.
 */
public final class ClanWars implements Feature {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final long[] PRIZES = {250_000, 120_000, 60_000};

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<UUID, Optional<NetworkClans.NetClan>> clans = new ConcurrentHashMap<>();

    public ClanWars(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    static String week(LocalDate d) {
        return d.get(IsoFields.WEEK_BASED_YEAR) + "w" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    private String currentWeek() {
        return week(LocalDate.now(ZONE));
    }

    @Override
    public void onLoaded(Player player) {
        NetworkClans nc = plugin.netClans();
        if (nc == null) return;
        nc.clanOf(player.getUniqueId()).thenAccept(opt -> clans.put(player.getUniqueId(), opt));
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::payoutIfNeeded, 20L * 30, 20L * 600);
        plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> clans.keySet().removeIf(u -> plugin.getServer().getPlayer(u) == null), 20L * 300, 20L * 300);
    }

    /** Clan des Spielers aus dem Cache (beim Join geladen) */
    public Optional<NetworkClans.NetClan> cached(UUID u) {
        return clans.getOrDefault(u, Optional.empty());
    }

    /** Cache neu laden (nach Clan-Änderungen) */
    public void reload(Player player) {
        NetworkClans nc = plugin.netClans();
        if (nc != null) nc.clanOf(player.getUniqueId()).thenAccept(opt -> clans.put(player.getUniqueId(), opt));
    }

    public void addPoints(Player p, long points, String reason) {
        Optional<NetworkClans.NetClan> clan = clans.getOrDefault(p.getUniqueId(), Optional.empty());
        if (clan.isEmpty()) return;
        var c = clan.get();
        var store = features.store();
        store.setGlobal("cwn:" + c.id(), c.tag() + "|" + c.name());
        ClanLevel cl = features.get(ClanLevel.class);
        if (cl != null && cl.level(c.id()) >= 7) points = Math.round(points * 1.1);
        store.addGlobal("clanxp:" + c.id(), points);
        long total = store.addGlobal("cw:" + currentWeek() + ":" + c.id(), points);
        Story story = features.get(Story.class);
        if (story != null) story.bump(p, "story:clanpoints", points);
        p.sendActionBar(Text.mm("<gold>⚔ +" + points + " Clan-Punkte <gray>(" + reason + ") <dark_gray>» <white>" + total));
    }

    private record Entry(String clanId, String tag, String name, long points) {}

    private List<Entry> ranking(String week) {
        var store = features.store();
        String prefix = "cw:" + week + ":";
        List<Entry> list = new ArrayList<>();
        store.globalsWithPrefix(prefix).forEach((k, v) -> {
            String id = k.substring(prefix.length());
            String[] n = store.global("cwn:" + id, "?|?").split("\\|", 2);
            long pts;
            try { pts = Long.parseLong(v); } catch (NumberFormatException e) { pts = 0; }
            list.add(new Entry(id, n[0], n.length > 1 ? n[1] : n[0], pts));
        });
        list.sort(Comparator.comparingLong(Entry::points).reversed());
        return list;
    }

    private void payoutIfNeeded() {
        var store = features.store();
        String last = week(LocalDate.now(ZONE).minusWeeks(1));
        if (store.global("cw:paid:" + last, "0").equals("1")) return;
        List<Entry> top = ranking(last);
        store.setGlobal("cw:paid:" + last, "1");
        if (top.isEmpty()) return;
        StringBuilder msg = new StringBuilder("<gold><bold>⚔ Clan-Wettbewerb – Sieger der Woche</bold></gold>");
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            Entry e = top.get(i);
            long prize = PRIZES[i];
            CrafterAPI.database().update("insert into we_clan_bank (clan_id, balance) values (?, ?) "
                    + "on duplicate key update balance = balance + ?", e.clanId(), prize, prize);
            msg.append("\n<gray>").append(i + 1).append(". <white>[").append(e.tag()).append("] ").append(e.name())
                    .append(" <dark_gray>» <gold>").append(e.points()).append(" Pkt. <gray>(+").append(prize).append(" Clanbank)");
        }
        store.setGlobal("cw:winner", top.get(0).tag() + "|" + top.get(0).name());
        plugin.getServer().broadcast(Text.mm(msg.toString()));
    }

    private final class WarMenu extends Menu {
        WarMenu(Player viewer) {
            super(viewer, "<gold><bold>⚔ Clan-Wettbewerb</bold></gold>", 4);
        }

        @Override
        protected void build() {
            border();
            List<Entry> top = ranking(currentWeek());
            Material[] icons = {Material.GOLD_BLOCK, Material.IRON_BLOCK, Material.COPPER_BLOCK};
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};
            for (int i = 0; i < Math.min(slots.length, top.size()); i++) {
                Entry e = top.get(i);
                item(slots[i], ItemBuilder.of(i < 3 ? icons[i] : Material.WHITE_BANNER).amount(i + 1)
                        .name("<white>#" + (i + 1) + " <gold>[" + e.tag() + "] <white>" + e.name())
                        .lore("<gray>Punkte <dark_gray>» <gold>" + e.points(),
                              i < 3 ? "<gray>Preis <dark_gray>» <green>" + PRIZES[i] + " Coins in die Clanbank" : "").build());
            }
            String[] w = features.store().global("cw:winner", "-|noch keiner").split("\\|", 2);
            item(4, ItemBuilder.of(Material.NETHER_STAR).name("<gold>Woche " + currentWeek())
                    .lore("<gray>Punkte gibt es für:", "<white>• Bosse <gray>(100)", "<white>• Dungeons <gray>(150–600)",
                          "<white>• Skill-Level <gray>(5×Level)", "<white>• Event-Geschenke <gray>(5)", "",
                          "<gray>Letzter Sieger <dark_gray>» <gold>[" + w[0] + "] " + (w.length > 1 ? w[1] : ""),
                          "<gray>Auszahlung jeden Montag").build());
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "clanwar", List.of("clanwettbewerb", "cw"), "Wöchentlicher Clan-Wettbewerb", (p, a) -> {
            if (plugin.netClans() == null) {
                p.sendMessage(Text.prefixed("<gray>Clan-Wettbewerbe gibt es nur im Netzwerk-Modus."));
                return;
            }
            new WarMenu(p).open();
        });
    }

    /** Für Web-API: aktuelle Rangliste als [tag, name, punkte]. */
    public List<String[]> top() {
        return ranking(currentWeek()).stream().limit(10).map(e -> new String[]{e.tag(), e.name(), String.valueOf(e.points())}).toList();
    }
}
