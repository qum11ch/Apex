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
import org.json.JSONException;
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

        recyclerView = view.findViewById(R.id.quali_results);
        sessionStrip = view.findViewById(R.id.sessionStrip);
        LinearLayoutManager mLayoutManager = new LinearLayoutManager(requireContext());
        recyclerView.setLayoutManager(mLayoutManager);

        datum = new cachedList<>(cachedList.key("quali_results", getArguments(), "circuitId", "season"));
        adapter = new raceResultsQualiAdapter(getActivity(), datum);
        recyclerView.setAdapter(adapter);

        shimmerFrameLayout = view.findViewById(R.id.shimmer_layout);
        shimmerFrameLayout.startShimmer();
        cachedList.restore(datum, adapter, recyclerView, shimmerFrameLayout);

        if (!getArguments().isEmpty()){
            String mCircuitId = getArguments().getString("circuitId");
            //String mRaceName = getArguments().getString("raceName");
            String mSeason = getArguments().getString("season");

            //datum = new ArrayList<>();
            //adapter.notifyDataSetChanged();
            getQualiData(mCircuitId, mSeason);
        }

        sessionWeatherBinder.bind(this, view.findViewById(R.id.sessionWeather), "quali_event");
    }

    public void getQualiData(String circuitId, String season){
        RequestQueue queue = apiQueue.get();
        String url2 = "https://api.jolpi.ca/ergast/f1/" + season + "/circuits/" + circuitId + "/qualifying/?format=json";
        JsonObjectRequest jsonObjectRequest2 = new cachedJsonRequest(
                Request.Method.GET,
                url2,
                null,
                response -> {
                    try {
                        JSONObject MRData = response.getJSONObject("MRData");
                        JSONObject RaceTable = MRData.getJSONObject("RaceTable");
                        JSONArray Races = RaceTable.getJSONArray("Races");
                        for(int i = 0; i < Races.length(); i++) {
                            JSONArray QualifyingResults = Races.getJSONObject(i)
                                    .getJSONArray("QualifyingResults");
                            List<sessionAnalytics.QualiEntry> analyticsEntries = new ArrayList<>();
                            for (int j = 0; j < QualifyingResults.length(); j++) {
                                JSONObject Result = QualifyingResults.getJSONObject(j);
                                String position = Result.getString("position");
                                String driverCode = Result.getJSONObject("Driver")
                                        .getString("code");
                                String constructorId = Result.getJSONObject("Constructor")
                                        .getString("constructorId");
                                String Q1 = Result.getString("Q1");
                                String Q2, Q3;
                                if (Result.has("Q2")){
                                    Q2 = Result.getString("Q2");
                                }else{
                                    Q2 = "--";
                                }
                                if (Result.has("Q3")){
                                    Q3 = Result.getString("Q3");
                                }else{
                                    Q3 = "--";
                                }
                                raceResultsQualiData results = new raceResultsQualiData(position,
                                        constructorId, driverCode, Q1, Q2, Q3, season);
                                datum.add(results);

                                analyticsEntries.add(new sessionAnalytics.QualiEntry(
                                        driverCode,
                                        constructorId,
                                        Q1,
                                        Q2,
                                        Q3,
                                        sessionAnalytics.parseInt(position)
                                ));
                            }

                            if (isAdded() && getContext() != null) {
                                sessionStripBinder.bind(this, sessionStrip,
                                        sessionAnalytics.forQuali(requireContext(), analyticsEntries));
                            }

                            hideShimmer(recyclerView, shimmerFrameLayout);
                            adapter.notifyItemChanged(datum.size() - 1);
                        }
                    } catch (JSONException e) {
                        e.printStackTrace();
                    }
                }, error -> Toast.makeText(requireContext(), error.getMessage(), Toast.LENGTH_SHORT).show());
        queue.add(jsonObjectRequest2);
    }
}
