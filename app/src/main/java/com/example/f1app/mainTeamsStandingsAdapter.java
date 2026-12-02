package com.example.f1app;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.List;

public class mainTeamsStandingsAdapter extends RecyclerView.Adapter<mainTeamsStandingsAdapter.DataHolder>{
    Context context;
    List<teamsList> dataList;

    public mainTeamsStandingsAdapter(Context context , List<teamsList> datum){
        this.context = context;
        dataList = datum;
    }

    @NonNull
    @Override
    public DataHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view;
        view = LayoutInflater.from(context).inflate(R.layout.item_main_team, parent , false);
        return new DataHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull DataHolder holder, int position) {
        teamsList datum = dataList.get(position);
        holder.teamCar.setScaleX(1f);
        holder.teamCar.setScaleType(ImageView.ScaleType.CENTER_CROP);

        ArrayList<String> teamDrivers = datum.getDrivers();
        holder.teamName.setText(datum.getTeam());
        holder.teamPosition.setText(datum.getPosition());

        String darkTeamColor = datum.getTeamColor();
        StorageReference mTeamCar = datum.getImageUrl();

        if (datum.getStartSeasonInfo()) {
            holder.teamPointsText.setVisibility(View.GONE);
            holder.teamPoints.setVisibility(View.GONE);
        } else {
            holder.teamPointsText.setVisibility(View.VISIBLE);
            holder.teamPoints.setVisibility(View.VISIBLE);
            holder.teamPoints.setText(datum.getPoints());
        }

        //String mTeamId = datum.getTeamId();
        //String mSeason = datum.getSeason();

        //FirebaseStorage storage = FirebaseStorage.getInstance();
        //StorageReference storageRef = storage.getReference();

        String carKey = datum.getTeamId()
                + "|" + datum.getSeason()
                + "|" + (mTeamCar == null ? "" : mTeamCar.toString());

        if (!carKey.equals(holder.carRequestKey)) {
            holder.carRequestKey = carKey;

            if (holder.carTarget != null) {
                GlideApp.with(context).clear(holder.carTarget);
                holder.carTarget = null;
            }

            holder.teamCar.setScaleX(1f);
            holder.teamCar.setImageDrawable(null);

            final Object carToken = new Object();
            holder.carToken = carToken;

            RequestBuilder<Bitmap> carRequest = GlideApp.with(context)
                    .asBitmap()
                    .load(mTeamCar)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .error(R.drawable.placeholder_car);

            int fallbackSeason = seasonPhotos.fallbackSeason(datum.getSeason());

            if (fallbackSeason > 0 && mTeamCar != null) {
                String currentPath = mTeamCar.getPath();
                String previousPath = currentPath.replace(
                        datum.getSeason().trim(), String.valueOf(fallbackSeason));

                // Используем тот же bucket и структуру пути.
                // Если года в пути нет, не повторяем тот же запрос.
                if (!previousPath.equals(currentPath)) {
                    StorageReference previousCar = mTeamCar.getRoot()
                            .child(previousPath.startsWith("/")
                                    ? previousPath.substring(1)
                                    : previousPath);

                    carRequest = carRequest.error(
                            GlideApp.with(context)
                                    .asBitmap()
                                    .load(previousCar)
                                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                                    .error(R.drawable.placeholder_car)
                    );
                }
            }

            holder.carTarget = carRequest.into(new CustomTarget<Bitmap>() {
                @Override
                public void onResourceReady(@NonNull Bitmap resource,
                                            @Nullable Transition<? super Bitmap> transition) {
                    if (holder.carToken != carToken) {
                        return; // the row now shows another team
                    }

                    int width = resource.getWidth();
                    int height = resource.getHeight();

                    Bitmap displayBitmap = Bitmap.createBitmap(resource, 0, 0,
                            width / 2, height);

                    holder.teamCar.setImageBitmap(displayBitmap);
                    holder.teamCar.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    holder.teamCar.setScaleX(1f);
                }

                @Override
                public void onLoadCleared(@Nullable Drawable placeholder) {

                }
            });

        }

        int colorRgb = teamColors.parse(darkTeamColor);

        int alpha = 0xCC;
        int colorWithAlpha = (alpha << 24) | (colorRgb & 0x00FFFFFF);

        ViewCompat.setBackgroundTintList(
                holder.itemTeam,
                ColorStateList.valueOf(colorWithAlpha)
        );

        holder.constraintLayout.setOnClickListener(v -> {
            Intent intent = new Intent(context , teamPageActivity.class);
            Bundle bundle = new Bundle();
            bundle.putString("teamName", datum.getTeam());
            bundle.putString("teamId", datum.getTeamId());
            bundle.putStringArrayList("teamDrivers", teamDrivers);
            bundle.putString("currentSeason", datum.getSeason());
            intent.putExtras(bundle);
            context.startActivity(intent);
        });


    }

    @Override
    public int getItemViewType(int position) {
        if (position == 0)
            return 1;
        else
            return 2;
    }


    @Override
    public void onViewRecycled(@NonNull DataHolder holder) {
        super.onViewRecycled(holder);

        if (holder.carTarget != null) {
            GlideApp.with(context).clear(holder.carTarget);
            holder.carTarget = null;
        }

        holder.carToken = null;
    }

    @Override
    public int getItemCount() {
        return dataList.size();
    }

    public static class DataHolder extends RecyclerView.ViewHolder{
        com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap> carTarget;
        Object carToken;
        TextView teamName, teamPoints, teamPosition, teamPointsText;
        ConstraintLayout constraintLayout;
        RelativeLayout team_layout;
        CardView cardView;
        ImageView teamCar;
        LinearLayout itemTeam;
        String carRequestKey;
        public DataHolder(@NonNull View itemView) {
            super(itemView);
            itemTeam = itemView.findViewById(R.id.item_team);
            teamPointsText = itemView.findViewById(R.id.team_points_text);
            team_layout = itemView.findViewById(R.id.team_layout);
            cardView = itemView.findViewById(R.id.cardView);
            teamName = itemView.findViewById(R.id.teamName);
            teamPoints = itemView.findViewById(R.id.team_pts);
            teamPosition = itemView.findViewById(R.id.team_placement);
            constraintLayout = itemView.findViewById(R.id.main_layout);
            teamCar = itemView.findViewById(R.id.team_car);
        }
    }
}
