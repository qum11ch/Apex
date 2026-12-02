package com.example.f1app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class neuroPredictionInfoSheet extends rulesBaseSheet {

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle state) {

        LinearLayout root = start(
                getString(R.string.neuro_design_about),
                getString(R.string.neuro_rules_lead)
        );

        section(R.string.neuro_design_capabilities, R.string.neuro_design_capabilities_body);
        section(R.string.neuro_design_round, R.string.neuro_design_round_body);
        section(R.string.neuro_design_major, R.string.neuro_design_major_body);
        section(R.string.neuro_design_final, R.string.neuro_design_final_body);
        section(R.string.neuro_design_factors, R.string.neuro_design_factors_body);

        done(() -> { });
        return root;
    }
}
