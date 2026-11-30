package com.example.f1app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** What the home-screen widgets draw: a small copy of the data the app already loads. */
final class widgetSnapshot {

    static final class Session {
        String key = "";
        long start;
        long end;
        String icon = "";   // name of the drawable: ids change with every build
        String temp = "";
        String rain = "";
        boolean wet;
        boolean measured;

        boolean hasWeather() {
            return !temp.isEmpty();
        }

        int iconRes(Context context) {
            return icon.isEmpty() ? 0 : context.getResources()
                    .getIdentifier(icon, "drawable", context.getPackageName());
        }
    }

    static final class Standing {
        int position;
        String label = "";          // driver code or team name
        String points = "";
        String constructorId = "";
        String color = "";
        String givenName = "";
        String familyName = "";
        String teamName = "";
        String wins = "";
        String lineup = "";         // the family names of the drivers of a team: "Antonelli · Russell"
    }

    String season = "";
    String raceName = "";           // key under schedule/season/<season>; empty when no race is left
    String circuitId = "";
    long updatedAt;
    long weatherAt;
    long standingsAt;
    static final int VERSION = 3;

    int standingsRound;
    int round;
    int totalRounds;
    String location = "";
    String country = "";
    int laps;
    double lengthKm;
    int turns;
    double recordSeconds;
    String recordDriver = "";
    int recordYear;

    void copyCircuitFrom(widgetSnapshot other) {
        location = other.location;
        country = other.country;
        laps = other.laps;
        lengthKm = other.lengthKm;
        turns = other.turns;
        recordSeconds = other.recordSeconds;
        recordDriver = other.recordDriver;
        recordYear = other.recordYear;
    }

    final List<Session> sessions = new ArrayList<>();
    final List<Standing> drivers = new ArrayList<>();
    final List<Standing> teams = new ArrayList<>();

    String toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("v", VERSION);
            o.put("season", season);
            o.put("raceName", raceName);
            o.put("circuitId", circuitId);
            o.put("updatedAt", updatedAt);
            o.put("weatherAt", weatherAt);
            o.put("standingsRound", standingsRound);
            o.put("standingsAt", standingsAt);
            o.put("round", round);
            o.put("totalRounds", totalRounds);
            o.put("location", location);
            o.put("country", country);
            o.put("laps", laps);
            o.put("lengthKm", lengthKm);
            o.put("turns", turns);
            o.put("recordSeconds", recordSeconds);
            o.put("recordDriver", recordDriver);
            o.put("recordYear", recordYear);

            JSONArray s = new JSONArray();
            for (Session x : sessions) {
                JSONObject j = new JSONObject();
                j.put("key", x.key);
                j.put("start", x.start);
                j.put("end", x.end);
                j.put("icon", x.icon);
                j.put("temp", x.temp);
                j.put("rain", x.rain);
                j.put("wet", x.wet);
                j.put("measured", x.measured);
                s.put(j);
            }
            o.put("sessions", s);
            o.put("drivers", standings(drivers));
            o.put("teams", standings(teams));
            return o.toString();
        } catch (JSONException error) {
            return "{}";
        }
    }

    private static JSONArray standings(List<Standing> list) throws JSONException {
        JSONArray a = new JSONArray();
        for (Standing x : list) {
            JSONObject j = new JSONObject();
            j.put("position", x.position);
            j.put("label", x.label);
            j.put("points", x.points);
            j.put("constructorId", x.constructorId);
            j.put("givenName", x.givenName);
            j.put("familyName", x.familyName);
            j.put("color", x.color);
            j.put("teamName", x.teamName);
            j.put("wins", x.wins);
            j.put("lineup", x.lineup);
            a.put(j);
        }
        return a;
    }

    /** Null when the text is damaged or written by another version. */
    static widgetSnapshot fromJson(String raw) {
        try {
            JSONObject o = new JSONObject(raw);

            if (o.optInt("v", 0) != VERSION) {
                return null;
            }

            widgetSnapshot r = new widgetSnapshot();
            r.season = o.optString("season", "");
            r.raceName = o.optString("raceName", "");
            r.circuitId = o.optString("circuitId", "");
            r.updatedAt = o.optLong("updatedAt", 0);
            r.weatherAt = o.optLong("weatherAt", 0);
            r.standingsRound = o.optInt("standingsRound", 0);
            r.standingsAt = o.optLong("standingsAt", 0);
            r.round = o.optInt("round", 0);
            r.totalRounds = o.optInt("totalRounds", 0);
            r.location = o.optString("location", "");
            r.country = o.optString("country", "");
            r.laps = o.optInt("laps", 0);
            r.lengthKm = o.optDouble("lengthKm", 0);
            r.turns = o.optInt("turns", 0);
            r.recordSeconds = o.optDouble("recordSeconds", 0);
            r.recordDriver = o.optString("recordDriver", "");
            r.recordYear = o.optInt("recordYear", 0);

            JSONArray s = o.optJSONArray("sessions");
            for (int i = 0; s != null && i < s.length(); i++) {
                JSONObject j = s.getJSONObject(i);
                Session x = new Session();
                x.key = j.optString("key", "");
                x.start = j.optLong("start", 0);
                x.end = j.optLong("end", 0);
                x.icon = j.optString("icon", "");
                x.temp = j.optString("temp", "");
                x.rain = j.optString("rain", "");
                x.wet = j.optBoolean("wet", false);
                x.measured = j.optBoolean("measured", false);
                r.sessions.add(x);
            }

            read(o.optJSONArray("drivers"), r.drivers);
            read(o.optJSONArray("teams"), r.teams);
            return r;
        } catch (JSONException error) {
            return null;
        }
    }

    private static void read(JSONArray a, List<Standing> out) throws JSONException {
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject j = a.getJSONObject(i);
            Standing x = new Standing();
            x.position = j.optInt("position", i + 1);
            x.label = j.optString("label", "");
            x.points = j.optString("points", "");
            x.teamName = j.optString("teamName", "");
            x.constructorId = j.optString("constructorId", "");
            x.color = j.optString("color", "");
            x.givenName = j.optString("givenName", "");
            x.familyName = j.optString("familyName", "");
            x.wins = j.optString("wins", "");
            x.lineup = j.optString("lineup", "");
            out.add(x);
        }
    }
}