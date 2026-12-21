package de.crafterteam.gameplay.content;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 📣 Discord-Webhook: Rekorde, Turniersieger, Bürgermeister-Wahl und Mietflächen-Warnungen landen im Discord.
 * In der config {@code discord.webhook} die Webhook-URL eintragen (Kanal → Integrationen → Webhooks).
 */
public final class Discord implements Feature {

    private final GameplayPlugin plugin;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public Discord(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    private String url() {
        String u = plugin.getConfig().getString("discord.webhook");
        return u == null || u.isBlank() || !u.startsWith("https://") ? null : u.trim();
    }

    /** Sendet eine Nachricht, wenn die Kategorie aktiviert ist (discord.send.&lt;kategorie&gt;). MiniMessage wird entfernt. */
    public void send(String category, String title, String miniMessage, int color) {
        String url = url();
        if (url == null || !plugin.getConfig().getBoolean("discord.send." + category, true)) return;
        String text = PlainTextComponentSerializer.plainText().serialize(Text.mm(miniMessage));
        String json = "{\"username\":" + q(plugin.getConfig().getString("discord.name") == null ? "CrafterTeam" : plugin.getConfig().getString("discord.name"))
                + ",\"embeds\":[{\"title\":" + q(title) + ",\"description\":" + q(text) + ",\"color\":" + color + "}]}";
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build();
        http.sendAsync(req, HttpResponse.BodyHandlers.discarding()).exceptionally(e -> {
            plugin.getLogger().warning("Discord-Webhook: " + e.getMessage());
            return null;
        });
    }

    private static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> { }
                default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
        }
        return b.append('"').toString();
    }

    /**
     * Live-Status: eine Nachricht im Discord, die regelmäßig aktualisiert wird (discord.status-webhook).
     * Die Nachrichten-ID wird gemerkt; wird die Nachricht gelöscht, entsteht eine neue.
     */
    public void status(Features features, String title, String body, int color) {
        String u = plugin.getConfig().getString("discord.status-webhook");
        if (u == null || !u.startsWith("https://")) return;
        String url = u.trim();
        String json = "{\"embeds\":[{\"title\":" + q(title) + ",\"description\":" + q(body) + ",\"color\":" + color
                + ",\"timestamp\":\"" + java.time.Instant.now() + "\"}]}";
        String id = features.store().global("discord:status-id", "");
        HttpRequest.Builder b = HttpRequest.newBuilder().timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json");
        HttpRequest req = id.isBlank()
                ? b.uri(URI.create(url + (url.contains("?") ? "&" : "?") + "wait=true")).POST(HttpRequest.BodyPublishers.ofString(json)).build()
                : b.uri(URI.create(url + "/messages/" + id)).method("PATCH", HttpRequest.BodyPublishers.ofString(json)).build();
        http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenAccept(res -> {
            if (res.statusCode() == 404) { features.store().setGlobal("discord:status-id", ""); return; }
            if (id.isBlank() && res.statusCode() / 100 == 2) {
                var m = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"(\\d+)\"").matcher(res.body());
                String hook = url.replaceAll(".*/webhooks/(\\d+)/.*", "$1");
                while (m.find()) {
                    if (m.group(1).equals(hook)) continue; // ID des Webhooks selbst überspringen
                    features.store().setGlobal("discord:status-id", m.group(1));
                    break;
                }
            }
        }).exceptionally(e -> null);
    }

    /** Bequemer statischer Zugriff über Features */
    public static void post(Features f, String category, String title, String mm, int color) {
        Discord d = f == null ? null : f.get(Discord.class);
        if (d != null) d.send(category, title, mm, color);
    }
}
