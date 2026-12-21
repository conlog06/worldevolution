package de.crafterteam.core.text;

import de.crafterteam.core.config.CoreConfig;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/**
 * Zentrales Styling der gesamten Suite.
 *
 * Eigene Tags (inkl. schließender Tags!), überall nutzbar:
 *   <primary>...</primary>     – Akzentfarbe 1
 *   <secondary>...</secondary> – Akzentfarbe 2
 *   <accent>...</accent>       – Gradient primary→secondary
 *   <error>...</error>
 *   <success>...</success>
 *
 * Umsetzung als String-Vorverarbeitung auf echte MiniMessage-Tags –
 * dadurch funktionieren öffnende UND schließende Tags korrekt.
 */
public final class Text {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private static String[][] replacements = new String[0][];
    private static Component prefix = Component.empty();

    private Text() {}

    public static void init(CoreConfig cfg) {
        replacements = new String[][]{
                {"<accent>", "<gradient:" + cfg.primary() + ":" + cfg.secondary() + ">"},
                {"</accent>", "</gradient>"},
                {"<primary>", "<color:" + cfg.primary() + ">"},
                {"</primary>", "</color>"},
                {"<secondary>", "<color:" + cfg.secondary() + ">"},
                {"</secondary>", "</color>"},
                {"<error>", "<color:" + cfg.errorColor() + ">"},
                {"</error>", "</color>"},
                {"<success>", "<color:" + cfg.successColor() + ">"},
                {"</success>", "</color>"}
        };
        prefix = mm(cfg.prefix());
    }

    private static String preprocess(String input) {
        String result = input;
        for (String[] entry : replacements) {
            result = result.replace(entry[0], entry[1]);
        }
        return result;
    }

    /** MiniMessage → Component (Chat) – bekannte Texte werden übersetzbar (siehe {@link I18n}). */
    public static Component mm(String input, TagResolver... resolvers) {
        return I18n.localize(MM.deserialize(preprocess(input), resolvers));
    }

    /** MiniMessage → Component ohne Übersetzung (für Logs, Discord, Vergleiche). */
    public static Component raw(String input, TagResolver... resolvers) {
        return MM.deserialize(preprocess(input), resolvers);
    }

    /** Klartext einer Komponente (übersetzbare Teile → deutscher Fallback). */
    public static String plain(Component c) {
        return I18n.PLAIN.serialize(c);
    }

    /** Für Items/GUIs: entfernt das erzwungene Kursiv von Vanilla. */
    public static Component item(String input, TagResolver... resolvers) {
        return mm(input, resolvers).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Chat-Nachricht mit Suite-Prefix. */
    public static Component prefixed(String input, TagResolver... resolvers) {
        return prefix.append(mm(input, resolvers));
    }

    public static Component prefix() {
        return prefix;
    }
}
