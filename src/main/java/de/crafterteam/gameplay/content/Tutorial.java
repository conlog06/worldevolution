package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 🎓 Geführter Start ({@code /tutorial}): neue Spieler bekommen acht kleine Aufgaben als Leiste oben im Bild,
 * mit Belohnung pro Schritt. Überspringen ({@code /tutorial weiter}) und Ausschalten ({@code /tutorial aus}) geht immer.
 * Store: {@code tutorial:step} – leer = nie gestartet, 0…n = aktueller Schritt, -1 = fertig/aus.
 */
public final class Tutorial implements Feature, Listener {

    /** commands = einer dieser Befehle erfüllt den Schritt; leer = eigene Prüfung */
    private record Step(String title, String hint, String click, Set<String> commands) {}

    private static final List<Step> STEPS = List.of(
            new Step("Wähle deinen Weg", "Skyblock oder Citybuild? Du kannst später beides freischalten.", "/start", Set.of()),
            new Step("Öffne das Hauptmenü", "Dort findest du fast alles an einem Ort.", "/menu", Set.of("menu", "menue")),
            new Step("Baue 20 Blöcke ab", "Auf deiner Insel ist es der Block in der Mitte, er kommt immer wieder.", "", Set.of()),
            new Step("Sieh dir den Shop an", "Hier kaufst du Material und verkaufst, was du gesammelt hast.", "/shop", Set.of("shop")),
            new Step("Wähle einen Job", "Jobs bringen dir Geld für Dinge, die du sowieso machst.", "/jobs", Set.of("jobs", "job")),
            new Step("Schau, was ein Item wert ist", "Nimm ein Item in die Hand und gib den Befehl ein.", "/wert", Set.of("wert", "worth", "itemwert")),
            new Step("Besuche die Spawn-Stadt", "Kolosseum, Minispiele, Händler und die Story warten dort.", "/spawn", Set.of("spawn")),
            new Step("Hol dir deine Herausforderungen", "Jeden Tag neue Aufgaben mit Belohnung.", "/challenges", Set.of("challenges")));

    private static final int BREAKS = 20;

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<UUID, BossBar> bars = new HashMap<>();

