package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.network.NetworkClans;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 🛡 Clan-Menü ({@code /clans}): Mitglieder, Clanbank (Ein-/Auszahlen per Klick), Tresor, Clan-Home, Wettbewerb.
 * Die Clans selbst verwaltet das BungeeSystem ({@code /clan}).
 */
public final class ClanHub implements Feature {

    private static final String[] ROLE = {"<gray>Mitglied", "<aqua>Moderator", "<gold>Leader"};

    private final GameplayPlugin plugin;
    private final Features features;

    public ClanHub(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    private void open(Player p) {
        NetworkClans nc = plugin.netClans();
        if (nc == null) {
            p.sendMessage(Text.prefixed("<gray>Clans gibt es nur im Netzwerk-Modus (BungeeSystem)."));
            return;
        }
        nc.clanOf(p.getUniqueId()).thenCompose(opt -> {
            if (opt.isEmpty()) return java.util.concurrent.CompletableFuture.completedFuture((Object[]) null);
            var clan = opt.get();
            return nc.members(clan.id()).thenCombine(nc.balance(clan.id()), (m, b) -> new Object[]{clan, m, b});
        }).whenComplete((data, ex) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (ex != null) {
                p.sendMessage(Text.prefixed("<error>Clan konnte nicht geladen werden."));
                return;
            }
            if (data == null) nc.invites(p.getUniqueId()).thenAccept(inv -> plugin.getServer().getScheduler().runTask(plugin,
                    () -> new NoClanMenu(p, inv).open()));
            else {
                @SuppressWarnings("unchecked") List<Object[]> members = (List<Object[]>) data[1];
                new ClanMenu(p, (NetworkClans.NetClan) data[0], members, (Long) data[2]).open();
            }
        }));
    }

    private String fmt(long v) {
        return CrafterAPI.economy().map(e -> e.format(v)).orElse(String.format(Locale.GERMANY, "%,d", v));
    }

    private Location home(String clanId) {
        String[] p = features.store().global("clanhome:" + clanId, "").split(";");
        if (p.length != 6) return null;
        var w = plugin.getServer().getWorld(p[0]);
        if (w == null) return null;
        try {
            return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), Float.parseFloat(p[4]), Float.parseFloat(p[5]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Befehl an den Proxy (BungeeSystem /clan …) und Menü danach neu laden */
    private void proxy(Player p, String cmd, boolean reopen) {
        if (plugin.network() == null || !plugin.network().runProxy(p, cmd)) {
            p.sendMessage(Text.prefixed("<error>Proxy nicht erreichbar."));
            return;
        }
        if (reopen) plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            ClanWars cw = features.get(ClanWars.class);
            if (cw != null) cw.reload(p);
            if (p.isOnline()) open(p);
        }, 30L);
    }

    private final class NoClanMenu extends Menu {
        private final List<String[]> invites;

        NoClanMenu(Player viewer, List<String[]> invites) {
            super(viewer, "<red><bold>🛡 Clan", 6);
            this.invites = invites;
        }

        @Override
        protected String background() {
            return "clan";
        }

        @Override
        protected void build() {
            border();
            item(13, ItemBuilder.of(Material.WHITE_BANNER).name("<white><bold>Du bist in keinem Clan")
                    .lore("<gray>Clans teilen sich Bank, Tresor & Clan-Home,", "<gray>kämpfen im Wettbewerb und im Clan-Krieg.").build());
            button(29, ItemBuilder.of(Material.LIME_BANNER).name("<green><bold>Clan gründen")
                    .lore("<gray>Name und Tag (2–5 Zeichen) eingeben.", "", "<primary>▶ Klicken").build(), e ->
                    ChatPrompt.ask(viewer, "<yellow>Name deines Clans?", name ->
                            ChatPrompt.ask(viewer, "<yellow>Clan-Tag (2–5 Zeichen, z. B. <white>CT<yellow>)?", tag ->
                                    proxy(viewer, "clan create " + name.replace(" ", "_") + " " + tag.replace(" ", ""), true))));
            int[] slots = {31, 32, 33, 40, 41, 42};
            if (invites.isEmpty()) item(32, ItemBuilder.of(Material.PAPER).name("<gray>Keine Einladungen")
                    .lore("<gray>Lass dich von einem Clan einladen.").build());
            for (int i = 0; i < invites.size() && i < slots.length; i++) {
                String[] inv = invites.get(i);
                button(slots[i], ItemBuilder.of(Material.WRITABLE_BOOK).name("<gold>Einladung: [" + inv[0] + "] " + inv[1])
                        .lore("<green>Linksklick <gray>= annehmen", "<red>Rechtsklick <gray>= ablehnen").glow(true).build(), e ->
                        proxy(viewer, (e.isRightClick() ? "clan deny " : "clan accept ") + inv[0], true));
            }
            button(38, ItemBuilder.of(Material.GOLDEN_SWORD).name("<gold>Clan-Wettbewerb ansehen").build(), e -> viewer.performCommand("clanwar"));
            closeButton(49);
            fill();
        }
    }

    private static final String[][] COLORS = {
            {"gelb", "YELLOW"}, {"gold", "ORANGE"}, {"rot", "RED"}, {"dunkelrot", "RED"}, {"pink", "PINK"}, {"lila", "PURPLE"},
            {"blau", "LIGHT_BLUE"}, {"dunkelblau", "BLUE"}, {"türkis", "CYAN"}, {"dunkeltürkis", "CYAN"}, {"grün", "LIME"},
            {"dunkelgrün", "GREEN"}, {"weiß", "WHITE"}, {"grau", "GRAY"}};

    /** ⚙ Clan verwalten: Mitglieder befördern/degradieren/kicken, einladen, Farbe, verlassen/auflösen */
    private final class ManageMenu extends Menu {
        private final NetworkClans.NetClan clan;
        private final List<Object[]> members;

        ManageMenu(Player viewer, NetworkClans.NetClan clan, List<Object[]> members) {
            super(viewer, "<red><bold>⚙ Clan verwalten", 6);
            this.clan = clan;
            this.members = members;
        }

        @Override
        protected String background() {
            return "clan";
        }

        @Override
        protected void build() {
            border();
            boolean mod = clan.role() >= NetworkClans.MODERATOR, leader = clan.role() >= NetworkClans.LEADER;
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
            for (int i = 0; i < members.size() && i < slots.length; i++) {
                UUID u = (UUID) members.get(i)[0];
                int role = (int) members.get(i)[1];
                var off = plugin.getServer().getOfflinePlayer(u);
                String name = off.getName() == null ? "?" : off.getName();
                boolean self = u.equals(viewer.getUniqueId());
                List<String> lore = new java.util.ArrayList<>();
                lore.add(ROLE[Math.max(0, Math.min(2, role))]);
                if (!self && leader && role < NetworkClans.LEADER) {
                    lore.add("");
                    lore.add("<green>Linksklick <gray>= befördern");
                    lore.add("<yellow>Rechtsklick <gray>= degradieren");
                }
                if (!self && mod && role < clan.role()) lore.add("<red>Shift+Rechtsklick <gray>= kicken");
                button(slots[i], ItemBuilder.of(Material.PLAYER_HEAD).skull(off).name("<white>" + name).lore(lore).build(), e -> {
                    if (self) return;
                    if (e.isShiftClick() && e.isRightClick() && mod && role < clan.role()) {
                        new ConfirmMenu(viewer, "<red>" + name + " kicken?", () -> proxy(viewer, "clan kick " + name, true)).open();
                    } else if (leader && role < NetworkClans.LEADER) {
                        proxy(viewer, (e.isRightClick() ? "clan demote " : "clan promote ") + name, true);
                    }
                });
            }
            if (mod) button(38, ItemBuilder.of(Material.WRITABLE_BOOK).name("<green><bold>✉ Spieler einladen")
                    .lore("<gray>Namen eingeben – der Spieler bekommt", "<gray>eine Einladung im ganzen Netzwerk.").build(), e ->
                    ChatPrompt.ask(viewer, "<yellow>Wen möchtest du einladen?", n -> proxy(viewer, "clan invite " + n.split(" ")[0], false)));
            if (leader) button(39, ItemBuilder.of(Material.PURPLE_DYE).name("<light_purple><bold>🎨 Clanfarbe")
                    .lore("<gray>Farbe des Clantags im Chat & Tab").build(), e -> new ColorMenu(viewer).open());
            button(40, ItemBuilder.of(Material.ARROW).name("<gray>« Zurück").build(), e -> ClanHub.this.open(viewer));
            if (leader) button(42, ItemBuilder.of(Material.TNT).name("<dark_red><bold>Clan auflösen")
                    .lore("<gray>Löscht den Clan für alle Mitglieder.").build(), e ->
                    new ConfirmMenu(viewer, "<dark_red>Clan wirklich auflösen?", () -> proxy(viewer, "clan disband", true)).open());
            else button(42, ItemBuilder.of(Material.OAK_DOOR).name("<red><bold>Clan verlassen").build(), e ->
                    new ConfirmMenu(viewer, "<red>Clan wirklich verlassen?", () -> proxy(viewer, "clan leave", true)).open());
            closeButton(49);
            fill();
        }
    }

    private final class ColorMenu extends Menu {
        ColorMenu(Player viewer) {
            super(viewer, "<light_purple><bold>🎨 Clanfarbe", 4);
        }

        @Override
        protected void build() {
            border();
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
            for (int i = 0; i < COLORS.length; i++) {
                String c = COLORS[i][0];
                Material m = Material.matchMaterial(COLORS[i][1] + "_WOOL");
                button(slots[i], ItemBuilder.of(m == null ? Material.WHITE_WOOL : m).name("<white>" + c).build(), e ->
                        proxy(viewer, "clan color " + c, true));
            }
            closeButton(31);
            fill();
        }
    }

    private static final class ConfirmMenu extends Menu {
        private final Runnable yes;

        ConfirmMenu(Player viewer, String question, Runnable yes) {
            super(viewer, question, 3);
            this.yes = yes;
        }

        @Override
        protected void build() {
            button(11, ItemBuilder.of(Material.LIME_CONCRETE).name("<green><bold>Ja").build(), e -> { viewer.closeInventory(); yes.run(); });
            button(15, ItemBuilder.of(Material.RED_CONCRETE).name("<red><bold>Nein").build(), e -> viewer.closeInventory());
            fill();
        }
    }

    private final class ClanMenu extends Menu {
        private final NetworkClans.NetClan clan;
        private final List<Object[]> members;
        private final long balance;

        ClanMenu(Player viewer, NetworkClans.NetClan clan, List<Object[]> members, long balance) {
            super(viewer, "<red><bold>🛡 " + clan.name(), 6);
            this.clan = clan;
            this.members = members;
            this.balance = balance;
        }

        @Override
        protected String background() {
            return "clan";
        }

        @Override
        protected void build() {
            border();
            ClanWars cw = features.get(ClanWars.class);
            long weekPoints = 0;
            int rank = 0;
            if (cw != null) {
                var top = cw.top();
                for (int i = 0; i < top.size(); i++) {
                    if (top.get(i)[0].equals(clan.tag()) && top.get(i)[1].equals(clan.name())) {
                        rank = i + 1;
                        weekPoints = Long.parseLong(top.get(i)[2]);
                    }
                }
            }
            long online = members.stream().filter(m -> plugin.getServer().getPlayer((UUID) m[0]) != null).count();
            item(13, ItemBuilder.of(Material.RED_BANNER).name("<gold><bold>[" + clan.tag() + "] " + clan.name())
                    .lore("<gray>Deine Rolle <dark_gray>» " + ROLE[Math.max(0, Math.min(2, clan.role()))],
                          "<gray>Mitglieder <dark_gray>» <white>" + members.size() + " <gray>(" + online + " hier online)",
                          "<gray>Clanbank <dark_gray>» <gold>" + fmt(balance),
                          "<gray>Wettbewerb <dark_gray>» <white>" + weekPoints + " Pkt." + (rank > 0 ? " <gray>(Platz " + rank + ")" : "")).build());
            int[] slots = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
            for (int i = 0; i < members.size() && i < slots.length; i++) {
                UUID u = (UUID) members.get(i)[0];
                int role = (int) members.get(i)[1];
                var off = plugin.getServer().getOfflinePlayer(u);
                boolean here = plugin.getServer().getPlayer(u) != null;
                item(slots[i], ItemBuilder.of(Material.PLAYER_HEAD).skull(off)
                        .name((here ? "<green>● " : "<gray>○ ") + "<white>" + (off.getName() == null ? "?" : off.getName()))
                        .lore(ROLE[Math.max(0, Math.min(2, role))], here ? "<green>auf diesem Server" : "<dark_gray>nicht hier").build());
            }
            var eco = CrafterAPI.economy().orElse(null);
            button(38, ItemBuilder.of(Material.GOLD_BLOCK).name("<gold><bold>🏦 Clanbank")
                    .lore("<gray>Guthaben <dark_gray>» <gold>" + fmt(balance), "",
                          "<yellow>Linksklick <gray>» 1.000 einzahlen", "<yellow>Shift-Links <gray>» 10.000 einzahlen",
                          clan.canTake() ? "<yellow>Rechtsklick <gray>» 1.000 abheben" : "<dark_gray>Abheben: nur Leader & Moderatoren",
                          clan.canTake() ? "<yellow>Shift-Rechts <gray>» 10.000 abheben" : "",
                          "<yellow>Mausrad <gray>» Verlauf").build(), e -> {
                if (eco == null) return;
                String cmd = switch (e.getClick()) {
                    case LEFT -> "einzahlen 1000";
                    case SHIFT_LEFT -> "einzahlen 10000";
                    case RIGHT -> "abheben 1000";
                    case SHIFT_RIGHT -> "abheben 10000";
                    case MIDDLE -> "log";
                    default -> null;
                };
                if (cmd == null) return;
                viewer.closeInventory();
                plugin.netClans().bank(viewer, cmd.split(" "));
                if (!cmd.equals("log")) plugin.getServer().getScheduler().runTaskLater(plugin, () -> ClanHub.this.open(viewer), 10L);
            });
            button(39, ItemBuilder.of(Material.ENDER_CHEST).name("<light_purple><bold>🔐 Clantresor")
                    .lore("<gray>Gemeinsame Truhe für alle Mitglieder", "", "<primary>▶ Öffnen").build(), e -> {
                viewer.closeInventory();
                plugin.netClans().vault(viewer);
            });
            Location h = home(clan.id());
            button(40, ItemBuilder.of(Material.RESPAWN_ANCHOR).name("<aqua><bold>🏠 Clan-Home")
                    .lore(h == null ? "<gray>Noch nicht gesetzt" : "<gray>" + h.getWorld().getName() + " " + h.getBlockX() + " " + h.getBlockY() + " " + h.getBlockZ(), "",
                          h == null ? "" : "<yellow>Linksklick <gray>» hinteleportieren",
                          clan.canTake() ? "<yellow>Rechtsklick <gray>» hier setzen" : "").build(), e -> {
                if (e.isRightClick() && clan.canTake()) {
                    if (plugin.farmGuard().isFarmWorld(viewer.getWorld())) {
                        viewer.sendMessage(Text.prefixed("<error>Nicht in Farmwelten."));
                        return;
                    }
                    Location l = viewer.getLocation();
                    features.store().setGlobal("clanhome:" + clan.id(), String.format(Locale.ROOT, "%s;%.2f;%.2f;%.2f;%.1f;%.1f",
                            l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch()));
                    viewer.sendMessage(Text.prefixed("<success>Clan-Home gesetzt."));
                    refresh();
                } else if (h != null) {
                    viewer.closeInventory();
                    viewer.teleportAsync(h);
                }
            });
            button(41, ItemBuilder.of(Material.GOLDEN_SWORD).name("<gold><bold>⚔ Clan-Wettbewerb")
                    .lore("<gray>Diese Woche: <white>" + weekPoints + " Pkt." + (rank > 0 ? " <gray>(Platz " + rank + ")" : ""), "", "<primary>▶ Rangliste").build(),
                    e -> viewer.performCommand("clanwar"));
            button(42, ItemBuilder.of(Material.WRITABLE_BOOK).name("<white><bold>⚙ Clan verwalten")
                    .lore("<gray>Mitglieder befördern, kicken, einladen,", "<gray>Clanfarbe, verlassen/auflösen", "", "<primary>▶ Klicken").build(),
                    e -> new ManageMenu(viewer, clan, members).open());
            ClanLevel cl = features.get(ClanLevel.class);
            if (cl != null) button(43, ItemBuilder.of(Material.EXPERIENCE_BOTTLE).name("<gold><bold>🛡 Clan-Level " + cl.level(clan.id()))
                    .lore("<gray>Perks & wöchentliche Clan-Aufgaben", "", "<primary>▶ Klicken").build(), e -> cl.open(viewer));
            closeButton(49);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "clans", List.of("clanmenu", "clangui"), "Clan-Menü (Bank, Tresor, Home, Wettbewerb)", (p, a) -> open(p));
        Cmd.player(r, "clanhome", List.of("chome"), "Zum Clan-Home", (p, a) -> {
            NetworkClans nc = plugin.netClans();
            if (nc == null) return;
            nc.clanOf(p.getUniqueId()).thenAccept(opt -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                Location h = opt.map(c -> home(c.id())).orElse(null);
                if (h == null) p.sendMessage(Text.prefixed("<gray>Kein Clan-Home gesetzt. <yellow>/clans"));
                else p.teleportAsync(h);
            }));
        });
    }
}
