package com.example.f1app;

import static com.example.f1app.MainActivity.getStringByName;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonObjectRequest;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONException;
import org.json.JSONObject;

public class raceResultsActivity extends AppCompatActivity {
    private static final String TAG = "raceResultsActivity";

    /** From this season the schedule of every weekend has the Sprint node; before it Jolpica is the fallback. */
    private static final int SCHEDULE_HAS_SPRINT_FROM = 2024;

    private ViewPager2 myViewPager2;
    private viewPagerAdapter adapter ;
    private boolean sprintTabAdded = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.race_results_page);

        setupRaceResultsInsets();

        TextView raceTitle = findViewById(R.id.raceTitle);

        networkNotice.showIfOffline(raceResultsActivity.this);

        ImageButton backButton = findViewById(R.id.backButton);
        backButton.setOnClickListener(v -> finish());

        Bundle bundle = getIntent().getExtras();

        if (bundle == null || bundle.isEmpty()) {
            return;
        }

        String mCircuitId = bundle.getString("circuitId");
        String mSeason = bundle.getString("season");
        String mRaceName = bundle.getString("raceName");

        final int year;

        try {
            year = Integer.parseInt(mSeason);
        } catch (NumberFormatException error) {
            Log.e(TAG, "No season in the intent: " + mSeason);
            finish();
            return;
        }

        if (mRaceName == null || mRaceName.isEmpty()) {
            Log.e(TAG, "No race name in the intent");
            finish();
            return;
        }

        Bundle resultsBundle = new Bundle();
        resultsBundle.putString("circuitId", mCircuitId);
        resultsBundle.putString("raceName", mRaceName);
        resultsBundle.putString("season", mSeason);

        String localeRaceName = mRaceName.toLowerCase().replaceAll("\\s+", "_");
        int nameRes = getStringByName(localeRaceName + "_text");
        String pastRaceName = (nameRes != 0 ? getString(nameRes) : mRaceName) + " " + mSeason;

        raceTitle.setText(pastRaceName);

        WindowInsetsControllerCompat windowInsetsController =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        windowInsetsController.setAppearanceLightStatusBars(false);

        // the race and the qualifying are shown at once: they do not depend on the sprint
        showTabs(resultsBundle);

        // our own schedule first, for every season
        DatabaseReference rootRef = FirebaseDatabase.getInstance().getReference();

        rootRef.child("schedule/season/" + mSeason).child(mRaceName).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String sprintRaceDate = snapshot.child("Sprint").child("sprintRaceDate").getValue(String.class);

                if (sprintRaceDate == null && year < SCHEDULE_HAS_SPRINT_FROM) {
                    // an old season without the Sprint node: Jolpica knows
                    checkSprintInJolpica(resultsBundle, mSeason, mCircuitId);
                    return;
                }

                boolean sprint = sprintRaceDate != null && !"N/A".equals(sprintRaceDate);

                if (sprint) {
                    addSprintTab(resultsBundle);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Schedule of the race was not read: " + error.getMessage());

                if (year < SCHEDULE_HAS_SPRINT_FROM) {
                    checkSprintInJolpica(resultsBundle, mSeason, mCircuitId);
                }
            }
        });
    }

    /** The fallback for the old seasons: does the circuit have a sprint in the season? */
    private void checkSprintInJolpica(Bundle resultsBundle, String season, String circuitId) {
        RequestQueue queue = apiQueue.get();
        String url2 = "https://api.jolpi.ca/ergast/f1/" + season + "/circuits/" + circuitId + "/sprint/?format=json";
        JsonObjectRequest jsonObjectRequest2 = new cachedJsonRequest(
                Request.Method.GET,
                url2,
                null,
                response -> {
                    boolean sprint = false;

                    try {
                        JSONObject MRData = response.getJSONObject("MRData");
                        sprint = !"0".equals(MRData.optString("total", "0"));
                    } catch (JSONException e) {
                        Log.w(TAG, "Unexpected sprint answer", e);
                    }

                    if (sprint) {
                        addSprintTab(resultsBundle);
                    }
                }, error -> {
                    String message = error.getMessage();

                    if (message == null || message.isEmpty()) {
                        message = getString(R.string.smth_wrong_text);
                    }

                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(raceResultsActivity.this, message, Toast.LENGTH_SHORT).show();
                    }

                    // the sprint is only a guess: the race and the qualifying are already shown
                });
        queue.add(jsonObjectRequest2);
    }

    /** The tabs of the screen: the race and the qualifying; the sprint comes later, when it is known. */
    private void showTabs(Bundle bundle) {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        myViewPager2 = findViewById(R.id.viewPager2);
        adapter = new viewPagerAdapter(this);

        raceResultsRaceFragment raceFragment = new raceResultsRaceFragment();
        raceFragment.setArguments(bundle);
        adapter.addFragment(raceFragment);

        raceResultsQualiFragment qualiFragment = new raceResultsQualiFragment();
        qualiFragment.setArguments(bundle);
        adapter.addFragment(qualiFragment);

        myViewPager2.setAdapter(adapter);

        View child = myViewPager2.getChildAt(0);
        if (child instanceof RecyclerView) {
            child.setOverScrollMode(View.OVER_SCROLL_NEVER);
        }

        TabLayout tabLayout = findViewById(R.id.tab_layout);
        new TabLayoutMediator(tabLayout, myViewPager2, (tab, position) -> {
            switch (position) {
                case 0:
                    tab.setText(R.string.race_text);
                    break;
                case 1:
                    tab.setText(R.string.quali_text);
                    break;
                default:
                    tab.setText(R.string.sprint_text);
                    break;
            }
        }).attach();
    }

    /** The weekend had a sprint: its tab is put at the end, once. */
    private void addSprintTab(Bundle bundle) {
        if (isFinishing() || isDestroyed() || adapter == null || sprintTabAdded) {
            return;
        }

        sprintTabAdded = true;

        raceResultsSprintFragment sprintFragment = new raceResultsSprintFragment();
        sprintFragment.setArguments(bundle);
        adapter.addFragment(sprintFragment);
        adapter.notifyItemInserted(adapter.getItemCount() - 1);
    }

    private void setupRaceResultsInsets() {
        View root = findViewById(R.id.race_results_root);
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
                            | WindowInsetsCompat.Type.displayCutout()
            );

            view.setPadding(
                    rootLeft + safeInsets.left,
                    rootTop,
                    rootRight + safeInsets.right,
                    rootBottom
            );

            header.setPadding(
                    headerLeft,
                    headerTop + safeInsets.top,
                    headerRight,
                    headerBottom
            );

            return windowInsets;
        });

        ViewCompat.requestApplyInsets(root);
    }
}
