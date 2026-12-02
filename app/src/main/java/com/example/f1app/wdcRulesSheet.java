package com.example.f1app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class wdcRulesSheet extends rulesBaseSheet {

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle state) {

        LinearLayout root = start(
                getString(R.string.wdc_rules_title),
                getString(R.string.wdc_rules_lead)
        );

        section(R.string.wdc_rules_overview, R.string.winner_wdc_info_text);
        section(R.string.wdc_rules_places, R.string.wdc_rules_places_body);
        section(R.string.wdc_rules_model, R.string.wdc_rules_model_body);

        done(() -> { });
        return root;
    }
}
