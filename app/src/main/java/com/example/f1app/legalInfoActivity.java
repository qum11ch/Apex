package com.example.f1app;

import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.browser.customtabs.CustomTabColorSchemeParams;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.gms.tasks.Task;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.functions.FirebaseFunctions;

/** Links to the legal documents, the switch for statistics and crash reports and the leaderboard switch. */
public class legalInfoActivity extends AppCompatActivity {

    private static final String PRIVACY_URL = "https://qum11ch.github.io/Apex/privacy/";
    private static final String TERMS_URL = "https://qum11ch.github.io/Apex/terms/";

    private FirebaseFunctions functions;
    private SwitchMaterial leaderboardSwitch;
    private boolean leaderboardSyncing;
    private boolean leaderboardBusy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.legal_info_page);

        setupInsets();
        EdgeInsets.applyBottom(findViewById(R.id.legalScrollView));

        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(
                getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);

        ImageButton backButton = findViewById(R.id.backButton);
        backButton.setOnClickListener(view -> closeScreen());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                closeScreen();
            }
        });

        findViewById(R.id.privacyPolicyRow).setOnClickListener(v -> openLink(PRIVACY_URL));
        findViewById(R.id.termsRow).setOnClickListener(v -> openLink(TERMS_URL));

        SwitchMaterial diagnosticsSwitch = findViewById(R.id.diagnosticsSwitch);
        diagnosticsSwitch.setChecked(diagnosticsConsent.isEnabled(this));
        diagnosticsSwitch.setOnCheckedChangeListener((button, checked) ->
                diagnosticsConsent.set(getApplicationContext(), checked));

        findViewById(R.id.diagnosticsRow).setOnClickListener(v -> diagnosticsSwitch.toggle());

        setupLeaderboardSwitch();
    }

    @Override
    protected void onStart() {
        super.onStart();
        loadLeaderboardStatus();
    }

    private boolean signedIn() {
        return FirebaseAuth.getInstance().getCurrentUser() != null;
    }

    private void setupLeaderboardSwitch() {
        View card = findViewById(R.id.leaderboardCard);

        if (!signedIn()) {
            card.setVisibility(View.GONE);
            return;
        }

        functions = FirebaseFunctions.getInstance();
        leaderboardSwitch = findViewById(R.id.leaderboardSwitch);
        leaderboardSwitch.setEnabled(false);

        leaderboardSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!leaderboardSyncing) {
                changeLeaderboard(checked);
            }
        });

        findViewById(R.id.leaderboardRow).setOnClickListener(v -> {
            if (leaderboardSwitch.isEnabled()) {
                leaderboardSwitch.toggle();
            } else {
                loadLeaderboardStatus();
            }
        });
    }

    private void setLeaderboardChecked(boolean value) {
        leaderboardSyncing = true;
        leaderboardSwitch.setChecked(value);
        leaderboardSyncing = false;
    }

    private void loadLeaderboardStatus() {
        if (leaderboardSwitch == null || leaderboardBusy || !signedIn()) {
            return;
        }

        leaderboardBusy = true;

        publicLeaderboardConsent.loadStatus(functions)
                .addOnCompleteListener(this, task -> {
                    leaderboardBusy = false;

                    if (task.isSuccessful()) {
                        setLeaderboardChecked(Boolean.TRUE.equals(task.getResult()));
                        leaderboardSwitch.setEnabled(true);
                    } else {
                        leaderboardSwitch.setEnabled(false);
                        Toast.makeText(this, R.string.leaderboard_switch_load_error,
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void changeLeaderboard(boolean enable) {
        leaderboardBusy = true;
        leaderboardSwitch.setEnabled(false);

        Task<Void> task = enable
                ? publicLeaderboardConsent.enable(this, functions)
                : publicLeaderboardConsent.disable(this, functions);

        task.addOnCompleteListener(this, done -> {
            leaderboardBusy = false;
            leaderboardSwitch.setEnabled(true);

            if (done.isSuccessful()) {
                setLeaderboardChecked(enable);
                return;
            }

            setLeaderboardChecked(!enable);

            if (!publicLeaderboardConsent.isCancelled(done.getException())) {
                Toast.makeText(this, R.string.leaderboard_switch_error,
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void closeScreen() {
        finish();
        overridePendingTransition(0, 0);
    }

    /** Opens the page in a Custom Tab; falls back to a message when no browser is installed. */
    private void openLink(String url) {
        CustomTabColorSchemeParams colors = new CustomTabColorSchemeParams.Builder()
                .setToolbarColor(ContextCompat.getColor(this, R.color.account_settings_header_color))
                .build();

        CustomTabsIntent tab = new CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(colors)
                .setShowTitle(true)
                .build();

        try {
            tab.launchUrl(this, Uri.parse(url));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.legal_info_no_browser, Toast.LENGTH_SHORT).show();
        }
    }

    private void setupInsets() {
        View root = findViewById(R.id.legal_info_root);
        View header = findViewById(R.id.header);

        final int rootLeft = root.getPaddingLeft();
        final int rootTop = root.getPaddingTop();
        final int rootRight = root.getPaddingRight();
        final int rootBottom = root.getPaddingBottom();

        final int headerLeft = header.getPaddingLeft();
        final int headerTop = header.getPaddingTop();
        final int headerRight = header.getPaddingRight();
        final int headerBottom = header.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets safeInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout());

            view.setPadding(rootLeft + safeInsets.left, rootTop,
                    rootRight + safeInsets.right, rootBottom);
            header.setPadding(headerLeft, headerTop + safeInsets.top,
                    headerRight, headerBottom);

            return windowInsets;
        });

        ViewCompat.requestApplyInsets(root);
    }
}
