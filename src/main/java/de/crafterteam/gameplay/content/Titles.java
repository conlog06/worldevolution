package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.ranks.ChatTitles;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;

/** 🏷 Titel im Chat ({@code /titel}): werden durch Story, Kolosseum, Fähigkeiten, Aufträge usw. freigeschaltet. */
public final class Titles implements Feature {

    private record Title(String id, String display, Material icon, String how, BiPredicate<Titles, UUID> unlocked) {}

    private final GameplayPlugin plugin;
    private final Features features;
    private final List<Title> titles;

    public Titles(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.titles = List.of(
                new Title("neuling", "<gray>Neuling", Material.OAK_SAPLING, "Von Anfang an", (t, u) -> true),
                new Title("himmelserbe", "<gold>Himmelserbe", Material.FEATHER, "„Das Erbe des Himmels“ vollenden", (t, u) -> t.n(u, "story:chapter") >= 11),
                new Title("buerger", "<aqua>Bürger von Tempest", Material.BELL, "„Das Herz von Tempest“ vollenden", (t, u) -> t.n(u, "story2:chapter") >= 11),
                new Title("haendler", "<yellow>Händler", Material.BARREL, "10 Verkäufe im eigenen Shop", (t, u) -> t.n(u, "story:shop_sales") >= 10),
                new Title("bauer", "<green>Bauer", Material.WHEAT, "Farmen-Fähigkeit Level 25", (t, u) -> t.lvl(u, Skills.Skill.FARMEN) >= 25),
                new Title("bergmann", "<gray>Bergmann", Material.IRON_PICKAXE, "Bergbau-Fähigkeit Level 25", (t, u) -> t.lvl(u, Skills.Skill.BERGBAU) >= 25),
                new Title("angler", "<blue>Angelkönig", Material.FISHING_ROD, "Fischen-Fähigkeit Level 25", (t, u) -> t.lvl(u, Skills.Skill.FISCHEN) >= 25),
                new Title("gladiator", "<red>Gladiator", Material.IRON_SWORD, "10 Duelle im Kolosseum gewinnen", (t, u) -> t.n(u, "arena:wins") >= 10),
                new Title("champion", "<dark_red>Champion", Material.NETHERITE_SWORD, "50 Duelle gewinnen", (t, u) -> t.n(u, "arena:wins") >= 50),
                new Title("wellenbrecher", "<gold>Wellenbrecher", Material.SHIELD, "Welle 20 im Kolosseum", (t, u) -> t.n(u, "arena:bestwave") >= 20),
                new Title("drachentoeter", "<light_purple>Sonnenbezwinger", Material.GOLD_BLOCK, "Gold-Dungeon besiegen", (t, u) -> t.n(u, "dungeon_gold") >= 1),
                new Title("patrizier", "<gold>Patrizier", Material.EMERALD, "Stadt-Ruf: Patrizier", (t, u) -> t.n(u, "ruf") >= Orders.RANKS[2]),
                new Title("legende", "<gradient:#ffd700:#ff8c00>Legende von Tempest", Material.NETHER_STAR, "Stadt-Ruf: Legende", (t, u) -> t.n(u, "ruf") >= Orders.RANKS[4]),
                new Title("meister", "<green>Meister", Material.EXPERIENCE_BOTTLE, "Fähigkeiten-Gesamtlevel 150", (t, u) -> t.total(u) >= 150),
                new Title("buergermeister", "<gold>Bürgermeister", Material.GOLDEN_HELMET, "Bürgermeister sein",
                        (t, u) -> u.toString().equals(t.features.store().global("mayor", ""))),
                new Title("wichtel", "<red>Weihnachtswichtel", Material.COOKIE, "50 Geschenke auspacken", (t, u) -> t.n(u, "presents") >= 50),
                new Title("architekt", "<aqua>Architekt", Material.BRICKS, "Schönstes Haus der Woche", (t, u) -> t.n(u, "haus:siege") >= 1),
                new Title("verteidiger", "<dark_green>Verteidiger von Tempest", Material.SHIELD, "3 Belagerungen abwehren", (t, u) -> t.n(u, "belagerung:siege") >= 3),
                new Title("neujahr", "<gradient:#ffd700:#ff4fd8>Silvesterkracher", Material.FIREWORK_ROCKET, "Neujahr auf dem Server feiern", (t, u) -> t.n(u, "silvester:anzahl") >= 1),
                new Title("spleefer", "<aqua>Schneeschaufler", Material.SNOWBALL, "10 Spleef-Runden gewinnen", (t, u) -> t.n(u, "spleef:wins") >= 10),
                new Title("schuetze", "<gold>Meisterschütze", Material.BOW, "50 Punkte beim Bogenschießen", (t, u) -> t.n(u, "bogen:best") >= 50),
                new Title("versteckt", "<green>Unauffindbar", Material.LARGE_FERN, "5× unentdeckt beim Verstecken", (t, u) -> t.n(u, "verstecken:wins") >= 5),
                new Title("irrgarten", "<dark_green>Labyrinth-Meister", Material.OAK_LEAVES, "10 Labyrinthe schaffen", (t, u) -> t.n(u, "maze:finishes") >= 10),
                new Title("prestige", "<gradient:#ffd700:#ff8c00>Aufsteiger", Material.NETHER_STAR, "Prestige 1 erreichen", (t, u) -> t.n(u, "prestige") >= 1),
                new Title("prestige5", "<gradient:#ff4fd8:#ffd700>Unsterblich", Material.BEACON, "Prestige 5 erreichen", (t, u) -> t.n(u, "prestige") >= 5),
                new Title("gruft", "<red>Gruftläufer", Material.CRYING_OBSIDIAN, "Alle Stufen der Gruft schaffen", (t, u) -> t.n(u, "gruft:tier") >= 5),
                new Title("kurator", "<gold>Kurator", Material.CHISELED_BOOKSHELF, "Sammlungswert 300 im Museum", (t, u) -> t.n(u, "museum:value") >= 300),
                new Title("baumeister", "<gold>Baumeister", Material.CRAFTING_TABLE, "5 Bauwettbewerbe gewinnen", (t, u) -> t.n(u, "bau:wins") >= 5));
    }

