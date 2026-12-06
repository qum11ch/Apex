package com.example.f1app;


import static com.example.f1app.MainActivity.getStringByName;
import static com.example.f1app.concludedRaceScheduleFragment.deleteRace;
import static com.example.f1app.concludedRaceScheduleFragment.isSavedRace;
import static com.example.f1app.concludedRaceScheduleFragment.saveRace;
import static com.example.f1app.teamPageActivity.showMessage;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.ToggleButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.AppBarLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

public class futureRaceScheduleFragment extends Fragment {
    private List<scheduleData> datum;
    private TextView days_countdown;
    private TextView hrs_countdown;
    private TextView mns_countdown;
    private TextView countdown_header;
    private scheduleAdapter adapter;
    private long diffEnd;
    private ToggleButton saveRaceButton;
    private LocalDate currentDate;
    private String fullRaceName_key;
    private String mRaceName;
    private String mYear;
    private static final long HOUR = 3600*1000;
    private static final long SPRINT_QUALI_DIFF = 44*60*1000;
    private CountDownTimer currentTimer;
    private volatile boolean isFragmentActive = true;

    public futureRaceScheduleFragment() {
        // required empty public constructor.
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.future_race_schedule_fragment, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        EdgeInsets.applyBottom(view.findViewById(R.id.nestedScrollView));

        days_countdown = view.findViewById(R.id.days_countdown);
        hrs_countdown = view.findViewById(R.id.hrs_countdown);
        mns_countdown = view.findViewById(R.id.mns_countdown);
        countdown_header = view.findViewById(R.id.countdown_header);
        Button predictButton = view.findViewById(R.id.predict_button);
        TextView raceStatus = view.findViewById(R.id.raceStatus);
        saveRaceButton = view.findViewById(R.id.saveRace);

        Button weekendPredictionsButton = view.findViewById(R.id.weekend_predictions_button);

        RecyclerView recyclerView = view.findViewById(R.id.recyclerview_schedule);
        // recyclerView.setHasFixedSize(true);
        LinearLayoutManager linearLayoutManager = new LinearLayoutManager(requireContext());
        recyclerView.setLayoutManager(linearLayoutManager);

        if (!getArguments().isEmpty()){
            //String mCircuitId = getArguments().getString("circuitId");
            mRaceName = getArguments().getString("raceName");

            String mFutureRaceStartDay = getArguments().getString("futureRaceStartDay");
            String mFutureRaceEndDay = getArguments().getString("futureRaceEndDay");
            String mRound = getArguments().getString("roundCount");
            //String mCountry = getArguments().getString("raceCountry");
            String mRaceStartDate = getArguments().getString("dateStart");
            String mRaceEndDate = getArguments().getString("dateEnd");
            mYear = getArguments().getString("gpYear");
            boolean isCanceled = getArguments().getBoolean("isCanceled");

            if (isCanceled){
                raceStatus.setVisibility(View.VISIBLE);
            }else{
                raceStatus.setVisibility(View.GONE);
            }


            FirebaseDatabase database = FirebaseDatabase.getInstance();
            DatabaseReference rootRef = database.getReference();
            rootRef.child("status").addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(@NonNull DataSnapshot snapshot) {
                    if (!isAdded()) return;

                    Boolean enablePredicts = snapshot.child("enablePredicts").getValue(Boolean.class);
                    boolean firstRound = mRound != null && "1".equals(mRound.trim());
                    boolean allowed = Boolean.TRUE.equals(enablePredicts) && !firstRound;

                    predictButton.setVisibility(allowed ? View.VISIBLE : View.GONE);
                }

                @Override
                public void onCancelled(@NonNull DatabaseError error) {
                    Log.e("MainActivityError", error.getMessage());
                }
            });

            predictButton.setOnClickListener(v -> {
                if (!isAdded()) return;
                neuroAccess.open(requireActivity(), "Q", mRaceName, mYear);
            });

            setupWeekendPredictions(
                    weekendPredictionsButton,
                    mYear,
                    mRound);

            TextView day_start = view.findViewById(R.id.day_start);
            TextView day_end = view.findViewById(R.id.day_end);
            TextView month = view.findViewById(R.id.month);

            DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("yyyy-M-d");
            LocalDate dateStart = LocalDate.parse(mRaceStartDate, dateFormatter);
            LocalDate dateEnd = LocalDate.parse(mRaceEndDate, dateFormatter);

            String monthStartFull = dateStart.format(DateTimeFormatter.ofPattern("MMMM"));
            String monthEndFull = dateEnd.format(DateTimeFormatter.ofPattern("MMMM"));

