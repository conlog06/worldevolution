package de.crafterteam.ranks;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 💎 Rangshop: Spieler-Ränge + Premium-Battlepass für Coins kaufen. */
public final class RankShopMenu extends Menu {

    /** Lesbare Namen für die Premium-Features. */
    private static final Map<String, String> PERK_LABELS = new LinkedHashMap<>();
    static {
        PERK_LABELS.put("crafterteam.premium.islandfly", "✈ Insel-Fly (/islandfly)");
        PERK_LABELS.put("crafterteam.premium.enderchest", "📦 Mobile Enderchest (/ec)");
        PERK_LABELS.put("crafterteam.premium.workbench", "🔨 Mobile Werkbank (/wb)");
        PERK_LABELS.put("crafterteam.premium.kit", "🎁 Tägliches Premium-Kit (/kit)");
        PERK_LABELS.put("crafterteam.premium.extrajob", "💼 +1 aktiver Job");
        PERK_LABELS.put("crafterteam.premium.ah", "🏛 Doppelte Auktions-Slots");
        PERK_LABELS.put("crafterteam.premium.daily2x", "🗓 2x Daily-Rewards");
        PERK_LABELS.put("crafterteam.premium.discount", "🛒 10% Shop-Rabatt");
        PERK_LABELS.put("crafterteam.premium.hat", "🎩 /hat");
        PERK_LABELS.put("crafterteam.profiles.3", "👤 3 Profil-Slots");
        PERK_LABELS.put("crafterteam.profiles.4", "👤 4 Profil-Slots");
        PERK_LABELS.put("crafterteam.profiles.5", "👤 5 Profil-Slots");
        PERK_LABELS.put("crafterteam.premium.sellboost", "💰 +10% Verkaufserlös");
        PERK_LABELS.put("crafterteam.premium.jobxp", "📈 +25% Job-XP");
        PERK_LABELS.put("crafterteam.premium.bpboost", "🎫 +25% Battlepass-XP");
        PERK_LABELS.put("crafterteam.premium.back", "☠ /back zum Todespunkt");
        PERK_LABELS.put("crafterteam.premium.selfheal", "✚ /heilen (Self-Heal)");
        PERK_LABELS.put("crafterteam.premium.nofee", "🏛 0% Auktions-Gebühr");
        PERK_LABELS.put("crafterteam.premium.chatcolor", "🎨 Farbiger Chat");
        PERK_LABELS.put("crafterteam.premium.rename", "✏ /rename mit Farben");
        PERK_LABELS.put("crafterteam.premium.homes", "🏠 6 statt 3 Homes");
        PERK_LABELS.put("crafterteam.premium.xpbottle", "🧪 /xpbottle (Level → Flaschen)");
        PERK_LABELS.put("crafterteam.premium.ptime", "🌗 /ptime (persönliche Zeit)");
        PERK_LABELS.put("crafterteam.premium.cityfly", "🏙 /cityfly (Fliegen im Plot)");
    }

    private static final int[] SLOTS = {11, 12, 14, 15};
    private static final Material[] ICONS = {Material.GOLD_INGOT, Material.GOLD_BLOCK,
            Material.DIAMOND, Material.NETHERITE_INGOT};

    private final RankPlugin plugin;

    public RankShopMenu(RankPlugin plugin, Player viewer) {
        super(viewer, "<accent><bold>ʀᴀɴɢꜱʜᴏᴘ</bold></accent> <dark_gray>┃ <gray>Upgrades", 5);
        this.plugin = plugin;
    }

    @Override
    protected void build() {
        border();
        var eco = CrafterAPI.economy().orElse(null);
        var currentRank = plugin.ranks().rankOf(viewer.getUniqueId());

        item(4, ItemBuilder.of(Material.EMERALD_BLOCK)
                .name("<accent><bold>💎 Rangshop</bold></accent>")
                .lore("<primary>✦ <gray>Dein Rang <dark_gray>» " + currentRank.display(),
                      "<primary>✦ <gray>Bargeld <dark_gray>» <white>"
                              + (eco == null ? "–" : eco.format(eco.cachedBalance(viewer.getUniqueId()))))
                .glow(true).build());

        ConfigurationSection shop = plugin.getConfig().getConfigurationSection("shop");
        if (shop != null && eco != null) {
            List<String> ids = new ArrayList<>(shop.getKeys(false));
            for (int i = 0; i < ids.size() && i < SLOTS.length; i++) {
                String rankId = ids.get(i);
                long price = shop.getLong(rankId);
                var rankOpt = plugin.ranks().byId(rankId);
                if (rankOpt.isEmpty()) continue;
                var rank = rankOpt.get();
                boolean owned = currentRank.weight() >= rank.weight();

                List<String> lore = new ArrayList<>();
                lore.add("<primary>✦ <gray>Preis <dark_gray>» <white>" + eco.format(price));
                lore.add("");
                lore.add("<gray>Alle Vorteile:");
                for (String permission : rank.permissions()) {
                    String label = PERK_LABELS.get(permission);
                    if (label != null) lore.add(" <success>✔ <white>" + label);
                }
                lore.add("");
                lore.add(owned ? "<dark_gray>Bereits (mind.) dieser Rang."
                               : "<success>▶ Klicke zum Kaufen");
                button(SLOTS[i], ItemBuilder.of(owned ? Material.GRAY_DYE : ICONS[Math.min(i, ICONS.length - 1)])
                                .name(rank.display() + (owned ? " <success>✔" : ""))
                                .lore(lore)
                                .glow(!owned).build(),
                        e -> {
                            if (owned) return;
                            if (!eco.withdraw(viewer.getUniqueId(), price)) {
                                viewer.sendMessage(Text.prefixed("<error>Nicht genug Coins."));
                                return;
                            }
                            plugin.ranks().assign(viewer, rank);
                            viewer.sendMessage(Text.prefixed("<success>Rang gekauft: " + rank.display()));
                            plugin.getServer().broadcast(Text.prefixed("<gold>💎 <primary>"
                                    + viewer.getName() + "</primary> <gray>ist jetzt " + rank.display() + "<gray>!"));
                            refresh();
                        });
            }
        }

        // 🎫 Premium-Battlepass (läuft über CrafterGameplay: /bp buy)
        button(22, ItemBuilder.of(Material.NAME_TAG)
                        .name("<gold><bold>🎫 Premium-Battlepass</bold></gold>")
                        .lore("<gray>Doppelte Belohnungen + exklusive Keys",
                              "<gray>auf allen 50 Battlepass-Leveln.", "",
                              "<success>▶ Klicke zum Kaufen").glow(true).build(),
                e -> {
                    viewer.closeInventory();
                    viewer.performCommand("bp buy");
                });

        closeButton(40);
        fill();
    }
}
