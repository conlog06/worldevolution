package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/**
 * 🛠 /weadmin – Werkzeuge für Admins:
 * give, boss, story, skillreset, lebkuchen, stat, global, mayor, features.
 */
public final class AdminTools implements Feature {

    private static final String HELP = """
            <gold><bold>🛠 /weadmin</bold></gold>
            <yellow>give <spieler> <item> [anzahl] <gray>– Custom-Item geben
            <yellow>items <gray>– alle Custom-Item-IDs
            <yellow>boss <typ> <gray>– Boss an deiner Position
            <yellow>stat <spieler> <schlüssel> [wert] <gray>– Spielerwert lesen/setzen (z. B. story:chapter, lebkuchen)
            <yellow>global <schlüssel> [wert] <gray>– globalen Wert lesen/setzen (z. B. mayor:perk)
            <yellow>skillreset <spieler> <gray>– Fähigkeiten zurücksetzen
            <yellow>features <gray>– aktive Features""";

    private final GameplayPlugin plugin;
    private final Features features;

    public AdminTools(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private Player online(CommandSender s, String name) {
        Player p = plugin.getServer().getPlayerExact(name);
        if (p == null) s.sendMessage(Text.prefixed("<error>Spieler nicht online: " + name));
        else if (!features.store().loaded(p.getUniqueId())) {
            s.sendMessage(Text.prefixed("<error>Daten von " + name + " noch nicht geladen."));
            return null;
        }
        return p;
    }

    @Override
    public void commands(Commands r) {
        Cmd.register(r, "weadmin", List.of("wea"), "WorldEvolution Admin-Werkzeuge", "worldevolution.admin", (s, a) -> {
            if (a.length == 0) { s.sendMessage(Text.mm(HELP)); return; }
            var store = features.store();
            switch (a[0].toLowerCase()) {
                case "items" -> s.sendMessage(Text.prefixed("<gray>Items: <white>" + String.join(", ", plugin.customItems().ids())));
                case "give" -> {
                    if (a.length < 3) { s.sendMessage(Text.mm(HELP)); return; }
                    Player p = plugin.getServer().getPlayerExact(a[1]);
                    if (p == null) { s.sendMessage(Text.prefixed("<error>Spieler offline.")); return; }
                    int n = a.length > 3 ? Integer.parseInt(a[3]) : 1;
                    if (plugin.customItems().create(a[2]) == null) { s.sendMessage(Text.prefixed("<error>Unbekanntes Item.")); return; }
                    plugin.customItems().give(p, a[2], n);
                    s.sendMessage(Text.prefixed("<success>" + n + "x " + a[2] + " → " + p.getName()));
                }
                case "boss" -> {
                    if (!(s instanceof Player p) || a.length < 2) { s.sendMessage(Text.mm(HELP)); return; }
                    if (plugin.boss().spawnAt(a[1], p.getLocation(), p) == null) s.sendMessage(Text.prefixed("<error>Unbekannter Boss-Typ."));
                }
                case "stat" -> {
                    if (a.length < 3) { s.sendMessage(Text.mm(HELP)); return; }
                    Player p = online(s, a[1]);
                    if (p == null) return;
                    if (a.length > 3) store.set(p.getUniqueId(), a[2], a[3]);
                    s.sendMessage(Text.prefixed("<gray>" + p.getName() + " • " + a[2] + " = <white>" + store.get(p.getUniqueId(), a[2], "–")));
                }
                case "global" -> {
                    if (a.length < 2) { s.sendMessage(Text.mm(HELP)); return; }
                    if (a.length > 2) store.setGlobal(a[1], String.join(" ", java.util.Arrays.copyOfRange(a, 2, a.length)));
                    s.sendMessage(Text.prefixed("<gray>" + a[1] + " = <white>" + store.global(a[1], "–")));
                }
                case "skillreset" -> {
                    if (a.length < 2) { s.sendMessage(Text.mm(HELP)); return; }
                    Player p = online(s, a[1]);
                    if (p == null) return;
                    UUID u = p.getUniqueId();
                    for (Skills.Skill sk : Skills.Skill.values()) store.set(u, "skill:" + sk.name().toLowerCase(), "0");
                    s.sendMessage(Text.prefixed("<success>Fähigkeiten von " + p.getName() + " zurückgesetzt."));
                }
                case "features" -> s.sendMessage(Text.prefixed("<gray>Features: <white>" + features.names()));
                default -> s.sendMessage(Text.mm(HELP));
            }
        });
    }
}
