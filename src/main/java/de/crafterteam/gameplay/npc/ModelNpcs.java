package de.crafterteam.gameplay.npc;

import de.crafterteam.core.gui.ItemBuilder;
import de.crafterteam.core.text.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 🧍 3D-NPCs aus dem Ressourcenpaket: eigene Modelle aus 4 beweglichen Teilen (Körper, Kopf, 2 Arme).
 * Sie drehen sich zum nächsten Spieler, schauen ihn an und begrüßen jeden, der näher kommt,
 * mit einer Geste (Winken, Jubeln, Salutieren, Hämmern, Nicken). Klicks gehen über eine Interaction-Entity.
 * Die Figuren existieren nur, solange Spieler in der Nähe sind (kein Dauer-Aufwand).
 */
public final class ModelNpcs {

    /** Reihenfolge = tools/pack/npcmodels.py (custom_model_data 4000 + index*10 + Teil) */
    public static final List<String> MODELS = List.of("eldrin", "marla", "lyra", "thora", "brokk", "ragnar", "selma", "jorin", "kael", "wren",
            "aldric", "npc_skyblock", "npc_citybuild", "npc_start", "npc_stadt", "npc_miete", "npc_arena", "npc_clan", "npc_menu", "npc_shop",
            "npc_ah", "npc_bank", "npc_boerse", "npc_schmiede", "npc_pets", "npc_eventshop", "npc_wahl", "npc_default");

    public enum Gesture { WAVE, CHEER, SALUTE, HAMMER, NOD }

    private static final Map<String, Gesture> GESTURES = Map.ofEntries(
            Map.entry("eldrin", Gesture.NOD), Map.entry("aldric", Gesture.NOD), Map.entry("npc_menu", Gesture.NOD), Map.entry("npc_bank", Gesture.NOD),
            Map.entry("lyra", Gesture.CHEER), Map.entry("kael", Gesture.CHEER), Map.entry("npc_eventshop", Gesture.CHEER), Map.entry("npc_pets", Gesture.CHEER),
            Map.entry("thora", Gesture.SALUTE), Map.entry("ragnar", Gesture.SALUTE), Map.entry("npc_arena", Gesture.SALUTE), Map.entry("npc_clan", Gesture.SALUTE),
            Map.entry("brokk", Gesture.HAMMER), Map.entry("npc_schmiede", Gesture.HAMMER), Map.entry("npc_citybuild", Gesture.HAMMER), Map.entry("npc_ah", Gesture.HAMMER));

    private static final float SCALE = 0.9f, U = SCALE / 16f;

    private record Def(String id, Location base, int model, String label, Gesture gesture, Consumer<Interaction> tag) {}

    private static final class Live {
        Interaction hit;
        ItemDisplay body, head, armR, armL;
        TextDisplay label;
        float yaw;
        long greetUntil;
        final Set<UUID> near = new HashSet<>();

        boolean valid() {
            return hit != null && hit.isValid() && body.isValid() && head.isValid() && armR.isValid() && armL.isValid();
        }

        void remove() {
            for (Entity e : new Entity[]{hit, body, head, armR, armL, label}) if (e != null) e.remove();
        }
    }

    private static final Map<String, Def> DEFS = new ConcurrentHashMap<>();
    private static final Map<String, Live> LIVE = new ConcurrentHashMap<>();
    private static Plugin plugin;
    private static int tick;
    private static float yawOffset;

    private ModelNpcs() {}

    public static void init(Plugin p, float modelYawOffset) {
        yawOffset = modelYawOffset;
        if (plugin != null) return;
        plugin = p;
        p.getServer().getScheduler().runTaskTimer(p, ModelNpcs::tick, 40L, 2L);
    }

    public static boolean has(String model) {
        return MODELS.contains(model);
    }

    /** NPC anmelden (ersetzt einen vorhandenen mit gleicher id). label: MiniMessage, mehrere Zeilen mit \n. */
    public static void register(String id, Location base, String model, String label, Consumer<Interaction> tag) {
        unregister(id);
        int idx = MODELS.indexOf(model);
        if (idx < 0) idx = MODELS.indexOf("npc_default");
        DEFS.put(id, new Def(id, base.clone(), idx, label, GESTURES.getOrDefault(MODELS.get(idx), Gesture.WAVE), tag));
    }

