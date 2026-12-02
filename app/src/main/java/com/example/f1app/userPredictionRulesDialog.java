package com.example.f1app;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class userPredictionRulesDialog extends rulesBaseSheet {

    static final String PREFS = "user_prediction_rules";
    static final String SEEN = "rules_seen";

    public static final String TAG =
            "user_prediction_rules_dialog";

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle state) {

        LinearLayout root = start(
                getString(R.string.pred_rules_plain_title),
                getString(R.string.pred_rules_plain_intro)
        );

        steps(
                R.string.pred_rules_steps_title,
                R.string.pred_rules_step_1,
                R.string.pred_rules_step_2,
                R.string.pred_rules_step_3
        );

        section(R.string.pred_rules_plain_deadline_title,
                R.string.pred_rules_plain_deadline_body);

        LinearLayout points = sectionCard(
                R.string.pred_rules_plain_points_title,
                R.string.pred_rules_plain_points_body);
        fact(points, getString(R.string.pred_rules_row_correct), "100%", 14);
        fact(points, getString(R.string.pred_rules_row_tie), "50%", 8);
        fact(points, getString(R.string.pred_rules_row_wrong), "0", 8);

        section(R.string.pred_rules_plain_tie_title,
                R.string.pred_rules_plain_tie_body);
        section(R.string.pred_rules_plain_weekend_title,
                R.string.pred_rules_plain_weekend_body);
        section(R.string.pred_rules_plain_results_title,
                R.string.pred_rules_plain_results_body);
        section(R.string.pred_rules_plain_stats_title,
                R.string.pred_rules_plain_stats_body);
        section(R.string.pred_rules_stats_method_title,
                R.string.pred_rules_stats_method_body);

        done(() -> requireContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(SEEN, true)
                .apply());

        return root;
    }
}
