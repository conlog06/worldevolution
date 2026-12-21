package de.crafterteam.gameplay.content;

import io.papermc.paper.command.brigadier.Commands;

/** Ein zuschaltbares Feature (Events, Dungeons, Skills …). */
public interface Feature {
    /** Befehle (läuft im COMMANDS-Lifecycle). */
    default void commands(Commands registrar) {}

    /** Start nach dem Laden der Welten. */
    default void enable() {}

    /** Spieler hat seine Daten (Store) geladen. */
    default void onLoaded(org.bukkit.entity.Player player) {}

    /** Plugin wird beendet. */
    default void disable() {}
}
