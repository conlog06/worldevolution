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

        if (island.completed()) {
            return new Stage(6, "<gradient:#ffaa00:#ff0055>✔ Abgeschlossen", "Starte ein neues Profil oder bau weiter!");
        }
        if (island.skyUnlocked() && island.cityUnlocked()) {
            return new Stage(5, "<gradient:#00d4ff:#ffaa00>Weltenbummler", "Profil abschließen: Insel-Level "
                    + paths.completeIslandLevel() + " & Grundstück Stufe " + paths.completePlotLevel());
        }

        if (island.startPath() == StartPath.CITY) {
            var plot = plugin.plots().byIsland(island.id());
            if (plot.isEmpty()) return new Stage(1, "<gold>Stadtneuling", "Beanspruche dein Grundstück (/city)");
            if (!paths.progress().allDone(island)) {
                return new Stage(2, "<gold>Bürger", "Stadt-Meilensteine " + paths.progress().doneCount(island) + "/"
                        + paths.progress().milestones().size() + " (/skyblock)");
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
