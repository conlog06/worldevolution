package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.gui.MainMenu;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** 🗂 Die sechs Bereiche im Hauptmenü ({@code /menu}): alle Features als Knöpfe, niemand muss Befehle auswendig kennen. */
public final class MenuHub extends Menu {

    public record Entry(Material icon, String name, String desc, String command) {}

    public record Area(String title, Material icon, String desc, List<Entry> entries) {}

    public static final List<Area> AREAS = List.of(
            new Area("<aqua><bold>🏙 Stadt & Grundstück", Material.BRICKS, "Grundstück, Mieten, Häuser", List.of(
                    new Entry(Material.GRASS_BLOCK, "Mein Grundstück", "Einstellungen, Merge, Fertighäuser", "plot"),
                    new Entry(Material.OAK_SIGN, "Grundstücks-Markt", "Grundstücke kaufen", "plot markt"),
                    new Entry(Material.OAK_HANGING_SIGN, "Grundstück mieten", "Freie Grundstücke auf Zeit", "plot miete"),
                    new Entry(Material.BARREL, "Mietflächen", "Marktstand, Acker, Haus", "miete"),
                    new Entry(Material.RED_BED, "Möbel", "Für dein Haus", "moebel"),
                    new Entry(Material.MAP, "Stadtführer", "Alle Orte der Stadt", "stadt"),
                    new Entry(Material.SADDLE, "Kutsche", "Schnell durch die Stadt", "reise"),
                    new Entry(Material.PAPER, "Schwarzes Brett", "Suche & Biete", "brett"),
                    new Entry(Material.WRITABLE_BOOK, "Post", "Briefe & Pakete", "post"),
                    new Entry(Material.GOLD_BLOCK, "Stadtkasse", "Spenden & Stadt-Boni", "stadtkasse"),
                    new Entry(Material.CLOCK, "Kalender", "Kommende Events", "kalender"))),
            new Area("<gold><bold>💰 Geld & Handel", Material.GOLD_INGOT, "Handeln, sparen, gewinnen", List.of(
                    new Entry(Material.EMERALD, "Shop", "Kaufen & verkaufen", "shop"),
                    new Entry(Material.GOLDEN_HORSE_ARMOR, "Auktionshaus", "Von Spielern kaufen", "ah"),
                    new Entry(Material.CLOCK, "Börse", "Aktien mit Live-Kursen", "boerse"),
                    new Entry(Material.GOLD_INGOT, "Bank", "Konten & Überweisungen", "bank"),
                    new Entry(Material.GOLD_NUGGET, "Kredit", "Geld leihen", "kredit"),
                    new Entry(Material.PAPER, "Lotterie", "Jackpot am Sonntag", "lotterie"),
                    new Entry(Material.DIAMOND, "Itemwert", "Was ist dein Inventar wert?", "wert inv"),
                    new Entry(Material.PLAYER_HEAD, "Kopfgeld", "Liste der Gesuchten", "kopfgeld"),
                    new Entry(Material.SPAWNER, "Spawner", "Stapelbare Spawner", "spawner"),
                    new Entry(Material.ARMOR_STAND, "Minions", "Helfer für deine Insel", "minions"))),
            new Area("<red><bold>⚔ Abenteuer", Material.IRON_SWORD, "Kämpfen & entdecken", List.of(
                    new Entry(Material.MOSSY_STONE_BRICKS, "Gruft", "Dungeon für 1–4 Spieler", "gruft"),
                    new Entry(Material.BOOK, "Rezepte", "Boss-Siegel & Gerichte", "rezepte"),
                    new Entry(Material.ENCHANTED_BOOK, "Verzaubern", "Bohrer, Magnet, Holzfäller …", "verzaubern"),
                    new Entry(Material.PRISMARINE_CRYSTALS, "Talismane", "Dauerhafte Boni", "talismane"),
                    new Entry(Material.AMETHYST_SHARD, "Schmiede", "Aether-Ausrüstung", "schmiede"),
                    new Entry(Material.WRITTEN_BOOK, "Story", "Zwei Geschichten", "story"),
                    new Entry(Material.BUNDLE, "Schatzsuche", "Jede Woche neu", "schatz"))),
            new Area("<green><bold>🎮 Minispiele", Material.FEATHER, "Allein oder zusammen", List.of(
                    new Entry(Material.IRON_SWORD, "Kolosseum", "Duelle & Wellen", "arena"),
                    new Entry(Material.CRAFTING_TABLE, "Bauwettbewerb", "Bauen & bewerten", "bauwettbewerb"),
                    new Entry(Material.SNOW_BLOCK, "Spleef", "Boden weg, Gegner weg", "spleef"),
                    new Entry(Material.SNOWBALL, "Schneeballschlacht", "Rot gegen Blau", "schneeballschlacht"),
                    new Entry(Material.BOW, "Bogenschießen", "60 Sekunden zielen", "bogenschiessen"),
                    new Entry(Material.LARGE_FERN, "Verstecken", "In der Stadt", "verstecken"),
                    new Entry(Material.OAK_LEAVES, "Labyrinth", "Mit Fallen", "labyrinth"),
                    new Entry(Material.LEATHER_BOOTS, "Parkour", "Bestzeiten auf den Dächern", "parkour"),
                    new Entry(Material.SADDLE, "Rennen", "Pferde & Boote", "rennen"))),
            new Area("<light_purple><bold>🏆 Fortschritt", Material.GOLDEN_HELMET, "Sammeln & verbessern", List.of(
                    new Entry(Material.EXPERIENCE_BOTTLE, "Fähigkeiten", "Skills & Perks", "skills"),
                    new Entry(Material.CLOCK, "Herausforderungen", "Täglich & wöchentlich", "challenges"),
                    new Entry(Material.GOLDEN_HELMET, "Erfolge", "Medaillen sammeln", "erfolge"),
                    new Entry(Material.NETHER_STAR, "Prestige", "OneBlock neu starten", "prestige"),
                    new Entry(Material.ZOMBIE_HEAD, "Bestiarium", "Besiegte Monster", "bestiarium"),
                    new Entry(Material.CHISELED_BOOKSHELF, "Museum", "Seltene Items spenden", "museum"),
                    new Entry(Material.KNOWLEDGE_BOOK, "Sammelbuch", "Alles einmal finden", "sammelbuch"),
                    new Entry(Material.NAME_TAG, "Titel", "Für den Chat", "titel"),
                    new Entry(Material.CHERRY_LEAVES, "Insel-Stil", "Biom, Wetter & Zeit", "inselstil"),
                    new Entry(Material.SUNFLOWER, "Insel des Monats", "Aktueller Stand", "inselvote top"))),
            new Area("<yellow><bold>❤ Gemeinschaft & Extras", Material.CAKE, "Freunde, Pets, Belohnungen", List.of(
                    new Entry(Material.RED_BANNER, "Clan", "Bank, Tresor, Clan-HQ", "clans"),
                    new Entry(Material.POPPY, "Ehe", "Partner & gemeinsames Home", "ehe"),
                    new Entry(Material.BONE, "Haustiere", "Begleiter mit Boni", "pets"),
                    new Entry(Material.LEATHER, "Rucksack", "Mehr Platz unterwegs", "rucksack"),
                    new Entry(Material.LEATHER_CHESTPLATE, "Kosmetik", "Hüte, Flügel, Emotes", "kosmetik"),
                    new Entry(Material.LIME_DYE, "Voten", "Belohnung abholen", "vote"),
                    new Entry(Material.FILLED_MAP, "Gutschein-Code", "Code einlösen", "code"),
                    new Entry(Material.COMPASS, "Tutorial", "Rundgang starten", "tutorial"),
                    new Entry(Material.BOOK, "Hilfe", "Alle Befehle", "hilfe"))));

