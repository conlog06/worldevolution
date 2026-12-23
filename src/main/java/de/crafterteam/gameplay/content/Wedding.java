package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 💍 Hochzeit: {@code /heiraten <spieler>} vor dem Palast der Spawn-Stadt, danach {@code /ehe} (Info, gemeinsames Home, Scheidung).
 * Store global: {@code ehe:<uuid>} = partner;seit und {@code ehehome:<kleinere uuid>} = welt;x;y;z;yaw
 */
public final class Wedding implements Feature {

    private record Ask(UUID from, long until) {}

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<UUID, Ask> asks = new HashMap<>();
    private final Map<UUID, Long> divorce = new HashMap<>();

    public Wedding(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private UUID partner(UUID u) {
        String s = features.store().global("ehe:" + u, "");
        return s.isBlank() ? null : UUID.fromString(s.split(";")[0]);
    }

    private static String homeKey(UUID a, UUID b) {
        return "ehehome:" + (a.compareTo(b) < 0 ? a : b);
    }

    private long cost() { return plugin.price(plugin.getConfig().getLong("wedding.cost", 10_000)); }

    /** Beide in der Spawn-Stadt, höchstens 10 Blöcke auseinander, nahe am Spawn (Palast-Vorplatz) */
    private boolean atPalace(Player a, Player b) {
        Hub hub = features.get(Hub.class);
        if (hub == null || hub.world() == null || hub.spawn() == null) return a.getWorld().equals(b.getWorld()) && a.getLocation().distance(b.getLocation()) < 10;
        return a.getWorld().equals(hub.world()) && b.getWorld().equals(hub.world()) && a.getLocation().distance(b.getLocation()) < 10
                && a.getLocation().distance(hub.spawn()) < plugin.getConfig().getDouble("wedding.palace-radius", 60);
    }

    @Override
    public void enable() {
        // ❤ kleine Herzen, wenn ein Paar nah beieinander steht
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                UUID u = partner(p.getUniqueId());
                if (u == null || p.getUniqueId().compareTo(u) > 0) continue;
                Player o = plugin.getServer().getPlayer(u);
                if (o != null && o.getWorld().equals(p.getWorld()) && o.getLocation().distanceSquared(p.getLocation()) < 9)
                    p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(o.getLocation()).multiply(0.5).add(0, 2.1, 0), 1, 0.2, 0.1, 0.2);
            }
        }, 100L, 60L);
    }

    private void accept(Player p) {
        Ask ask = asks.remove(p.getUniqueId());
        Player from = ask == null || ask.until() < System.currentTimeMillis() ? null : plugin.getServer().getPlayer(ask.from());
        if (from == null) { p.sendMessage(Text.prefixed("<gray>Du hast gerade keinen Antrag.")); return; }
        if (partner(p.getUniqueId()) != null || partner(from.getUniqueId()) != null) { p.sendMessage(Text.prefixed("<error>Einer von euch ist schon verheiratet.")); return; }
        if (!atPalace(p, from)) { p.sendMessage(Text.prefixed("<error>Ihr müsst beide zusammen vor dem Palast in der Spawn-Stadt stehen.")); return; }
        long cost = cost();
        if (!CrafterAPI.economy().map(e -> e.withdraw(from.getUniqueId(), cost)).orElse(false)) {
            p.sendMessage(Text.prefixed("<error>Für die Feier fehlt das Geld."));
            from.sendMessage(Text.prefixed("<error>Für die Feier fehlt das Geld:</error> <gold>" + String.format("%,d", cost) + " ⛁"));
            return;
        }
        long now = System.currentTimeMillis();
        features.store().setGlobal("ehe:" + p.getUniqueId(), from.getUniqueId() + ";" + now);
        features.store().setGlobal("ehe:" + from.getUniqueId(), p.getUniqueId() + ";" + now);
        plugin.getServer().broadcast(Text.prefixed("<light_purple><bold>💍 HOCHZEIT!</bold></light_purple> <white>" + from.getName() + "</white> <gray>und</gray> <white>" + p.getName() + "</white> <gray>haben geheiratet!</gray>"));
        for (Player x : new Player[]{p, from}) {
            x.showTitle(Title.title(Text.mm("<light_purple><bold>💍 Frisch verheiratet"), Text.mm("<white>" + from.getName() + " ❤ " + p.getName())));
            x.getWorld().spawnParticle(Particle.HEART, x.getLocation().add(0, 1.5, 0), 40, 1.5, 1, 1.5);
            de.crafterteam.core.gui.Sfx.play(x, de.crafterteam.core.gui.Sfx.S.EVENT_FANFARE);
            x.sendMessage(Text.prefixed("<gray>Gemeinsames Zuhause:</gray> <yellow>/ehe sethome</yellow> <gray>und</gray> <yellow>/ehe home"));
        }
        for (int i = 0; i < 6; i++) plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Location l = p.getLocation().add(Math.random() * 10 - 5, 1, Math.random() * 10 - 5);
            l.getWorld().spawn(l, org.bukkit.entity.Firework.class, f -> {
                var m = f.getFireworkMeta();
                m.addEffect(org.bukkit.FireworkEffect.builder().withColor(org.bukkit.Color.FUCHSIA, org.bukkit.Color.WHITE).with(org.bukkit.FireworkEffect.Type.BALL_LARGE).trail(true).build());
                m.setPower(1);
                f.setFireworkMeta(m);
            });
        }, i * 12L);
    }

    /** Home nur dort, wo man selbst bauen darf (Insel oder Grundstück) */
    private boolean ownGround(Player p) {
        World w = p.getWorld();
        Location l = p.getLocation();
        if (w.equals(plugin.cityWorld())) return plugin.plots().canBuild(p.getUniqueId(), l.getBlockX(), l.getBlockZ());
        if (!w.equals(plugin.islandWorld())) return false;
        int sp = plugin.spacing();
        Island is = plugin.islands().byCenter(Math.round(l.getBlockX() / (float) sp) * sp, Math.round(l.getBlockZ() / (float) sp) * sp).orElse(null);
        return is != null && is.canFarm(p.getUniqueId());
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "heiraten", List.of("marry", "hochzeit"), "Einen Spieler heiraten (vor dem Palast)", (p, a) -> {
            if (a.length == 0) {
                p.sendMessage(Text.prefixed("<light_purple>💍</light_purple> <yellow>/heiraten <spieler></yellow> <gray>· Kosten:</gray> <gold>" + String.format("%,d", cost()) + " ⛁"));
                return;
            }
            String s = a[0].toLowerCase(Locale.ROOT);
            if (s.equals("ja") || s.equals("annehmen")) { accept(p); return; }
            if (s.equals("nein") || s.equals("ablehnen")) {
                Ask ask = asks.remove(p.getUniqueId());
                Player f = ask == null ? null : plugin.getServer().getPlayer(ask.from());
                if (f != null) f.sendMessage(Text.prefixed("<gray>Dein Antrag wurde abgelehnt."));
                p.sendMessage(Text.prefixed("<gray>Antrag abgelehnt."));
                return;
            }
            Player t = plugin.getServer().getPlayerExact(a[0]);
            if (t == null || t.equals(p)) { p.sendMessage(Text.prefixed("<error>Spieler nicht online.")); return; }
            if (partner(p.getUniqueId()) != null || partner(t.getUniqueId()) != null) { p.sendMessage(Text.prefixed("<error>Einer von euch ist schon verheiratet.")); return; }
            if (!atPalace(p, t)) { p.sendMessage(Text.prefixed("<error>Ihr müsst beide zusammen vor dem Palast in der Spawn-Stadt stehen.")); return; }
            Ask old = asks.get(t.getUniqueId());
            if (old != null && old.until() > System.currentTimeMillis()) { p.sendMessage(Text.prefixed("<error>Dieser Spieler hat gerade schon einen Antrag offen.")); return; }
            asks.put(t.getUniqueId(), new Ask(p.getUniqueId(), System.currentTimeMillis() + 60_000));
            p.sendMessage(Text.prefixed("<light_purple>💍 Antrag gestellt an</light_purple> <white>" + t.getName()));
            t.sendMessage(Text.prefixed("<light_purple>💍 <white>" + p.getName() + "</white></light_purple> <gray>möchte dich heiraten!</gray> <click:run_command:'/heiraten ja'><green><bold>[Ja]</bold></green></click> <click:run_command:'/heiraten nein'><red>[Nein]</red></click>"));
        });
        Cmd.player(r, "ehe", List.of("partner"), "Ehe: Info, gemeinsames Home, Scheidung", (p, a) -> {
            UUID o = partner(p.getUniqueId());
            if (o == null) { p.sendMessage(Text.prefixed("<gray>Du bist nicht verheiratet.</gray> <yellow>/heiraten <spieler>")); return; }
            String s = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            switch (s) {
                case "sethome" -> {
                    if (!ownGround(p)) { p.sendMessage(Text.prefixed("<error>Das geht nur auf eurer Insel oder eurem Grundstück.")); return; }
                    Location l = p.getLocation();
                    features.store().setGlobal(homeKey(p.getUniqueId(), o), l.getWorld().getName() + ";" + l.getX() + ";" + l.getY() + ";" + l.getZ() + ";" + l.getYaw());
                    p.sendMessage(Text.prefixed("<success>🏡 Gemeinsames Zuhause gesetzt."));
                }
                case "home" -> {
                    String[] v = features.store().global(homeKey(p.getUniqueId(), o), "").split(";");
                    World w = v.length < 5 ? null : plugin.getServer().getWorld(v[0]);
                    if (w == null) { p.sendMessage(Text.prefixed("<gray>Ihr habt noch kein gemeinsames Zuhause.</gray> <yellow>/ehe sethome")); return; }
                    p.teleportAsync(new Location(w, Double.parseDouble(v[1]), Double.parseDouble(v[2]), Double.parseDouble(v[3]), Float.parseFloat(v[4]), 0));
                }
                case "scheidung" -> {
                    long now = System.currentTimeMillis();
                    if (divorce.getOrDefault(p.getUniqueId(), 0L) < now) {
                        divorce.put(p.getUniqueId(), now + 30_000);
                        p.sendMessage(Text.prefixed("<yellow>Wirklich trennen? Gib den Befehl innerhalb von 30 Sekunden noch einmal ein."));
                        return;
                    }
                    divorce.remove(p.getUniqueId());
                    features.store().setGlobal(homeKey(p.getUniqueId(), o), "");
                    features.store().setGlobal("ehe:" + p.getUniqueId(), "");
                    features.store().setGlobal("ehe:" + o, "");
                    p.sendMessage(Text.prefixed("<gray>Ihr seid geschieden."));
                    Player t = plugin.getServer().getPlayer(o);
                    if (t != null) t.sendMessage(Text.prefixed("<gray>Ihr seid geschieden."));
                }
                default -> {
                    long since = Long.parseLong(features.store().global("ehe:" + p.getUniqueId(), "x;0").split(";")[1]);
                    p.sendMessage(Text.prefixed("<light_purple>💍 Verheiratet mit</light_purple> <white>" + plugin.getServer().getOfflinePlayer(o).getName() + "</white> <gray>· Tage:</gray> <white>"
                            + (System.currentTimeMillis() - since) / 86_400_000L));
                    p.sendMessage(Text.mm("<yellow>/ehe home</yellow> <dark_gray>·</dark_gray> <yellow>/ehe sethome</yellow> <dark_gray>·</dark_gray> <yellow>/ehe scheidung"));
                }
            }
        });
    }
}
