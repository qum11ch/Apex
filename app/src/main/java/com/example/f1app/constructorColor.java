package com.example.f1app;

import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The color of a team, found by an id that may be written in several ways.
 *
 * In the database the keys of constructors/ are alpine, aston_martin, audi, cadillac, ferrari, haas,
 * mclaren, mercedes, rb, red_bull and williams. Jolpica writes the same ids, but a protocol or an
 * older record may hold "redbull" or "astonmartin". Underscores, dashes, spaces and the case are
 * ignored on both sides, so every way of writing finds the same team.
 *
 * A team without a color gets DEFAULT, never a crash.
 */
final class constructorColor {

    static final String DEFAULT = "#808080";

    /** Sauber has no color in the database; it keeps the green the app always used. */
    private static final String SAUBER = "#01E801";

    /** The keys of constructors/ in the database. */
    private static final String[] KNOWN = {
            "alpine", "aston_martin", "audi", "cadillac", "ferrari", "haas",
            "mclaren", "mercedes", "rb", "red_bull", "williams"
    };

    private constructorColor() {
    }

    /** "Red_Bull", "red-bull" and "redbull" all become "redbull"; null becomes "". */
    static String normalize(@Nullable String id) {
        if (id == null) {
            return "";
        }

        return id.replace("_", "").replace("-", "").replace(" ", "")
                .trim().toLowerCase(Locale.ROOT);
    }

    /**
     * The key of constructors/ for any way of writing a team: "redbull" gives "red_bull",
     * "astonmartin" gives "aston_martin". A team that is not in the database is returned as it was
     * written (trimmed), so an unknown id is never lost.
     */
    static String canonicalId(@Nullable String id) {
        String wanted = normalize(id);

        for (String known : KNOWN) {
            if (normalize(known).equals(wanted)) {
                return known;
            }
        }

        return id == null ? "" : id.trim();
    }

    /** "1F2E3D", "#1f2e3d" give "#1F2E3D"; anything else gives null. */
    @Nullable
    static String cleanHex(@Nullable Object raw) {
        if (raw == null) {
            return null;
        }

        String text = String.valueOf(raw).trim();

        if (text.startsWith("#")) {
            text = text.substring(1);
        }

        if (text.length() != 6) {
            return null;
        }

        for (int i = 0; i < 6; i++) {
            if (Character.digit(text.charAt(i), 16) < 0) {
                return null;
            }
        }

        return "#" + text.toUpperCase(Locale.ROOT);
    }

    /**
     * The node constructors/ (a Map by team, each with "color") as a map from the normalized key
     * to "#RRGGBB". A team with a missing or a broken color is left out.
     */
    static Map<String, String> index(@Nullable Object constructors) {
        Map<String, String> result = new HashMap<>();

        if (!(constructors instanceof Map)) {
            return result;
        }

        for (Map.Entry<?, ?> entry : ((Map<?, ?>) constructors).entrySet()) {
            if (!(entry.getValue() instanceof Map)) {
                continue;
            }

            String hex = cleanHex(((Map<?, ?>) entry.getValue()).get("color"));

            if (hex != null) {
                result.put(normalize(String.valueOf(entry.getKey())), hex);
            }
        }

        return result;
    }

    /** "#RRGGBB" of a team; DEFAULT when the team or its color is unknown. */
    static String hex(@Nullable Map<String, String> byKey, @Nullable String teamId) {
        String key = normalize(teamId);

        if (key.equals("sauber")) {
            return SAUBER;
        }

        String hex = byKey == null ? null : byKey.get(key);
        return hex != null ? hex : DEFAULT;
    }
}
