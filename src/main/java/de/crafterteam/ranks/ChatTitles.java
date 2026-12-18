package de.crafterteam.ranks;

import java.util.UUID;
import java.util.function.Function;

/** Titel vor dem Namen im Chat (z. B. „[Gladiator]“) – wird vom Titel-Feature gesetzt. */
public final class ChatTitles {

    private static volatile Function<UUID, String> provider = u -> "";

    private ChatTitles() {}

    public static void provider(Function<UUID, String> p) {
        provider = p == null ? u -> "" : p;
    }

    /** MiniMessage-Text inkl. Leerzeichen am Ende, oder "" */
    public static String of(UUID uuid) {
        try {
            String t = provider.apply(uuid);
            return t == null ? "" : t;
        } catch (RuntimeException e) {
            return "";
        }
    }
}
