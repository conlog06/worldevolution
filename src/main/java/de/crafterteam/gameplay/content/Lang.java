package de.crafterteam.gameplay.content;

import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;

/**
 * 🌐 Mehrsprachigkeit (Grundgerüst): Spieler mit englischer Client-Sprache bekommen übersetzte Texte,
 * sofern eine Übersetzung vorliegt. Erzwingen über config {@code lang.force: de|en}.
 */
public final class Lang {

    private static String force = "auto";

    private static final Map<String, String> EN = Map.ofEntries(
            Map.entry("Skyblock oder Citybuild wählen / weiterspielen", "Choose Skyblock or Citybuild / continue"),
            Map.entry("Zur Spawn-Stadt", "To the spawn city"),
            Map.entry("Stadtführer & Stadt-Warps", "City guide & city warps"),
            Map.entry("Warps & Farmwelten", "Warps & farm worlds"),
            Map.entry("Deine Insel (Skyblock)", "Your island (Skyblock)"),
            Map.entry("Dein Grundstück (Citybuild)", "Your plot (Citybuild)"),
            Map.entry("Profile wechseln", "Switch profiles"),
            Map.entry("Konto & Überweisungen", "Account & transfers"),
            Map.entry("Server-Shop", "Server shop"),
            Map.entry("Auktionshaus", "Auction house"),
            Map.entry("Börse mit Live-Kursen", "Stock market with live prices"),
            Map.entry("Eigenen Spieler-Shop bauen", "Build your own player shop"),
            Map.entry("Tägliche Stadt-Aufträge & Ruf", "Daily city orders & reputation"),
            Map.entry("Marktstand, Acker, Waldstück, Haus mieten", "Rent a market stall, field, forest or house"),
            Map.entry("Kolosseum: Duelle & Wellen", "Colosseum: duels & waves"),
            Map.entry("Turnier-Abend im Kolosseum", "Tournament night in the colosseum"),
            Map.entry("Stadt-Events dieser Woche", "City events this week"),
            Map.entry("Bürgermeister-Wahl", "Mayor election"),
            Map.entry("Stadtpferd rufen", "Call a city horse"),
            Map.entry("Kutschfahrt zu anderen Vierteln", "Coach ride to other districts"),
            Map.entry("Möbel fürs eigene Haus", "Furniture for your house"),
            Map.entry("Schwarzes Brett: Suche & Biete", "Notice board: wanted & offered"),
            Map.entry("Haus bewerten, Gästebuch, klingeln", "Rate houses, guestbook, doorbell"),
            Map.entry("Wo ist der fahrende Händler?", "Where is the travelling merchant?"),
            Map.entry("Stadtkasse & Steuern", "City treasury & taxes"),
            Map.entry("Kommende Events", "Upcoming events"),
            Map.entry("Briefe & Pakete", "Letters & parcels"),
            Map.entry("Dach-Parkour mit Bestzeiten", "Rooftop parkour with best times"),
            Map.entry("Pferde- & Bootsrennen mit Wetten", "Horse & boat races with bets"),
            Map.entry("Wöchentliche Schatzsuche", "Weekly treasure hunt"),
            Map.entry("Clan gegen Clan im Kolosseum", "Clan vs clan in the colosseum"),
            Map.entry("Belagerung der Stadt", "Siege of the city"),
            Map.entry("Spleef im Kolosseum", "Spleef in the colosseum"),
            Map.entry("Bogenschießen (60 Sekunden)", "Archery (60 seconds)"),
            Map.entry("Verstecken in der Stadt", "Hide and seek in the city"),
            Map.entry("Labyrinth mit Fallen", "Maze with traps"),
            Map.entry("115 Erfolge mit Medaillen", "115 achievements with medals"),
            Map.entry("Tages- & Wochenaufgaben", "Daily & weekly challenges"),
            Map.entry("Sammelbuch", "Collection book"),
            Map.entry("Zwei Geschichten mit NPCs", "Two stories with NPCs"),
            Map.entry("Fähigkeiten & Perks", "Skills & perks"),
            Map.entry("Aether-Ausrüstung schmieden", "Forge Aether gear"),
            Map.entry("Tägliche Quests", "Daily quests"),
            Map.entry("Adventskalender (Dezember)", "Advent calendar (December)"),
            Map.entry("Clan: Bank, Tresor, Home", "Clan: bank, vault, home"),
            Map.entry("Wöchentlicher Clan-Wettbewerb", "Weekly clan contest"),
            Map.entry("Spieler herausfordern", "Challenge a player"),
            Map.entry("Zu einem Spieler teleportieren", "Teleport to a player"),
            Map.entry("Clan-Level, Perks & Clan-Aufgaben", "Clan level, perks & clan tasks"),
            Map.entry("Haustiere", "Pets"),
            Map.entry("Bauwettbewerb mit Abstimmung", "Build contest with voting"),
            Map.entry("Talismane mit Dauerboni", "Talismans with permanent bonuses"),
            Map.entry("Eigene Verzauberungen", "Custom enchantments"),
            Map.entry("Stapelbare Spawner kaufen", "Buy stackable spawners"),
            Map.entry("Tragbarer Zusatzspeicher", "Portable extra storage"),
            Map.entry("Inventar sortieren", "Sort your inventory"),
            Map.entry("Gutschein-Code einlösen", "Redeem a gift code"),
            Map.entry("Dungeon mit Wellen & Endboss (1–4 Spieler)", "Dungeon with waves & final boss (1–4 players)"),
            Map.entry("Wöchentliche Lotterie", "Weekly lottery"),
            Map.entry("Besiegte Monster & Schadensboni", "Defeated monsters & damage bonuses"),
            Map.entry("Seltene Items spenden", "Donate rare items"),
            Map.entry("OneBlock neu starten für Boni", "Restart your OneBlock for bonuses"),
            Map.entry("Einen Spieler heiraten", "Marry a player"),
            Map.entry("Voten & Belohnung holen", "Vote & get rewards"),
            Map.entry("Rundgang für neue Spieler", "Tour for new players"),
            Map.entry("AFK an/aus", "AFK on/off"),
            Map.entry("Itemwert ansehen", "Item worth"),
            Map.entry("Eigene Rezepte: Boss-Siegel, Gerichte", "Custom recipes: boss seal, dishes"),
            Map.entry("Minions für deine Insel", "Minions for your island"),
            Map.entry("Kredit aufnehmen", "Take a loan"),
            Map.entry("Kopfgeld aussetzen", "Place a bounty"),
            Map.entry("Insel des Monats", "Island of the month"),
            Map.entry("Biom, Wetter & Zeit deiner Insel", "Biome, weather & time of your island"),
            Map.entry("Schneeballschlacht im Kolosseum", "Snowball fight in the colosseum"),
            Map.entry("Grundstück: Monster, PvP, Besucher, Zeit", "Plot: monsters, PvP, visitors, time"),
            Map.entry("Titel im Chat", "Chat titles"),
            Map.entry("Kisten & Schlüssel", "Crates & keys"),
            Map.entry("Tägliche Belohnung", "Daily reward"),
            Map.entry("Hüte, Flügel, Spuren & Emotes", "Hats, wings, trails & emotes"),
            Map.entry("Willkommensbuch erneut lesen", "Read the welcome book again"),
            Map.entry("<green><bold>🌍 Start & Welten", "<green><bold>🌍 Start & worlds"),
            Map.entry("<gold><bold>💰 Geld & Handel", "<gold><bold>💰 Money & trade"),
            Map.entry("<yellow><bold>🏷 Stadtleben", "<yellow><bold>🏷 City life"),
            Map.entry("<green><bold>🎮 Minispiele", "<green><bold>🎮 Minigames"),
            Map.entry("<gold><bold>🏆 Fortschritt", "<gold><bold>🏆 Progress"),
            Map.entry("<light_purple><bold>📜 Abenteuer", "<light_purple><bold>📜 Adventure"),
            Map.entry("<red><bold>🛡 Gemeinschaft", "<red><bold>🛡 Community"),
            Map.entry("<aqua><bold>✨ Extras", "<aqua><bold>✨ Extras"));

    private Lang() {}

    static void configure(String f) {
        force = f == null ? "auto" : f.toLowerCase(Locale.ROOT);
    }

    /** Spricht der Spieler Englisch? (Client-Sprache en_*) */
    public static boolean en(Player p) {
        if (force.equals("de")) return false;
        if (force.equals("en")) return true;
        return p != null && p.locale().getLanguage().equals("en");
    }

    /** Deutsch oder Englisch je nach Spieler */
    public static String t(Player p, String de, String en) {
        return en(p) ? en : de;
    }

    /** Übersetzung aus dem Wörterbuch (sonst Original) */
    public static String tr(Player p, String de) {
        if (!en(p)) return de;
        return EN.getOrDefault(de, de);
    }
}
