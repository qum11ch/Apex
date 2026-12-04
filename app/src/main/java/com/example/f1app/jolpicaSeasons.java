package com.example.f1app;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import com.android.volley.Cache;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonObjectRequest;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Standings of one season from Jolpica: the API allows bursts of 4 requests per second and 500 per hour,
 * and answers 429 above that. Network requests go one by one with a pause; what is already in the disk
 * cache goes out at once; a failed request is repeated, except after a client error (4xx, but not
 * 408 and 429): the same request would fail again. Constructors' standings (priority 0) go before
 * drivers' standings (priority 1). Everything runs on the main thread.
 *
 * The two points tables of a season (driverStandings, constructorStandings) are not asked from Jolpica
 * directly: standingsRepository answers them from our own protocols (RTDB) and goes to Jolpica only
 * when the protocols are not complete. Only a COMPLETE table is remembered for the session.
 *
 * The race results and the sprints of one driver or one team (driverResults, constructorResults,
 * driverSprint, constructorSprint) follow the table: when the table of the season was COMPLETE,
 * the rows come from our own protocols too (the season read once, see seasonRacesFirebase and
 * seasonSprintsFirebase, cut by seasonRacesCut); in any other case, or when our database has
 * nothing of this driver or team, they are asked from Jolpica as before.
 *
 * There were no sprints before the season 2021: for the earlier seasons the sprint answer is an
 * empty list at once, no request goes to Jolpica (the hourly limit is not wasted).
 */
final class jolpicaSeasons {

    interface Callback {
        /** The answer, or null when it could not be loaded. */
        void onResult(JSONObject response);
    }

    private interface Cutter {
        /** The answer for one driver or team from the races of the season, or null. */
        JSONObject cut(JSONArray races);
    }

    /** Where the races of a whole season are read from: the races or the sprints of our database. */
    private interface Source {
        void load(String season, seasonRacesFirebase.Callback callback);
    }

    private static final class Job {
        final String url;
        final int priority;
        final long seq;
        int attempt = 0;

        Job(String url, int priority, long seq) {
            this.url = url;
            this.priority = priority;
            this.seq = seq;
        }
    }

    private static final String TAG = "JolpicaSeasons";
    private static final String REQUEST_TAG = "jolpicaSeasons";
    private static final long GAP_MS = 300L;
    private static final int MAX_ATTEMPTS = 3;

    /** The first season with sprint races. */
    private static final int FIRST_SPRINT_SEASON = 2021;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static final Map<String, JSONObject> MEMORY = new HashMap<>();
    private static final Map<String, List<Callback>> WAITING = new HashMap<>();
    private static final PriorityQueue<Job> QUEUE = new PriorityQueue<>((a, b) ->
            a.priority != b.priority
                    ? Integer.compare(a.priority, b.priority)
                    : Long.compare(a.seq, b.seq));

    private static boolean pumping = false;
    private static long nextSlot = 0L;
    private static long sequence = 0L;

    private jolpicaSeasons() {
    }

    static void driverStandings(int year, Callback callback) {
        standings(standingsRepository.Kind.DRIVERS, year, callback);
    }

    static void constructorStandings(int year, Callback callback) {
        standings(standingsRepository.Kind.CONSTRUCTORS, year, callback);
    }

    /** One table of a season: the same table asked twice at once is loaded once. */
    private static void standings(standingsRepository.Kind kind, int year, Callback callback) {
        final String key = "standings/" + kind + "/" + year;
        JSONObject known = MEMORY.get(key);

        if (known != null) {
            callback.onResult(known);
            return;
        }

        List<Callback> waiting = WAITING.get(key);

        if (waiting != null) {
            waiting.add(callback);
            return;
        }

        waiting = new ArrayList<>();
        waiting.add(callback);
        WAITING.put(key, waiting);

        standingsRepository.load(kind, String.valueOf(year), null, table -> {
            boolean complete = table != null && table.quality == dataChain.Quality.COMPLETE;

            finish(key, table == null ? null : table.json, complete);
        });
    }

