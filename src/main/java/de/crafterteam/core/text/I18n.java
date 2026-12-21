package de.crafterteam.core.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 🌐 Übersetzung über das Resource-Pack: Bekannte deutsche Textstücke werden zu übersetzbaren Komponenten
 * ({@code we.<hash>}) mit deutschem Fallback. Der Client zeigt sie in seiner Sprache an:
 * Englisch aus {@code assets/worldevolution/lang/en_us.json}, Deutsch aus {@code de_de.json} – ohne Pack bleibt es Deutsch.
 * Wörterbuch: {@code src/main/resources/i18n/en.json} (Deutsch → Englisch).
 */
public final class I18n {

    private static final Map<String, String> KEYS = new HashMap<>();
    private static boolean enabled = true;

    /** Klartext, der übersetzbare Teile als deutschen Fallback ausgibt (für Logs, Discord, Vergleiche). */
    public static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.builder()
            .flattener(ComponentFlattener.basic().toBuilder()
                    .mapper(TranslatableComponent.class, c -> c.fallback() != null ? c.fallback() : c.key()).build())
            .build();

    static {
        try (InputStream in = I18n.class.getResourceAsStream("/i18n/en.json")) {
            if (in != null) {
                String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:").matcher(json);
                while (m.find()) {
                    String de = unescape(m.group(1));
                    KEYS.put(de, key(de));
                }
            }
        } catch (Exception ignored) { }
    }

    private I18n() {}

    public static void setEnabled(boolean on) {
        enabled = on;
    }

    public static int size() {
        return KEYS.size();
    }

    private static String unescape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) { b.append(c); continue; }
            char n = s.charAt(++i);
            switch (n) {
                case 'n' -> b.append('\n');
                case 't' -> b.append('\t');
                case 'u' -> { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                default -> b.append(n);
            }
        }
        return b.toString();
    }

    /** Schlüssel = "we." + erste 12 Hex-Zeichen von SHA-1(deutscher Text) – identisch zu tools/pack/lang.py */
    public static String key(String de) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(de.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("we.");
            for (int i = 0; i < 6; i++) sb.append(String.format("%02x", h[i]));
            return sb.toString();
        } catch (Exception e) {
            return "we.x";
        }
    }

    /** Ersetzt bekannte Textstücke durch übersetzbare Komponenten (Stil & Kinder bleiben). */
    public static Component localize(Component c) {
        if (!enabled || KEYS.isEmpty()) return c;
        List<Component> kids = c.children();
        List<Component> mapped = kids.isEmpty() ? kids : new ArrayList<>(kids.size());
        boolean changed = false;
        for (Component k : kids) {
            Component l = localize(k);
            if (l != k) changed = true;
            mapped.add(l);
        }
        if (c instanceof TextComponent t && !t.content().isBlank()) {
            String content = t.content();
            String trimmed = content.strip();
            String key = KEYS.get(trimmed);
            if (key != null) {
                int start = content.indexOf(trimmed);
                String lead = content.substring(0, start), trail = content.substring(start + trimmed.length());
                Component tr = Component.translatable(key).fallback(trimmed);
                Component out;
                if (lead.isEmpty() && trail.isEmpty()) out = tr.style(t.style()).children(mapped);
                else {
                    List<Component> parts = new ArrayList<>();
                    if (!lead.isEmpty()) parts.add(Component.text(lead));
                    parts.add(tr);
                    if (!trail.isEmpty()) parts.add(Component.text(trail));
                    parts.addAll(mapped);
                    out = Component.text("").style(t.style()).children(parts);
                }
                return out;
            }
        }
        return changed ? c.children(mapped) : c;
    }
}
