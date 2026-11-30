package com.example.f1app;

import static com.example.f1app.MainActivity.checkLightTheme;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class teamPageActivity extends AppCompatActivity {
    private TextView teamName;
    private ProgressBar progressBar;
    private CoordinatorLayout contentLayout;
    private ToggleButton likeButton;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.team_page);
        setupTeamInsets();

        networkNotice.showIfOffline(teamPageActivity.this);

        contentLayout = findViewById(R.id.content_layout);
        progressBar = findViewById(R.id.progressBar);
        TextView teamNameFull = findViewById(R.id.teamNameFull);
        ImageView teamLogo = findViewById(R.id.teamLogo);
        ImageView team_car = findViewById(R.id.team_car);
        teamName = findViewById(R.id.teamName);
        likeButton = findViewById(R.id.like_button);

        ImageButton backButton = findViewById(R.id.backButton);
        backButton.setOnClickListener(v -> finish());

        WindowInsetsControllerCompat windowInsetsController =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        windowInsetsController.setAppearanceLightStatusBars(false);

        if (getIntent().getExtras() != null && !getIntent().getExtras().isEmpty()){
            Bundle bundle = getIntent().getExtras();
            String mTeamId = bundle.getString("teamId");
            String mTeamName = bundle.getString("teamName");
            String mCurrentSeason = bundle.getString("currentSeason");

            FirebaseStorage storage = FirebaseStorage.getInstance();
            StorageReference storageRef = storage.getReference();

            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user!=null){
                isFavouriteValue("choiceTeam", mTeamName,
                        likeButton,teamPageActivity.this);
                likeButton.setOnClickListener(view -> {
                    if(likeButton.isChecked()){
                        saveChoice("choiceTeam", mTeamName,
                                likeButton, teamPageActivity.this);
                    }else{
                        deleteChoice("choiceTeam", mTeamName,
                                likeButton, teamPageActivity.this);
                    }
                });
            }

            setupCompare(mTeamId, mCurrentSeason);

            LocalDate currentDate = LocalDate.now();
            String currentYear = Integer.toString(currentDate.getYear());

            // the drivers of the team are remembered: a repeat visit opens the page at once
            final String pageCacheKey = "teamPage|" + mTeamId + "|" + currentYear;
            final List<String> cachedDrivers = cachedList.recall(pageCacheKey);
            final boolean fromCache = cachedDrivers != null && !cachedDrivers.isEmpty();

            if (fromCache) {
                init(createTeamPageBundle(
                        mTeamId, mTeamName, new ArrayList<>(cachedDrivers), mCurrentSeason), true);
            }

            ArrayList<String> teamDrivers = new ArrayList<>();
            DatabaseReference rootRef = FirebaseDatabase.getInstance().getReference();
            rootRef.child("results/season/" + currentYear).addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(@NonNull DataSnapshot snapshot) {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    for (DataSnapshot driverSnap: snapshot.getChildren()){
                        String driverName = driverSnap.getKey();
                        for (DataSnapshot raceSnaps: driverSnap.getChildren()){
                            if (mTeamId.equals(raceSnaps.child("TeamId").getValue(String.class))){
                                teamDrivers.add(driverName);
                                break;
                            }
                        }
                    }

                    if (!teamDrivers.isEmpty()) {
                        cachedList.remember(pageCacheKey, teamDrivers);
                    }

                    if (!fromCache) {
                        init(createTeamPageBundle(
                                mTeamId, mTeamName, teamDrivers, mCurrentSeason), false);
                    }
                }

                @Override
                public void onCancelled(@NonNull DatabaseError error) {

                }
            });

            teamNameFull.setText(mTeamName);
            int headerYear;

            try {
                headerYear = Integer.parseInt(mCurrentSeason);
            } catch (RuntimeException error) {
                headerYear = LocalDate.now().getYear();
            }

            latestSeasonImages.loadTeam(
                    team_car,
                    mTeamId,
                    headerYear
            );

            StorageReference mTeamLogo;

            switch(mTeamId){
                case "alpine":
                case "williams":
                case "cadillac":
                case "audi":
                    mTeamLogo = storageRef.child("teams/" + mTeamId.toLowerCase() + "_logo_alt.png");
                    break;
                default:
                    mTeamLogo = storageRef.child("teams/" + mTeamId.toLowerCase() + "_logo.png");
            }

            GlideApp.with(getApplicationContext())
                    .load(mTeamLogo)
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .skipMemoryCache(true)
                    .transition(DrawableTransitionOptions.withCrossFade())
                    .error(R.drawable.placeholder)
                    .into(teamLogo);

            setupToolbar(mTeamName);
        }
    }

    private Bundle createTeamPageBundle(
            String teamId,
            String teamName,
            ArrayList<String> teamDrivers,
            String currentSeason) {

        Bundle teamPageBundle = new Bundle();
        teamPageBundle.putString("teamId", teamId);
        teamPageBundle.putString("teamName", teamName);
        teamPageBundle.putStringArrayList("teamDrivers", teamDrivers);
        teamPageBundle.putString("currentSeason", currentSeason);

        return teamPageBundle;
    }

    private void setupCompare(String teamId, String season) {
        final String requestKey = "team_compare_pick";

        getSupportFragmentManager().setFragmentResultListener(requestKey, this, (key, result) -> {
            String other = result.getString(comparePickerSheet.KEY);
            if (other == null) return;

            Intent intent = new Intent(this, compareActivity.class);
            intent.putExtra(compareActivity.EXTRA_TYPE, compareParticipant.TEAM);
            intent.putExtra(compareActivity.EXTRA_FIRST, teamId);
            intent.putExtra(compareActivity.EXTRA_SECOND, other);
            intent.putExtra(compareActivity.EXTRA_SEASON, season);
            startActivity(intent);
        });

        findViewById(R.id.compare_button).setOnClickListener(v ->
                comparePickerSheet.show(getSupportFragmentManager(),
                        compareParticipant.TEAM, teamId, requestKey));
    }

    private void setupToolbar(String mTeamName) {
        CollapsingToolbarLayout collapsingToolbarLayout = findViewById(R.id.collapsing_toolbar);
        AppBarLayout appBarLayout = findViewById(R.id.appbar);

        if (!checkLightTheme(teamPageActivity.this)) {
            appBarLayout.setBackground(ContextCompat.getDrawable(teamPageActivity.this, R.drawable.black_gradient));
            collapsingToolbarLayout.setBackground(ContextCompat.getDrawable(teamPageActivity.this, R.drawable.black_gradient));
        }

        appBarLayout.setExpanded(true, true);
        Toolbar toolbar = findViewById(R.id.toolbar);
        appBarLayout.addOnOffsetChangedListener(new AppBarLayout.OnOffsetChangedListener() {
                                                    boolean isShow = true;
                                                    int scrollRange = -1;

                                                    @Override
                                                    public void onOffsetChanged(AppBarLayout appBarLayout, int verticalOffset) {
                                                        if (scrollRange == -1) {
                                                            scrollRange = appBarLayout.getTotalScrollRange();
                                                        }
                                                        if (scrollRange + verticalOffset == 0) {
                                                            teamName.setText(mTeamName);
                                                            if (!checkLightTheme(teamPageActivity.this)) {
                                                                toolbar.setBackgroundColor(
                                                                        ContextCompat.getColor(getApplicationContext(), R.color.darkest_grey));
                                                            } else {
                                                                toolbar.setBackgroundColor(
                                                                        ContextCompat.getColor(getApplicationContext(), R.color.dark_blue));
                                                            }
                                                            isShow = true;
                                                        } else if (isShow) {
                                                            teamName.setText(" ");
                                                            toolbar.setBackgroundColor(
                                                                    ContextCompat.getColor(
                                                                            getApplicationContext(),
                                                                            android.R.color.transparent
                                                                    )
                                                            );
                                                            isShow = false;
                                                        }
                                                    }
                                                }
        );
    }

    private void setupTeamInsets() {
        View root = findViewById(R.id.main_content);
        View appBar = findViewById(R.id.appbar);

        final int rootLeft = root.getPaddingLeft();
        final int rootTop = root.getPaddingTop();
        final int rootRight = root.getPaddingRight();
        final int rootBottom = root.getPaddingBottom();

        final int appBarLeft = appBar.getPaddingLeft();
        final int appBarTop = appBar.getPaddingTop();
        final int appBarRight = appBar.getPaddingRight();
        final int appBarBottom = appBar.getPaddingBottom();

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

            appBar.setPadding(
                    appBarLeft,
                    appBarTop + safeInsets.top,
                    appBarRight,
                    appBarBottom
            );

            return WindowInsetsCompat.CONSUMED;
        });

        ViewCompat.requestApplyInsets(root);
    }

    public static void saveChoice(String field, String valueOrNull,
                           ToggleButton toggleButton, Context context) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            toggleButton.setOnClickListener(view -> {
                toggleButton.setChecked(false);
            });

            if ("choiceTeam".equals(field)) {
                showMessage(context, context.getString(R.string.team_save_error_login_text));
            }

            if ("choiceDriver".equals(field)) {
                showMessage(context, context.getString(R.string.driver_save_error_login_text));
            }

            return;
        }

        String uid = user.getUid();

        DatabaseReference userRef =
                FirebaseDatabase.getInstance()
                        .getReference()
                        .child("users")
                        .child(uid);

        userRef.child(field)
                .setValue(valueOrNull)
                .addOnSuccessListener(unused -> {
                    notifyWidgets(context, field);

                    if (screenClosed(context)) return;

                    if ("choiceTeam".equals(field)) {
                        showMessage(context,
                                valueOrNull + " " + context.getString(R.string.team_save_succ_text));
                    }

                    if ("choiceDriver".equals(field)) {
                        showMessage(context,
                                valueOrNull + " " + context.getString(R.string.driver_save_succ_text));
                    }
                })
                .addOnFailureListener(error -> {
                    if (screenClosed(context)) return;

                    showMessage(
                            context,
                            context.getString(R.string.smth_wrong_text)
                    );
                });
    }

    public static void showMessage(Context context, String message) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }

    private static void notifyWidgets(Context context, String field) {
        if (!"choiceDriver".equals(field) && !"choiceTeam".equals(field)) {
            return;
        }

        Context app = context.getApplicationContext();

        if (widgetRegistry.hasFavorite(app)) {
            widgetRefreshWorker.runFresh(app);
        }
    }

    private static boolean screenClosed(Context context) {
        return context instanceof Activity
                && (((Activity) context).isFinishing() || ((Activity) context).isDestroyed());
    }

    public static void deleteChoice(String field, String valueOrNull,
                                    ToggleButton toggleButton, Context context) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            toggleButton.setOnClickListener(view -> {
                toggleButton.setChecked(false);
            });

            if ("choiceTeam".equals(field)) {
                showMessage(context, context.getString(R.string.team_save_error_login_text));
            }

            if ("choiceDriver".equals(field)) {
                showMessage(context, context.getString(R.string.driver_save_error_login_text));
            }

            return;
        }

        String uid = user.getUid();

        DatabaseReference userRef =
                FirebaseDatabase.getInstance()
                        .getReference()
                        .child("users")
                        .child(uid);

        userRef.child(field)
                .setValue(null)
                .addOnSuccessListener(unused -> {
                    notifyWidgets(context, field);

                    if (context instanceof Activity
                            && (((Activity) context).isFinishing()
                            || ((Activity) context).isDestroyed())) {
                        return;
                    }

                    if (context instanceof Activity
                            && (((Activity) context).isFinishing()
                            || ((Activity) context).isDestroyed())) {
                        return;
                    }

                    if ("choiceTeam".equals(field)) {
                        showMessage(context,
                                valueOrNull + " " + context.getString(R.string.team_delete_succ_text));
                    }

                    if ("choiceDriver".equals(field)) {
                        showMessage(context,
                                valueOrNull + " " + context.getString(R.string.driver_delete_succ_text));
                    }
                })
                .addOnFailureListener(error -> {
                    if (context instanceof Activity
                            && (((Activity) context).isFinishing()
                            || ((Activity) context).isDestroyed())) {
                        return;
                    }

                    showMessage(context,context.getString(R.string.smth_wrong_text));
                });
    }

    public static void isFavouriteValue(String field, String valueOrNull,
                                        ToggleButton toggleButton, Context context){
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            toggleButton.setChecked(false);
            return;
        }

        String uid = user.getUid();

        DatabaseReference userRef =
                FirebaseDatabase.getInstance()
                        .getReference()
                        .child("users")
                        .child(uid);

        userRef.child(field).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String choice = snapshot.getValue(String.class);
                toggleButton.setChecked(valueOrNull.equals(choice));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                toggleButton.setChecked(false);
                Log.e("Firebase", "Ошибка чтения: " + error.getMessage());
            }
        });
    }

    private void init(Bundle teamPageBundle, boolean instant) {
        ViewPager2 myViewPager2 = findViewById(R.id.viewPager2);
        viewPagerAdapter adapter = new viewPagerAdapter(this);
        teamStatsFragment teamStatsFragment = new teamStatsFragment();
        teamStatsFragment.setArguments(teamPageBundle);
        adapter.addFragment(teamStatsFragment);
        teamResultsFragment teamResultsFragment = new teamResultsFragment();
        teamResultsFragment.setArguments(teamPageBundle);
        adapter.addFragment(teamResultsFragment);
        myViewPager2.setAdapter(adapter);

        View child = myViewPager2.getChildAt(0);
        if (child instanceof RecyclerView) {
            child.setOverScrollMode(View.OVER_SCROLL_NEVER);
        }

        TabLayout tabLayout = findViewById(R.id.tab_layout);
        tabLayout.setTag("sticky");
        TabLayoutMediator tabLayoutMediator= new TabLayoutMediator(tabLayout, myViewPager2, (tab, position) -> {
            if (position == 0){
                tab.setText(getResources().getString(R.string.stats_text));
            }
            else{
                tab.setText(getResources().getString(R.string.results_text));
            }
        });
        tabLayoutMediator.attach();

        if (instant) {
            contentLayout.setVisibility(View.VISIBLE);
            progressBar.setVisibility(View.GONE);
            return;
        }

        progressBar.animate()
                .setDuration(500)
                .withEndAction(() -> {
                    contentLayout.setVisibility(View.VISIBLE);
                    progressBar.setVisibility(View.GONE);
                })
                .start();
    }
}