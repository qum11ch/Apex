package com.example.f1app;

import static com.example.f1app.MainActivity.hideShimmer;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Constructor standings of a past season. The newest past season opens first;
 * the season buttons under the header switch seasons without leaving the screen.
 *
 * The team colours, the table and the line-up of the season are asked at the same time; the list
 * is built when all three have answered (see Load).
 */
public class pastSeasonTeamsStandingsActivity extends AppCompatActivity {

    private static final String TAG = "pastTeamsStandings";
    private static final String STATE_SEASON = "selectedSeason";

    /** Seasons switched faster than this are "rapid": the photos wait a moment before they start. */
    private static final long RAPID_SWITCH_MS = 700L;
    private static final long RAPID_PHOTO_DELAY_MS = 250L;

    private static final class DriverEntry {
        final String name;
        final double points;

        DriverEntry(String name, double points) {
            this.name = name;
            this.points = points;
        }
    }

    // One list instance for the whole life of the screen: the adapter keeps a reference to it.
    private final List<teamsList> datum = new ArrayList<>();
    private final Map<String, String> databaseTeamColors = new HashMap<>();
    private final Set<String> knownTeams = new HashSet<>();

    private RecyclerView recyclerView;
    private pastSeasonTeamsStandingsAdapter adapter;
    private ShimmerFrameLayout shimmerFrameLayout;
    private SwipeRefreshLayout swipeLayout;
    private TextView teamsHeader;
    private View stateContainer;
    private TextView stateMessage;
    private seasonChipsBar chips;
    private HorizontalScrollView seasonScroll;

    private StorageReference storageRef;
    private DatabaseReference rootRef;

