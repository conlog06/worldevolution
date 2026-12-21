package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🏠 Häuser ({@code /haus}): Wettbewerb „Schönstes Haus“ (1–5 Sterne, Wochensieger), Gästebuch, Türklingel, Besuchen.
 */
public final class Houses implements Feature {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<UUID, Long> bellCd = new ConcurrentHashMap<>();

    public Houses(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private static String week() {
        LocalDate d = LocalDate.now(ZONE);
        return d.get(IsoFields.WEEK_BASED_YEAR) + "w" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    private Rentals rentals() {
        return features.get(Rentals.class);
    }

    /** Haus, in dem der Spieler steht (vermietet, Typ HAUS) → ID oder -1 */
    private int houseAt(Player p) {
        Rentals r = rentals();
        if (r == null) return -1;
        int id = r.idAt(p.getLocation());
        return id >= 0 && r.ownerOf(id) != null && r.typeOf(id).equals("HAUS") ? id : -1;
    }

    @Override
    public void enable() {
        CrafterAPI.database().update("""
                create table if not exists we_guestbook (
                    id int not null auto_increment primary key,
                    house int not null,
                    author varchar(16) not null,
                    text varchar(140) not null,
                    created bigint not null,
                    index (house)
                ) engine=innodb default charset=utf8mb4""");
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::weekly, 20L * 60, 20L * 60 * 10);
    }

    /** Wochenwechsel: Sieger der letzten Woche küren */
    private void weekly() {
        var store = features.store();
        String now = week(), last = store.global("haus:week", "");
        if (now.equals(last)) return;
        store.setGlobal("haus:week", now);
        if (last.isBlank()) return;
        var ranking = ranking(last);
        if (ranking.isEmpty()) return;
        double[] top = ranking.getFirst();
        int id = (int) top[0];
        UUID owner = rentals() == null ? null : rentals().ownerOf(id);
        if (owner == null) return;
        long prize = plugin.getConfig().getLong("houses.contest-prize", 25000);
        CrafterAPI.economy().ifPresent(e -> e.deposit(owner, prize));
        store.addOffline(owner, "haus:siege", 1);
        String name = plugin.getServer().getOfflinePlayer(owner).getName();
        store.setGlobal("haus:last-winner", name + "|" + rentals().nameOf(id) + "|" + String.format(Locale.ROOT, "%.1f", top[1]));
        plugin.getServer().broadcast(Text.prefixed("<gold><bold>🏠 Schönstes Haus der Woche:</bold> <white>" + rentals().nameOf(id) + " <gray>von <white>" + name
                + " <gray>(" + String.format(Locale.GERMANY, "%.1f", top[1]) + " ★) <gold>+" + prize + " Coins"));
        Discord.post(features, "rekorde", "🏠 Schönstes Haus der Woche", rentals().nameOf(id) + " von " + name, 0x1ABC9C);
    }

    /** [haus-id, schnitt, stimmen] absteigend; mind. 3 Stimmen */
    private List<double[]> ranking(String week) {
        Map<Integer, long[]> sum = new java.util.HashMap<>();
        for (var e : features.store().globalsWithPrefix("hvote:" + week + ":").entrySet()) {
            String[] k = e.getKey().split(":");
            if (k.length < 4) continue;
            try {
                int id = Integer.parseInt(k[2]);
                long[] s = sum.computeIfAbsent(id, x -> new long[2]);
                s[0] += Long.parseLong(e.getValue());
                s[1]++;
            } catch (NumberFormatException ignored) { }
        }
        int min = plugin.getConfig().getInt("houses.min-votes", 3);
        List<double[]> l = new ArrayList<>();
        sum.forEach((id, s) -> { if (s[1] >= min) l.add(new double[]{id, s[0] / (double) s[1], s[1]}); });
        l.sort(Comparator.<double[]>comparingDouble(a -> a[1]).thenComparingDouble(a -> a[2]).reversed());
        return l;
    }

    private void vote(Player p, int stars) {
        int id = houseAt(p);
        if (id < 0) { p.sendMessage(Text.prefixed("<error>Stell dich in ein bewohntes Haus.")); return; }
        if (p.getUniqueId().equals(rentals().ownerOf(id))) { p.sendMessage(Text.prefixed("<error>Dein eigenes Haus kannst du nicht bewerten.")); return; }
        features.store().setGlobal("hvote:" + week() + ":" + id + ":" + p.getUniqueId(), Integer.toString(stars));
        p.sendMessage(Text.prefixed("<gold>" + "★".repeat(stars) + "<dark_gray>" + "★".repeat(5 - stars) + " <gray>für <white>" + rentals().nameOf(id)));
        Player owner = plugin.getServer().getPlayer(rentals().ownerOf(id));
        if (owner != null) owner.sendActionBar(Text.mm("<gold>Jemand hat dein Haus mit " + stars + " ★ bewertet!"));
    }

    private void ring(Player p) {
        int id = houseAt(p);
        Rentals r = rentals();
        if (id < 0) {
            // auch direkt vor der Tür: 3 Blöcke Umkreis prüfen
            for (int dx = -3; dx <= 3 && id < 0; dx += 3) for (int dz = -3; dz <= 3 && id < 0; dz += 3) {
                int x = r == null ? -1 : r.idAt(p.getLocation().add(dx, 0, dz));
                if (x >= 0 && r.ownerOf(x) != null && r.typeOf(x).equals("HAUS")) id = x;
            }
        }
        if (id < 0) { p.sendMessage(Text.prefixed("<error>Hier ist keine Haustür.")); return; }
        long now = System.currentTimeMillis();
        if (bellCd.getOrDefault(p.getUniqueId(), 0L) > now) return;
        bellCd.put(p.getUniqueId(), now + 15_000);
        p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.BLOCK_BELL_USE, 1f, 1.4f);
        Player owner = plugin.getServer().getPlayer(r.ownerOf(id));
        if (owner == null) { p.sendMessage(Text.prefixed("<gray>Niemand zu Hause. Hinterlass doch einen Gästebuch-Eintrag: <yellow>/haus gaestebuch")); return; }
        owner.playSound(owner.getLocation(), org.bukkit.Sound.BLOCK_BELL_USE, 1f, 1.4f);
        owner.sendMessage(Text.prefixed("<gold>🔔 " + p.getName() + " klingelt an deinem Haus " + r.nameOf(id) + "! <click:run_command:'/haus besuchen " + owner.getName()
                + "'><aqua>[Hinlaufen]</aqua></click>"));
        p.sendMessage(Text.prefixed("<gray>Du hast bei <white>" + owner.getName() + " <gray>geklingelt."));
    }

