package com.example.f1app;

import static com.example.f1app.MainActivity.getStringByName;

import android.content.Context;
import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.facebook.shimmer.ShimmerFrameLayout;

/**
 * The podium of the race page: dark-glass cards plus the facts of the race.
 *
 * While the podium, the pole, the fastest lap and the other facts are loading, one shimmer takes
 * the place of the whole block. It starts with showBasics (the race is not canceled) and stops when
 * the summary has arrived, when it has not (the cards then keep the photos and the codes), or
 * after LOADING_LIMIT_MS.
 */
final class racePodiumBlock {

    private static final long LOADING_LIMIT_MS = 8000L;

    private final Context context;
    private final podiumCards cards;
    private final LinearLayout podiumRow;
    private final ShimmerFrameLayout shimmer;
    private final View facts, tilePole, tileFastest, tileClimber, tileRetired;
    private final TextView factPole, factFastest, factClimber, factRetired, subtitle;
    private final View tileWeather;
    private final TextView factWeather;
    private final android.widget.ImageView factWeatherIcon;

    private String boundKey = "";
    private int token = 0;
    private loadingGate gate;

    private String circuit = "";
    private int laps;

    racePodiumBlock(View root) {
        context = root.getContext();
        podiumRow = root.findViewById(R.id.podiumRow);
        cards = new podiumCards(podiumRow, false, true);

        ViewGroup parent = (ViewGroup) podiumRow.getParent();
        shimmer = (ShimmerFrameLayout) LayoutInflater.from(context)
                .inflate(R.layout.shimmer_race_podium, parent, false);
        parent.addView(shimmer, parent.indexOfChild(podiumRow));

        subtitle = root.findViewById(R.id.podiumSubtitle);
        facts = root.findViewById(R.id.raceFacts);
        tilePole = root.findViewById(R.id.tilePole);
        tileFastest = root.findViewById(R.id.tileFastest);
        tileClimber = root.findViewById(R.id.tileClimber);
        tileRetired = root.findViewById(R.id.tileRetired);
        factPole = root.findViewById(R.id.factPole);
        factFastest = root.findViewById(R.id.factFastest);
        factClimber = root.findViewById(R.id.factClimber);
        factRetired = root.findViewById(R.id.factRetired);
        tileWeather = root.findViewById(R.id.tileWeather);
        factWeather = root.findViewById(R.id.factWeather);
        factWeatherIcon = root.findViewById(R.id.factWeatherIcon);
    }

    void setRaceWeather(sessionWeather weather) {
        if (weather == null) {
            tileWeather.setVisibility(View.GONE);
            return;
        }

        StringBuilder text = new StringBuilder(weather.temp);

        if (!Double.isNaN(weather.humidity)) {
            text.append(", ").append(Math.round(weather.humidity)).append("%");
        }

        text.append(", ").append(weather.rain).append(", ").append(weather.wind);

        factWeather.setText(text);
        factWeatherIcon.setImageResource(weather.icon);
        factWeatherIcon.setColorFilter(Color.WHITE);
        tileWeather.setOnClickListener(v -> weatherSheet.show(
                context, context.getString(getStringByName("race_event_text")), weather));
        tileWeather.setVisibility(View.VISIBLE);
        facts.setVisibility(View.VISIBLE);
    }

    void setCircuit(String name) {
        circuit = name == null ? "" : name;
        refreshSubtitle();
    }

    private void refreshSubtitle() {
        String lapsText = laps > 0 ? context.getString(R.string.race_laps_total, laps) : "";
        String line = circuit.isEmpty() ? lapsText
                : lapsText.isEmpty() ? circuit : circuit + " \u00B7 " + lapsText;

        subtitle.setText(line);
        subtitle.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
    }

    void showBasics(String season, String... codes) {
        cards.showBasics(season, codes);
        startLoading();
    }

    // ---------- the shimmer of the block ----------

    private void startLoading() {
        if (gate != null) {
            return;
        }

        podiumRow.setVisibility(View.GONE);
        shimmer.setVisibility(View.VISIBLE);
        shimmer.startShimmer();
        gate = new loadingGate(1, LOADING_LIMIT_MS, this::stopLoading);
    }

    private void stopLoading() {
        shimmer.stopShimmer();
        shimmer.setVisibility(View.GONE);
        podiumRow.setVisibility(View.VISIBLE);
    }

    /** The answer of the summary is in (or it is not coming): the shimmer gives way to the block. */
    private void finishLoading() {
        if (gate != null) {
            gate.part();
        }
    }

    void bind(String season, String round, String first, String second, String third) {
        String key = season + "|" + round + "|" + first + "|" + second + "|" + third;

        if (key.equals(boundKey)) {
            return;
        }

        boundKey = key;
        final int mine = ++token;

        cards.showBasics(season, first, second, third);
        facts.setVisibility(View.GONE);
        laps = 0;
        refreshSubtitle();

        raceSummary.load(season, round, summary -> {
            if (mine != token) {
                return;
            }

            finishLoading();

            if (summary != null) {
                apply(summary);
            }
        });
    }

    private void apply(raceSummary s) {
        cards.show(s.podium);

        laps = s.laps;
        refreshSubtitle();

        boolean any = false;

        // no pole time: the tile shows the name only, there is no dash under it
        any |= fill(tilePole, factPole, s.pole, s.poleTime);
        any |= fill(tileFastest, factFastest, s.fastest, s.fastestTime);
        any |= fill(tileClimber, factClimber, s.climber, s.climberRoute);

        if (s.total > 0) {
            fill(tileRetired, factRetired,
                    context.getString(R.string.fact_retired_value, s.retired, s.total),
                    context.getString(R.string.fact_retired_sub));
            any = true;
        } else {
            tileRetired.setVisibility(View.GONE);
        }

        facts.setVisibility(any ? View.VISIBLE : View.GONE);
    }

    private boolean fill(View tile, TextView value, String main, String detail) {
        if (main == null || main.isEmpty()) {
            tile.setVisibility(View.INVISIBLE);
            return false;
        }

        SpannableStringBuilder text = new SpannableStringBuilder(main);

        if (detail != null && !detail.isEmpty()) {
            int start = text.length();
            text.append("\n").append(detail);
            text.setSpan(new RelativeSizeSpan(0.8f), start, text.length(), 0);
            text.setSpan(new ForegroundColorSpan(Color.parseColor("#B3FFFFFF")),
                    start, text.length(), 0);
        }

        value.setText(text);
        tile.setVisibility(View.VISIBLE);
        return true;
    }
}
