package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 📌 Schwarzes Brett ({@code /brett}): Gesuche & Angebote zwischen Spielern.
 * <ul>
 *   <li><b>Biete</b>: Item in der Hand wird hinterlegt – wer zahlt, bekommt es.</li>
 *   <li><b>Suche</b>: Coins werden hinterlegt – wer die Items liefert, bekommt das Geld; die Items landen im Postfach.</li>
 * </ul>
 */
public final class Board implements Feature {

    record Post(int id, UUID owner, String ownerName, boolean offer, String material, int amount, long price, String item, long created) {}

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<Integer, Post> posts = new ConcurrentHashMap<>();
    private static final long DAYS = 7;

    public Board(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        var db = CrafterAPI.database();
        db.update("""
                create table if not exists we_board (
                    id int not null auto_increment primary key,
                    owner char(36) not null,
                    owner_name varchar(16) not null,
                    offer tinyint not null,
                    material varchar(64) not null,
                    amount int not null,
                    price bigint not null,
                    item mediumtext,
                    created bigint not null
                ) engine=innodb default charset=utf8mb4""")
                .thenCompose(i -> db.update("""
                        create table if not exists we_board_mail (
                            id int not null auto_increment primary key,
                            owner char(36) not null,
                            item mediumtext not null,
                            note varchar(128)
                        ) engine=innodb default charset=utf8mb4"""))
                .thenCompose(i -> db.query("select id, owner, owner_name, offer, material, amount, price, item, created from we_board", rs -> {
                    List<Post> l = new ArrayList<>();
                    while (rs.next()) l.add(new Post(rs.getInt(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getInt(4) == 1,
                            rs.getString(5), rs.getInt(6), rs.getLong(7), rs.getString(8), rs.getLong(9)));
                    return l;
                }))
                .thenAccept(l -> l.forEach(p -> posts.put(p.id(), p)))
                .exceptionally(ex -> { plugin.getLogger().warning("we_board: " + ex.getMessage()); return null; });
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::expire, 20L * 120, 20L * 60 * 30);
    }

    private static String enc(ItemStack it) {
        return Base64.getEncoder().encodeToString(it.serializeAsBytes());
    }

