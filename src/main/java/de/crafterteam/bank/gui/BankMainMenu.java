package de.crafterteam.bank.gui;

import de.crafterteam.bank.BankPlugin;
import de.crafterteam.bank.model.Account;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** /bank – Übersicht: Geldbeutel + alle Konten. */
public final class BankMainMenu extends Menu {

    private static final int[] ACCOUNT_SLOTS = {19, 21, 23, 25, 28, 30, 32, 34};

    private final BankPlugin plugin;

    public BankMainMenu(BankPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ʙᴀɴᴋ</bold></accent> <dark_gray>┃ <gray>Übersicht", 6);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        var eco = plugin.wallet();

        item(13, ItemBuilder.of(Material.PLAYER_HEAD).skull(viewer)
                .name("<accent><bold>Geldbeutel</bold></accent>")
                .lore("<primary>✦ <gray>Bargeld <dark_gray>» <white>" + eco.format(eco.cachedBalance(viewer.getUniqueId())),
                      "", "<gray>Mit <primary>/pay [Spieler] [Betrag]</primary>",
                      "<gray>kannst du Bargeld direkt senden.")
                .glow(true).build());

        List<Account> accounts = plugin.accounts().accountsOf(viewer.getUniqueId());
        for (int i = 0; i < accounts.size() && i < ACCOUNT_SLOTS.length; i++) {
            Account account = accounts.get(i);
            Account.Tier tier = plugin.accounts().tier(account);
            boolean clan = account.type() == Account.Type.CLAN;

            button(ACCOUNT_SLOTS[i], ItemBuilder.of(clan ? Material.WHITE_BANNER : tier.icon())
                            .name((clan ? "<secondary><bold>" : "<accent><bold>") + account.name() + "</bold>")
                            .lore("<primary>✦ <gray>Guthaben <dark_gray>» <white>" + plugin.wallet().format(account.balance()),
                                  "<primary>✦ <gray>Rang <dark_gray>» " + tier.name(),
                                  "<primary>✦ <gray>Limit <dark_gray>» <white>" + plugin.wallet().format(tier.maxBalance()),
                                  "<primary>✦ <gray>Deine Rolle <dark_gray>» " + account.roleOf(viewer.getUniqueId()).display,
                                  "", "<primary>▶ Klicke zum Verwalten")
                            .glow(clan).build(),
                    e -> new AccountMenu(plugin, viewer, account).open());
        }

        long owned = plugin.accounts().personalCount(viewer.getUniqueId());
        int max = plugin.getConfig().getInt("accounts.max-per-player", 3);
        long cost = plugin.getConfig().getLong("accounts.create-cost", 250);

        if (owned < max) {
            button(49, ItemBuilder.of(Material.LIME_DYE)
                            .name("<success><bold>+ Neues Konto</bold></success>")
                            .lore("<gray>Konten <dark_gray>» <white>" + owned + " <dark_gray>/ <white>" + max,
                                  "<gray>Kosten <dark_gray>» <white>" + plugin.wallet().format(cost),
                                  "", "<primary>▶ Klicke zum Erstellen").build(),
                    e -> {
                        if (!plugin.wallet().withdraw(viewer.getUniqueId(), cost)) {
                            viewer.sendMessage(Text.prefixed("<error>Nicht genug Bargeld für die Kontoeröffnung."));
                            return;
                        }
                        String name = viewer.getName() + " #" + (owned + 1);
                        plugin.accounts().create(viewer.getUniqueId(), name, Account.Type.PERSONAL, null)
                                .thenRun(() -> plugin.getServer().getScheduler().runTask(plugin.plugin(), () -> {
                                    viewer.sendMessage(Text.prefixed(
                                            "<success>Konto <white>" + name + "</white> eröffnet!"));
                                    refresh();
                                }));
                    });
        } else {
            item(49, ItemBuilder.of(Material.GRAY_DYE)
                    .name("<error>Kontolimit erreicht")
                    .lore("<gray>Maximal <white>" + max + "</white> eigene Konten.").build());
        }

        closeButton(53);
        fill();
    }
}