    public static void unregister(String id) {
        DEFS.remove(id);
        Live l = LIVE.remove(id);
        if (l != null) l.remove();
    }

    public static void unregisterPrefix(String prefix) {
        for (String id : List.copyOf(DEFS.keySet())) if (id.startsWith(prefix)) unregister(id);
    }

    public static void shutdown() {
        LIVE.values().forEach(Live::remove);
        LIVE.clear();
        DEFS.clear();
    }

    /* ── Leben & Animation ────────────────────────── */

    private static void tick() {
        tick++;
        for (Def def : DEFS.values()) {
            World w = def.base().getWorld();
            Live live = LIVE.get(def.id());
            if (w == null) continue;
            Player nearest = null;
            double best = 40 * 40;
            boolean anyone = false;
            if (w.isChunkLoaded(def.base().getBlockX() >> 4, def.base().getBlockZ() >> 4)) {
                for (Player p : w.getPlayers()) {
                    double d = p.getLocation().distanceSquared(def.base());
                    if (d < 48 * 48) anyone = true;
                    if (d < best && p.getGameMode() != org.bukkit.GameMode.SPECTATOR) { best = d; nearest = p; }
                }
            }
            if (!anyone) {
                if (live != null) { live.remove(); LIVE.remove(def.id()); }
                continue;
            }
            if (live == null || !live.valid()) {
                if (live != null) live.remove();
                if (tick % 10 != 0) continue;
                live = spawn(def);
                LIVE.put(def.id(), live);
            }
            animate(def, live, nearest, best);
        }
    }

