package com.example.f1app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** What one race result tells: the podium, pole, fastest lap, the biggest climber, retirements. */
final class raceSummary {

    interface Callback {
        void onLoaded(raceSummary summary); // null when nothing is known
    }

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

        // our own database first; Jolpica when a finish time is missing there (see jolpicaSessions)
        jolpicaSessions.load(season, round, jolpicaSessions.Session.RACE,
                new jolpicaSessions.Callback() {
                    @Override
                    public void onResults(jolpicaSessions.Session session, JSONArray results) {
                        raceSummary summary = parse(results);

                        if (summary == null) {
                            callback.onLoaded(null);
                            return;
                        }

                        poleLookup.load(season, round, (name, time) -> {
                            if (!name.isEmpty()) summary.pole = name;
                            summary.poleTime = time;
                            done(key, summary, callback);
                        });
                    }

                    @Override
                    public void onNoResults(jolpicaSessions.Session session) {
                        callback.onLoaded(null);
                    }

                    @Override
                    public void onError(jolpicaSessions.Session session, Exception error) {
                        callback.onLoaded(null);
                    }
                });
    }

    private static void done(String key, raceSummary s, Callback callback) {
        CACHE.put(key, s);
        STAMP.put(key, System.currentTimeMillis());
        callback.onLoaded(s);
    }

    /** The whole Jolpica answer of /results/: the list of the first race is read. */
    static raceSummary parse(JSONObject response) {
        JSONObject data = response.optJSONObject("MRData");
        JSONObject table = data == null ? null : data.optJSONObject("RaceTable");
        JSONArray races = table == null ? null : table.optJSONArray("Races");

        if (races == null || races.length() == 0) {
            return null;
        }

        JSONObject race = races.optJSONObject(0);
        return parse(race == null ? null : race.optJSONArray("Results"));
    }

    /** The list of the results of one race, in the shape of the Jolpica Results. */
    static raceSummary parse(JSONArray results) {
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

            if (summary.pole.isEmpty() && grid == 1) {
                summary.pole = surname;
            }

            if (finished && grid > 0 && position > 0 && grid - position > bestGain) {
                bestGain = grid - position;
                summary.climber = surname;
                summary.climberRoute = "P" + grid + " \u2192 P" + position;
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
