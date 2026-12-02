package com.example.f1app;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

/** Bottom sheet with the detailed lists behind the session strip. */
public class sessionDetailsSheet extends neuroBaseSheet {

    private static final String ARG_PASSPORT = "passport";
    private static final String DOT = " \u00b7 ";

    static sessionDetailsSheet newInstance(sessionPassport passport) {
        sessionDetailsSheet sheet = new sessionDetailsSheet();
        Bundle args = new Bundle();
        args.putSerializable(ARG_PASSPORT, passport);
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle state) {

        Bundle args = getArguments();
        sessionPassport passport = args == null
                ? null
                : (sessionPassport) args.getSerializable(ARG_PASSPORT);

        LinearLayout root = root();

        if (passport == null) {
            return root;
        }

        NestedScrollView scroll = new NestedScrollView(requireContext());
        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);

        TextView title = text(passport.title, 22, R.color.text_color_main);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        content.addView(title);

        for (sessionPassport.Section section : passport.sections) {
            addHeading(content, section.title);

            for (sessionPassport.Row row : section.rows) {
                LinearLayout.LayoutParams rowParams =
                        new LinearLayout.LayoutParams(-1, -2);
                rowParams.topMargin = dp(6);
                content.addView(buildRow(row), rowParams);
            }
        }

        if (!passport.teamDuels.isEmpty()) {
            addHeading(content, passport.teamDuelsTitle);

            for (sessionPassport.TeamDuel duel : passport.teamDuels) {
                LinearLayout.LayoutParams cardParams =
                        new LinearLayout.LayoutParams(-1, -2);
                cardParams.topMargin = dp(2);
                content.addView(buildTeamDuel(duel, content), cardParams);
            }
        }

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        return root;
    }

    private void addHeading(LinearLayout content, String value) {
        // session_heading is the brand red in light and a brighter red in dark theme.
        TextView heading = text(value, 12, R.color.session_heading);
        heading.setAllCaps(true);
        heading.setLetterSpacing(0.06f);
        heading.setTypeface(heading.getTypeface(), Typeface.BOLD);

        LinearLayout.LayoutParams headingParams =
                new LinearLayout.LayoutParams(-1, -2);
        headingParams.topMargin = dp(22);
        content.addView(heading, headingParams);
    }

    private View buildRow(sessionPassport.Row row) {
        LinearLayout line = new LinearLayout(requireContext());
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(52));

        View bar = new View(requireContext());
        bar.setBackgroundColor(ContextCompat.getColor(
                requireContext(), R.color.text_color_thirdly));
        line.addView(bar, new LinearLayout.LayoutParams(dp(3), dp(32)));

        if (row.constructorId == null) {
            // Rows without a team keep the alignment but show no colour bar.
            bar.setVisibility(View.INVISIBLE);
        } else {
            loadTeamColor(row.constructorId, bar);
        }

        LinearLayout names = new LinearLayout(requireContext());
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, dp(8), 0);

        TextView name = text(row.title, 17, R.color.text_color_main);
        name.setTypeface(name.getTypeface(), Typeface.BOLD);
        names.addView(name);

        if (!row.tag.isEmpty()) {
            TextView tag = text(row.tag, 12, R.color.text_color_secondary);
            names.addView(tag);
        }

        line.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));

        if (!row.value.isEmpty()) {
            TextView value = text(row.value, 14, R.color.text_color_main);
            value.setTypeface(value.getTypeface(), Typeface.BOLD);
            value.setMaxLines(1);
            value.setEllipsize(TextUtils.TruncateAt.END);
            value.setMaxWidth(dp(160));
            value.setGravity(Gravity.CENTER);
            value.setPadding(dp(12), dp(5), dp(12), dp(5));

            GradientDrawable pill = new GradientDrawable();
            pill.setColor(ContextCompat.getColor(
                    requireContext(), R.color.account_settings_input_color));
            pill.setCornerRadius(dp(14));
            value.setBackground(pill);

            line.addView(value, new LinearLayout.LayoutParams(-2, -2));
        }

        return line;
    }

    /** A team card of the qualifying sheet, see item_session_team_duel.xml. */
    private View buildTeamDuel(sessionPassport.TeamDuel duel, ViewGroup parent) {
        View card = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_session_team_duel, parent, false);

        ((TextView) card.findViewById(R.id.teamName)).setText(duel.team);
        ((TextView) card.findViewById(R.id.teamBadge)).setText(duel.badge);

        int[] lineIds = {R.id.driverLine1, R.id.driverLine2};

        for (int i = 0; i < lineIds.length; i++) {
            TextView line = card.findViewById(lineIds[i]);

            if (i < duel.lines.size()) {
                line.setText(anchorLine(duel.lines.get(i)));
                line.setVisibility(View.VISIBLE);
            } else {
                line.setVisibility(View.GONE);
            }
        }

        TextView pill = card.findViewById(R.id.pill);

        if (duel.pills.isEmpty()) {
            pill.setVisibility(View.GONE);
        } else {
            pill.setText(duel.pills.get(0));
            pill.setVisibility(View.VISIBLE);
        }

        loadTeamColor(duel.constructorId, card.findViewById(R.id.teamBar));
        return card;
    }

    /** Makes the leading "P12" bold and bright so it reads as the anchor of the line. */
    private CharSequence anchorLine(String value) {
        SpannableString text = new SpannableString(value);
        int end = value.indexOf(DOT);

        if (end > 1 && value.charAt(0) == 'P' && Character.isDigit(value.charAt(1))) {
            text.setSpan(new StyleSpan(Typeface.BOLD), 0, end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new ForegroundColorSpan(ContextCompat.getColor(
                            requireContext(), R.color.text_color_main)), 0, end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        return text;
    }

    private void loadTeamColor(@Nullable String constructorId, View bar) {
        if (constructorId == null || constructorId.isEmpty()) {
            return;
        }

        FirebaseDatabase.getInstance()
                .getReference()
                .child("constructors")
                .child(constructorId)
                .child("color")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String color = snapshot.getValue(String.class);

                        if (color == null || !isAdded()) {
                            return;
                        }

                        try {
                            bar.setBackgroundColor(Color.parseColor("#" + color));
                        } catch (IllegalArgumentException ignored) {
                            // keep the neutral bar
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        // keep the neutral bar
                    }
                });
    }
}
