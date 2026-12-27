package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 🎒 Inventar-Schutz für Minispiele: das Inventar wird VOR dem Leeren als Datei gesichert
 * ({@code plugins/WorldEvolution/safe-inventories/<uuid>.bin}) und danach zurückgegeben.
 * Stürzt der Server mitten im Spiel ab, bekommt der Spieler es beim nächsten Join zurück.
 */
public final class SafeInventory implements Feature, Listener {

    private static Path dir;
    /** Spieler mit offener Sicherung – im Speicher, weil active() ständig abgefragt wird */
    private static final java.util.Set<java.util.UUID> ACTIVE = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final GameplayPlugin plugin;

    public SafeInventory(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        dir = plugin.getDataFolder().toPath().resolve("safe-inventories");
    }

    private static Path file(Player p) {
        return dir.resolve(p.getUniqueId() + ".bin");
    }

    /** Spielt gerade mit geliehenem Inventar (Minispiel, Bauwettbewerb)? Dann keine Lager, kein Handel */
    public static boolean active(Player p) {
        return ACTIVE.contains(p.getUniqueId());
    }

    /** Sichern & leeren. @return false = konnte nicht gesichert werden, Inventar unverändert */
    public static boolean store(Player p) {
        if (dir == null || Files.exists(file(p))) return false; // nie eine vorhandene Sicherung überschreiben
        try {
            Files.createDirectories(dir);
            Path tmp = dir.resolve(p.getUniqueId() + ".tmp");
            Files.write(tmp, ItemStack.serializeItemsAsBytes(p.getInventory().getContents()));
            Files.move(tmp, file(p), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            org.bukkit.Bukkit.getLogger().warning("[WorldEvolution] Inventar von " + p.getName() + " nicht gesichert: " + e);
            return false;
        }
        ACTIVE.add(p.getUniqueId());
        p.getInventory().clear();
        return true;
    }

    /** Gesichertes Inventar zurückgeben. @return true, wenn es eine Sicherung gab */
    public static boolean restore(Player p) {
        if (dir == null || !Files.exists(file(p))) return false;
        try {
            ItemStack[] items = ItemStack.deserializeItemsFromBytes(Files.readAllBytes(file(p)));
            p.setItemOnCursor(null);
            p.getInventory().setContents(items);
            p.saveData(); // erst speichern, dann Sicherung löschen → kein Verlust, keine Verdopplung
            Files.deleteIfExists(file(p));
            ACTIVE.remove(p.getUniqueId());
            return true;
        } catch (IOException | RuntimeException e) {
            org.bukkit.Bukkit.getLogger().warning("[WorldEvolution] Inventar von " + p.getName() + " nicht wiederhergestellt (Datei bleibt erhalten): " + e);
            return false;
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        if (restore(e.getPlayer())) {
            if (e.getPlayer().getGameMode() != org.bukkit.GameMode.SURVIVAL) e.getPlayer().setGameMode(org.bukkit.GameMode.SURVIVAL);
            plugin.getLogger().info("Inventar von " + e.getPlayer().getName() + " nach Abbruch wiederhergestellt.");
            e.getPlayer().sendMessage(Text.prefixed("<success>🎒 Dein Inventar aus dem letzten Minispiel wurde wiederhergestellt."));
        }
    }

    /** Selbsttest beim Start (Serialisierung hin & zurück) */
    @Override
    public void enable() {
        ItemStack[] in = {new ItemStack(org.bukkit.Material.DIAMOND, 3), null, plugin.customItems().create("bosssiegel")};
        ItemStack[] out = ItemStack.deserializeItemsFromBytes(ItemStack.serializeItemsAsBytes(in));
        boolean ok = out.length == 3 && in[0].equals(out[0]) && (out[1] == null || out[1].isEmpty()) && in[2].equals(out[2]);
        if (ok) plugin.getLogger().info("Inventar-Schutz bereit ✔");
        else plugin.getLogger().warning("Inventar-Schutz: Selbsttest fehlgeschlagen");
    }
}
