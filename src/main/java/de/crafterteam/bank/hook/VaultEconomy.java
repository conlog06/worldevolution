package de.crafterteam.bank.hook;

import de.crafterteam.bank.BankPlugin;
import de.crafterteam.core.api.CrafterAPI;
import net.milkbowl.vault.economy.AbstractEconomy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Die EIGENEN WorldEvolution-Coins als Vault-Economy (Priorität Highest) – Shop-/Jobs-Plugins auf dem
 * WorldEvolution-Server nutzen damit die WE-Coins und nicht die Lobby-Coins des LobbySystems.
 * Online: Cache (sofort). Offline: Datenbank (kurz blockierend, max. 2 s).
 * Diese Klasse wird nur geladen, wenn Vault installiert ist.
 */
public final class VaultEconomy extends AbstractEconomy {

    private final BankPlugin bank;

    private VaultEconomy(BankPlugin bank) {
        this.bank = bank;
    }

    public static void register(BankPlugin bank) {
        Bukkit.getServicesManager().register(net.milkbowl.vault.economy.Economy.class, new VaultEconomy(bank),
                bank.plugin(), ServicePriority.Highest);
        bank.getLogger().info("Vault-Economy registriert – andere Plugins nutzen jetzt die WorldEvolution-Coins.");
    }

    private UUID uuid(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) return p.getUniqueId();
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        return cached == null ? null : cached.getUniqueId();
    }

    private long balance(UUID id) {
        if (id == null) return 0;
        if (bank.wallet().isLoaded(id)) return bank.wallet().cachedBalance(id);
        try {
            return CrafterAPI.database().query("SELECT balance FROM ct_wallets WHERE uuid = ?",
                    rs -> rs.next() ? rs.getLong(1) : 0L, id.toString()).get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            return 0;
        }
    }

    private EconomyResponse withdraw(UUID id, double amount) {
        if (id == null) return fail("Spieler unbekannt");
        if (amount < 0) return fail("Negativer Betrag");
        long a = (long) Math.ceil(amount);
        if (bank.wallet().isLoaded(id)) {
            return bank.wallet().withdraw(id, a) || a == 0
                    ? new EconomyResponse(a, balance(id), EconomyResponse.ResponseType.SUCCESS, null)
                    : fail("Nicht genug " + bank.wallet().currencyName());
        }
        try {
            int rows = CrafterAPI.database().update(
                    "UPDATE ct_wallets SET balance = balance - ? WHERE uuid = ? AND balance >= ?",
                    a, id.toString(), a).get(2, TimeUnit.SECONDS);
            return rows > 0 ? new EconomyResponse(a, balance(id), EconomyResponse.ResponseType.SUCCESS, null)
                    : fail("Nicht genug " + bank.wallet().currencyName());
        } catch (Exception e) {
            return fail("Datenbankfehler");
        }
    }

    private EconomyResponse deposit(UUID id, double amount) {
        if (id == null) return fail("Spieler unbekannt");
        if (amount < 0) return fail("Negativer Betrag");
        long a = (long) Math.floor(amount);
        bank.wallet().deposit(id, a);
        return new EconomyResponse(a, balance(id), EconomyResponse.ResponseType.SUCCESS, null);
    }

    private static EconomyResponse fail(String msg) {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, msg);
    }

    private static EconomyResponse noBank() {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Keine Vault-Banken");
    }

    // ---------------------------------------------------------------- Vault

    @Override public boolean isEnabled() { return bank.plugin().isEnabled(); }
    @Override public String getName() { return "WorldEvolution"; }
    @Override public boolean hasBankSupport() { return false; }
    @Override public int fractionalDigits() { return 0; }
    @Override public String format(double amount) { return bank.wallet().format((long) amount); }
    @Override public String currencyNamePlural() { return bank.wallet().currencyName(); }
    @Override public String currencyNameSingular() { return bank.wallet().currencyName(); }

    @Override public boolean hasAccount(String name) { return uuid(name) != null; }
    @Override public boolean hasAccount(String name, String world) { return hasAccount(name); }
    @Override public boolean hasAccount(OfflinePlayer p) { return true; }
    @Override public boolean hasAccount(OfflinePlayer p, String world) { return true; }

    @Override public double getBalance(String name) { return balance(uuid(name)); }
    @Override public double getBalance(String name, String world) { return getBalance(name); }
    @Override public double getBalance(OfflinePlayer p) { return balance(p.getUniqueId()); }
    @Override public double getBalance(OfflinePlayer p, String world) { return getBalance(p); }

    @Override public boolean has(String name, double amount) { return getBalance(name) >= amount; }
    @Override public boolean has(String name, String world, double amount) { return has(name, amount); }
    @Override public boolean has(OfflinePlayer p, double amount) { return getBalance(p) >= amount; }
    @Override public boolean has(OfflinePlayer p, String world, double amount) { return has(p, amount); }

    @Override public EconomyResponse withdrawPlayer(String name, double amount) { return withdraw(uuid(name), amount); }
    @Override public EconomyResponse withdrawPlayer(String name, String world, double amount) { return withdrawPlayer(name, amount); }
    @Override public EconomyResponse withdrawPlayer(OfflinePlayer p, double amount) { return withdraw(p.getUniqueId(), amount); }
    @Override public EconomyResponse withdrawPlayer(OfflinePlayer p, String world, double amount) { return withdrawPlayer(p, amount); }

    @Override public EconomyResponse depositPlayer(String name, double amount) { return deposit(uuid(name), amount); }
    @Override public EconomyResponse depositPlayer(String name, String world, double amount) { return depositPlayer(name, amount); }
    @Override public EconomyResponse depositPlayer(OfflinePlayer p, double amount) { return deposit(p.getUniqueId(), amount); }
    @Override public EconomyResponse depositPlayer(OfflinePlayer p, String world, double amount) { return depositPlayer(p, amount); }

    @Override public boolean createPlayerAccount(String name) { return true; }
    @Override public boolean createPlayerAccount(String name, String world) { return true; }
    @Override public boolean createPlayerAccount(OfflinePlayer p) { return true; }
    @Override public boolean createPlayerAccount(OfflinePlayer p, String world) { return true; }

    @Override public EconomyResponse createBank(String name, String player) { return noBank(); }
    @Override public EconomyResponse deleteBank(String name) { return noBank(); }
    @Override public EconomyResponse bankBalance(String name) { return noBank(); }
    @Override public EconomyResponse bankHas(String name, double amount) { return noBank(); }
    @Override public EconomyResponse bankWithdraw(String name, double amount) { return noBank(); }
    @Override public EconomyResponse bankDeposit(String name, double amount) { return noBank(); }
    @Override public EconomyResponse isBankOwner(String name, String playerName) { return noBank(); }
    @Override public EconomyResponse isBankMember(String name, String playerName) { return noBank(); }
    @Override public List<String> getBanks() { return List.of(); }
}
