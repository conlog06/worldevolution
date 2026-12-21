package de.crafterteam.gameplay.content;

import de.crafterteam.core.api.CrafterAPI;
import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.gui.Menu;
import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerFishEvent;

import java.util.List;
import java.util.UUID;

/**
 * 📜 Story-Questreihe „Das Erbe des Himmels“ mit Archivar Eldrin (NPC-Aktion STORY oder /story).
 * 11 Kapitel führen vom ersten Block bis zum Sonnengott im Gold-Dungeon.
 */
public final class Story implements Feature, Listener {

    private record Chapter(String giver, String title, String npc, String goal, String key, long need, Material icon, long coins, long crystals, String crate) {}

    private static final List<Chapter> CHAPTERS = List.of(
            new Chapter("eldrin", "Ankunft", "Willkommen, Reisender! Bevor ich dir von den Himmelsinseln erzähle – zeig mir, dass du anpacken kannst.",
                    "Baue 100 Blöcke ab", "story:blocks", 100, Material.WOODEN_PICKAXE, 2_000, 2, null),
            new Chapter("eldrin", "Die Wildnis", "In der Farmwelt lauern Monster. Halte sie in Schach!",
                    "Besiege 25 Monster", "story:kills", 25, Material.IRON_SWORD, 4_000, 3, null),
            new Chapter("marla", "Stille Wasser", "Die alten Schriften erwähnen Fische, die vom Himmel gefallen sind …",
                    "Fange 10 Fische", "story:fish", 10, Material.FISHING_ROD, 5_000, 3, "common"),
            new Chapter("lyra", "Der Himmel ruft", "Ein Rahmen aus Glowstone, gefüllt mit Wasser – so öffnet sich das Tor zum Aether. Aber erst, wenn du ein Grundstück in der Stadt hast!",
                    "Betritt den Aether", "story:aether", 1, Material.GLOWSTONE, 8_000, 5, null),
            new Chapter("lyra", "Wolkenhirte", "Hast du die Wolkenschafe gesehen? Ihre Wolle trägt dich über den Abgrund.",
                    "Schere 3 Wolkenschafe", "story:sheep", 3, Material.SHEARS, 8_000, 5, null),
            new Chapter("lyra", "Kristalljäger", "Im Aether wächst Amethyst, durchzogen von Himmelskristall.",
                    "Baue 20 Amethyst im Aether ab", "story:amethyst", 20, Material.AMETHYST_SHARD, 12_000, 6, "epic"),
            new Chapter("thora", "Die Bronze-Prüfung", "Die Wächter der Tempel prüfen jeden, der nach Macht strebt. Beginne mit Bronze.",
                    "Besiege einen Bronze-Wächter", "dungeon_bronze", 1, Material.COPPER_BLOCK, 20_000, 8, "epic"),
            new Chapter("brokk", "Schmied des Himmels", "Mit Kristall und Sternenstaub schmiedest du Rüstung, die den Wind trägt.",
                    "Schmiede ein Aether-Teil (/schmiede)", "story:forged", 1, Material.ANVIL, 20_000, 8, null),
            new Chapter("thora", "Die Silber-Prüfung", "Der Silberritter wartet. Ein Silber-Schlüssel öffnet seine Halle.",
                    "Besiege einen Silber-Wächter", "dungeon_silber", 1, Material.IRON_BLOCK, 40_000, 12, "mythic"),
            new Chapter("ragnar", "Weltenbezwinger", "Bosse erscheinen in allen Welten. Zeig, dass keiner dir standhält.",
                    "Besiege 3 Welt-Bosse", "story:bosses", 3, Material.WITHER_SKELETON_SKULL, 50_000, 15, "mythic"),
            new Chapter("thora", "Das Erbe des Himmels", "Solaris, der Sonnengott … Wenn du ihn besiegst, gehört das Erbe dir.",
                    "Besiege den Sonnengott (Gold-Dungeon)", "dungeon_gold", 1, Material.GOLD_BLOCK, 150_000, 40, "mythic"));

