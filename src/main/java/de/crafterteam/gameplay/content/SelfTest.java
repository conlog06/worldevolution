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
            if (sp != null) sp.selfTest(plugin.islandWorld(), ok -> result("Spawner", ok, null));
        });
    }
}
