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
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 📊 Rohstoff-Börse mit dynamischen Preisen: Verkäufe drücken den Kurs, Käufe heben ihn,
 * dazu alle 10 Minuten ein Marktimpuls. Kurse und Verlauf liegen in we_global.
 */
public final class StockMarket implements Feature {

    private record Good(String id, String name, Material material, String custom, long base) {}

    private static final List<Good> GOODS = List.of(
            new Good("diamant", "<aqua>Diamant", Material.DIAMOND, null, 400),
            new Good("smaragd", "<green>Smaragd", Material.EMERALD, null, 250),
            new Good("gold", "<gold>Goldbarren", Material.GOLD_INGOT, null, 90),
            new Good("eisen", "<white>Eisenbarren", Material.IRON_INGOT, null, 45),
            new Good("kupfer", "<#e08050>Kupferbarren", Material.COPPER_INGOT, null, 12),
            new Good("redstone", "<red>Redstone", Material.REDSTONE, null, 8),
            new Good("lapis", "<blue>Lapislazuli", Material.LAPIS_LAZULI, null, 15),
            new Good("netherit", "<dark_gray>Netheritbarren", Material.NETHERITE_INGOT, null, 6000),
            new Good("quarz", "<white>Netherquarz", Material.QUARTZ, null, 10),
            new Good("weizen", "<yellow>Weizen", Material.WHEAT, null, 4),
            new Good("kristall", "<aqua>Himmelskristall", Material.AMETHYST_SHARD, "himmelskristall", 800),
            new Good("sternenstaub", "<yellow>Sternenstaub", Material.GLOWSTONE_DUST, "sternenstaub", 1500));

    private final GameplayPlugin plugin;
    private final Features features;

    public StockMarket(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private double price(Good g) {
        String v = features.store().global("stock:" + g.id(), String.valueOf(g.base()));
        try { return Double.parseDouble(v); } catch (NumberFormatException e) { return g.base(); }
    }

    private void setPrice(Good g, double p) {
        p = Math.max(g.base() * 0.25, Math.min(g.base() * 4.0, p));
        features.store().setGlobal("stock:" + g.id(), String.format(java.util.Locale.ROOT, "%.2f", p));
    }

    private double fee() {
        Elections el = features.get(Elections.class);
        if (el != null && el.perkActive("steuerfrei")) return 0;
        return plugin.getConfig().getDouble("stock-market.fee", 0.05);
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L * 60, 20L * 600);
    }

    private void tick() {
        var rng = ThreadLocalRandom.current();
        for (Good g : GOODS) {
            double p = price(g);
            // Zufallsimpuls + langsame Rückkehr zum Grundpreis
            double next = p * (1 + rng.nextGaussian() * 0.03) + (g.base() - p) * 0.05;
            setPrice(g, next);
            String hist = features.store().global("stockh:" + g.id(), "");
            List<String> parts = new ArrayList<>(hist.isEmpty() ? List.of() : List.of(hist.split(",")));
            parts.add(String.valueOf(Math.round(next)));
            while (parts.size() > 12) parts.removeFirst();
            features.store().setGlobal("stockh:" + g.id(), String.join(",", parts));
        }
    }