    private void visit(Player p, String name) {
        var off = plugin.getServer().getOfflinePlayerIfCached(name);
        Rentals r = rentals();
        if (off == null || r == null) { p.sendMessage(Text.prefixed("<error>Unbekannt.")); return; }
        int house = r.rented("HAUS").stream().filter(id -> off.getUniqueId().equals(r.ownerOf(id))).findFirst().orElse(-1);
        if (house < 0) { p.sendMessage(Text.prefixed("<error>" + name + " hat kein Haus.")); return; }
        Location c = r.center(house);
        if (c == null) return;
        c.setY(c.getWorld().getHighestBlockYAt(c) + 1);
        p.teleportAsync(c);
        p.sendMessage(Text.prefixed("<gray>Willkommen bei <white>" + name + "<gray>! <yellow>/haus bewerten · /haus gaestebuch"));
    }

    private final class RateMenu extends Menu {
        RateMenu(Player viewer) {
            super(viewer, "<gold><bold>★ Haus bewerten", 3);
        }

        @Override
        protected void build() {
            for (int s = 1; s <= 5; s++) {
                int stars = s;
                button(10 + s, ItemBuilder.of(Material.NETHER_STAR).amount(s).name("<gold>" + "★".repeat(s) + "<dark_gray>" + "★".repeat(5 - s)).build(), e -> {
                    viewer.closeInventory();
                    vote(viewer, stars);
                });
            }
            fill();
        }
    }

    private final class TopMenu extends Menu {
        TopMenu(Player viewer) {
            super(viewer, "<gold><bold>🏠 Schönstes Haus", 4);
        }