    private static final List<Chapter> CITY = List.of(
            new Chapter("selma", "Ein eigener Stand", "Willkommen in Tempest! Wer hier etwas werden will, braucht einen Stand am Markt.",
                    "Miete einen Marktstand (/miete)", "story:rent_markt", 1, Material.BARREL, 20_000, 10, null),
            new Chapter("selma", "Erste Kundschaft", "Ein Stand ohne Kunden ist nur Holz. Stell eine Truhe mit [Shop]-Schild auf!",
                    "Verkaufe 10 Mal in deinem Spieler-Shop", "story:shop_sales", 10, Material.CHEST, 25_000, 10, "common"),
            new Chapter("selma", "Händlerblut", "Die Börse schläft nie. Kauf billig, verkauf teuer – du hast das Zeug dazu.",
                    "Handle 15 Mal an der Börse (/boerse)", "story:boerse", 15, Material.GOLD_INGOT, 25_000, 10, "epic"),
            new Chapter("jorin", "Erde unter den Nägeln", "Die Stadt muss essen! Draußen auf den Feldern ist noch Platz.",
                    "Miete einen Acker", "story:rent_acker", 1, Material.WHEAT, 25_000, 10, null),
            new Chapter("jorin", "Die erste Ernte", "Säen, warten, ernten – und nochmal. So wird man Bauer.",
                    "Farmen-Fähigkeit auf Level 10", "lvl:farmen", 10, Material.HAY_BLOCK, 30_000, 12, "epic"),
            new Chapter("kael", "Sand der Arena", "Das Kolosseum ruft. Zeig, was in dir steckt – gegen einen echten Gegner.",
                    "Gewinne ein Duell im Kolosseum", "arena:wins", 1, Material.IRON_SWORD, 30_000, 12, null),
            new Chapter("kael", "Wellenbrecher", "Allein oder mit Freunden: Überstehe die Monster-Wellen!",
                    "Erreiche Welle 10 im Kolosseum", "arena:bestwave", 10, Material.SHIELD, 50_000, 20, "mythic"),
            new Chapter("wren", "Ruf des Waldes", "Die Wälder um Tempest geben Holz für die ganze Stadt. Lern sie zu nutzen.",
                    "Holzfällen-Fähigkeit auf Level 10", "lvl:holz", 10, Material.IRON_AXE, 35_000, 15, "epic"),
            new Chapter("aldric", "Stimme des Volkes", "Tempest wählt jeden Monat. Jede Stimme zählt – auch deine.",
                    "Stimme bei der Bürgermeister-Wahl ab (/wahl)", "story:vote", 1, Material.BELL, 30_000, 15, null),
            new Chapter("aldric", "Gemeinsam stark", "Ein Clan ist mehr als ein Name. Sammelt zusammen Ruhm im Wettbewerb!",
                    "Sammle 500 Clan-Punkte", "story:clanpoints", 500, Material.RED_BANNER, 50_000, 20, "mythic"),
            new Chapter("aldric", "Das Herz von Tempest", "Du hast gehandelt, gesät, gekämpft und gewählt. Tempest gehört auch dir.",
                    "Fähigkeiten-Gesamtlevel 100", "lvl:total", 100, Material.NETHER_STAR, 200_000, 60, "mythic"));

    /** Zwei Questreihen: Abenteuer im Himmel & Leben in der Stadt */
    private record Line(String id, String title, String chapterKey, List<Chapter> chapters, Material icon) {}

    private static final Line SKY = new Line("himmel", "Das Erbe des Himmels", "story:chapter", CHAPTERS, Material.FEATHER);
    private static final Line TOWN = new Line("stadt", "Das Herz von Tempest", "story2:chapter", CITY, Material.BELL);
    private static final List<Line> LINES = List.of(SKY, TOWN);

