package de.crafterteam.core.gui;

import de.crafterteam.core.pack.PackState;
import de.crafterteam.core.text.Text;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

/**
 * Moderne Menüs mit Hintergrundbild (Wynncraft-Stil): Der Inventartitel enthält eine Schrift-Glyphe
 * aus dem Ressourcenpaket ({@code worldevolution:gui}), die das ganze Inventar überdeckt.
 * Ohne Pack: normaler Titel + Glas-Rahmen.
 */
public final class GuiTheme {

    private static final Key FONT = Key.key("worldevolution", "gui");
    private static boolean enabled = true;
    /** Menüs mit Bild-Banner in der obersten Reihe (Inhalt in Reihe 2–6) */
    public static final java.util.Set<String> BANNERS = java.util.Set.of("stadt", "clan", "arena", "markt", "pets", "story", "rent");

    private GuiTheme() {}

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean active(Player viewer) {
        return enabled && PackState.has(viewer);
    }

    /** Hintergrund-Glyphe: "menu" (nach Reihen), "select", "profiles". */
    private static char glyph(String background, int rows) {
        return switch (background) {
            case "select" -> '';
            case "profiles" -> '';
            case "start" -> '\ue512';
            case "stadt" -> '\ue520';
            case "clan" -> '\ue521';
            case "arena" -> '\ue522';
            case "markt" -> '\ue523';
            case "pets" -> '\ue524';
            case "story" -> '\ue525';
            case "rent" -> '\ue526';
            default -> (char) (0xE500 + Math.max(1, Math.min(6, rows)));
        };
    }

    public static Component title(String background, int rows, String titleMiniMessage) {
        Component bg = Component.text("" + glyph(background, rows) + "")
                .font(FONT).color(NamedTextColor.WHITE);
        // Bild-Menüs (Startwahl, Banner): Überschrift steckt schon im Bild
        if (background.equals("start") || BANNERS.contains(background)) return Component.empty().append(bg);
        return Component.empty().append(bg).append(Text.mm("<white>" + titleMiniMessage));
    }
}
