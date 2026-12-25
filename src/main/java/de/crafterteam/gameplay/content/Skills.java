package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 📈 Fähigkeiten (getrennt von den Jobs): Bergbau, Farmen, Holzfällen, Kampf, Fischen – Level 1–50.
 * Jedes Level gibt Coins; Perks wachsen mit: doppelte Drops, mehr Schaden, Bonus-Fang.
 */
public final class Skills implements Feature, Listener {

    public enum Skill {
        BERGBAU("Bergbau", "⛏", Material.DIAMOND_PICKAXE, "<aqua>", "Chance auf doppelte Erze"),
        FARMEN("Farmen", "🌾", Material.GOLDEN_HOE, "<green>", "Chance auf doppelte Ernte"),
        HOLZ("Holzfällen", "🪓", Material.IRON_AXE, "<#c08040>", "Chance auf doppeltes Holz"),
        KAMPF("Kampf", "⚔", Material.NETHERITE_SWORD, "<red>", "Mehr Schaden gegen Monster"),
        FISCHEN("Fischen", "🎣", Material.FISHING_ROD, "<blue>", "Chance auf Bonus-Fang");

        public final String label, icon, color, perk;
        public final Material material;

        Skill(String label, String icon, Material material, String color, String perk) {
            this.label = label; this.icon = icon; this.material = material; this.color = color; this.perk = perk;
        }

        String key() { return "skill:" + name().toLowerCase(); }
    }

    public static final int MAX_LEVEL = 50;
    private static final Set<Material> ORES = Set.of(Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE, Material.IRON_ORE,
            Material.DEEPSLATE_IRON_ORE, Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE, Material.GOLD_ORE,
            Material.DEEPSLATE_GOLD_ORE, Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE, Material.LAPIS_ORE,
            Material.DEEPSLATE_LAPIS_ORE, Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE, Material.EMERALD_ORE,
            Material.DEEPSLATE_EMERALD_ORE, Material.NETHER_QUARTZ_ORE, Material.NETHER_GOLD_ORE, Material.ANCIENT_DEBRIS,
            Material.AMETHYST_BLOCK);

    private final GameplayPlugin plugin;
    private final Features features;
    private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();
    private final Map<UUID, Long> barHide = new ConcurrentHashMap<>();
    private final Map<Block, Skill> doubleDrop = new ConcurrentHashMap<>();

    public Skills(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
    }

    /* ── Level-Rechnung ───────────────────────────── */

    public static long xpFor(int level) {
        return (long) (100 * Math.pow(level, 1.6));
    }

    public long xp(UUID uuid, Skill s) {
        return features.store().getLong(uuid, s.key());
    }

    public int level(UUID uuid, Skill s) {
        long xp = xp(uuid, s);
        int lvl = 1;
        while (lvl < MAX_LEVEL && xp >= xpFor(lvl)) lvl++;
        return lvl;
    }

    public int totalLevel(UUID uuid) {
        int sum = 0;
        for (Skill s : Skill.values()) sum += level(uuid, s);
        return sum;
    }

    public void addXp(Player p, Skill s, long amount) {
        if (!features.store().loaded(p.getUniqueId()) || Afk.is(p) || p.getGameMode() == org.bukkit.GameMode.CREATIVE) return;
        int before = level(p.getUniqueId(), s);
        double mult = plugin.getConfig().getDouble("skills.xp-multiplier", 1.0);
        CityTreasury ct = features.get(CityTreasury.class);
        if (ct != null && ct.boostActive("xp")) mult *= 1.5;
        Elections el = features.get(Elections.class);
        if (el != null && ((s == Skill.FARMEN && el.perkActive("erntefest")) || (s == Skill.BERGBAU && el.perkActive("bergbaufest"))
                || (s == Skill.KAMPF && el.perkActive("kampfgeist")))) mult *= 2;
        features.store().add(p.getUniqueId(), s.key(), Math.max(1, Math.round(amount * mult * Talismans.skillFactor(p))));
        int after = level(p.getUniqueId(), s);
        showBar(p, s, after);
        if (after > before) levelUp(p, s, after);
    }