    private static Line lineOf(String giver) {
        for (Line l : LINES) for (Chapter c : l.chapters()) if (c.giver().equals(giver)) return l;
        return SKY;
    }

    /** Story-NPCs: id → Anzeigename, Rolle, Standard-Skin (leer = Standard-Skin) */
    private record Giver(String id, String name, String role, String idle) {}

    private static final List<Giver> GIVERS = List.of(
            new Giver("eldrin", "<gold>Archivar Eldrin", "Hüter der alten Schriften", "Die Geschichte dieser Stadt ist älter als ihre Mauern …"),
            new Giver("marla", "<aqua>Fischerin Marla", "kennt jedes Gewässer", "Wer Geduld hat, fängt mehr als nur Fische."),
            new Giver("lyra", "<light_purple>Himmelsseherin Lyra", "liest die Wolken", "Über den Wolken schwebt ein Land aus Licht."),
            new Giver("thora", "<red>Wächterin Thora", "prüft die Tapferen", "Nur wer die Wächter besiegt, verdient das Erbe."),
            new Giver("brokk", "<#c08040>Schmied Brokk", "Meister der Himmelsschmiede", "Kristall, Sternenstaub, Feuer – mehr braucht es nicht."),
            new Giver("ragnar", "<dark_red>Jäger Ragnar", "jagt Bosse in allen Welten", "Die Bosse werden stärker. Gut so."),
            new Giver("selma", "<gold>Händlerin Selma", "kennt jeden Marktstand", "Gold glänzt, aber Kundschaft glänzt mehr."),
            new Giver("jorin", "<yellow>Bauer Jorin", "bewirtschaftet die Felder", "Ohne Bauern kein Brot, ohne Brot keine Stadt."),
            new Giver("kael", "<red>Gladiator Kael", "Champion des Kolosseums", "Der Sand der Arena vergisst keinen Kampf."),
            new Giver("wren", "<dark_green>Försterin Wren", "hütet die Wälder", "Nimm vom Wald nur, was du ihm zurückgibst."),
            new Giver("aldric", "<aqua>Ratsherr Aldric", "spricht für den Stadtrat", "Tempest wächst – mit jedem Bürger."));

    private final GameplayPlugin plugin;
    private final Features features;
    private final org.bukkit.NamespacedKey npcKey;
    private final java.util.Map<String, org.bukkit.entity.Entity> npcs = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, org.bukkit.entity.TextDisplay> holos = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<UUID, Long> talkCooldown = new java.util.concurrent.ConcurrentHashMap<>();

    public Story(GameplayPlugin plugin, Features features) {
        this.plugin = plugin;
        this.features = features;
        this.npcKey = new org.bukkit.NamespacedKey(plugin, "story_npc");
    }

    /** Für Sammelbuch/Erfolge: {erledigt Himmel, gesamt Himmel, erledigt Stadt, gesamt Stadt} */
    public int[] progress(UUID u) {
        return new int[]{Math.min(CHAPTERS.size(), chapter(u, SKY)), CHAPTERS.size(), Math.min(CITY.size(), chapter(u, TOWN)), CITY.size()};
    }

    private int chapter(UUID u) {
        return chapter(u, SKY);
    }

    private int chapter(UUID u, Line line) {
        return (int) features.store().getLong(u, line.chapterKey());
    }

    private long progress(UUID u, Chapter c) {
        String k = c.key();
        long v;
        if (k.startsWith("lvl:")) {
            Skills sk = features.get(Skills.class);
            if (sk == null) v = 0;
            else if (k.equals("lvl:total")) v = sk.totalLevel(u);
            else {
                Skills.Skill skill = Skills.Skill.valueOf(k.substring(4).toUpperCase(java.util.Locale.ROOT));
                v = sk.level(u, skill);
            }
        } else {
            v = features.store().getLong(u, k);
        }
        return Math.min(c.need(), v);
    }