    /** Startprüfung: gibt es jeden Befehl hinter den Knöpfen wirklich? */
    static void check(GameplayPlugin plugin) {
        List<String> missing = AREAS.stream().flatMap(a -> a.entries().stream()).map(e -> e.command().split(" ")[0]).distinct()
                .filter(c -> plugin.getServer().getCommandMap().getCommand(c) == null).toList();
        if (missing.isEmpty()) plugin.getLogger().info("Menü-Befehle vollständig ✔");
        else plugin.getLogger().warning("Menü-Befehle fehlen: " + missing);
    }

    private final GameplayPlugin plugin;
    private final Area area;

    public MenuHub(GameplayPlugin plugin, Player viewer, Area area) {
        super(viewer, area.title(), 5);
        this.plugin = plugin;
        this.area = area;
    }

    @Override
    protected void build() {
        border();
        int slot = 10;
        for (Entry e : area.entries()) {
            if (slot % 9 == 8) slot += 2;
            button(slot++, ItemBuilder.of(e.icon()).name("<white>" + e.name()).lore("<gray>" + e.desc(), "<dark_gray>/" + e.command()).build(), c -> {
                viewer.closeInventory();
                viewer.performCommand(e.command());
            });
        }
        button(36, ItemBuilder.of(Material.ARROW).name("<yellow>◀ Zurück").build(), c -> new MainMenu(plugin, viewer).open());
        closeButton(40);
        fill();
    }
}