    public Tutorial(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private int step(Player p) {
        if (!features.store().loaded(p.getUniqueId())) return -1;
        String s = features.store().get(p.getUniqueId(), "tutorial:step", "");
        return s.isBlank() ? -1 : Integer.parseInt(s);
    }

    @Override
    public void onLoaded(Player p) {
        String s = features.store().get(p.getUniqueId(), "tutorial:step", "");
        if (s.isBlank()) {
            // nur wirklich neue Spieler automatisch starten (Bestandsspieler: /tutorial)
            boolean fresh = p.getStatistic(Statistic.PLAY_ONE_MINUTE) < 20 * 60 * 30;
            if (!fresh) { features.store().set(p.getUniqueId(), "tutorial:step", "-1"); return; }
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) begin(p); }, 20L * 8);
        } else if (Integer.parseInt(s) >= 0) show(p, true);
    }

    private void begin(Player p) {
        features.store().set(p.getUniqueId(), "tutorial:step", "0");
        features.store().set(p.getUniqueId(), "tutorial:breaks", "0");
        p.sendMessage(Text.prefixed("<green>🎓 Willkommen! Ein kurzer Rundgang zeigt dir das Wichtigste.</green> <dark_gray>(/tutorial aus)</dark_gray>"));
        show(p, true);
    }

    private void show(Player p, boolean chat) {
        int i = step(p);
        if (i < 0 || i >= STEPS.size()) { hide(p); return; }
        Step s = STEPS.get(i);
        long done = features.store().getLong(p.getUniqueId(), "tutorial:breaks");
        var title = Text.mm("<yellow>🎓 " + (i + 1) + "/" + STEPS.size() + "</yellow> <white>" + s.title() + "</white>"
                + (i == 2 ? " <gray>" + Math.min(done, BREAKS) + "/" + BREAKS + "</gray>" : s.click().isBlank() ? "" : " <aqua>" + s.click() + "</aqua>"));
        BossBar bar = bars.computeIfAbsent(p.getUniqueId(), k -> BossBar.bossBar(title, 0, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS));
        bar.name(title);
        bar.progress(i / (float) STEPS.size());
        p.showBossBar(bar);
        if (chat) p.sendMessage(Text.mm("<yellow>🎓</yellow> <white><bold>" + s.title() + "</bold></white> <dark_gray>–</dark_gray> <gray>" + s.hint() + "</gray>"
                + (s.click().isBlank() ? "" : " <click:run_command:'" + s.click() + "'><green>[" + s.click() + "]</green></click>")));
    }

    private void hide(Player p) {
        BossBar b = bars.remove(p.getUniqueId());
        if (b != null) p.hideBossBar(b);
    }

    private void next(Player p, boolean reward) {
        int i = step(p);
        if (i < 0) return;
        UUID u = p.getUniqueId();
        long coins = plugin.getConfig().getLong("tutorial.coins-per-step", 150);
        if (reward && features.store().getLong(u, "tutorial:done") == 0) {
            CrafterAPI.economy().ifPresent(e -> e.deposit(u, coins));
            p.sendMessage(Text.mm("<green>✔ Geschafft!</green> <gold>+" + coins + " ⛁</gold>"));
            de.crafterteam.core.gui.Sfx.play(p, de.crafterteam.core.gui.Sfx.S.UI_SUCCESS);
        }
        if (i + 1 >= STEPS.size()) {
            features.store().set(u, "tutorial:step", "-1");
            hide(p);
            if (reward && features.store().getLong(u, "tutorial:done") == 0) {
                long bonus = plugin.getConfig().getLong("tutorial.final-coins", 1500);
                CrafterAPI.economy().ifPresent(e -> e.deposit(u, bonus));
                p.sendMessage(Text.prefixed("<green><bold>🎓 Rundgang abgeschlossen!</bold></green> <gold>+" + bonus + " ⛁</gold> <gray>Alle Befehle findest du unter</gray> <yellow>/hilfe</yellow>"));
            }
            features.store().set(u, "tutorial:done", "1");
            return;
        }
        features.store().set(u, "tutorial:step", String.valueOf(i + 1));
        show(p, true);
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : plugin.getServer().getOnlinePlayers())
                if (step(p) == 0 && plugin.islands().byOwner(p.getUniqueId()).isPresent()) next(p, true);
        }, 40L, 40L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreak(BlockBreakEvent e) { // auch abgebrochene: der OneBlock wird per Cancel ersetzt
        Player p = e.getPlayer();
        if (step(p) != 2 || p.getWorld().equals(hubWorld())) return;
        if (features.store().add(p.getUniqueId(), "tutorial:breaks", 1) >= BREAKS) next(p, true);
        else show(p, false);
    }

    private org.bukkit.World hubWorld() {
        Hub h = features.get(Hub.class);
        return h == null ? null : h.world();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        int i = step(e.getPlayer());
        if (i < 0) return;
        String c = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (STEPS.get(i).commands().contains(c))
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> { if (e.getPlayer().isOnline() && step(e.getPlayer()) == i) next(e.getPlayer(), true); }, 30L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        bars.remove(e.getPlayer().getUniqueId());
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "tutorial", List.of("rundgang"), "Geführter Rundgang für neue Spieler", (p, a) -> {
            if (!features.store().loaded(p.getUniqueId())) return;
            String s = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            switch (s) {
                case "aus", "stop" -> {
                    features.store().set(p.getUniqueId(), "tutorial:step", "-1");
                    hide(p);
                    p.sendMessage(Text.prefixed("<gray>Rundgang beendet. Mit</gray> <yellow>/tutorial</yellow> <gray>startest du ihn neu.</gray>"));
                }
                case "weiter", "skip" -> next(p, false);
                default -> {
                    if (step(p) < 0) begin(p);
                    else show(p, true);
                }
            }
        });
    }
}
