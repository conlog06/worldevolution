package de.crafterteam.ranks;

import de.crafterteam.core.text.Text;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Join: Rang laden & anwenden. Chat: Format mit Rang-Prefix. */
public final class RankListener implements Listener {

    private final RankPlugin plugin;

    public RankListener(RankPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        plugin.ranks().load(player.getUniqueId()).thenRun(() ->
                plugin.getServer().getScheduler().runTask(plugin.plugin(), () -> {
                    if (player.isOnline()) plugin.ranks().apply(player);
                }));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.ranks().unload(event.getPlayer());
    }

    @EventHandler
    public void onChat(AsyncChatEvent event) {
        if (event.getPlayer().hasPermission("crafterteam.premium.chatcolor")) {
            String raw = PlainTextComponentSerializer.plainText().serialize(event.message());
            event.message(de.crafterteam.core.text.Text.mm(raw));
        }
        String format = plugin.getConfig().getString("chat-format",
                "{prefix} <white>{name} <dark_gray>» <gray>{message}");
        event.renderer(ChatRenderer.viewerUnaware((source, displayName, message) -> {
            var rank = plugin.ranks().rankOf(source.getUniqueId());
            String withoutMessage = format
                    .replace("{prefix}", rank.prefix())
                    .replace("{name}", ChatTitles.of(source.getUniqueId()) + "<white>" + source.getName());
            int split = withoutMessage.indexOf("{message}");
            if (split < 0) {
                return Text.mm(withoutMessage,
                        Placeholder.component("message", message)).append(message);
            }
            Component before = Text.mm(withoutMessage.substring(0, split));
            Component after = Text.mm(withoutMessage.substring(split + "{message}".length()));
            return before.append(message.colorIfAbsent(net.kyori.adventure.text.format.NamedTextColor.GRAY)).append(after);
        }));
    }
}
