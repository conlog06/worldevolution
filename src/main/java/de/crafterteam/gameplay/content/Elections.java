package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 🏛 Bürgermeister-Wahl (monatlich): Kandidatur bis zum 20., Abstimmung bis Monatsende.
 * Der Sieger regiert den nächsten Monat, bekommt ein Tagesgehalt und wählt einen Stadt-Bonus für alle.
 */
public final class Elections implements Feature {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    public enum Perk {
        ERNTEFEST("erntefest", "<green>🌾 Erntefest", "Doppelte Farmen-XP für alle", Material.WHEAT),
        BERGBAUFEST("bergbaufest", "<aqua>⛏ Bergbaufest", "Doppelte Bergbau-XP für alle", Material.DIAMOND_PICKAXE),
        KAMPFGEIST("kampfgeist", "<red>⚔ Kampfgeist", "Doppelte Kampf-XP für alle", Material.IRON_SWORD),
        STEUERFREI("steuerfrei", "<gold>💰 Steuerfrei", "Keine Börsengebühr", Material.GOLD_INGOT),
        STERNENNACHT("sternennacht", "<yellow>✦ Sternennacht", "Doppelt so viele Sternschnuppen", Material.GLOWSTONE_DUST);

        public final String id, label, desc;
        public final Material icon;

        Perk(String id, String label, String desc, Material icon) {
            this.id = id; this.label = label; this.desc = desc; this.icon = icon;
        }
    }

    private final GameplayPlugin plugin;
    private final Features features;

    public Elections(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private String term() {
        return YearMonth.now(ZONE).toString();
    }

    private boolean candidacyOpen() {
        return LocalDate.now(ZONE).getDayOfMonth() <= plugin.getConfig().getInt("elections.candidacy-until-day", 20);
    }

    private Store s() {
        return features.store();
    }

    public UUID mayor() {
        String v = s().global("mayor", "");
        try { return v.isEmpty() ? null : UUID.fromString(v); } catch (IllegalArgumentException e) { return null; }
    }

    public boolean perkActive(String id) {
        return mayor() != null && s().global("mayor:perk", "").equals(id);
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::checkTermEnd, 20L * 40, 20L * 300);
    }

    private void checkTermEnd() {
        String last = YearMonth.now(ZONE).minusMonths(1).toString();
        if (s().global("election:done:" + last, "0").equals("1")) return;
        s().setGlobal("election:done:" + last, "1");
        var votes = tally(last);
        if (votes.isEmpty()) return;
        var winner = votes.getFirst();
        s().setGlobal("mayor", winner.getKey().toString());
        s().setGlobal("mayor:perk", "");
        s().setGlobal("mayor:term", term());
        String name = plugin.getServer().getOfflinePlayer(winner.getKey()).getName();
        plugin.getServer().broadcast(Text.mm("<gold><bold>🏛 Neuer Bürgermeister: </bold><white>" + name
                + " <gray>(" + winner.getValue() + " Stimmen) – Glückwunsch!"));
        Discord.post(features, "wahl", "🏛 Neuer Bürgermeister", name + " wurde mit " + winner.getValue() + " Stimmen gewählt!", 0x3498DB);
    }

    private List<Map.Entry<UUID, Long>> tally(String term) {
        String prefix = "vote:" + term + ":";
        Map<UUID, Long> count = new java.util.HashMap<>();
        for (String cand : candidates(term)) count.put(UUID.fromString(cand), 0L);
        s().globalsWithPrefix(prefix).forEach((k, v) -> {
            try { count.merge(UUID.fromString(v), 1L, Long::sum); } catch (IllegalArgumentException ignored) { }
        });
        List<Map.Entry<UUID, Long>> list = new ArrayList<>(count.entrySet());
        list.sort(Map.Entry.<UUID, Long>comparingByValue(Comparator.reverseOrder()));
        return list;
    }

    private List<String> candidates(String term) {
        String v = s().global("cand:" + term, "");
        return v.isEmpty() ? new ArrayList<>() : new ArrayList<>(List.of(v.split(",")));
    }