    static void constructorSeasons(String constructorId, Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/constructors/" + constructorId
                + "/seasons/?format=json&limit=100", 0, callback);
    }

    private static void get(String url, int priority, Callback callback) {
        JSONObject known = MEMORY.get(url);

        if (known != null) {
            callback.onResult(known);
            return;
        }

        List<Callback> waiting = WAITING.get(url);

        if (waiting != null) {
            waiting.add(callback);
            return;
        }

        waiting = new ArrayList<>();
        waiting.add(callback);
        WAITING.put(url, waiting);

        Job job = new Job(url, priority, ++sequence);

        if (isCached(url)) {
            send(job);
        } else {
            QUEUE.add(job);
            pump();
        }
    }

    private static boolean isCached(String url) {
        Cache cache = apiQueue.get().getCache();
        Cache.Entry entry = cache == null ? null : cache.get(url);

        return entry != null && !entry.isExpired();
    }

    private static void pump() {
        if (pumping || QUEUE.isEmpty()) {
            return;
        }

        pumping = true;

        long wait = Math.max(0L, nextSlot - SystemClock.uptimeMillis());

        HANDLER.postDelayed(() -> {
            pumping = false;

            Job job = QUEUE.poll();

            if (job != null) {
                nextSlot = SystemClock.uptimeMillis() + GAP_MS;
                send(job);
            }

            pump();
        }, wait);
    }

    /**
     * Whether a failed request is worth repeating. No answer at all (0), a server error, a timeout
     * (408) and the rate limit (429) may pass; any other 4xx will fail again, so the caller gets
     * its null at once instead of after the pauses of all attempts.
     */
    static boolean retryable(int status) {
        return status < 400 || status >= 500 || status == 408 || status == 429;
    }

    private static void send(Job job) {
        RequestQueue queue = apiQueue.get();

        JsonObjectRequest request = new cachedJsonRequest(
                Request.Method.GET,
                job.url,
                null,
                response -> finish(job.url, response),
                error -> {
                    int status = error.networkResponse == null ? 0 : error.networkResponse.statusCode;

                    Log.w(TAG, "Attempt " + (job.attempt + 1) + " failed ("
                            + (status == 0 ? "no answer" : status) + "): " + job.url, error);

                    job.attempt++;

                    if (job.attempt < MAX_ATTEMPTS && retryable(status)) {
                        HANDLER.postDelayed(() -> {
                            QUEUE.add(job);
                            pump();
                        }, 1500L * job.attempt);
                    } else {
                        finish(job.url, null);
                    }
                }
        );

        request.setTag(REQUEST_TAG);
        queue.add(request);
    }

    private static void finish(String url, JSONObject response) {
        finish(url, response, true);
    }

    /** remember: keep the answer for the session; a partial table is delivered but asked again later. */
    private static void finish(String key, JSONObject response, boolean remember) {
        if (response != null && remember) {
            MEMORY.put(key, response);
        }

        List<Callback> waiting = WAITING.remove(key);

        if (waiting != null) {
            for (Callback callback : waiting) {
                callback.onResult(response);
            }
        }
    }

    /** The code first; without it the family name, and the given name for namesakes and brothers. */
    static boolean isDriver(JSONObject driver, String code, String given, String family) {
        String jolpicaCode = driver.optString("code", "");

        if (code != null && !code.isEmpty() && !jolpicaCode.isEmpty()) {
            return code.equalsIgnoreCase(jolpicaCode);
        }

        String jolpicaFamily = driver.optString("familyName", "");

        if (family == null || !family.equalsIgnoreCase(jolpicaFamily)) {
            return false;
        }

        String a = given == null ? "" : given.toLowerCase(Locale.ROOT);
        String b = driver.optString("givenName", "").toLowerCase(Locale.ROOT);

        return a.isEmpty() || b.isEmpty() || a.contains(b) || b.contains(a);
    }

    /**
     * The races (or the sprints) of one season from our own protocols, cut by the given rule. Only
     * when the table of the season was COMPLETE (it is then in MEMORY: a partial table is not
     * remembered), so the protocols are known to be whole. Otherwise, or when nothing of this driver
     * or team is found there, the Jolpica request runs. The source is written to the log.
     */
    private static void fromOurDatabase(int year, standingsRepository.Kind kind, String what,
                                        Source source, Cutter cutter, Callback callback,
                                        Runnable jolpica) {
        if (!MEMORY.containsKey("standings/" + kind + "/" + year)) {
            Log.i(TAG, what + " " + year + " " + kind + ": the table is not complete, Jolpica");
            jolpica.run();
            return;
        }

        source.load(String.valueOf(year), races -> {
            JSONObject answer = null;

            if (races != null) {
                try {
                    answer = cutter.cut(races);
                } catch (RuntimeException error) {
                    Log.w(TAG, "Cannot cut the season races", error);
                }
            }

            if (answer != null) {
                Log.i(TAG, what + " " + year + " " + kind + ": from our database");
                callback.onResult(answer);
            } else {
                Log.i(TAG, what + " " + year + " " + kind
                        + ": nothing in our database, Jolpica");
                jolpica.run();
            }
        });
    }

    static void driverResults(int year, String driverId, Callback callback) {
        fromOurDatabase(year, standingsRepository.Kind.DRIVERS, "Results",
                seasonRacesFirebase::load,
                races -> seasonRacesCut.driver(races, year, driverId),
                callback,
                () -> get("https://api.jolpi.ca/ergast/f1/" + year + "/drivers/" + driverId
                        + "/results/?format=json&limit=100", 1, callback));
    }

    static void driverQualifying(int year, String driverId, Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/" + year + "/drivers/" + driverId
                + "/qualifying/?format=json&limit=100", 1, callback);
    }

    static void constructorResults(int year, String constructorId, Callback callback) {
        fromOurDatabase(year, standingsRepository.Kind.CONSTRUCTORS, "Results",
                seasonRacesFirebase::load,
                races -> seasonRacesCut.team(races, year, constructorId),
                callback,
                () -> get("https://api.jolpi.ca/ergast/f1/" + year + "/constructors/" + constructorId
                        + "/results/?format=json&limit=100", 1, callback));
    }

    static void constructorQualifying(int year, String constructorId, Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/" + year + "/constructors/" + constructorId
                + "/qualifying/?format=json&limit=100", 1, callback);
    }

    /**
     * The sprints of one season in the shape of the Jolpica answer, with no races: there were no
     * sprints before FIRST_SPRINT_SEASON. Null only when the object cannot be built.
     */
    private static JSONObject noSprints(int year) {
        try {
            JSONObject table = new JSONObject()
                    .put("season", String.valueOf(year))
                    .put("Races", new JSONArray());
            JSONObject data = new JSONObject()
                    .put("total", "0")
                    .put("RaceTable", table);

            return new JSONObject().put("MRData", data);
        } catch (JSONException error) {
            Log.w(TAG, "Cannot build the empty sprint answer", error);
            return null;
        }
    }

    static void driverSprint(int year, String driverId, Callback callback) {
        if (year < FIRST_SPRINT_SEASON) {
            callback.onResult(noSprints(year));
            return;
        }

        fromOurDatabase(year, standingsRepository.Kind.DRIVERS, "Sprints",
                seasonSprintsFirebase::load,
                sprints -> seasonRacesCut.driverSprint(sprints, year, driverId),
                callback,
                () -> get("https://api.jolpi.ca/ergast/f1/" + year + "/drivers/" + driverId
                        + "/sprint/?format=json&limit=100", 1, callback));
    }

    static void constructorSprint(int year, String constructorId, Callback callback) {
        if (year < FIRST_SPRINT_SEASON) {
            callback.onResult(noSprints(year));
            return;
        }

        fromOurDatabase(year, standingsRepository.Kind.CONSTRUCTORS, "Sprints",
                seasonSprintsFirebase::load,
                sprints -> seasonRacesCut.teamSprint(sprints, year, constructorId),
                callback,
                () -> get("https://api.jolpi.ca/ergast/f1/" + year + "/constructors/" + constructorId
                        + "/sprint/?format=json&limit=100", 1, callback));
    }

    static void driverCircuits(String driverId, Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/drivers/" + driverId
                + "/circuits/?format=json&limit=100", 0, callback);
    }

    static void constructorCircuits(String constructorId, Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/constructors/" + constructorId
                + "/circuits/?format=json&limit=100", 0, callback);
    }

    static void nextRace(Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/current/next/?format=json", 0, callback);
    }

    static void circuitDriverResults(String circuitId, String driverId, Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/circuits/" + circuitId + "/drivers/" + driverId
                + "/results/?format=json&limit=100", 1, callback);
    }

    static void circuitDriverQualifying(String circuitId, String driverId, Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/circuits/" + circuitId + "/drivers/" + driverId
                + "/qualifying/?format=json&limit=100", 1, callback);
    }

    static void circuitConstructorResults(String circuitId, String constructorId, Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/circuits/" + circuitId + "/constructors/" + constructorId
                + "/results/?format=json&limit=100", 1, callback);
    }

    static void circuitConstructorQualifying(String circuitId, String constructorId, Callback callback) {
        get("https://api.jolpi.ca/ergast/f1/circuits/" + circuitId + "/constructors/" + constructorId
                + "/qualifying/?format=json&limit=100", 1, callback);
    }


    /** The line of the driver in the standings of one season, or null. */
    static JSONObject driverEntry(JSONObject response, String code, String given, String family) {
        try {
            JSONArray lists = response
                    .getJSONObject("MRData")
                    .getJSONObject("StandingsTable")
                    .optJSONArray("StandingsLists");

            if (lists == null) {
                return null;
            }

            for (int i = 0; i < lists.length(); i++) {
                JSONArray entries = lists.getJSONObject(i).optJSONArray("DriverStandings");

                if (entries == null) {
                    continue;
                }

                for (int j = 0; j < entries.length(); j++) {
                    JSONObject entry = entries.getJSONObject(j);
                    JSONObject driver = entry.optJSONObject("Driver");

                    if (driver != null && isDriver(driver, code, given, family)) {
                        return entry;
                    }
                }
            }
        } catch (JSONException error) {
            Log.w(TAG, "Unexpected standings response", error);
        }

        return null;
    }

    /** The team the driver raced for most that season; without the results, the last one of the list. */
    static JSONObject mainConstructor(JSONArray constructors, JSONObject results) {
        JSONObject best = constructors.optJSONObject(constructors.length() - 1);

        if (results == null) {
            return best;
        }

        Map<String, Integer> races = new HashMap<>();

        try {
            JSONArray list = results
                    .getJSONObject("MRData")
                    .getJSONObject("RaceTable")
                    .optJSONArray("Races");

            if (list != null) {
                for (int i = 0; i < list.length(); i++) {
                    JSONArray rows = list.getJSONObject(i).optJSONArray("Results");

                    if (rows == null || rows.length() == 0) {
                        continue;
                    }

                    JSONObject constructor = rows.getJSONObject(0).optJSONObject("Constructor");

                    if (constructor == null) {
                        continue;
                    }

                    String id = constructor.optString("constructorId");
                    Integer known = races.get(id);

                    races.put(id, known == null ? 1 : known + 1);
                }
            }
        } catch (JSONException error) {
            return best;
        }

        int top = -1;

        for (int i = 0; i < constructors.length(); i++) {
            JSONObject constructor = constructors.optJSONObject(i);

            if (constructor == null) {
                continue;
            }

            Integer count = races.get(constructor.optString("constructorId"));
            int value = count == null ? 0 : count;

            if (value >= top) {
                top = value;
                best = constructor;
            }
        }

        return best;
    }
}
