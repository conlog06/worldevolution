package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 💎 Wöchentliche Schatzsuche: Jeden Montag wird irgendwo in der Spawn-Stadt eine Schatztruhe versteckt.
 * Hinweise kommen nach und nach ({@code /schatz}): Himmelsrichtung → nächste Kutschenstation → ungefähre Koordinaten.
 */
public final class Treasure implements Feature, Listener {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private final GameplayPlugin plugin;
    private final Features features;

    public Treasure(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private World world() {
        Hub hub = features.get(Hub.class);
        return hub != null && hub.active() ? hub.world() : null;
    }

    private String week() {
        LocalDate d = LocalDate.now(ZONE);
        return d.get(IsoFields.WEEK_BASED_YEAR) + "-" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    private int[] pos() {
        String[] p = features.store().global("schatz:pos", "").split(";");
        if (p.length < 3) return null;
        try { return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])}; } catch (NumberFormatException e) { return null; }
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::check, 20L * 30, 20L * 300);
    }

    private void check() {
        World w = world();
        if (w == null) return;
        if (!week().equals(features.store().global("schatz:week", ""))) hide(w);
    }

    private void hide(World w) {
        int[] old = pos();
        if (old != null) {
            Block b = w.getBlockAt(old[0], old[1], old[2]);
            if (b.getType() == Material.CHEST) b.setType(Material.AIR);
        }
        int x1 = plugin.getConfig().getInt("treasure.min-x", -900), x2 = plugin.getConfig().getInt("treasure.max-x", 1000);
        int z1 = plugin.getConfig().getInt("treasure.min-z", -1000), z2 = plugin.getConfig().getInt("treasure.max-z", 850);
        Rentals rentals = features.get(Rentals.class);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int tries = 0; tries < 60; tries++) {
            int x = r.nextInt(x1, x2), z = r.nextInt(z1, z2);
            Block top = w.getHighestBlockAt(x, z);
            if (top.isLiquid() || top.getType().name().contains("LEAVES") || top.getY() > 110) continue;
            Block b = top.getRelative(0, 1, 0);
            if (!b.getType().isAir()) continue;
            if (rentals != null && rentals.at(b.getLocation()) != null) continue;
            b.setType(Material.CHEST);
            features.store().setGlobal("schatz:pos", x + ";" + b.getY() + ";" + z);
            features.store().setGlobal("schatz:week", week());
            features.store().setGlobal("schatz:since", Long.toString(System.currentTimeMillis()));
            features.store().setGlobal("schatz:found", "");
            plugin.getServer().broadcast(Text.prefixed("<gold>💎 Ein neuer <bold>Schatz</bold> wurde in Tempest versteckt! <click:run_command:'/schatz'><aqua>[Hinweise]</aqua></click>"));
            return;
        }
        plugin.getLogger().warning("Schatzsuche: kein Versteck gefunden.");
    }

    private String direction(double x, double z) {
        String[] d = {"Süden", "Südwesten", "Westen", "Nordwesten", "Norden", "Nordosten", "Osten", "Südosten"};
        double ang = Math.toDegrees(Math.atan2(-x, z));
        int i = (int) Math.round(((ang % 360) + 360) % 360 / 45.0) % 8;
        return d[i];
    }

    private void hints(Player p) {
        int[] pos = pos();
        String found = features.store().global("schatz:found", "");
        p.sendMessage(Text.mm("<gold><bold>💎 Schatzsuche</bold> <gray>(diese Woche)"));
        if (pos == null) { p.sendMessage(Text.mm("<gray>Noch kein Schatz versteckt.")); return; }
        if (!found.isBlank()) { p.sendMessage(Text.mm("<gray>Schon gefunden von <white>" + found + "<gray>. Nächster Schatz am Montag!")); return; }
        long days = (System.currentTimeMillis() - Long.parseLong(features.store().global("schatz:since", "0"))) / 86_400_000L;
        double dist = Math.hypot(pos[0], pos[2]);
        p.sendMessage(Text.mm("<yellow>1. <white>Der Schatz liegt im <gold>" + direction(pos[0], pos[2]) + "</gold> der Stadt, etwa <gold>"
                + (Math.round(dist / 100.0) * 100) + " m</gold> vom Brunnen."));
        if (days >= 2) {
            FastTravel ft = features.get(FastTravel.class);
            String near = "einer Kutschenstation";
            if (ft != null) near = ft.nearestName(pos[0], pos[2]);
            p.sendMessage(Text.mm("<yellow>2. <white>Er ist nicht weit von <gold>" + near + "</gold>."));
        } else p.sendMessage(Text.mm("<dark_gray>2. Hinweis in " + (2 - days) + " Tag(en)"));
        if (days >= 4) p.sendMessage(Text.mm("<yellow>3. <white>Ungefähr bei <gold>X " + (Math.round(pos[0] / 25.0) * 25) + " · Z " + (Math.round(pos[2] / 25.0) * 25)));
        else p.sendMessage(Text.mm("<dark_gray>3. Hinweis in " + (4 - days) + " Tag(en)"));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOpen(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null || e.getClickedBlock().getType() != Material.CHEST) return;
        int[] pos = pos();
        Block b = e.getClickedBlock();
        if (pos == null || b.getX() != pos[0] || b.getY() != pos[1] || b.getZ() != pos[2]) return;
        World w = world();
        if (w == null || !b.getWorld().equals(w)) return;
        e.setCancelled(true);
        if (!features.store().global("schatz:found", "").isBlank()) return;
        Player p = e.getPlayer();
        long reward = plugin.getConfig().getLong("treasure.reward", 25000);
        CrafterAPI.economy().ifPresent(eco -> eco.deposit(p.getUniqueId(), reward));
        features.store().setGlobal("schatz:found", p.getName());
        features.store().add(p.getUniqueId(), "schatz:funde", 1);
        b.setType(Material.AIR);
        w.spawnParticle(org.bukkit.Particle.TOTEM_OF_UNDYING, b.getLocation().add(0.5, 0.5, 0.5), 80, 0.5, 0.8, 0.5, 0.3);
        de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.ARENA_WIN);
        plugin.getServer().broadcast(Text.prefixed("<gold><bold>💎 " + p.getName() + " hat den Schatz gefunden!</bold> <gray>(+" + reward + " Coins)"));
        Discord.post(features, "rekorde", "💎 Schatz gefunden", p.getName() + " hat den Wochenschatz in Tempest gefunden!", 0x9B59B6);
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "schatz", List.of("schatzsuche", "treasure"), "Wöchentliche Schatzsuche", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            boolean admin = p.hasPermission("crafterteam.minigames.admin");
            World w = world();
            if (admin && sub.equals("neu") && w != null) { hide(w); p.sendMessage(Text.prefixed("<success>Neuer Schatz versteckt.")); return; }
            if (admin && sub.equals("wo")) {
                int[] pos = pos();
                p.sendMessage(Text.prefixed(pos == null ? "<gray>Kein Schatz." : "<gray>Schatz bei <white>" + pos[0] + " " + pos[1] + " " + pos[2]));
                return;
            }
            hints(p);
        });
    }
}
