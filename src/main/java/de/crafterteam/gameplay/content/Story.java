package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerFishEvent;

import java.util.List;
import java.util.UUID;

/**
 * 📜 Story-Questreihe „Das Erbe des Himmels“ mit Archivar Eldrin (NPC-Aktion STORY oder /story).
 * 11 Kapitel führen vom ersten Block bis zum Sonnengott im Gold-Dungeon.
 */
public final class Story implements Feature, Listener {

    private record Chapter(String title, String npc, String goal, String key, long need, Material icon, long coins, long crystals, String crate) {}

    private static final List<Chapter> CHAPTERS = List.of(
            new Chapter("Ankunft", "Willkommen, Reisender! Bevor ich dir von den Himmelsinseln erzähle – zeig mir, dass du anpacken kannst.",
                    "Baue 100 Blöcke ab", "story:blocks", 100, Material.WOODEN_PICKAXE, 2_000, 2, null),
            new Chapter("Die Wildnis", "In der Farmwelt lauern Monster. Halte sie in Schach!",
                    "Besiege 25 Monster", "story:kills", 25, Material.IRON_SWORD, 4_000, 3, null),
            new Chapter("Stille Wasser", "Die alten Schriften erwähnen Fische, die vom Himmel gefallen sind …",
                    "Fange 10 Fische", "story:fish", 10, Material.FISHING_ROD, 5_000, 3, "common"),
            new Chapter("Der Himmel ruft", "Ein Rahmen aus Glowstone, gefüllt mit Wasser – so öffnet sich das Tor zum Aether.",
                    "Betritt den Aether", "story:aether", 1, Material.GLOWSTONE, 8_000, 5, null),
            new Chapter("Wolkenhirte", "Hast du die Wolkenschafe gesehen? Ihre Wolle trägt dich über den Abgrund.",
                    "Schere 3 Wolkenschafe", "story:sheep", 3, Material.SHEARS, 8_000, 5, null),
            new Chapter("Kristalljäger", "Im Aether wächst Amethyst, durchzogen von Himmelskristall.",
                    "Baue 20 Amethyst im Aether ab", "story:amethyst", 20, Material.AMETHYST_SHARD, 12_000, 6, "epic"),
            new Chapter("Die Bronze-Prüfung", "Die Wächter der Tempel prüfen jeden, der nach Macht strebt. Beginne mit Bronze.",
                    "Besiege einen Bronze-Wächter", "dungeon_bronze", 1, Material.COPPER_BLOCK, 20_000, 8, "epic"),
            new Chapter("Schmied des Himmels", "Mit Kristall und Sternenstaub schmiedest du Rüstung, die den Wind trägt.",
                    "Schmiede ein Aether-Teil (/schmiede)", "story:forged", 1, Material.ANVIL, 20_000, 8, null),
            new Chapter("Die Silber-Prüfung", "Der Silberritter wartet. Ein Silber-Schlüssel öffnet seine Halle.",
                    "Besiege einen Silber-Wächter", "dungeon_silber", 1, Material.IRON_BLOCK, 40_000, 12, "mythic"),
            new Chapter("Weltenbezwinger", "Bosse erscheinen in allen Welten. Zeig, dass keiner dir standhält.",
                    "Besiege 3 Welt-Bosse", "story:bosses", 3, Material.WITHER_SKELETON_SKULL, 50_000, 15, "mythic"),
            new Chapter("Das Erbe des Himmels", "Solaris, der Sonnengott … Wenn du ihn besiegst, gehört das Erbe dir.",
                    "Besiege den Sonnengott (Gold-Dungeon)", "dungeon_gold", 1, Material.GOLD_BLOCK, 150_000, 40, "mythic"));

    private final GameplayPlugin plugin;
    private final Features features;

