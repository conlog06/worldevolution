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
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 🏛 Museum ({@code /museum}): seltene Items spenden (sie werden verbraucht), Sammlungswert steigt, Rangliste & Belohnungen.
 * Admins stellen mit {@code /museum podest <1-9>} Podeste in der Stadt auf – dort schweben die besten Stücke der Top-Sammler.
 * Store: {@code museum:items} (kommagetrennt), global {@code museum:top:<uuid>} = wert;bestes Stück, {@code museum:podest:<n>} = welt;x;y;z
 */
public final class Museum implements Feature {

    private record Piece(String id, Material material, String custom, int value) {}

    private static final List<Piece> PIECES = new ArrayList<>();

    private static void v(Material m, int value) { PIECES.add(new Piece(m.name().toLowerCase(Locale.ROOT), m, null, value)); }

    private static void c(String id, int value) { PIECES.add(new Piece(id, null, id, value)); }

    static {
        v(Material.DIAMOND_BLOCK, 5); v(Material.EMERALD_BLOCK, 5); v(Material.NETHERITE_INGOT, 15); v(Material.NETHERITE_BLOCK, 100);
        v(Material.TOTEM_OF_UNDYING, 15); v(Material.TRIDENT, 20); v(Material.ELYTRA, 60); v(Material.NETHER_STAR, 40);
        v(Material.BEACON, 50); v(Material.CONDUIT, 40); v(Material.HEART_OF_THE_SEA, 20); v(Material.DRAGON_HEAD, 40);
        v(Material.DRAGON_EGG, 150); v(Material.HEAVY_CORE, 50); v(Material.ENCHANTED_GOLDEN_APPLE, 35); v(Material.WITHER_SKELETON_SKULL, 20);
        v(Material.SHULKER_SHELL, 10); v(Material.SPONGE, 8); v(Material.ECHO_SHARD, 12); v(Material.RECOVERY_COMPASS, 25);
        v(Material.SNIFFER_EGG, 25); v(Material.TURTLE_HELMET, 10); v(Material.MUSIC_DISC_PIGSTEP, 25); v(Material.MUSIC_DISC_OTHERSIDE, 25);
        v(Material.MUSIC_DISC_RELIC, 20); v(Material.GOAT_HORN, 8); v(Material.CREEPER_HEAD, 25); v(Material.ANCIENT_DEBRIS, 12);
        c("himmelskristall", 20); c("sternenstaub", 10); c("wolkenwolle", 8); c("siegelfragment", 10);
        c("bosssiegel", 50); c("dungeonschluessel_silber", 25); c("dungeonschluessel_gold", 45); c("weihnachtsmuetze", 30);
    }

    private static final int[] GOALS = {5, 10, 20, 30, 36};
    private static final long[] COINS = {2_000, 6_000, 20_000, 60_000, 150_000};

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<Integer, List<Entity>> shown = new HashMap<>();
    private final Map<Integer, String> state = new HashMap<>();

    public Museum(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        PIECES.removeIf(p -> p.custom() != null && !plugin.customItems().ids().contains(p.custom())
                && !Set.of("himmelskristall", "sternenstaub", "wolkenwolle", "siegelfragment", "bosssiegel", "dungeonschluessel_silber", "dungeonschluessel_gold", "weihnachtsmuetze").contains(p.custom()));
    }

    private ItemStack icon(Piece p) {
        if (p.material() != null) return new ItemStack(p.material());
        ItemStack it = plugin.customItems().create(p.custom());
        return it == null ? new ItemStack(Material.BARRIER) : it;
    }

    private static Piece piece(String id) {
        return PIECES.stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
    }

    private Set<String> owned(UUID u) {
        Set<String> s = new LinkedHashSet<>(Arrays.asList(features.store().get(u, "museum:items", "").split(",")));
        s.remove("");
        return s;
    }

    private boolean matches(ItemStack it, Piece p) {
        if (it == null || it.getType().isAir()) return false;
        String id = plugin.customItems().idOf(it);
        return p.custom() != null ? p.custom().equals(id) : id == null && it.getType() == p.material();
    }

