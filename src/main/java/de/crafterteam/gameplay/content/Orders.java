package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * 📋 Auftragsbrett der Stadt ({@code /auftraege}): jeden Tag 7 neue Lieferaufträge für alle
 * (Weizen, Holz, Fisch, Erze …). Liefern gibt Coins und Stadt-Ruf; Ruf-Stufen schalten Titel und
 * einen Bonus auf alle Aufträge frei.
 */
public final class Orders implements Feature {

    /** Ruf-Grenzen: Bürger, Händler, Patrizier, Adel, Legende */
    public static final long[] RANKS = {0, 250, 1000, 3000, 8000};
    private static final String[] RANK_NAMES = {"<gray>Bürger", "<yellow>Händler", "<gold>Patrizier", "<light_purple>Adel", "<gradient:#ffd700:#ff8c00>Legende"};
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private record Good(Material material, int min, int max, long perItem, String who) {}

    private static final List<Good> POOL = List.of(
            new Good(Material.WHEAT, 64, 192, 6, "die Bäckerei"), new Good(Material.CARROT, 64, 160, 6, "die Stallungen"),
            new Good(Material.POTATO, 64, 160, 6, "die Taverne"), new Good(Material.PUMPKIN, 16, 48, 18, "das Erntefest"),
            new Good(Material.MELON_SLICE, 64, 192, 4, "den Markt"), new Good(Material.SUGAR_CANE, 64, 160, 6, "die Papiermühle"),
            new Good(Material.OAK_LOG, 64, 160, 8, "den Zimmermann"), new Good(Material.SPRUCE_LOG, 64, 160, 8, "die Werft"),
            new Good(Material.DARK_OAK_LOG, 48, 128, 10, "den Palast"), new Good(Material.COBBLESTONE, 128, 320, 2, "den Straßenbau"),
            new Good(Material.COAL, 32, 96, 10, "die Schmiede"), new Good(Material.IRON_INGOT, 16, 48, 35, "die Waffenkammer"),
            new Good(Material.GOLD_INGOT, 8, 32, 60, "die Bank"), new Good(Material.COD, 16, 48, 15, "den Fischmarkt"),
            new Good(Material.SALMON, 16, 48, 18, "den Fischmarkt"), new Good(Material.WHITE_WOOL, 32, 96, 8, "die Weberei"),
            new Good(Material.LEATHER, 16, 48, 20, "die Gerberei"), new Good(Material.EGG, 16, 48, 10, "die Bäckerei"),
            new Good(Material.HONEY_BOTTLE, 4, 16, 60, "die Apotheke"), new Good(Material.GLASS, 32, 96, 8, "die Glaserei"),
            new Good(Material.BREAD, 32, 64, 14, "die Armenküche"), new Good(Material.REDSTONE, 32, 96, 8, "die Erfinder"),
            new Good(Material.STRING, 32, 96, 6, "die Bogenmacher"), new Good(Material.BONE, 32, 96, 5, "den Alchemisten"));

    private record Order(int index, Good good, int amount, long coins, int ruf) {}

    private final GameplayPlugin plugin;
    private final Features features;

    public Orders(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private String today() {
        return LocalDate.now(ZONE).toString();
    }

    private List<Order> todays() {
        Random rnd = new Random(LocalDate.now(ZONE).toEpochDay() * 31 + 7);
        List<Good> pool = new ArrayList<>(POOL);
        java.util.Collections.shuffle(pool, rnd);
        List<Order> list = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            Good g = pool.get(i);
            int amount = g.min() + rnd.nextInt(g.max() - g.min() + 1);
            long coins = Math.round(amount * g.perItem() * (1.0 + rnd.nextDouble() * 0.4));
            int ruf = 10 + (int) (coins / 250);
            list.add(new Order(i, g, amount, coins, ruf));
        }
        return list;
    }

    public static int rank(long ruf) {
        int r = 0;
        for (int i = 0; i < RANKS.length; i++) if (ruf >= RANKS[i]) r = i;
        return r;
    }

    private int count(Player p, Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (it != null && it.getType() == m && !it.hasItemMeta()) n += it.getAmount();
        return n;
    }

    private void take(Player p, Material m, int amount) {
        ItemStack[] c = p.getInventory().getStorageContents();
        for (int i = 0; i < c.length && amount > 0; i++) {
            if (c[i] == null || c[i].getType() != m || c[i].hasItemMeta()) continue;
            int t = Math.min(amount, c[i].getAmount());
            c[i].setAmount(c[i].getAmount() - t);
            amount -= t;
        }
        p.getInventory().setStorageContents(c);
    }

