package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.npc.BossManager;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 🎄 Saison-Events – zuerst Weihnachten (config {@code events.christmas}):
 * <ul>
 *   <li>{@code /advent} – Adventskalender: 24 Türchen, jeden Tag eins (Tag 24 = großes Geschenk)</li>
 *   <li>🎁 Geschenke erscheinen regelmäßig in Farmwelten, Aether & Stadt – anklicken = Lebkuchen & Überraschungen</li>
 *   <li>🍪 Lebkuchen = Event-Währung → {@code /eventshop} (Weihnachtsmütze, Schneeballkanone, Keys, Kristalle)</li>
 *   <li>❄ Frostkönig-Boss (Boss-Typ mit {@code season: christmas}) nur während des Events</li>
 *   <li>Schneeflocken in der Stadt, Gruß beim Join</li>
 * </ul>
 */
public final class SeasonEvents implements Feature, Listener {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private final GameplayPlugin plugin;
    private final Features features;
    private final NamespacedKey presentKey;
    private final Map<UUID, Long> presents = new ConcurrentHashMap<>(); // Interaction-UUID → Ablauf
    private final Map<UUID, Long> cannonCooldown = new ConcurrentHashMap<>();

    public SeasonEvents(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.presentKey = new NamespacedKey(plugin, "present");
        var items = plugin.customItems();
        items.register("geschenk", () -> items.tag(ItemBuilder.of(Material.PAPER).model(1010)
                .name("<red><bold>🎁 Geschenk</bold></red>").lore("<gray>Rechtsklick zum Auspacken!").build(), "geschenk"));
        items.register("lebkuchen", () -> items.tag(ItemBuilder.of(Material.COOKIE).model(1011)
                .name("<gold>🍪 Lebkuchen").lore("<gray>Event-Währung – Rechtsklick zum Einzahlen", "<gray>/eventshop").build(), "lebkuchen"));
        items.register("weihnachtsmuetze", () -> items.tag(ItemBuilder.of(Material.LEATHER_HELMET).model(1012)
                .name("<red><bold>🎅 Weihnachtsmütze</bold></red>").lore("<gray>Ho ho ho!", "<dark_gray>Event 2026").build(), "weihnachtsmuetze"));
        items.register("schneeballkanone", () -> items.tag(ItemBuilder.of(Material.SNOWBALL).model(1013)
                .name("<aqua><bold>❄ Schneeballkanone</bold></aqua>")
                .lore("<gray>Rechtsklick <dark_gray>» <white>Schneeball-Salve", "<gray>Cooldown <dark_gray>» <white>3s").glow(true).build(), "schneeballkanone"));
    }

    /* ── Zeitraum ─────────────────────────────────── */

    public boolean christmas() {
        if (!plugin.getConfig().getBoolean("events.christmas.enabled", true)) return false;
        MonthDay today = MonthDay.now(ZONE);
        MonthDay from = MonthDay.parse("--" + plugin.getConfig().getString("events.christmas.from", "12-01"));
        MonthDay to = MonthDay.parse("--" + plugin.getConfig().getString("events.christmas.to", "12-31"));
        return !today.isBefore(from) && !today.isAfter(to);
    }

    private Store store() {
        return features.store();
    }

    public long lebkuchen(UUID uuid) {
        return store().getLong(uuid, "lebkuchen");
    }

    public void addLebkuchen(Player p, long n) {
        long v = store().add(p.getUniqueId(), "lebkuchen", n);
        p.sendActionBar(Text.mm("<gold>+" + n + " 🍪 Lebkuchen <dark_gray>(" + v + ")"));
    }

    /* ── Start ────────────────────────────────────── */

