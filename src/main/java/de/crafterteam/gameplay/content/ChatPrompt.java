package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** ✍ Nächste Chat-Nachricht eines Spielers abfangen (für Menüs: Namen eingeben usw.). „abbrechen“ bricht ab. */
public final class ChatPrompt implements Listener {

    private static final Map<UUID, Consumer<String>> WAITING = new ConcurrentHashMap<>();
    private static Plugin plugin;

    ChatPrompt(Plugin p) {
        plugin = p;
    }

    public static void ask(Player p, String question, Consumer<String> answer) {
        p.closeInventory();
        WAITING.put(p.getUniqueId(), answer);
        p.sendMessage(Text.prefixed(question + " <dark_gray>(in den Chat schreiben · <red>abbrechen</red>)"));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Consumer<String> c = WAITING.remove(e.getPlayer().getUniqueId());
        if (c == null) return;
        e.setCancelled(true);
        String msg = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        if (msg.equalsIgnoreCase("abbrechen") || msg.equalsIgnoreCase("cancel")) {
            e.getPlayer().sendMessage(Text.prefixed("<gray>Abgebrochen."));
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> c.accept(msg));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        WAITING.remove(e.getPlayer().getUniqueId());
    }
}
