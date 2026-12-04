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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Driver standings of a past season. The newest past season opens first;
 * the season buttons under the header switch seasons without leaving the screen.
 *
 * The reference data (team colours, drivers that have a page) and the table are asked at the same
 * time; the list is built when both have answered (see Load).
 */
public class pastSeasonDriversStandingsActivity extends AppCompatActivity {

    private static final String TAG = "pastDriversStandings";
    private static final String STATE_SEASON = "selectedSeason";

    /** Seasons switched faster than this are "rapid": the photos wait a moment before they start. */
    private static final long RAPID_SWITCH_MS = 700L;
    private static final long RAPID_PHOTO_DELAY_MS = 250L;

    // One list instance for the whole life of the screen: the adapter keeps a reference to it.
    private final List<driversList> datum = new ArrayList<>();
    private final Map<String, String> databaseTeamColors = new HashMap<>();
    private final Set<String> knownDrivers = new HashSet<>();

    private RecyclerView recyclerView;
    private pastSeasonDriversStandingsAdapter adapter;
    private ShimmerFrameLayout shimmerFrameLayout;
    private SwipeRefreshLayout swipeLayout;
    private TextView driversHeader;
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
    private boolean driversKnown = false;
    private boolean showingRemembered = false;
    private long lastSeasonSwitch = 0L;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.past_season_drivers_standing_page);

        setupStandingsInsets();
        EdgeInsets.applyBottom(findViewById(R.id.recyclerview_currentDrivers));

        networkNotice.showIfOffline(pastSeasonDriversStandingsActivity.this);

        Bundle extras = getIntent().getExtras();
        mCurrentSeason = extras != null ? extras.getString("currentSeason") : null;

        int first = pastSeasons.FIRST_STANDINGS_SEASON;
        int last = pastSeasons.lastPastSeason(mCurrentSeason);
        String requested = savedInstanceState != null
                ? String.valueOf(savedInstanceState.getInt(STATE_SEASON, last))
                : (extras != null ? extras.getString("season") : null);
        selectedSeason = pastSeasons.initial(requested, first, last);

        shimmerFrameLayout = findViewById(R.id.shimmer_layout);
        recyclerView = findViewById(R.id.recyclerview_currentDrivers);
        swipeLayout = findViewById(R.id.swipe_layout);
        driversHeader = findViewById(R.id.driversHeader);
        stateContainer = findViewById(R.id.state_container);
        stateMessage = findViewById(R.id.state_message);
        seasonScroll = findViewById(R.id.seasonScroll);

        storageRef = FirebaseStorage.getInstance().getReference();
        rootRef = FirebaseDatabase.getInstance().getReference();

        adapter = new pastSeasonDriversStandingsAdapter(this, datum);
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

    private void setupStandingsInsets() {
        View root = findViewById(R.id.standings_root);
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

    // ---------- screen states ----------

    private void updateHeader() {
        String headerText;

        if (Locale.getDefault().getLanguage().equals("ru")) {
            headerText = getString(R.string.past_season_drivers) + " " + selectedSeason;
        } else {
            headerText = selectedSeason + " " + getString(R.string.past_season_drivers);
        }

        driversHeader.setText(headerText);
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

    // ---------- loading ----------

    private void showRemembered(List<driversList> remembered) {
        showingRemembered = true;
        datum.clear();
        datum.addAll(remembered);
        adapter.setLinkableDrivers(driversKnown ? knownDrivers : null);
        adapter.notifyDataSetChanged();
        showListNow();
    }

    private void showLoadError() {
        if (showingRemembered) {
            return; // the remembered list stays on screen
        }

        final List<driversList> saved = cachedList.recall("past_drivers|" + selectedSeason);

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

        final List<driversList> remembered = cachedList.recall("past_drivers|" + season);

        if (remembered != null && !remembered.isEmpty() && !userRefresh) {
            showRemembered(remembered); // seen before: no shimmer, refresh quietly
        } else {
            showingRemembered = false;
            showLoading();
        }

        // the reference data and the table are asked at once, not one after the other
        final Load load = new Load(season, token);

        loadReferenceData(load::oneDone);
        requestStandings(season, token, load);
    }

    /**
     * What one load of the screen waits for: the reference data and the table of the season. The
     * list is built when both have answered, because the rows use the team colours and the
     * list of drivers that have a page.
     */
    private final class Load {
        final int season;
        final int token;
        int pending = 2;

        /** The table of the season; null when it could not be loaded. */
        standingsRepository.Table table;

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

            if (table == null) {
                Log.e(TAG, "Standings are not available");
                showLoadError();
                return;
            }

            try {
                showStandings(parseStandings(table.json, season));
            } catch (JSONException error) {
                Log.e(TAG, "Unexpected standings response", error);
                showLoadError();
            }
        }
    }

    /** Team colours and the list of drivers that have a profile page; read once per screen. */
    private void loadReferenceData(Runnable done) {
        if (referenceLoaded) {
            done.run();
            return;
        }

        final int[] pending = {2};
        final boolean[] allRead = {true};
        Runnable oneDone = () -> {
            pending[0]--;

            if (pending[0] == 0) {
                // a failed read is asked again on the next season switch: the colours must not stay lost
                referenceLoaded = allRead[0];
                done.run();
            }
        };

        rootRef.child("constructors").get().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                for (DataSnapshot team : task.getResult().getChildren()) {
                    String color = team.child("darkColor").getValue(String.class);

                    if (team.getKey() != null && color != null) {
                        databaseTeamColors.put(team.getKey(), color);
                    }
                }
            } else {
                allRead[0] = false;
                Log.w(TAG, "Team colours are not available", task.getException());
            }

            oneDone.run();
        });

        rootRef.child("drivers").get().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                for (DataSnapshot driver : task.getResult().getChildren()) {
                    if (driver.getKey() != null) {
                        knownDrivers.add(driver.getKey());
                    }
                }

                driversKnown = true;
            } else {
                allRead[0] = false;
                Log.w(TAG, "Driver list is not available", task.getException());
            }

            oneDone.run();
        });
    }

    private void requestStandings(int season, int token, Load load) {
        standingsRepository.load(standingsRepository.Kind.DRIVERS, String.valueOf(season), null,
                table -> {
                    if (isUnavailable() || token != requestToken) {
                        return;
                    }

                    load.table = table;
                    load.oneDone();
                });
    }

    private List<driversList> parseStandings(JSONObject response, int season) throws JSONException {
        List<driversList> loaded = new ArrayList<>();
        JSONObject data = response.getJSONObject("MRData");
        JSONArray lists = data.getJSONObject("StandingsTable").optJSONArray("StandingsLists");

        if (lists == null) {
            return loaded;
        }

        for (int i = 0; i < lists.length(); i++) {
            JSONArray standings = lists.getJSONObject(i).optJSONArray("DriverStandings");

            if (standings == null) {
                continue;
            }

            for (int j = 0; j < standings.length(); j++) {
                JSONObject standing = standings.getJSONObject(j);
                JSONObject driver = standing.getJSONObject("Driver");

                String givenName = driver.getString("givenName");
                String familyName = driver.getString("familyName");
                String code = driver.optString("code", "");

                if (code.isEmpty()) {
                    code = familyName.substring(0, Math.min(3, familyName.length())).toUpperCase(Locale.ROOT);
                }

                String teamName = "";
                String teamId = "";
                JSONArray constructors = standing.optJSONArray("Constructors");

                if (constructors != null && constructors.length() > 0) {
                    // The last team of the season, as before.
                    JSONObject team = constructors.getJSONObject(constructors.length() - 1);
                    teamName = team.optString("name", "");
                    teamId = team.optString("constructorId", "");
                }

                driversList item = new driversList(
                        givenName,
                        familyName,
                        teamName,
                        teamId,
                        standing.getString("points"),
                        standing.getString("positionText"),
                        code,
                        false,
                        String.valueOf(season)
                );

                item.setImageUrl(storageRef.child(
                        "drivers/" + code.toLowerCase(Locale.ROOT) + "_" + season + ".png"));
                item.setCurrentSeason(mCurrentSeason);
                item.setTeamColor(pastTeamPalette.resolve(teamId, databaseTeamColors.get(teamId)));
                loaded.add(item);
            }
        }

        return loaded;
    }

    private void showStandings(List<driversList> loaded) {
        cachedList.remember("past_drivers|" + selectedSeason, loaded);
        final boolean keepPosition = showingRemembered;
        showingRemembered = false;

        datum.clear();
        datum.addAll(loaded);

        // null means "the driver list could not be read": do not block any profile then.
        adapter.setLinkableDrivers(driversKnown ? knownDrivers : null);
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
