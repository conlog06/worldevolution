package de.crafterteam.core.economy;

import java.util.Locale;
import java.util.UUID;

/**
 * Economy-Schnittstelle der Suite.
 * Wird vom Bank-Modul implementiert und über CrafterAPI registriert.
 * Andere Module (Gameplay-Scoreboard, LuckyBlocks, Citybuild-Shops)
 * nutzen NUR dieses Interface – keine harte Abhängigkeit zur Bank.
 */
public interface EconomyProvider {

    String symbol();

    /** Geldbeutel-Stand (gecacht, für Scoreboards – 0 wenn nicht geladen). */
    long cachedBalance(UUID uuid);

    boolean has(UUID uuid, long amount);

    /** true, wenn abgebucht werden konnte. Nur für geladene (online) Spieler. */
    boolean withdraw(UUID uuid, long amount);

    void deposit(UUID uuid, long amount);

    default String format(long amount) {
        return String.format(Locale.GERMANY, "%,d %s", amount, symbol());
    }
}
