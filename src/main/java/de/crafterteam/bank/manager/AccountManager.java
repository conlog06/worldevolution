package de.crafterteam.bank.manager;

import de.crafterteam.bank.BankPlugin;
import de.crafterteam.bank.model.Account;
import de.crafterteam.core.api.CrafterAPI;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Konten-Verwaltung: Mehrkonten, Kontoränge, geteilte Konten, Clanbank, Zinsen.
 * Geladene Konten (mind. ein Mitglied online) sind Cache-Autorität, DB Write-Through.
 */
public final class AccountManager {

    private final BankPlugin plugin;
    private final List<Account.Tier> tiers = new ArrayList<>();
    private final Map<Integer, Account> byId = new ConcurrentHashMap<>();
    private final Map<UUID, Set<Integer>> memberships = new ConcurrentHashMap<>();

    public AccountManager(BankPlugin plugin) {
        this.plugin = plugin;
        loadTiers();
    }

    public void loadTiers() {
        tiers.clear();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("tiers");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection t = sec.getConfigurationSection(key);
            if (t == null) continue;
            tiers.add(new Account.Tier(key,
                    t.getString("name", key),
                    Material.valueOf(t.getString("icon", "IRON_BLOCK")),
                    t.getLong("max-balance", 25_000),
                    t.getDouble("interest", 0.01),
                    t.getLong("upgrade-cost", 0)));
        }
    }

    public Account.Tier tier(Account account) {
        return tiers.get(Math.min(account.tier(), tiers.size() - 1));
    }

    public Optional<Account.Tier> nextTier(Account account) {
        int next = account.tier() + 1;
        return next < tiers.size() ? Optional.of(tiers.get(next)) : Optional.empty();
    }

    /* ── Tabellen ─────────────────────────────────── */

    public CompletableFuture<Void> createTables() {
        var db = CrafterAPI.database();
        return db.update("""
                CREATE TABLE IF NOT EXISTS ct_bank_accounts (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    name VARCHAR(32) NOT NULL,
                    type VARCHAR(10) NOT NULL,
                    clan_id INT NULL,
                    tier INT NOT NULL DEFAULT 0,
                    balance BIGINT NOT NULL DEFAULT 0,
                    created BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_bank_members (
                    account_id INT NOT NULL,
                    uuid CHAR(36) NOT NULL,
                    role VARCHAR(10) NOT NULL,
                    PRIMARY KEY (account_id, uuid)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenCompose(i -> db.update("""
                CREATE TABLE IF NOT EXISTS ct_bank_log (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    account_id INT NOT NULL,
                    uuid CHAR(36) NOT NULL,
                    action VARCHAR(16) NOT NULL,
                    amount BIGINT NOT NULL,
                    ts BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """)).thenApply(i -> null);
    }

    /** Jede Kontobewegung wird geloggt – man sieht WER eingezahlt/abgehoben hat. */
    public void logTransaction(int accountId, UUID actor, String action, long amount) {
        CrafterAPI.database().update(
                "INSERT INTO ct_bank_log (account_id, uuid, action, amount, ts) VALUES (?, ?, ?, ?, ?)",
                accountId, actor.toString(), action, amount, System.currentTimeMillis());
    }

    /** Letzte Bewegungen als fertig formatierte Zeilen (Berlin-Zeit). */
    public CompletableFuture<java.util.List<String>> recentLog(int accountId, int limit) {
        return CrafterAPI.database().query(
                "SELECT uuid, action, amount, ts FROM ct_bank_log "
                        + "WHERE account_id = ? ORDER BY id DESC LIMIT " + limit, rs -> {
            java.util.List<String> lines = new java.util.ArrayList<>();
            var fmt = new java.text.SimpleDateFormat("dd.MM. HH:mm");
            fmt.setTimeZone(java.util.TimeZone.getTimeZone("Europe/Berlin"));
            while (rs.next()) {
                String name = de.crafterteam.core.util.Names.of(
                        UUID.fromString(rs.getString(1)));
                lines.add("<dark_gray>" + fmt.format(new java.util.Date(rs.getLong(4)))
                        + " <white>" + (name != null ? name : "?")
                        + (rs.getString(2).equals("DEPOSIT") ? " <success>+" : " <error>-")
                        + String.format("%,d", rs.getLong(3)) + " ⛁");
            }
            return lines;
        }, accountId);
    }

    /* ── Laden / Entladen ─────────────────────────── */

    public CompletableFuture<Void> load(UUID uuid) {
        var db = CrafterAPI.database();
        return db.query("""
                SELECT a.id, a.name, a.type, a.clan_id, a.tier, a.balance
                FROM ct_bank_accounts a JOIN ct_bank_members m ON a.id = m.account_id
                WHERE m.uuid = ?
                """, rs -> {
            List<Account> list = new ArrayList<>();
            while (rs.next()) {
                Integer clanId = rs.getObject(4) == null ? null : rs.getInt(4);
                list.add(new Account(rs.getInt(1), rs.getString(2),
                        Account.Type.valueOf(rs.getString(3)), clanId,
                        rs.getInt(5), rs.getLong(6)));
            }
            return list;
        }, uuid.toString()).thenCompose(list -> {
            Set<Integer> ids = ConcurrentHashMap.newKeySet();
            List<CompletableFuture<?>> memberLoads = new ArrayList<>();
            for (Account account : list) {
                ids.add(account.id());
                Account cached = byId.putIfAbsent(account.id(), account);
                Account target = cached != null ? cached : account;
                memberLoads.add(loadMembers(target));
            }
            memberships.put(uuid, ids);
            return CompletableFuture.allOf(memberLoads.toArray(CompletableFuture[]::new));
        });
    }

    private CompletableFuture<Void> loadMembers(Account account) {
        return CrafterAPI.database().query(
                "SELECT uuid, role FROM ct_bank_members WHERE account_id = ?",
                rs -> {
                    account.members().clear();
                    while (rs.next()) {
                        account.members().put(UUID.fromString(rs.getString(1)),
                                Account.Role.valueOf(rs.getString(2)));
                    }
                    return null;
                }, account.id()).thenApply(x -> null);
    }

    public void unload(UUID uuid) {
        Set<Integer> ids = memberships.remove(uuid);
        if (ids == null) return;
        for (int id : ids) {
            Account account = byId.get(id);
            if (account == null) continue;
            boolean anyOnline = account.members().keySet().stream()
                    .anyMatch(memberships::containsKey);
            if (!anyOnline) byId.remove(id);
        }
    }

    public List<Account> accountsOf(UUID uuid) {
        return memberships.getOrDefault(uuid, Set.of()).stream()
                .map(byId::get).filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(Account::id)).toList();
    }

    public long personalCount(UUID uuid) {
        return accountsOf(uuid).stream()
                .filter(a -> a.type() == Account.Type.PERSONAL && a.isOwner(uuid)).count();
    }

    /* ── Erstellen ────────────────────────────────── */

    public CompletableFuture<Account> create(UUID owner, String name, Account.Type type, Integer clanId) {
        var db = CrafterAPI.database();
        return db.update("INSERT INTO ct_bank_accounts (name, type, clan_id, created) VALUES (?, ?, ?, ?)",
                        name, type.name(), clanId, System.currentTimeMillis())
                .thenCompose(i -> db.query(
                        "SELECT id FROM ct_bank_accounts WHERE name = ? ORDER BY id DESC LIMIT 1",
                        rs -> { rs.next(); return rs.getInt(1); }, name))
                .thenCompose(id -> db.update(
                                "INSERT INTO ct_bank_members (account_id, uuid, role) VALUES (?, ?, ?)",
                                id, owner.toString(), Account.Role.OWNER.name())
                        .thenApply(i -> {
                            Account account = new Account(id, name, type, clanId, 0, 0);
                            account.members().put(owner, Account.Role.OWNER);
                            byId.put(id, account);
                            memberships.computeIfAbsent(owner, u -> ConcurrentHashMap.newKeySet()).add(id);
                            return account;
                        }));
    }

    /** API fürs Social-Modul: legt die Clanbank an. */
    public CompletableFuture<Account> createClanAccount(int clanId, String clanName, UUID founder) {
        return create(founder, "Clan " + clanName, Account.Type.CLAN, clanId);
    }

    /* ── Geldbewegungen (Main-Thread, Cache-Autorität) ── */

    public enum TxResult { OK, NO_FUNDS, LIMIT_REACHED, NO_PERMISSION }

    public TxResult deposit(Account account, UUID actor, long amount) {
        if (account.roleOf(actor) == null) return TxResult.NO_PERMISSION;
        long cap = tier(account).maxBalance();
        if (account.balance() + amount > cap) return TxResult.LIMIT_REACHED;
        if (!plugin.wallet().withdraw(actor, amount)) return TxResult.NO_FUNDS;
        account.setBalance(account.balance() + amount);
        persist(account);
        log(account, actor, "DEPOSIT", amount);
        logTransaction(account.id(), actor, "DEPOSIT", amount);
        return TxResult.OK;
    }

    public TxResult withdraw(Account account, UUID actor, long amount) {
        if (account.roleOf(actor) == null) return TxResult.NO_PERMISSION;
        if (account.balance() < amount) return TxResult.NO_FUNDS;
        account.setBalance(account.balance() - amount);
        plugin.wallet().deposit(actor, amount);
        persist(account);
        log(account, actor, "WITHDRAW", amount);
        logTransaction(account.id(), actor, "WITHDRAW", amount);
        return TxResult.OK;
    }

    public TxResult transfer(Account from, Account to, UUID actor, long amount) {
        if (from.roleOf(actor) == null) return TxResult.NO_PERMISSION;
        if (from.balance() < amount) return TxResult.NO_FUNDS;
        if (to.balance() + amount > tier(to).maxBalance()) return TxResult.LIMIT_REACHED;
        from.setBalance(from.balance() - amount);
        to.setBalance(to.balance() + amount);
        persist(from);
        persist(to);
        log(from, actor, "TRANSFER_OUT", amount);
        log(to, actor, "TRANSFER_IN", amount);
        logTransaction(from.id(), actor, "WITHDRAW", amount);
        logTransaction(to.id(), actor, "DEPOSIT", amount);
        return TxResult.OK;
    }

    public TxResult upgrade(Account account, UUID actor) {
        if (!account.isOwner(actor)) return TxResult.NO_PERMISSION;
        Optional<Account.Tier> next = nextTier(account);
        if (next.isEmpty()) return TxResult.LIMIT_REACHED;
        long cost = tier(account).upgradeCost();
        if (account.balance() < cost) return TxResult.NO_FUNDS;
        account.setBalance(account.balance() - cost);
        account.setTier(account.tier() + 1);
        long bal = account.balance();
        int lvl = account.tier();
        CrafterAPI.database().ordered("account:" + account.id(), () -> CrafterAPI.database().update(
                "UPDATE ct_bank_accounts SET tier = ?, balance = ? WHERE id = ?", lvl, bal, account.id()));
        log(account, actor, "UPGRADE", cost);
        return TxResult.OK;
    }

    /* ── Konten teilen ────────────────────────────── */

    public CompletableFuture<Boolean> addMember(Account account, UUID actor, UUID target) {
        if (!account.isOwner(actor) || account.roleOf(target) != null) {
            return CompletableFuture.completedFuture(false);
        }
        account.members().put(target, Account.Role.MEMBER);
        memberships.computeIfAbsent(target, u -> ConcurrentHashMap.newKeySet()).add(account.id());
        return CrafterAPI.database().update(
                        "INSERT INTO ct_bank_members (account_id, uuid, role) VALUES (?, ?, ?)",
                        account.id(), target.toString(), Account.Role.MEMBER.name())
                .thenApply(i -> true);
    }

    public CompletableFuture<Boolean> removeMember(Account account, UUID actor, UUID target) {
        if (!account.isOwner(actor) || target.equals(actor)) {
            return CompletableFuture.completedFuture(false);
        }
        account.members().remove(target);
        Set<Integer> ids = memberships.get(target);
        if (ids != null) ids.remove(account.id());
        return CrafterAPI.database().update(
                        "DELETE FROM ct_bank_members WHERE account_id = ? AND uuid = ?",
                        account.id(), target.toString())
                .thenApply(i -> true);
    }

    /* ── Zinsen ───────────────────────────────────── */

    public void applyInterest() {
        for (int t = 0; t < tiers.size(); t++) {
            Account.Tier tier = tiers.get(t);
            CrafterAPI.database().update("""
                    UPDATE ct_bank_accounts
                    SET balance = LEAST(?, balance + FLOOR(balance * ?))
                    WHERE tier = ?
                    """, tier.maxBalance(), tier.interest(), t);
        }
        // Cache der geladenen Konten nachziehen
        for (Account account : byId.values()) {
            CrafterAPI.database().query(
                    "SELECT balance FROM ct_bank_accounts WHERE id = ?",
                    rs -> { rs.next(); return rs.getLong(1); },
                    account.id()
            ).thenAccept(account::setBalance);
        }
    }

    /* ── Intern ───────────────────────────────────── */

    private void persist(Account account) {
        long balance = account.balance();
        CrafterAPI.database().ordered("account:" + account.id(), () -> CrafterAPI.database().update(
                "UPDATE ct_bank_accounts SET balance = ? WHERE id = ?", balance, account.id()));
    }

    private void log(Account account, UUID actor, String action, long amount) {
        CrafterAPI.database().update(
                "INSERT INTO ct_bank_log (account_id, uuid, action, amount, ts) VALUES (?, ?, ?, ?, ?)",
                account.id(), actor.toString(), action, amount, System.currentTimeMillis());
    }
}
