package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.title.Title;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToLongFunction;

/**
 * 🏆 Erfolge ({@code /erfolge}): 23 Kategorien × 5 Stufen (Bronze → Diamant) = 115 Erfolge mit Medaillen aus dem Resource-Pack.
 * Fortschritt aus Minecraft-Statistiken und den WorldEvolution-Features (Kolosseum, Parkour, Rennen, Story …).
 */
public final class Trophies implements Feature {

    public static final String[] TIERS = {"<#cd7f32>Bronze", "<#c8cdd7>Silber", "<#fac832>Gold", "<#96e6dc>Platin", "<#5adcff>Diamant"};
    private static final long[] REWARD = {500, 2_000, 6_000, 15_000, 40_000};

    public record Category(String id, String name, Material icon, String unit, long[] goals, ToLongFunction<Player> value) {}

    private final GameplayPlugin plugin;
    private final Features features;
    private final List<Category> cats = new ArrayList<>();

    public Trophies(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        stat("spielzeit", "Treue Seele", Material.CLOCK, "Std.", p -> p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 72_000L, 5, 25, 100, 300, 1000);
        stat("monster", "Monsterjäger", Material.IRON_SWORD, "Monster", p -> p.getStatistic(Statistic.MOB_KILLS), 100, 1000, 5000, 20000, 75000);
        stat("fischer", "Petri Heil", Material.FISHING_ROD, "Fische", p -> p.getStatistic(Statistic.FISH_CAUGHT), 25, 200, 1000, 4000, 15000);
        stat("wandern", "Weltenbummler", Material.LEATHER_BOOTS, "km", p -> p.getStatistic(Statistic.WALK_ONE_CM) / 100_000L, 10, 50, 200, 750, 2500);
        stat("springen", "Flummi", Material.RABBIT_FOOT, "Sprünge", p -> p.getStatistic(Statistic.JUMP), 1000, 10000, 50000, 150000, 500000);
        stat("zuechter", "Tierfreund", Material.WHEAT, "Tiere", p -> p.getStatistic(Statistic.ANIMALS_BRED), 10, 100, 500, 2000, 8000);
        stat("handel", "Feilscher", Material.EMERALD, "Trades", p -> p.getStatistic(Statistic.TRADED_WITH_VILLAGER), 10, 100, 500, 2000, 6000);
        stat("magie", "Verzauberer", Material.ENCHANTING_TABLE, "Items", p -> p.getStatistic(Statistic.ITEM_ENCHANTED), 5, 50, 250, 1000, 3000);
        stat("seefahrt", "Seebär", Material.OAK_BOAT, "km", p -> p.getStatistic(Statistic.BOAT_ONE_CM) / 100_000L, 1, 10, 50, 150, 500);
        stat("reiter", "Reiter", Material.SADDLE, "km", p -> p.getStatistic(Statistic.HORSE_ONE_CM) / 100_000L, 1, 10, 50, 150, 500);
        stat("diamanten", "Diamantenfieber", Material.DIAMOND, "Erze", p -> p.getStatistic(Statistic.MINE_BLOCK, Material.DIAMOND_ORE)
                + p.getStatistic(Statistic.MINE_BLOCK, Material.DEEPSLATE_DIAMOND_ORE), 10, 100, 500, 2000, 6000);
        stat("bergbau", "Steinbrecher", Material.IRON_PICKAXE, "Steine", p -> p.getStatistic(Statistic.MINE_BLOCK, Material.STONE)
                + p.getStatistic(Statistic.MINE_BLOCK, Material.DEEPSLATE), 1000, 10000, 50000, 200000, 750000);
        store("kolosseum", "Gladiator", Material.NETHERITE_SWORD, "Siege", "arena:wins", 1, 10, 50, 150, 500);
        store("turnier", "Champion", Material.GOLDEN_HELMET, "Turniersiege", "turnier:wins", 1, 3, 10, 25, 60);
        store("clankrieg", "Kriegsheld", Material.RED_BANNER, "Clan-Kriege", "clankrieg:wins", 1, 5, 20, 50, 120);
        store("parkour", "Dachläufer", Material.FEATHER, "Läufe", "parkour:finishes", 1, 10, 50, 200, 600);
        store("rennen", "Rennfahrer", Material.GOLDEN_HORSE_ARMOR, "Rennsiege", "rennen:wins", 1, 5, 20, 60, 150);
        store("schatz", "Schatzjäger", Material.CHEST, "Schätze", "schatz:funde", 1, 2, 5, 10, 25);
        store("brett", "Händler", Material.OAK_SIGN, "Geschäfte", "brett:handel", 1, 10, 50, 200, 500);
        store("reise", "Kutschenfahrer", Material.LEAD, "Fahrten", "reise:fahrten", 1, 10, 50, 200, 750);
        store("moebel", "Innenarchitekt", Material.RED_BED, "Möbel", "moebel:gekauft", 1, 10, 40, 100, 250);
        store("challenges", "Pflichtbewusst", Material.WRITABLE_BOOK, "Aufgaben", "ch:done", 3, 30, 150, 500, 1500);
        add(new Category("story", "Geschichtenerzähler", Material.BOOK, "Kapitel", new long[]{1, 3, 6, 9, 12}, p -> {
            Story s = features.get(Story.class);
            if (s == null) return 0;
            int[] pr = s.progress(p.getUniqueId());
            return pr[0] + pr[2];
        }));
    }

