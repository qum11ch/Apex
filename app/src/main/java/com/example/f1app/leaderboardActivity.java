package com.example.f1app;

import static com.example.f1app.MainActivity.checkLightTheme;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.RecyclerView;

public class leaderboardActivity extends AppCompatActivity {

    private static final String SCOPE_SEASON = "season";
    private static final String SCOPE_GLOBAL = "global";

    private String currentSeason;
    private String currentScope = SCOPE_SEASON;

    private RecyclerView list;
    private ProgressBar progress;
    private TextView errorText;
    private Button seasonButton;
    private Button globalButton;

    private static final String SCOPE_S1 = "s1";
    private static final String SCOPE_S2 = "s2";

    private Button split1Button;
    private Button split2Button;
    private TextView splitHint;

    private leaderboardScreenController screenController;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_leaderboard);

        networkNotice.showIfOffline(leaderboardActivity.this);

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(
                        getWindow(),
                        getWindow().getDecorView()
                );

        controller.setAppearanceLightStatusBars(false);

        currentSeason = getIntent().getStringExtra("currentSeason");

        if (currentSeason == null || currentSeason.trim().isEmpty()) {
                        currentSeason = String.valueOf(java.time.LocalDate.now().getYear());}

        list = findViewById(R.id.leaderboardList);
        progress = findViewById(R.id.leaderboardProgress);
        errorText = findViewById(R.id.leaderboardError);
        seasonButton = findViewById(R.id.seasonScopeButton);
        globalButton = findViewById(R.id.globalScopeButton);
        split1Button = findViewById(R.id.split1ScopeButton);
        split2Button = findViewById(R.id.split2ScopeButton);
        splitHint = findViewById(R.id.splitHint);

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        findViewById(R.id.infoButton).setOnClickListener(v -> showInfo());

        setupScopeAppearance();

        String season = currentSeason.trim();

        screenController = new leaderboardScreenController(
                this,
                season,
                selectedScope -> {
                    currentScope = selectedScope;
                    styleScopeButton(
                            seasonButton,
                            SCOPE_SEASON.equals(selectedScope)
                    );
                    styleScopeButton(
                            split1Button,
                            SCOPE_S1.equals(selectedScope)
                    );
                    styleScopeButton(
                            split2Button,
                            SCOPE_S2.equals(selectedScope)
                    );
                    styleScopeButton(
                            globalButton,
                            SCOPE_GLOBAL.equals(selectedScope)
                    );
                    updateSplitHint(selectedScope);
                }
        );
    }

    @Override
    protected void onDestroy() {
        if (screenController != null) {
            screenController.destroy();
        }
        super.onDestroy();
    }

    private void showInfo() {
        if (getSupportFragmentManager().isStateSaved()
                || getSupportFragmentManager().findFragmentByTag(leaderboardInfoSheet.TAG) != null) {
            return;
        }

        new leaderboardInfoSheet().show(
                getSupportFragmentManager(),
                leaderboardInfoSheet.TAG
        );
    }

    private void updateSplitHint(String scope) {
        int text = SCOPE_S1.equals(scope)
                ? R.string.lb_info_hint_split_1
                : SCOPE_S2.equals(scope)
                ? R.string.lb_info_hint_split_2
                : 0;

        if (text == 0) {
            splitHint.setVisibility(View.GONE);
            return;
        }

        splitHint.setText(text);
        splitHint.setVisibility(View.VISIBLE);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundedBackground(int color, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private void setupScopeAppearance() {
        boolean light = checkLightTheme(this);

        View container = findViewById(R.id.scopeButtons);
        container.setBackground(roundedBackground(
                getColor(R.color.account_settings_input_color),
                14
        ));

        String season = currentSeason == null ? "" : currentSeason.trim();

        boolean splits = leaderboardScreenController.splitsEnabled(season);

        split1Button.setVisibility(splits ? View.VISIBLE : View.GONE);
        split2Button.setVisibility(splits ? View.VISIBLE : View.GONE);

        seasonButton.setText(
                season.isEmpty() || splits
                        ? getString(R.string.leaderboard_season)
                        : getString(R.string.leaderboard_season) + " " + season
        );

        globalButton.setText(R.string.leaderboard_global);
    }

    private void styleScopeButton(Button button, boolean selected) {
        boolean light = checkLightTheme(this);

        int surface = selected
                ? getColor(R.color.colorPrimary)
                : Color.TRANSPARENT;

        int text = selected
                ? getColor(R.color.text_color_main)
                : getColor(R.color.grey);

        button.setBackgroundTintList(null);
        ViewCompat.setBackgroundTintList(button, null);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(
                        light ? 0x16000000 : 0x22FFFFFF
                ),
                roundedBackground(surface, 10),
                roundedBackground(Color.WHITE, 10)
        ));

        button.setTextColor(text);
        button.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        button.setSelected(selected);
        button.setElevation(selected ? dp(2) : 0);
    }
}