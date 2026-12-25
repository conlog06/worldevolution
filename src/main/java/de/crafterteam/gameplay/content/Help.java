package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** ❓ /hilfe: alle Befehle als Menü (Klick = ausführen) + Willkommensbuch beim ersten Join. */
public final class Help implements Feature {

    private record Entry(String cmd, String desc) {}

    private record Topic(String name, Material icon, List<Entry> entries) {}

    private static final List<Topic> TOPICS = List.of(
            new Topic("<green><bold>🌍 Start & Welten", Material.COMPASS, List.of(
                    new Entry("start", "Skyblock oder Citybuild wählen / weiterspielen"), new Entry("spawn", "Zur Spawn-Stadt"),
                    new Entry("stadt", "Stadtführer & Stadt-Warps"), new Entry("warp", "Warps & Farmwelten"),
                    new Entry("is", "Deine Insel (Skyblock)"), new Entry("city", "Dein Grundstück (Citybuild)"), new Entry("plot", "Grundstück: Monster, PvP, Besucher, Zeit"), new Entry("wert", "Itemwert ansehen"), new Entry("rezepte", "Eigene Rezepte: Boss-Siegel, Gerichte"), new Entry("minions", "Minions für deine Insel"), new Entry("kredit", "Kredit aufnehmen"), new Entry("kopfgeld", "Kopfgeld aussetzen"), new Entry("inselvote", "Insel des Monats"), new Entry("inselstil", "Biom, Wetter & Zeit deiner Insel"), new Entry("schneeballschlacht", "Schneeballschlacht im Kolosseum"),
                    new Entry("profile", "Profile wechseln"))),
            new Topic("<gold><bold>💰 Geld & Handel", Material.GOLD_INGOT, List.of(
                    new Entry("bank", "Konto & Überweisungen"), new Entry("shop", "Server-Shop"), new Entry("ah", "Auktionshaus"),
                    new Entry("boerse", "Börse mit Live-Kursen"), new Entry("shophilfe", "Eigenen Spieler-Shop bauen"),
                    new Entry("auftraege", "Tägliche Stadt-Aufträge & Ruf"), new Entry("spawner", "Stapelbare Spawner kaufen"))),
            new Topic("<yellow><bold>🏷 Stadtleben", Material.BARREL, List.of(
                    new Entry("miete", "Marktstand, Acker, Waldstück, Haus mieten"), new Entry("arena", "Kolosseum: Duelle & Wellen"),
                    new Entry("turnier", "Turnier-Abend im Kolosseum"), new Entry("events", "Stadt-Events dieser Woche"),
                    new Entry("wahl", "Bürgermeister-Wahl"), new Entry("pferd", "Stadtpferd rufen"),
                    new Entry("reise", "Kutschfahrt zu anderen Vierteln"), new Entry("moebel", "Möbel fürs eigene Haus"),
                    new Entry("brett", "Schwarzes Brett: Suche & Biete"), new Entry("haus", "Haus bewerten, Gästebuch, klingeln"),
                    new Entry("haendler", "Wo ist der fahrende Händler?"), new Entry("stadtkasse", "Stadtkasse & Steuern"),
                    new Entry("kalender", "Kommende Events"), new Entry("post", "Briefe & Pakete"))),
            new Topic("<green><bold>🎮 Minispiele", Material.FEATHER, List.of(
                    new Entry("parkour", "Dach-Parkour mit Bestzeiten"), new Entry("rennen", "Pferde- & Bootsrennen mit Wetten"),
                    new Entry("schatz", "Wöchentliche Schatzsuche"), new Entry("clankrieg", "Clan gegen Clan im Kolosseum"),
                    new Entry("belagerung", "Belagerung der Stadt"), new Entry("spleef", "Spleef im Kolosseum"),
                    new Entry("bogenschiessen", "Bogenschießen (60 Sekunden)"), new Entry("verstecken", "Verstecken in der Stadt"),
                    new Entry("labyrinth", "Labyrinth mit Fallen"), new Entry("gruft", "Dungeon mit Wellen & Endboss (1–4 Spieler)"),
                    new Entry("lotterie", "Wöchentliche Lotterie"), new Entry("bauwettbewerb", "Bauwettbewerb mit Abstimmung"))),
            new Topic("<gold><bold>🏆 Fortschritt", Material.GOLDEN_HELMET, List.of(
                    new Entry("erfolge", "115 Erfolge mit Medaillen"), new Entry("challenges", "Tages- & Wochenaufgaben"),
                    new Entry("sammelbuch", "Sammelbuch"), new Entry("bestiarium", "Besiegte Monster & Schadensboni"),
                    new Entry("museum", "Seltene Items spenden"), new Entry("talismane", "Talismane mit Dauerboni"),
                    new Entry("verzaubern", "Eigene Verzauberungen"), new Entry("prestige", "OneBlock neu starten für Boni"))),
            new Topic("<light_purple><bold>📜 Abenteuer", Material.WRITABLE_BOOK, List.of(
                    new Entry("story", "Zwei Geschichten mit NPCs"), new Entry("skills", "Fähigkeiten & Perks"),
                    new Entry("schmiede", "Aether-Ausrüstung schmieden"), new Entry("quests", "Tägliche Quests"),
                    new Entry("advent", "Adventskalender (Dezember)"))),
            new Topic("<red><bold>🛡 Gemeinschaft", Material.RED_BANNER, List.of(
                    new Entry("clans", "Clan: Bank, Tresor, Home"), new Entry("clanwar", "Wöchentlicher Clan-Wettbewerb"),
                    new Entry("duell", "Spieler herausfordern"), new Entry("tpa", "Zu einem Spieler teleportieren"),
                    new Entry("clanlevel", "Clan-Level, Perks & Clan-Aufgaben"), new Entry("heiraten", "Einen Spieler heiraten"))),
            new Topic("<aqua><bold>✨ Extras", Material.NAME_TAG, List.of(
                    new Entry("pets", "Haustiere"), new Entry("titel", "Titel im Chat"), new Entry("crates", "Kisten & Schlüssel"),
                    new Entry("daily", "Tägliche Belohnung"), new Entry("rucksack", "Tragbarer Zusatzspeicher"),
                    new Entry("sortieren", "Inventar sortieren"), new Entry("code", "Gutschein-Code einlösen"), new Entry("vote", "Voten & Belohnung holen"),
                    new Entry("tutorial", "Rundgang für neue Spieler"), new Entry("afk", "AFK an/aus"), new Entry("kosmetik", "Hüte, Flügel, Spuren & Emotes"),
                    new Entry("hilfe buch", "Willkommensbuch erneut lesen"))));

