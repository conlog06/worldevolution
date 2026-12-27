package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 🐾 Haustiere: schweben neben dir (Display-Entities, kein KI-Aufwand) und geben einen kleinen Bonus. */
public final class Pets implements Feature, Listener {

    /** Für das Sammelbuch: [key, Name, Material] */
    public static java.util.List<String[]> catalog() {
        java.util.List<String[]> l = new java.util.ArrayList<>();
        for (Pet p : Pet.values()) l.add(new String[]{p.name().toLowerCase(), p.label, p.icon.name()});
        return l;
    }

    private enum Pet {
        BIENE("Bienchen", Material.HONEYCOMB, "<yellow>", "Regeneration", PotionEffectType.REGENERATION, 0, 25_000, 0),
        FUCHS("Fuchs", Material.SWEET_BERRIES, "<#ff8c32>", "Tempo I", PotionEffectType.SPEED, 0, 40_000, 0),
        AXOLOTL("Axolotl", Material.TROPICAL_FISH, "<light_purple>", "Unterwasseratmung", PotionEffectType.WATER_BREATHING, 0, 30_000, 0),
        WOLKENGEIST("Wolkengeist", Material.WHITE_WOOL, "<white>", "Sprungkraft I", PotionEffectType.JUMP_BOOST, 0, 0, 60),
        PHOENIX("Phönix", Material.BLAZE_POWDER, "<gold>", "Feuerresistenz", PotionEffectType.FIRE_RESISTANCE, 0, 0, 120),
        DRACHE("Drache", Material.DRAGON_HEAD, "<dark_purple>", "Stärke I", PotionEffectType.STRENGTH, 0, 0, 300);

        final String label, color, perk;
        final Material icon;
        /** custom_model_data der 3D-Modelle (Frame 1 = +1) */
        int model() { return 3001 + ordinal() * 2; }
        boolean flies() { return this != FUCHS && this != AXOLOTL; }
        final PotionEffectType effect;
        final int amplifier;
        final long coins, crystals;

        Pet(String label, Material icon, String color, String perk, PotionEffectType effect, int amplifier, long coins, long crystals) {
            this.label = label; this.icon = icon; this.color = color; this.perk = perk; this.effect = effect;
            this.amplifier = amplifier; this.coins = coins; this.crystals = crystals;
        }
    }

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<UUID, ItemDisplay> shown = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> frames = new ConcurrentHashMap<>();
    private int tick;

    public Pets(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private boolean owns(UUID u, Pet p) {
        return "1".equals(features.store().get(u, "pet:" + p.name().toLowerCase(), "0"));
    }

    /** Haustier-Level 1–10 aus Begleit-Minuten (Level n braucht n²·10 Minuten) */
    private int level(UUID u, Pet pet) {
        long xp = features.store().getLong(u, "pet:xp:" + pet.name().toLowerCase());
        return (int) Math.max(1, Math.min(10, Math.floor(Math.sqrt(xp / 10.0)) + 1));
    }

    private Pet active(UUID u) {
        String id = features.store().get(u, "pet:active", "");
        for (Pet p : Pet.values()) if (p.name().equalsIgnoreCase(id) && owns(u, p)) return p;
        return null;
    }

    private final Map<Integer, ItemStack> icons = new ConcurrentHashMap<>();
    /** welches Haustier gerade angezeigt wird (statt jedes Mal das Item auszulesen) */
    private final Map<UUID, Pet> current = new ConcurrentHashMap<>();

    /** Haustier-Item mit 3D-Modell aus dem Ressourcenpaket (ohne Pack: das normale Symbol). */
    private ItemStack petItem(Pet pet, int frame) {
        return icons.computeIfAbsent(pet.model() + frame, k -> ItemBuilder.of(Material.PAPER).model(k).name(pet.color + pet.label).build());
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::follow, 20L, 2L);
    }

