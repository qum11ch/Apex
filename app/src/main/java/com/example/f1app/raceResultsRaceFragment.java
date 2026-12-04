package com.example.f1app;

import static com.example.f1app.MainActivity.hideShimmer;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonObjectRequest;
import com.facebook.shimmer.ShimmerFrameLayout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class raceResultsRaceFragment extends Fragment {
    private raceResultsRaceAdapter adapter;
    private View sessionStrip;
    private RecyclerView recyclerView;
    private List<raceResultsRaceData> datum;
    private TextView fastestLapDriverName, fastestLapTime;
    private ShimmerFrameLayout shimmerFrameLayout, shimmerDriverLayout;
    private LinearLayout fastestLapDriverLayout;

    public raceResultsRaceFragment() {
        // required empty public constructor.
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.race_results_race_fragment, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        EdgeInsets.applyBottom(view.findViewById(R.id.race_results));

        recyclerView = view.findViewById(R.id.race_results);
        sessionStrip = view.findViewById(R.id.sessionStrip);
        LinearLayoutManager mLayoutManager = new LinearLayoutManager(requireContext());
        recyclerView.setLayoutManager(mLayoutManager);

        datum = new cachedList<>(cachedList.key("race_results", getArguments(), "circuitId", "season"));

        adapter = new raceResultsRaceAdapter(getActivity(), datum);
        recyclerView.setAdapter(adapter);

        fastestLapDriverLayout = view.findViewById(R.id.fastestLapDriver_layout);
        shimmerFrameLayout = view.findViewById(R.id.shimmer_layout);
        shimmerDriverLayout = view.findViewById(R.id.shimmer_layout_driver);
        shimmerDriverLayout.startShimmer();
        shimmerFrameLayout.startShimmer();
        cachedList.restore(datum, adapter, recyclerView, shimmerFrameLayout);

        fastestLapDriverName = view.findViewById(R.id.fastestLapDriverName);
        fastestLapTime = view.findViewById(R.id.fastestLapTime);

        String[] fastest = cachedList.getExtra(cachedList.key("race_fastest", getArguments(), "circuitId", "season"));
        if (fastest != null && fastest.length == 2) {
            fastestLapDriverName.setText(fastest[0]);
            fastestLapTime.setText(fastest[1]);
            shimmerDriverLayout.stopShimmer();
            shimmerDriverLayout.setVisibility(View.GONE);
            fastestLapDriverLayout.setVisibility(View.VISIBLE);
        }


        if (!getArguments().isEmpty()){
            String mCircuitId = getArguments().getString("circuitId");
            //String mRaceName = getArguments().getString("raceName");
            String mSeason = getArguments().getString("season");

            //datum = new ArrayList<>();
            //adapter.notifyDataSetChanged();
            getRaceData(mCircuitId, mSeason);
        }

        sessionWeatherBinder.bind(this, view.findViewById(R.id.sessionWeather), "race_event");
    }

    /**
     * Our own database first (raceResults): it is shown at once, complete or not. When a finish
     * time is missing there (the protocol is not COMPLETE) the time is drawn as a dash, Jolpica is
     * asked in the background and replaces the list only when it has data. With nothing of ours
     * Jolpica is the only source.
     */
    public void getRaceData(String circuitId, String season){
        raceSessionFirebase.loadForCircuit(season, circuitId, false, circuit -> {
            if (!isAdded() || getContext() == null) {
                return;
            }

            if (circuit == null) {
                loadFromJolpica(circuitId, season, false);
                return;
            }

            show(circuit.races, season);

            if (!circuit.complete) {
                loadFromJolpica(circuitId, season, true);
            }
        });
    }

    /** oursShown: our own list is already on the screen, Jolpica only refines it. */
    private void loadFromJolpica(String circuitId, String season, boolean oursShown){
        RequestQueue queue = apiQueue.get();
        String url2 = "https://api.jolpi.ca/ergast/f1/" + season + "/circuits/" + circuitId + "/results/?format=json";
        JsonObjectRequest jsonObjectRequest2 = new cachedJsonRequest(
                Request.Method.GET,
                url2,
                null,
                response -> {
                    if (!isAdded() || getContext() == null) {
                        return;
                    }

                    List<JSONArray> theirs = new ArrayList<>();

                    try {
                        JSONObject MRData = response.getJSONObject("MRData");
                        JSONObject RaceTable = MRData.getJSONObject("RaceTable");
                        JSONArray Races = RaceTable.getJSONArray("Races");

                        for (int i = 0; i < Races.length(); i++) {
                            theirs.add(Races.getJSONObject(i).getJSONArray("Results"));
                        }
                    } catch (JSONException e) {
                        e.printStackTrace();
                        theirs.clear();
                    }

                    if (theirs.isEmpty()) {
                        return;
                    }

                    if (oursShown) {
                        datum.clear();
                        adapter.notifyDataSetChanged();
                    }

                    show(theirs, season);

                    if (oursShown) {
                        adapter.notifyDataSetChanged();
                    }
                }, error -> {
                    if (!isAdded() || getContext() == null) {
                        return;
                    }

                    // our own list stays on the screen; without it there is nothing to show
                    if (!oursShown) {
                        Toast.makeText(requireContext(), error.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
        queue.add(jsonObjectRequest2);
    }

    /** Draws the races of one circuit; the lists are in the shape of the Jolpica Results. */
    private void show(List<JSONArray> races, String season){
        try {
            for(int i = 0; i < races.size(); i++) {
                JSONArray QualifyingResults = races.get(i);
                List<sessionAnalytics.RaceEntry> analyticsEntries = new ArrayList<>();
                for (int j = 0; j < QualifyingResults.length(); j++) {
                    JSONObject Result = QualifyingResults.getJSONObject(j);
                    String positionText = Result.getString("positionText");

                    String driverCode = Result.getJSONObject("Driver")
                            .getString("code");
                    String constructorId = Result.getJSONObject("Constructor")
                            .getString("constructorId");
                    String position;
                    String time;
                    String points = Result.getString("points");

                    String rawTime = Result.has("Time")
                            ? Result.getJSONObject("Time").optString("time", null)
                            : null;
                    analyticsEntries.add(new sessionAnalytics.RaceEntry(
                            driverCode,
                            constructorId,
                            positionText,
                            sessionAnalytics.parseInt(Result.optString("grid", "0")),
                            Result.optString("status", ""),
                            rawTime,
                            Result.optDouble("points", 0)
                    ));

                    if (Result.has("FastestLap")){
                        String fastestLapRank = Result.getJSONObject("FastestLap")
                                .getString("rank");
                        if (fastestLapRank.equals("1")){
                            String mFastestLapTime = Result.getJSONObject("FastestLap")
                                    .getJSONObject("Time").getString("time");
                            String driverName = Result.getJSONObject("Driver")
                                    .getString("givenName");
                            String driverFamilyName = Result.getJSONObject("Driver")
                                    .getString("familyName");
                            String driver = driverName.isEmpty()
                                    ? driverFamilyName
                                    : driverName.charAt(0) + ". " + driverFamilyName;
                            fastestLapTime.setText(mFastestLapTime);
                            fastestLapDriverName.setText(driver);
                            cachedList.putExtra(cachedList.key("race_fastest", getArguments(), "circuitId", "season"), driver, mFastestLapTime);

                            shimmerDriverLayout.animate()
                                    .setDuration(500)
                                    .withEndAction(() -> {
                                        fastestLapDriverLayout.setVisibility(View.VISIBLE);
                                        shimmerDriverLayout.setVisibility(View.GONE);
                                        shimmerDriverLayout.stopShimmer();
                                    })
                                    .start();
                        }
                    }

                    switch (positionText) {
                        case "R":
                            time = getResources().getString(R.string.dnf_text);
                            position = getResources().getString(R.string.nc_text);
                            break;
                        case "W":
                            time = getResources().getString(R.string.wd);
                            position = getResources().getString(R.string.wd_text);
                            points = " ";
                            break;
                        case "D":
                            time = getResources().getString(R.string.dsq_text);
                            position = getResources().getString(R.string.dsq_pos_text);
                            points = " ";
                            break;
                        default:
                            if (Result.has("Time")) {
                                time = Result.getJSONObject("Time")
                                        .getString("time");
                                if (!positionText.equals("1")) {
                                    time += getResources().getString(R.string.seconds_text);
                                }
                            } else {
                                String status = Result.getString("status");
                                if (status.contains("Lap")) {
                                    time = Result.getString("status");
                                } else if (status.equalsIgnoreCase("Finished")) {
                                    // classified, but no finish time known: not a retirement
                                    time = "\u2014";
                                } else {
                                    time = getResources().getString(R.string.dnf_text);
                                }
                            }
                            position = positionText;
                            break;
                    }

                    raceResultsRaceData results = new raceResultsRaceData(position,
                            constructorId, driverCode, time, points, season);
                    datum.add(results);
                }

                if (isAdded() && getContext() != null) {
                    sessionStripBinder.bind(this, sessionStrip,
                            sessionAnalytics.forRace(requireContext(), analyticsEntries));
                }

                hideShimmer(recyclerView, shimmerFrameLayout);
                adapter.notifyItemChanged(datum.size() - 1);
            }
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }
}
