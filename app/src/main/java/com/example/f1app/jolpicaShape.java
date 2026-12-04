package com.example.f1app;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * The standings from standingsCalculator in the shape of the Jolpica standings answer
 * (MRData / StandingsTable / StandingsLists / DriverStandings or ConstructorStandings), so every
 * screen that reads Jolpica, like wdcStandings.parse, reads our own numbers the same way.
 *
 * Only the keys the screens read are written. Numbers are strings, as Jolpica sends them.
 * A table without entries has total "0" and no lists, the same as Jolpica before a season starts.
 */
final class jolpicaShape {

    private static final String[] PARTICLES = {
            "de", "da", "di", "del", "della", "van", "von", "der", "den", "la", "le", "dos", "du"
    };

    private jolpicaShape() {
    }

    /** The driver standings; null only when the JSON cannot be built. */
    @Nullable
    static JSONObject driverStandings(standingsCalculator.Result result, String season, int round) {
        try {
            JSONArray entries = new JSONArray();

            for (standingsCalculator.Entry entry : result.drivers) {
                JSONObject driver = new JSONObject();
                driver.put("driverId", entry.id);
                driver.put("givenName", givenName(entry.name));
                driver.put("familyName", familyName(entry.name));

                if (entry.code != null && !entry.code.isEmpty()) {
                    driver.put("code", entry.code);
                }

                JSONArray constructors = new JSONArray();

                if (entry.teamId != null && !entry.teamId.isEmpty()) {
                    JSONObject constructor = new JSONObject();
                    constructor.put("constructorId", entry.teamId);
                    constructor.put("name", entry.teamName == null ? entry.teamId : entry.teamName);
                    constructors.put(constructor);
                }

                JSONObject item = line(entry);
                item.put("Driver", driver);
                item.put("Constructors", constructors);
                entries.put(item);
            }

            return table(season, round, "DriverStandings", entries);
        } catch (JSONException error) {
            return null;
        }
    }

    /** The constructor standings; null only when the JSON cannot be built. */
    @Nullable
    static JSONObject constructorStandings(standingsCalculator.Result result, String season,
                                           int round) {
        try {
            JSONArray entries = new JSONArray();

            for (standingsCalculator.Entry entry : result.constructors) {
                JSONObject constructor = new JSONObject();
                constructor.put("constructorId", entry.id);
                constructor.put("name", entry.name == null ? entry.id : entry.name);

                JSONObject item = line(entry);
                item.put("Constructor", constructor);
                entries.put(item);
            }

            return table(season, round, "ConstructorStandings", entries);
        } catch (JSONException error) {
            return null;
        }
    }

    private static JSONObject line(standingsCalculator.Entry entry) throws JSONException {
        JSONObject item = new JSONObject();
        item.put("position", String.valueOf(entry.rank));
        item.put("positionText", String.valueOf(entry.rank));
        item.put("points", formatPoints(entry.points));
        item.put("wins", String.valueOf(entry.wins));
        return item;
    }

    private static JSONObject table(String season, int round, String listKey, JSONArray entries)
            throws JSONException {
        JSONArray lists = new JSONArray();

        if (entries.length() > 0) {
            JSONObject list = new JSONObject();
            list.put("season", season);
            list.put("round", String.valueOf(round));
            list.put(listKey, entries);
            lists.put(list);
        }

        JSONObject standingsTable = new JSONObject();
        standingsTable.put("season", season);
        standingsTable.put("round", String.valueOf(round));
        standingsTable.put("StandingsLists", lists);

        JSONObject mrData = new JSONObject();
        mrData.put("limit", "100");
        mrData.put("offset", "0");
        mrData.put("total", String.valueOf(entries.length()));
        mrData.put("StandingsTable", standingsTable);

        JSONObject root = new JSONObject();
        root.put("MRData", mrData);
        return root;
    }

    /** 25.0 -> "25", 12.5 -> "12.5", 6.25 -> "6.25". */
    static String formatPoints(double points) {
        String text = String.format(Locale.US, "%.2f", points);

        if (text.endsWith("00")) {
            return text.substring(0, text.length() - 3);
        }

        return text.endsWith("0") ? text.substring(0, text.length() - 1) : text;
    }

    /**
     * "Andrea Kimi Antonelli" -> "Antonelli", "Nyck de Vries" -> "de Vries". The protocol holds
     * only the joined name, so the last word is the family name and a lower-case particle
     * before it (de, van, von ...) goes with it.
     */
    static String familyName(@Nullable String fullName) {
        String[] words = words(fullName);

        if (words.length == 0) {
            return "";
        }

        int start = words.length - 1;

        while (start > 1 && isParticle(words[start - 1])) {
            start--;
        }

        return join(words, start, words.length);
    }

    static String givenName(@Nullable String fullName) {
        String[] words = words(fullName);

        if (words.length <= 1) {
            return "";
        }

        int start = words.length - 1;

        while (start > 1 && isParticle(words[start - 1])) {
            start--;
        }

        return join(words, 0, start);
    }

    private static boolean isParticle(String word) {
        for (String particle : PARTICLES) {
            if (particle.equals(word)) {
                return true;
            }
        }

        return false;
    }

    private static String[] words(@Nullable String text) {
        if (text == null || text.trim().isEmpty()) {
            return new String[0];
        }

        return text.trim().split("\\s+");
    }

    private static String join(String[] words, int from, int to) {
        StringBuilder out = new StringBuilder();

        for (int i = from; i < to; i++) {
            if (out.length() > 0) {
                out.append(' ');
            }

            out.append(words[i]);
        }

        return out.toString();
    }
}
