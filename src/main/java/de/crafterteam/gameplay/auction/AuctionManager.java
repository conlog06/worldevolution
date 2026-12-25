package de.crafterteam.gameplay.auction;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🏛 Auktionshaus: Spieler stellen Items ein, andere kaufen sie.
 * – Verkäufer werden auch OFFLINE ausgezahlt (direktes SQL-Update aufs Wallet)
 * – Auktionen laufen ab und können vom Verkäufer zurückgeholt werden
 * – Items werden mit Papers ItemStack-Bytes verlustfrei in MySQL gespeichert
 */
public final class AuctionManager {

    public static final class Auction {
        public final int id;
        public final UUID seller;
        public final ItemStack item;
        public final long price;
        public final long expiresAt;

        Auction(int id, UUID seller, ItemStack item, long price, long expiresAt) {
            this.id = id;
            this.seller = seller;
            this.item = item;
            this.price = price;
            this.expiresAt = expiresAt;
        }

        public boolean expired() { return System.currentTimeMillis() > expiresAt; }
    }

    private final GameplayPlugin plugin;
    private final Map<Integer, Auction> auctions = new ConcurrentHashMap<>();

    public AuctionManager(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    public CompletableFuture<Void> createTables() {
        return CrafterAPI.database().update("""
                CREATE TABLE IF NOT EXISTS ct_auctions (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    seller CHAR(36) NOT NULL,
                    item_data BLOB NOT NULL,
                    price BIGINT NOT NULL,
                    created BIGINT NOT NULL,
                    expires BIGINT NOT NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """).thenApply(i -> null);
    }

    public CompletableFuture<Void> loadAll() {
        return CrafterAPI.database().query(
                "SELECT id, seller, item_data, price, expires FROM ct_auctions", rs -> {
                    auctions.clear();
                    while (rs.next()) {
                        try {
                            ItemStack item = ItemStack.deserializeBytes(rs.getBytes(3));
                            auctions.put(rs.getInt(1), new Auction(rs.getInt(1),
                                    UUID.fromString(rs.getString(2)), item,
                                    rs.getLong(4), rs.getLong(5)));
                        } catch (Exception ignored) {
                            // Item aus alter MC-Version nicht mehr lesbar – überspringen
                        }
                    }
                    return null;
                }).thenAccept(x ->
                plugin.getLogger().info(auctions.size() + " Auktionen geladen."));
    }

    /** Aktive Auktionen, neueste zuerst; abgelaufene eigene bleiben sichtbar (zum Zurückholen). */
    public List<Auction> browsable(UUID viewer) {
        return auctions.values().stream()
                .filter(a -> !a.expired() || a.seller.equals(viewer))
                .sorted(Comparator.comparingInt((Auction a) -> a.id).reversed())
                .toList();
    }

    public long countOf(UUID seller) {
        return auctions.values().stream().filter(a -> a.seller.equals(seller)).count();
    }

    /* ── Einstellen ───────────────────────────────── */

    public enum SellResult { OK, NO_ITEM, TOO_MANY, NO_FEE, NO_ECONOMY }

    public SellResult sell(Player player, long price) {
        ItemStack inHand = player.getInventory().getItemInMainHand();
        if (inHand.getType() == Material.AIR) return SellResult.NO_ITEM;
        int maxListings = plugin.getConfig().getInt("auction.max-listings", 5);
        if (player.hasPermission("crafterteam.premium.ah")) maxListings *= 2;
        if (countOf(player.getUniqueId()) >= maxListings) return SellResult.TOO_MANY;
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) return SellResult.NO_ECONOMY;

        long fee = player.hasPermission("crafterteam.premium.nofee") ? 0
                : price * plugin.getConfig().getInt("auction.listing-fee-percent", 2) / 100;
        if (fee > 0 && !eco.withdraw(player.getUniqueId(), fee)) return SellResult.NO_FEE;

        ItemStack item = inHand.clone();
        player.getInventory().setItemInMainHand(null);

        long expires = System.currentTimeMillis()
                + plugin.getConfig().getLong("auction.duration-hours", 48) * 3_600_000L;
        byte[] data = item.serializeAsBytes();

        CrafterAPI.database().update(
                        "INSERT INTO ct_auctions (seller, item_data, price, created, expires) VALUES (?, ?, ?, ?, ?)",
                        player.getUniqueId().toString(), data, price, System.currentTimeMillis(), expires)
                .thenCompose(i -> CrafterAPI.database().query(
                        "SELECT MAX(id) FROM ct_auctions WHERE seller = ?",
                        rs -> { rs.next(); return rs.getInt(1); }, player.getUniqueId().toString()))
                .thenAccept(id -> auctions.put(id,
                        new Auction(id, player.getUniqueId(), item, price, expires)));

        player.sendMessage(Text.prefixed("<success>Auktion eingestellt für <white>" + eco.format(price)
                + (fee > 0 ? " <dark_gray>(Gebühr: " + eco.format(fee) + ")" : "")));
        return SellResult.OK;
    }

