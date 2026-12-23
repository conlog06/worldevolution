package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;

import java.util.List;
import java.util.Locale;

/**
 * 🏛 Stadtkasse ({@code /stadtkasse}): ein kleiner Anteil von Spieler-Shop-Umsätzen und Mieten fließt hinein.
 * Der Bürgermeister gibt das Geld für die Stadt aus: Bonus-XP, Auftrags-Bonus, Markt-Bonus, Feuerwerk oder eine Spende an alle.
 */
public final class CityTreasury implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;

    public CityTreasury(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    public long balance() {
        return features.store().globalLong("stadtkasse");
    }

    private void addToTreasury(long amount) {
        if (amount > 0) {
            features.store().addGlobal("stadtkasse", amount);
            features.store().addGlobal("stadtkasse:eingang", amount);
        }
    }

    /** Steuer auf Shop-Verkäufe (wird vom Erlös abgezogen) */
    public long taxShop(long base) {
        long tax = Math.round(base * plugin.getConfig().getDouble("city-treasury.tax-shop", 0.03));
        addToTreasury(tax);
        return tax;
    }

    /** Anteil der Miete (der Mieter zahlt nicht mehr – ein Teil geht in die Stadtkasse) */
    public void taxRent(long cost) {
        addToTreasury(Math.round(cost * plugin.getConfig().getDouble("city-treasury.tax-rent", 0.10)));
    }

    /** Einzahlung aus anderen Features (z. B. Lotterie-Anteil) */
    public void donate(long amount) {
        addToTreasury(amount);
    }

    public boolean boostActive(String id) {
        return features.store().globalLong("stadtkasse:boost:" + id) > System.currentTimeMillis();
    }

    private boolean isMayor(Player p) {
        Elections el = features.get(Elections.class);
        return (el != null && p.getUniqueId().equals(el.mayor())) || p.hasPermission("crafterteam.treasury.admin");
    }

    private boolean spend(Player p, long cost, String what) {
        if (balance() < cost) { p.sendMessage(Text.prefixed("<error>Die Stadtkasse hat nicht genug (" + fmt(cost) + " nötig).")); return false; }
        features.store().addGlobal("stadtkasse", -cost);
        plugin.getServer().broadcast(Text.prefixed("<gold>🏛 Bürgermeister " + p.getName() + " gibt " + fmt(cost) + " Coins aus der Stadtkasse aus: <white>" + what));
        Discord.post(features, "wahl", "🏛 Stadtkasse", p.getName() + ": " + what + " (" + cost + " Coins)", 0xF39C12);
        return true;
    }

    private static String fmt(long n) {
        return String.format(Locale.GERMANY, "%,d", n);
    }

    private void boost(Player p, String id, long cost, String label) {
        if (!spend(p, cost, label + " für 24 Stunden")) return;
        long until = Math.max(System.currentTimeMillis(), features.store().globalLong("stadtkasse:boost:" + id)) + 86_400_000L;
        features.store().setGlobal("stadtkasse:boost:" + id, Long.toString(until));
    }

    private void fireworks(Player p) {
        if (!spend(p, plugin.getConfig().getLong("city-treasury.price-fireworks", 20000), "Feuerwerk über dem Palast")) return;
        Hub hub = features.get(Hub.class);
        World w = hub != null && hub.active() ? hub.world() : p.getWorld();
        Location c = new Location(w, 0.5, 100, -720.5);
        show(c, 40, plugin);
    }

    /** Feuerwerks-Show (auch für Silvester) */
    static void show(Location c, int rockets, GameplayPlugin plugin) {
        java.util.Random r = new java.util.Random();
        org.bukkit.Color[] colors = {org.bukkit.Color.RED, org.bukkit.Color.YELLOW, org.bukkit.Color.AQUA, org.bukkit.Color.FUCHSIA,
                org.bukkit.Color.LIME, org.bukkit.Color.ORANGE, org.bukkit.Color.WHITE, org.bukkit.Color.BLUE};
        for (int i = 0; i < rockets; i++) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                Location l = c.clone().add(r.nextGaussian() * 25, r.nextInt(15), r.nextGaussian() * 25);
                Firework f = c.getWorld().spawn(l, Firework.class, fw -> {
                    FireworkMeta m = fw.getFireworkMeta();
                    m.addEffect(org.bukkit.FireworkEffect.builder()
                            .with(org.bukkit.FireworkEffect.Type.values()[r.nextInt(org.bukkit.FireworkEffect.Type.values().length)])
                            .withColor(colors[r.nextInt(colors.length)], colors[r.nextInt(colors.length)])
                            .withFade(colors[r.nextInt(colors.length)]).flicker(r.nextBoolean()).trail(r.nextBoolean()).build());
                    m.setPower(1);
                    fw.setFireworkMeta(m);
                });
                plugin.getServer().getScheduler().runTaskLater(plugin, f::detonate, 20L + r.nextInt(15));
            }, i * 6L + r.nextInt(5));
        }
    }

    private void donate(Player p) {
        var online = plugin.getServer().getOnlinePlayers();
        if (online.isEmpty()) return;
        long total = Math.min(balance(), plugin.getConfig().getLong("city-treasury.donation-max", 100000));
        long each = total / online.size();
        if (each < 1 || !spend(p, each * online.size(), "Spende an alle " + online.size() + " Bürger (je " + fmt(each) + ")")) return;
        online.forEach(o -> CrafterAPI.economy().ifPresent(e -> e.deposit(o.getUniqueId(), each)));
    }

    private final class TreasuryMenu extends Menu {
        TreasuryMenu(Player viewer) {
            super(viewer, "<gold><bold>🏛 Stadtkasse", 5);
        }

        private String state(String id) {
            long until = features.store().globalLong("stadtkasse:boost:" + id);
            if (until <= System.currentTimeMillis()) return "<dark_gray>nicht aktiv";
            return "<green>aktiv – noch " + (until - System.currentTimeMillis()) / 3_600_000L + " Std.";
        }

        @Override
        protected void build() {
            border();
            boolean mayor = isMayor(viewer);
            item(4, ItemBuilder.of(Material.GOLD_BLOCK).name("<gold><bold>" + fmt(balance()) + " Coins")
                    .lore("<gray>Einnahmen gesamt: <white>" + fmt(features.store().globalLong("stadtkasse:eingang")),
                          "<gray>Steuern: <white>" + Math.round(plugin.getConfig().getDouble("city-treasury.tax-shop", 0.03) * 100) + " % Shop-Umsatz, "
                                  + Math.round(plugin.getConfig().getDouble("city-treasury.tax-rent", 0.10) * 100) + " % der Miete",
                          "", mayor ? "<green>Du bist Bürgermeister – gib das Geld aus!" : "<gray>Nur der Bürgermeister darf ausgeben.").build());
            long pXp = plugin.getConfig().getLong("city-treasury.price-xp", 50000), pOr = plugin.getConfig().getLong("city-treasury.price-orders", 40000),
                    pSh = plugin.getConfig().getLong("city-treasury.price-shop", 30000), pFw = plugin.getConfig().getLong("city-treasury.price-fireworks", 20000);
            option(19, Material.EXPERIENCE_BOTTLE, "📈 Bonus-XP ×1,5", pXp, state("xp"), mayor, () -> boost(viewer, "xp", pXp, "Bonus-XP ×1,5"));
            option(21, Material.WRITABLE_BOOK, "📜 Aufträge +25 %", pOr, state("orders"), mayor, () -> boost(viewer, "orders", pOr, "Aufträge +25 %"));
            option(23, Material.BARREL, "🏪 Markt-Bonus +10 %", pSh, state("shop"), mayor, () -> boost(viewer, "shop", pSh, "Markt-Bonus +10 %"));
            option(25, Material.FIREWORK_ROCKET, "🎆 Feuerwerk", pFw, "<gray>40 Raketen über dem Palast", mayor, () -> fireworks(viewer));
            option(31, Material.EMERALD, "💝 Spende an alle", 0, "<gray>Kasse wird unter allen Online-Spielern aufgeteilt", mayor, () -> donate(viewer));
            closeButton(40);
            fill();
        }

        private void option(int slot, Material m, String name, long price, String state, boolean mayor, Runnable run) {
            button(slot, ItemBuilder.of(m).name("<gold>" + name).lore(price > 0 ? "<gray>Kosten: <gold>" + fmt(price) + " Coins" : "<gray>bis " + fmt(plugin.getConfig().getLong("city-treasury.donation-max", 100000)),
                    state, "", mayor ? "<primary>▶ Ausgeben" : "<dark_gray>Nur Bürgermeister").build(), e -> {
                if (!mayor) return;
                run.run();
                refresh();
            });
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "stadtkasse", List.of("treasury", "kasse"), "Stadtkasse & Steuern", (p, a) -> new TreasuryMenu(p).open());
    }
}
