package com.example.f1app;

import static com.example.f1app.MainActivity.hideShimmer;
import static com.example.f1app.driverStatsFragment.getCountryCode;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.RelativeLayout;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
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
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class teamsStandingsActivity extends AppCompatActivity {
    ImageButton showDrivers, showSchedule, showHomePage, showAccount;
    private List<teamsList> datum;
    private RecyclerView recyclerView;
    private teamsStandingsAdapter adapter;
    private ShimmerFrameLayout shimmerFrameLayout;
    private SwipeRefreshLayout swipeLayout;
    private String mCurrentSeason;
    private int loadToken = 0;
    private FirebaseStorage storage;
    private StorageReference storageRef;
    private DatabaseReference rootRef;

    private String currentSeason;
    private boolean accountNavigationInProgress = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.teams_standing_page);
        setupTeamsInsets();

        networkNotice.showIfOffline(teamsStandingsActivity.this);

        mCurrentSeason = getIntent().getStringExtra("currentSeason");

        currentSeason = mCurrentSeason;

        // season_year_title
        android.widget.TextView seasonYearTitle = findViewById(R.id.seasonYear);
        if (mCurrentSeason != null && !mCurrentSeason.trim().isEmpty()) {
            seasonYearTitle.setText(mCurrentSeason.trim());
        }

        shimmerFrameLayout = findViewById(R.id.shimmer_layout);
        shimmerFrameLayout.startShimmer();

        storage = FirebaseStorage.getInstance();
        storageRef = storage.getReference();
        rootRef = FirebaseDatabase.getInstance().getReference();

        RelativeLayout prevTeamsStandings = findViewById(R.id.prevTeamsStandings);
        Button prevTeamsStandingsButton = findViewById(R.id.prevTeamsStandingsButton);

        prevTeamsStandingsButton.setText(R.string.ps_past_seasons_button);
        prevTeamsStandings.setOnClickListener(v -> {
            Intent intent = new Intent(teamsStandingsActivity.this,
                    pastSeasonTeamsStandingsActivity.class);
            Bundle bundle = new Bundle();
            bundle.putString("currentSeason", mCurrentSeason);
            intent.putExtras(bundle);
            teamsStandingsActivity.this.startActivity(intent);
            overridePendingTransition(0, 0);
        });

        recyclerView = findViewById(R.id.recyclerview_currentTeams);
        recyclerView.setItemAnimator(null);
        LinearLayoutManager linearLayoutManager3 = new LinearLayoutManager(this);
        recyclerView.setLayoutManager(linearLayoutManager3);

        datum = new cachedList<>("teams_standings|" + seasonToLoad());

        adapter = new teamsStandingsAdapter(teamsStandingsActivity.this, datum);
        recyclerView.setAdapter(adapter);

        LocalDate currentDate = LocalDate.now();
        final String season = seasonToLoad();

        swipeLayout = findViewById(R.id.swipe_layout);

        // a screen seen before: the remembered list is shown at once, no shimmer
        final boolean cached = cachedList.hasCache(datum);
        cachedList.restore(datum, adapter, recyclerView, shimmerFrameLayout);
        cachedList.onCommit(datum, () -> {
            swipeLayout.setRefreshing(false);
            hideShimmer(recyclerView, shimmerFrameLayout);
        });

        swipeLayout.setOnRefreshListener(() -> {
            if (!networkNotice.ensureOnline(this)) {
                swipeLayout.setRefreshing(false);
                return;
            }

            boolean hasData = !datum.isEmpty();

            if (!hasData) {
                recyclerView.setVisibility(View.GONE);
                shimmerFrameLayout.setVisibility(View.VISIBLE);
                shimmerFrameLayout.startShimmer();
            }

            getTeamStanding(season, hasData);
        });

        showDrivers = findViewById(R.id.showDriver);
        showDrivers.setOnClickListener(v -> startActivity_getSeason(driversStandingsActivity.class));

        showSchedule = findViewById(R.id.showSchedule);
        showSchedule.setOnClickListener(v -> startActivity_getSeason(scheduleActivity.class));

        showHomePage = findViewById(R.id.showHomePage);
        showHomePage.setOnClickListener(v -> {
            Intent intent = new Intent(teamsStandingsActivity.this, MainActivity.class);
            teamsStandingsActivity.this.startActivity(intent);
            overridePendingTransition(0, 0);
        });

        showAccount = findViewById(R.id.showAccount);
        showAccount.setOnClickListener(v -> openAccountOrLogin());


        ImageButton backButton = findViewById(R.id.backButton);
        backButton.setOnClickListener(v -> finish());

        getTeamStanding(season, cached);

        WindowInsetsControllerCompat windowInsetsController =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        windowInsetsController.setAppearanceLightStatusBars(false);

    }

    private void setupTeamsInsets() {
        View root = findViewById(R.id.teams_root);
        View header = findViewById(R.id.header);
        View footer = findViewById(R.id.footer_container);
        View scrollContent = findViewById(R.id.teams_scroll_content);

        final int rootLeft = root.getPaddingLeft();
        final int rootTop = root.getPaddingTop();
        final int rootRight = root.getPaddingRight();

        final int headerLeft = header.getPaddingLeft();
        final int headerTop = header.getPaddingTop();
        final int headerRight = header.getPaddingRight();
        final int headerBottom = header.getPaddingBottom();

        final int contentLeft = scrollContent.getPaddingLeft();
        final int contentTop = scrollContent.getPaddingTop();
        final int contentRight = scrollContent.getPaddingRight();

        final float density = getResources().getDisplayMetrics().density;
        final int footerGap = Math.round(1 * density);
        final int contentGap = Math.round(12 * density);

        final int[] bottomInset = {0};

        Runnable updateContentPadding = () -> {
            int reserve = footer.getHeight()
                    + bottomInset[0]
                    + footerGap
                    + contentGap;

            if (scrollContent.getPaddingBottom() != reserve) {
                scrollContent.setPadding(
                        contentLeft,
                        contentTop,
                        contentRight,
                        reserve
                );
            }
        };

        footer.addOnLayoutChangeListener(
                (view, left, top, right, bottom,
                 oldLeft, oldTop, oldRight, oldBottom) ->
                        updateContentPadding.run()
        );

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets safeInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout()
            );

            view.setPadding(
                    rootLeft + safeInsets.left,
                    rootTop,
                    rootRight + safeInsets.right,
                    0
            );

            header.setPadding(
                    headerLeft,
                    headerTop + safeInsets.top,
                    headerRight,
                    headerBottom
            );

            bottomInset[0] = safeInsets.bottom;

            ViewGroup.MarginLayoutParams params =
                    (ViewGroup.MarginLayoutParams) footer.getLayoutParams();

            int margin = safeInsets.bottom + footerGap;

            if (params.bottomMargin != margin) {
                params.bottomMargin = margin;
                footer.setLayoutParams(params);
            }

            updateContentPadding.run();

            return WindowInsetsCompat.CONSUMED;
        });

        ViewCompat.requestApplyInsets(root);
    }

    private void openAccountOrLogin() {
        if (accountNavigationInProgress) return;

        // Сохраняем ваш механизм обязательного повторного входа.
        if (authSessionGate.redirectIfRequired(this, currentSeason)) {
            return;
        }

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            startActivity_getSeason(logInPageActivity.class);
            return;
        }

        String checkedUid = user.getUid();

        accountNavigationInProgress = true;
        showAccount.setEnabled(false);

        FirebaseDatabase.getInstance()
                .getReference("users")
                .child(checkedUid)
                .get()
                .addOnCompleteListener(task -> {
                    accountNavigationInProgress = false;

                    if (isFinishing() || isDestroyed()) return;

                    showAccount.setEnabled(true);

                    if (!task.isSuccessful()) {
                        Log.e(
                                "AccountNavigation",
                                "Не удалось проверить профиль",
                                task.getException()
                        );

                        Toast.makeText(
                                this,
                                getString(R.string.account_open_error),
                                Toast.LENGTH_SHORT
                        ).show();
                        return;
                    }

                    // Сессия могла измениться во время запроса.
                    FirebaseUser current =
                            FirebaseAuth.getInstance().getCurrentUser();

                    if (current == null ||
                            !checkedUid.equals(current.getUid())) {
                        startActivity_getSeason(logInPageActivity.class);
                        return;
                    }

                    DataSnapshot snapshot = task.getResult();

                    Boolean migrationComplete =
                            snapshot.child("usernameMigrationComplete")
                                    .getValue(Boolean.class);

                    String username =
                            snapshot.child("username")
                                    .getValue(String.class);

                    boolean profileReady =
                            snapshot.exists()
                                    && Boolean.TRUE.equals(migrationComplete)
                                    && username != null
                                    && !username.trim().isEmpty();

                    if (profileReady) {
                        startActivity_getSeason(accountPageActivity.class);
                    } else {
                        startActivity_getSeason(logInPageActivity.class);
                    }
                });
    }

    private void startActivity_getSeason(Class<?> target) {
        String season = currentSeason;

        if (season == null || season.trim().isEmpty()) {
            season = String.valueOf(java.time.LocalDate.now().getYear());
        }

        Intent intent = new Intent(this, target);
        intent.putExtra("currentSeason", season);
        startActivity(intent);
        overridePendingTransition(0, 0);
    }

    /** The season of the title, the request and the remembered list: always the same one. */
    private String seasonToLoad() {
        if (mCurrentSeason != null && !mCurrentSeason.trim().isEmpty()) {
            return mCurrentSeason.trim();
        }

        return Integer.toString(LocalDate.now().getYear());
    }

    private void getTeamStanding(String currentYear, boolean silent){
        final int token = ++loadToken;

        if (silent) {
            cachedList.beginReload(datum);
        }

        // the table, the line-ups and the teams are asked at once, not team after team
        final Load load = new Load(currentYear, silent, token);

        standingsRepository.load(standingsRepository.Kind.CONSTRUCTORS, currentYear, null,
                table -> {
                    load.table = table;
                    load.oneDone();
                });

        rootRef.child("driverLineUp").child("season").child(currentYear).get()
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        load.lineUp = task.getResult();
                    } else {
                        Log.w("teamStandingsError", "Line-up is not available", task.getException());
                    }

                    load.oneDone();
                });

        rootRef.child("constructors").orderByChild("lastSeasonPos").get()
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        load.constructors = task.getResult();
                    } else {
                        Log.w("teamStandingsError", "Teams are not available", task.getException());
                    }

                    load.oneDone();
                });
    }

    /**
     * What one load of the screen waits for: the table of the season, the line-ups of all teams
     * (driverLineUp/season/{year}) and all teams (constructors, in the order of lastSeasonPos).
     * The list is built from the three when the last of them has answered, and handed over once.
     */
    private final class Load {
        final String season;
        final boolean silent;
        final int token;
        int pending = 3;

        /** Null when no source had the table. */
        standingsRepository.Table table;

        /** Null when the line-ups could not be read: the teams are shown without drivers. */
        DataSnapshot lineUp;

        /** Null when the teams could not be read: the default colour is used. */
        DataSnapshot constructors;

        Load(String season, boolean silent, int token) {
            this.season = season;
            this.silent = silent;
            this.token = token;
        }

        void oneDone() {
            if (--pending > 0) {
                return;
            }

            if (table == null) {
                showLoadFailed(token);
                return;
            }

            if (isFinishing() || isDestroyed() || token != loadToken) {
                return;
            }

            try {
                JSONObject MRData = table.json.getJSONObject("MRData");
                List<teamsList> items;

                if (!MRData.getString("total").equals("0")) {
                    items = teamsFromStandings(season, MRData, lineUp, constructors);
                } else if (constructors != null) {
                    // the season has not started: the teams of the last season, in their order
                    items = teamsBeforeTheSeason(season, constructors, lineUp);
                } else {
                    showLoadFailed(token);
                    return;
                }

                if (items.isEmpty()) {
                    showLoadFailed(token);
                    return;
                }

                deliverTeams(items, silent, token);
            } catch (JSONException error) {
                Log.e("teamStandingsError", String.valueOf(error.getMessage()));
                showLoadFailed(token);
            }
        }
    }

    private void showLoadFailed(int token) {
        if (token != loadToken) return;

        swipeLayout.setRefreshing(false);
        if (!datum.isEmpty()) {
            hideShimmer(recyclerView, shimmerFrameLayout); // bring the old list back
        }
        Toast.makeText(teamsStandingsActivity.this,
                getString(R.string.smth_wrong_text), Toast.LENGTH_SHORT).show();
    }

    /** The teams of the table: the drivers from the line-up, the colour from the team itself. */
    private List<teamsList> teamsFromStandings(String currentYear, JSONObject MRData,
                                               DataSnapshot lineUp, DataSnapshot constructors)
            throws JSONException {
        List<teamsList> items = new ArrayList<>();
        JSONObject StandingsTable = MRData.getJSONObject("StandingsTable");
        JSONArray StandingsLists = StandingsTable.getJSONArray("StandingsLists");

        for (int i = 0; i < StandingsLists.length(); i++) {
            JSONArray ConstructorStandings = StandingsLists.getJSONObject(i)
                    .getJSONArray("ConstructorStandings");

            for (int j = 0; j < ConstructorStandings.length(); j++) {
                JSONObject standing = ConstructorStandings.getJSONObject(j);
                String constructorName = standing.getJSONObject("Constructor").getString("name");
                String position = standing.getString("positionText");
                String points = standing.getString("points");
                String constructorId = standing.getJSONObject("Constructor").getString("constructorId");

                StorageReference mTeamCar = storageRef.child("teams/" + constructorId.toLowerCase() + "_"  + currentYear + ".png");

                teamsList smth = new teamsList(constructorName, position, points, constructorId, false);
                smth.setDrivers(driversOf(lineUp, constructorId));
                smth.setSeason(mCurrentSeason);
                smth.setImageUrl(mTeamCar);
                smth.setTeamColor(colorOrDefault(constructors == null ? null
                        : constructors.child(constructorId).child("darkColor").getValue(String.class)));
                items.add(smth);
            }
        }

        return items;
    }

    /** The first row is the empty header of the list, then the teams in the order of lastSeasonPos. */
    private List<teamsList> teamsBeforeTheSeason(String currentYear, DataSnapshot constructors,
                                                 DataSnapshot lineUp) {
        List<teamsList> items = new ArrayList<>();

        ArrayList<String> firstTeam = new ArrayList<>();
        firstTeam.add("");
        firstTeam.add("");
        teamsList first = new teamsList("","","","", true);
        first.setDrivers(firstTeam);
        items.add(first);

        for (DataSnapshot child : constructors.getChildren()) {
            String constructorId = child.child("constructorId").getValue(String.class);

            if (constructorId == null) {
                constructorId = child.getKey();
            }

            if (constructorId == null) {
                continue;
            }

            String constructorsName = child.child("name").getValue(String.class);

            final String constructorColor = teamColors.put(
                    constructorId,
                    child.child("darkColor").getValue(String.class)
            );

            StorageReference mTeamCar = storageRef.child("teams/" + constructorId.toLowerCase() + "_"  + currentYear + ".png");

            teamsList smth = new teamsList(constructorsName, "", "", constructorId, true);
            smth.setSeason(currentYear);
            smth.setDrivers(driversOf(lineUp, constructorId));
            smth.setImageUrl(mTeamCar);
            smth.setTeamColor(teamColors.hex(constructorColor));
            items.add(smth);
        }

        return items;
    }

    private static ArrayList<String> driversOf(DataSnapshot lineUp, String constructorId) {
        ArrayList<String> teamDrivers = new ArrayList<>();

        if (lineUp != null) {
            for (DataSnapshot driverDataSnapshot : lineUp.child(constructorId).child("drivers").getChildren()) {
                String driverFullname = driverDataSnapshot.getKey();
                teamDrivers.add(driverFullname);
            }
        }

        return teamDrivers;
    }

    /** All the teams at once: one sort and one refresh of the list instead of one per team. */
    private void deliverTeams(List<teamsList> items, boolean silent, int token) {
        if (token != loadToken) {
            return;
        }

        // while a remembered list is on screen the new items are collected on the side
        cachedList.expect(datum, items.size());

        for (teamsList item : items) {
            datum.add(item);
        }

        sortStandings();
        adapter.notifyDataSetChanged();

        if (!silent) {
            hideShimmer(recyclerView, shimmerFrameLayout);
        }
    }

    // standings come back from Firebase in arbitrary order: keep the list sorted by position
    private void sortStandings() {
        java.util.Collections.sort(datum, (a, b) -> Integer.compare(positionOf(a), positionOf(b)));
    }

    private static String colorOrDefault(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "#303030";
        return raw.startsWith("#") ? raw : "#" + raw;
    }

    private static int positionOf(teamsList team) {
        try {
            return Integer.parseInt(team.getPosition().trim());
        } catch (RuntimeException error) {
            return Integer.MAX_VALUE;
        }
    }

    public static String getLocalizedCity(String cityName) {
        Map<String, String> cityTranslations = new HashMap<>();
        cityTranslations.put("Melbourne", "Мельбурн");
        cityTranslations.put("Austin", "Остин");
        cityTranslations.put("Sakhir", "Сахир");
        cityTranslations.put("Baku", "Баку");
        cityTranslations.put("Barcelona", "Барселона");
        cityTranslations.put("Hockenheim", "Хоккенхайм");
        cityTranslations.put("Budapest", "Будапешт");
        cityTranslations.put("Imola", "Имола");
        cityTranslations.put("Sao Paulo", "Сан-Паулу");
        cityTranslations.put("Istanbul", "Стамбул");
        cityTranslations.put("Jeddah", "Джедда");
        cityTranslations.put("Lusail", "Лусаил");
        cityTranslations.put("Magny-Cours", "Маньи-Кур");
        cityTranslations.put("Singapore", "Сингапур");
        cityTranslations.put("Miami", "Майами");
        cityTranslations.put("Monaco", "Монако");
        cityTranslations.put("Monza", "Монца");
        cityTranslations.put("Scarperia e San Piero", "Скарперия и Сан-Пьеро");
        cityTranslations.put("Nürburg", "Нюрбург");
        cityTranslations.put("Portimão", "Портиман");
        cityTranslations.put("Spielberg", "Шпильберг");
        cityTranslations.put("Le Castellet", "Ле Кастелле");
        cityTranslations.put("Mexico City", "Мехико");
        cityTranslations.put("Sepang", "Сепанг");
        cityTranslations.put("Shanghai", "Шанхай");
        cityTranslations.put("Silverstone", "Сильверстоун");
        cityTranslations.put("Spa Francorchamps", "Спа-Франкоршам");
        cityTranslations.put("Sochi", "Сочи");
        cityTranslations.put("Suzuka", "Судзука");
        cityTranslations.put("Las Vegas", "Лас-Вегас");
        cityTranslations.put("Montreal", "Монреаль");
        cityTranslations.put("Yas Marina", "Абу-Даби");
        cityTranslations.put("Zandvoort", "Зандворт");
        cityTranslations.put("Madrid", "Мадрид");
        return cityTranslations.getOrDefault(cityName, cityName);
    }

    public static ArrayList<String> localizeLocality(String locality, String country, Context context){
        ArrayList<String> results = new ArrayList<>();
        String fullPlace;
        String cityName;

        cityName = getLocalizedCity(locality);
        String countryCode = getCountryCode(country.toLowerCase());
        Locale locale = new Locale("ru", "RU");
        String localizedCountry = new Locale("", countryCode).getDisplayCountry(locale);

        if (locality.equals(country)){
            fullPlace = cityName;
        }else{
            fullPlace = cityName + ", " + localizedCountry;
        }

        results.add(localizedCountry);
        results.add(cityName);
        results.add(fullPlace);
        return results;
    }
}
