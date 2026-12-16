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

    private enum Pet {
        BIENE("Bienchen", Material.HONEYCOMB, "<yellow>", "Regeneration", PotionEffectType.REGENERATION, 0, 25_000, 0),
        FUCHS("Fuchs", Material.SWEET_BERRIES, "<#ff8c32>", "Tempo I", PotionEffectType.SPEED, 0, 40_000, 0),
        AXOLOTL("Axolotl", Material.TROPICAL_FISH, "<light_purple>", "Unterwasseratmung", PotionEffectType.WATER_BREATHING, 0, 30_000, 0),
        WOLKENGEIST("Wolkengeist", Material.WHITE_WOOL, "<white>", "Sprungkraft I", PotionEffectType.JUMP_BOOST, 0, 0, 60),
        PHOENIX("Phönix", Material.BLAZE_POWDER, "<gold>", "Feuerresistenz", PotionEffectType.FIRE_RESISTANCE, 0, 0, 120),
        DRACHE("Drache", Material.DRAGON_HEAD, "<dark_purple>", "Stärke I", PotionEffectType.STRENGTH, 0, 0, 300);

        final String label, color, perk;
        final Material icon;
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
    private int tick;

    public Pets(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private boolean owns(UUID u, Pet p) {
        return "1".equals(features.store().get(u, "pet:" + p.name().toLowerCase(), "0"));
    }

    private Pet active(UUID u) {
        String id = features.store().get(u, "pet:active", "");
        for (Pet p : Pet.values()) if (p.name().equalsIgnoreCase(id) && owns(u, p)) return p;
        return null;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::follow, 20L, 2L);
    }

    private void follow() {
        tick++;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Pet pet = features.store().loaded(p.getUniqueId()) ? active(p.getUniqueId()) : null;
            ItemDisplay d = shown.get(p.getUniqueId());
            if (pet == null || p.isInvisible() || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                if (d != null) { d.remove(); shown.remove(p.getUniqueId()); }
                continue;
            }
            Location base = p.getLocation();
            Vector side = base.getDirection().setY(0).normalize().crossProduct(new Vector(0, 1, 0)).multiply(0.9);
            Location at = base.clone().add(side).add(base.getDirection().setY(0).normalize().multiply(-0.4))
                    .add(0, 1.6 + Math.sin((tick + p.getEntityId()) / 6.0) * 0.12, 0);
            at.setYaw(base.getYaw());
            at.setPitch(0);
            if (d == null || !d.isValid() || !d.getWorld().equals(at.getWorld()) || d.getLocation().distanceSquared(at) > 64) {
                if (d != null) d.remove();
                d = at.getWorld().spawn(at, ItemDisplay.class, e -> {
                    e.setItemStack(new ItemStack(pet.icon));
                    e.setPersistent(false);
                    e.setTeleportDuration(2);
                    e.setBillboard(Display.Billboard.VERTICAL);
                    e.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                            new Vector3f(0.5f, 0.5f, 0.5f), new AxisAngle4f()));
                    e.customName(Text.mm(pet.color + pet.label));
                });
                shown.put(p.getUniqueId(), d);
            } else {
                if (d.getItemStack().getType() != pet.icon) d.setItemStack(new ItemStack(pet.icon));
                d.teleport(at);
            }
            if (tick % 40 == 0) {
                p.addPotionEffect(new PotionEffect(pet.effect, 20 * 6, pet.amplifier, true, false, true));
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        ItemDisplay d = shown.remove(e.getPlayer().getUniqueId());
        if (d != null) d.remove();
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        ItemDisplay d = shown.remove(e.getPlayer().getUniqueId());
        if (d != null) d.remove();
    }

    private final class PetMenu extends Menu {
        PetMenu(Player viewer) {
            super(viewer, "<light_purple><bold>🐾 Haustiere</bold></light_purple>", 3);
        }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            Pet act = active(u);
            int[] slots = {10, 11, 12, 14, 15, 16};
            Pet[] all = Pet.values();
            for (int i = 0; i < all.length; i++) {
                Pet pet = all[i];
                boolean own = owns(u, pet);
                String price = pet.coins > 0 ? "<gold>" + pet.coins + " Coins" : "<light_purple>" + pet.crystals + " Kristalle";
                button(slots[i], ItemBuilder.of(pet.icon).name(pet.color + "<bold>" + pet.label)
                        .lore("<gray>Bonus <dark_gray>» <white>" + pet.perk, "",
                              pet == act ? "<success>✔ Aktiv – klicke zum Wegschicken" : own ? "<primary>▶ Klicke zum Rufen"
                                      : "<gray>Preis <dark_gray>» " + price)
                        .glow(pet == act).build(), e -> click(viewer, pet));
            }
            item(13, ItemBuilder.of(Material.LEAD).name("<light_purple>Haustiere")
                    .lore("<gray>Ein Haustier schwebt neben dir", "<gray>und gibt dir dauerhaft einen Bonus.").build());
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
