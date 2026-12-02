package com.example.f1app;

import com.android.volley.Request;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** What one race result tells: the podium, pole, fastest lap, the biggest climber, retirements. */
final class raceSummary {

    interface Callback {
        void onLoaded(raceSummary summary); // null when nothing is known
    }

    private static final String BASE = "https://api.jolpi.ca/ergast/f1/";
    private static final long KEEP_MS = 10 * 60 * 1000L;
    private static final Map<String, raceSummary> CACHE = new HashMap<>();
    private static final Map<String, Long> STAMP = new HashMap<>();

    final podiumEntry[] podium = new podiumEntry[3];
    String pole = "";
    String fastest = "";
    String fastestTime = "";
    String climber = "";
    String climberRoute = "";
    String poleTime = "";
    int laps;
    int retired;
    int total;

    private raceSummary() {
    }

    static void load(String season, String round, Callback callback) {
        String key = season + "|" + round;
        raceSummary known = CACHE.get(key);
        Long at = STAMP.get(key);

        if (known != null && at != null && System.currentTimeMillis() - at < KEEP_MS) {
            callback.onLoaded(known);
            return;
        }

        String url = BASE + season + "/" + round + "/results/?format=json";

        apiQueue.get().add(new cachedJsonRequest(Request.Method.GET, url, null,
                response -> {
                    raceSummary summary = parse(response);

                    if (summary == null) {
                        callback.onLoaded(null);
                        return;
                    }

                    String qualiUrl = BASE + season + "/" + round + "/qualifying/?format=json";
                    apiQueue.get().add(new cachedJsonRequest(Request.Method.GET, qualiUrl, null,
                            quali -> { applyPole(summary, quali); done(key, summary, callback); },
                            error -> done(key, summary, callback)));
                },
                error -> callback.onLoaded(null)));
    }

    private static void done(String key, raceSummary s, Callback callback) {
        CACHE.put(key, s);
        STAMP.put(key, System.currentTimeMillis());
        callback.onLoaded(s);
    }

    private static void applyPole(raceSummary s, JSONObject response) {
        JSONObject data = response.optJSONObject("MRData");
        JSONObject table = data == null ? null : data.optJSONObject("RaceTable");
        JSONArray races = table == null ? null : table.optJSONArray("Races");
        JSONObject race = races == null || races.length() == 0 ? null : races.optJSONObject(0);
        JSONArray list = race == null ? null : race.optJSONArray("QualifyingResults");

        if (list == null) {
            return;
        }

        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);

            if (o == null || !"1".equals(o.optString("position"))) {
                continue;
            }

            JSONObject driver = o.optJSONObject("Driver");
            String name = driver == null ? "" : driver.optString("familyName");
            String time = o.optString("Q3");

            if (time.isEmpty()) time = o.optString("Q2");
            if (time.isEmpty()) time = o.optString("Q1");

            if (!name.isEmpty()) s.pole = name;
            s.poleTime = time;
            return;
        }
    }

    static raceSummary parse(JSONObject response) {
        JSONObject data = response.optJSONObject("MRData");
        JSONObject table = data == null ? null : data.optJSONObject("RaceTable");
        JSONArray races = table == null ? null : table.optJSONArray("Races");

        if (races == null || races.length() == 0) {
            return null;
        }

        JSONObject race = races.optJSONObject(0);
        JSONArray results = race == null ? null : race.optJSONArray("Results");

        if (results == null || results.length() == 0) {
            return null;
        }

        raceSummary summary = new raceSummary();
        summary.total = results.length();
        int bestGain = 0;

        for (int i = 0; i < results.length(); i++) {
            JSONObject result = results.optJSONObject(i);

            if (result == null) {
                continue;
            }

            JSONObject driver = result.optJSONObject("Driver");
            String surname = driver == null ? "" : driver.optString("familyName");
            String status = result.optString("status");
            boolean finished = "Finished".equals(status) || status.startsWith("+")
                    || "Lapped".equals(status);

            if (!finished) {
                summary.retired++;
            }

            if (i < 3) {
                summary.podium[i] = podiumEntry.from(result);
            }

            if (i == 0) {
                summary.laps = result.optInt("laps");
            }

            int grid = result.optInt("grid");
            int position = result.optInt("position");
            int start = grid > 0 ? grid : summary.total; // start from the pit lane = last place

            android.util.Log.d("raceSummary", surname + " grid=" + grid + " pos=" + position
                    + " status=" + status);   // temporary, remove after checking

            if (summary.pole.isEmpty() && grid == 1) {
                summary.pole = surname;
            }

            if (finished && position > 0 && start - position > bestGain) {
                bestGain = start - position;
                summary.climber = surname;
                summary.climberRoute = "P" + start + " \u2192 P" + position;
            }

            JSONObject lap = result.optJSONObject("FastestLap");

            if (lap != null && "1".equals(lap.optString("rank"))) {
                summary.fastest = surname;
                JSONObject time = lap.optJSONObject("Time");
                summary.fastestTime = time == null ? "" : time.optString("time");
            }
        }

        return summary;
    }
}