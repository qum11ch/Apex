package com.example.f1app;

import static com.example.f1app.MainActivity.getStringByName;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.android.volley.Request;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** Under the countdown: last year's winner and pole, the circuit with laps, the race forecast. */
final class futureHeaderInfo {

    private static final String DASH = "\u2014";
    private static final String BASE = "https://api.jolpi.ca/ergast/f1/";

    private futureHeaderInfo() {
    }

    static void bindWeather(View root, sessionWeather weather) {
        View plate = root.findViewById(R.id.infoForecast);

        if (weather == null) {
            plate.setOnClickListener(null);
            plate.setVisibility(View.GONE);
            return;
        }

        Context context = root.getContext();
        String rain = weather.rain == null ? "" : weather.rain;

        if (rain.endsWith("%")) {
            rain = context.getString(R.string.forecast_precip, rain);
        }

        ((TextView) root.findViewById(R.id.infoForecastValue))
                .setText(weather.temp + ", " + rain + ", " + weather.wind);

        ImageView icon = root.findViewById(R.id.infoForecastIcon);
        icon.setImageResource(weather.icon);
        icon.setColorFilter(Color.WHITE);

        plate.setOnClickListener(v -> weatherSheet.show(
                context, context.getString(getStringByName("race_event_text")), weather));
        plate.setVisibility(View.VISIBLE);
    }

    static void loadHistory(View root, String season, String circuitId) {
        Context context = root.getContext();

        int res = circuitId == null ? 0 : getStringByName(circuitId + "_text");
        final String circuit = res != 0 ? context.getString(res) : "";
        setSubtitle(context, root, circuit, 0);

        setCard(root, R.id.infoWinnerValue, R.id.infoWinnerSub, DASH, "");
        setCard(root, R.id.infoPoleValue, R.id.infoPoleSub, DASH, "");

        final int previous;

        try {
            previous = Integer.parseInt(season) - 1;
        } catch (RuntimeException error) {
            return;
        }

        if (circuitId == null) {
            return;
        }

        ((TextView) root.findViewById(R.id.infoWinnerCaption))
                .setText(context.getString(R.string.info_winner_prev, String.valueOf(previous)));
        ((TextView) root.findViewById(R.id.infoPoleCaption))
                .setText(context.getString(R.string.info_pole_prev, String.valueOf(previous)));

        final Context app = context.getApplicationContext();

        // the past season never changes: a saved answer is shown at once, no request at all
        prevYearSummary.Summary cached = prevYearSummary.cached(app, previous, circuitId);

        if (cached != null) {
            showWinner(root, cached);
            showPole(root, cached);
            setSubtitle(context, root, circuit, cached.laps);
            return;
        }

        final prevYearSummary.Summary found = new prevYearSummary.Summary();
        final String base = BASE + previous + "/circuits/" + circuitId;

        // the pole: our database first, Jolpica only when the node has no pole with a time
        prevYearSummary.loadPole(String.valueOf(previous), circuitId, pole -> {
            if (pole != null) {
                found.poleDriver = pole.poleDriver;
                found.poleTeam = pole.poleTeam;
                found.poleTime = pole.poleTime;
                showPole(root, found);
                prevYearSummary.store(app, previous, circuitId, found);
            } else {
                loadPoleFromJolpica(root, base, found, app, previous, circuitId);
            }
        });

        // the winner and the laps: our own database first (the winner does not need a finish
        // time, so a protocol with gaps is good enough here), Jolpica when it has nothing
        raceSessionFirebase.loadForCircuit(String.valueOf(previous), circuitId, false, ours -> {
            JSONObject winner = ours == null ? null : firstWinner(ours.races);

            if (!useWinner(winner, root, context, circuit, app, previous, circuitId, found)) {
                loadWinnerFromJolpica(root, context, circuit, base, found, app, previous, circuitId);
            }
        });
    }

    /** The first line (the winner) of the first race on the circuit; null when there is none. */
    private static JSONObject firstWinner(List<JSONArray> races) {
        for (JSONArray results : races) {
            JSONObject winner = results == null ? null : results.optJSONObject(0);

            if (winner != null) {
                return winner;
            }
        }

        return null;
    }