    /* ── Kaufen / Abbrechen ───────────────────────── */

    public enum BuyResult { OK, GONE, EXPIRED, OWN, NO_MONEY, NO_ECONOMY }

    public BuyResult buy(Player buyer, int auctionId) {
        Auction auction = auctions.get(auctionId);
        if (auction == null) return BuyResult.GONE;
        if (auction.seller.equals(buyer.getUniqueId())) return BuyResult.OWN;
        if (auction.expired()) return BuyResult.EXPIRED;
        var eco = CrafterAPI.economy().orElse(null);
        if (eco == null) return BuyResult.NO_ECONOMY;
        if (!eco.withdraw(buyer.getUniqueId(), auction.price)) return BuyResult.NO_MONEY;

        auctions.remove(auctionId);
        CrafterAPI.database().update("DELETE FROM ct_auctions WHERE id = ?", auctionId);
        de.crafterteam.gameplay.content.Ledger.log("auktion", buyer.getUniqueId(), auction.seller, -auction.price,
                de.crafterteam.gameplay.content.Ledger.items(java.util.List.of(auction.item)));
        give(buyer, auction.item);
        payoutSeller(auction.seller, auction.price, buyer.getName());
        buyer.sendMessage(Text.prefixed("<success>Gekauft für <white>" + eco.format(auction.price)));
        return BuyResult.OK;
    }

    /** Eigene Auktion abbrechen bzw. abgelaufene zurückholen. */
    public boolean cancel(Player player, int auctionId) {
        Auction auction = auctions.get(auctionId);
        if (auction == null || !auction.seller.equals(player.getUniqueId())) return false;
        auctions.remove(auctionId);
        CrafterAPI.database().update("DELETE FROM ct_auctions WHERE id = ?", auctionId);
        give(player, auction.item);
        player.sendMessage(Text.prefixed("<gray>Auktion beendet – Item zurückerhalten."));
        return true;
    }

    /* ── Intern ───────────────────────────────────── */

    private void give(Player player, ItemStack item) {
        player.getInventory().addItem(item).values().forEach(rest ->
                player.getWorld().dropItemNaturally(player.getLocation(), rest));
    }

    /** Verkäufer auszahlen – online über die Economy, offline direkt in MySQL. */
    private void payoutSeller(UUID seller, long amount, String buyerName) {
        Player online = Bukkit.getPlayer(seller);
        var eco = CrafterAPI.economy().orElse(null);
        if (eco != null) { // bucht auch offline richtig
            eco.deposit(seller, amount);
            if (online == null) return;
            online.sendMessage(Text.prefixed("<success>Auktion verkauft an <primary>" + buyerName
                    + "</primary>: <white>+" + eco.format(amount)));
        } else {
            CrafterAPI.database().update(
                    "UPDATE ct_wallets SET balance = balance + ? WHERE uuid = ?",
                    amount, seller.toString());
        }
    }
}
