package com.example.f1app;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

/** One header row with the collapsible session summary. */
public class sessionPassportAdapter
        extends RecyclerView.Adapter<sessionPassportAdapter.Holder> {

    private sessionPassport passport;
    private boolean expanded;

    void setPassport(sessionPassport value) {
        passport = value == null || value.isEmpty() ? null : value;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_session_passport, parent, false);

        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        if (passport == null) {
            return;
        }

        holder.title.setText(passport.title);

        holder.summary.removeAllViews();

        for (String text : passport.summary) {
            holder.summary.addView(line(holder, text, false));
        }

        holder.details.removeAllViews();

        for (sessionPassport.Line item : passport.details) {
            holder.details.addView(line(holder, item.text, item.heading));
        }

        boolean hasDetails = !passport.details.isEmpty();

        holder.toggle.setVisibility(hasDetails ? View.VISIBLE : View.GONE);
        holder.details.setVisibility(hasDetails && expanded ? View.VISIBLE : View.GONE);
        holder.toggle.setText(
                expanded
                        ? R.string.session_hide_details
                        : R.string.session_show_details
        );

        holder.toggle.setOnClickListener(v -> {
            expanded = !expanded;
            notifyItemChanged(0);
        });
    }

    @Override
    public int getItemCount() {
        return passport == null ? 0 : 1;
    }

    private TextView line(Holder holder, String text, boolean heading) {
        TextView view = new TextView(holder.itemView.getContext());
        view.setText(text);

        if (heading) {
            view.setTextSize(12);
            view.setAllCaps(true);
            view.setLetterSpacing(0.06f);
            view.setTypeface(view.getTypeface(), Typeface.BOLD);
            view.setTextColor(ContextCompat.getColor(
                    holder.itemView.getContext(), R.color.text_color_secondary));
        } else {
            view.setTextSize(15);
            view.setTextColor(ContextCompat.getColor(
                    holder.itemView.getContext(), R.color.text_color_main));
        }

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );

        float density = holder.itemView.getResources().getDisplayMetrics().density;
        params.topMargin = Math.round((heading ? 14 : 6) * density);
        view.setLayoutParams(params);

        return view;
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView toggle;
        final LinearLayout summary;
        final LinearLayout details;

        Holder(@NonNull View itemView) {
            super(itemView);

            title = itemView.findViewById(R.id.passportTitle);
            toggle = itemView.findViewById(R.id.passportToggle);
            summary = itemView.findViewById(R.id.passportSummary);
            details = itemView.findViewById(R.id.passportDetails);
        }
    }
}
