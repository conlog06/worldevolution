package de.crafterteam.core.economy;

import java.util.UUID;

/**
 * Rang-Schnittstelle der Suite – implementiert vom Ranks-Modul.
 * Scoreboard, Tablist & Chat greifen nur hierauf zu.
 */
public interface RankProvider {

    /** Anzeigename des Rangs (MiniMessage), z. B. "<red>Admin". */
    String rankName(UUID uuid);

    /** Chat-/Tablist-Prefix (MiniMessage). */
    String prefix(UUID uuid);
}
