package de.crafterteam.gameplay.network;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Netzwerk-Clans (BungeeSystem/LobbySystem, Tabellen ls_clans/ls_clan_members) auf WorldEvolution:
 * <ul>
 *   <li>🏦 Clanbank {@code /clanbank [einzahlen|abheben <Betrag|alles>|log]} – WE-Geld, jeder zahlt ein, Leader & Moderatoren heben ab</li>
 *   <li>📦 Clantresor {@code /clantresor} – 54 Slots, jeder legt rein, Leader & Moderatoren nehmen raus</li>
 * </ul>
 * Vom Proxy aus: {@code /clan bank} · {@code /clan tresor}. Nur im Netzwerk-Modus (eigene WE-Clans sind dann aus).
 */
public final class NetworkClans implements Listener {

    public static final int MEMBER = 0, MODERATOR = 1, LEADER = 2;

    public record NetClan(String id, String name, String tag, int role) {
        public boolean canTake() {
            return role >= MODERATOR;
        }
    }

    private static final class VaultHolder implements InventoryHolder {
        final String clanId;
        Inventory inventory;

        VaultHolder(String clanId) {
            this.clanId = clanId;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private final GameplayPlugin plugin;
    /** offene Tresore (ein Inventar pro Clan, alle Mitglieder sehen dasselbe) */
    private final Map<String, Inventory> open = new ConcurrentHashMap<>();
    /** Clan der Spieler, die gerade einen Tresor offen haben (für die Klick-Regeln) */
    private final Map<UUID, NetClan> viewing = new ConcurrentHashMap<>();
    /** Speichern pro Clan nacheinander (nie zwei Saves gleichzeitig) */
    private final Map<String, CompletableFuture<?>> saving = new ConcurrentHashMap<>();

    public NetworkClans(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    /** Tabellen der Netzwerk-Clans (anderes Schema möglich: config.yml → network.clan-database) */
    private String ls(String table) {
        String schema = plugin.getConfig().getString("network.clan-database", "").trim();
        return schema.isEmpty() ? table : schema + "." + table;
    }

    private boolean started;

    public void start() {
        if (started) return;
        started = true;
        var db = CrafterAPI.database();
        if (db == null || !db.isConnected()) {
            plugin.getLogger().warning("Clanbank/-tresor: keine Datenbank – deaktiviert.");
            return;
        }
        db.update("create table if not exists we_clan_bank (clan_id varchar(36) not null primary key, balance bigint not null default 0)")
                .thenCompose(v -> db.update("create table if not exists we_clan_bank_log (id bigint not null auto_increment primary key, "
                        + "clan_id varchar(36) not null, uuid varchar(36) not null, name varchar(16) not null, amount bigint not null, "
                        + "created bigint not null, index idx_we_clan_bank_log (clan_id, created))"))
                .thenCompose(v -> db.update("create table if not exists we_clan_vault (clan_id varchar(36) not null, slot int not null, "
                        + "item_data mediumblob not null, primary key (clan_id, slot))"))
                .exceptionally(ex -> {
                    plugin.getLogger().warning("Clanbank/-tresor-Tabellen: " + ex.getMessage());
                    return null;
                });
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public CompletableFuture<Optional<NetClan>> clanOf(UUID uuid) {
        return CrafterAPI.database().query("select c.id, c.name, c.tag, m.role from " + ls("ls_clan_members") + " m join " + ls("ls_clans")
                + " c on c.id = m.clan_id where m.uuid = ?", rs -> rs.next()
                ? Optional.of(new NetClan(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4)))
                : Optional.<NetClan>empty(), uuid.toString());
    }

    /** Offene Einladungen: [tag, name] */
    public CompletableFuture<List<String[]>> invites(UUID uuid) {
        return CrafterAPI.database().query("select c.tag, c.name from " + ls("ls_clan_invites") + " i join " + ls("ls_clans")
                + " c on c.id = i.clan_id where i.uuid = ? and i.expires > ?", rs -> {
            List<String[]> l = new ArrayList<>();
            while (rs.next()) l.add(new String[]{rs.getString(1), rs.getString(2)});
            return l;
        }, uuid.toString(), System.currentTimeMillis());
    }

    /** Mitglieder eines Clans: [uuid, rolle], Leader zuerst. */
    public CompletableFuture<List<Object[]>> members(String clanId) {
        return CrafterAPI.database().query("select uuid, role from " + ls("ls_clan_members") + " where clan_id = ? order by role desc", rs -> {
            List<Object[]> l = new ArrayList<>();
            while (rs.next()) l.add(new Object[]{UUID.fromString(rs.getString(1)), rs.getInt(2)});
            return l;
        }, clanId);
    }

    public CompletableFuture<Long> balance(String clanId) {
        return CrafterAPI.database().query("select balance from we_clan_bank where clan_id = ?", rs -> rs.next() ? rs.getLong(1) : 0L, clanId);
    }

    private void sync(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    private static void msg(Player p, String mm) {
        if (p.isOnline()) p.sendMessage(Text.prefixed(mm));
    }

    private void withClan(Player p, java.util.function.Consumer<NetClan> action) {
        clanOf(p.getUniqueId()).whenComplete((opt, ex) -> sync(() -> {
            if (ex != null) {
                msg(p, "<error>Clan konnte nicht geladen werden.");
                return;
            }
            if (opt == null || opt.isEmpty()) {
                msg(p, "<error>Du bist in keinem Clan. <gray>(/clan create)");
                return;
            }
            action.accept(opt.get());
        }));
    }

    // ---------------------------------------------------------------- Clanbank

    private String fmt(long amount) {
        return CrafterAPI.economy().map(e -> e.format(amount)).orElse(String.format(Locale.GERMANY, "%,d", amount));
    }

    public void bank(Player p, String[] args) {
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) {
            msg(p, "<error>Die Bank ist auf diesem Server aus.");
            return;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        withClan(p, clan -> {
            switch (sub) {
                case "einzahlen", "deposit", "rein" -> {
                    long amount = args.length > 1 && args[1].equalsIgnoreCase("alles") ? eco.cachedBalance(p.getUniqueId()) : parse(args, 1);
                    if (amount <= 0) {
                        msg(p, "<gray>/clanbank einzahlen <Betrag|alles>");
                        return;
                    }
                    if (!eco.withdraw(p.getUniqueId(), amount)) {
                        msg(p, "<error>Du hast nicht genug Geld.");
                        return;
                    }
                    CrafterAPI.database().update("insert into we_clan_bank (clan_id, balance) values (?, ?) on duplicate key update balance = balance + ?",
                            clan.id(), amount, amount).thenRun(() -> log(clan, p, amount)).whenComplete((v, ex) -> sync(() -> {
                        if (ex != null) {
                            eco.deposit(p.getUniqueId(), amount); // zurückbuchen
                            msg(p, "<error>Einzahlung fehlgeschlagen – Geld zurückgebucht.");
                        } else msg(p, "<success>" + fmt(amount) + " <gray>in die Clanbank von <white>" + clan.name() + "</white> eingezahlt.");
                    }));
                }
                case "abheben", "withdraw", "raus" -> {
                    if (!clan.canTake()) {
                        msg(p, "<error>Nur Leader & Moderatoren dürfen abheben.");
                        return;
                    }
                    long amount = parse(args, 1);
                    if (amount <= 0) {
                        msg(p, "<gray>/clanbank abheben <Betrag>");
                        return;
                    }
                    CrafterAPI.database().update("update we_clan_bank set balance = balance - ? where clan_id = ? and balance >= ?",
                            amount, clan.id(), amount).whenComplete((rows, ex) -> sync(() -> {
                        if (ex != null || rows == null || rows == 0) {
                            msg(p, "<error>So viel ist nicht in der Clanbank.");
                            return;
                        }
                        eco.deposit(p.getUniqueId(), amount);
                        log(clan, p, -amount);
                        msg(p, "<success>" + fmt(amount) + " <gray>aus der Clanbank abgehoben.");
                    }));
                }
                case "log", "verlauf" -> CrafterAPI.database().query("select name, amount, created from we_clan_bank_log where clan_id = ? order by created desc limit 10",
                        rs -> {
                            List<String> l = new ArrayList<>();
                            while (rs.next()) {
                                long a = rs.getLong(2);
                                l.add("<dark_gray>» <white>" + rs.getString(1) + " " + (a >= 0 ? "<green>+" : "<red>") + fmt(a));
                            }
                            return l;
                        }, clan.id()).thenAccept(lines -> sync(() -> {
                    msg(p, "<accent><bold>Clanbank-Verlauf</bold></accent> <dark_gray>┃ <gray>" + clan.name());
                    if (lines.isEmpty()) p.sendMessage(Text.mm("<gray>Noch keine Buchungen."));
                    lines.forEach(l -> p.sendMessage(Text.mm(l)));
                }));
                default -> CrafterAPI.database().query("select balance from we_clan_bank where clan_id = ?", rs -> rs.next() ? rs.getLong(1) : 0L, clan.id())
                        .thenAccept(balance -> sync(() -> {
                            msg(p, "<accent><bold>🏦 Clanbank</bold></accent> <dark_gray>┃ <white>" + clan.name() + " <dark_gray>[<yellow>" + clan.tag() + "<dark_gray>]");
                            p.sendMessage(Text.mm("<dark_gray>» <gray>Guthaben: <gold>" + fmt(balance)));
                            p.sendMessage(Text.mm("<dark_gray>» <green><click:suggest_command:'/clanbank einzahlen '><hover:show_text:'Einzahlen'>[Einzahlen]</hover></click>"
                                    + (clan.canTake() ? " <red><click:suggest_command:'/clanbank abheben '><hover:show_text:'Abheben'>[Abheben]</hover></click>" : "")
                                    + " <yellow><click:run_command:'/clanbank log'><hover:show_text:'Letzte Buchungen'>[Verlauf]</hover></click>"
                                    + " <aqua><click:run_command:'/clantresor'><hover:show_text:'Clantresor öffnen'>[Tresor]</hover></click>"));
                        }));
            }
        });
    }

    private static long parse(String[] args, int i) {
        if (args.length <= i) return 0;
        try {
            String s = args[i].toLowerCase(Locale.ROOT).replace(".", "").replace(",", "");
            long mult = s.endsWith("k") ? 1_000 : s.endsWith("m") ? 1_000_000 : 1;
            if (mult > 1) s = s.substring(0, s.length() - 1);
            return Math.max(0, Long.parseLong(s) * mult);
        } catch (Exception e) {
            return 0;
        }
    }

    private void log(NetClan clan, Player p, long amount) {
        CrafterAPI.database().update("insert into we_clan_bank_log (clan_id, uuid, name, amount, created) values (?, ?, ?, ?, ?)",
                clan.id(), p.getUniqueId().toString(), p.getName(), amount, System.currentTimeMillis());
    }

    // ---------------------------------------------------------------- Clantresor

    public void vault(Player p) {
        withClan(p, clan -> {
            Inventory cached = open.get(clan.id());
            if (cached != null) {
                viewing.put(p.getUniqueId(), clan);
                p.openInventory(cached);
                return;
            }
            // erst laufendes Speichern abwarten, dann laden
            CompletableFuture<?> pending = saving.getOrDefault(clan.id(), CompletableFuture.completedFuture(null));
            pending.thenCompose(v -> CrafterAPI.database().query("select slot, item_data from we_clan_vault where clan_id = ?", rs -> {
                Map<Integer, byte[]> items = new HashMap<>();
                while (rs.next()) items.put(rs.getInt(1), rs.getBytes(2));
                return items;
            }, clan.id())).thenAccept(items -> sync(() -> {
                Inventory inv = open.get(clan.id());
                if (inv == null) {
                    VaultHolder holder = new VaultHolder(clan.id());
                    inv = Bukkit.createInventory(holder, 54, Text.mm("<accent><bold>📦 Clantresor</bold></accent> <dark_gray>┃ <gray>" + clan.name()));
                    holder.inventory = inv;
                    for (var e : items.entrySet()) {
                        try {
                            if (e.getKey() >= 0 && e.getKey() < 54) inv.setItem(e.getKey(), ItemStack.deserializeBytes(e.getValue()));
                        } catch (Exception ignored) {
                        }
                    }
                    open.put(clan.id(), inv);
                }
                if (p.isOnline()) {
                    viewing.put(p.getUniqueId(), clan);
                    p.openInventory(inv);
                    if (!clan.canTake()) msg(p, "<gray>Du kannst Items reinlegen – rausnehmen dürfen nur Leader & Moderatoren.");
                }
            }));
        });
    }

    private static boolean isVault(Inventory inv) {
        return inv != null && inv.getHolder(false) instanceof VaultHolder;
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!isVault(event.getView().getTopInventory())) return;
        Player p = (Player) event.getWhoClicked();
        NetClan clan = viewing.get(p.getUniqueId());
        VaultHolder holder = (VaultHolder) event.getView().getTopInventory().getHolder(false);
        if (clan == null || !clan.id().equals(holder.clanId)) {
            event.setCancelled(true);
            return;
        }
        if (clan.canTake()) return;
        boolean top = isVault(event.getClickedInventory());
        InventoryAction a = event.getAction();
        // Mitglieder: nur reinlegen
        if (a == InventoryAction.COLLECT_TO_CURSOR || a == InventoryAction.HOTBAR_SWAP || a == InventoryAction.HOTBAR_MOVE_AND_READD) {
            event.setCancelled(true);
            return;
        }
        if (top) {
            ItemStack current = event.getCurrentItem();
            boolean placingIntoEmpty = current == null || current.getType().isAir();
            if (!placingIntoEmpty) {
                event.setCancelled(true);
                msg(p, "<error>Nur Leader & Moderatoren dürfen aus dem Tresor nehmen!");
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!isVault(event.getView().getTopInventory())) return;
        NetClan clan = viewing.get(event.getWhoClicked().getUniqueId());
        if (clan == null) event.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        Inventory inv = event.getInventory();
        if (!isVault(inv)) return;
        viewing.remove(event.getPlayer().getUniqueId());
        VaultHolder holder = (VaultHolder) inv.getHolder(false);
        save(holder.clanId, inv);
        if (inv.getViewers().size() <= 1) open.remove(holder.clanId);
    }

    public void saveAll() {
        for (var e : open.entrySet()) save(e.getKey(), e.getValue());
    }

    /** Beim Stoppen: alles speichern und kurz warten. */
    public void flush() {
        saveAll();
        for (CompletableFuture<?> f : saving.values()) {
            try {
                f.get(3, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
        }
    }

    private void save(String clanId, Inventory inv) {
        // Items auf dem Main-Thread einsammeln, dann nacheinander schreiben
        List<Object[]> rows = new ArrayList<>();
        for (int slot = 0; slot < inv.getSize(); slot++) {
            ItemStack item = inv.getItem(slot);
            if (item != null && !item.getType().isAir()) rows.add(new Object[]{clanId, slot, item.serializeAsBytes()});
        }
        var db = CrafterAPI.database();
        CompletableFuture<?> prev = saving.getOrDefault(clanId, CompletableFuture.completedFuture(null));
        CompletableFuture<?> chain = prev.handle((v, ex) -> null)
                .thenCompose(v -> db.update("delete from we_clan_vault where clan_id = ?", clanId));
        for (Object[] r : rows) chain = chain.thenCompose(v -> db.update("insert into we_clan_vault (clan_id, slot, item_data) values (?, ?, ?)", r));
        CompletableFuture<?> done = chain.exceptionally(ex -> {
            plugin.getLogger().warning("Clantresor " + clanId + " konnte nicht gespeichert werden: " + ex.getMessage());
            return null;
        });
        saving.put(clanId, done);
    }

    // ---------------------------------------------------------------- Befehle

    public LiteralCommandNode<CommandSourceStack> bankCommand() {
        return Commands.literal("clanbank")
                .executes(ctx -> run(ctx.getSource(), ""))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> {
                            for (String s : List.of("einzahlen", "abheben", "log")) b.suggest(s);
                            return b.buildFuture();
                        })
                        .executes(ctx -> run(ctx.getSource(), StringArgumentType.getString(ctx, "args"))))
                .build();
    }

    private int run(CommandSourceStack src, String args) {
        if (src.getExecutor() instanceof Player p) bank(p, args.isBlank() ? new String[0] : args.trim().split("\\s+"));
        return Command.SINGLE_SUCCESS;
    }

    public LiteralCommandNode<CommandSourceStack> vaultCommand() {
        return Commands.literal("clantresor")
                .executes(ctx -> {
                    if (ctx.getSource().getExecutor() instanceof Player p) vault(p);
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }
}