    private void deliver(Player p, Order o) {
        UUID u = p.getUniqueId();
        var store = features.store();
        String key = "order:" + today() + ":" + o.index();
        if (store.get(u, key, "0").equals("1")) return;
        if (count(p, o.good().material()) < o.amount()) {
            p.sendMessage(Text.prefixed("<error>Du hast nicht genug: <white>" + o.amount() + "× " + name(o.good().material())));
            return;
        }
        take(p, o.good().material(), o.amount());
        store.set(u, key, "1");
        int rank = rank(store.getLong(u, "ruf"));
        CityEvents ev = features.get(CityEvents.class);
        CityTreasury ct = features.get(CityTreasury.class);
        long coins = Math.round(o.coins() * (1 + rank * 0.05) * (ev == null ? 1 : ev.orderMultiplier()) * (ct != null && ct.boostActive("orders") ? 1.25 : 1));
        CrafterAPI.economy().ifPresent(e -> e.deposit(u, coins));
        long ruf = store.add(u, "ruf", o.ruf());
        store.add(u, "orders:done", 1);
        int newRank = rank(ruf);
        p.playSound(Sound.sound(Key.key("minecraft", "entity.villager.yes"), Sound.Source.NEUTRAL, 1f, 1f));
        p.sendMessage(Text.prefixed("<success>Geliefert an " + o.good().who() + "! <gold>+" + String.format("%,d", coins) + " Coins <aqua>+" + o.ruf() + " Ruf"));
        if (newRank > rank) {
            p.showTitle(net.kyori.adventure.title.Title.title(Text.mm(RANK_NAMES[newRank]), Text.mm("<gray>Neuer Stadt-Ruf! <white>+" + (newRank * 5) + "% auf Aufträge")));
            p.playSound(Sound.sound(Key.key("minecraft", "ui.toast.challenge_complete"), Sound.Source.PLAYER, 1f, 1f));
        }
        ClanWars cw = features.get(ClanWars.class);
        if (cw != null) cw.addPoints(p, 10, "Stadt-Auftrag");
    }

    private static String name(Material m) {
        String s = m.name().toLowerCase().replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private final class BoardMenu extends Menu {
        BoardMenu(Player viewer) {
            super(viewer, "<gold><bold>📋 Auftragsbrett", 6);
        }

        @Override
        protected String background() {
            return "stadt";
        }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            var store = features.store();
            long ruf = store.getLong(u, "ruf");
            int rank = rank(ruf);
            int[] slots = {19, 20, 21, 22, 23, 24, 25};
            for (Order o : todays()) {
                boolean done = store.get(u, "order:" + today() + ":" + o.index(), "0").equals("1");
                int have = count(viewer, o.good().material());
                long coins = Math.round(o.coins() * (1 + rank * 0.05));
                button(slots[o.index()], ItemBuilder.of(done ? Material.LIME_STAINED_GLASS_PANE : o.good().material())
                        .amount(Math.max(1, Math.min(64, o.amount() / 16)))
                        .name(done ? "<success>✔ Erledigt" : "<gold><bold>" + o.amount() + "× " + name(o.good().material()))
                        .lore("<gray>Für " + o.good().who(), "",
                              "<gray>Belohnung <dark_gray>» <gold>" + String.format("%,d", coins) + " Coins <aqua>+" + o.ruf() + " Ruf",
                              done ? "" : "<gray>Du hast <white>" + have + "<gray>/" + o.amount(), "",
                              done ? "<dark_gray>Morgen gibt es neue Aufträge" : have >= o.amount() ? "<success>▶ Klicke zum Liefern" : "<gray>Noch nicht genug")
                        .glow(!done && have >= o.amount()).build(), e -> {
                    deliver(viewer, o);
                    refresh();
                });
            }
            long next = rank + 1 < RANKS.length ? RANKS[rank + 1] : -1;
            item(40, ItemBuilder.of(Material.EMERALD).name("<aqua><bold>Stadt-Ruf: " + RANK_NAMES[rank])
                    .lore("<gray>Ruf <dark_gray>» <white>" + ruf + (next > 0 ? " <gray>/ " + next : " <gold>(max)"),
                          "<gray>Bonus auf Aufträge <dark_gray>» <green>+" + (rank * 5) + "%",
                          "<gray>Erledigte Aufträge <dark_gray>» <white>" + store.getLong(u, "orders:done"), "",
                          "<gray>Höherer Ruf schaltet Titel frei: <white>/titel").build());
            closeButton(49);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "auftraege", List.of("orders", "auftragsbrett", "ruf"), "Tägliche Stadt-Aufträge & Stadt-Ruf",
                (p, a) -> new BoardMenu(p).open());
    }
}
