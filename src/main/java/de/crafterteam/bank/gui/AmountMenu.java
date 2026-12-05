package de.crafterteam.bank.gui;

import de.crafterteam.bank.BankPlugin;
import de.crafterteam.bank.manager.AccountManager.TxResult;
import de.crafterteam.bank.model.Account;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** Betrag per Klick zusammenstellen – kein Chat-Input nötig. */
public final class AmountMenu extends Menu {

    public enum Mode { DEPOSIT, WITHDRAW, TRANSFER }

    private static final long[] STEPS = {100, 1_000, 10_000, 100_000};
    private static final int[] PLUS_SLOTS = {19, 20, 21, 22};
    private static final int[] MINUS_SLOTS = {28, 29, 30, 31};

    private final BankPlugin plugin;
    private final Account account;
    private final Mode mode;
    private long amount = 0;
    private Account transferTarget;

    public AmountMenu(BankPlugin plugin, Player viewer, Account account, Mode mode) {
        super(viewer, "<accent><bold>ʙᴀɴᴋ</bold></accent> <dark_gray>┃ <gray>" + switch (mode) {
            case DEPOSIT -> "Einzahlen";
            case WITHDRAW -> "Auszahlen";
            case TRANSFER -> "Überweisen";
        }, 6);
        this.plugin = plugin;
        this.account = account;
        this.mode = mode;
    }

    @Override
    protected void build() {
        border();
        var eco = plugin.wallet();

        long available = switch (mode) {
            case DEPOSIT -> eco.cachedBalance(viewer.getUniqueId());
            case WITHDRAW, TRANSFER -> account.balance();
        };

        item(4, ItemBuilder.of(Material.GOLD_NUGGET)
                .name("<accent><bold>Betrag: " + eco.format(amount) + "</bold></accent>")
                .lore("<gray>Verfügbar <dark_gray>» <white>" + eco.format(available))
                .glow(amount > 0).build());

        for (int i = 0; i < STEPS.length; i++) {
            long step = STEPS[i];
            button(PLUS_SLOTS[i], ItemBuilder.of(Material.LIME_STAINED_GLASS_PANE)
                            .name("<success>+ " + eco.format(step)).build(),
                    e -> { amount = Math.min(available, amount + step); refresh(); });
            button(MINUS_SLOTS[i], ItemBuilder.of(Material.RED_STAINED_GLASS_PANE)
                            .name("<error>- " + eco.format(step)).build(),
                    e -> { amount = Math.max(0, amount - step); refresh(); });
        }

        button(24, ItemBuilder.of(Material.CHEST)
                        .name("<primary>Alles (" + eco.format(available) + ")").build(),
                e -> { amount = available; refresh(); });
        button(33, ItemBuilder.of(Material.BARRIER).name("<gray>Zurücksetzen").build(),
                e -> { amount = 0; refresh(); });

        // Zielkonto bei Überweisung
        if (mode == Mode.TRANSFER) {
            List<Account> targets = plugin.accounts().accountsOf(viewer.getUniqueId()).stream()
                    .filter(a -> a.id() != account.id()).toList();
            if (transferTarget == null && !targets.isEmpty()) transferTarget = targets.getFirst();

            button(40, ItemBuilder.of(Material.ENDER_EYE)
                            .name("<accent>Ziel <dark_gray>» <white>"
                                    + (transferTarget == null ? "kein Konto" : transferTarget.name()))
                            .lore("<primary>▶ Klicke zum Durchschalten").build(),
                    e -> {
                        if (targets.isEmpty()) return;
                        int idx = transferTarget == null ? 0 : targets.indexOf(transferTarget);
                        transferTarget = targets.get((idx + 1) % targets.size());
                        refresh();
                    });
        }

        button(49, ItemBuilder.of(Material.EMERALD_BLOCK)
                        .name("<success><bold>✔ Bestätigen</bold></success>")
                        .lore("<gray>" + eco.format(amount)).glow(amount > 0).build(),
                e -> confirm());

        button(45, ItemBuilder.of(Material.ARROW).name("<primary>◀ Zurück").build(),
                e -> new AccountMenu(plugin, viewer, account).open());
        closeButton(53);
        fill();
    }

    private void confirm() {
        if (amount <= 0) return;
        TxResult result = switch (mode) {
            case DEPOSIT -> plugin.accounts().deposit(account, viewer.getUniqueId(), amount);
            case WITHDRAW -> plugin.accounts().withdraw(account, viewer.getUniqueId(), amount);
            case TRANSFER -> transferTarget == null ? TxResult.NO_PERMISSION
                    : plugin.accounts().transfer(account, transferTarget, viewer.getUniqueId(), amount);
        };
        switch (result) {
            case OK -> {
                viewer.sendMessage(Text.prefixed("<success>Transaktion erfolgreich: <white>"
                        + plugin.wallet().format(amount)));
                new AccountMenu(plugin, viewer, account).open();
            }
            case NO_FUNDS -> viewer.sendMessage(Text.prefixed("<error>Nicht genug Guthaben."));
            case LIMIT_REACHED -> viewer.sendMessage(Text.prefixed(
                    "<error>Kontolimit erreicht <gray>– Upgrade nötig!"));
            case NO_PERMISSION -> viewer.sendMessage(Text.prefixed("<error>Keine Berechtigung."));
        }
    }
}