    /** Shows and saves the winner; false when the line has no driver (the caller asks Jolpica). */
    private static boolean useWinner(JSONObject winner, View root, Context context, String circuit,
                                     Context app, int previous, String circuitId,
                                     prevYearSummary.Summary found) {
        JSONObject driver = winner == null ? null : winner.optJSONObject("Driver");

        if (driver == null) {
            return false;
        }

        JSONObject constructor = winner.optJSONObject("Constructor");

        found.winnerDriver = driver.optString("familyName", "");
        found.winnerTeam = constructor == null ? "" : constructor.optString("name");
        found.laps = winner.optInt("laps");

        showWinner(root, found);
        setSubtitle(context, root, circuit, found.laps);
        prevYearSummary.store(app, previous, circuitId, found);
        return true;
    }

    private static void loadWinnerFromJolpica(View root, Context context, String circuit,
                                              String base, prevYearSummary.Summary found,
                                              Context app, int previous, String circuitId) {
        apiQueue.get().add(new cachedJsonRequest(Request.Method.GET,
                base + "/results/1/?format=json", null,
                response -> useWinner(firstOf(response, "Results"), root, context, circuit,
                        app, previous, circuitId, found),
                error -> {
                }));
    }

    private static void loadPoleFromJolpica(View root, String base, prevYearSummary.Summary found,
                                            Context app, int previous, String circuitId) {
        apiQueue.get().add(new cachedJsonRequest(Request.Method.GET,
                base + "/qualifying/?format=json", null,
                response -> {
                    JSONObject pole = poleOf(response);
                    JSONObject driver = pole == null ? null : pole.optJSONObject("Driver");

                    if (driver == null) {
                        return;
                    }

                    JSONObject constructor = pole.optJSONObject("Constructor");

                    found.poleDriver = driver.optString("familyName", "");
                    found.poleTeam = constructor == null ? "" : constructor.optString("name");
                    found.poleTime = prevYearSummary.bestTime(
                            pole.optString("Q1"), pole.optString("Q2"), pole.optString("Q3"));

                    showPole(root, found);
                    prevYearSummary.store(app, previous, circuitId, found);
                },
                error -> {
                }));
    }

    private static void showWinner(View root, prevYearSummary.Summary summary) {
        setCard(root, R.id.infoWinnerValue, R.id.infoWinnerSub,
                summary.winnerDriver.isEmpty() ? DASH : summary.winnerDriver,
                summary.winnerTeam);
    }

    /** No time: the name only, the second line is hidden. */
    private static void showPole(View root, prevYearSummary.Summary summary) {
        setCard(root, R.id.infoPoleValue, R.id.infoPoleSub,
                summary.poleDriver.isEmpty() ? DASH : summary.poleDriver,
                summary.poleTime);
    }

    private static JSONObject firstOf(JSONObject response, String listName) {
        JSONObject race = firstRace(response);
        JSONArray list = race == null ? null : race.optJSONArray(listName);
        return list == null ? null : list.optJSONObject(0);
    }

    private static JSONObject poleOf(JSONObject response) {
        JSONObject race = firstRace(response);
        JSONArray list = race == null ? null : race.optJSONArray("QualifyingResults");

        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);

            if (o != null && "1".equals(o.optString("position"))) {
                return o;
            }
        }

        return null;
    }

    private static JSONObject firstRace(JSONObject response) {
        JSONObject data = response.optJSONObject("MRData");
        JSONObject table = data == null ? null : data.optJSONObject("RaceTable");
        JSONArray races = table == null ? null : table.optJSONArray("Races");
        return races == null || races.length() == 0 ? null : races.optJSONObject(0);
    }

    private static void setCard(View root, int valueId, int subId, String value, String sub) {
        ((TextView) root.findViewById(valueId)).setText(value);

        TextView subView = root.findViewById(subId);
        subView.setText(sub);
        subView.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static void setSubtitle(Context context, View root, String circuit, int laps) {
        String lapsText = laps > 0 ? context.getString(R.string.race_laps_total, laps) : "";
        String line = circuit.isEmpty() ? lapsText
                : lapsText.isEmpty() ? circuit : circuit + " \u00B7 " + lapsText;

        TextView view = root.findViewById(R.id.infoSubtitle);
        view.setText(line);
        view.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
    }
}
