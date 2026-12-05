package de.crafterteam.bank.gui;

import de.crafterteam.bank.BankPlugin;
import de.crafterteam.bank.model.Account;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Verwaltung eines einzelnen Kontos. */
public final class AccountMenu extends Menu {

    private final BankPlugin plugin;
    private final Account account;

    public AccountMenu(BankPlugin plugin, Player viewer, Account account) {
        super(viewer, "<accent><bold>ʙᴀɴᴋ</bold></accent> <dark_gray>┃ <gray>" + account.name(), 5);
        this.plugin = plugin;
        this.account = account;
    }

    @Override
    protected void build() {
        border();
        Account.Tier tier = plugin.accounts().tier(account);
        boolean owner = account.isOwner(viewer.getUniqueId());

        item(4, ItemBuilder.of(tier.icon())
                .name("<accent><bold>" + account.name() + "</bold></accent>")
                .lore("<primary>✦ <gray>Guthaben <dark_gray>» <white>" + plugin.wallet().format(account.balance()),
                      "<primary>✦ <gray>Rang <dark_gray>» " + tier.name(),
                      "<primary>✦ <gray>Limit <dark_gray>» <white>" + plugin.wallet().format(tier.maxBalance()),
                      "<primary>✦ <gray>Zinsen <dark_gray>» <white>"
                              + String.format("%.1f", tier.interest() * 100) + "% <gray>pro Intervall",
                      "<primary>✦ <gray>Mitglieder <dark_gray>» <white>" + account.members().size())
                .glow(true).build());

        button(20, ItemBuilder.of(Material.HOPPER)
                        .name("<success><bold>Einzahlen</bold></success>")
                        .lore("<gray>Bargeld <dark_gray>→ <gray>Konto", "",
                              "<primary>▶ Betrag wählen").build(),
                e -> new AmountMenu(plugin, viewer, account, AmountMenu.Mode.DEPOSIT).open());

        button(22, ItemBuilder.of(Material.DISPENSER)
                        .name("<error><bold>Auszahlen</bold></error>")
                        .lore("<gray>Konto <dark_gray>→ <gray>Bargeld", "",
                              "<primary>▶ Betrag wählen").build(),
                e -> new AmountMenu(plugin, viewer, account, AmountMenu.Mode.WITHDRAW).open());

        button(24, ItemBuilder.of(Material.ENDER_CHEST)
                        .name("<accent><bold>Überweisen</bold></accent>")
                        .lore("<gray>Auf ein anderes deiner Konten", "",
                              "<primary>▶ Zielkonto & Betrag wählen").build(),
                e -> new AmountMenu(plugin, viewer, account, AmountMenu.Mode.TRANSFER).open());

        button(30, ItemBuilder.of(Material.PLAYER_HEAD)
                        .name("<accent><bold>Mitglieder</bold></accent> <dark_gray>(Konto teilen)")
                        .lore("<gray>Aktuell <dark_gray>» <white>" + account.members().size() + " <gray>Mitglieder",
                              "<gray>Hinzufügen <dark_gray>» <primary>/bank share " + account.id() + " [Spieler]",
                              "", owner ? "<primary>▶ Klicke zum Verwalten" : "<gray>Nur der Inhaber verwaltet.")
                        .build(),
                e -> { if (owner) new MembersMenu(plugin, viewer, account).open(); });

        plugin.accounts().nextTier(account).ifPresentOrElse(next -> button(32,
                        ItemBuilder.of(Material.ANVIL)
                                .name("<accent><bold>Konto-Upgrade</bold></accent>")
                                .lore("<gray>Nächster Rang <dark_gray>» " + next.name(),
                                      "<gray>Neues Limit <dark_gray>» <white>" + plugin.wallet().format(next.maxBalance()),
                                      "<gray>Neue Zinsen <dark_gray>» <white>"
                                              + String.format("%.1f", next.interest() * 100) + "%",
                                      "<gray>Kosten <dark_gray>» <white>" + plugin.wallet().format(tier.upgradeCost())
                                              + " <gray>(vom Konto)", "",
                                      owner ? "<primary>▶ Klicke zum Upgraden" : "<gray>Nur der Inhaber.")
                                .build(),
                        e -> {
                            if (!owner) return;
                            switch (plugin.accounts().upgrade(account, viewer.getUniqueId())) {
                                case OK -> {
                                    viewer.sendMessage(Text.prefixed("<success>Konto aufgestiegen: "
                                            + plugin.accounts().tier(account).name()));
                                    refresh();
                                }
                                case NO_FUNDS -> viewer.sendMessage(Text.prefixed(
                                        "<error>Zu wenig Kontoguthaben für das Upgrade."));
                                default -> {}
                            }
                        }),
                () -> item(32, ItemBuilder.of(Material.NETHER_STAR)
                        .name("<accent><bold>Maximaler Rang</bold></accent>")
                        .lore("<gray>Dieses Konto ist voll ausgebaut.").glow(true).build()));

        // 📜 Transaktionslog: wer hat was eingezahlt/abgehoben
        button(38, ItemBuilder.of(Material.WRITTEN_BOOK)
                        .name("<accent><bold>📜 Kontoauszug</bold></accent>")
                        .lore("<gray>Letzte 10 Bewegungen mit Name,",
                              "<gray>Betrag und Zeitpunkt.", "",
                              "<primary>▶ Klicke").build(),
                e -> {
                    viewer.closeInventory();
                    viewer.sendMessage(de.crafterteam.core.text.Text.prefixed(
                            "<gray>Kontoauszug <white>" + account.name() + "</white>:"));
                    plugin.accounts().recentLog(account.id(), 10).thenAccept(lines ->
                            plugin.getServer().getScheduler().runTask(plugin.plugin(), () -> {
                                if (lines.isEmpty()) {
                                    viewer.sendMessage(de.crafterteam.core.text.Text.mm(
                                            "  <dark_gray>Noch keine Bewegungen."));
                                }
                                lines.forEach(line -> viewer.sendMessage(
                                        de.crafterteam.core.text.Text.mm("  " + line)));
                            }));
                });

        button(40, ItemBuilder.of(Material.ARROW)
                        .name("<primary>◀ Zurück").build(),
                e -> new BankMainMenu(plugin, viewer).open());
        closeButton(44);
        fill();
    }
}
