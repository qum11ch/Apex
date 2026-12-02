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

        String base = BASE + previous + "/circuits/" + circuitId;

        apiQueue.get().add(new cachedJsonRequest(Request.Method.GET,
                base + "/results/1/?format=json", null,
                response -> {
                    JSONObject winner = firstOf(response, "Results");
                    JSONObject driver = winner == null ? null : winner.optJSONObject("Driver");

                    if (driver == null) {
                        return;
                    }

                    JSONObject constructor = winner.optJSONObject("Constructor");
                    setCard(root, R.id.infoWinnerValue, R.id.infoWinnerSub,
                            driver.optString("familyName", DASH),
                            constructor == null ? "" : constructor.optString("name"));
                    setSubtitle(context, root, circuit, winner.optInt("laps"));
                },
                error -> {
                }));

        apiQueue.get().add(new cachedJsonRequest(Request.Method.GET,
                base + "/qualifying/?format=json", null,
                response -> {
                    JSONObject pole = poleOf(response);
                    JSONObject driver = pole == null ? null : pole.optJSONObject("Driver");

                    if (driver == null) {
                        return;
                    }

                    String time = pole.optString("Q3");

                    if (time.isEmpty()) time = pole.optString("Q2");
                    if (time.isEmpty()) time = pole.optString("Q1");

                    setCard(root, R.id.infoPoleValue, R.id.infoPoleSub,
                            driver.optString("familyName", DASH), time);
                },
                error -> {
                }));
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