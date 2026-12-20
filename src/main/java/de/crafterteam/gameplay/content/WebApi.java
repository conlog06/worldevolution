package de.crafterteam.gameplay.content;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.gameplay.GameplayPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;

/**
 * 🌐 Mini-Web-API + Dashboard (config {@code web-api}, standardmäßig aus):
 * GET /           → Dashboard (Kurse, Clan-Wettbewerb, Bürgermeister, Top-Fähigkeiten)
 * GET /api/status, /api/stocks, /api/clanwar, /api/mayor, /api/skills
 * Nur lesend; optional mit Token (?token=… oder Header X-Token).
 */
public final class WebApi implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;
    private HttpServer server;
    private volatile String statusJson = "{}";

    public WebApi(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        int port = plugin.getConfig().getInt("web-api.port", 8095);
        String bind = plugin.getConfig().getString("web-api.bind", "0.0.0.0");
        try {
            server = HttpServer.create(new InetSocketAddress(bind, port), 0);
        } catch (IOException e) {
            plugin.getLogger().warning("Web-API: Port " + port + " belegt – " + e.getMessage());
            return;
        }
        server.setExecutor(Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "WE-WebApi");
            t.setDaemon(true);
            return t;
        }));
        server.createContext("/", this::handle);
        server.start();
        // Status-Snapshot auf dem Main-Thread erzeugen (Bukkit-API ist nicht threadsicher)
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> statusJson = "{\"online\":" + plugin.getServer().getOnlinePlayers().size()
                + ",\"max\":" + plugin.getServer().getMaxPlayers() + ",\"tps\":" + String.format(java.util.Locale.ROOT, "%.1f", plugin.getServer().getTPS()[0])
                + ",\"version\":\"" + esc(plugin.getPluginMeta().getVersion()) + "\"}", 20L, 100L);
        plugin.getLogger().info("Web-API läuft auf " + bind + ":" + port);
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("<[^>]*>", "");
    }

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            String token = plugin.getConfig().getString("web-api.token", "");
            String q = ex.getRequestURI().getQuery() == null ? "" : ex.getRequestURI().getQuery();
            if (!token.isBlank() && !q.contains("token=" + token) && !token.equals(ex.getRequestHeaders().getFirst("X-Token"))) {
                send(ex, 401, "application/json", "{\"error\":\"token\"}");
                return;
            }
            String path = ex.getRequestURI().getPath();
            switch (path) {
                case "/", "/index.html" -> {
                    try (InputStream in = plugin.getResource("web/index.html")) {
                        send(ex, 200, "text/html; charset=utf-8", in == null ? "Dashboard fehlt" : new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
                case "/api/status" -> send(ex, 200, "application/json", statusJson);
                case "/api/stocks" -> {
                    StockMarket sm = features.get(StockMarket.class);
                    StringBuilder sb = new StringBuilder("{");
                    if (sm != null) for (Map.Entry<String, Long> e : sm.prices().entrySet()) {
                        if (sb.length() > 1) sb.append(',');
                        sb.append('"').append(e.getKey()).append("\":").append(e.getValue());
                    }
                    send(ex, 200, "application/json", sb.append('}').toString());
                }
                case "/api/clanwar" -> {
                    ClanWars cw = features.get(ClanWars.class);
                    StringBuilder sb = new StringBuilder("[");
                    if (cw != null) for (String[] r : cw.top()) {
                        if (sb.length() > 1) sb.append(',');
                        sb.append("{\"tag\":\"").append(esc(r[0])).append("\",\"name\":\"").append(esc(r[1])).append("\",\"points\":").append(r[2]).append('}');
                    }
                    send(ex, 200, "application/json", sb.append(']').toString());
                }
                case "/api/mayor" -> {
                    String m = features.store().global("mayor", "");
                    String name = "";
                    if (!m.isEmpty()) {
                        try { name = String.valueOf(plugin.getServer().getOfflinePlayer(UUID.fromString(m)).getName()); } catch (IllegalArgumentException ignored) { }
                    }
                    send(ex, 200, "application/json", "{\"mayor\":\"" + esc(name) + "\",\"perk\":\"" + esc(features.store().global("mayor:perk", "")) + "\"}");
                }
                case "/api/skills" -> {
                    String json = CrafterAPI.database().query("select d.uuid, sum(cast(d.v as signed)) s from we_data d where d.k like 'skill:%' group by d.uuid order by s desc limit 10", rs -> {
                        StringBuilder sb = new StringBuilder("[");
                        while (rs.next()) {
                            if (sb.length() > 1) sb.append(',');
                            String n = plugin.getServer().getOfflinePlayer(UUID.fromString(rs.getString(1))).getName();
                            sb.append("{\"name\":\"").append(esc(n)).append("\",\"xp\":").append(rs.getLong(2)).append('}');
                        }
                        return sb.append(']').toString();
                    }).join();
                    send(ex, 200, "application/json", json);
                }
                case "/api/rentals" -> {
                    Rentals rentals = features.get(Rentals.class);
                    send(ex, 200, "application/json", rentals == null ? "{\"regions\":[]}" : rentals.mapJson());
                }
                case "/api/arena" -> {
                    String top = CrafterAPI.database().query("select uuid, cast(v as signed) w from we_data where k = 'arena:wins' order by w desc limit 10", rs -> {
                        StringBuilder sb = new StringBuilder("[");
                        while (rs.next()) {
                            if (sb.length() > 1) sb.append(',');
                            String n = plugin.getServer().getOfflinePlayer(UUID.fromString(rs.getString(1))).getName();
                            sb.append("{\"name\":\"").append(esc(n)).append("\",\"wins\":").append(rs.getLong(2)).append('}');
                        }
                        return sb.append(']').toString();
                    }).join();
                    var st = features.store();
                    send(ex, 200, "application/json", "{\"top\":" + top + ",\"record\":" + st.globalLong("arena:record")
                            + ",\"recordBy\":\"" + esc(st.global("arena:record-by", "")) + "\",\"tournament\":\"" + esc(st.global("turnier:last", "")) + "\"}");
                }
                default -> send(ex, 404, "application/json", "{\"error\":\"not found\"}");
            }
        } catch (Exception e) {
            plugin.getLogger().fine("Web-API: " + e);
        }
    }

    private static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(code, b.length);
        ex.getResponseBody().write(b);
    }

    public void stop() {
        if (server != null) server.stop(0);
    }
}
