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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 📮 Ingame-Post ({@code /post}): Briefe & Pakete an Spieler – auch offline. Liegt in der gemeinsamen Datenbank,
 * also auf allen WorldEvolution-Servern im Netzwerk abholbar. Beim Join gibt's einen Hinweis.
 */
public final class Post implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;

    public Post(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        CrafterAPI.database().update("""
                create table if not exists we_post (
                    id int not null auto_increment primary key,
                    recipient char(36) not null,
                    sender varchar(16) not null,
                    text varchar(256),
                    item mediumtext,
                    created bigint not null,
                    seen tinyint not null default 0,
                    index (recipient)
                ) engine=innodb default charset=utf8mb4""");
    }

    @Override
    public void onLoaded(Player p) {
        CrafterAPI.database().query("select count(*) from we_post where recipient = ? and seen = 0", rs -> rs.next() ? rs.getInt(1) : 0, p.getUniqueId().toString())
                .thenAccept(n -> { if (n > 0) plugin.getServer().getScheduler().runTaskLater(plugin, () -> p.sendMessage(Text.prefixed(
                        "<gold>📮 Du hast <white>" + n + " <gold>neue Post! <click:run_command:'/post'><aqua>[Briefkasten öffnen]</aqua></click>")), 60L); });
    }

    private void send(Player from, String toName, String text, ItemStack item) {
        var off = plugin.getServer().getOfflinePlayerIfCached(toName);
        if (off == null) { from.sendMessage(Text.prefixed("<error>Spieler " + toName + " unbekannt.")); return; }
        if (off.getUniqueId().equals(from.getUniqueId())) { from.sendMessage(Text.prefixed("<error>An dich selbst? 😄")); return; }
        long cost = item == null ? plugin.getConfig().getLong("post.letter-price", 10) : plugin.getConfig().getLong("post.parcel-price", 100);
        var eco = CrafterAPI.economy().orElse(null);
        if (cost > 0 && (eco == null || !eco.has(from.getUniqueId(), cost))) { from.sendMessage(Text.prefixed("<error>Porto: " + cost + " Coins.")); return; }
        if (cost > 0) eco.withdraw(from.getUniqueId(), cost);
        String enc = item == null ? null : Base64.getEncoder().encodeToString(item.serializeAsBytes());
        String t = text == null ? null : (text.length() > 256 ? text.substring(0, 256) : text).replace("<", "‹");
        CrafterAPI.database().update("insert into we_post (recipient, sender, text, item, created) values (?, ?, ?, ?, ?)",
                off.getUniqueId().toString(), from.getName(), t, enc, System.currentTimeMillis());
        from.sendMessage(Text.prefixed("<success>" + (item == null ? "Brief" : "Paket") + " an " + off.getName() + " verschickt. <gray>(" + cost + " Coins Porto)"));
        Player to = off.getPlayer();
        if (to != null) to.sendMessage(Text.prefixed("<gold>📮 " + (item == null ? "Brief" : "Paket") + " von " + from.getName()
                + "! <click:run_command:'/post'><aqua>[Öffnen]</aqua></click>"));
    }

    private record Mail(int id, String sender, String text, String item, long created, boolean seen) {}

    private void open(Player p) {
        CrafterAPI.database().query("select id, sender, text, item, created, seen from we_post where recipient = ? order by id desc limit 36", rs -> {
            List<Mail> l = new ArrayList<>();
            while (rs.next()) l.add(new Mail(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getInt(6) == 1));
            return l;
        }, p.getUniqueId().toString()).thenAccept(l -> plugin.getServer().getScheduler().runTask(plugin, () -> new Box(p, l).open()));
        CrafterAPI.database().update("update we_post set seen = 1 where recipient = ? and item is null", p.getUniqueId().toString());
    }

    private final class Box extends Menu {
        private final List<Mail> mails;

        Box(Player viewer, List<Mail> mails) {
            super(viewer, "<gold><bold>📮 Briefkasten", 6);
            this.mails = mails;
        }

        @Override
        protected void build() {
            border();
            SimpleDateFormat f = new SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY);
            int[] slots = new int[28];
            int k = 0;
            for (int row = 1; row <= 4; row++) for (int col = 1; col <= 7; col++) slots[k++] = row * 9 + col;
            if (mails.isEmpty()) item(22, ItemBuilder.of(Material.PAPER).name("<gray>Keine Post").build());
            for (int i = 0; i < mails.size() && i < slots.length; i++) {
                Mail m = mails.get(i);
                List<String> lore = new ArrayList<>();
                lore.add("<gray>von <white>" + m.sender() + " <dark_gray>· " + f.format(new Date(m.created())));
                if (m.text() != null) for (String line : wrap(m.text(), 36)) lore.add("<white>" + line);
                lore.add("");
                lore.add(m.item() != null ? "<primary>▶ Paket abholen" : "<red>▶ Klicken = löschen");
                button(slots[i], ItemBuilder.of(m.item() != null ? Material.CHEST : m.seen() ? Material.PAPER : Material.WRITABLE_BOOK)
                        .name((m.item() != null ? "<gold>📦 Paket" : "<white>✉ Brief") + (m.seen() ? "" : " <green>(neu)")).lore(lore).build(), e -> {
                    if (m.item() != null) {
                        if (viewer.getInventory().firstEmpty() < 0) { viewer.sendMessage(Text.prefixed("<error>Inventar voll.")); return; }
                        viewer.getInventory().addItem(ItemStack.deserializeBytes(Base64.getDecoder().decode(m.item())));
                    }
                    CrafterAPI.database().update("delete from we_post where id = ?", m.id());
                    mails.remove(m);
                    refresh();
                });
            }
            item(49, ItemBuilder.of(Material.BOOK).name("<white>Post verschicken")
                    .lore("<yellow>/post brief <spieler> <text>", "<yellow>/post paket <spieler> <gray>(Item in der Hand)",
                          "<gray>Porto: Brief " + plugin.getConfig().getLong("post.letter-price", 10) + ", Paket " + plugin.getConfig().getLong("post.parcel-price", 100) + " Coins").build());
            fill();
        }
    }

    private static List<String> wrap(String s, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            if (line.length() + word.length() + 1 > w && line.length() > 0) { out.add(line.toString()); line.setLength(0); }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "post", List.of("briefkasten", "mail"), "Briefe & Pakete", (p, a) -> {
            String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "brief", "letter", "senden" -> {
                    if (a.length < 3) { p.sendMessage(Text.prefixed("<gray>/post brief <spieler> <text>")); return; }
                    send(p, a[1], String.join(" ", java.util.Arrays.copyOfRange(a, 2, a.length)), null);
                }
                case "paket", "parcel" -> {
                    if (a.length < 2) { p.sendMessage(Text.prefixed("<gray>/post paket <spieler> [nachricht]")); return; }
                    ItemStack hand = p.getInventory().getItemInMainHand();
                    if (hand.getType().isAir()) { p.sendMessage(Text.prefixed("<error>Halte das Item in der Hand.")); return; }
                    var off = plugin.getServer().getOfflinePlayerIfCached(a[1]);
                    long cost = plugin.getConfig().getLong("post.parcel-price", 100);
                    if (off == null || off.getUniqueId().equals(p.getUniqueId())) { p.sendMessage(Text.prefixed("<error>Ungültiger Empfänger.")); return; }
                    if (cost > 0 && !CrafterAPI.economy().map(e -> e.has(p.getUniqueId(), cost)).orElse(false)) { p.sendMessage(Text.prefixed("<error>Porto: " + cost + " Coins.")); return; }
                    ItemStack copy = hand.clone();
                    p.getInventory().setItemInMainHand(null);
                    send(p, a[1], a.length > 2 ? String.join(" ", java.util.Arrays.copyOfRange(a, 2, a.length)) : null, copy);
                }
                default -> open(p);
            }
        });
    }
}
