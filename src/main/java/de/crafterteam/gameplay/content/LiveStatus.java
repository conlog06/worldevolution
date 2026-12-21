package de.crafterteam.gameplay.content;

import de.crafterteam.gameplay.GameplayPlugin;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** 📡 Discord-Live-Status: alle 2 Minuten wird eine feste Discord-Nachricht aktualisiert (Spieler, TPS, laufende Events). */
public final class LiveStatus implements Feature {

    private final GameplayPlugin plugin;
    private final Features features;

    public LiveStatus(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::update, 20L * 60, 20L * plugin.getConfig().getLong("discord.status-seconds", 120));
    }

    private void update() {
        Discord d = features.get(Discord.class);
        if (d == null) return;
        var online = plugin.getServer().getOnlinePlayers();
        List<String> names = new ArrayList<>();
        for (Player p : online) if (names.size() < 25) names.add(p.getName());
        double tps = plugin.getServer().getTPS()[0];
        StringBuilder sb = new StringBuilder();
        sb.append("🟢 **").append(online.size()).append(" / ").append(plugin.getServer().getMaxPlayers()).append("** Spieler online · TPS ")
                .append(String.format(java.util.Locale.ROOT, "%.1f", Math.min(20, tps))).append('\n');
        if (!names.isEmpty()) sb.append("`").append(String.join("`, `", names)).append("`").append(online.size() > names.size() ? " …" : "").append('\n');
        List<String> ev = new ArrayList<>();
        CityEvents ce = features.get(CityEvents.class);
        if (ce != null) {
            if (ce.active(CityEvents.Kind.MARKTTAG)) ev.add("🏪 Markttag");
            if (ce.active(CityEvents.Kind.ERNTEFEST)) ev.add("🌾 Erntefest");
        }
        CityTreasury ct = features.get(CityTreasury.class);
        if (ct != null) {
            if (ct.boostActive("xp")) ev.add("📈 Bonus-XP");
            if (ct.boostActive("orders")) ev.add("📜 Aufträge +25 %");
            if (ct.boostActive("shop")) ev.add("🏪 Markt-Bonus");
        }
        String merchant = features.store().global("merchant:where", "");
        if (!merchant.isBlank()) ev.add("🧳 Händler: " + merchant);
        if (!ev.isEmpty()) sb.append("\n**Gerade:** ").append(String.join(" · ", ev)).append('\n');
        EventPlan plan = features.get(EventPlan.class);
        if (plan != null && !plan.upcoming().isEmpty()) {
            var next = plan.upcoming().getFirst();
            sb.append("**Nächstes Event:** ").append(next.title()).append(" – <t:").append(next.at() / 1000).append(":R>\n");
        }
        Elections el = features.get(Elections.class);
        if (el != null && el.mayor() != null) sb.append("🏛 Bürgermeister: ").append(plugin.getServer().getOfflinePlayer(el.mayor()).getName()).append('\n');
        String title = plugin.getConfig().getString("discord.status-title");
        d.status(features, title == null ? "CrafterTeam – WorldEvolution" : title, sb.toString(), online.isEmpty() ? 0x95A5A6 : 0x2ECC71);
    }
}