    private void stat(String id, String name, Material icon, String unit, ToLongFunction<Player> f, long... goals) {
        add(new Category(id, name, icon, unit, goals, p -> {
            try { return f.applyAsLong(p); } catch (RuntimeException e) { return 0; }
        }));
    }

    private void store(String id, String name, Material icon, String unit, String key, long... goals) {
        add(new Category(id, name, icon, unit, goals, p -> features.store().getLong(p.getUniqueId(), key)));
    }

    private void add(Category c) {
        cats.add(c);
    }

    public List<Category> categories() {
        return cats;
    }

    public int tier(Player p, Category c) {
        return (int) Math.max(0, Math.min(5, features.store().getLong(p.getUniqueId(), "tro:" + c.id())));
    }

    /** Erfolge gesamt (0–115) */
    public int total(java.util.UUID u) {
        int n = 0;
        for (Category c : cats) n += (int) Math.max(0, Math.min(5, features.store().getLong(u, "tro:" + c.id())));
        return n;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> plugin.getServer().getOnlinePlayers().forEach(this::check), 20L * 60, 20L * 120);
    }

    public void check(Player p) {
        if (!features.store().loaded(p.getUniqueId())) return;
        for (Category c : cats) {
            int have = tier(p, c);
            if (have >= 5) continue;
            long v = c.value().applyAsLong(p);
            int reach = 0;
            while (reach < 5 && v >= c.goals()[reach]) reach++;
            if (reach <= have) continue;
            features.store().set(p.getUniqueId(), "tro:" + c.id(), Integer.toString(reach));
            long coins = 0;
            for (int t = have; t < reach; t++) coins += REWARD[t];
            long fc = coins;
            CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), fc));
            String tierName = TIERS[reach - 1];
            p.showTitle(Title.title(Text.mm("<gold>🏆 " + c.name()), Text.mm(tierName + " <gray>freigeschaltet · <gold>+" + String.format(Locale.GERMANY, "%,d", coins))));
            de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
            p.sendMessage(Text.prefixed("<gold>🏆 Erfolg <white>" + c.name() + " <gray>– " + tierName + " <gray>(" + c.goals()[reach - 1] + " " + c.unit() + ")"));
            if (reach == 5) plugin.getServer().broadcast(Text.prefixed("<aqua>💎 " + p.getName() + " hat den Diamant-Erfolg <white>" + c.name() + " <aqua>erreicht!"));
        }
    }

    private static String bar(long v, long goal) {
        int fill = (int) Math.min(10, goal <= 0 ? 10 : v * 10 / goal);
        return "<green>" + "■".repeat(fill) + "<dark_gray>" + "■".repeat(10 - fill);
    }

    private final class TrophyMenu extends Menu {
        TrophyMenu(Player viewer) {
            super(viewer, "<gold><bold>🏆 Erfolge", 6);
        }

        @Override
        protected void build() {
            border();
            item(4, ItemBuilder.of(Material.PAPER).model(6502).name("<gold><bold>Deine Erfolge")
                    .lore("<gray>Freigeschaltet: <white>" + total(viewer.getUniqueId()) + " / " + cats.size() * 5,
                          "", "<gray>Jede Stufe bringt Coins:", "<gray>" + String.join(" <dark_gray>·</dark_gray> ", List.of(TIERS))).build());
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
            for (int i = 0; i < cats.size() && i < slots.length; i++) {
                Category c = cats.get(i);
                int t = tier(viewer, c);
                long v = c.value().applyAsLong(viewer);
                List<String> lore = new ArrayList<>();
                for (int k = 0; k < 5; k++) {
                    boolean done = k < t;
                    lore.add((done ? "<green>✔ " : "<dark_gray>✖ ") + TIERS[k] + " <gray>– " + String.format(Locale.GERMANY, "%,d", c.goals()[k]) + " " + c.unit());
                }
                lore.add("");
                if (t < 5) {
                    lore.add("<gray>Nächstes Ziel: <white>" + String.format(Locale.GERMANY, "%,d", v) + " / " + String.format(Locale.GERMANY, "%,d", c.goals()[t]));
                    lore.add(bar(v, c.goals()[t]));
                } else lore.add("<aqua>💎 Alle Stufen geschafft!");
                ItemBuilder b = t > 0 ? ItemBuilder.of(Material.PAPER).model(6499 + t) : ItemBuilder.of(c.icon());
                item(slots[i], b.name((t > 0 ? TIERS[t - 1] + " " : "<gray>") + "<bold>" + c.name()).lore(lore).build());
            }
            button(48, ItemBuilder.of(Material.GRASS_BLOCK).name("<green>Skyblock-Erfolge").lore("<gray>Phasen, Level & Themen").build(),
                    e -> viewer.performCommand("achievements"));
            button(50, ItemBuilder.of(Material.WRITABLE_BOOK).name("<yellow>Tägliche Aufgaben").build(), e -> viewer.performCommand("challenges"));
            closeButton(49);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "erfolge", List.of("trophaeen", "trophies"), "Erfolge mit Medaillen", (p, a) -> {
            check(p);
            new TrophyMenu(p).open();
        });
    }
}
