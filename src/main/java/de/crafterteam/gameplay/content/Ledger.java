package de.crafterteam.gameplay.content;

import de.crafterteam.bank.manager.WalletManager;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 📒 Handels-Log & Wirtschafts-Übersicht (nur Team).
 * <ul>
 *   <li>{@code /welog [spieler] [seite]} – Trades, Auktionen, Grundstücke und große Geldbewegungen</li>
 *   <li>{@code /wewirtschaft} – wie viel Geld kommt woher rein und wohin geht es raus?</li>
 * </ul>
 * Die Quelle einer Buchung wird automatisch aus dem aufrufenden Feature bestimmt – neue Features zählen ohne Zutun mit.
 */
public final class Ledger implements Feature {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final StackWalker WALKER = StackWalker.getInstance();
    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("JobManager", "Jobs"), Map.entry("ShopMenu", "Server-Shop"), Map.entry("AuctionManager", "Auktionshaus"),
            Map.entry("PlayerShops", "Spieler-Shops"), Map.entry("PlotMarket", "Grundstücks-Markt"), Map.entry("PlotManager", "Grundstücke"),
            Map.entry("CityCommand", "Grundstücke"), Map.entry("CityMenu", "Grundstücke"), Map.entry("Rentals", "Mieten"),
            Map.entry("BossManager", "Bosse"), Map.entry("Crypt", "Gruft"), Map.entry("Votes", "Votes"), Map.entry("Lottery", "Lotterie"),
            Map.entry("Loans", "Kredite"), Map.entry("Minions", "Minions"), Map.entry("StockMarket", "Börse"), Map.entry("Bounty", "Kopfgeld"),
            Map.entry("Orders", "Stadt-Aufträge"), Map.entry("Challenges", "Herausforderungen"), Map.entry("QuestManager", "Quests"),
            Map.entry("QuestsMenu", "Quests"), Map.entry("DailyRewards", "Tägliche Belohnung"), Map.entry("CrateManager", "Kisten"),
            Map.entry("AchievementManager", "Achievements"), Map.entry("Trophies", "Erfolge"), Map.entry("Arena", "Kolosseum"),
            Map.entry("Prestige", "Prestige"), Map.entry("Museum", "Museum"), Map.entry("Bestiary", "Bestiarium"), Map.entry("Tutorial", "Tutorial"),
            Map.entry("Enchants", "Verzauberungen"), Map.entry("Talismans", "Talismane"), Map.entry("Spawners", "Spawner"), Map.entry("Backpack", "Rucksack"),
            Map.entry("Codes", "Gutschein-Codes"), Map.entry("BuildContest", "Bauwettbewerb"), Map.entry("VaultEconomy", "Andere Plugins (Vault)"),
            Map.entry("EcoCommands", "Admin-Befehle"), Map.entry("LuckyBlockManager", "LuckyBlocks"), Map.entry("Story", "Story"));

    private static Ledger instance;
    private final GameplayPlugin plugin;
    /** tag|quelle → {rein, raus, anzahl}, wird minütlich in die Datenbank addiert */
    private final Map<String, long[]> pending = new ConcurrentHashMap<>();
    private volatile long threshold;

    public Ledger(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        instance = this;
    }

    @Override
    public void enable() {
        threshold = plugin.getConfig().getLong("ledger.big-amount", 10_000);
        var db = CrafterAPI.database();
        db.update("""
                create table if not exists we_log (
                    id bigint auto_increment primary key,
                    at bigint not null,
                    kind varchar(16) not null,
                    uuid char(36) not null,
                    other char(36) null,
                    amount bigint not null,
                    info varchar(500) not null,
                    index i_uuid (uuid, id),
                    index i_other (other, id),
                    index i_at (at)
                ) engine=InnoDB default charset=utf8mb4
                """).thenCompose(i -> db.update("""
                create table if not exists we_money_daily (
                    day char(10) not null,
                    source varchar(48) not null,
                    paid_in bigint not null,
                    paid_out bigint not null,
                    n bigint not null,
                    primary key (day, source)
                ) engine=InnoDB default charset=utf8mb4
                """)).thenCompose(i -> db.update("delete from we_log where at < ?",
                        System.currentTimeMillis() - plugin.getConfig().getLong("ledger.keep-days", 60) * 86_400_000L))
                .thenRun(() -> plugin.getLogger().info("Handels-Log bereit ✔"))
                .exceptionally(ex -> { plugin.getLogger().warning("Handels-Log: " + ex); return null; });
        WalletManager.listener(this::money);
        plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, this::flush, 20L * 60, 20L * 60);
    }

    @Override
    public void disable() {
        WalletManager.listener(null);
        flush();
    }

    /** Erste Klasse außerhalb von Geldbeutel & Kern = Quelle der Buchung */
    private static String source() {
        return WALKER.walk(s -> s.map(StackWalker.StackFrame::getClassName)
                .filter(c -> c.startsWith("de.crafterteam.") && !c.startsWith("de.crafterteam.core.")
                        && !c.startsWith("de.crafterteam.bank.manager.WalletManager") && !c.startsWith("de.crafterteam.gameplay.content.Ledger"))
                .findFirst().orElse(""));
    }

    static String label(String cls) {
        if (cls.isEmpty()) return "Sonstiges";
        String outer = cls.contains("$") ? cls.substring(0, cls.indexOf('$')) : cls;
        String name = outer.substring(outer.lastIndexOf('.') + 1);
        if (LABELS.containsKey(name)) return LABELS.get(name);
        return outer.startsWith("de.crafterteam.bank.") ? "Bank & Überweisungen" : name;
    }

    private void money(UUID u, long delta) {
        String src = label(source());
        pending.compute(LocalDate.now(ZONE) + "|" + src, (k, v) -> {
            long[] a = v == null ? new long[3] : v;
            if (delta > 0) a[0] += delta; else a[1] -= delta;
            a[2]++;
            return a;
        });
        if (Math.abs(delta) >= threshold) log("geld", u, null, delta, src);
    }

    /** Selbsttest mit echter Datenbank: buchen, speichern, wieder lesen */
    java.util.concurrent.CompletableFuture<Boolean> selfTest() {
        UUID u = new UUID(0, 1);
        SelfTest.book(12_345);
        boolean src = pending.keySet().stream().anyMatch(k -> k.endsWith("|SelfTest"));
        flush();
        var db = CrafterAPI.database();
        var later = java.util.concurrent.CompletableFuture.delayedExecutor(2, java.util.concurrent.TimeUnit.SECONDS);
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> null, later)
                .thenCompose(x -> db.query("select sum(paid_in) from we_money_daily where source = 'SelfTest'", rs -> rs.next() ? rs.getLong(1) : 0L))
                .thenCompose(sum -> db.query("select count(*) from we_log where uuid = ? and amount = 12345", rs -> rs.next() ? rs.getLong(1) : 0L, u.toString())
                        .thenApply(n -> src && sum >= 12_345 && n >= 1))
                .whenComplete((x, ex) -> {
                    db.update("delete from we_money_daily where source = 'SelfTest'");
                    db.update("delete from we_log where uuid = ?", u.toString());
                    db.update("delete from ct_wallets where uuid = ?", u.toString());
                });
    }

    private void flush() {
        for (String k : List.copyOf(pending.keySet())) {
            long[] a = pending.remove(k);
            if (a == null) continue;
            String[] p = k.split("\\|", 2);
            CrafterAPI.database().update("insert into we_money_daily (day, source, paid_in, paid_out, n) values (?, ?, ?, ?, ?) "
                    + "on duplicate key update paid_in = paid_in + values(paid_in), paid_out = paid_out + values(paid_out), n = n + values(n)",
                    p[0], p[1], a[0], a[1], a[2]);
        }
    }

    /** Eintrag schreiben (von überall aufrufbar, blockiert nie) */
    public static void log(String kind, UUID who, UUID other, long amount, String info) {
        if (instance == null || !CrafterAPI.database().isConnected()) return;
        CrafterAPI.database().update("insert into we_log (at, kind, uuid, other, amount, info) values (?, ?, ?, ?, ?, ?)",
                System.currentTimeMillis(), kind, who.toString(), other == null ? null : other.toString(), amount,
                info.length() > 500 ? info.substring(0, 497) + "..." : info);
    }

    /** „3x DIAMOND, 1x ELYTRA“ */
    public static String items(Iterable<ItemStack> items) {
        StringJoiner j = new StringJoiner(", ");
        for (ItemStack it : items) if (it != null && !it.getType().isAir()) {
            String id = instance == null ? null : instance.plugin.customItems().idOf(it);
            j.add(it.getAmount() + "x " + (id == null ? it.getType().name() : id) + (it.getEnchantments().isEmpty() ? "" : "*"));
        }
        return j.length() == 0 ? "–" : j.toString();
    }

    private record Row(long at, String kind, String uuid, String other, long amount, String info) {}

    private static String name(String uuid) {
        if (uuid == null) return null;
        String n = org.bukkit.Bukkit.getOfflinePlayer(UUID.fromString(uuid)).getName();
        return n == null ? uuid.substring(0, 8) : n;
    }

    private void show(CommandSender s, String player, int page) {
        UUID u = null;
        if (player != null) {
            OfflinePlayer o = plugin.getServer().getOfflinePlayerIfCached(player);
            if (o == null) { s.sendMessage(Text.raw("<red>Spieler unbekannt.")); return; }
            u = o.getUniqueId();
        }
        int per = 12;
        String where = u == null ? "" : " where uuid = ? or other = ?";
        Object[] args = u == null ? new Object[]{per, (page - 1) * per} : new Object[]{u.toString(), u.toString(), per, (page - 1) * per};
        CrafterAPI.database().query("select at, kind, uuid, other, amount, info from we_log" + where + " order by id desc limit ? offset ?", rs -> {
            List<Row> l = new ArrayList<>();
            while (rs.next()) l.add(new Row(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getString(6)));
            return l;
        }, args).thenAccept(rows -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            s.sendMessage(Text.raw("<gold>📒 Handels-Log</gold> <gray>" + (player == null ? "alle" : player) + " · Seite " + page));
            if (rows.isEmpty()) s.sendMessage(Text.raw("<gray>Keine Einträge."));
            for (Row r : rows)
                s.sendMessage(Text.raw("<dark_gray>" + PlotMarket.date(r.at()) + "</dark_gray> <yellow>" + r.kind() + "</yellow> <white>" + name(r.uuid()) + "</white>"
                        + (r.other() == null ? "" : " <gray>↔</gray> <white>" + name(r.other()) + "</white>")
                        + (r.amount() == 0 ? "" : (r.amount() > 0 ? " <green>+" : " <red>") + String.format("%,d", r.amount()) + " ⛁</" + (r.amount() > 0 ? "green" : "red") + ">")
                        + " <gray>").append(net.kyori.adventure.text.Component.text(r.info())));
            String base = "/welog " + (player == null ? "alle" : player) + " ";
            s.sendMessage(Text.raw((page > 1 ? "<click:run_command:'" + base + (page - 1) + "'><aqua>[« zurück]</aqua></click> " : "")
                    + (rows.size() == per ? "<click:run_command:'" + base + (page + 1) + "'><aqua>[weiter »]</aqua></click>" : "")));
        })).exceptionally(ex -> { plugin.getLogger().warning("welog: " + ex); return null; });
    }

    private record Sum(String source, long in, long out, long n) {}

    private final class EconomyMenu extends Menu {
        private final List<Sum> rows;
        private final int days;
        private final long wallets, bank;

        EconomyMenu(Player p, int days, List<Sum> rows, long wallets, long bank) {
            super(p, "<gold><bold>📊 Wirtschaft", 6);
            this.rows = rows;
            this.days = days;
            this.wallets = wallets;
            this.bank = bank;
        }

        @Override
        protected void build() {
            border();
            long in = rows.stream().mapToLong(Sum::in).sum(), out = rows.stream().mapToLong(Sum::out).sum();
            item(4, ItemBuilder.of(Material.GOLD_BLOCK).name("<gold>Geld im Umlauf: <white>" + String.format("%,d", wallets + bank) + " ⛁")
                    .lore("<gray>Geldbeutel: <white>" + String.format("%,d", wallets), "<gray>Bankkonten: <white>" + String.format("%,d", bank), "",
                            "<gray>Letzte " + days + " Tage:", "<green>+" + String.format("%,d", in) + " <gray>rein", "<red>-" + String.format("%,d", out) + " <gray>raus",
                            (in >= out ? "<yellow>Unterm Strich +" : "<aqua>Unterm Strich ") + String.format("%,d", in - out),
                            "<dark_gray>Bank-Umbuchungen und Handel unter", "<dark_gray>Spielern stehen auf beiden Seiten.").build());
            int slot = 10;
            for (Sum r : rows) {
                if (slot % 9 == 8) slot += 2;
                if (slot > 43) break;
                long net = r.in() - r.out();
                item(slot++, ItemBuilder.of(net > 0 ? Material.LIME_DYE : net < 0 ? Material.RED_DYE : Material.GRAY_DYE).name("<white>" + r.source())
                        .lore("<green>+" + String.format("%,d", r.in()) + " <gray>rein", "<red>-" + String.format("%,d", r.out()) + " <gray>raus",
                                "<gray>Netto: " + (net >= 0 ? "<green>+" : "<red>") + String.format("%,d", net), "<dark_gray>" + String.format("%,d", r.n()) + " Buchungen").build());
            }
            int[] d = {1, 7, 30};
            for (int i = 0; i < 3; i++) {
                int x = d[i];
                button(46 + i, ItemBuilder.of(Material.CLOCK).glow(x == days).name("<yellow>" + (x == 1 ? "Heute" : x + " Tage")).build(), e -> economy(viewer, x));
            }
            closeButton(49);
            fill();
        }
    }

    private void economy(Player p, int days) {
        flush();
        var db = CrafterAPI.database();
        db.query("select source, sum(paid_in), sum(paid_out), sum(n) from we_money_daily where day > ? group by source order by abs(sum(paid_in) - sum(paid_out)) desc", rs -> {
            List<Sum> l = new ArrayList<>();
            while (rs.next()) l.add(new Sum(rs.getString(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)));
            return l;
        }, LocalDate.now(ZONE).minusDays(days).toString()).thenCompose(rows -> db.query("select coalesce(sum(balance), 0) from ct_wallets", rs -> rs.next() ? rs.getLong(1) : 0L)
                .thenCompose(w -> db.query("select coalesce(sum(balance), 0) from ct_bank_accounts", rs -> rs.next() ? rs.getLong(1) : 0L).exceptionally(ex -> 0L)
                        .thenAccept(b -> plugin.getServer().getScheduler().runTask(plugin, () -> { if (p.isOnline()) new EconomyMenu(p, days, rows, w, b).open(); }))))
                .exceptionally(ex -> { plugin.getLogger().warning("wewirtschaft: " + ex); return null; });
    }

    @Override
    public void commands(Commands r) {
        Cmd.register(r, "welog", List.of("handelslog"), "Handels-Log: /welog [spieler|alle] [seite]", "crafterteam.log.admin", (s, a) -> {
            int page = a.length > 1 && a[1].matches("\\d{1,4}") ? Math.max(1, Integer.parseInt(a[1])) : 1;
            show(s, a.length == 0 || a[0].equalsIgnoreCase("alle") ? null : a[0], page);
        });
        Cmd.register(r, "wewirtschaft", List.of("weeconomy"), "Wirtschafts-Übersicht: Geldquellen & Ausgaben", "crafterteam.log.admin", (s, a) -> {
            if (s instanceof Player p) economy(p, 7);
        });
    }
}