            fullRaceName_key = mYear + "_" + mRaceName.replace(" ", "");

            fullRaceName_key = mYear + "_" + mRaceName.replace(" ", "");

            currentDate = LocalDate.now();

            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

            if (user != null) {
                isSavedRace(fullRaceName_key, saveRaceButton, getContext());
            } else {
                saveRaceButton.setChecked(false);
            }

            saveRaceButton.setOnClickListener(view2 -> {
                FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

                if (current == null) {
                    saveRaceButton.setChecked(false);
                    showMessage(requireContext(), getString(R.string.race_save_error_login_text));
                    return;
                }

                if (saveRaceButton.isChecked()) {
                    saveRace(currentDate,
                            fullRaceName_key,
                            mRaceName,
                            mYear,
                            saveRaceButton,
                            getContext());
                } else {
                    deleteRace(fullRaceName_key, saveRaceButton, getContext());
                }
            });

            if(monthStartFull.equals(monthEndFull)){
                month.setText(monthStartFull);
            }
            else{
                String monthAll = monthStartFull + " - " + monthEndFull;
                month.setText(monthAll);
            }

            day_start.setText(mFutureRaceStartDay);
            day_end.setText(mFutureRaceEndDay);

            LocalDate currentDate = LocalDate.now();
            String currentYear = Integer.toString(currentDate.getYear());

            datum = new ArrayList<>();

            adapter = new scheduleAdapter(getActivity(), datum, false);
            recyclerView.setAdapter(adapter);
            adapter.setOnSessionClick(sessionKey -> {
                for (scheduleData item : datum) {
                    if (sessionKey.equals(item.getEventName()) && item.getResults() != null) {
                        sessionResultsSheet.show(getParentFragmentManager(),
                                getString(getStringByName(sessionKey + "_text")), sessionKey, item.getResults());
                        return;
                    }
                }
            });
            adapter.setOnWeatherClick((key, weather) -> weatherSheet.show(
                    requireContext(), getString(getStringByName(key + "_text")), weather));

            getRaceSchedule(mRaceName, mYear);
            loadWeekendWeather(view, mYear);
            futureHeaderInfo.loadHistory(view, currentYear, getArguments().getString("circuitId"));