    private final GameplayPlugin plugin;
    private final Features features;

    public Help(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        Lang.configure(plugin.getConfig().getString("lang.force"));
        de.crafterteam.core.text.I18n.setEnabled(plugin.getConfig().getBoolean("lang.translate", true)
                && !"de".equalsIgnoreCase(plugin.getConfig().getString("lang.force")));
    }

    private final class HelpMenu extends Menu {
        HelpMenu(Player viewer) {
            super(viewer, Lang.t(viewer, "<gold><bold>❓ Hilfe", "<gold><bold>❓ Help"), 6);
        }

        @Override
        protected String background() {
            return "stadt";
        }

        @Override
        protected void build() {
            border();
            int[] slots = {19, 21, 23, 25, 28, 30, 32, 34};
            for (int i = 0; i < TOPICS.size(); i++) {
                Topic t = TOPICS.get(i);
                String[] lore = new String[t.entries().size() + 2];
                for (int k = 0; k < t.entries().size(); k++) {
                    Entry e = t.entries().get(k);
                    lore[k] = "<yellow>/" + e.cmd() + " <dark_gray>» <gray>" + Lang.tr(viewer, e.desc());
                }
                lore[lore.length - 2] = "";
                lore[lore.length - 1] = Lang.t(viewer, "<primary>▶ Klicke für die Befehle", "<primary>▶ Click for the commands");
                button(slots[i], ItemBuilder.of(t.icon()).name(Lang.tr(viewer, t.name())).lore(lore).build(), e -> new TopicMenu(viewer, t).open());
            }
            button(40, ItemBuilder.of(Material.WRITTEN_BOOK).name(Lang.t(viewer, "<white><bold>📖 Willkommensbuch", "<white><bold>📖 Welcome book"))
                            .lore(Lang.t(viewer, "<gray>Das Wichtigste in 2 Minuten", "<gray>The essentials in 2 minutes")).build(),
                    e -> { viewer.closeInventory(); openBook(viewer); });
            closeButton(49);
            fill();
        }
    }

    private final class TopicMenu extends Menu {
        private final Topic topic;

        TopicMenu(Player viewer, Topic topic) {
            super(viewer, Lang.tr(viewer, topic.name()), 6);
            this.topic = topic;
        }

        @Override
        protected String background() {
            return "stadt";
        }

        @Override
        protected void build() {
            border();
            int[] slots = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
            for (int i = 0; i < topic.entries().size(); i++) {
                Entry e = topic.entries().get(i);
                button(slots[i], ItemBuilder.of(topic.icon()).name("<yellow>/" + e.cmd()).lore("<gray>" + Lang.tr(viewer, e.desc()), "",
                        Lang.t(viewer, "<primary>▶ Ausführen", "<primary>▶ Run")).build(), ev -> {
                    viewer.closeInventory();
                    viewer.performCommand(e.cmd());
                });
            }
            button(49, ItemBuilder.of(Material.ARROW).name(Lang.t(viewer, "<white>« Zurück", "<white>« Back")).build(), ev -> new HelpMenu(viewer).open());
            fill();
        }
    }

