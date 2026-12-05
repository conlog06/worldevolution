package de.crafterteam.gameplay.util;

import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import de.crafterteam.gameplay.path.StartPath;

import java.util.Optional;

/**
 * World Evolution – gemeinsames Fortschrittssystem.
 * Skyblock-Start: OneBlock → Phasen → Themen-Inseln → Citybuild freischalten → Weltenbummler
 * Citybuild-Start: Grundstück → Grundstück ausbauen → Skyblock freischalten → Weltenbummler
 */
public final class Progression {

    public record Stage(int index, String name, String next) {}

    private Progression() {}

    public static Stage of(Optional<Island> islandOpt) {
        if (islandOpt.isEmpty()) {
            return new Stage(0, "<gray>Neuling", "Wähle Skyblock oder Citybuild (/skyblock · /citybuild)");
        }
        Island island = islandOpt.get();
        GameplayPlugin plugin = GameplayPlugin.instance();
        var paths = plugin.paths();

        if (island.skyUnlocked() && island.cityUnlocked()) {
            int themes = island.themes().size();
            if (themes >= 8) return new Stage(6, "<gradient:#ffaa00:#ff0055>Weltenbummler", "Baue dein Megabauwerk!");
            return new Stage(5, "<gradient:#00d4ff:#ffaa00>Weltenbummler", "Schalte alle 8 Themen-Inseln frei");
        }

        if (island.startPath() == StartPath.CITY) {
            var plot = plugin.plots().byIsland(island.id());
            if (plot.isEmpty()) return new Stage(1, "<gold>Stadtneuling", "Beanspruche dein Grundstück (/city)");
            if (plot.get().sizeIndex() < paths.skyRequiredPlotLevel()) {
                return new Stage(2, "<gold>Bürger", "Grundstück auf Stufe " + (paths.skyRequiredPlotLevel() + 1) + " ausbauen");
            }
            return new Stage(3, "<gold>Bauherr", "Schalte Skyblock frei (/skyblock)");
        }

        int themes = island.themes().size();
        if (themes >= paths.cityRequiredThemes()) {
            return new Stage(4, "<light_purple>Inselwelt", "Schalte Citybuild frei (/city)");
        }
        if (themes >= 1) {
            return new Stage(3, "<aqua>Inselpionier", "Schalte " + paths.cityRequiredThemes() + " Themen-Inseln frei");
        }
        if (island.phase() >= 1) {
            return new Stage(2, "<green>Aufsteiger", "Schalte deine erste Themen-Insel frei (/menu ▸ Inseln)");
        }
        return new Stage(1, "<white>OneBlock", "Erreiche Phase 2 am Origin OneBlock");
    }
}
