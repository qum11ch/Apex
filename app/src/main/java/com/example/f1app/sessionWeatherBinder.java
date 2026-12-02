package com.example.f1app;

import static com.example.f1app.MainActivity.getStringByName;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.transition.TransitionManager;

/** The compact weather card under the summary strip of a results tab. */
final class sessionWeatherBinder {

    private sessionWeatherBinder() {
    }

    static void bind(Fragment fragment, View card, String sessionKey) {
        Bundle args = fragment.getArguments();

        if (card == null || args == null) {
            return;
        }

        String season = args.getString("season");
        String raceName = args.getString("raceName");

        if (season == null || raceName == null) {
            return;
        }

        weatherCache.load(fragment.requireContext(), season, raceName, (byKey, note) -> {
            if (!fragment.isAdded() || fragment.getView() == null) {
                return;
            }

            sessionWeather weather = byKey.get(sessionKey);

            if (weather == null) {
                card.setVisibility(View.GONE);
                return;
            }

            show(fragment, card, sessionKey, weather);
        });
    }

    private static void show(Fragment fragment, View card, String sessionKey, sessionWeather w) {
        ((ImageView) card.findViewById(R.id.weatherIcon)).setImageResource(w.icon);

        String condition = w.condition == null || w.condition.isEmpty() ? w.rain : w.condition;
        ((TextView) card.findViewById(R.id.weatherCondition)).setText(condition);

        StringBuilder metrics = new StringBuilder(w.temp.endsWith("\u00B0") ? w.temp + "C" : w.temp);

        if (!Double.isNaN(w.humidity)) {
            metrics.append("  \u00B7  ").append(Math.round(w.humidity)).append("%");
        }

        if (w.wind != null && !w.wind.isEmpty()) {
            metrics.append("  \u00B7  ").append(w.wind);
        }

        ((TextView) card.findViewById(R.id.weatherMetrics)).setText(metrics);
        card.setContentDescription(condition + ", " + metrics);

        String title = fragment.getString(getStringByName(sessionKey + "_text"));
        card.setOnClickListener(v -> {
            if (fragment.isAdded()) {
                weatherSheet.show(fragment.requireActivity(), title, w);
            }
        });

        // the card appears smoothly and pushes the table down
        TransitionManager.beginDelayedTransition((ViewGroup) card.getParent());
        card.setVisibility(View.VISIBLE);
    }
}