    @Override
    public void onLoaded(Player p) {
        if (p.getUniqueId().equals(mayor())) {
            String today = LocalDate.now(ZONE).toString();
            if (!today.equals(s().get(p.getUniqueId(), "mayor:salary", ""))) {
                s().set(p.getUniqueId(), "mayor:salary", today);
                long salary = plugin.getConfig().getLong("elections.daily-salary", 10_000);
                CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), salary));
                p.sendMessage(Text.prefixed("<gold>🏛 Bürgermeister-Gehalt: <white>" + salary + " Coins"));
            }
            if (s().global("mayor:perk", "").isEmpty()) {
                p.sendMessage(Text.prefixed("<gold>🏛 Wähle deinen Stadt-Bonus: <primary>/wahl bonus"));
            }
        }
    }

    private ItemStack head(UUID u, String name, List<String> lore) {
        ItemStack it = ItemBuilder.of(Material.PLAYER_HEAD).name(name).lore(lore.toArray(String[]::new)).build();
        if (it.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(plugin.getServer().getOfflinePlayer(u));
            it.setItemMeta(meta);
        }
        return it;
    }

    private final class VoteMenu extends Menu {
        VoteMenu(Player viewer) {
            super(viewer, "<gold><bold>🏛 Bürgermeister-Wahl</bold></gold>", 4);
        }

        @Override
        protected void build() {
            border();
            String t = term();
            String myVote = s().global("vote:" + t + ":" + viewer.getUniqueId(), "");
            var tally = tally(t);
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
            for (int i = 0; i < Math.min(slots.length, tally.size()); i++) {
                var e = tally.get(i);
                UUID u = e.getKey();
                String name = plugin.getServer().getOfflinePlayer(u).getName();
                boolean mine = myVote.equals(u.toString());
                button(slots[i], head(u, "<white>" + name, List.of("<gray>Stimmen <dark_gray>» <gold>" + e.getValue(), "",
                        mine ? "<success>✔ Deine Stimme" : "<primary>▶ Klicke, um zu wählen")), ev -> {
                    s().setGlobal("vote:" + t + ":" + viewer.getUniqueId(), u.toString());
                    viewer.sendMessage(Text.prefixed("<success>Du hast für <white>" + name + " <success>gestimmt."));
                    Story story = features.get(Story.class);
                    if (story != null && features.store().getLong(viewer.getUniqueId(), "story:vote") == 0) story.bump(viewer, "story:vote", 1);
                    open();
                });
            }
            UUID m = mayor();
            item(4, ItemBuilder.of(Material.BELL).name("<gold>Amtierend: <white>" + (m == null ? "niemand" : plugin.getServer().getOfflinePlayer(m).getName()))
                    .lore("<gray>Stadt-Bonus <dark_gray>» " + perkLabel(),
                          "<gray>Wahl " + t + " endet am Monatsende",
                          candidacyOpen() ? "<yellow>/wahl kandidieren <gray>(" + plugin.getConfig().getLong("elections.candidacy-cost", 50_000) + " Coins, bis zum "
                                  + plugin.getConfig().getInt("elections.candidacy-until-day", 20) + ".)" : "<gray>Kandidatur geschlossen").build());
            fill();
        }
    }

    private String perkLabel() {
        String id = s().global("mayor:perk", "");
        for (Perk p : Perk.values()) if (p.id.equals(id)) return p.label;
        return "<gray>keiner";
    }

    private final class PerkMenu extends Menu {
        PerkMenu(Player viewer) {
            super(viewer, "<gold><bold>🏛 Stadt-Bonus wählen</bold></gold>", 3);
        }

        @Override
        protected void build() {
            border();
            int[] slots = {11, 12, 13, 14, 15};
            Perk[] all = Perk.values();
            for (int i = 0; i < all.length; i++) {
                Perk p = all[i];
                button(slots[i], ItemBuilder.of(p.icon).name(p.label).lore("<gray>" + p.desc, "", "<primary>▶ Für diesen Monat festlegen").build(), e -> {
                    if (!s().global("mayor:perk", "").isEmpty()) return;
                    s().setGlobal("mayor:perk", p.id);
                    plugin.getServer().broadcast(Text.mm("<gold>🏛 Der Bürgermeister hat den Stadt-Bonus gewählt: " + p.label + " <gray>– " + p.desc));
                    viewer.closeInventory();
                });
            }
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "wahl", List.of("buergermeister", "election"), "Bürgermeister-Wahl", (p, a) -> {
            String sub = a.length > 0 ? a[0].toLowerCase() : "";
            switch (sub) {
                case "kandidieren" -> {
                    if (!candidacyOpen()) { p.sendMessage(Text.prefixed("<error>Die Kandidatur ist für diesen Monat geschlossen.")); return; }
                    List<String> c = candidates(term());
                    if (c.contains(p.getUniqueId().toString())) { p.sendMessage(Text.prefixed("<gray>Du kandidierst bereits.")); return; }
                    long cost = plugin.getConfig().getLong("elections.candidacy-cost", 50_000);
                    if (!CrafterAPI.economy().map(e -> e.withdraw(p.getUniqueId(), cost)).orElse(false)) {
                        p.sendMessage(Text.prefixed("<error>Kandidatur kostet " + cost + " Coins."));
                        return;
                    }
                    c.add(p.getUniqueId().toString());
                    s().setGlobal("cand:" + term(), String.join(",", c));
                    plugin.getServer().broadcast(Text.prefixed("<gold>🏛 <white>" + p.getName() + " <gray>kandidiert als Bürgermeister! <primary>/wahl"));
                }
                case "bonus" -> {
                    if (!p.getUniqueId().equals(mayor())) { p.sendMessage(Text.prefixed("<error>Nur der Bürgermeister.")); return; }
                    if (!s().global("mayor:perk", "").isEmpty()) { p.sendMessage(Text.prefixed("<gray>Der Bonus steht schon: " + perkLabel())); return; }
                    new PerkMenu(p).open();
                }
                default -> new VoteMenu(p).open();
            }
        });
    }
}