    private void follow() {
        tick++;
        float yawOffset = (float) plugin.getConfig().getDouble("npcs.model-yaw-offset", 0);
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Pet pet = features.store().loaded(p.getUniqueId()) ? active(p.getUniqueId()) : null;
            ItemDisplay d = shown.get(p.getUniqueId());
            if (pet == null || p.isInvisible() || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                if (d != null) { d.remove(); shown.remove(p.getUniqueId()); }
                continue;
            }
            Location base = p.getLocation();
            org.bukkit.util.Vector dir = base.getDirection().setY(0);
            if (dir.lengthSquared() < 1e-4) dir = new Vector(0, 0, 1);
            dir.normalize();
            Vector side = dir.clone().crossProduct(new Vector(0, 1, 0)).multiply(pet.flies() ? 0.9 : 1.1);
            double height = pet.flies() ? 1.45 + Math.sin((tick + p.getEntityId()) / 6.0) * 0.12 : 0.02;
            Location at = base.clone().add(side).add(dir.clone().multiply(pet.flies() ? -0.4 : -0.6)).add(0, height, 0);
            at.setYaw(base.getYaw() + yawOffset);
            at.setPitch(0);
            // Animation: Flügelschlag / Schwanzwedeln
            int frame = pet.flies() ? (tick / 2) % 2 : (tick / 4) % 2;
            if (d == null || !d.isValid() || !d.getWorld().equals(at.getWorld()) || d.getLocation().distanceSquared(at) > 64) {
                if (d != null) d.remove();
                final int fr = frame;
                d = at.getWorld().spawn(at, ItemDisplay.class, e -> {
                    e.setItemStack(petItem(pet, fr));
                    e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    e.setPersistent(false);
                    e.setTeleportDuration(2);
                    e.setBillboard(Display.Billboard.FIXED);
                    e.setTransformation(new Transformation(new Vector3f(0, 0.28f, 0), new AxisAngle4f(),
                            new Vector3f(0.55f, 0.55f, 0.55f), new AxisAngle4f()));
                });
                shown.put(p.getUniqueId(), d);
                frames.put(p.getUniqueId(), frame);
                current.put(p.getUniqueId(), pet);
            } else {
                Integer last = frames.get(p.getUniqueId());
                if (last == null || last != frame || current.get(p.getUniqueId()) != pet) {
                    current.put(p.getUniqueId(), pet);
                    d.setItemStack(petItem(pet, frame));
                    frames.put(p.getUniqueId(), frame);
                }
                d.teleport(at);
            }
            if (tick % 40 == 0) {
                int lvl = level(p.getUniqueId(), pet);
                p.addPotionEffect(new PotionEffect(pet.effect, 20 * 6, pet.amplifier + (lvl >= 10 ? 1 : 0), true, false, true));
                if (lvl >= 6) p.addPotionEffect(new PotionEffect(PotionEffectType.LUCK, 20 * 6, 0, true, false, false));
            }
            // 🧲 Ab Level 3: Items in der Nähe einsammeln
            if (tick % 10 == 0 && level(p.getUniqueId(), pet) >= 3) {
                for (org.bukkit.entity.Entity en : p.getNearbyEntities(5, 3, 5)) {
                    if (en instanceof org.bukkit.entity.Item item && item.getPickupDelay() <= 0 && item.getThrower() == null) {
                        de.crafterteam.gameplay.items.CustomItemManager.pull(item, p.getLocation().add(0, 0.5, 0).toVector(), 0.45);
                    }
                }
            }
            // XP: jede Minute mit aktivem Haustier
            if (tick % 600 == 0) {
                int before = level(p.getUniqueId(), pet);
                features.store().add(p.getUniqueId(), "pet:xp:" + pet.name().toLowerCase(), 1);
                int after = level(p.getUniqueId(), pet);
                if (after > before) {
                    p.sendMessage(Text.prefixed(pet.color + pet.label + " <gold>ist jetzt Level " + after + "!" + switch (after) {
                        case 3 -> " <gray>Neu: <white>🧲 sammelt Items in der Nähe ein";
                        case 6 -> " <gray>Neu: <white>🍀 Glück (bessere Beute & Angeln)";
                        case 10 -> " <gray>Neu: <white>⭐ " + pet.perk + " +1 Stufe";
                        default -> "";
                    }));
                    de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        ItemDisplay d = shown.remove(e.getPlayer().getUniqueId());
        if (d != null) d.remove();
        frames.remove(e.getPlayer().getUniqueId());
        current.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        ItemDisplay d = shown.remove(e.getPlayer().getUniqueId());
        if (d != null) d.remove();
    }

    private final class PetMenu extends Menu {
        PetMenu(Player viewer) {
            super(viewer, "<light_purple><bold>🐾 Haustiere</bold></light_purple>", 6);
        }

        @Override
        protected String background() {
            return "pets";
        }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            Pet act = active(u);
            int[] slots = {19, 20, 21, 23, 24, 25};
            Pet[] all = Pet.values();
            for (int i = 0; i < all.length; i++) {
                Pet pet = all[i];
                boolean own = owns(u, pet);
                String price = pet.coins > 0 ? "<gold>" + String.format("%,d", pet.coins) + " Coins" : "<light_purple>" + pet.crystals + " Kristalle";
                ItemStack icon = petItem(pet, 0);
                var meta = icon.getItemMeta();
                meta.displayName(Text.mm(pet.color + "<bold>" + pet.label));
                int lvl = level(u, pet);
                long xp = features.store().getLong(u, "pet:xp:" + pet.name().toLowerCase());
                long next = (long) lvl * lvl * 10;
                meta.lore(java.util.stream.Stream.of("<gray>Bonus <dark_gray>» <white>" + pet.perk,
                                own ? "<gold>Level " + lvl + (lvl < 10 ? " <dark_gray>(" + xp + "/" + next + " Min.)" : " <gold>⭐ MAX") : "<dark_gray>Level steigt beim Begleiten",
                                "<dark_gray>Lv3 🧲 Magnet · Lv6 🍀 Glück · Lv10 ⭐ Bonus+1",
                                "<gray>" + (pet.flies() ? "Fliegt neben dir" : "Läuft neben dir"), "",
                                pet == act ? "<success>✔ Aktiv – klicke zum Wegschicken" : own ? "<primary>▶ Klicke zum Rufen"
                                        : "<gray>Preis <dark_gray>» " + price, own || pet == act ? "" : "<primary>▶ Klicke zum Kaufen")
                        .map(Text::mm).map(c -> c.decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)).toList());
                if (pet == act) meta.setEnchantmentGlintOverride(true);
                icon.setItemMeta(meta);
                button(slots[i], icon, e -> click(viewer, pet));
            }
            item(40, ItemBuilder.of(Material.LEAD).name("<light_purple>Haustiere")
                    .lore("<gray>Ein Haustier begleitet dich überall", "<gray>und gibt dir dauerhaft einen Bonus.",
                          "<gray>Aktiv: " + (act == null ? "<white>keins" : act.color + act.label)).build());
            closeButton(49);
            fill();
        }
    }

    private void click(Player p, Pet pet) {
        UUID u = p.getUniqueId();
        var store = features.store();
        if (pet == active(u)) {
            store.set(u, "pet:active", "");
        } else if (owns(u, pet)) {
            store.set(u, "pet:active", pet.name().toLowerCase());
            p.sendMessage(Text.prefixed(pet.color + pet.label + " <gray>begleitet dich jetzt."));
        } else {
            boolean paid;
            if (pet.coins > 0) {
                paid = CrafterAPI.economy().map(e -> e.withdraw(u, pet.coins)).orElse(false);
            } else {
                paid = plugin.boosters().spend(p, pet.crystals);
            }
            if (!paid) {
                p.sendMessage(Text.prefixed("<error>Das kannst du dir noch nicht leisten."));
                return;
            }
            store.set(u, "pet:" + pet.name().toLowerCase(), "1");
            store.set(u, "pet:active", pet.name().toLowerCase());
            p.sendMessage(Text.prefixed("<success>Neues Haustier: " + pet.color + pet.label + "<success>!"));
        }
        new PetMenu(p).open();
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "pets", List.of("haustiere", "pet"), "Deine Haustiere", (p, a) -> new PetMenu(p).open());
    }
}