        @Override
        protected void build() {
            border();
            String[] last = features.store().global("haus:last-winner", "").split("\\|");
            item(4, ItemBuilder.of(Material.GOLDEN_HELMET).name("<gold><bold>Letzter Sieger")
                    .lore(last.length < 3 ? "<gray>Noch keiner" : "<white>" + last[1] + " <gray>von <white>" + last[0] + " <gray>(" + last[2] + " ★)").build());
            List<double[]> r = ranking(week());
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
            if (r.isEmpty()) item(13, ItemBuilder.of(Material.PAPER).name("<gray>Diese Woche noch keine Wertungen").lore("<gray>(ab 3 Stimmen pro Haus)").build());
            for (int i = 0; i < r.size() && i < slots.length; i++) {
                int id = (int) r.get(i)[0];
                UUID owner = rentals().ownerOf(id);
                String name = owner == null ? "?" : plugin.getServer().getOfflinePlayer(owner).getName();
                button(slots[i], ItemBuilder.of(Material.PLAYER_HEAD).skull(plugin.getServer().getOfflinePlayer(owner == null ? UUID.randomUUID() : owner))
                        .name("<gold>#" + (i + 1) + " <white>" + rentals().nameOf(id))
                        .lore("<gray>von <white>" + name, "<gold>" + String.format(Locale.GERMANY, "%.1f", r.get(i)[1]) + " ★ <gray>(" + (int) r.get(i)[2] + " Stimmen)",
                              "", "<primary>▶ Besuchen").build(), e -> visit(viewer, name));
            }
            closeButton(31);
            fill();
        }
    }

    private void guestbook(Player p) {
        int id = houseAt(p);
        if (id < 0) { p.sendMessage(Text.prefixed("<error>Stell dich in ein bewohntes Haus.")); return; }
        CrafterAPI.database().query("select author, text, created from we_guestbook where house = ? order by id desc limit 8", rs -> {
            List<String> l = new ArrayList<>();
            while (rs.next()) l.add("<white>" + rs.getString(1) + "<dark_gray>: <gray>" + rs.getString(2).replace("<", ""));
            return l;
        }, id).thenAccept(l -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            p.sendMessage(Text.mm("<gold><bold>📖 Gästebuch – " + rentals().nameOf(id)));
            if (l.isEmpty()) p.sendMessage(Text.mm("<gray>Noch keine Einträge."));
            l.forEach(x -> p.sendMessage(Text.mm(" " + x)));
            if (!p.getUniqueId().equals(rentals().ownerOf(id)))
                p.sendMessage(Text.mm("<click:run_command:'/haus eintragen'><green>[Eintrag schreiben]</green></click>"));
        }));
    }

    private void sign(Player p) {
        int id = houseAt(p);
        if (id < 0) return;
        if (features.store().global("gb:" + id + ":" + p.getUniqueId(), "").equals(LocalDate.now(ZONE).toString())) {
            p.sendMessage(Text.prefixed("<gray>Heute hast du hier schon unterschrieben."));
            return;
        }
        ChatPrompt.ask(p, "<yellow>Dein Gästebuch-Eintrag (max. 140 Zeichen)?", text -> {
            String t = text.length() > 140 ? text.substring(0, 140) : text;
            CrafterAPI.database().update("insert into we_guestbook (house, author, text, created) values (?, ?, ?, ?)", id, p.getName(), t, System.currentTimeMillis());
            features.store().setGlobal("gb:" + id + ":" + p.getUniqueId(), LocalDate.now(ZONE).toString());
            p.sendMessage(Text.prefixed("<success>Eingetragen!"));
            Player owner = plugin.getServer().getPlayer(rentals().ownerOf(id));
            if (owner != null) owner.sendMessage(Text.prefixed("<gold>📖 " + p.getName() + " hat in dein Gästebuch geschrieben: <white>" + t.replace("<", "")));
        });
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "haus", List.of("house", "zuhause"), "Haus: bewerten, Gästebuch, klingeln, besuchen", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "bewerten", "rate" -> new RateMenu(p).open();
                case "gaestebuch", "gästebuch", "gb" -> guestbook(p);
                case "eintragen" -> sign(p);
                case "klingeln", "klingel", "ring" -> ring(p);
                case "besuchen", "visit" -> { if (a.length > 1) visit(p, a[1]); else p.sendMessage(Text.prefixed("<gray>/haus besuchen <spieler>")); }
                case "top", "wettbewerb" -> new TopMenu(p).open();
                default -> {
                    p.sendMessage(Text.mm("<gold><bold>🏠 Haus</bold> <gray>– Wettbewerb „Schönstes Haus“ (Wochensieger bekommt " + plugin.getConfig().getLong("houses.contest-prize", 25000) + " Coins)"));
                    p.sendMessage(Text.mm("<yellow>/haus bewerten <gray>· <yellow>gaestebuch <gray>· <yellow>klingeln <gray>· <yellow>besuchen <spieler> <gray>· <yellow>top"));
                }
            }
        });
    }
}