    private void levelUp(Player p, Skill s, int level) {
        long coins = 500L * level;
        CrafterAPI.economy().ifPresent(e -> e.deposit(p.getUniqueId(), coins));
        if (level % 10 == 0) plugin.boosters().addCrystals(p.getUniqueId(), level / 2);
        p.showTitle(net.kyori.adventure.title.Title.title(Text.mm(s.color + "<bold>" + s.icon + " " + s.label + " " + level),
                Text.mm("<gray>Level aufgestiegen! <white>+" + coins + " Coins")));
        p.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"), Sound.Source.PLAYER, 1f, 1.1f));
        ClanWars cw = features.get(ClanWars.class);
        if (cw != null) cw.addPoints(p, 5L * level, "Skill-Level");
    }

    private void showBar(Player p, Skill s, int level) {
        long xp = xp(p.getUniqueId(), s);
        long from = level <= 1 ? 0 : xpFor(level - 1), to = xpFor(level);
        float progress = level >= MAX_LEVEL ? 1f : Math.max(0f, Math.min(1f, (xp - from) / (float) Math.max(1, to - from)));
        BossBar bar = bars.computeIfAbsent(p.getUniqueId(), u -> BossBar.bossBar(Text.mm(""), 0f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS));
        bar.name(Text.mm(s.color + s.icon + " " + s.label + " <white>" + level + " <dark_gray>• <gray>"
                + (level >= MAX_LEVEL ? "MAX" : (xp - from) + "/" + (to - from) + " XP")));
        bar.progress(progress);
        p.showBossBar(bar);
        barHide.put(p.getUniqueId(), System.currentTimeMillis() + 3000);
    }

    /** Perk-Chance: 1 % pro Level (max 50 %). */
    private boolean perk(Player p, Skill s) {
        return ThreadLocalRandom.current().nextInt(100) < level(p.getUniqueId(), s);
    }