            //CollapsingToolbarLayout collapsingToolbarLayout = view.findViewById(R.id.collapsing_toolbar);
            AppBarLayout appBarLayout = view.findViewById(R.id.appbar);
            appBarLayout.setExpanded(true,true);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (currentTimer != null) {
            currentTimer.cancel();
            currentTimer = null;
        }
        isFragmentActive = false;
    }

    private void loadWeekendWeather(View root, String season) {
        TextView note = root.findViewById(R.id.weather_note);

        weekendWeather.load(requireContext(), season, mRaceName, (byKey, text) -> {
            if (!isAdded()) return;

            adapter.setWeather(byKey);
            futureHeaderInfo.bindWeather(root, byKey.get("race_event"));
            sourceLink.apply(note, text);
            note.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        });
    }

    private void setupWeekendPredictions(Button button, String season, String roundText) {
        button.setVisibility(View.GONE);

        final int round;
        try {
            round = Integer.parseInt(roundText);
        } catch (Exception e) {
            return;
        }
        if (season == null) return;

        button.setOnClickListener(v -> {
            if (!isAdded()) return;
            weekendPredictionsSheet.newInstance(season, round)
                    .show(getParentFragmentManager(), "weekend_predictions");
        });

        FirebaseDatabase.getInstance().getReference("userPredictions")
                .orderByChild("raceRound").equalTo(round)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!isAdded()) return;

                        long now = System.currentTimeMillis();
                        boolean found = false;

                        for (DataSnapshot child : snapshot.getChildren()) {
                            if (!"weekend".equals(child.child("category").getValue(String.class))) continue;
                            if (!season.equals(String.valueOf(child.child("season").getValue()))) continue;

                            String status = child.child("status").getValue(String.class);
                            if (status != null && !"open".equals(status)) continue;

                            Long deadline = child.child("deadline").getValue(Long.class);
                            if (deadline == null || deadline <= now) continue;

                            found = true;
                            break;
                        }

                        button.setVisibility(found ? View.VISIBLE : View.GONE);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        button.setVisibility(View.GONE);
                    }
                });
    }

    private void getRaceSchedule(String raceName, String currentYear){
        LinkedHashMap<String, String> eventsCountdown = new LinkedHashMap<>();
        DatabaseReference rootRef = FirebaseDatabase.getInstance().getReference();
        rootRef.child("/schedule/season/" + currentYear + "/" + raceName).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String firstPractice = snapshot.child("FirstPractice/firstPracticeDate").getValue(String.class) +
                        " " + snapshot.child("FirstPractice/firstPracticeTime").getValue(String.class);
                scheduleData firstPracticeEvent = new scheduleData(firstPractice, "first_practice_event");

                String race = snapshot.child("raceDate").getValue(String.class) +
                        " " + snapshot.child("raceTime").getValue(String.class);
                scheduleData raceEvent = new scheduleData(race, "race_event");

                String raceQuali = snapshot.child("Qualifying/raceQualiDate").getValue(String.class) +
                        " " + snapshot.child("Qualifying/raceQualiTime").getValue(String.class);
                scheduleData qualiEvent = new scheduleData(raceQuali, "quali_event");

                datum.add(firstPracticeEvent);

                String sprintDate = snapshot.child("Sprint/sprintRaceDate").getValue(String.class);
                if (sprintDate == null || sprintDate.equals("N/A")){
                    String secondPractice = snapshot.child("SecondPractice/secondPracticeDate").getValue(String.class) +
                            " " + snapshot.child("SecondPractice/secondPracticeTime").getValue(String.class);
                    scheduleData secondPracticeEvent = new scheduleData(secondPractice, "second_practice_event");

                    String thirdPractice = snapshot.child("ThirdPractice/thirdPracticeDate").getValue(String.class) +
                            " " + snapshot.child("ThirdPractice/thirdPracticeTime").getValue(String.class);
                    scheduleData thirdPracticeEvent = new scheduleData(thirdPractice, "third_practice_event");

                    datum.add(secondPracticeEvent);
                    datum.add(thirdPracticeEvent);

                    eventsCountdown.put("first_practice_event", firstPractice);
                    eventsCountdown.put("second_practice_event", secondPractice);
                    eventsCountdown.put("third_practice_event", thirdPractice);
                    eventsCountdown.put("quali_event", raceQuali);
                    eventsCountdown.put("race_event", race);
                }else{
                    String sprintQuali = snapshot.child("SprintQualifying/sprintQualiDate").getValue(String.class) +
                            " " + snapshot.child("SprintQualifying/sprintQualiTime").getValue(String.class);
                    scheduleData sprintQualiEvent = new scheduleData(sprintQuali, "sprint_quali_event");

                    String sprint = sprintDate +
                            " " + snapshot.child("Sprint/sprintRaceTime").getValue(String.class);
                    scheduleData sprintEvent = new scheduleData(sprint, "sprint_event");

                    datum.add(sprintQualiEvent);
                    datum.add(sprintEvent);

                    eventsCountdown.put("first_practice_event", firstPractice);
                    eventsCountdown.put("sprint_quali_event", sprintQuali);
                    eventsCountdown.put("sprint_event", sprint);
                    eventsCountdown.put("quali_event", raceQuali);
                    eventsCountdown.put("race_event", race);
                }
                datum.add(qualiEvent);
                datum.add(raceEvent);
                countDownStart(eventsCountdown);

                adapter.notifyDataSetChanged();

                Integer round = snapshot.child("round").getValue(Integer.class);

                if (round != null && isAdded()) {
                    sessionResultsLoader.load(
                            futureRaceScheduleFragment.this,
                            currentYear,
                            String.valueOf(round),
                            datum,
                            adapter
                    );
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("futureActivityFirebaseError", error.getMessage());
            }
        });
    }

    @SuppressLint("SetTextI18n")
    private void countDownStart(LinkedHashMap<String, String> events) {
        if (!isFragmentActive || !isAdded() || getContext() == null) {
            return;
        }

        if (events.isEmpty()) {
            if (countdown_header != null) countdown_header.setText(getString(R.string.weekend_ends_text));
            if (days_countdown != null) days_countdown.setText("00");
            if (hrs_countdown != null) hrs_countdown.setText("00");
            if (mns_countdown != null) mns_countdown.setText("00");
            return;
        }

        Map.Entry<String, String> entry = events.entrySet().iterator().next();
        String key = entry.getKey();
        String value = entry.getValue();

        if (!key.equals("first_practice_event") && countdown_header != null) {
            countdown_header.setText(getString(getStringByName(key + "_text")));
        }

        String DATE_FORMAT = "yyyy-MM-dd HH:mm:ss";
        SimpleDateFormat dateFormat = new SimpleDateFormat(DATE_FORMAT, Locale.getDefault());
        dateFormat.setTimeZone(TimeZone.getTimeZone("UTC"));

        try {
            Date eventStart_date = dateFormat.parse(value);
            long milliseconds = eventStart_date.getTime();
            long startTime = System.currentTimeMillis();

            Date endTime = new Date(eventStart_date.getTime() + HOUR);
            dateFormat.setTimeZone(TimeZone.getDefault());
            String endTimeEvent2 = dateFormat.format(endTime);

            Date endTime_sprintQ = new Date(eventStart_date.getTime() + SPRINT_QUALI_DIFF);
            dateFormat.setTimeZone(TimeZone.getDefault());
            String endTimeEvent3 = dateFormat.format(endTime_sprintQ);

            Date endTime_race = new Date(eventStart_date.getTime() + 2 * HOUR);
            dateFormat.setTimeZone(TimeZone.getDefault());
            String endTimeEvent4 = dateFormat.format(endTime_race);

            long diffStart = milliseconds - startTime;

            switch (key) {
                case "race_event":
                    Date eventEnd_date = dateFormat.parse(endTimeEvent4);
                    diffEnd = eventEnd_date.getTime() - startTime;
                    break;
                case "sprint_quali_event":
                    eventEnd_date = dateFormat.parse(endTimeEvent3);
                    diffEnd = eventEnd_date.getTime() - startTime;
                    break;
                default:
                    eventEnd_date = dateFormat.parse(endTimeEvent2);
                    diffEnd = eventEnd_date.getTime() - startTime;
                    break;
            }

            if (diffEnd < 0) {
                events.remove(key);
                countDownStart(events);
                return;
            }

            if (currentTimer != null) {
                currentTimer.cancel();
            }

            currentTimer = new CountDownTimer(diffStart, 1000) {
                @Override
                public void onTick(long millisUntilFinished) {
                    if (!isFragmentActive) return;
                    String daysLeft = String.valueOf(TimeUnit.MILLISECONDS.toDays(millisUntilFinished));
                    String hoursLeft = String.valueOf((TimeUnit.MILLISECONDS.toHours(millisUntilFinished) - TimeUnit.DAYS.toHours(TimeUnit.MILLISECONDS.toDays(millisUntilFinished))));
                    String minutesLeft = String.valueOf((TimeUnit.MILLISECONDS.toMinutes(millisUntilFinished) - TimeUnit.HOURS.toMinutes(TimeUnit.MILLISECONDS.toHours(millisUntilFinished))));
                    days_countdown.setText(daysLeft);
                    hrs_countdown.setText(hoursLeft);
                    mns_countdown.setText(minutesLeft);
                }

                @Override
                public void onFinish() {
                    if (!isFragmentActive || !isAdded() || getContext() == null) return;
                    String eventText = getString(getStringByName(key + "_text"));
                    String runningText = getString(R.string.is_running);
                    String countdownHeader;
                    if (Locale.getDefault().getLanguage().equals("ru")) {
                        countdownHeader = runningText + " " + eventText;
                    } else {
                        countdownHeader = eventText + " " + runningText;
                    }
                    if (countdown_header != null) {
                        countdown_header.setText(countdownHeader);
                    }

                    if (!isFragmentActive) return;

                    currentTimer = new CountDownTimer(diffEnd, 1000) {
                        @Override
                        public void onTick(long millisUntilFinished) {
                            if (!isFragmentActive) return;
                            String daysLeft = String.valueOf(TimeUnit.MILLISECONDS.toDays(millisUntilFinished));
                            String hoursLeft = String.valueOf((TimeUnit.MILLISECONDS.toHours(millisUntilFinished) - TimeUnit.DAYS.toHours(TimeUnit.MILLISECONDS.toDays(millisUntilFinished))));
                            String minutesLeft = String.valueOf((TimeUnit.MILLISECONDS.toMinutes(millisUntilFinished) - TimeUnit.HOURS.toMinutes(TimeUnit.MILLISECONDS.toHours(millisUntilFinished))));
                            days_countdown.setText(daysLeft);
                            hrs_countdown.setText(hoursLeft);
                            mns_countdown.setText(minutesLeft);
                        }

                        @Override
                        public void onFinish() {
                            if (!isFragmentActive || !isAdded() || getContext() == null) return;
                            events.remove(key);
                            countDownStart(events);
                        }
                    }.start();
                }
            }.start();

        } catch (ParseException e) {
            e.printStackTrace();
        }
    }

}
