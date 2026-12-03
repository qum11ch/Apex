package com.example.f1app;

import android.app.Activity;
import android.graphics.Color;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class raceResultsRaceAdapter extends RecyclerView.Adapter<raceResultsRaceAdapter.DataHolder>{
    Activity context;
    List<raceResultsRaceData> dataList;

    /** constructors/ of the database as normalized key -> #RRGGBB; null until it was read once. */
    private static Map<String, String> colorCache;
    private static boolean colorsLoading;
    private static final List<Runnable> WAITING = new ArrayList<>();

    public raceResultsRaceAdapter(Activity context , List<raceResultsRaceData> datum){
        this.context = context;
        this.dataList = datum;
    }

    @NonNull
    @Override
    public raceResultsRaceAdapter.DataHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_race_result, parent , false);
        return new DataHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull raceResultsRaceAdapter.DataHolder holder, int position) {
        raceResultsRaceData datum = dataList.get(position);

        String mDriverCode = datum.getDriverCode();
        String mDriverTeam = datum.getDriverTeam();
        String mDriverPosition = datum.getDriverPosition();
        String mTime = datum.getDriverTime();
        String mPoints = datum.getDriverPoints();

        holder.driverCode.setText(mDriverCode);
        holder.driver_placement.setText(mDriverPosition);
        holder.driver_time.setText(mTime);
        holder.driverPoints.setText(mPoints);

        // red_bull, redbull and RedBull are one team; a team without a color is grey, not a crash
        final String teamKey = constructorColor.normalize(mDriverTeam);
        holder.line.setTag(teamKey);
        holder.line.setBackgroundColor(
                Color.parseColor(constructorColor.hex(colorCache, mDriverTeam)));

        if (colorCache == null) {
            withColors(() -> {
                // the row may have been reused for another driver while the colors were read
                if (teamKey.equals(holder.line.getTag())) {
                    holder.line.setBackgroundColor(
                            Color.parseColor(constructorColor.hex(colorCache, mDriverTeam)));
                }
            });
        }
    }

    /** Reads constructors/ once for the whole app run; every waiting row is painted afterwards. */
    private static void withColors(Runnable whenReady) {
        WAITING.add(whenReady);

        if (colorsLoading) {
            return;
        }

        colorsLoading = true;

        FirebaseDatabase.getInstance().getReference().child("constructors")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        colorCache = constructorColor.index(snapshot.getValue());
                        finishColors();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("raceResultsRaceAdapter", "Reading the team colors failed: "
                                + error.getMessage());
                        finishColors();
                    }
                });
    }

    private static void finishColors() {
        colorsLoading = false;

        List<Runnable> ready = new ArrayList<>(WAITING);
        WAITING.clear();

        for (Runnable runnable : ready) {
            runnable.run();
        }
    }

    @Override
    public int getItemCount() {
        return dataList.size();
    }

    public static class DataHolder extends RecyclerView.ViewHolder{
        TextView driver_placement, driverCode, driver_time, driverPoints;
        View line;
        public DataHolder(@NonNull View itemView) {
            super(itemView);
            driver_placement = itemView.findViewById(R.id.driver_placement);
            driverCode = itemView.findViewById(R.id.driverCode);
            driver_time = itemView.findViewById(R.id.driver_time);
            driverPoints = itemView.findViewById(R.id.driverPoints);
            line = itemView.findViewById(R.id.line);
        }
    }

}
