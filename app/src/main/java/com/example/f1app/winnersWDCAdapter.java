package com.example.f1app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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

    /** A row with a scenario behind it was tapped. */
    public interface OnDriverClick {
        void onClick(winnersWdcList item);
    }

    private static final int TYPE_DRIVER = 0;
    private static final int TYPE_SEPARATOR = 1;
    private static final String CHEVRON = "  \u203A";

    @Nullable
    private OnDriverClick onDriverClick;

    public void setOnDriverClick(@Nullable OnDriverClick listener) {
        this.onDriverClick = listener;
        notifyDataSetChanged();
    }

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

        boolean clickable = isClickable(item);

        bindStatus(dataHolder.status, item, clickable);
        bindClick(dataHolder, item, clickable);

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

    /** Decided places and the fight for the open place have a scenario; the rest do not. */
    private boolean isClickable(winnersWdcList item) {
        int kind = item.getStatusKind();

        return onDriverClick != null
                && (kind == winnersWdcList.KIND_FIXED || kind == winnersWdcList.KIND_TEXT);
    }

    /** The ripple on the card and the listener; rows that are recycled get both reset. */
    private void bindClick(DataHolder holder, winnersWdcList item, boolean clickable) {
        if (!clickable) {
            holder.itemView.setOnClickListener(null);
            holder.itemView.setClickable(false);

            if (holder.cardView != null) {
                holder.cardView.setForeground(null);
            }

            return;
        }

        holder.itemView.setOnClickListener(v -> {
            if (onDriverClick != null) {
                onDriverClick.onClick(item);
            }
        });

        if (holder.cardView != null) {
            TypedValue value = new TypedValue();
            context.getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackground, value, true);
            Drawable ripple = value.resourceId == 0
                    ? null
                    : ContextCompat.getDrawable(context, value.resourceId);

            holder.cardView.setForeground(ripple);
        }
    }

    /**
     * The right column: a green badge for decided places, the gap in points for the open
     * place, a muted dash for everyone else. Rows from an old cache have no kind and get the dash.
     * A small chevron marks the rows that open a scenario.
     * The badge colors come from colors_wdc.xml (values and values-night).
     */
    private void bindStatus(TextView view, winnersWdcList item, boolean clickable) {
        int kind = item.getStatusKind();
        String text = item.getStatusText();

        if (text == null || text.isEmpty()) {
            text = "\u2014";
            kind = winnersWdcList.KIND_MUTED;
        }

        view.setText(clickable ? text + CHEVRON : text);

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