    private void openBook(Player p) {
        if (Lang.en(p)) {
            Component[] en = {
                    Text.mm("<dark_purple><bold>Welcome to</bold>\n<gold><bold>WorldEvolution!</bold></gold>\n\n<black>You start in <dark_aqua>TempestCity</dark_aqua>, the capital.\n\n"
                            + "Choose your path:\n<dark_aqua>☁ Skyblock</dark_aqua> – one block in the void\n<gold>🏙 Citybuild</gold> – your own plot\n\n<dark_gray>/start"),
                    Text.mm("<dark_purple><bold>The city</bold></dark_purple>\n\n<black>• <dark_green>NPCs</dark_green> at the palace square open every menu\n"
                            + "• <dark_green>/stadt</dark_green> takes you anywhere\n• Rent a <gold>market stall</gold>, <gold>field</gold>, <gold>forest</gold> or a <gold>house</gold>: /miete\n"
                            + "• <dark_red>Colosseum</dark_red>: /arena · coaches: /reise"),
                    Text.mm("<dark_purple><bold>Stories</bold></dark_purple>\n\n<black>Archivist <gold>Eldrin</gold> at the palace tells of the <dark_aqua>Legacy of the Sky</dark_aqua>.\n\n"
                            + "Merchant <gold>Selma</gold> at the market shows you how to get rich in Tempest.\n\nParticles above an NPC = a quest for you!\n\n<dark_gray>/story"),
                    Text.mm("<dark_purple><bold>Earning money</bold></dark_purple>\n\n<black>• City orders: /auftraege\n• Your own shop at a market stall\n• Stock market: /boerse\n"
                            + "• Jobs, skills, challenges\n• Colosseum waves\n\n<dark_red>Important:</dark_red> rented areas are freed after 120 days without login!"),
                    Text.mm("<dark_purple><bold>Questions?</bold></dark_purple>\n\n<black>Find every command with\n\n<gold><bold>/hilfe</bold></gold> or <gold><bold>/guide</bold></gold>\n\n"
                            + "Have fun on\n<dark_aqua><bold>CrafterTeam</bold></dark_aqua>!")};
            p.openBook(Book.book(Text.mm("Welcome"), Text.mm("CrafterTeam"), en));
            return;
        }
        Component[] pages = {
                Text.mm("<dark_purple><bold>Willkommen in</bold>\n<gold><bold>WorldEvolution!</bold></gold>\n\n<black>Du startest in <dark_aqua>TempestCity</dark_aqua>, der Hauptstadt.\n\n"
                        + "Wähle deinen Weg:\n<dark_aqua>☁ Skyblock</dark_aqua> – ein Block im Nichts\n<gold>🏙 Citybuild</gold> – dein eigenes Grundstück\n\n<dark_gray>/start"),
                Text.mm("<dark_purple><bold>Die Stadt</bold></dark_purple>\n\n<black>• <dark_green>NPCs</dark_green> auf dem Palast-Vorplatz öffnen alle Menüs\n"
                        + "• <dark_green>/stadt</dark_green> bringt dich überall hin\n• Miete einen <gold>Marktstand</gold>, <gold>Acker</gold>, <gold>Wald</gold> oder ein <gold>Haus</gold>: /miete\n"
                        + "• <dark_red>Kolosseum</dark_red>: /arena"),
                Text.mm("<dark_purple><bold>Geschichten</bold></dark_purple>\n\n<black>Archivar <gold>Eldrin</gold> am Palast erzählt vom <dark_aqua>Erbe des Himmels</dark_aqua>.\n\n"
                        + "Händlerin <gold>Selma</gold> am Markt zeigt dir, wie man in Tempest reich wird.\n\nPartikel über einem NPC = er hat eine Aufgabe für dich!\n\n<dark_gray>/story"),
                Text.mm("<dark_purple><bold>Geld verdienen</bold></dark_purple>\n\n<black>• Stadt-Aufträge: /auftraege\n• Eigener Shop am Marktstand\n• Börse: /boerse\n"
                        + "• Jobs & Fähigkeiten\n• Kolosseum-Wellen\n\n<dark_red>Wichtig:</dark_red> Mietflächen werden nach 120 Tagen ohne Login frei!"),
                Text.mm("<dark_purple><bold>Noch Fragen?</bold></dark_purple>\n\n<black>Alle Befehle findest du mit\n\n<gold><bold>/hilfe</bold></gold>\n\n"
                        + "Viel Spaß auf\n<dark_aqua><bold>CrafterTeam</bold></dark_aqua>!")};
        p.openBook(Book.book(Text.mm("Willkommen"), Text.mm("CrafterTeam"), pages));
    }

    @Override
    public void onLoaded(Player p) {
        if (!plugin.getConfig().getBoolean("help.book-on-first-join", true)) return;
        if (features.store().get(p.getUniqueId(), "help:book", "0").equals("1")) return;
        features.store().set(p.getUniqueId(), "help:book", "1");
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && p.getOpenInventory().getTopInventory().getSize() <= 5) openBook(p);
        }, 20L * 8);
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "hilfe", List.of("befehle", "commands", "helpme", "guide", "tipps"), "Alle Befehle & Willkommensbuch", (p, a) -> {
            if (a.length > 0 && a[0].equalsIgnoreCase("buch")) openBook(p);
            else new HelpMenu(p).open();
        });
    }
}
