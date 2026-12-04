package com.example.f1app;

import static com.example.f1app.MainActivity.hideShimmer;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class raceResultsQualiFragment extends Fragment {
    private raceResultsQualiAdapter adapter;
    private View sessionStrip;
    private RecyclerView recyclerView;
    private List<raceResultsQualiData> datum;
    private ShimmerFrameLayout shimmerFrameLayout;

    public raceResultsQualiFragment() {
        // required empty public constructor.
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.race_results_quali_fragment, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        EdgeInsets.applyBottom(view.findViewById(R.id.quali_results));

        Bundle args = getArguments() == null ? Bundle.EMPTY : getArguments();

        recyclerView = view.findViewById(R.id.quali_results);
        sessionStrip = view.findViewById(R.id.sessionStrip);
        LinearLayoutManager mLayoutManager = new LinearLayoutManager(requireContext());
        recyclerView.setLayoutManager(mLayoutManager);

        datum = new cachedList<>(cachedList.key("quali_results", args, "circuitId", "season"));
        adapter = new raceResultsQualiAdapter(getActivity(), datum);
        recyclerView.setAdapter(adapter);

        shimmerFrameLayout = view.findViewById(R.id.shimmer_layout);
        shimmerFrameLayout.startShimmer();
        cachedList.restore(datum, adapter, recyclerView, shimmerFrameLayout);

        String mCircuitId = args.getString("circuitId");
        String mSeason = args.getString("season");

        if (mCircuitId != null && !mCircuitId.isEmpty() && mSeason != null && !mSeason.isEmpty()) {
            getQualiData(mCircuitId, mSeason);
        } else {
            // nothing to ask for: the shimmer must not run for ever
            finishList();
        }

        sessionWeatherBinder.bind(this, view.findViewById(R.id.sessionWeather), "quali_event");
    }

    @Override
    public void onDestroyView() {
        if (shimmerFrameLayout != null) {
            shimmerFrameLayout.stopShimmer();
        }

        // late answers find no view and leave
        recyclerView = null;
        shimmerFrameLayout = null;
        sessionStrip = null;

        super.onDestroyView();
    }

    /** The fragment is attached and its view exists: a late answer may touch the screen. */
    private boolean alive() {
        return isAdded() && getView() != null && recyclerView != null;
    }

    /** Our own database first (it has the real times), Jolpica only when it has nothing usable. */
    public void getQualiData(String circuitId, String season){
        qualifyingFirebase.loadForCircuit(season, circuitId, races -> {
            if (!alive()) {
                return;
            }

            if (races != null && !races.isEmpty()) {
                for (JSONArray race : races) {
                    bindRace(race, season);
                }

                finishList();
            } else {
                getQualiDataFromJolpica(circuitId, season);
            }
        });
    }

    private void getQualiDataFromJolpica(String circuitId, String season){
        RequestQueue queue = apiQueue.get();
        String url2 = "https://api.jolpi.ca/ergast/f1/" + season + "/circuits/" + circuitId + "/qualifying/?format=json";
        JsonObjectRequest jsonObjectRequest2 = new cachedJsonRequest(
                Request.Method.GET,
                url2,
                null,
                response -> {
                    if (!alive()) {
                        return;
                    }

                    try {
                        JSONObject data = response.optJSONObject("MRData");
                        JSONObject table = data == null ? null : data.optJSONObject("RaceTable");
                        JSONArray races = table == null ? null : table.optJSONArray("Races");

                        for (int i = 0; races != null && i < races.length(); i++) {
                            JSONObject race = races.optJSONObject(i);
                            JSONArray results = race == null
                                    ? null : race.optJSONArray("QualifyingResults");

                            if (results != null) {
                                bindRace(results, season);
                            }
                        }
                    } catch (RuntimeException e) {
                        e.printStackTrace();
                    }

                    // the shimmer goes off even when the list is empty or broken
                    finishList();
                }, error -> {
                    if (!alive()) {
                        return;
                    }

                    if (getContext() != null) {
                        String message = error.getMessage();

                        if (message == null || message.isEmpty()) {
                            message = getString(R.string.smth_wrong_text);
                        }

                        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
                    }

                    finishList();
                });
        queue.add(jsonObjectRequest2);
    }

    /** One weekend: the rows of the tab and the strip above them. Missing times stay empty. */
    private void bindRace(JSONArray results, String season) {
        List<sessionAnalytics.QualiEntry> analyticsEntries = new ArrayList<>();

        for (int j = 0; j < results.length(); j++) {
            JSONObject result = results.optJSONObject(j);

            if (result == null) {
                continue;
            }

            JSONObject driver = result.optJSONObject("Driver");
            JSONObject constructor = result.optJSONObject("Constructor");

            String position = result.optString("position", String.valueOf(j + 1));
            String driverCode = driver == null ? "" : driver.optString("code", "");
            String constructorId = constructor == null
                    ? "" : constructor.optString("constructorId", "");

            String q1 = result.optString("Q1", "");
            String q2 = result.has("Q2") ? result.optString("Q2", "") : "--";
            String q3 = result.has("Q3") ? result.optString("Q3", "") : "--";

            datum.add(new raceResultsQualiData(position, constructorId, driverCode,
                    q1, q2, q3, season));

            analyticsEntries.add(new sessionAnalytics.QualiEntry(
                    driverCode,
                    constructorId,
                    q1,
                    q2,
                    q3,
                    sessionAnalytics.parseInt(position)
            ));
        }

        if (alive() && getContext() != null && sessionStrip != null) {
            sessionStripBinder.bind(this, sessionStrip,
                    sessionAnalytics.forQuali(requireContext(), analyticsEntries));
        }
    }

    private void finishList() {
        if (!alive()) {
            return;
        }

        hideShimmer(recyclerView, shimmerFrameLayout);

        if (!datum.isEmpty()) {
            adapter.notifyItemChanged(datum.size() - 1);
        }
    }
}
