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
            <yellow>inselwelt-reparieren [radius] <gray>– Ozean/Terrain unter den Inseln entfernen (in der Inselwelt)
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

    /** Natürliches Terrain (Ozean, Stein, Sand …) unterhalb der Inselhöhe entfernen – nur in Chunks mit Grundgestein (= falsch generiert) */
    private static final java.util.Set<org.bukkit.Material> NATURAL = java.util.EnumSet.noneOf(org.bukkit.Material.class);

    static {
        for (org.bukkit.Material m : org.bukkit.Material.values()) {
            if (!m.isBlock() || m.isLegacy()) continue;
            String n = m.name();
            if (n.equals("WATER") || n.equals("BEDROCK") || n.equals("STONE") || n.equals("DEEPSLATE") || n.equals("TUFF") || n.equals("GRANITE")
                    || n.equals("DIORITE") || n.equals("ANDESITE") || n.equals("DIRT") || n.equals("GRASS_BLOCK") || n.equals("SAND") || n.equals("GRAVEL")
                    || n.equals("CLAY") || n.equals("SANDSTONE") || n.equals("SEAGRASS") || n.equals("TALL_SEAGRASS") || n.startsWith("KELP")
                    || n.endsWith("_ORE") || n.equals("COARSE_DIRT") || n.equals("MUD") || n.equals("CALCITE") || n.equals("MAGMA_BLOCK")
                    || n.equals("LAVA") || n.equals("SMOOTH_BASALT") || n.equals("AMETHYST_BLOCK") || n.equals("BUDDING_AMETHYST")
                    || n.equals("GLOW_LICHEN") || n.equals("POINTED_DRIPSTONE") || n.equals("DRIPSTONE_BLOCK") || n.equals("MOSS_BLOCK")
                    || n.endsWith("CORAL") || n.endsWith("CORAL_BLOCK") || n.endsWith("CORAL_FAN") || n.equals("SEA_PICKLE") || n.equals("BUBBLE_COLUMN"))
                NATURAL.add(m);
        }
    }

    private void voidFix(org.bukkit.entity.Player p, int radius) {
        org.bukkit.World w = plugin.islandWorld();
        if (w == null || !p.getWorld().equals(w)) { p.sendMessage(Text.prefixed("<error>Stell dich in die Inselwelt.")); return; }
        int maxY = plugin.getConfig().getInt("world.island-y", 100) - plugin.getConfig().getInt("world.voidfix-below", 25);
        int cx = p.getLocation().getBlockX() >> 4, cz = p.getLocation().getBlockZ() >> 4;
        java.util.List<int[]> chunks = new java.util.ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) chunks.add(new int[]{cx + dx, cz + dz});
        p.sendMessage(Text.prefixed("<gray>Bereinige " + chunks.size() + " Chunks unterhalb y=" + maxY + " (nur Chunks mit Grundgestein) …"));
        java.util.Iterator<int[]> it = chunks.iterator();
        int[] fixed = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            for (int k = 0; k < 2 && it.hasNext(); k++) {
                int[] c = it.next();
                org.bukkit.Chunk ch = w.getChunkAt(c[0], c[1]);
                if (ch.getBlock(0, w.getMinHeight(), 0).getType() != org.bukkit.Material.BEDROCK
                        && ch.getBlock(8, w.getMinHeight(), 8).getType() != org.bukkit.Material.BEDROCK) continue;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = w.getMinHeight(); y < maxY; y++) {
                    org.bukkit.block.Block b = ch.getBlock(x, y, z);
                    if (NATURAL.contains(b.getType())) b.setType(org.bukkit.Material.AIR, false);
                }
                fixed[0]++;
            }
            if (!it.hasNext()) {
                task.cancel();
                if (p.isOnline()) p.sendMessage(Text.prefixed("<success>Fertig: " + fixed[0] + " Chunks bereinigt."));
            }
        }, 1L, 1L);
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
                case "inselwelt-reparieren", "voidfix" -> {
                    if (!(s instanceof org.bukkit.entity.Player p)) return;
                    int radius = a.length > 1 ? Math.max(1, Math.min(40, Integer.parseInt(a[1]))) : 8;
                    voidFix(p, radius);
                }
                default -> s.sendMessage(Text.mm(HELP));
            }
        });
    }
}
