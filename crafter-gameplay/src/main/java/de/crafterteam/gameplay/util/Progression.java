package de.crafterteam.gameplay.util;

import de.crafterteam.gameplay.island.Island;

import java.util.Optional;

/**
 * World Evolution – gemeinsames Fortschrittssystem:
 * OneBlock → Eigene Insel → Weitere Inseln → Inselwelt → Citybuild → Grundstück → Megabauwerk
 */
public final class Progression {

    public record Stage(int index, String name, String next) {}

    private Progression() {}

    public static Stage of(Optional<Island> islandOpt) {
        if (islandOpt.isEmpty()) {
            return new Stage(0, "<gray>Neuling", "Erstelle deine Insel mit /is");
        }
        Island island = islandOpt.get();
        int themes = island.themes().size();

        if (themes >= 8) {
            return new Stage(5, "<gradient:#ffaa00:#ff0055>Stadtgründer", "Citybuild-Welt (kommt im nächsten Update!)");
        }
        if (themes >= 4) {
            return new Stage(4, "<light_purple>Inselwelt", "Schalte alle 8 Themen-Inseln frei");
        }
        if (themes >= 1) {
            return new Stage(3, "<aqua>Inselpionier", "Schalte 4 Themen-Inseln frei");
        }
        if (island.phase() >= 1) {
            return new Stage(2, "<green>Aufsteiger", "Schalte deine erste Themen-Insel frei (/menu ▸ Inseln)");
        }
        return new Stage(1, "<white>OneBlock", "Erreiche Phase 2 am Origin OneBlock");
    }
}