    @Override
    public void enable() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            barHide.entrySet().removeIf(e -> {
                if (e.getValue() > now) return false;
                Player p = plugin.getServer().getPlayer(e.getKey());
                BossBar bar = bars.get(e.getKey());
                if (p != null && bar != null) p.hideBossBar(bar);
                return true;
            });
        }, 20L, 20L);
    }

    /* ── XP-Quellen ───────────────────────────────── */

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        Block b = event.getBlock();
        Material m = b.getType();
        if (ORES.contains(m)) {
            int xp = switch (m) {
                case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE, EMERALD_ORE, DEEPSLATE_EMERALD_ORE, ANCIENT_DEBRIS -> 40;
                case GOLD_ORE, DEEPSLATE_GOLD_ORE, LAPIS_ORE, DEEPSLATE_LAPIS_ORE, AMETHYST_BLOCK -> 15;
                default -> 6;
            };
            addXp(p, Skill.BERGBAU, xp);
            if (perk(p, Skill.BERGBAU)) doubleDrop.put(b, Skill.BERGBAU);
        } else if (Tag.LOGS.isTagged(m)) {
            addXp(p, Skill.HOLZ, 4);
            if (perk(p, Skill.HOLZ)) doubleDrop.put(b, Skill.HOLZ);
        } else if (b.getBlockData() instanceof Ageable age && age.getAge() == age.getMaximumAge()) {
            addXp(p, Skill.FARMEN, 3);
            if (perk(p, Skill.FARMEN)) doubleDrop.put(b, Skill.FARMEN);
        } else if (m == Material.MELON || m == Material.PUMPKIN || m == Material.SUGAR_CANE) {
            addXp(p, Skill.FARMEN, 2);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        Skill s = doubleDrop.remove(event.getBlock());
        if (s == null) return;
        for (Item item : event.getItems()) {
            ItemStack stack = item.getItemStack();
            stack.setAmount(Math.min(stack.getMaxStackSize(), stack.getAmount() * 2));
            item.setItemStack(stack);
        }
        event.getPlayer().sendActionBar(Text.mm(s.color + s.icon + " Doppelte Drops!"));
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player p && event.getEntity() instanceof Monster) {
            event.setDamage(event.getDamage() * (1 + level(p.getUniqueId(), Skill.KAMPF) * 0.01));
        }
    }

    @EventHandler
    public void onKill(EntityDeathEvent event) {
        LivingEntity e = event.getEntity();
        Player killer = e.getKiller();
        if (killer == null || !(e instanceof Monster || plugin.boss().isBoss(e))) return;
        boolean boss = plugin.boss().isBoss(e);
        addXp(killer, Skill.KAMPF, boss ? 400 : 8);
        if (boss) {
            ClanWars cw = features.get(ClanWars.class);
            if (cw != null) cw.addPoints(killer, 100, "Boss besiegt");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(event.getCaught() instanceof Item item)) return;
        Player p = event.getPlayer();
        addXp(p, Skill.FISCHEN, 12);
        if (perk(p, Skill.FISCHEN)) {
            ItemStack extra = item.getItemStack().clone();
            p.getInventory().addItem(extra).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
            p.sendActionBar(Text.mm("<blue>🎣 Bonus-Fang!"));
        }
    }

    /* ── Menü ─────────────────────────────────────── */

    private final class SkillMenu extends Menu {
        SkillMenu(Player viewer) {
            super(viewer, "<green><bold>📈 Fähigkeiten</bold></green>", 3);
        }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            int[] slots = {11, 12, 13, 14, 15};
            Skill[] all = Skill.values();
            for (int i = 0; i < all.length; i++) {
                Skill s = all[i];
                int lvl = level(u, s);
                long xp = xp(u, s), from = lvl <= 1 ? 0 : xpFor(lvl - 1), to = xpFor(lvl);
                int filled = lvl >= MAX_LEVEL ? 20 : (int) (20 * (xp - from) / (double) Math.max(1, to - from));
                String bar = "<green>" + "|".repeat(Math.max(0, filled)) + "<dark_gray>" + "|".repeat(Math.max(0, 20 - filled));
                item(slots[i], ItemBuilder.of(s.material).amount(Math.max(1, lvl))
                        .name(s.color + "<bold>" + s.icon + " " + s.label + "</bold> <white>Lv. " + lvl)
                        .lore(bar, "<gray>" + (lvl >= MAX_LEVEL ? "Maximal-Level!" : (xp - from) + " / " + (to - from) + " XP"), "",
                              "<gray>Perk <dark_gray>» <white>" + s.perk + " <gray>(" + lvl + "%)",
                              "<gray>Pro Level <dark_gray>» <gold>" + 500 * (lvl + 1) + " Coins").build());
            }
            item(4, ItemBuilder.of(Material.EXPERIENCE_BOTTLE).name("<gold>Gesamt-Level <white>" + totalLevel(u))
                    .lore("<gray>Rangliste: <white>/skills top").build());
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "skills", List.of("faehigkeiten", "skill"), "Deine Fähigkeiten", (p, a) -> {
            if (a.length > 0 && a[0].equalsIgnoreCase("top")) {
                top(p);
                return;
            }
            new SkillMenu(p).open();
        });
    }

    private void top(Player p) {
        String sql = "select uuid, sum(cast(v as signed)) s from we_data where k like 'skill:%' group by uuid order by s desc limit 10";
        CrafterAPI.database().query(sql, rs -> {
            StringBuilder sb = new StringBuilder("<green><bold>📈 Top-Fähigkeiten (XP)</bold></green>");
            int i = 1;
            while (rs.next()) {
                var off = plugin.getServer().getOfflinePlayer(UUID.fromString(rs.getString(1)));
                sb.append("\n<gray>").append(i++).append(". <white>").append(off.getName() == null ? "?" : off.getName())
                        .append(" <dark_gray>» <green>").append(rs.getLong(2)).append(" XP");
            }
            return sb.toString();
        }).thenAccept(msg -> plugin.getServer().getScheduler().runTask(plugin, () -> p.sendMessage(Text.mm(msg))));
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        BossBar bar = bars.remove(event.getPlayer().getUniqueId());
        if (bar != null) event.getPlayer().hideBossBar(bar);
        barHide.remove(event.getPlayer().getUniqueId());
    }
}