    private int countOf(Player p, Good g) {
        if (g.custom() != null) return plugin.customItems().count(p, g.custom());
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && it.getType() == g.material() && !it.hasItemMeta()) n += it.getAmount();
        }
        return n;
    }

    private void takeOf(Player p, Good g, int amount) {
        if (g.custom() != null) {
            plugin.customItems().take(p, g.custom(), amount);
            return;
        }
        ItemStack[] c = p.getInventory().getStorageContents();
        for (int i = 0; i < c.length && amount > 0; i++) {
            if (c[i] == null || c[i].getType() != g.material() || c[i].hasItemMeta()) continue;
            int t = Math.min(amount, c[i].getAmount());
            c[i].setAmount(c[i].getAmount() - t);
            amount -= t;
        }
        p.getInventory().setStorageContents(c);
    }

    private void giveOf(Player p, Good g, int amount) {
        if (g.custom() != null) {
            plugin.customItems().give(p, g.custom(), amount);
            return;
        }
        p.getInventory().addItem(new ItemStack(g.material(), amount))
                .values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
    }

    private void sell(Player p, Good g, int amount) {
        amount = Math.min(amount, countOf(p, g));
        if (amount <= 0) { p.sendMessage(Text.prefixed("<error>Davon hast du nichts.")); return; }
        double pr = price(g);
        long payout = Math.round(pr * amount * (1 - fee()));
        takeOf(p, g, amount);
        long finalPayout = payout;
        CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), finalPayout));
        setPrice(g, pr * Math.pow(0.997, amount));
        Story story = features.get(Story.class);
        if (story != null) story.bump(p, "story:boerse", 1);
        p.sendMessage(Text.prefixed("<success>Verkauft: <white>" + amount + "x " + g.name() + " <gray>für <gold>" + payout + " Coins"));
    }

    private void buy(Player p, Good g, int amount) {
        double pr = price(g) * 1.1; // Briefkurs
        long cost = Math.round(pr * amount);
        if (!CrafterAPI.economy().map(e -> e.withdraw(p.getUniqueId(), cost)).orElse(false)) {
            p.sendMessage(Text.prefixed("<error>Nicht genug Coins (" + cost + ")."));
            return;
        }
        giveOf(p, g, amount);
        setPrice(g, price(g) * Math.pow(1.003, amount));
        Story story = features.get(Story.class);
        if (story != null) story.bump(p, "story:boerse", 1);
        p.sendMessage(Text.prefixed("<success>Gekauft: <white>" + amount + "x " + g.name() + " <gray>für <gold>" + cost + " Coins"));
    }

    private final class MarketMenu extends Menu {
        MarketMenu(Player viewer) {
            super(viewer, "<gold><bold>📊 Börse</bold></gold>", 4);
        }

        @Override
        protected void build() {
            border();
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23};
            for (int i = 0; i < GOODS.size(); i++) {
                Good g = GOODS.get(i);
                double pr = price(g);
                double diff = (pr - g.base()) / g.base() * 100;
                String hist = features.store().global("stockh:" + g.id(), "");
                String trend = diff >= 0 ? "<green>▲ +" + String.format("%.1f", diff) + "%" : "<red>▼ " + String.format("%.1f", diff) + "%";
                button(slots[i], ItemBuilder.of(g.material()).name(g.name() + " <dark_gray>» <gold>" + String.format("%,.0f", pr) + " Coins")
                        .lore(trend + " <gray>ggü. Grundpreis", "<dark_gray>Verlauf: " + (hist.isEmpty() ? "–" : hist.replace(",", " ")), "",
                              "<gray>Du hast <white>" + countOf(viewer, g), "",
                              "<yellow>Linksklick <gray>» 1 verkaufen", "<yellow>Shift-Links <gray>» alle verkaufen",
                              "<yellow>Rechtsklick <gray>» 1 kaufen <dark_gray>(" + String.format("%,.0f", pr * 1.1) + ")",
                              "<yellow>Shift-Rechts <gray>» 16 kaufen",
                              "<dark_gray>Gebühr beim Verkauf: " + Math.round(fee() * 100) + "%").build(), e -> {
                    switch (e.getClick()) {
                        case LEFT -> sell(viewer, g, 1);
                        case SHIFT_LEFT -> sell(viewer, g, Integer.MAX_VALUE);
                        case RIGHT -> buy(viewer, g, 1);
                        case SHIFT_RIGHT -> buy(viewer, g, 16);
                        default -> { return; }
                    }
                    open();
                });
            }
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "boerse", List.of("markt", "stocks"), "Rohstoff-Börse mit Live-Kursen", (p, a) -> new MarketMenu(p).open());
    }

    /** Für Web-API: id → Kurs. */
    public java.util.Map<String, Long> prices() {
        java.util.Map<String, Long> m = new java.util.LinkedHashMap<>();
        for (Good g : GOODS) m.put(g.id(), Math.round(price(g)));
        return m;
    }
}
