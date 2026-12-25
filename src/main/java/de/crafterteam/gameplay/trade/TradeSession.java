package de.crafterteam.gameplay.trade;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 🔄 Trade-System: Beide Spieler legen Items rein (Klick ins eigene Inventar),
 * bestätigen – erst wenn BEIDE bestätigt haben, werden die Items getauscht.
 * Jede Änderung hebt Bestätigungen auf. Schließen = Abbruch mit Rückgabe.
 */
public final class TradeSession {

    private static final int[] OWN_SLOTS = {10, 11, 12, 19, 20, 21, 28, 29, 30, 37, 38, 39};
    private static final int[] OTHER_SLOTS = {14, 15, 16, 23, 24, 25, 32, 33, 34, 41, 42, 43};

    private final GameplayPlugin plugin;
    private final Player playerA;
    private final Player playerB;
    private final List<ItemStack> itemsA = new ArrayList<>();
    private final List<ItemStack> itemsB = new ArrayList<>();
    private boolean confirmedA;
    private boolean confirmedB;
    private boolean finished;
    private TradeMenu menuA;
    private TradeMenu menuB;

    public TradeSession(GameplayPlugin plugin, Player playerA, Player playerB) {
        this.plugin = plugin;
        this.playerA = playerA;
        this.playerB = playerB;
    }

    public void start() {
        if (de.crafterteam.gameplay.content.SafeInventory.active(playerA) || de.crafterteam.gameplay.content.SafeInventory.active(playerB)
                || playerA.getGameMode() == org.bukkit.GameMode.CREATIVE || playerB.getGameMode() == org.bukkit.GameMode.CREATIVE) return; // Minispiel-/Kreativ-Items bleiben drin
        menuA = new TradeMenu(playerA);
        menuB = new TradeMenu(playerB);
        menuA.open();
        menuB.open();
    }

    private List<ItemStack> itemsOf(Player player) { return player.equals(playerA) ? itemsA : itemsB; }
    private List<ItemStack> otherItemsOf(Player player) { return player.equals(playerA) ? itemsB : itemsA; }
    private Player otherOf(Player player) { return player.equals(playerA) ? playerB : playerA; }
    private boolean confirmedOf(Player player) { return player.equals(playerA) ? confirmedA : confirmedB; }

    private void setConfirmed(Player player, boolean value) {
        if (player.equals(playerA)) confirmedA = value; else confirmedB = value;
    }

    private void refreshBoth() {
        menuA.refresh();
        menuB.refresh();
    }

    private void tryComplete() {
        if (!confirmedA || !confirmedB || finished) return;
        finished = true;
        de.crafterteam.gameplay.content.Ledger.log("trade", playerA.getUniqueId(), playerB.getUniqueId(), 0,
                playerA.getName() + " gibt: " + de.crafterteam.gameplay.content.Ledger.items(itemsA) + " | " + playerB.getName() + " gibt: " + de.crafterteam.gameplay.content.Ledger.items(itemsB));
        give(playerA, itemsB);
        give(playerB, itemsA);
        playerA.sendMessage(Text.prefixed("<success>Trade abgeschlossen!"));
        playerB.sendMessage(Text.prefixed("<success>Trade abgeschlossen!"));
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            playerA.closeInventory();
            playerB.closeInventory();
        });
    }

    private void cancel(Player closer) {
        if (finished) return;
        finished = true;
        give(playerA, itemsA);
        give(playerB, itemsB);
        playerA.sendMessage(Text.prefixed("<error>Trade abgebrochen."));
        playerB.sendMessage(Text.prefixed("<error>Trade abgebrochen."));
        Player other = otherOf(closer);
        plugin.getServer().getScheduler().runTask(plugin, () -> other.closeInventory());
    }

    private void give(Player player, List<ItemStack> items) {
        for (ItemStack item : items) {
            player.getInventory().addItem(item).values().forEach(rest ->
                    player.getWorld().dropItemNaturally(player.getLocation(), rest));
        }
        items.clear();
    }

    /* ── Das GUI beider Seiten ────────────────────── */

    private final class TradeMenu extends Menu {

        TradeMenu(Player viewer) {
            super(viewer, "<accent><bold>ᴛʀᴀᴅᴇ</bold></accent> <dark_gray>┃ <gray>mit "
                    + otherOf(viewer).getName(), 6);
        }

        @Override
        protected void build() {
            List<ItemStack> mine = itemsOf(viewer);
            List<ItemStack> theirs = otherItemsOf(viewer);

            // Trennlinie
            for (int row = 1; row < 5; row++) {
                item(row * 9 + 4, FILLER_ACCENT);
            }
            item(4, ItemBuilder.of(Material.PLAYER_HEAD).skull(otherOf(viewer))
                    .name("<accent><bold>Trade mit " + otherOf(viewer).getName() + "</bold></accent>")
                    .lore("<gray>Klicke Items in DEINEM Inventar,",
                          "<gray>um sie anzubieten (max. 12).").build());

            // Eigene Seite (klick = zurücknehmen)
            for (int i = 0; i < OWN_SLOTS.length; i++) {
                if (i < mine.size()) {
                    ItemStack offered = mine.get(i);
                    button(OWN_SLOTS[i], offered.clone(), e -> {
                        mine.remove(offered);
                        viewer.getInventory().addItem(offered).values().forEach(rest ->
                                viewer.getWorld().dropItemNaturally(viewer.getLocation(), rest));
                        confirmedA = false;
                        confirmedB = false;
                        refreshBoth();
                    });
                }
            }
            // Angebot der Gegenseite (nur Anzeige)
            for (int i = 0; i < OTHER_SLOTS.length && i < theirs.size(); i++) {
                item(OTHER_SLOTS[i], theirs.get(i).clone());
            }

            boolean mineConfirmed = confirmedOf(viewer);
            boolean theirsConfirmed = confirmedOf(otherOf(viewer));
            button(48, ItemBuilder.of(mineConfirmed ? Material.LIME_CONCRETE : Material.LIME_DYE)
                            .name(mineConfirmed ? "<success><bold>✔ Bestätigt</bold></success>"
                                                : "<success><bold>Bestätigen</bold></success>")
                            .lore("<gray>Klicke zum " + (mineConfirmed ? "Zurückziehen" : "Bestätigen"))
                            .glow(mineConfirmed).build(),
                    e -> {
                        setConfirmed(viewer, !confirmedOf(viewer));
                        refreshBoth();
                        tryComplete();
                    });
            item(50, ItemBuilder.of(theirsConfirmed ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE)
                    .name(theirsConfirmed ? "<success>" + otherOf(viewer).getName() + " hat bestätigt ✔"
                                          : "<gray>" + otherOf(viewer).getName() + " wartet...")
                    .glow(theirsConfirmed).build());
        }

        @Override
        protected void bottomClick(InventoryClickEvent event) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR) return;
            List<ItemStack> mine = itemsOf(viewer);
            if (mine.size() >= OWN_SLOTS.length) {
                viewer.sendMessage(Text.prefixed("<error>Maximal 12 Items pro Trade."));
                return;
            }
            mine.add(clicked.clone());
            event.getClickedInventory().setItem(event.getSlot(), null);
            confirmedA = false;
            confirmedB = false;
            refreshBoth();
        }

        @Override
        protected void onClose() {
            cancel(viewer);
        }
    }
}