    @Override
    public void enable() {
        BossManager.setSeasonActive("christmas", christmas());
        long interval = 20L * 60 * Math.max(1, plugin.getConfig().getLong("events.christmas.present-interval-minutes", 5));
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            BossManager.setSeasonActive("christmas", christmas());
            if (christmas()) spawnPresents();
        }, 600L, interval);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 40L, 40L);
    }

    @Override
    public void onLoaded(Player player) {
        if (!christmas()) return;
        int day = LocalDate.now(ZONE).getDayOfMonth();
        player.sendMessage(Text.prefixed("<red>🎄 <white>Frohe Weihnachten! <gray>Öffne dein Türchen: <primary>/advent"
                + (day <= 24 && !opened(player, day) ? " <gold>(Tag " + day + " wartet!)" : "")));
    }

    private void tick() {
        long now = System.currentTimeMillis();
        presents.entrySet().removeIf(e -> {
            if (e.getValue() > now) return false;
            Entity i = plugin.getServer().getEntity(e.getKey());
            if (i != null) removePresent(i);
            return true;
        });
        if (!christmas() || plugin.cityWorld() == null) return;
        for (Player p : plugin.cityWorld().getPlayers()) {
            p.spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(0, 6, 0), 12, 8, 2, 8, 0);
        }
    }

    /* ── Geschenke ────────────────────────────────── */

    private void spawnPresents() {
        List<Player> candidates = new ArrayList<>();
        for (World w : new World[]{plugin.wildWorld(), plugin.aetherWorld(), plugin.cityWorld(), plugin.wildNether()}) {
            if (w != null) candidates.addAll(w.getPlayers());
        }
        if (candidates.isEmpty()) return;
        var rng = ThreadLocalRandom.current();
        int count = Math.min(candidates.size() * 2, plugin.getConfig().getInt("events.christmas.presents-per-wave", 8));
        for (int i = 0; i < count; i++) {
            Player near = candidates.get(rng.nextInt(candidates.size()));
            Location base = near.getLocation();
            int x = base.getBlockX() + rng.nextInt(-20, 21), z = base.getBlockZ() + rng.nextInt(-20, 21);
            World w = base.getWorld();
            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
            int y = w.getHighestBlockYAt(x, z);
            if (y <= w.getMinHeight() + 1 || Math.abs(y - base.getBlockY()) > 30) continue;
            spawnPresent(new Location(w, x + 0.5, y + 1, z + 0.5));
        }
        candidates.forEach(p -> p.sendActionBar(Text.mm("<red>🎁 <white>Neue Geschenke sind in der Nähe aufgetaucht!")));
    }

    private void spawnPresent(Location loc) {
        ItemDisplay display = loc.getWorld().spawn(loc.clone().add(0, 0.45, 0), ItemDisplay.class, d -> {
            d.setItemStack(plugin.customItems().create("geschenk"));
            d.setBillboard(Display.Billboard.FIXED);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
            d.setGlowing(true);
            d.setPersistent(false);
        });
        Interaction hit = loc.getWorld().spawn(loc, Interaction.class, it -> {
            it.setInteractionWidth(0.9f);
            it.setInteractionHeight(0.9f);
            it.setPersistent(false);
            it.getPersistentDataContainer().set(presentKey, PersistentDataType.STRING, display.getUniqueId().toString());
        });
        presents.put(hit.getUniqueId(), System.currentTimeMillis() + 3 * 60_000);
    }

    private void removePresent(Entity interaction) {
        String displayId = interaction.getPersistentDataContainer().get(presentKey, PersistentDataType.STRING);
        if (displayId != null) {
            Entity d = plugin.getServer().getEntity(UUID.fromString(displayId));
            if (d != null) d.remove();
        }
        interaction.remove();
    }

    @EventHandler
    public void onPresent(PlayerInteractEntityEvent event) {
        Entity e = event.getRightClicked();
        if (!(e instanceof Interaction) || !e.getPersistentDataContainer().has(presentKey)) return;
        event.setCancelled(true);
        presents.remove(e.getUniqueId());
        Location at = e.getLocation();
        removePresent(e);
        unwrap(event.getPlayer(), at);
    }

    private void unwrap(Player p, Location at) {
        var rng = ThreadLocalRandom.current();
        p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, at.clone().add(0, 0.5, 0), 25, 0.3, 0.3, 0.3, 0.2);
        p.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"), Sound.Source.PLAYER, 0.7f, 1.6f));
        addLebkuchen(p, rng.nextInt(3, 9));
        int r = rng.nextInt(100);
        if (r < 30) {
            long coins = rng.nextLong(500, 3001);
            CrafterAPI.economy().ifPresent(eco -> eco.deposit(p.getUniqueId(), coins));
            p.sendMessage(Text.prefixed("<red>🎁 <gray>Im Geschenk: <white>" + coins + " Coins"));
        } else if (r < 40) {
            plugin.boosters().addCrystals(p.getUniqueId(), 3);
            p.sendMessage(Text.prefixed("<red>🎁 <gray>Im Geschenk: <light_purple>3 Kristalle"));
        } else if (r < 45) {
            var crate = plugin.crates().byId("epic");
            if (crate != null) plugin.crates().giveKey(p, crate, 1);
            p.sendMessage(Text.prefixed("<red>🎁 <gray>Im Geschenk: <white>Epic-Key!"));
        } else if (r < 47) {
            plugin.customItems().give(p, "schneeballkanone", 1);
            p.sendMessage(Text.prefixed("<red>🎁 <gray>Im Geschenk: <aqua>Schneeballkanone!"));
        }
        store().add(p.getUniqueId(), "presents", 1);
        ClanWars cw = features.get(ClanWars.class);
        if (cw != null) cw.addPoints(p, 5, "Geschenk");
    }

    /* ── Adventskalender ──────────────────────────── */

    private String doorKey(int day) {
        return "advent:" + LocalDate.now(ZONE).getYear() + ":" + day;
    }

    private boolean opened(Player p, int day) {
        return "1".equals(store().get(p.getUniqueId(), doorKey(day), "0"));
    }

    private void openDoor(Player p, int day) {
        store().set(p.getUniqueId(), doorKey(day), "1");
        long coins = day == 24 ? 100_000 : 1_000L * day;
        CrafterAPI.economy().ifPresent(eco -> eco.deposit(p.getUniqueId(), coins));
        plugin.boosters().addCrystals(p.getUniqueId(), day == 24 ? 50 : 2);
        addLebkuchen(p, day == 24 ? 100 : 5);
        String extra = "";
        if (day == 24) {
            var crate = plugin.crates().byId("mythic");
            if (crate != null) plugin.crates().giveKey(p, crate, 3);
            plugin.customItems().give(p, "weihnachtsmuetze", 1);
            extra = ", <white>3 Mythic-Keys & Weihnachtsmütze";
        } else if (day % 6 == 0) {
            var crate = plugin.crates().byId("mythic");
            if (crate != null) plugin.crates().giveKey(p, crate, 1);
            extra = ", <white>Mythic-Key";
        } else if (day % 3 == 0) {
            var crate = plugin.crates().byId("epic");
            if (crate != null) plugin.crates().giveKey(p, crate, 1);
            extra = ", <white>Epic-Key";
        }
        p.playSound(Sound.sound(Key.key("minecraft", "block.note_block.bell"), Sound.Source.PLAYER, 1f, 1.2f));
        p.sendMessage(Text.prefixed("<red>🎄 Türchen " + day + ": <white>" + String.format("%,d", coins) + " Coins<gray>, "
                + (day == 24 ? 50 : 2) + " Kristalle, " + (day == 24 ? 100 : 5) + " Lebkuchen" + extra));
    }

    private final class AdventMenu extends Menu {
        AdventMenu(Player viewer) {
            super(viewer, "<red><bold>🎄 Adventskalender</bold></red>", 5);
        }

        @Override
        protected void build() {
            border();
            LocalDate now = LocalDate.now(ZONE);
            int today = now.getMonthValue() == 12 ? now.getDayOfMonth() : 0;
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39};
            for (int day = 1; day <= 24; day++) {
                final int d = day;
                boolean open = opened(viewer, day);
                Material m = open ? Material.MINECART : day == today ? Material.CHEST : day < today ? Material.BARRIER
                        : day == 24 ? Material.ENDER_CHEST : Material.RED_STAINED_GLASS_PANE;
                String state = open ? "<success>✔ Geöffnet" : day == today ? "<gold>▶ Heute – klicken!"
                        : day < today ? "<dark_gray>verpasst" : "<gray>🔒 ab dem " + day + ". Dezember";
                button(slots[day - 1], ItemBuilder.of(m).amount(day)
                        .name((day == 24 ? "<gold><bold>" : "<white>") + "Türchen " + day)
                        .lore(state).glow(day == today && !open).build(), e -> {
                    if (d != today || opened(viewer, d)) return;
                    openDoor(viewer, d);
                    open();
                });
            }
            fill();
        }
    }

    /* ── Event-Shop ───────────────────────────────── */

    private record Offer(String name, Material icon, long price, java.util.function.Consumer<Player> give) {}

    private List<Offer> offers() {
        return List.of(
                new Offer("<red>🎅 Weihnachtsmütze", Material.LEATHER_HELMET, 60, p -> plugin.customItems().give(p, "weihnachtsmuetze", 1)),
                new Offer("<aqua>❄ Schneeballkanone", Material.SNOWBALL, 40, p -> plugin.customItems().give(p, "schneeballkanone", 1)),
                new Offer("<light_purple>10 Kristalle", Material.AMETHYST_SHARD, 25, p -> plugin.boosters().addCrystals(p.getUniqueId(), 10)),
                new Offer("<white>Epic-Key", Material.TRIPWIRE_HOOK, 30, p -> key(p, "epic")),
                new Offer("<gold>Mythic-Key", Material.TRIPWIRE_HOOK, 80, p -> key(p, "mythic")),
                new Offer("<light_purple>🔮 2× Siegel-Fragment", Material.AMETHYST_SHARD, 50, p -> plugin.customItems().give(p, "siegelfragment", 2)),
                new Offer("<white>10.000 Coins", Material.GOLD_INGOT, 20, p -> CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), 10_000))));
    }

    private void key(Player p, String id) {
        var crate = plugin.crates().byId(id);
        if (crate != null) plugin.crates().giveKey(p, crate, 1);
    }

    private final class ShopMenu extends Menu {
        ShopMenu(Player viewer) {
            super(viewer, "<gold><bold>🍪 Event-Shop</bold></gold>", 3);
        }

        @Override
        protected void build() {
            border();
            int[] slots = {10, 11, 12, 13, 14, 15, 16};
            List<Offer> list = offers();
            for (int i = 0; i < list.size() && i < slots.length; i++) {
                Offer o = list.get(i);
                button(slots[i], ItemBuilder.of(o.icon()).name(o.name())
                        .lore("<gray>Preis <dark_gray>» <gold>" + o.price() + " 🍪", "",
                              "<gray>Du hast <gold>" + lebkuchen(viewer.getUniqueId()) + " 🍪", "<primary>▶ Klicke zum Kaufen").build(), e -> {
                    if (lebkuchen(viewer.getUniqueId()) < o.price()) {
                        viewer.sendMessage(Text.prefixed("<error>Nicht genug Lebkuchen."));
                        return;
                    }
                    store().add(viewer.getUniqueId(), "lebkuchen", -o.price());
                    o.give().accept(viewer);
                    viewer.sendMessage(Text.prefixed("<success>Gekauft: " + o.name()));
                    open();
                });
            }
            fill();
        }
    }

    /* ── Items ────────────────────────────────────── */

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = event.getPlayer();
        String id = plugin.customItems().idOf(event.getItem());
        if (id == null) return;
        switch (id) {
            case "lebkuchen" -> {
                event.setCancelled(true);
                int n = event.getItem().getAmount();
                event.getItem().setAmount(0);
                addLebkuchen(p, n);
            }
            case "geschenk" -> {
                event.setCancelled(true);
                event.getItem().setAmount(event.getItem().getAmount() - 1);
                unwrap(p, p.getLocation());
            }
            case "schneeballkanone" -> {
                event.setCancelled(true);
                long now = System.currentTimeMillis();
                if (now - cannonCooldown.getOrDefault(p.getUniqueId(), 0L) < 3000) return;
                cannonCooldown.put(p.getUniqueId(), now);
                for (int i = 0; i < 6; i++) {
                    final int n = i;
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                        Snowball s = p.launchProjectile(Snowball.class);
                        s.setVelocity(s.getVelocity().multiply(1.6).add(new org.bukkit.util.Vector(
                                ThreadLocalRandom.current().nextDouble(-0.08, 0.08), 0.05, ThreadLocalRandom.current().nextDouble(-0.08, 0.08))));
                    }, n * 2L);
                }
                p.playSound(Sound.sound(Key.key("minecraft", "entity.snowball.throw"), Sound.Source.PLAYER, 1f, 0.7f));
            }
            default -> { }
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "advent", List.of("adventskalender"), "Adventskalender (Weihnachts-Event)", (p, a) -> {
            if (!christmas()) {
                p.sendMessage(Text.prefixed("<gray>Der Adventskalender öffnet am 1. Dezember."));
                return;
            }
            new AdventMenu(p).open();
        });
        Cmd.player(r, "eventshop", List.of("lebkuchen"), "Event-Shop (Lebkuchen)", (p, a) -> {
            if (!christmas()) {
                p.sendMessage(Text.prefixed("<gray>Gerade läuft kein Event."));
                return;
            }
            new ShopMenu(p).open();
        });
    }
}