    public Story(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private int chapter(UUID u) {
        return (int) features.store().getLong(u, "story:chapter");
    }

    private long progress(UUID u, Chapter c) {
        return Math.min(c.need(), features.store().getLong(u, c.key()));
    }

    /* ── Zähler ───────────────────────────────────── */

    private void count(Player p, String key) {
        if (chapter(p.getUniqueId()) >= CHAPTERS.size()) return;
        Chapter c = CHAPTERS.get(chapter(p.getUniqueId()));
        if (!c.key().equals(key)) return;
        long v = features.store().add(p.getUniqueId(), key, 1);
        if (v == c.need()) {
            p.sendMessage(Text.prefixed("<gold>📜 Kapitel „" + c.title() + "“ erfüllt! <gray>Hol deine Belohnung: <primary>/story"));
            p.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"), Sound.Source.PLAYER, 0.8f, 1.4f));
        } else if (v < c.need() && (v % Math.max(1, c.need() / 4) == 0)) {
            p.sendActionBar(Text.mm("<gold>📜 " + c.goal() + " <white>" + v + "/" + c.need()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        count(e.getPlayer(), "story:blocks");
        if (e.getBlock().getType() == Material.AMETHYST_BLOCK && e.getBlock().getWorld().equals(plugin.aetherWorld())) {
            count(e.getPlayer(), "story:amethyst");
        }
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        Player k = e.getEntity().getKiller();
        if (k == null) return;
        if (plugin.boss().isBoss(e.getEntity())) count(k, "story:bosses");
        else if (e.getEntity() instanceof Monster) count(k, "story:kills");
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH) count(e.getPlayer(), "story:fish");
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        if (e.getPlayer().getWorld().equals(plugin.aetherWorld())) count(e.getPlayer(), "story:aether");
    }

    /* ── Menü ─────────────────────────────────────── */

    private void claim(Player p) {
        UUID u = p.getUniqueId();
        int idx = chapter(u);
        if (idx >= CHAPTERS.size()) return;
        Chapter c = CHAPTERS.get(idx);
        if (progress(u, c) < c.need()) return;
        features.store().set(u, "story:chapter", String.valueOf(idx + 1));
        CrafterAPI.economy().ifPresent(e -> e.deposit(u, c.coins()));
        plugin.boosters().addCrystals(u, c.crystals());
        if (c.crate() != null) {
            var crate = plugin.crates().byId(c.crate());
            if (crate != null) plugin.crates().giveKey(p, crate, 1);
        }
        p.showTitle(net.kyori.adventure.title.Title.title(Text.mm("<gold><bold>Kapitel " + (idx + 1) + " abgeschlossen"),
                Text.mm("<white>" + c.title())));
        p.playSound(Sound.sound(Key.key("minecraft", "ui.toast.challenge_complete"), Sound.Source.PLAYER, 1f, 1f));
        if (idx + 1 == CHAPTERS.size()) {
            plugin.getServer().broadcast(Text.prefixed("<gold>☀ <white>" + p.getName() + " <gray>hat <gold>„Das Erbe des Himmels“ <gray>vollendet!"));
        } else {
            Chapter next = CHAPTERS.get(idx + 1);
            p.sendMessage(Text.mm("<dark_gray>[<gold>Archivar Eldrin<dark_gray>] <white>" + next.npc()));
            p.sendMessage(Text.mm("<gray>Neues Ziel <dark_gray>» <white>" + next.goal()));
            // Zähler, die erst ab jetzt zählen, sauber starten (Dungeon-/Bosszähler bleiben)
            if (next.key().startsWith("story:") && !next.key().equals("story:forged")) features.store().set(u, next.key(), "0");
        }
    }

    private final class StoryMenu extends Menu {
        StoryMenu(Player viewer) {
            super(viewer, "<gold><bold>📜 Das Erbe des Himmels</bold></gold>", 4);
        }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            int current = chapter(u);
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 20, 21, 22, 23, 24};
            for (int i = 0; i < CHAPTERS.size(); i++) {
                Chapter c = CHAPTERS.get(i);
                if (i < current) {
                    item(slots[i], ItemBuilder.of(Material.LIME_STAINED_GLASS_PANE).amount(i + 1)
                            .name("<success>✔ Kapitel " + (i + 1) + ": " + c.title()).lore("<gray>" + c.goal()).build());
                } else if (i == current) {
                    long prog = progress(u, c);
                    boolean done = prog >= c.need();
                    button(slots[i], ItemBuilder.of(c.icon()).amount(i + 1)
                            .name("<gold><bold>Kapitel " + (i + 1) + ": " + c.title())
                            .lore("<dark_gray>Archivar Eldrin:", "<white><i>" + c.npc(), "",
                                  "<gray>Ziel <dark_gray>» <white>" + c.goal(), "<gray>Fortschritt <dark_gray>» <white>" + prog + "/" + c.need(), "",
                                  "<gray>Belohnung <dark_gray>» <gold>" + c.coins() + " Coins<gray>, <light_purple>" + c.crystals() + " Kristalle"
                                          + (c.crate() != null ? "<gray>, <white>" + c.crate() + "-Key" : ""),
                                  done ? "<success>▶ Klicke, um abzuschließen!" : "<gray>Noch nicht erfüllt").glow(done).build(), e -> {
                        claim(viewer);
                        open();
                    });
                } else {
                    item(slots[i], ItemBuilder.of(Material.GRAY_STAINED_GLASS_PANE).amount(i + 1)
                            .name("<dark_gray>🔒 Kapitel " + (i + 1)).lore("<gray>???").build());
                }
            }
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "story", List.of("geschichte", "eldrin"), "Story-Questreihe „Das Erbe des Himmels“", (p, a) -> new StoryMenu(p).open());
    }

    @Override
    public void onLoaded(Player player) {
        if (chapter(player.getUniqueId()) == 0 && features.store().getLong(player.getUniqueId(), "story:blocks") == 0) {
            player.sendMessage(Text.mm("<dark_gray>[<gold>Archivar Eldrin<dark_gray>] <white>Psst … ich habe eine Geschichte für dich. <primary>/story"));
        }
    }
}
