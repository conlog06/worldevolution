package de.crafterteam.core.gui;

import de.crafterteam.core.text.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.stream.IntStream;

/**
 * Zeigt das Suite-Design: /ccore demo
 * Dient später als Vorlage für Bank-, Clan- und Freundes-GUIs.
 */
public final class DemoMenu extends Menu {

    public DemoMenu(Player viewer) {
        super(viewer, "<accent><bold>ᴄʀᴀꜰᴛᴇʀᴛᴇᴀᴍ</bold></accent> <dark_gray>┃ <gray>Hauptmenü", 5);
    }

    @Override
    protected void build() {
        border();

        button(11, ItemBuilder.of(Material.GOLD_INGOT)
                        .name("<accent><bold>Bank</bold></accent>")
                        .lore("<gray>Konten, Überweisungen & Zinsen", "",
                              "<primary>▶ <gray>Modul folgt als Nächstes")
                        .glow(true).build(),
                e -> viewer.sendMessage(Text.prefixed("<gray>Das <primary>Bank-Modul</primary> ist der nächste Baustein!")));

        button(13, ItemBuilder.of(Material.NETHER_STAR)
                        .name("<accent><bold>Spielmodi</bold></accent>")
                        .lore("<gray>Citybuild <dark_gray>• <gray>Skyblock",
                              "<gray>OneBlock <dark_gray>• <gray>LuckyBlock", "",
                              "<primary>▶ <gray>Kommt mit dem Gameplay-Modul")
                        .glow(true).build(),
                e -> viewer.sendMessage(Text.prefixed("<gray>Spielmodi kommen im <primary>Gameplay-Modul</primary>.")));

        button(15, ItemBuilder.of(Material.PLAYER_HEAD).skull(viewer)
                        .name("<accent><bold>" + viewer.getName() + "</bold></accent>")
                        .lore("<gray>Freunde <dark_gray>• <gray>Clan <dark_gray>• <gray>Rang", "",
                              "<primary>▶ <gray>Beispiel: paginierte Liste öffnen").build(),
                e -> openPaginationDemo());

        closeButton(31);
        fill();
    }

    private void openPaginationDemo() {
        var demoEntries = IntStream.rangeClosed(1, 63).boxed().toList();
        new PaginatedMenu<>(viewer,
                "<accent><bold>ᴘᴀɢɪɴɪᴇʀᴜɴɢ</bold></accent> <dark_gray>┃ <gray>Demo", 6,
                demoEntries,
                n -> ItemBuilder.of(Material.BOOK)
                        .name("<primary>Eintrag #" + n)
                        .lore("<gray>Beispiel für Listen-GUIs", "<gray>(Freunde, Clans, Shops ...)")
                        .amount(Math.min(n, 64)).build(),
                (n, e) -> viewer.sendMessage(Text.prefixed("<gray>Du hast <primary>Eintrag #" + n + "</primary> geklickt."))
        ).open();
    }
}