    private static ItemStack dec(String s) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(s));
    }

    private void mail(UUID owner, ItemStack it, String note) {
        CrafterAPI.database().update("insert into we_board_mail (owner, item, note) values (?, ?, ?)", owner.toString(), enc(it), note);
        Player p = plugin.getServer().getPlayer(owner);
        if (p != null) p.sendMessage(Text.prefixed("<gold>📬 Neue Post am Schwarzen Brett! <click:run_command:'/brett post'><aqua>[Abholen]</aqua></click>"));
    }

    private void remove(Post p) {
        posts.remove(p.id());
        CrafterAPI.database().update("delete from we_board where id = ?", p.id());
    }

    private void expire() {
        long limit = System.currentTimeMillis() - DAYS * 86_400_000L;
        for (Post p : List.copyOf(posts.values())) {
            if (p.created() > limit) continue;
            remove(p);
            if (p.offer() && p.item() != null) mail(p.owner(), dec(p.item()), "Angebot abgelaufen");
            else CrafterAPI.economy().ifPresent(e -> e.deposit(p.owner(), p.price()));
        }
    }

    private long count(UUID u) {
        return posts.values().stream().filter(p -> p.owner().equals(u)).count();
    }

    private String nice(String material) {
        String s = material.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void create(Player p, boolean offer, long price, int amount) {
        if (price < 1 || price > 1_000_000_000L) { p.sendMessage(Text.prefixed("<error>Ungültiger Preis.")); return; }
        if (count(p.getUniqueId()) >= plugin.getConfig().getInt("board.max-posts", 5)) { p.sendMessage(Text.prefixed("<error>Du hast schon genug Aushänge.")); return; }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) { p.sendMessage(Text.prefixed("<error>Halte das Item in der Hand.")); return; }
        String item = null;
        int amt;
        if (offer) {
            ItemStack copy = hand.clone();
            amt = copy.getAmount();
            item = enc(copy);
            p.getInventory().setItemInMainHand(null);
        } else {
            amt = Math.max(1, Math.min(64 * 9, amount));
            var eco = CrafterAPI.economy().orElse(null);
            if (eco == null || !eco.has(p.getUniqueId(), price)) { p.sendMessage(Text.prefixed("<error>Du brauchst " + price + " Coins zum Hinterlegen.")); return; }
            eco.withdraw(p.getUniqueId(), price);
        }
        String mat = hand.getType().name();
        long now = System.currentTimeMillis();
        String fItem = item;
        CrafterAPI.database().update("insert into we_board (owner, owner_name, offer, material, amount, price, item, created) values (?, ?, ?, ?, ?, ?, ?, ?)",
                        p.getUniqueId().toString(), p.getName(), offer ? 1 : 0, mat, amt, price, item, now)
                .thenCompose(i -> CrafterAPI.database().query("select max(id) from we_board where owner = ?", rs -> rs.next() ? rs.getInt(1) : -1,
                        p.getUniqueId().toString()))
                .thenAccept(id -> { if (id > 0) posts.put(id, new Post(id, p.getUniqueId(), p.getName(), offer, mat, amt, price, fItem, now)); });
        p.sendMessage(Text.prefixed("<success>Aushang hängt! <gray>(" + (offer ? "Biete " : "Suche ") + amt + "× " + nice(mat) + " für " + price + " Coins)"));
        features.store().add(p.getUniqueId(), "brett:aushaenge", 1);
    }

    private void take(Player p, Post post) {
        if (!posts.containsKey(post.id())) { p.sendMessage(Text.prefixed("<error>Schon weg.")); return; }
        if (post.owner().equals(p.getUniqueId())) {
            remove(post);
            if (post.offer() && post.item() != null) p.getInventory().addItem(dec(post.item())).values().forEach(x -> p.getWorld().dropItemNaturally(p.getLocation(), x));
            else CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), post.price()));
            p.sendMessage(Text.prefixed("<gray>Aushang abgenommen."));
            return;
        }
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) return;
        if (post.offer()) {
            if (!eco.has(p.getUniqueId(), post.price())) { p.sendMessage(Text.prefixed("<error>Nicht genug Coins.")); return; }
            eco.withdraw(p.getUniqueId(), post.price());
            eco.deposit(post.owner(), post.price());
            remove(post);
            p.getInventory().addItem(dec(post.item())).values().forEach(x -> p.getWorld().dropItemNaturally(p.getLocation(), x));
            p.sendMessage(Text.prefixed("<success>Gekauft!"));
            Player o = plugin.getServer().getPlayer(post.owner());
            if (o != null) o.sendMessage(Text.prefixed("<gold>📌 " + p.getName() + " hat dein Angebot gekauft: <white>+" + post.price() + " Coins"));
        } else {
            Material m = Material.matchMaterial(post.material());
            if (m == null || !p.getInventory().containsAtLeast(new ItemStack(m), post.amount())) {
                p.sendMessage(Text.prefixed("<error>Du brauchst " + post.amount() + "× " + nice(post.material()) + "."));
                return;
            }
            p.getInventory().removeItem(new ItemStack(m, post.amount()));
            remove(post);
            eco.deposit(p.getUniqueId(), post.price());
            int left = post.amount();
            while (left > 0) {
                int n = Math.min(left, m.getMaxStackSize());
                mail(post.owner(), new ItemStack(m, n), "Lieferung von " + p.getName());
                left -= n;
            }
            p.sendMessage(Text.prefixed("<success>Geliefert! <gold>+" + post.price() + " Coins"));
        }
        features.store().add(p.getUniqueId(), "brett:handel", 1);
    }

    private final class BoardMenu extends Menu {
        BoardMenu(Player viewer) {
            super(viewer, "<gold><bold>📌 Schwarzes Brett", 6);
        }

        @Override
        protected void build() {
            border();
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
            List<Post> list = new ArrayList<>(posts.values());
            list.sort((a, b) -> Long.compare(b.created(), a.created()));
            for (int i = 0; i < list.size() && i < slots.length; i++) {
                Post p = list.get(i);
                Material m = Material.matchMaterial(p.material());
                boolean mine = p.owner().equals(viewer.getUniqueId());
                long daysLeft = Math.max(0, DAYS - (System.currentTimeMillis() - p.created()) / 86_400_000L);
                button(slots[i], ItemBuilder.of(m == null || !m.isItem() ? Material.PAPER : m).amount(Math.max(1, Math.min(64, p.amount())))
                        .name((p.offer() ? "<green>BIETE " : "<aqua>SUCHE ") + "<white>" + p.amount() + "× " + nice(p.material()))
                        .lore("<gray>Von <white>" + p.ownerName(), "<gray>" + (p.offer() ? "Preis" : "Zahlt") + ": <gold>" + String.format(Locale.GERMANY, "%,d", p.price()) + " Coins",
                                "<dark_gray>noch " + daysLeft + " Tage", "",
                                mine ? "<red>▶ Klicken = abnehmen" : p.offer() ? "<primary>▶ Kaufen" : "<primary>▶ Liefern").build(), e -> {
                    take(viewer, p);
                    refresh();
                });
            }
            button(48, ItemBuilder.of(Material.WRITABLE_BOOK).name("<green><bold>Aushang erstellen")
                    .lore("<gray>Item in die Hand nehmen, dann:", "<yellow>/brett biete <preis>", "<yellow>/brett suche <preis> <menge>").build(), e -> viewer.closeInventory());
            button(50, ItemBuilder.of(Material.CHEST).name("<gold><bold>📬 Postfach").lore("<gray>Gelieferte & zurückgegebene Items").build(), e -> claim(viewer));
            closeButton(49);
            fill();
        }
    }

    private void claim(Player p) {
        CrafterAPI.database().query("select id, item from we_board_mail where owner = ? limit 27", rs -> {
            List<Object[]> l = new ArrayList<>();
            while (rs.next()) l.add(new Object[]{rs.getInt(1), rs.getString(2)});
            return l;
        }, p.getUniqueId().toString()).thenAccept(l -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (l.isEmpty()) { p.sendMessage(Text.prefixed("<gray>Dein Postfach ist leer.")); return; }
            int got = 0;
            for (Object[] o : l) {
                if (p.getInventory().firstEmpty() < 0) break;
                p.getInventory().addItem(dec((String) o[1]));
                CrafterAPI.database().update("delete from we_board_mail where id = ?", o[0]);
                got++;
            }
            p.sendMessage(Text.prefixed("<success>" + got + " Paket(e) abgeholt." + (got < l.size() ? " <gray>Inventar voll – Rest bleibt im Postfach." : "")));
        }));
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "brett", List.of("schwarzesbrett", "board", "aushang"), "Schwarzes Brett: Gesuche & Angebote", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            try {
                switch (sub) {
                    case "biete", "offer" -> create(p, true, Long.parseLong(a[1]), 0);
                    case "suche", "search" -> create(p, false, Long.parseLong(a[1]), a.length > 2 ? Integer.parseInt(a[2]) : p.getInventory().getItemInMainHand().getAmount());
                    case "post", "postfach" -> claim(p);
                    default -> new BoardMenu(p).open();
                }
            } catch (RuntimeException e) {
                p.sendMessage(Text.prefixed("<gray>/brett biete <preis> · /brett suche <preis> <menge> <dark_gray>(Item in der Hand)"));
            }
        });
    }
}
