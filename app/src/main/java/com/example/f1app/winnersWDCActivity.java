package com.example.f1app;

import static com.example.f1app.MainActivity.checkLightTheme;
import static com.example.f1app.MainActivity.getStringByName;
import static com.example.f1app.MainActivity.hideShimmer;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageButton;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonObjectRequest;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONException;

import java.util.List;

public class winnersWDCActivity extends AppCompatActivity {
    private static final String SCENARIO_TAG = "wdc_scenario";

    private List<winnersWdcList> datum;
    private RecyclerView recyclerView;
    private TextView round, raceName, convEventsCount, sprintEventsCount, maxPointsCount, mainHeader;
    private ShimmerFrameLayout shimmerFrameLayout;
    private winnersWDCAdapter adapter;

    // what the scenario sheet is built from
    private List<driversWDCPointsList> lastStandings;
    private wdcContention.Result lastContention;
    private wdcStandings.Next nextEvent;
    private String seasonShown;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.winners_wdc_page);

        setupWinnersInsets();
        EdgeInsets.applyBottom(findViewById(R.id.winnersScroll));

        networkNotice.showIfOffline(winnersWDCActivity.this);

        recyclerView = findViewById(R.id.recyclerview_winnersWDC);
        // recyclerView.setHasFixedSize(true);
        LinearLayoutManager linearLayoutManager3 = new LinearLayoutManager(this);
        recyclerView.setLayoutManager(linearLayoutManager3);

        datum = new cachedList<>("winners_wdc|" + getIntent().getStringExtra("currentSeason"));
        adapter = new winnersWDCAdapter(winnersWDCActivity.this, datum);
        adapter.setOnDriverClick(this::openScenario);
        recyclerView.setAdapter(adapter);

        round = findViewById(R.id.round);
        raceName = findViewById(R.id.raceName);
        convEventsCount = findViewById(R.id.conv_events_count);
        sprintEventsCount = findViewById(R.id.sprint_events_count);
        maxPointsCount = findViewById(R.id.max_points_count);
        mainHeader = findViewById(R.id.mainHeader);

        shimmerFrameLayout = findViewById(R.id.shimmer_layout);
        shimmerFrameLayout.startShimmer();
        cachedList.restore(datum, adapter, recyclerView, shimmerFrameLayout);

        RelativeLayout fastestLapLayout = findViewById(R.id.poleLap_layout);
        if (!checkLightTheme(winnersWDCActivity.this)){
            fastestLapLayout.setBackground(ContextCompat.getDrawable(winnersWDCActivity.this, R.drawable.background_striped_lines_item_night));
        }

        findViewById(R.id.aboutWdc).setOnClickListener(v ->
                new wdcRulesSheet().show(getSupportFragmentManager(), "wdc_rules"));

        String currentSeason = getIntent().getStringExtra("currentSeason");
        seasonShown = currentSeason;

        // the last known title, so the toolbar does not jump when the data arrives
        if (currentSeason != null) {
            String cachedTitle = wdcMainButton.cachedLabel(this, currentSeason);

            if (cachedTitle != null) {
                mainHeader.setText(cachedTitle);
            }
        }

        DatabaseReference rootRef = FirebaseDatabase.getInstance().getReference();
        rootRef.child("status/last_update").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Integer mRound = snapshot.child("last_round").getValue(Integer.class);
                String lastRace = snapshot.child("last_race").getValue(String.class);

                boolean sameSeason = mRound != null
                        && lastRace != null
                        && lastRace.length() > 5
                        && currentSeason != null
                        && lastRace.split(" ")[0].equals(currentSeason);

                if (sameSeason){
                    round.setText(String.valueOf(mRound));
                    calculateMaxPoints(mRound, currentSeason);

                    String[] separateRaceName = lastRace.split("\\s+");
                    String year = separateRaceName[0];

                    String mRaceName = lastRace.substring(5);
                    String localeRaceName = mRaceName.toLowerCase().replaceAll("\\s+", "_");
                    String lastRaceName = getString(getStringByName(localeRaceName + "_text")) + " " + year;

                    raceName.setText(lastRaceName);
                } else {
                    round.setText(String.valueOf(0));
                    calculateMaxPoints(0, currentSeason);
                    showFirstRaceOfSeason(currentSeason);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(winnersWDCActivity.this, error.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });

        ImageButton backButton = findViewById(R.id.backButton);
        backButton.setOnClickListener(v -> finish());

        WindowInsetsControllerCompat windowInsetsController =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        windowInsetsController.setAppearanceLightStatusBars(false);
    }

    /** A row was tapped: the decided place or the fight for the open one. */
    private void openScenario(winnersWdcList item) {
        if (lastStandings == null
                || lastContention == null
                || item.getDriver() == null
                || getSupportFragmentManager().findFragmentByTag(SCENARIO_TAG) != null) {
            return;
        }

        int target = indexInStandings(item.getDriver());

        if (target < 0) {
            return;
        }

        int place = lastContention.openPlace;
        int[] fight = lastContention.fight;
        int holder = lastContention.holder;

        if (item.isSettled()) {
            place = -1;

            for (int i = 0; i < lastContention.settledOrder.length; i++) {
                if (lastContention.settledOrder[i] == target) {
                    place = i + 1;
                    break;
                }
            }

            if (place < 0) {
                return;
            }

            fight = new int[0];
            holder = -1;
        }

        int count = lastStandings.size();
        String[] names = new String[count];
        int[] points = new int[count];

        for (int i = 0; i < count; i++) {
            names[i] = lastStandings.get(i).getDriverFamilyName();
            points[i] = lastStandings.get(i).getCurrentPoints();
        }

        wdcScenarioSheet.newInstance(names, points, target, place, holder, fight,
                item.isSettled(), nextEvent, seasonShown)
                .show(getSupportFragmentManager(), SCENARIO_TAG);
    }

    /** The rows are copies, so the driver is found by name and team. */
    private int indexInStandings(driversWDCPointsList driver) {
        for (int i = 0; i < lastStandings.size(); i++) {
            driversWDCPointsList candidate = lastStandings.get(i);

            if (candidate.getDriverFamilyName().equals(driver.getDriverFamilyName())
                    && candidate.getDriverName().equals(driver.getDriverName())
                    && candidate.getConstructorId().equals(driver.getConstructorId())) {
                return i;
            }
        }

        return -1;
    }

    private void showFirstRaceOfSeason(String season) {
        if (season == null) return;

        FirebaseDatabase.getInstance().getReference()
                .child("schedule/season/" + season)
                .orderByChild("round").limitToFirst(1)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (isFinishing() || isDestroyed()) return;

                        for (DataSnapshot race : snapshot.getChildren()) {
                            String key = race.getKey();
                            if (key == null) continue;

                            int id = getStringByName(key.toLowerCase(java.util.Locale.ROOT)
                                    .replaceAll("\\s+", "_") + "_text");
                            raceName.setText((id == 0 ? key : getString(id)) + " " + season);
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                    }
                });
    }

    private void setupWinnersInsets() {
        View root = findViewById(R.id.winners_wdc_root);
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

    private void calculateMaxPoints(int lastRound, String currentSeason){
        DatabaseReference rootRef = FirebaseDatabase.getInstance().getReference();
        rootRef.child("schedule/season/" + currentSeason).orderByChild("round").addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                wdcStandings.Remaining remaining = wdcStandings.remaining(snapshot, lastRound);
                int maxPoints = remaining.points();

                nextEvent = wdcStandings.next(snapshot, lastRound);

                convEventsCount.setText(String.valueOf(remaining.conventional));
                sprintEventsCount.setText(String.valueOf(remaining.sprint));
                String mMaxPointsEvents = maxPoints  + " " + getApplicationContext().getString(R.string.pts_header).toLowerCase();
                maxPointsCount.setText(mMaxPointsEvents);
                getDriverStandings(currentSeason, maxPoints);
            }@Override
            public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(winnersWDCActivity.this, error.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void getDriverStandings(String season, int maxPoints) {
        RequestQueue queue = apiQueue.get();
        String url2 = "https://api.jolpi.ca/ergast/f1/" + season + "/driverstandings/?format=json";
        JsonObjectRequest jsonObjectRequest2 = new cachedJsonRequest(
                Request.Method.GET,
                url2,
                null,
                response -> {
                    try {
                        List<driversWDCPointsList> standings =
                                wdcStandings.parse(response, season, maxPoints);

                        if (!standings.isEmpty()) {
                            wdcContention.Result result =
                                    wdcContention.analyze(winnersWDCActivity.this, standings, maxPoints);

                            lastStandings = standings;
                            lastContention = result;

                            datum.clear();

                            for (winnersWdcList item : result.rows) {
                                datum.add(item);
                            }

                            // the toolbar and the button on the home screen say the same
                            mainHeader.setText(result.label(winnersWDCActivity.this));
                            wdcMainButton.remember(winnersWDCActivity.this, season, result);

                            hideShimmer(recyclerView, shimmerFrameLayout);
                            adapter.notifyDataSetChanged();
                        }else{
                            DatabaseReference rootRef = FirebaseDatabase.getInstance().getReference();
                            final int[] placementHolder = {1};
                            rootRef.child("constructors").orderByChild("lastSeasonPos").addValueEventListener(new ValueEventListener() {
                                @Override
                                public void onDataChange(@NonNull DataSnapshot snapshot) {
                                    for (DataSnapshot child: snapshot.getChildren()) {
                                        String constructorId = child.child("constructorId").getValue(String.class);
                                        String constructorsName = child.child("name").getValue(String.class);
                                        rootRef.child("driverLineUp/season/" + season + "/" + constructorId).addValueEventListener(new ValueEventListener() {
                                            @Override
                                            public void onDataChange(@NonNull DataSnapshot snapshot) {
                                                datum.clear();
                                                for (DataSnapshot driverDataSnapshot : snapshot.child("drivers").getChildren()) {
                                                    String driverFullname = driverDataSnapshot.getKey();
                                                    DatabaseReference driversRef = rootRef.child("drivers");
                                                    DatabaseReference driverRef = driversRef.child(driverFullname);
                                                    ValueEventListener driversValueEventListener = new ValueEventListener() {
                                                        @Override
                                                        public void onDataChange(DataSnapshot dataSnapshot) {
                                                            String[] parts = driverFullname.split(" ");
                                                            String driverName, driverFamilyName;
                                                            if(driverFullname.equals("Andrea Kimi Antonelli")){
                                                                driverName = parts[0] + " " + parts[1];
                                                                driverFamilyName = parts[2];
                                                            }else{
                                                                driverName = parts[0];
                                                                driverFamilyName = parts[1];
                                                            }
                                                            driversWDCPointsList smth = new driversWDCPointsList(driverName,
                                                                    driverFamilyName, constructorsName, constructorId,
                                                                    season, 0, maxPoints, true, String.valueOf(placementHolder[0]));
                                                            datum.add(winnersWdcList.driver(smth));
                                                            hideShimmer(recyclerView, shimmerFrameLayout);
                                                            adapter.notifyItemChanged(datum.size() - 1);
                                                            placementHolder[0]++;
                                                        }

                                                        @Override
                                                        public void onCancelled(@NonNull DatabaseError databaseError) {
                                                            Log.e("driverStandingsError", databaseError.getMessage());
                                                        }
                                                    };
                                                    driverRef.addListenerForSingleValueEvent(driversValueEventListener);
                                                }
                                            }

                                            @Override
                                            public void onCancelled(@NonNull DatabaseError error) {
                                                Log.e("driverStandingsError", error.getMessage());
                                            }
                                        });
                                    }
                                }
                                @Override
                                public void onCancelled(@NonNull DatabaseError error) {
                                    Log.e("driverStandingsError", error.getMessage());
                                }
                            });
                        }
                    } catch (JSONException | NumberFormatException e) {
                        e.printStackTrace();
                    }
                }, error -> Toast.makeText(winnersWDCActivity.this, error.getMessage(), Toast.LENGTH_SHORT).show());
        queue.add(jsonObjectRequest2);
    }
}
