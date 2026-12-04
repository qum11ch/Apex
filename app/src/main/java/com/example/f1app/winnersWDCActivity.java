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

import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONException;

import java.time.LocalDate;
import java.util.ArrayList;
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

        final String season = currentSeason != null && !currentSeason.trim().isEmpty()
                ? currentSeason.trim()
                : String.valueOf(LocalDate.now().getYear());

        seasonShown = season;

        // the last known title, so the toolbar does not jump when the data arrives
        if (currentSeason != null) {
            String cachedTitle = wdcMainButton.cachedLabel(this, currentSeason);

            if (cachedTitle != null) {
                mainHeader.setText(cachedTitle);
            }
        }

        loadWdc(season);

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

    /**
     * The last round, the schedule and the drivers table are asked at the same time. They are
     * one-shot reads: nothing stays attached to the database after the screen is closed.
     */
    private void loadWdc(String season) {
        final Load load = new Load(season);
        final DatabaseReference rootRef = FirebaseDatabase.getInstance().getReference();

        rootRef.child("status/last_update").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                load.status = snapshot;
                load.oneDone();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                load.fail(error.getMessage());
                load.oneDone();
            }
        });

        rootRef.child("schedule/season/" + season).orderByChild("round")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        load.schedule = snapshot;
                        load.oneDone();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        load.fail(error.getMessage());
                        load.oneDone();
                    }
                });

        // our own protocols first, Jolpica when they are not complete
        standingsRepository.load(standingsRepository.Kind.DRIVERS, season, null, table -> {
            load.table = table;
            load.oneDone();
        });
    }

    private final class Load {
        final String season;
        int pending = 3;

        DataSnapshot status;
        DataSnapshot schedule;

        /** Null when no source had the table. */
        standingsRepository.Table table;

        /** The first Firebase read that failed. */
        String error;

        Load(String season) {
            this.season = season;
        }

        void fail(String message) {
            if (error == null) {
                error = message == null ? "" : message;
            }
        }

        void oneDone() {
            if (--pending > 0) {
                return;
            }

            if (isFinishing() || isDestroyed()) {
                return;
            }

            if (error != null) {
                Toast.makeText(winnersWDCActivity.this, error, Toast.LENGTH_SHORT).show();
                return;
            }

            if (table == null || status == null || schedule == null) {
                // no source answered: the screen keeps the list it restored from the cache
                return;
            }

            showWdc(season, status, schedule, table);
        }
    }

    /** All three answers are in: the header of the page, the points that are left, the list. */
    private void showWdc(String season, DataSnapshot status, DataSnapshot schedule,
                         standingsRepository.Table table) {
        Integer mRound = status.child("last_round").getValue(Integer.class);
        String lastRace = status.child("last_race").getValue(String.class);

        boolean sameSeason = mRound != null
                && lastRace != null
                && lastRace.length() > 5
                && lastRace.split(" ")[0].equals(season);

        int lastRound = 0;

        if (sameSeason) {
            lastRound = mRound;
            round.setText(String.valueOf(mRound));

            String[] separateRaceName = lastRace.split("\\s+");
            String year = separateRaceName[0];

            String mRaceName = lastRace.substring(5);
            String localeRaceName = mRaceName.toLowerCase().replaceAll("\\s+", "_");
            int nameRes = getStringByName(localeRaceName + "_text");
            String lastRaceName = (nameRes != 0 ? getString(nameRes) : mRaceName) + " " + year;

            raceName.setText(lastRaceName);
        } else {
            round.setText(String.valueOf(0));
            showFirstRaceOfSeason(season);
        }

        wdcStandings.Remaining remaining = wdcStandings.remaining(schedule, lastRound);
        int maxPoints = remaining.points();

        nextEvent = wdcStandings.next(schedule, lastRound);

        convEventsCount.setText(String.valueOf(remaining.conventional));
        sprintEventsCount.setText(String.valueOf(remaining.sprint));
        String mMaxPointsEvents = maxPoints + " " + getString(R.string.pts_header).toLowerCase();
        maxPointsCount.setText(mMaxPointsEvents);

        showDrivers(season, maxPoints, table);
    }

    private void showDrivers(String season, int maxPoints, standingsRepository.Table table) {
        try {
            List<driversWDCPointsList> standings =
                    wdcStandings.parse(table.json, season, maxPoints);

            if (standings.isEmpty()) {
                // the season has not started: the drivers of the line-up, in the order of the teams
                loadPreseasonDrivers(season, maxPoints);
                return;
            }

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
        } catch (JSONException | NumberFormatException e) {
            Log.e("driverStandingsError", String.valueOf(e.getMessage()), e);
        }
    }

    /** The teams (in the order of the last season) and the line-ups are read at once, one time. */
    private void loadPreseasonDrivers(String season, int maxPoints) {
        final DatabaseReference rootRef = FirebaseDatabase.getInstance().getReference();
        final DataSnapshot[] teams = new DataSnapshot[1];
        final DataSnapshot[] lineUp = new DataSnapshot[1];
        final int[] pending = {2};

        final Runnable oneDone = () -> {
            pending[0]--;

            if (pending[0] > 0 || isFinishing() || isDestroyed()) {
                return;
            }

            if (teams[0] == null || lineUp[0] == null) {
                return; // the reason is in the log: the screen keeps its list
            }

            showPreseasonDrivers(season, maxPoints, teams[0], lineUp[0]);
        };

        rootRef.child("constructors").orderByChild("lastSeasonPos")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        teams[0] = snapshot;
                        oneDone.run();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("driverStandingsError", error.getMessage());
                        oneDone.run();
                    }
                });

        rootRef.child("driverLineUp/season/" + season)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        lineUp[0] = snapshot;
                        oneDone.run();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("driverStandingsError", error.getMessage());
                        oneDone.run();
                    }
                });
    }

    /** The whole list is built first and put on the screen once: no driver is lost on the way. */
    private void showPreseasonDrivers(String season, int maxPoints,
                                      DataSnapshot teams, DataSnapshot lineUp) {
        List<winnersWdcList> items = new ArrayList<>();
        int placement = 1;

        for (DataSnapshot team : teams.getChildren()) {
            String constructorId = team.child("constructorId").getValue(String.class);

            if (constructorId == null) {
                constructorId = team.getKey();
            }

            if (constructorId == null) {
                continue;
            }

            String constructorsName = team.child("name").getValue(String.class);

            for (DataSnapshot driver : lineUp.child(constructorId).child("drivers").getChildren()) {
                String driverFullname = driver.getKey();

                if (driverFullname == null) {
                    continue;
                }

                String[] names = driverNameFormatter.split(driverFullname);

                driversWDCPointsList smth = new driversWDCPointsList(names[0],
                        names[1], constructorsName, constructorId,
                        season, 0, maxPoints, true, String.valueOf(placement));

                items.add(winnersWdcList.driver(smth));
                placement++;
            }
        }

        if (items.isEmpty()) {
            return;
        }

        datum.clear();

        for (winnersWdcList item : items) {
            datum.add(item);
        }

        hideShimmer(recyclerView, shimmerFrameLayout);
        adapter.notifyDataSetChanged();
    }
}
