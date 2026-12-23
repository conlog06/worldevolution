package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 💤 AFK ({@code /afk}): Als aktiv zählt nur, wer sich umschaut, chattet oder Befehle nutzt – reines Schieben (Wasser, Kolben)
 * oder ein Autoklicker zählen nicht. Solange jemand AFK ist, gibt es kein Job-Geld, keine Job- & Fähigkeiten-XP
 * und keine Bestiarium-Kills. AFK-Spieler werden beim Schlafen ignoriert.
 */
public final class Afk implements Feature, Listener {

    private static final Set<UUID> AFK = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> last = new ConcurrentHashMap<>();
    private final GameplayPlugin plugin;

    public Afk(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
    }

    public static boolean is(Player p) {
        return p != null && AFK.contains(p.getUniqueId());
    }

    @Override
    public void enable() {
        long now = System.currentTimeMillis();
        plugin.getServer().getOnlinePlayers().forEach(p -> last.put(p.getUniqueId(), now));
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 40L, 40L);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        long limit = plugin.getConfig().getLong("afk.minutes", 5) * 60_000;
        long kick = plugin.getConfig().getLong("afk.kick-minutes", 0) * 60_000;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            long idle = now - last.getOrDefault(p.getUniqueId(), now);
            if (is(p)) {
                p.sendActionBar(Text.mm("<yellow>💤 Du bist AFK</yellow> <gray>– keine Belohnungen. Schau dich um, um weiterzuspielen.</gray>"));
                if (kick > 0 && idle > kick && !p.hasPermission("crafterteam.afk.bypass")) p.kick(Text.mm("<yellow>💤 Du warst zu lange AFK."));
            } else if (limit > 0 && idle > limit) set(p, true);
        }
    }

    private void set(Player p, boolean afk) {
        if (afk ? !AFK.add(p.getUniqueId()) : !AFK.remove(p.getUniqueId())) return;
        p.setSleepingIgnored(afk);
        if (afk) p.showTitle(Title.title(Text.mm("<yellow><bold>💤 AFK"), Text.mm("<gray>Schau dich um, um weiterzuspielen"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))));
        else p.sendActionBar(Text.mm("<green>Willkommen zurück!"));
        if (plugin.getConfig().getBoolean("afk.broadcast", true)) {
            var msg = Text.mm("<gray>💤 <white>" + p.getName() + "</white> <gray>" + (afk ? "ist jetzt AFK" : "ist wieder da"));
            for (Player o : p.getWorld().getPlayers()) if (o != p) o.sendMessage(msg);
        }
    }

    private void active(Player p) {
        last.put(p.getUniqueId(), System.currentTimeMillis());
        if (is(p)) set(p, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getYaw() != e.getTo().getYaw() || e.getFrom().getPitch() != e.getTo().getPitch()) active(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        plugin.getServer().getScheduler().runTask(plugin, () -> { if (e.getPlayer().isOnline()) active(e.getPlayer()); });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String c = e.getMessage().toLowerCase(java.util.Locale.ROOT);
        if (!c.equals("/afk") && !c.startsWith("/afk ")) active(e.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        last.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
        e.getPlayer().setSleepingIgnored(false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        last.remove(e.getPlayer().getUniqueId());
        AFK.remove(e.getPlayer().getUniqueId());
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "afk", List.of(), "AFK an- oder ausschalten", (p, a) -> {
            if (is(p)) active(p);
            else set(p, true);
        });
    }
}
