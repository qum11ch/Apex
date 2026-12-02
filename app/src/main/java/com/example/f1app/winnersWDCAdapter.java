package com.example.f1app;

import android.content.Context;
import android.graphics.Color;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.cardview.widget.CardView;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.List;

public class winnersWDCAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder>{
    Context context;
    List<winnersWdcList> dataList;


    private static final int TYPE_DRIVER = 0;
    private static final int TYPE_SEPARATOR = 1;

    @Override
    public int getItemViewType(int position) {
        int type = dataList.get(position).getType();

        return type == winnersWdcList.SEPARATOR || type == winnersWdcList.HEADER
                ? TYPE_SEPARATOR
                : TYPE_DRIVER;
    }


    public winnersWDCAdapter(Context context, List<winnersWdcList> dataList) {
        this.context = context;
        this.dataList = dataList;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());

        if (viewType == TYPE_SEPARATOR) {
            View view = inflater.inflate(
                    R.layout.item_wdc_separator,
                    parent,
                    false
            );

            return new SeparatorHolder(view);
        }

        View view = inflater.inflate(
                R.layout.item_winners_wdc,
                parent,
                false
        );

        return new DataHolder(view);
    }

    private static class SeparatorHolder extends RecyclerView.ViewHolder {
        final TextView title;

        public SeparatorHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.separatorText);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        winnersWdcList item = dataList.get(position);

        if (item.getType() == winnersWdcList.HEADER) {
            ((SeparatorHolder) holder).title.setText(item.getTitle());
            return;
        }

        if (item.getType() == winnersWdcList.SEPARATOR) {
            return;
        }

        DataHolder dataHolder = (DataHolder) holder;
        driversWDCPointsList datum = item.getDriver();

        String driverName = datum.getDriverName();

        if (driverName.equals("Andrea Kimi")) {
            String[] parts = driverName.split(" ");
            driverName = parts[1];
        }

        dataHolder.driverName.setText(driverName);
        dataHolder.driverFamilyName.setText(
                datum.getDriverFamilyName()
        );
        dataHolder.placement.setText(datum.getPlacement());

        String driverCurrentPoints =
                datum.getCurrentPoints()
                        + " "
                        + context.getString(R.string.pts_header);

        String driverMaxPoints =
                datum.getMaxPoints()
                        + " "
                        + context.getString(R.string.pts_header);

        dataHolder.currentPoints.setText(driverCurrentPoints);
        dataHolder.maxPoints.setText(driverMaxPoints);

        bindStatus(dataHolder.status, item);

        String driverTeam = datum.getConstructorId();

        DatabaseReference rootRef =
                FirebaseDatabase.getInstance().getReference();

        rootRef.child("constructors")
                .child(driverTeam)
                .addListenerForSingleValueEvent(
                        new ValueEventListener() {
                            @Override
                            public void onDataChange(
                                    @NonNull DataSnapshot snapshot
                            ) {
                                String color =
                                        snapshot.child("color")
                                                .getValue(String.class);

                                if (color != null) {
                                    dataHolder.line.setBackgroundColor(
                                            Color.parseColor("#" + color)
                                    );
                                }
                            }

                            @Override
                            public void onCancelled(
                                    @NonNull DatabaseError error
                            ) {
                                Log.e(
                                        "WinnersWDCAdapter",
                                        "\u041e\u0448\u0438\u0431\u043a\u0430 \u043f\u043e\u043b\u0443\u0447\u0435\u043d\u0438\u044f \u0446\u0432\u0435\u0442\u0430 \u043a\u043e\u043c\u0430\u043d\u0434\u044b",
                                        error.toException()
                                );
                            }
                        }
                );
    }

    /**
     * The right column: a green badge for decided places, the gap in points for the open
     * place, a muted dash for everyone else. Rows from an old cache have no kind and get the dash.
     * The badge colors come from colors_wdc.xml (values and values-night).
     */
    private void bindStatus(TextView view, winnersWdcList item) {
        int kind = item.getStatusKind();
        String text = item.getStatusText();

        if (text == null || text.isEmpty()) {
            text = "\u2014";
            kind = winnersWdcList.KIND_MUTED;
        }

        view.setText(text);

        if (kind == winnersWdcList.KIND_FIXED) {
            view.setBackgroundResource(R.drawable.bg_wdc_badge_fixed);
            view.setTextColor(ContextCompat.getColor(context, R.color.wdc_badge_fixed_text));
        } else if (kind == winnersWdcList.KIND_TEXT) {
            view.setBackground(null);
            view.setTextColor(ContextCompat.getColor(context, R.color.text_color_main));
        } else {
            view.setBackground(null);
            view.setTextColor(ContextCompat.getColor(context, R.color.text_color_secondary));
        }
    }


    @Override
    public int getItemCount() {
        return dataList.size();
    }

    public static class DataHolder extends RecyclerView.ViewHolder {
        TextView driverName, driverFamilyName, placement, currentPoints, maxPoints, status;
        ConstraintLayout constraintLayout;
        View line, bottomLine;
        CardView cardView;
        LinearLayout mainLayout;

        public DataHolder(@NonNull View itemView) {
            super(itemView);
            mainLayout = itemView.findViewById(R.id.mainLayout);
            cardView = itemView.findViewById(R.id.cardView);
            driverName = itemView.findViewById(R.id.driverName);
            driverFamilyName = itemView.findViewById(R.id.driverFamilyName);
            placement = itemView.findViewById(R.id.placement);
            currentPoints = itemView.findViewById(R.id.currentPoints);
            maxPoints = itemView.findViewById(R.id.maxPoints);
            status = itemView.findViewById(R.id.canWin);
            constraintLayout = itemView.findViewById(R.id.main_layout);
            line = itemView.findViewById(R.id.line);
            bottomLine = itemView.findViewById(R.id.bottomLine);
        }
    }
}
