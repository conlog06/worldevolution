package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.npc.ModelNpcs;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * 🧳 Fahrender Händler ({@code /haendler}): taucht jede Woche an einer anderen Kutschenstation auf
 * und verkauft 6 seltene Waren – jede nur einmal pro Spieler und Woche.
 */
public final class Merchant implements Feature, Listener {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final String[] DEFAULT_POOL = {"NAME_TAG;1;3000", "SADDLE;1;2500", "TOTEM_OF_UNDYING;1;40000", "HEART_OF_THE_SEA;1;35000",
            "NAUTILUS_SHELL;4;8000", "ENCHANTED_GOLDEN_APPLE;1;60000", "SHULKER_SHELL;2;30000", "NETHERITE_SCRAP;1;25000",
            "EXPERIENCE_BOTTLE;32;6000", "TRIDENT;1;45000", "MUSIC_DISC_PIGSTEP;1;12000", "SNIFFER_EGG;1;20000", "GOAT_HORN;1;5000",
            "SPONGE;8;9000", "DRAGON_BREATH;4;7000", "ECHO_SHARD;2;15000", "DIAMOND;8;9000", "AMETHYST_SHARD;32;3000", "TURTLE_EGG;2;6000",
            "WITHER_SKELETON_SKULL;1;30000"};

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey key;
    private String where = "";

    public Merchant(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.key = new NamespacedKey(plugin, "merchant");
    }

    private static String week() {
        LocalDate d = LocalDate.now(ZONE);
        return d.get(IsoFields.WEEK_BASED_YEAR) + "w" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    private record Offer(int index, Material mat, int amount, long price) {}

    private List<Offer> offers() {
        List<String> pool = plugin.getConfig().getStringList("merchant.pool");
        if (pool.isEmpty()) pool = List.of(DEFAULT_POOL);
        List<String> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled, new Random(week().hashCode() * 7L + 11));
        List<Offer> l = new ArrayList<>();
        for (String s : shuffled) {
            if (l.size() >= 6) break;
            String[] p = s.split(";");
            Material m = Material.matchMaterial(p[0]);
            if (m == null || !m.isItem()) continue;
            try { l.add(new Offer(l.size(), m, Integer.parseInt(p[1]), Long.parseLong(p[2]))); } catch (RuntimeException ignored) { }
        }
        return l;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::place, 20L * 20, 20L * 60 * 10);
    }

    private void place() {
        Hub hub = features.get(Hub.class);
        FastTravel ft = features.get(FastTravel.class);
        if (hub == null || !hub.active() || ft == null) return;
        String w = week();
        if (w.equals(where)) return;
        List<String[]> st = ft.stationList();
        if (st.isEmpty()) return;
        String[] s = st.get(new Random(w.hashCode()).nextInt(st.size()));
        World world = hub.world();
        double x = Double.parseDouble(s[1]) + 4, z = Double.parseDouble(s[2]) + 4;
        Location l = new Location(world, x, world.getHighestBlockYAt((int) Math.floor(x), (int) Math.floor(z)) + 1, z);
        ModelNpcs.register("merchant", l, "npc_shop", "<gold><bold>🧳 Fahrender Händler</bold>\n<gray>nur diese Woche\n<yellow>» Rechtsklick «",
                hit -> hit.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1));
        boolean announce = !where.isBlank();
        where = w;
        features.store().setGlobal("merchant:where", s[0]);
        if (announce) plugin.getServer().broadcast(Text.prefixed("<gold>🧳 Der <bold>fahrende Händler</bold> ist da – diese Woche bei <white>" + s[0] + "<gold>! <gray>/haendler"));
    }

    public void disable() {
        ModelNpcs.unregister("merchant");
    }

    @EventHandler
    public void onClick(PlayerInteractEntityEvent e) {
        if (!e.getRightClicked().getPersistentDataContainer().has(key)) return;
        e.setCancelled(true);
        new Shop(e.getPlayer()).open();
    }

    private final class Shop extends Menu {
        Shop(Player viewer) {
            super(viewer, "<gold><bold>🧳 Fahrender Händler", 4);
        }

        @Override
        protected void build() {
            border();
            int[] slots = {10, 11, 12, 14, 15, 16};
            for (Offer o : offers()) {
                String k = "merchant:" + week() + ":" + o.index();
                boolean bought = "1".equals(features.store().get(viewer.getUniqueId(), k, "0"));
                button(slots[o.index()], ItemBuilder.of(bought ? Material.BARRIER : o.mat()).amount(o.amount())
                        .name((bought ? "<gray>" : "<gold>") + o.amount() + "× " + nice(o.mat()))
                        .lore(bought ? "<gray>Diese Woche schon gekauft" : "<gray>Preis: <gold>" + String.format(Locale.GERMANY, "%,d", o.price()) + " Coins",
                              "<dark_gray>einmal pro Woche", "", bought ? "" : "<primary>▶ Kaufen").build(), e -> {
                    if (bought) return;
                    var eco = CrafterAPI.economy().orElse(null);
                    if (eco == null || !eco.has(viewer.getUniqueId(), o.price())) { viewer.sendMessage(Text.prefixed("<error>Nicht genug Coins.")); return; }
                    eco.withdraw(viewer.getUniqueId(), o.price());
                    features.store().set(viewer.getUniqueId(), k, "1");
                    viewer.getInventory().addItem(new ItemStack(o.mat(), o.amount())).values().forEach(x -> viewer.getWorld().dropItemNaturally(viewer.getLocation(), x));
                    de.crafterteam.core.gui.Sfx.play(viewer, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
                    refresh();
                });
            }
            item(31, ItemBuilder.of(Material.CLOCK).name("<gray>Neue Ware & neuer Ort jeden Montag").build());
            fill();
        }
    }

    private static String nice(Material m) {
        String s = m.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "haendler", List.of("händler", "merchant", "wanderhaendler"), "Wo ist der fahrende Händler?", (p, a) -> {
            String at = features.store().global("merchant:where", "");
            if (at.isBlank()) p.sendMessage(Text.prefixed("<gray>Der fahrende Händler ist gerade unterwegs."));
            else p.sendMessage(Text.prefixed("<gold>🧳 Der fahrende Händler steht diese Woche bei der Kutschenstation <white>" + at
                    + "<gold>. <click:run_command:'/reise'><aqua>[Kutsche]</aqua></click>"));
        });
    }
}
