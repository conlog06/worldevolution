package de.crafterteam.gameplay.content;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.key.Key;

import java.util.Locale;
import java.util.Set;

/** Eigene NPC-Skins aus dem Ressourcenpaket (Skin-Patch auf dem Profil – kein Mojang-Konto nötig). */
public final class NpcSkins {

    private static final Set<String> PACK = Set.of("eldrin", "marla", "lyra", "thora", "brokk", "ragnar", "selma", "jorin", "kael", "wren", "aldric",
            "npc_skyblock", "npc_citybuild", "npc_start", "npc_stadt", "npc_miete", "npc_arena", "npc_clan", "npc_menu", "npc_shop", "npc_ah",
            "npc_bank", "npc_boerse", "npc_schmiede", "npc_pets", "npc_eventshop", "npc_wahl", "npc_default");

    private NpcSkins() {}

    /** Skin aus dem Pack (z. B. "eldrin" oder "npc_shop"); unbekannt → Standard-NPC. */
    public static ResolvableProfile pack(String id) {
        String key = PACK.contains(id) ? id : "npc_default";
        return ResolvableProfile.resolvableProfile()
                .skinPatch(p -> p.body(Key.key("worldevolution", "entity/npc/" + key))
                        .model(org.bukkit.profile.PlayerTextures.SkinModel.CLASSIC))
                .build();
    }

    /** Für Menü-NPCs: Skin passend zur Aktion. */
    public static ResolvableProfile forAction(String action) {
        String a = action.toLowerCase(Locale.ROOT);
        a = switch (a) {
            case "markt" -> "miete";
            case "kolosseum" -> "arena";
            case "clans" -> "clan";
            case "event" -> "eventshop";
            case "stadtfuehrer", "warps", "welten", "farmwelt" -> "stadt";
            case "jobs", "skills", "crates", "story", "titel" -> "start";
            case "auftraege", "auftrag" -> "miete";
            default -> a;
        };
        return pack("npc_" + a);
    }

    /** Konfigurierter Skin: leer/"pack"/"-" = eigener Pack-Skin, sonst Spielername. */
    public static ResolvableProfile resolve(String configured, String packId) {
        if (configured == null || configured.isBlank() || configured.equals("-") || configured.equalsIgnoreCase("pack")) return pack(packId);
        return ResolvableProfile.resolvableProfile().name(configured).build();
    }
}
