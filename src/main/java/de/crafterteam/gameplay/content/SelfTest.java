package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.World;

import java.util.List;
import java.util.UUID;

/** 🔧 {@code weselbsttest} (Konsole/Admin): prüft Handels-Log, Block-Log & Spawner mit echter Datenbank und räumt danach auf. */
public final class SelfTest implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;

    public SelfTest(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    static final UUID WALLET = new UUID(0, 1);

    /** Eigene Klasse als Aufrufer → im Log muss als Quelle „SelfTest“ stehen */
    static void book(long amount) {
        CrafterAPI.economy().ifPresent(e -> e.deposit(WALLET, amount));
    }

    /** 300 schnelle Buchungen + sofortiges Neuladen: Kontostand und Spielerdaten müssen exakt stimmen */
    private java.util.concurrent.CompletableFuture<Boolean> storage() {
        UUID u = new UUID(0, 3);
        var eco = CrafterAPI.economy().orElse(null);
        if (!(eco instanceof de.crafterteam.bank.manager.WalletManager w)) return java.util.concurrent.CompletableFuture.completedFuture(false);
        var loading = w.load(u);
        w.deposit(u, 7); // trifft ein, während noch geladen wird
        return loading.thenCompose(start -> {
            for (int i = 1; i <= 300; i++) {
                w.deposit(u, i);
                if (i % 3 == 0) w.withdraw(u, i - 1);
                features.store().set(u, "selbsttest", String.valueOf(i));
            }
            long want = w.cachedBalance(u);
            w.unload(u);
            w.deposit(u, 11); // offline
            var again = w.load(u);
            return again.thenCombine(features.store().load(u), (now, x) -> {
                boolean ok = now == want + 11 && features.store().get(u, "selbsttest", "").equals("300");
                if (!ok) plugin.getLogger().warning("Speichern: erwartet " + (want + 11) + ", bekommen " + now + " / " + features.store().get(u, "selbsttest", ""));
                return ok;
            });
        }).whenComplete((x, ex) -> {
            w.unload(u);
            features.store().unload(u);
            CrafterAPI.database().update("delete from ct_wallets where uuid = ?", u.toString());
            CrafterAPI.database().update("delete from we_data where uuid = ?", u.toString());
        });
    }

    private void result(String name, Boolean ok, Throwable ex) {
        if (ex == null && Boolean.TRUE.equals(ok)) plugin.getLogger().info("Selbsttest " + name + " ✔");
        else plugin.getLogger().warning("Selbsttest " + name + " FEHLER" + (ex == null ? "" : ": " + ex));
    }

    @Override
    public void commands(Commands r) {
        Cmd.register(r, "weselbsttest", List.of(), "Selbsttest: Handels-Log, Block-Log, Spawner", "crafterteam.selftest.admin", (s, a) -> {
            World w = plugin.cityWorld();
            Ledger l = features.get(Ledger.class);
            BlockLog b = features.get(BlockLog.class);
            Spawners sp = features.get(Spawners.class);
            if (l != null) l.selfTest().whenComplete((ok, ex) -> result("Handels-Log", ok, ex));
            if (b != null) b.selfTest(w).whenComplete((ok, ex) -> result("Block-Log", ok, ex));
            result("Silvester", NewYear.selfTest(), null);
            storage().whenComplete((ok, ex) -> result("Speichern", ok, ex));
            if (sp != null) sp.selfTest(plugin.islandWorld(), ok -> result("Spawner", ok, null));
        });
    }
}