    /** Für andere Systeme: Story-Zähler erhöhen (Mieten, Börse, Wahl …) */
    public void bump(Player p, String key, long amount) {
        if (!features.store().loaded(p.getUniqueId())) return;
        long v = features.store().add(p.getUniqueId(), key, amount);
        for (Line line : LINES) {
            int idx = chapter(p.getUniqueId(), line);
            if (idx >= line.chapters().size()) continue;
            Chapter c = line.chapters().get(idx);
            if (c.key().equals(key) && v >= c.need() && v - amount < c.need()) {
                Giver g = giver(c.giver());
                p.sendMessage(Text.prefixed("<gold>📜 „" + c.title() + "“ erfüllt! <gray>Sprich mit " + (g == null ? "" : g.name()) + " <gray>oder <primary>/story"));
                p.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"), Sound.Source.PLAYER, 0.8f, 1.4f));
            }
        }
    }

    /* ── Zähler ───────────────────────────────────── */

    private void count(Player p, String key) {
        if (!features.store().loaded(p.getUniqueId()) || chapter(p.getUniqueId()) >= CHAPTERS.size()) return;
        Chapter c = CHAPTERS.get(chapter(p.getUniqueId()));
        if (!c.key().equals(key)) return;
        long v = features.store().add(p.getUniqueId(), key, 1);
        if (v == c.need()) {
            p.sendMessage(Text.prefixed("<gold>📜 Kapitel „" + c.title() + "“ erfüllt! <gray>Hol deine Belohnung: <primary>/story"));
            p.playSound(Sound.sound(Key.key("minecraft", "entity.player.levelup"), Sound.Source.PLAYER, 0.8f, 1.4f));
        } else if (v < c.need() && (v % Math.max(1, c.need() / 4) == 0)) {
            p.sendActionBar(Text.mm("<gold>📜 " + c.goal() + " <white>" + v + "/" + c.need()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        count(e.getPlayer(), "story:blocks");
        if (e.getBlock().getType() == Material.AMETHYST_BLOCK && e.getBlock().getWorld().equals(plugin.aetherWorld())) {
            count(e.getPlayer(), "story:amethyst");
        }
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        Player k = e.getEntity().getKiller();
        if (k == null) return;
        if (plugin.boss().isBoss(e.getEntity())) count(k, "story:bosses");
        else if (e.getEntity() instanceof Monster) count(k, "story:kills");
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH) count(e.getPlayer(), "story:fish");
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        if (e.getPlayer().getWorld().equals(plugin.aetherWorld())) count(e.getPlayer(), "story:aether");
    }


    /* ── Echte NPCs (Mannequin = Spieler-Figur mit Skin) ── */

    private Giver giver(String id) {
        for (Giver g : GIVERS) if (g.id().equals(id)) return g;
        return null;
    }

    private Location npcLocation(String id) {
        String raw = features.store().global("storynpc:" + id, "");
        if (raw.isBlank()) {
            // Standard-Platz aus der config (story.positions.<id> = "x;y;z;yaw") in der Spawn-Stadt
            Hub hub = features.get(Hub.class);
            String def = java.util.Objects.requireNonNullElse(plugin.getConfig().getString("story.positions." + id), "");
            if (hub != null && hub.active() && def != null && !def.isBlank()) raw = hub.world().getName() + ";" + def;
        }
        if (raw.equals("off")) return null;
        String[] p = raw.split(";");
        if (p.length != 5) return null;
        World w = plugin.getServer().getWorld(p[0]);
        if (w == null) return null;
        try {
            return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), Float.parseFloat(p[4]), 0);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private io.papermc.paper.datacomponent.item.ResolvableProfile profile(String id) {
        String skin = plugin.getConfig().getString("story.skins." + id, "");
        if (skin != null && skin.startsWith("texture:")) {
            var prof = plugin.getServer().createProfile(UUID.nameUUIDFromBytes(skin.getBytes()), "npc");
            prof.setProperty(new com.destroystokyo.paper.profile.ProfileProperty("textures", skin.substring(8)));
            return io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile(prof);
        }
        return NpcSkins.resolve(skin, id);
    }

    private boolean useModel(String id) {
        String skin = plugin.getConfig().getString("story.skins." + id, "");
        return plugin.getConfig().getBoolean("npcs.models", true) && (skin == null || skin.isBlank() || skin.equals("-") || skin.equalsIgnoreCase("pack"));
    }

    /** 3D-Modell-NPCs anmelden (leben in ModelNpcs, kommen & gehen mit den Spielern) */
    private void registerModel(Giver g) {
        de.crafterteam.gameplay.npc.ModelNpcs.unregister("story:" + g.id());
        Location loc = npcLocation(g.id());
        if (loc == null || !useModel(g.id())) return;
        de.crafterteam.gameplay.npc.ModelNpcs.register("story:" + g.id(), loc, g.id(),
                g.name() + "\n<gray>" + g.role() + "\n<yellow>» Rechtsklick «",
                hit -> hit.getPersistentDataContainer().set(npcKey, org.bukkit.persistence.PersistentDataType.STRING, g.id()));
    }

    private void despawnNpc(String id) {
        de.crafterteam.gameplay.npc.ModelNpcs.unregister("story:" + id);
        var e = npcs.remove(id);
        if (e != null) e.remove();
        var h = holos.remove(id);
        if (h != null) h.remove();
    }

    private void spawnNpc(Giver g) {
        Location loc = npcLocation(g.id());
        if (loc == null) return;
        if (useModel(g.id())) {
            registerModel(g);
            return;
        }
        if (!loc.isChunkLoaded()) return;
        World w = loc.getWorld();
        var m = w.spawn(loc, org.bukkit.entity.Mannequin.class, e -> {
            e.setProfile(profile(g.id()));
            e.setImmovable(true);
            e.setInvulnerable(true);
            e.setGravity(false);
            e.setSilent(true);
            e.setPersistent(false);
            e.setDescription(net.kyori.adventure.text.Component.empty());
            e.setCustomNameVisible(false);
            e.getPersistentDataContainer().set(npcKey, org.bukkit.persistence.PersistentDataType.STRING, g.id());
        });
        npcs.put(g.id(), m);
        var t = w.spawn(loc.clone().add(0, 2.3, 0), org.bukkit.entity.TextDisplay.class, d -> {
            d.text(Text.mm(g.name() + "\n<gray>" + g.role() + "\n<yellow>» Rechtsklick «"));
            d.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            d.setBackgroundColor(org.bukkit.Color.fromARGB(110, 0, 0, 0));
            d.setShadowed(true);
            d.setPersistent(false);
        });
        holos.put(g.id(), t);
    }

    @Override
    public void enable() {
        // Fehlende NPCs (Chunk neu geladen, Neustart) nachspawnen
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Giver g : GIVERS) {
                if (useModel(g.id())) continue;
                var e = npcs.get(g.id());
                if (e == null || !e.isValid()) {
                    despawnNpc(g.id());
                    spawnNpc(g);
                }
            }
        }, 60L, 40L);
        // 3D-Modelle einmal anmelden, sobald die Welten & gespeicherten Plätze geladen sind
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> GIVERS.forEach(this::registerModel), 100L);
        // Zum nächsten Spieler schauen + „!“ über dem NPC, der für DICH gerade eine Aufgabe hat
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Giver g : GIVERS) {
                Location base = npcLocation(g.id());
                if (base == null || base.getWorld() == null) continue;
                var npc = npcs.get(g.id()); // nur bei Skin-NPCs (Mannequin)
                Player nearest = null;
                double best = 100;
                for (Player p : base.getWorld().getPlayers()) {
                    double d = p.getLocation().distanceSquared(base);
                    if (d < best) { best = d; nearest = p; }
                    if (d < 48 * 48 && features.store().loaded(p.getUniqueId())) {
                        Line ln = lineOf(g.id());
                        int idx = chapter(p.getUniqueId(), ln);
                        if (idx < ln.chapters().size() && ln.chapters().get(idx).giver().equals(g.id())) {
                            boolean done = progress(p.getUniqueId(), ln.chapters().get(idx)) >= ln.chapters().get(idx).need();
                            p.spawnParticle(done ? org.bukkit.Particle.HAPPY_VILLAGER : org.bukkit.Particle.END_ROD,
                                    base.clone().add(0, 2.05, 0), 2, 0.15, 0.1, 0.15, 0);
                        }
                    }
                }
                if (npc == null || !npc.isValid()) continue;
                Location look = base.clone();
                if (nearest != null) {
                    org.bukkit.util.Vector dir = nearest.getEyeLocation().toVector().subtract(base.clone().add(0, 1.6, 0).toVector());
                    look.setDirection(dir);
                }
                npc.setRotation(look.getYaw(), look.getPitch());
            }
        }, 20L, 5L);
    }

    @EventHandler
    public void onNpcClick(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        String id = e.getRightClicked().getPersistentDataContainer().get(npcKey, org.bukkit.persistence.PersistentDataType.STRING);
        if (id == null) return;
        e.setCancelled(true);
        talk(e.getPlayer(), id);
    }

    @EventHandler
    public void onNpcHit(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        String id = e.getEntity().getPersistentDataContainer().get(npcKey, org.bukkit.persistence.PersistentDataType.STRING);
        if (id == null) return;
        e.setCancelled(true);
        if (e.getDamager() instanceof Player p) talk(p, id);
    }

    private void say(Player p, Giver g, String line) {
        p.sendMessage(Text.mm("<dark_gray>[</dark_gray>" + g.name() + "<dark_gray>]</dark_gray> <white>" + line));
    }

    private void talk(Player p, String id) {
        long now = System.currentTimeMillis();
        if (now - talkCooldown.getOrDefault(p.getUniqueId(), 0L) < 800) return;
        talkCooldown.put(p.getUniqueId(), now);
        Giver g = giver(id);
        if (g == null || !features.store().loaded(p.getUniqueId())) return;
        UUID u = p.getUniqueId();
        Line line = lineOf(id);
        int idx = chapter(u, line);
        p.playSound(Sound.sound(Key.key("minecraft", "entity.villager.ambient"), Sound.Source.NEUTRAL, 0.6f, 1.2f));
        if (idx >= line.chapters().size()) {
            say(p, g, "Du hast „" + line.title() + "“ vollendet. Die ganze Stadt spricht von dir!");
            return;
        }
        Chapter c = line.chapters().get(idx);
        if (!c.giver().equals(id)) {
            Giver right = giver(c.giver());
            say(p, g, g.idle());
            p.sendMessage(Text.mm("<gray>  ↳ Für Kapitel " + (idx + 1) + " sprich mit " + (right == null ? "?" : right.name()) + "<gray>."));
            return;
        }
        long prog = progress(u, c);
        if (prog >= c.need()) {
            say(p, g, "Großartig! Du hast es geschafft: <gold>" + c.goal() + "</gold>. Hier, nimm das.");
            claim(p, line);
            return;
        }
        p.showTitle(net.kyori.adventure.title.Title.title(Text.mm("<gold>Kapitel " + (idx + 1) + ": " + c.title()), Text.mm(g.name())));
        say(p, g, c.npc());
        p.sendMessage(Text.mm("<gray>  ↳ Aufgabe: <white>" + c.goal() + " <dark_gray>(" + prog + "/" + c.need() + ")"));
    }

    public void disable() {
        for (Giver g : GIVERS) despawnNpc(g.id());
    }

    /* ── Menü ─────────────────────────────────────── */

    private void claim(Player p, Line line) {
        UUID u = p.getUniqueId();
        int idx = chapter(u, line);
        List<Chapter> CHAPTERS = line.chapters();
        if (idx >= CHAPTERS.size()) return;
        Chapter c = CHAPTERS.get(idx);
        if (progress(u, c) < c.need()) return;
        features.store().set(u, line.chapterKey(), String.valueOf(idx + 1));
        CrafterAPI.economy().ifPresent(e -> e.deposit(u, c.coins()));
        plugin.boosters().addCrystals(u, c.crystals());
        if (c.crate() != null) {
            var crate = plugin.crates().byId(c.crate());
            if (crate != null) plugin.crates().giveKey(p, crate, 1);
        }
        p.showTitle(net.kyori.adventure.title.Title.title(Text.mm("<gold><bold>Kapitel " + (idx + 1) + " abgeschlossen"),
                Text.mm("<white>" + c.title())));
        p.playSound(Sound.sound(Key.key("minecraft", "ui.toast.challenge_complete"), Sound.Source.PLAYER, 1f, 1f));
        if (idx + 1 == CHAPTERS.size()) {
            plugin.getServer().broadcast(Text.prefixed("<gold>☀ <white>" + p.getName() + " <gray>hat <gold>„" + line.title() + "“ <gray>vollendet!"));
        } else {
            Chapter next = CHAPTERS.get(idx + 1);
            Giver ng = giver(next.giver());
            p.sendMessage(Text.mm("<gray>Nächstes Kapitel bei " + (ng == null ? "?" : ng.name()) + "<gray>: <white>" + next.goal()));
            // Zähler, die nur im laufenden Kapitel zählen, sauber starten
            if (java.util.Set.of("story:blocks", "story:kills", "story:fish", "story:aether", "story:amethyst", "story:bosses").contains(next.key())) {
                features.store().set(u, next.key(), "0");
            }
        }
    }

    private final class StoryMenu extends Menu {
        private final Line line;

        StoryMenu(Player viewer, Line line) {
            super(viewer, "<gold><bold>📜 " + line.title() + "</bold></gold>", 6);
            this.line = line;
        }

        @Override
        protected String background() {
            return "story";
        }

        @Override
        protected void build() {
            border();
            UUID u = viewer.getUniqueId();
            int current = chapter(u, line);
            List<Chapter> list = line.chapters();
            item(13, ItemBuilder.of(line.icon()).name("<gold><bold>" + line.title())
                    .lore("<gray>Kapitel <dark_gray>» <white>" + Math.min(current, list.size()) + "/" + list.size(),
                          current >= list.size() ? "<success>✔ Vollendet!" : "<gray>Sprich mit den Leuten in der Stadt.").build());
            int[] slots = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
            for (int i = 0; i < list.size() && i < slots.length; i++) {
                Chapter c = list.get(i);
                Giver g = giver(c.giver());
                if (i < current) {
                    item(slots[i], ItemBuilder.of(Material.LIME_STAINED_GLASS_PANE).amount(i + 1)
                            .name("<success>✔ Kapitel " + (i + 1) + ": " + c.title()).lore("<gray>" + c.goal()).build());
                } else if (i == current) {
                    long prog = progress(u, c);
                    boolean done = prog >= c.need();
                    button(slots[i], ItemBuilder.of(c.icon()).amount(i + 1)
                            .name("<gold><bold>Kapitel " + (i + 1) + ": " + c.title())
                            .lore("<dark_gray>" + (g == null ? "" : g.name()) + "<dark_gray>:", "<white><i>" + c.npc(), "",
                                  "<gray>Ziel <dark_gray>» <white>" + c.goal(), "<gray>Fortschritt <dark_gray>» <white>" + prog + "/" + c.need(), "",
                                  "<gray>Belohnung <dark_gray>» <gold>" + String.format("%,d", c.coins()) + " Coins<gray>, <light_purple>" + c.crystals() + " Kristalle"
                                          + (c.crate() != null ? "<gray>, <white>" + c.crate() + "-Key" : ""),
                                  done ? "<success>▶ Klicke, um abzuschließen!" : "<gray>Noch nicht erfüllt").glow(done).build(), e -> {
                        claim(viewer, line);
                        open();
                    });
                } else {
                    item(slots[i], ItemBuilder.of(Material.GRAY_STAINED_GLASS_PANE).amount(i + 1)
                            .name("<dark_gray>🔒 Kapitel " + (i + 1)).lore("<gray>???").build());
                }
            }
            for (int i = 0; i < LINES.size(); i++) {
                Line l = LINES.get(i);
                int done = Math.min(chapter(u, l), l.chapters().size());
                button(i == 0 ? 47 : 51, ItemBuilder.of(l.icon()).name((l == line ? "<gold><bold>▶ " : "<white>") + l.title())
                        .lore("<gray>" + done + "/" + l.chapters().size() + " Kapitel", l == line ? "<dark_gray>(angezeigt)" : "<primary>▶ Anzeigen")
                        .glow(l == line).build(), e -> new StoryMenu(viewer, l).open());
            }
            closeButton(49);
            fill();
        }
    }

    @Override
    public void commands(Commands r) {
        Cmd.player(r, "story", List.of("geschichte", "eldrin"), "Story-Questreihe „Das Erbe des Himmels“", (p, a) -> new StoryMenu(p, a.length > 0 && a[0].toLowerCase().startsWith("stadt") ? TOWN : SKY).open());
        Cmd.register(r, "storynpc", List.of(), "Story-NPCs setzen: /storynpc <id|remove id|list>", "crafterteam.admin.npc", (s, a) -> {
            if (a.length == 0 || a[0].equalsIgnoreCase("list")) {
                StringBuilder sb = new StringBuilder("<gold><bold>Story-NPCs</bold></gold>");
                for (Giver g : GIVERS) {
                    sb.append("\n<yellow>").append(g.id()).append(" <dark_gray>» ").append(g.name())
                            .append(npcLocation(g.id()) == null ? " <error>(nicht gesetzt)" : " <success>✔");
                }
                sb.append("\n<gray>Setzen: <white>/storynpc <id> <gray>(an deiner Position) · Skin: config story.skins.<id>");
                s.sendMessage(Text.mm(sb.toString()));
                return;
            }
            if (a[0].equalsIgnoreCase("remove") && a.length > 1) {
                features.store().setGlobal("storynpc:" + a[1].toLowerCase(), "off");
                despawnNpc(a[1].toLowerCase());
                s.sendMessage(Text.prefixed("<success>NPC entfernt."));
                return;
            }
            Giver g = giver(a[0].toLowerCase());
            if (g == null || !(s instanceof Player p)) {
                s.sendMessage(Text.prefixed("<error>Unbekannte ID. <gray>/storynpc list"));
                return;
            }
            Location l = p.getLocation();
            features.store().setGlobal("storynpc:" + g.id(), l.getWorld().getName() + ";" + String.format(java.util.Locale.ROOT,
                    "%.2f;%.2f;%.2f;%.1f", l.getX(), l.getY(), l.getZ(), l.getYaw()));
            despawnNpc(g.id());
            spawnNpc(g);
            s.sendMessage(Text.prefixed("<success>" + g.name() + " <success>steht jetzt hier."));
        });
    }

    @Override
    public void onLoaded(Player player) {
        if (chapter(player.getUniqueId()) == 0 && features.store().getLong(player.getUniqueId(), "story:blocks") == 0) {
            player.sendMessage(Text.mm("<dark_gray>[<gold>Archivar Eldrin<dark_gray>] <white>Psst … ich habe eine Geschichte für dich. Such mich am Spawn! <gray>(/story)"));
        }
    }
}
