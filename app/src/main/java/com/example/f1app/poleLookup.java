package com.example.f1app;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** The pole sitter of a round and his best qualifying time (Q3, else Q2, else Q1). */
final class poleLookup {

    interface Callback {
        void onLoaded(String surname, String time); // both empty when unknown
    }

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

        // the same request and cache as the qualifying sheet: no second round trip
        jolpicaSessions.load(ApexApp.context(), season, round,
                jolpicaSessions.Session.QUALIFYING, new jolpicaSessions.Callback() {
                    @Override
                    public void onResults(jolpicaSessions.Session session, JSONArray results) {
                        String[] pole = pick(results);

                        Log.d("poleLookup", key + " pole=" + (pole == null
                                ? "none" : pole[0] + " time='" + pole[1] + "'"));

                        // a pole without a time is not remembered: the next visit asks again
                        if (pole != null && !pole[1].isEmpty()) {
                            CACHE.put(key, pole);
                        }

                        callback.onLoaded(pole == null ? "" : pole[0],
                                pole == null ? "" : pole[1]);
                    }

                    @Override
                    public void onNoResults(jolpicaSessions.Session session) {
                        Log.d("poleLookup", key + " no qualifying results");
                        callback.onLoaded("", "");
                    }

                    @Override
                    public void onError(jolpicaSessions.Session session, Exception error) {
                        Log.w("poleLookup", key + " failed", error);
                        callback.onLoaded("", "");
                    }
                });
    }

    private static String[] pick(JSONArray results) {
        for (int i = 0; results != null && i < results.length(); i++) {
            JSONObject o = results.optJSONObject(i);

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