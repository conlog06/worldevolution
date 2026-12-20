package de.crafterteam.core.gui;

import de.crafterteam.core.text.Text;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Basisklasse für alle GUIs der Suite.
 *
 * Nutzung:
 *   public class BankMenu extends Menu {
 *       public BankMenu(Player p) { super(p, "<accent><bold>ᴅᴇɪɴᴇ ʙᴀɴᴋ</bold></accent>", 5); }
 *       protected void build() {
 *           border();
 *           button(13, ItemBuilder.of(Material.GOLD_INGOT).name("...").build(),
 *               e -> viewer.sendMessage(Text.prefixed("Klick!")));
 *       }
 *   }
 *   new BankMenu(player).open();
 */
public abstract class Menu implements InventoryHolder {

    protected static final ItemStack FILLER = ItemBuilder
            .of(Material.GRAY_STAINED_GLASS_PANE).name(" ").build();
    protected static final ItemStack FILLER_ACCENT = ItemBuilder
            .of(Material.PURPLE_STAINED_GLASS_PANE).name(" ").build();

    private static final Sound CLICK_SOUND = Sound.sound(
            Key.key("minecraft", "ui.button.click"), Sound.Source.MASTER, 0.6f, 1.2f);

    protected final Player viewer;
    private final Inventory inventory;

    public final Inventory inventory() { return inventory; }
    private final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();

    /** true = Hintergrundbild aus dem Ressourcenpaket (kein Glas-Rahmen nötig) */
    protected final boolean themed;

    protected Menu(Player viewer, String titleMiniMessage, int rows) {
        this.viewer = viewer;
        this.themed = GuiTheme.active(viewer);
        this.inventory = Bukkit.createInventory(this, rows * 9, themed
                ? GuiTheme.title(background(), rows, titleMiniMessage) : Text.mm(titleMiniMessage));
    }

    /** Hintergrund im Pack-Modus: "menu" (Standard), "select", "profiles". Nur Konstanten zurückgeben! */
    protected String background() {
        return "menu";
    }

    /** Hier baut das Menü seinen Inhalt. Wird bei open() und refresh() aufgerufen. */
    protected abstract void build();

    public final void open() {
        rebuild();
        viewer.openInventory(inventory);
        if (themed) Sfx.play(viewer, Sfx.S.UI_OPEN);
    }

    /** Inhalt neu rendern (z. B. nach einer Aktion), ohne das Inventar zu schließen. */
    public final void refresh() {
        rebuild();
    }

    private void rebuild() {
        inventory.clear();
        actions.clear();
        build();
    }

    /** Statisches Item ohne Klick-Aktion. */
    protected final void item(int slot, ItemStack item) {
        inventory.setItem(slot, display(item));
    }

    /**
     * Anzeige-Kopie ohne Standard-Attribute ("6 Attack Damage" bei Schwertern) – ab 1.20.5 reicht
     * HIDE_ATTRIBUTES allein nicht, es braucht eigene (leere) Modifier. Das Original bleibt unverändert.
     */
    private static ItemStack display(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return item;
        ItemStack copy = item.clone();
        var meta = copy.getItemMeta();
        if (meta.getAttributeModifiers() == null || meta.getAttributeModifiers().isEmpty()) {
            meta.setAttributeModifiers(com.google.common.collect.ArrayListMultimap.create());
        }
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES);
        copy.setItemMeta(meta);
        return copy;
    }

    /** Klickbarer Button. */
    protected final void button(int slot, ItemStack item, Consumer<InventoryClickEvent> onClick) {
        inventory.setItem(slot, display(item));
        actions.put(slot, onClick);
    }

    /** Rahmen aus Filler-Glas. */
    protected final void border() {
        if (themed) return; // Rahmen ist Teil des Hintergrundbilds
        int size = inventory.getSize();
        int rows = size / 9;
        for (int i = 0; i < size; i++) {
            int row = i / 9, col = i % 9;
            if (row == 0 || row == rows - 1 || col == 0 || col == 8) {
                if (inventory.getItem(i) == null) inventory.setItem(i, FILLER);
            }
        }
    }

    /** Alle leeren Slots füllen. */
    protected final void fill() {
        if (themed) return;
        for (int i = 0; i < inventory.getSize(); i++) {
            if (inventory.getItem(i) == null) inventory.setItem(i, FILLER);
        }
    }

    /** Standard-Schließen-Button (rotes Barrier, Slot frei wählbar). */
    protected final void closeButton(int slot) {
        button(slot, ItemBuilder.of(Material.BARRIER)
                        .name("<error><bold>Schließen</bold></error>")
                        .lore("<gray>Menü verlassen").build(),
                e -> viewer.closeInventory());
    }

    /** Klick ins UNTERE Spieler-Inventar während das Menü offen ist (z. B. Trade). */
    protected void bottomClick(InventoryClickEvent event) {}

    /** Wird beim Schließen des Menüs aufgerufen (z. B. Trade-Abbruch). */
    protected void onClose() {}

    /* Intern – wird vom MenuListener aufgerufen. */
    final void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        if (event.getRawSlot() >= inventory.getSize()) {
            bottomClick(event);
            return;
        }
        Consumer<InventoryClickEvent> action = actions.get(event.getRawSlot());
        if (action != null) {
            if (themed) Sfx.play(viewer, Sfx.S.UI_CLICK);
            else viewer.playSound(CLICK_SOUND);
            action.accept(event);
        }
    }

    final void handleClose() {
        onClose();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
