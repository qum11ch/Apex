package com.example.f1app;

import static com.example.f1app.teamsStandingsAdapter.getFamilyName;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.util.TypedValue;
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

import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.List;

public class pastSeasonTeamsStandingsAdapter extends RecyclerView.Adapter<pastSeasonTeamsStandingsAdapter.DataHolder>{
    Context context;
    List<teamsList> dataList;
    private java.util.Set<String> linkableTeams;
    private long imageDelayMs = 0L;

    public void setLinkableTeams(java.util.Set<String> ids) {
        this.linkableTeams = ids;
    }

    /** How long a photo waits before its download starts; > 0 while seasons are switched quickly. */
    public void setImageDelay(long delayMs) {
        this.imageDelayMs = Math.max(0L, delayMs);
    }

    public pastSeasonTeamsStandingsAdapter(Context context , List<teamsList> datum){
        this.context = context;
        dataList = datum;
    }

    @NonNull
    @Override
    public DataHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view;
        if (viewType == 1) {
            view = LayoutInflater.from(context).inflate(R.layout.item_team_first, parent, false);
        } else {
            view = LayoutInflater.from(context).inflate(R.layout.item_team, parent, false);
        }
        return new DataHolder(view);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull DataHolder holder, int position) {
        holder.team_car.setScaleX(1);
        holder.team_car.setScrollX(0);

        teamsList datum = dataList.get(position);
        ArrayList<String> teamDrivers = datum.getDrivers();
        holder.teamName.setText(datum.getTeam());

        holder.teamDriverFirst.setText(driverLabel(teamDrivers, 0));
        holder.teamDriverSecond.setText(driverLabel(teamDrivers, 1));

        holder.team_car.setScaleX(1f);
        holder.team_car.setImageDrawable(null);
        holder.team_car.setImageBitmap(null);

        String season = datum.getSeason();
        String currentSeason = datum.getCurrentSeason();
        String darkTeamColor = datum.getTeamColor();

        StorageReference mTeamCar = datum.getImageUrl();

        // the previous row's photo: a start that has not happened yet is dropped, a running one is cleared
        if (holder.carStart != null) {
            holder.itemView.removeCallbacks(holder.carStart);
            holder.carStart = null;
        }

        if (holder.carTarget != null) {
            GlideApp.with(context).clear(holder.carTarget); // a late answer of the previous row is dropped
            holder.carTarget = null;
        }

        final Object carToken = new Object();
        holder.carToken = carToken;

        final CustomTarget<Bitmap> target = new CustomTarget<Bitmap>() {
            @Override
            public void onResourceReady(@NonNull Bitmap resource,
                                        @Nullable Transition<? super Bitmap> transition) {
                if (holder.carToken != carToken) {
                    return; // the row now shows another team
                }


                int width = resource.getWidth();
                int height = resource.getHeight();

                Bitmap leftHalf = Bitmap.createBitmap(
                        resource,
                        0,
                        0,
                        width /2,
                        height
                );

                Bitmap rightHalf = Bitmap.createBitmap(
                        resource,
                        width /2,
                        0,
                        width /2,
                        height
                );

                Bitmap displayBitmap = null;
                Matrix mirrorMatrix = new Matrix();

                if (season.equals("2025")) {
                    switch (datum.getTeamId()) {
                        case "red_bull":
                        case "alpine":
                            mirrorMatrix.preScale(-1f, 1f);
                            displayBitmap = Bitmap.createBitmap(
                                    rightHalf, 0, 0,
                                    rightHalf.getWidth(), rightHalf.getHeight(),
                                    mirrorMatrix, true
                            );
                            break;
                        default:
                            holder.team_car.setImageBitmap(leftHalf);
                            displayBitmap = leftHalf;
                            break;
                    }
                } else {
                    holder.team_car.setImageBitmap(leftHalf);
                    displayBitmap = leftHalf;
                }

                holder.team_car.setImageBitmap(displayBitmap != null ? displayBitmap : leftHalf);
                holder.team_car.setScaleType(ImageView.ScaleType.CENTER_CROP);
                holder.team_car.setScaleX(1f);
            }

            @Override
            public void onLoadFailed(@Nullable Drawable errorDrawable) {
                if (holder.carToken != carToken) {
                    return;
                }
                holder.team_car.setImageResource(R.drawable.placeholder_car);
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
            }
        };

        final Runnable startPhoto = () -> {
            if (holder.carToken != carToken) {
                return; // the row was rebound or recycled while the start was waiting
            }

            holder.carTarget = target;
            GlideApp.with(context)
                    .asBitmap()
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .error(R.drawable.placeholder_car)
                    .load(mTeamCar)
                    .into(target);
        };

        if (imageDelayMs > 0L) {
            holder.carStart = startPhoto;
            holder.itemView.postDelayed(startPhoto, imageDelayMs);
        } else {
            startPhoto.run();
        }

        holder.teamPosition.setText(datum.getPosition());
        String teamPoints = datum.getPoints() + " " + context.getString(R.string.pts_header);
        holder.teamPoints.setText(teamPoints);

        String teamId;
        String teamName;
        if (datum.getTeamId().equals("sauber")){
            teamId = "audi";
            teamName = "Audi";
        }else{
            teamId = datum.getTeamId();
            teamName = datum.getTeam();
        }

        if (teamId.equals("audi")){
            String mTeamColor = "#64A462";
            int colorRgb = Color.parseColor(mTeamColor);
            int alpha = 0x66;
            int colorWithAlpha = (alpha << 24) | (colorRgb & 0x00FFFFFF);

            int alphaLine = 0xCC;
            int colorWithAlphaLine = (alphaLine << 24) | (colorRgb & 0x00FFFFFF);

            ViewCompat.setBackgroundTintList(
                    holder.itemTeam,
                    ColorStateList.valueOf(colorWithAlpha)
            );

            holder.itemTeamLine.setBackground(createFrameWithLeftOffset(colorWithAlphaLine, context));
        }else{
            //String mTeamId = datum.getTeamId();
            int colorRgb = Color.parseColor("#303030");

            if (darkTeamColor != null){
                try {
                    colorRgb = Color.parseColor(darkTeamColor);
                } catch (IllegalArgumentException ignored) {
                    // a missing colour arrives as "#null": keep the default
                }
            }
            int alpha = 0x66;
            int colorWithAlpha = (alpha << 24) | (colorRgb & 0x00FFFFFF);

            int alphaLine = 0xCC;
            int colorWithAlphaLine = (alphaLine << 24) | (colorRgb & 0x00FFFFFF);

            ViewCompat.setBackgroundTintList(
                    holder.itemTeam,
                    ColorStateList.valueOf(colorWithAlpha)
            );

            holder.itemTeamLine.setBackground(createFrameWithLeftOffset(colorWithAlphaLine, context));
        }
        holder.constraintLayout.setOnClickListener(v -> {
            if (linkableTeams != null && !linkableTeams.contains(teamId)) {
                android.widget.Toast.makeText(context, R.string.ps_team_unavailable,
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }

            Intent intent = new Intent(context , teamPageActivity.class);
            Bundle bundle = new Bundle();
            bundle.putString("teamName", teamName);
            bundle.putString("teamId", teamId);
            bundle.putStringArrayList("teamDrivers", teamDrivers);
            bundle.putString("currentSeason", currentSeason);
            intent.putExtras(bundle);
            context.startActivity(intent);
        });


    }

    private String driverLabel(ArrayList<String> drivers, int index) {
        if (drivers == null || index >= drivers.size()) {
            return "";
        }

        try {
            return getFamilyName(drivers.get(index));
        } catch (RuntimeException error) {
            return drivers.get(index);
        }
    }

    @Override
    public int getItemViewType(int position) {
        if (position == 0) {return 1;
        }else if (position == 1) {return 2;
        }else if (position == 2){return 3;
        }else{return 4;}
    }


    @Override
    public void onViewRecycled(@NonNull DataHolder holder) {
        super.onViewRecycled(holder);

        if (holder.carStart != null) {
            holder.itemView.removeCallbacks(holder.carStart);
            holder.carStart = null;
        }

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

    private LayerDrawable createFrameWithLeftOffset(int colorWithAlphaLine, Context context) {
        int strokeWidth = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 5, context.getResources().getDisplayMetrics()
        );
        LayerDrawable layerDrawable = new LayerDrawable(new Drawable[]{
                createStrokeShape(strokeWidth, colorWithAlphaLine, context),
                createInnerTransparentShape(strokeWidth, context)
        });

        int leftOffset = -strokeWidth;
        layerDrawable.setLayerInset(0, leftOffset, 0, 0, 0);
        layerDrawable.setLayerInset(1, strokeWidth, strokeWidth, strokeWidth, strokeWidth);

        return layerDrawable;
    }

    private GradientDrawable createStrokeShape(int strokeWidth, int strokeColor, Context context) {
        GradientDrawable stroke = new GradientDrawable();
        stroke.setShape(GradientDrawable.RECTANGLE);
        stroke.setStroke(strokeWidth, strokeColor);
        stroke.setColor(Color.TRANSPARENT);

        int radius20 = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 23, context.getResources().getDisplayMetrics()
        );
        stroke.setCornerRadii(new float[]{
                0, 0,
                radius20, radius20,
                radius20, radius20,
                0, 0
        });
        return stroke;
    }

    private GradientDrawable createInnerTransparentShape(int strokeWidth, Context context) {
        GradientDrawable inner = new GradientDrawable();
        inner.setShape(GradientDrawable.RECTANGLE);
        inner.setColor(Color.TRANSPARENT);

        int innerRadius = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 15, context.getResources().getDisplayMetrics());
        inner.setCornerRadii(new float[]{
                0, 0,
                innerRadius, innerRadius,
                innerRadius, innerRadius,
                0, 0
        });
        return inner;
    }

    public static class DataHolder extends RecyclerView.ViewHolder{
        com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap> carTarget;
        Runnable carStart;
        Object carToken;
        TextView teamName, teamPoints, teamPosition,
                teamDriverFirst, teamDriverSecond, teamPointsText;
        ShapeableImageView team_car;
        ConstraintLayout constraintLayout;
        RelativeLayout team_layout;
        CardView cardView;
        LinearLayout itemTeam, itemTeamLine;
        public DataHolder(@NonNull View itemView) {
            super(itemView);
            itemTeamLine = itemView.findViewById(R.id.item_team_line);
            teamPointsText = itemView.findViewById(R.id.team_points_text);
            itemTeam = itemView.findViewById(R.id.item_team);
            team_layout = itemView.findViewById(R.id.team_layout);
            cardView = itemView.findViewById(R.id.cardView);
            teamName = itemView.findViewById(R.id.teamName);
            teamPoints = itemView.findViewById(R.id.team_pts);
            teamPosition = itemView.findViewById(R.id.team_placement);
            teamDriverFirst = itemView.findViewById(R.id.driverFirst);
            teamDriverSecond = itemView.findViewById(R.id.driverSecond);
            constraintLayout = itemView.findViewById(R.id.main_layout);
            team_car = itemView.findViewById(R.id.team_car);
        }
    }
}