    private String mCurrentSeason;
    private int selectedSeason;
    private int requestToken = 0;
    private boolean referenceLoaded = false;
    private boolean teamsKnown = false;
    private boolean showingRemembered = false;
    private long lastSeasonSwitch = 0L;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.past_season_teams_standing_page);

        setupTeamsStandingsInsets();
        EdgeInsets.applyBottom(findViewById(R.id.recyclerview_currentTeams));

        networkNotice.showIfOffline(pastSeasonTeamsStandingsActivity.this);

        Bundle extras = getIntent().getExtras();
        mCurrentSeason = extras != null ? extras.getString("currentSeason") : null;

        int first = pastSeasons.FIRST_STANDINGS_SEASON;
        int last = pastSeasons.lastPastSeason(mCurrentSeason);
        String requested = savedInstanceState != null
                ? String.valueOf(savedInstanceState.getInt(STATE_SEASON, last))
                : (extras != null ? extras.getString("season") : null);
        selectedSeason = pastSeasons.initial(requested, first, last);

        shimmerFrameLayout = findViewById(R.id.shimmer_layout);
        recyclerView = findViewById(R.id.recyclerview_currentTeams);
        swipeLayout = findViewById(R.id.swipe_layout);
        teamsHeader = findViewById(R.id.mainHeader);
        stateContainer = findViewById(R.id.state_container);
        stateMessage = findViewById(R.id.state_message);
        seasonScroll = findViewById(R.id.seasonScroll);

        storageRef = FirebaseStorage.getInstance().getReference();
        rootRef = FirebaseDatabase.getInstance().getReference();

        adapter = new pastSeasonTeamsStandingsAdapter(this, datum);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);

        swipeLayout.setOnChildScrollUpCallback(
                (parent, child) -> recyclerView.canScrollVertically(-1)
        );

        swipeLayout.setOnRefreshListener(() -> {
            swipeLayout.setRefreshing(false); // the screen has its own loading skeleton
            loadStandings(true); // pull-to-refresh: the shimmer comes back
        });

        findViewById(R.id.state_retry).setOnClickListener(v -> loadStandings());

        ImageButton backButton = findViewById(R.id.backButton);
        backButton.setOnClickListener(v -> finish());

        WindowInsetsControllerCompat windowInsetsController =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        windowInsetsController.setAppearanceLightStatusBars(false);

        List<Integer> seasons = pastSeasons.seasons(first, last);

        chips = new seasonChipsBar(
                seasonScroll,
                findViewById(R.id.seasonButtonsLayout),
                season -> {
                    // seasons switched in quick succession: the photos of the skipped ones never start
                    long now = android.os.SystemClock.uptimeMillis();
                    adapter.setImageDelay(now - lastSeasonSwitch < RAPID_SWITCH_MS
                            ? RAPID_PHOTO_DELAY_MS : 0L);
                    lastSeasonSwitch = now;

                    selectedSeason = season;
                    loadStandings();
                }
        );

        if (seasons.isEmpty()) {
            seasonScroll.setVisibility(View.GONE);
            showMessage(getString(R.string.ps_no_data), false);
            return;
        }

        chips.setSeasons(seasons, selectedSeason);
        loadStandings();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_SEASON, selectedSeason);
    }

    @Override
    protected void onDestroy() {
        requestToken++;

        if (shimmerFrameLayout != null) {
            shimmerFrameLayout.stopShimmer();
        }

        super.onDestroy();
    }

    private void setupTeamsStandingsInsets() {
        View root = findViewById(R.id.teams_standings_root);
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

    private void updateHeader() {
        String headerText;

        if (Locale.getDefault().getLanguage().equals("ru")) {
            headerText = getString(R.string.past_season_teams) + " " + selectedSeason;
        } else {
            headerText = selectedSeason + " " + getString(R.string.past_season_teams);
        }

        teamsHeader.setText(headerText);
    }

    private void showLoading() {
        shimmerFrameLayout.animate().cancel(); // a fade that is still running must not undo the shimmer
        stateContainer.setVisibility(View.GONE);
        recyclerView.setVisibility(View.GONE);
        shimmerFrameLayout.setVisibility(View.VISIBLE);
        shimmerFrameLayout.startShimmer();
    }

    private void showList() {
        stateContainer.setVisibility(View.GONE);

        if (shimmerFrameLayout.getVisibility() == View.VISIBLE) {
            hideShimmer(recyclerView, shimmerFrameLayout); // the same half-second fade as on the other screens
        } else {
            recyclerView.setVisibility(View.VISIBLE);
        }
    }

    /** A remembered table: no fade, no waiting. */
    private void showListNow() {
        shimmerFrameLayout.animate().cancel();
        shimmerFrameLayout.stopShimmer();
        shimmerFrameLayout.setVisibility(View.GONE);
        stateContainer.setVisibility(View.GONE);
        recyclerView.setVisibility(View.VISIBLE);
    }

    private void showMessage(String message, boolean canRetry) {
        shimmerFrameLayout.animate().cancel();
        shimmerFrameLayout.stopShimmer();
        shimmerFrameLayout.setVisibility(View.GONE);
        recyclerView.setVisibility(View.GONE);
        stateMessage.setText(message);
        findViewById(R.id.state_retry).setVisibility(canRetry ? View.VISIBLE : View.GONE);
        stateContainer.setVisibility(View.VISIBLE);
    }

    private void showRemembered(List<teamsList> remembered) {
        showingRemembered = true;
        datum.clear();
        datum.addAll(remembered);
        adapter.setLinkableTeams(teamsKnown ? knownTeams : null);
        adapter.notifyDataSetChanged();
        showListNow();
    }

    private void showLoadError() {
        if (showingRemembered) {
            return; // the remembered list stays on screen
        }

        final List<teamsList> saved = cachedList.recall("past_teams|" + selectedSeason);

        if (saved != null && !saved.isEmpty()) {
            showRemembered(saved); // the refresh failed: bring the old table back
            return;
        }

        showMessage(getString(R.string.ps_load_error), true);
    }

    private boolean isUnavailable() {
        return isFinishing() || isDestroyed();
    }

    private void loadStandings() {
        loadStandings(false);
    }

    /** userRefresh = the user pulled to refresh: the shimmer comes back even when the table is remembered. */
    private void loadStandings(boolean userRefresh) {
        final int token = ++requestToken;
        final int season = selectedSeason;

        updateHeader();

        final List<teamsList> remembered = cachedList.recall("past_teams|" + season);

        if (remembered != null && !remembered.isEmpty() && !userRefresh) {
            showRemembered(remembered); // seen before: no shimmer, refresh quietly
        } else {
            showingRemembered = false;
            showLoading();
        }

        // the team colours, the table and the line-up are asked at once, not one after another
        final Load load = new Load(season, token);

        loadReferenceData(load::oneDone);
        requestTeamStandings(season, token, load);
        requestLineUp(season, token, load);
    }

    /**
     * What one load of the screen waits for: the team colours, the table of the season and the
     * line-up of the season. The list is built when the last of them has answered.
     */
    private final class Load {
        final int season;
        final int token;
        int pending = 3;

        /** The constructor entries of the table; null when the table could not be read. */
        List<JSONObject> standings;
        boolean standingsFailed = false;

        /** The line-up of the season; null when there is none. */
        DataSnapshot lineUp;

        Load(int season, int token) {
            this.season = season;
            this.token = token;
        }

        void oneDone() {
            if (--pending > 0) {
                return;
            }

            if (isUnavailable() || token != requestToken) {
                return;
            }

            if (standingsFailed || standings == null) {
                showLoadError();
                return;
            }

            if (standings.isEmpty()) {
                showTeams(new ArrayList<>());
            } else if (lineUp != null) {
                showTeams(buildTeams(season, standings, lineUp, null));
            } else {
                // no line-up of the season: the drivers are taken from the drivers' table
                requestDriversFromStandings(season, token, standings);
            }
        }
    }

    private void loadReferenceData(Runnable done) {
        if (referenceLoaded) {
            done.run();
            return;
        }

        rootRef.child("constructors").get().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                for (DataSnapshot team : task.getResult().getChildren()) {
                    String id = team.getKey();

                    if (id == null) {
                        continue;
                    }

                    knownTeams.add(id);
                    String color = team.child("darkColor").getValue(String.class);

                    if (color != null) {
                        databaseTeamColors.put(id, color);
                    }
                }

                teamsKnown = true;
            } else {
                Log.w(TAG, "Teams are not available", task.getException());
            }

            // a failed read is asked again on the next season switch: the colours must not stay lost
            referenceLoaded = task.isSuccessful();
            done.run();
        });
    }

    private void requestTeamStandings(int season, int token, Load load) {
        standingsRepository.load(standingsRepository.Kind.CONSTRUCTORS, String.valueOf(season), null,
                table -> {
                    if (isUnavailable() || token != requestToken) {
                        return;
                    }

                    if (table == null) {
                        Log.e(TAG, "Standings are not available");
                        load.standingsFailed = true;
                    } else {
                        try {
                            load.standings = parseTeamStandings(table.json);
                        } catch (JSONException error) {
                            Log.e(TAG, "Unexpected standings response", error);
                            load.standingsFailed = true;
                        }
                    }

                    load.oneDone();
                });
    }

    private void requestLineUp(int season, int token, Load load) {
        rootRef.child("driverLineUp").child("season").child(String.valueOf(season)).get()
                .addOnCompleteListener(task -> {
                    if (isUnavailable() || token != requestToken) {
                        return;
                    }

                    if (task.isSuccessful() && task.getResult().exists()) {
                        load.lineUp = task.getResult();
                    }

                    load.oneDone();
                });
    }

    private List<JSONObject> parseTeamStandings(JSONObject response) throws JSONException {
        List<JSONObject> result = new ArrayList<>();
        JSONObject data = response.getJSONObject("MRData");
        JSONArray lists = data.getJSONObject("StandingsTable").optJSONArray("StandingsLists");

        if (lists == null) {
            return result;
        }

        for (int i = 0; i < lists.length(); i++) {
            JSONArray standings = lists.getJSONObject(i).optJSONArray("ConstructorStandings");

            if (standings == null) {
                continue;
            }

            for (int j = 0; j < standings.length(); j++) {
                result.add(standings.getJSONObject(j));
            }
        }

        return result;
    }

    private void requestDriversFromStandings(int season, int token, List<JSONObject> standings) {
        standingsRepository.load(standingsRepository.Kind.DRIVERS, String.valueOf(season), null,
                table -> {
                    if (isUnavailable() || token != requestToken) {
                        return;
                    }

                    if (table == null) {
                        // The standings are still worth showing without driver names.
                        Log.w(TAG, "Drivers are not available");
                        showTeams(buildTeams(season, standings, null, new HashMap<>()));
                        return;
                    }

                    Map<String, List<String>> drivers = new HashMap<>();

                    try {
                        drivers = parseDriversByTeam(table.json);
                    } catch (JSONException error) {
                        Log.w(TAG, "Could not read drivers of the season", error);
                    }

                    showTeams(buildTeams(season, standings, null, drivers));
                });
    }

    /** The two drivers with the most points for each team. */
    private Map<String, List<String>> parseDriversByTeam(JSONObject response) throws JSONException {
        Map<String, List<DriverEntry>> byTeam = new HashMap<>();
        JSONObject data = response.getJSONObject("MRData");
        JSONArray lists = data.getJSONObject("StandingsTable").optJSONArray("StandingsLists");

        if (lists != null) {
            for (int i = 0; i < lists.length(); i++) {
                JSONArray standings = lists.getJSONObject(i).optJSONArray("DriverStandings");

                if (standings == null) {
                    continue;
                }

                for (int j = 0; j < standings.length(); j++) {
                    JSONObject standing = standings.getJSONObject(j);
                    JSONObject driver = standing.getJSONObject("Driver");
                    JSONArray constructors = standing.optJSONArray("Constructors");

                    if (constructors == null || constructors.length() == 0) {
                        continue;
                    }

                    String teamId = constructors
                            .getJSONObject(constructors.length() - 1)
                            .optString("constructorId", "");
                    String name = driver.getString("givenName") + " " + driver.getString("familyName");
                    double points = standing.optDouble("points", 0);

                    List<DriverEntry> entries = byTeam.get(teamId);

                    if (entries == null) {
                        entries = new ArrayList<>();
                        byTeam.put(teamId, entries);
                    }

                    entries.add(new DriverEntry(name, points));
                }
            }
        }

        Map<String, List<String>> result = new HashMap<>();

        for (Map.Entry<String, List<DriverEntry>> entry : byTeam.entrySet()) {
            List<DriverEntry> entries = entry.getValue();
            Collections.sort(entries, (a, b) -> Double.compare(b.points, a.points));

            List<String> names = new ArrayList<>();

            for (int i = 0; i < Math.min(2, entries.size()); i++) {
                names.add(entries.get(i).name);
            }

            result.put(entry.getKey(), names);
        }

        return result;
    }

    private List<teamsList> buildTeams(
            int season,
            List<JSONObject> standings,
            DataSnapshot lineUp,
            Map<String, List<String>> derivedDrivers
    ) {
        List<teamsList> loaded = new ArrayList<>();

        for (JSONObject standing : standings) {
            JSONObject constructor = standing.optJSONObject("Constructor");

            if (constructor == null) {
                continue;
            }

            String teamId = constructor.optString("constructorId", "");
            ArrayList<String> drivers = new ArrayList<>();

            if (lineUp != null) {
                for (DataSnapshot driver : lineUp.child(teamId).child("drivers").getChildren()) {
                    if (driver.getKey() != null) {
                        drivers.add(driver.getKey());
                    }
                }
            } else if (derivedDrivers != null && derivedDrivers.get(teamId) != null) {
                drivers.addAll(derivedDrivers.get(teamId));
            }

            teamsList item = new teamsList(
                    constructor.optString("name", ""),
                    standing.optString("positionText", ""),
                    standing.optString("points", ""),
                    teamId,
                    false
            );

            item.setSeason(String.valueOf(season));
            item.setCurrentSeason(mCurrentSeason);
            item.setDrivers(drivers);
            item.setImageUrl(storageRef.child(
                    "teams/" + teamId.toLowerCase(Locale.ROOT) + "_" + season + ".png"));
            item.setTeamColor(pastTeamPalette.resolve(teamId, databaseTeamColors.get(teamId)));
            loaded.add(item);
        }

        return loaded;
    }

    private void showTeams(List<teamsList> loaded) {
        cachedList.remember("past_teams|" + selectedSeason, loaded);
        final boolean keepPosition = showingRemembered;
        showingRemembered = false;

        datum.clear();
        datum.addAll(loaded);

        // null means "the team list could not be read": do not block any team page then.
        adapter.setLinkableTeams(teamsKnown ? knownTeams : null);
        adapter.notifyDataSetChanged();

        if (datum.isEmpty()) {
            showMessage(getString(R.string.ps_no_data), false);
        } else {
            showList();
            if (!keepPosition) {
                recyclerView.scrollToPosition(0);
            }
        }
    }
}