    private void donate(Player pl, Piece p) {
        UUID u = pl.getUniqueId();
        if (!features.store().loaded(u)) return;
        Set<String> own = owned(u);
        if (own.contains(p.id())) return;
        ItemStack found = null;
        // zuletzt gefundenes unverzaubertes Exemplar bevorzugen, damit keine guten Sachen verloren gehen
        for (ItemStack it : pl.getInventory().getStorageContents())
            if (matches(it, p) && (found == null || !found.getEnchantments().isEmpty())) found = it;
        if (found == null) { pl.sendMessage(Text.prefixed("<error>Dieses Stück hast du nicht im Inventar.")); return; }
        if (!found.getEnchantments().isEmpty()) { pl.sendMessage(Text.prefixed("<error>Dein Exemplar ist verzaubert. Bring ein unverzaubertes mit.")); return; }
        found.setAmount(found.getAmount() - 1);
        int before = own.size();
        own.add(p.id());
        features.store().set(u, "museum:items", String.join(",", own));
        int value = 0;
        Piece best = p;
        for (String s : own) {
            Piece x = piece(s);
            if (x == null) continue;
            value += x.value();
            if (x.value() > best.value()) best = x;
        }
        features.store().set(u, "museum:value", String.valueOf(value));
        features.store().setGlobal("museum:top:" + u, value + ";" + best.id());
        pl.sendMessage(Text.prefixed("<success>🏛 Danke für deine Spende!</success> <gray>Sammlungswert:</gray> <gold>" + value));
        de.crafterteam.core.gui.Sfx.play(pl, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
        for (int i = 0; i < GOALS.length; i++) {
            if (before >= GOALS[i] || own.size() < GOALS[i]) continue;
            long coins = COINS[i];
            CrafterAPI.economy().ifPresent(e -> e.deposit(u, coins));
            pl.sendMessage(Text.prefixed("<gold>🏛 Sammlung gewachsen:</gold> <white>" + GOALS[i] + "</white> <gray>Stücke</gray> <gold>+" + String.format("%,d", coins) + " ⛁"));
        }
    }

    private List<Map.Entry<UUID, String[]>> top() {
        List<Map.Entry<UUID, String[]>> l = new ArrayList<>();
        features.store().globalsWithPrefix("museum:top:").forEach((k, v) -> l.add(Map.entry(UUID.fromString(k.substring(11)), v.split(";"))));
        l.sort((a, b) -> Integer.compare(Integer.parseInt(b.getValue()[0]), Integer.parseInt(a.getValue()[0])));
        return l;
    }

    /* ── Podeste in der Stadt ── */

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::podests, 20L * 30, 20L * 20);
    }

    private void podests() {
        var spots = features.store().globalsWithPrefix("museum:podest:");
        if (spots.isEmpty()) return;
        var top = top();
        for (var en : spots.entrySet()) {
            int n = Integer.parseInt(en.getKey().substring(14));
            List<Entity> cur = shown.getOrDefault(n, Collections.emptyList());
            if (en.getValue().isBlank()) { clear(n); continue; }
            String[] v = en.getValue().split(";");
            World w = plugin.getServer().getWorld(v[0]);
            if (w == null) continue;
            Location l = new Location(w, Double.parseDouble(v[1]), Double.parseDouble(v[2]), Double.parseDouble(v[3]));
            if (!w.isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) continue;
            var t = n <= top.size() ? top.get(n - 1) : null;
            String want = en.getValue() + (t == null ? "" : t.getKey() + String.join(";", t.getValue()));
            if (want.equals(state.get(n)) && !cur.isEmpty() && cur.stream().allMatch(Entity::isValid)) continue;
            clear(n);
            Piece p = t == null ? null : piece(t.getValue()[1]);
            String name = t == null ? null : plugin.getServer().getOfflinePlayer(t.getKey()).getName();
            List<Entity> out = new ArrayList<>();
            out.add(w.spawn(l.clone().add(0, 1.6, 0), ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemStack(p == null ? new ItemStack(Material.GLASS) : icon(p));
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                d.setBillboard(Display.Billboard.VERTICAL);
            }));
            out.add(w.spawn(l.clone().add(0, 2.4, 0), TextDisplay.class, d -> {
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.VERTICAL);
                d.text(Text.mm("<gold><bold>#" + n + "</bold></gold> " + (t == null ? "<gray>Noch frei</gray> <yellow>/museum" : "<white>" + name + "</white>\n<gray>Sammlungswert:</gray> <gold>" + t.getValue()[0])));
            }));
            shown.put(n, out);
            state.put(n, want);
        }
    }

    private void clear(int n) {
        List<Entity> l = shown.remove(n);
        if (l != null) l.forEach(Entity::remove);
        state.remove(n);
    }

    @Override
    public void disable() {
        List.copyOf(shown.keySet()).forEach(this::clear);
    }

    private final class View extends Menu {
        View(Player p) { super(p, "<gold><bold>🏛 Museum", 6); }

        @Override
        protected void build() {
            Set<String> own = owned(viewer.getUniqueId());
            for (int i = 0; i < PIECES.size() && i < 36; i++) {
                Piece p = PIECES.get(i);
                boolean has = own.contains(p.id());
                ItemStack it = icon(p);
                var lore = new ArrayList<net.kyori.adventure.text.Component>();
                lore.add(Text.item("<gray>Sammlungswert:</gray> <gold>" + p.value()));
                lore.add(Text.item(has ? "<green>✔ Ausgestellt" : "<yellow>▶ Spenden"));
                if (!has) lore.add(Text.item("<dark_gray>Das Item wird dabei verbraucht."));
                it.lore(lore);
                var meta = it.getItemMeta();
                meta.setEnchantmentGlintOverride(has);
                it.setItemMeta(meta);
                button(9 + i, it, e -> { if (!has) { donate(viewer, p); refresh(); } });
            }
            item(4, ItemBuilder.of(Material.CHISELED_BOOKSHELF).name("<gold>Deine Sammlung:</gold> <white>" + own.size() + " / " + PIECES.size())
                    .lore("<gray>Sammlungswert:</gray> <gold>" + features.store().getLong(viewer.getUniqueId(), "museum:value")).build());
            List<String> rank = new ArrayList<>();
            var top = top();
            for (int i = 0; i < Math.min(10, top.size()); i++)
                rank.add("<gold>#" + (i + 1) + "</gold> <white>" + plugin.getServer().getOfflinePlayer(top.get(i).getKey()).getName() + "</white> <gray>" + top.get(i).getValue()[0]);
            item(47, ItemBuilder.of(Material.GOLDEN_HELMET).name("<gold>Beste Sammler").lore(rank.isEmpty() ? List.of("<gray>Noch niemand") : rank).build());
            closeButton(49);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "museum", List.of("ausstellung"), "Museum: seltene Items spenden & Rangliste", (p, a) -> {
            if (a.length > 0 && a[0].equalsIgnoreCase("podest") && p.hasPermission("crafterteam.museum.admin")) {
                int n = a.length > 1 && a[1].matches("[1-9]") ? Integer.parseInt(a[1]) : 0;
                if (n == 0) { p.sendMessage(Text.prefixed("<gray>/museum podest <1-9> [weg]")); return; }
                boolean del = a.length > 2 && a[2].equalsIgnoreCase("weg");
                Location l = p.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
                features.store().setGlobal("museum:podest:" + n, del ? "" : l.getWorld().getName() + ";" + l.getX() + ";" + l.getY() + ";" + l.getZ());
                clear(n);
                podests();
                p.sendMessage(Text.prefixed(del ? "<gray>Podest entfernt." : "<success>🏛 Podest gesetzt."));
                return;
            }
            new View(p).open();
        });
    }
}
