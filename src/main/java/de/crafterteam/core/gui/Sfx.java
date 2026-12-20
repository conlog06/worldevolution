package de.crafterteam.core.gui;

import de.crafterteam.core.pack.PackState;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * 🔊 Eigene Sounds aus dem Resource-Pack ({@code worldevolution:*}) – Spieler ohne Pack hören den Vanilla-Ersatz.
 */
public final class Sfx {

    public enum S {
        UI_OPEN("ui.open", "block.chest.open", 0.25f, 1.6f),
        UI_CLICK("ui.click", "ui.button.click", 0.6f, 1.2f),
        UI_SUCCESS("ui.success", "entity.player.levelup", 0.6f, 1.4f),
        ARENA_HORN("arena.horn", "event.raid.horn", 0.6f, 1.2f),
        ARENA_WIN("arena.win", "ui.toast.challenge_complete", 1f, 1f),
        ARENA_CROWD("arena.crowd", "entity.generic.explode", 0.15f, 0.5f),
        NPC_GREET("npc.greet", "entity.villager.ambient", 0.5f, 1.15f),
        NPC_HUM("npc.hum", "entity.villager.ambient", 0.4f, 0.9f),
        EVENT_FANFARE("event.fanfare", "event.raid.horn", 0.5f, 1.3f),
        BOSS_ROAR("boss.roar", "entity.wither.spawn", 1.2f, 0.8f);

        final String custom, vanilla;
        final float volume, pitch;

        S(String custom, String vanilla, float volume, float pitch) {
            this.custom = custom;
            this.vanilla = vanilla;
            this.volume = volume;
            this.pitch = pitch;
        }
    }

    private Sfx() {}

    private static Sound sound(S s, boolean pack) {
        return pack ? Sound.sound(Key.key("worldevolution", s.custom), Sound.Source.MASTER, Math.max(0.6f, s.volume), 1f)
                : Sound.sound(Key.key("minecraft", s.vanilla), Sound.Source.MASTER, s.volume, s.pitch);
    }

    public static void play(Player p, S s) {
        p.playSound(sound(s, PackState.has(p)));
    }

    /** an einem Ort – jeder Spieler in Hörweite bekommt seine Variante */
    public static void at(Location l, S s, double radius) {
        if (l.getWorld() == null) return;
        for (Player p : l.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(l) > radius * radius) continue;
            Sound snd = sound(s, PackState.has(p));
            p.playSound(snd, l.getX(), l.getY(), l.getZ());
        }
    }
}
