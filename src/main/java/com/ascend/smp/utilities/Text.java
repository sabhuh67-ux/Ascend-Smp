package com.ascend.smp.utilities;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class Text {
    private static final LegacyComponentSerializer AMP =
            LegacyComponentSerializer.builder().character('&').hexColors().build();
    private static final LegacyComponentSerializer SECTION = LegacyComponentSerializer.legacySection();

    private Text() {}

    /** '&' colour codes to a non-italic Adventure component. */
    public static Component c(String s) {
        return AMP.deserialize(s == null ? "" : s).decoration(TextDecoration.ITALIC, false);
    }

    public static List<Component> c(Collection<String> lines) {
        List<Component> out = new ArrayList<>();
        for (String l : lines) out.add(c(l));
        return out;
    }

    /** '&' codes to section-sign legacy string (scoreboard entries). */
    public static String legacy(String s) {
        return SECTION.serialize(AMP.deserialize(s == null ? "" : s));
    }

    public static String time(long seconds) {
        if (seconds < 0) seconds = 0;
        if (seconds >= 3600) return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
        if (seconds >= 60) return (seconds / 60) + "m " + (seconds % 60) + "s";
        return seconds + "s";
    }

    public static String bar(double ratio, int len, String full, String empty) {
        ratio = Math.max(0, Math.min(1, ratio));
        int f = (int) Math.round(ratio * len);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) sb.append(i < f ? full : empty);
        return sb.toString();
    }

    /** Replace {key} placeholders; kv = key1, value1, key2, value2 ... */
    public static String replace(String s, String... kv) {
        if (s == null) return "";
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace("{" + kv[i] + "}", kv[i + 1]);
        return s;
    }

    public static String num(long n) {
        return String.format(java.util.Locale.US, "%,d", n);
    }
}
