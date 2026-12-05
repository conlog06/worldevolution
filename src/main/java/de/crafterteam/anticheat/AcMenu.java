package de.crafterteam.anticheat;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.PaginatedMenu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/** 🛡 AntiCheat-GUI: alle Einträge mit Spieler/Chunk, Check und Details (Berlin-Zeit). */
public final class AcMenu extends PaginatedMenu<AcMenu.Row> {

    public record Row(String subject, String check, String details, long ts) {}

    private static final SimpleDateFormat BERLIN = new SimpleDateFormat("dd.MM. HH:mm");
    static { BERLIN.setTimeZone(TimeZone.getTimeZone("Europe/Berlin")); }

    public AcMenu(Player viewer, List<Row> rows) {
        super(viewer, "<accent><bold>🛡 ᴀɴᴛɪᴄʜᴇᴀᴛ</bold></accent> <dark_gray>┃ <gray>"
                + rows.size() + " Einträge", 6, rows, AcMenu::render, (row, event) -> { });
    }

    private static ItemStack render(Row row) {
        Material icon = switch (row.check()) {
            case "XRAY" -> Material.DIAMOND_ORE;
            case "FASTBREAK" -> Material.GOLDEN_PICKAXE;
            case "REDSTONE" -> Material.REDSTONE;
            case "FLY" -> Material.FEATHER;
            case "SPEED" -> Material.SUGAR;
            case "AUTOCLICK" -> Material.STONE_SWORD;
            case "REACH" -> Material.FISHING_ROD;
            default -> Material.PAPER;
        };
        return ItemBuilder.of(icon)
                .name("<red><bold>" + row.check() + "</bold></red> <dark_gray>┃ <white>" + row.subject())
                .lore("<primary>✦ <gray>Details <dark_gray>» <white>" + row.details(),
                      "<primary>✦ <gray>Zeit <dark_gray>» <white>"
                              + BERLIN.format(new Date(row.ts())) + " Uhr")
                .build();
    }
}
