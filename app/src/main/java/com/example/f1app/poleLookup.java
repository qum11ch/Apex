package com.example.f1app;

import com.android.volley.Request;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** The pole sitter of a round and his best qualifying time (Q3, else Q2, else Q1). */
final class poleLookup {

    interface Callback {
        void onLoaded(String surname, String time); // both empty when unknown
    }

    private static final String BASE = "https://api.jolpi.ca/ergast/f1/";
    private static final Map<String, String[]> CACHE = new HashMap<>();

    private poleLookup() {
    }

    static void load(String season, String round, Callback callback) {
        final String key = season + "|" + round;
        String[] known = CACHE.get(key);

        if (known != null) {
            callback.onLoaded(known[0], known[1]);
            return;
        }

        String url = BASE + season + "/" + round + "/qualifying/?format=json";

        apiQueue.get().add(new cachedJsonRequest(Request.Method.GET, url, null,
                response -> {
                    String[] pole = parse(response);

                    if (pole != null) {
                        CACHE.put(key, pole);
                    }

                    callback.onLoaded(pole == null ? "" : pole[0], pole == null ? "" : pole[1]);
                },
                error -> callback.onLoaded("", "")));
    }

    private static String[] parse(JSONObject response) {
        JSONObject data = response.optJSONObject("MRData");
        JSONObject table = data == null ? null : data.optJSONObject("RaceTable");
        JSONArray races = table == null ? null : table.optJSONArray("Races");
        JSONObject race = races == null || races.length() == 0 ? null : races.optJSONObject(0);
        JSONArray list = race == null ? null : race.optJSONArray("QualifyingResults");

        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);

            if (o == null || !"1".equals(o.optString("position"))) {
                continue;
            }

            JSONObject driver = o.optJSONObject("Driver");
            String time = o.optString("Q3");

            if (time.isEmpty()) time = o.optString("Q2");
            if (time.isEmpty()) time = o.optString("Q1");

            return new String[]{driver == null ? "" : driver.optString("familyName"), time};
        }

        return null;
    }
}