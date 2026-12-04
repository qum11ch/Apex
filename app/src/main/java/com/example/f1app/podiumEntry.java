package com.example.f1app;

import org.json.JSONObject;

final class podiumEntry {
    final String code, surname, teamId, team, gap;

    private podiumEntry(String code, String surname, String teamId, String team, String gap) {
        this.code = code;
        this.surname = surname;
        this.teamId = teamId;
        this.team = team;
        this.gap = gap;
    }

    static podiumEntry from(JSONObject result) {
        JSONObject driver = result.optJSONObject("Driver");
        JSONObject constructor = result.optJSONObject("Constructor");
        JSONObject time = result.optJSONObject("Time");

        return new podiumEntry(
                driver == null ? "" : driver.optString("code"),
                driver == null ? "" : driver.optString("familyName"),
                constructor == null ? "" : constructor.optString("constructorId"),
                constructor == null ? "" : constructor.optString("name"),
                gap(time, result.optString("status")));
    }

    /**
     * The finish time when there is one; otherwise the status ("+1 Lap", "Engine"). A plain
     * "Finished" says nothing about the gap, so it is shown as no gap at all.
     */
    static String gap(JSONObject time, String status) {
        if (time != null) {
            return time.optString("time");
        }

        return "Finished".equalsIgnoreCase(status.trim()) ? "" : status;
    }
}
