package com.example.f1app;

import static com.example.f1app.MainActivity.getStringByName;

import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import com.android.volley.Request;
import com.facebook.shimmer.ShimmerFrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * Under the countdown: last year's winner and pole, the circuit with laps, the race forecast.
 *
 * Until the timer has its first number and the winner, the pole and the forecast have answered
 * (an answer without data counts too), one shimmer lies over the timer and the cards. After
 * SHIMMER_LIMIT_MS it goes away whatever is still missing.
 */
final class futureHeaderInfo {

    private static final String DASH = "\u2014";
    private static final String BASE = "https://api.jolpi.ca/ergast/f1/";
    private static final long SHIMMER_LIMIT_MS = 6000L;

    private futureHeaderInfo() {
    }

    /** One answer of the block; it counts once, however often it is reported. */
    private static final class Part {
        private final loadingGate gate;
        private boolean fired;

        Part(loadingGate gate) {
            this.gate = gate;
        }

        void fire() {
            if (fired) {
                return;
            }

            fired = true;

            if (gate != null) {
                gate.part();
            }
        }
    }

    /** The placeholder over the timer and the cards; null when the layout has no such block. */
    private static loadingGate startShimmer(View root) {
        View timers = root.findViewById(R.id.timer_numbers);
        View info = root.findViewById(R.id.weekendInfo);

        if (timers == null || info == null || !(timers.getParent() instanceof ViewGroup)) {
            return null;
        }

        final ViewGroup parent = (ViewGroup) timers.getParent();
        final ShimmerFrameLayout shimmer = (ShimmerFrameLayout) LayoutInflater
                .from(root.getContext()).inflate(R.layout.shimmer_future_header, parent, false);

        parent.addView(shimmer);
        timers.setVisibility(View.INVISIBLE);
        info.setVisibility(View.INVISIBLE);
        shimmer.startShimmer();

        // the winner, the pole, the first number of the timer, the forecast
        return new loadingGate(4, SHIMMER_LIMIT_MS, () -> {
            shimmer.stopShimmer();
            parent.removeView(shimmer);
            timers.setVisibility(View.VISIBLE);
            info.setVisibility(View.VISIBLE);
        });
    }

    /** The timer is set by the fragment: its first text counts as an answer. */
    private static void watchCountdown(View root, Part part) {
        final TextView days = root.findViewById(R.id.days_countdown);

        if (days == null || days.length() > 0) {
            part.fire();
            return;
        }

        days.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s.length() > 0) {
                    days.removeTextChangedListener(this);
                    part.fire();
                }
            }
        });
    }

    private static void fireWeather(View root) {
        Object tag = root.getTag(R.id.futureHeaderShimmer);

        if (tag instanceof Part) {
            ((Part) tag).fire();
        }
    }

    static void bindWeather(View root, sessionWeather weather) {
        // the forecast may come before loadHistory has started the shimmer
        root.setTag(R.id.infoForecast, Boolean.TRUE);

        View plate = root.findViewById(R.id.infoForecast);

        if (weather == null) {
            plate.setOnClickListener(null);
            plate.setVisibility(View.GONE);
            fireWeather(root);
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
        fireWeather(root);
    }

    static void loadHistory(View root, String season, String circuitId) {
        Context context = root.getContext();

        final loadingGate gate = startShimmer(root);
        final Part winnerPart = new Part(gate);
        final Part polePart = new Part(gate);
        final Part weatherPart = new Part(gate);
        final Part countdownPart = new Part(gate);

        root.setTag(R.id.futureHeaderShimmer, weatherPart);

        if (Boolean.TRUE.equals(root.getTag(R.id.infoForecast))) {
            weatherPart.fire();
        }

        watchCountdown(root, countdownPart);

        int res = circuitId == null ? 0 : getStringByName(circuitId + "_text");
        final String circuit = res != 0 ? context.getString(res) : "";
        setSubtitle(context, root, circuit, 0);

        setCard(root, R.id.infoWinnerValue, R.id.infoWinnerSub, DASH, "");
        setCard(root, R.id.infoPoleValue, R.id.infoPoleSub, DASH, "");

        final int previous;

        try {
            previous = Integer.parseInt(season) - 1;
        } catch (RuntimeException error) {
            winnerPart.fire();
            polePart.fire();
            return;
        }

        if (circuitId == null) {
            winnerPart.fire();
            polePart.fire();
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
            winnerPart.fire();
            polePart.fire();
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
                polePart.fire();
            } else {
                loadPoleFromJolpica(root, base, found, app, previous, circuitId, polePart);
            }
        });

        // the winner and the laps: our own database first (the winner does not need a finish
        // time, so a protocol with gaps is good enough here), Jolpica when it has nothing
        raceSessionFirebase.loadForCircuit(String.valueOf(previous), circuitId, false, ours -> {
            JSONObject winner = ours == null ? null : firstWinner(ours.races);

            if (useWinner(winner, root, context, circuit, app, previous, circuitId, found)) {
                winnerPart.fire();
            } else {
                loadWinnerFromJolpica(root, context, circuit, base, found, app, previous,
                        circuitId, winnerPart);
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
                                              Context app, int previous, String circuitId,
                                              Part part) {
        apiQueue.get().add(new cachedJsonRequest(Request.Method.GET,
                base + "/results/1/?format=json", null,
                response -> {
                    useWinner(firstOf(response, "Results"), root, context, circuit,
                            app, previous, circuitId, found);
                    part.fire();
                },
                error -> part.fire()));
    }

    private static void loadPoleFromJolpica(View root, String base, prevYearSummary.Summary found,
                                            Context app, int previous, String circuitId,
                                            Part part) {
        apiQueue.get().add(new cachedJsonRequest(Request.Method.GET,
                base + "/qualifying/?format=json", null,
                response -> {
                    JSONObject pole = poleOf(response);
                    JSONObject driver = pole == null ? null : pole.optJSONObject("Driver");

                    if (driver == null) {
                        part.fire();
                        return;
                    }

                    JSONObject constructor = pole.optJSONObject("Constructor");

                    found.poleDriver = driver.optString("familyName", "");
                    found.poleTeam = constructor == null ? "" : constructor.optString("name");
                    found.poleTime = prevYearSummary.bestTime(
                            pole.optString("Q1"), pole.optString("Q2"), pole.optString("Q3"));

                    showPole(root, found);
                    prevYearSummary.store(app, previous, circuitId, found);
                    part.fire();
                },
                error -> part.fire()));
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