    long n(UUID u, String key) {
        return features.store().getLong(u, key);
    }

    int lvl(UUID u, Skills.Skill s) {
        Skills sk = features.get(Skills.class);
        return sk == null ? 0 : sk.level(u, s);
    }

    int total(UUID u) {
        Skills sk = features.get(Skills.class);
        return sk == null ? 0 : sk.totalLevel(u);
    }

    @Override
    public void enable() {
        ChatTitles.provider(u -> {
            if (!features.store().loaded(u)) return "";
            String id = features.store().get(u, "title:active", "");
            for (Title t : titles) {
                if (t.id().equals(id)) return "<dark_gray>[</dark_gray>" + t.display() + "<dark_gray>]</dark_gray> ";
            }
            return "";
        });
    }

    private final class TitleMenu extends Menu {
        TitleMenu(Player viewer) {
            super(viewer, "<gold><bold>🏷 Titel</bold></gold>", 6);
        }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            String active = features.store().get(u, "title:active", "");
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
            for (int i = 0; i < titles.size() && i < slots.length; i++) {
                Title t = titles.get(i);
                boolean ok = t.unlocked().test(Titles.this, u);
                boolean on = t.id().equals(active);
                button(slots[i], ItemBuilder.of(ok ? t.icon() : Material.GRAY_DYE).name((ok ? "" : "<dark_gray>🔒 ") + t.display())
                        .lore("<gray>" + t.how(), "", on ? "<success>✔ Aktiv – klicke zum Ablegen" : ok ? "<primary>▶ Klicke zum Tragen" : "<dark_gray>Noch nicht freigeschaltet")
                        .glow(on).build(), e -> {
                    if (!ok) return;
                    features.store().set(u, "title:active", on ? "" : t.id());
                    viewer.sendMessage(Text.prefixed(on ? "<gray>Titel abgelegt." : "<success>Du trägst jetzt den Titel " + t.display() + "<success>."));
                    refresh();
                });
            }
            closeButton(49);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "titel", List.of("title", "titles"), "Titel im Chat auswählen", (p, a) -> new TitleMenu(p).open());
    }
}
