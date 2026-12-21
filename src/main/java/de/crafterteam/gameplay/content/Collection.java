package de.crafterteam.gameplay.content;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 📖 Sammelbuch ({@code /sammelbuch}): Fische, Haustiere, Bosse, Story-Kapitel, Möbel, Parkour-Strecken & Erfolge auf einen Blick. */
public final class Collection implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;

    public Collection(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private static String bar(long have, long total) {
        int fill = (int) (total == 0 ? 0 : have * 12 / total);
        return "<green>" + "■".repeat(fill) + "<dark_gray>" + "■".repeat(12 - fill) + " <white>" + (total == 0 ? 0 : have * 100 / total) + "%";
    }

    private record Entry(String name, Material icon, boolean have, String extra) {}

    private final class Book extends Menu {
        Book(Player viewer) {
            super(viewer, "<gold><bold>📖 Sammelbuch", 5);
        }

        private void section(int slot, Material icon, String title, List<Entry> entries, String hint) {
            long have = entries.stream().filter(Entry::have).count();
            button(slot, ItemBuilder.of(icon).name("<gold><bold>" + title).glow(have == entries.size() && !entries.isEmpty())
                    .lore("<gray>Gesammelt: <white>" + have + " / " + entries.size(), bar(have, entries.size()), "", hint.isEmpty() ? "<primary>▶ Details" : hint).build(),
                    e -> new Page(viewer, title, entries).open());
        }

        @Override
        protected void build() {
            border();
            var u = viewer.getUniqueId();
            var store = features.store();
            // Fische (pro Seltenheit)
            var fishing = plugin.fishing();
            if (fishing != null) {
                Set<Integer> got = fishing.collectionOf(u);
                long total = fishing.all().size(), have = fishing.all().stream().filter(f -> got.contains(f.id())).count();
                List<String> lore = new ArrayList<>();
                lore.add("<gray>Gesammelt: <white>" + have + " / " + total);
                lore.add(bar(have, total));
                lore.add("");
                for (var r : de.crafterteam.gameplay.fishing.FishingManager.Rarity.values()) {
                    long t = fishing.all().stream().filter(f -> f.rarity() == r).count();
                    long h = fishing.all().stream().filter(f -> f.rarity() == r && got.contains(f.id())).count();
                    lore.add("<gray>" + r.name().charAt(0) + r.name().substring(1).toLowerCase(Locale.ROOT) + ": <white>" + h + "/" + t);
                }
                lore.add("");
                lore.add("<primary>▶ /fische");
                button(11, ItemBuilder.of(Material.TROPICAL_FISH).name("<aqua><bold>Fische").lore(lore).build(), e -> viewer.performCommand("fische"));
            }
            // Haustiere
            List<Entry> pets = new ArrayList<>();
            for (String[] p : Pets.catalog()) {
                Material m = Material.matchMaterial(p[2]);
                pets.add(new Entry(p[1], m == null ? Material.BONE : m, "1".equals(store.get(u, "pet:" + p[0], "0")), ""));
            }
            section(13, Material.LEAD, "Haustiere", pets, "");
            // Bosse
            List<Entry> bosses = new ArrayList<>();
            var bm = plugin.boss();
            if (bm != null) for (String[] b : bm.catalog()) {
                long kills = store.getLong(u, "boss:kills:" + b[0]);
                bosses.add(new Entry(b[1], Material.WITHER_SKELETON_SKULL, kills > 0, kills > 0 ? kills + "× besiegt" : ""));
            }
            section(15, Material.WITHER_SKELETON_SKULL, "Bosse", bosses, "");
            // Story
            List<Entry> story = new ArrayList<>();
            Story s = features.get(Story.class);
            if (s != null) {
                int[] pr = s.progress(u);
                for (int i = 0; i < pr[1]; i++) story.add(new Entry("Himmel · Kapitel " + (i + 1), Material.FEATHER, i < pr[0], ""));
                for (int i = 0; i < pr[3]; i++) story.add(new Entry("Stadt · Kapitel " + (i + 1), Material.BELL, i < pr[2], ""));
            }
            section(29, Material.BOOK, "Geschichten", story, "");
            // Möbel
            List<Entry> furn = new ArrayList<>();
            for (Furniture.Type t : Furniture.Type.values())
                furn.add(new Entry(t.label, Material.PAPER, "1".equals(store.get(u, "moebel:typ:" + t.name().toLowerCase(Locale.ROOT), "0")), ""));
            section(31, Material.RED_BED, "Möbel", furn, "");
            // Parkour
            List<Entry> pk = new ArrayList<>();
            for (var e : store.globalsWithPrefix("parkour:course:").entrySet()) {
                if (e.getValue().isBlank()) continue;
                String name = e.getKey().substring("parkour:course:".length());
                long best = store.getLong(u, "parkour:best:" + name.toLowerCase(Locale.ROOT));
                pk.add(new Entry(name, Material.FEATHER, best > 0, ""));
            }
            section(33, Material.FEATHER, "Parkour-Strecken", pk, "");
            // Erfolge
            Trophies tr = features.get(Trophies.class);
            if (tr != null) {
                int have = tr.total(u), total = tr.categories().size() * 5;
                button(22, ItemBuilder.of(Material.PAPER).model(6502).name("<gold><bold>Erfolge")
                        .lore("<gray>Freigeschaltet: <white>" + have + " / " + total, bar(have, total), "", "<primary>▶ /erfolge").build(),
                        e -> viewer.performCommand("erfolge"));
            }
            closeButton(40);
            fill();
        }
    }

    private final class Page extends Menu {
        private final List<Entry> entries;

        Page(Player viewer, String title, List<Entry> entries) {
            super(viewer, "<gold><bold>📖 " + title, 6);
            this.entries = entries;
        }

        @Override
        protected void build() {
            border();
            int[] slots = new int[28];
            int k = 0;
            for (int row = 1; row <= 4; row++) for (int col = 1; col <= 7; col++) slots[k++] = row * 9 + col;
            for (int i = 0; i < entries.size() && i < slots.length; i++) {
                Entry e = entries.get(i);
                item(slots[i], e.have()
                        ? ItemBuilder.of(e.icon()).name("<green>✔ <white>" + e.name()).lore(e.extra().isEmpty() ? List.of("<green>gesammelt") : List.of("<gray>" + e.extra())).build()
                        : ItemBuilder.of(Material.GRAY_DYE).name("<dark_gray>??? <gray>" + e.name()).lore("<dark_gray>noch nicht gesammelt").build());
            }
            button(49, ItemBuilder.of(Material.ARROW).name("<gray>« Zurück").build(), e -> new Book(viewer).open());
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "sammelbuch", List.of("sammlung", "collection", "kompendium"), "Sammelbuch", (p, a) -> new Book(p).open());
    }
}