    private static ItemDisplay part(World w, Location at, int model) {
        return w.spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(ItemBuilder.of(Material.PAPER).model(model).build());
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setPersistent(false);
            d.setTeleportDuration(3);
            d.setInterpolationDuration(3);
            d.setViewRange(0.6f);
        });
    }

    private static Live spawn(Def def) {
        World w = def.base().getWorld();
        Location at = def.base().clone();
        at.setPitch(0);
        at.setYaw(def.base().getYaw() + yawOffset);
        Live l = new Live();
        l.yaw = def.base().getYaw();
        int m = 4000 + def.model() * 10;
        l.body = part(w, at, m);
        l.head = part(w, at, m + 1);
        l.armR = part(w, at, m + 2);
        l.armL = part(w, at, m + 3);
        l.hit = w.spawn(def.base(), Interaction.class, i -> {
            i.setInteractionWidth(0.85f);
            i.setInteractionHeight(1.95f);
            i.setResponsive(true);
            i.setPersistent(false);
            if (def.tag() != null) def.tag().accept(i);
        });
        if (def.label() != null && !def.label().isBlank()) {
            int lines = def.label().split("\n").length;
            l.label = w.spawn(def.base().clone().add(0, 2.3 + (lines - 1) * 0.0, 0), TextDisplay.class, t -> {
                t.text(Text.mm(def.label()));
                t.setBillboard(Display.Billboard.CENTER);
                t.setBackgroundColor(org.bukkit.Color.fromARGB(110, 0, 0, 0));
                t.setShadowed(true);
                t.setPersistent(false);
                t.setViewRange(0.4f);
            });
        }
        pose(l, 0, 0, new Quaternionf(), new Quaternionf(), 0);
        return l;
    }

    private static void set(ItemDisplay d, float x, float y, Quaternionf rot) {
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(3);
        d.setTransformation(new Transformation(new Vector3f(x * U, y * U, 0), rot, new Vector3f(SCALE, SCALE, SCALE), new Quaternionf()));
    }

    /** hop: Sprung in Modell-Einheiten; Drehungen in Entity-Koordinaten (Blickrichtung = +Z, rechte Hand = -X) */
    private static void pose(Live l, float headPitch, float headYaw, Quaternionf right, Quaternionf left, float hop) {
        set(l.body, 0, 12 + hop, new Quaternionf());
        set(l.head, 0, 24 + hop, new Quaternionf().rotateY(headYaw).rotateX(headPitch));
        set(l.armR, -6, 22 + hop, right);
        set(l.armL, 6, 22 + hop, left);
    }

    private static void animate(Def def, Live l, Player nearest, double distSq) {
        long now = System.currentTimeMillis();
        boolean close = nearest != null && distSq < 9 * 9;
        // Begrüßung: jeder, der neu auf 5 Blöcke herankommt
        World w = def.base().getWorld();
        if (tick % 5 == 0) {
            Set<UUID> current = new HashSet<>();
            for (Player p : w.getPlayers()) {
                if (p.getLocation().distanceSquared(def.base()) < 5 * 5) {
                    current.add(p.getUniqueId());
                    if (!l.near.contains(p.getUniqueId()) && l.greetUntil < now) {
                        l.greetUntil = now + 2400;
                        w.playSound(def.base(), org.bukkit.Sound.ENTITY_VILLAGER_AMBIENT, 0.5f, 1.15f);
                    }
                }
            }
            l.near.clear();
            l.near.addAll(current);
        }
        // Körper dreht sich zum Spieler
        float target = def.base().getYaw();
        float pitch = 0;
        if (close) {
            double dx = nearest.getX() - def.base().getX(), dz = nearest.getZ() - def.base().getZ();
            target = (float) Math.toDegrees(Math.atan2(-dx, dz));
            double dy = nearest.getEyeLocation().getY() - (def.base().getY() + 1.55);
            pitch = (float) -Math.atan2(dy, Math.sqrt(dx * dx + dz * dz));
            pitch = Math.max(-0.6f, Math.min(0.6f, pitch));
        }
        float diff = ((target - l.yaw + 540) % 360) - 180;
        l.yaw += diff * 0.35f;
        float yaw = l.yaw + yawOffset;
        for (ItemDisplay d : new ItemDisplay[]{l.body, l.head, l.armR, l.armL}) d.setRotation(yaw, 0);
        // Gesten
        float t = tick * 0.2f;
        float sway = (float) Math.sin(t * 0.5f) * 0.07f;
        Quaternionf right = new Quaternionf().rotateX(sway), left = new Quaternionf().rotateX(-sway);
        float hop = 0, headYaw = (float) Math.sin(t * 0.13f) * (close ? 0.05f : 0.35f);
        if (l.greetUntil > now) {
            float s = (float) Math.sin(t * 3.2f);
            switch (def.gesture()) {
                case WAVE -> right = new Quaternionf().rotateZ(-2.55f + s * 0.32f);
                case CHEER -> {
                    right = new Quaternionf().rotateZ(-2.75f + s * 0.2f);
                    left = new Quaternionf().rotateZ(2.75f - s * 0.2f);
                    hop = Math.abs(s) * 2.2f;
                }
                case SALUTE -> right = new Quaternionf().rotateZ(0.5f).rotateX(-2.35f);
                case HAMMER -> right = new Quaternionf().rotateX(-1.5f + s * 0.75f);
                case NOD -> {
                    pitch += 0.25f + s * 0.2f;
                    right = new Quaternionf().rotateX(-0.9f).rotateZ(0.35f);
                }
            }
            headYaw = 0;
        } else if (def.gesture() == Gesture.HAMMER && !close) {
            right = new Quaternionf().rotateX(-1.2f + (float) Math.sin(t * 1.4f) * 0.6f); // arbeitet, wenn keiner da ist
        }
        pose(l, pitch, headYaw, right, left, hop);
    }

    public static String modelForAction(String action) {
        String a = action.toLowerCase(Locale.ROOT);
        a = switch (a) {
            case "markt", "auftraege", "auftrag" -> "miete";
            case "kolosseum" -> "arena";
            case "clans" -> "clan";
            case "event" -> "eventshop";
            case "stadtfuehrer", "warps", "welten", "farmwelt" -> "stadt";
            case "jobs", "skills", "crates", "story", "titel" -> "start";
            default -> a;
        };
        return has("npc_" + a) ? "npc_" + a : "npc_default";
    }
}
