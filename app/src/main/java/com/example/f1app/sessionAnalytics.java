package com.example.f1app;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds the session summary from data the results screens already download.
 * No extra network requests are made.
 */
final class sessionAnalytics {

    private static final int MAX_LISTED = 8;
    private static final int MAX_CLIMBERS = 3;
    private static final int MAX_TEAMS = 3;

    private sessionAnalytics() {
    }

    static final class RaceEntry {
        final String code;
        final String constructorId;
        final String positionText;
        final String status;
        final String timeText;
        final int grid;
        final int finish;
        final double points;

        RaceEntry(String code, String constructorId, String positionText,
                  int grid, String status, String timeText, double points) {
            this.code = code;
            this.constructorId = constructorId;
            this.positionText = positionText;
            this.grid = grid;
            this.status = status;
            this.timeText = timeText;
            this.points = points;
            this.finish = parseInt(positionText);
        }
    }

    static final class QualiEntry {
        final String code;
        final String constructorId;
        final String q1;
        final String q2;
        final String q3;
        final int position;

        QualiEntry(String code, String constructorId, String q1, String q2,
                   String q3, int position) {
            this.code = code;
            this.constructorId = constructorId;
            this.q1 = q1;
            this.q2 = q2;
            this.q3 = q3;
            this.position = position;
        }
    }

    static int parseInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return -1;
        }
    }

    /** Race and sprint. Returns null when there is nothing to show. */
    static sessionPassport forRace(Context context, List<RaceEntry> entries) {
        sessionPassport passport =
                new sessionPassport(context.getString(R.string.session_passport_title));

        RaceEntry winner = null;
        RaceEntry second = null;
        int classified = 0;
        int retired = 0;

        List<RaceEntry> climbers = new ArrayList<>();
        List<RaceEntry> retirements = new ArrayList<>();
        Map<String, Double> teamPoints = new LinkedHashMap<>();

        for (RaceEntry entry : entries) {
            if (entry.finish == 1) {
                winner = entry;
            }

            if (entry.finish == 2) {
                second = entry;
            }

            if (entry.finish > 0) {
                classified++;
            }

            if ("R".equals(entry.positionText)) {
                retired++;
                retirements.add(entry);
            }

            if (entry.finish > 0 && entry.grid > 0 && entry.grid > entry.finish) {
                climbers.add(entry);
            }

            if (entry.points > 0) {
                Double current = teamPoints.get(entry.constructorId);
                teamPoints.put(
                        entry.constructorId,
                        (current == null ? 0 : current) + entry.points
                );
            }
        }

        Collections.sort(climbers, (a, b) ->
                (b.grid - b.finish) - (a.grid - a.finish));

        if (winner != null && second != null
                && second.timeText != null
                && second.timeText.startsWith("+")) {

            passport.addStat(
                    context.getString(R.string.session_stat_winner_gap, winner.code),
                    context.getString(R.string.session_unit_seconds,
                            second.timeText.substring(1))
            );
        }

        if (!climbers.isEmpty()) {
            RaceEntry best = climbers.get(0);

            passport.addStat(
                    context.getString(R.string.session_stat_climb),
                    best.code + " +" + (best.grid - best.finish)
            );
        }

        if (classified > 0 || retired > 0) {
            passport.addStat(
                    context.getString(R.string.session_stat_finish),
                    classified + " / " + retired
            );
        }

        if (!climbers.isEmpty()) {
            sessionPassport.Section section =
                    passport.addSection(context.getString(R.string.session_race_climbers));

            for (int i = 0; i < climbers.size() && i < MAX_CLIMBERS; i++) {
                RaceEntry entry = climbers.get(i);

                section.add(new sessionPassport.Row(
                        entry.code,
                        entry.constructorId,
                        context.getString(R.string.session_climb_tag,
                                entry.grid, entry.finish),
                        "+" + (entry.grid - entry.finish)
                ));
            }
        }

        if (!retirements.isEmpty()) {
            sessionPassport.Section section =
                    passport.addSection(context.getString(R.string.session_race_retirements));

            for (int i = 0; i < retirements.size() && i < MAX_LISTED; i++) {
                RaceEntry entry = retirements.get(i);
                String status = entry.status == null || entry.status.isEmpty()
                        ? "\u2014"
                        : entry.status;

                section.add(new sessionPassport.Row(
                        entry.code,
                        entry.constructorId,
                        "",
                        status
                ));
            }

            if (retirements.size() > MAX_LISTED) {
                section.add(new sessionPassport.Row(
                        context.getString(R.string.session_more,
                                retirements.size() - MAX_LISTED),
                        null,
                        "",
                        ""
                ));
            }
        }

        if (!teamPoints.isEmpty()) {
            List<Map.Entry<String, Double>> teams =
                    new ArrayList<>(teamPoints.entrySet());

            Collections.sort(teams, (a, b) ->
                    Double.compare(b.getValue(), a.getValue()));

            sessionPassport.Section section =
                    passport.addSection(context.getString(R.string.session_race_team_points));

            for (int i = 0; i < teams.size() && i < MAX_TEAMS; i++) {
                Map.Entry<String, Double> team = teams.get(i);

                section.add(new sessionPassport.Row(
                        teamName(team.getKey()),
                        team.getKey(),
                        "",
                        formatPoints(team.getValue())
                ));
            }
        }

        return passport.isEmpty() ? null : passport;
    }

    /** Qualifying. Returns null when there is nothing to show. */
    static sessionPassport forQuali(Context context, List<QualiEntry> entries) {
        sessionPassport passport =
                new sessionPassport(context.getString(R.string.session_passport_title));

        List<QualiEntry> sorted = new ArrayList<>(entries);
        Collections.sort(sorted, (a, b) -> Integer.compare(a.position, b.position));

        QualiEntry p1 = null;
        QualiEntry p2 = null;
        QualiEntry p10 = null;

        for (QualiEntry entry : sorted) {
            if (entry.position == 1) {
                p1 = entry;
            } else if (entry.position == 2) {
                p2 = entry;
            } else if (entry.position == 10) {
                p10 = entry;
            }
        }

        if (p1 != null) {
            passport.addStat(context.getString(R.string.session_stat_pole), p1.code);
        }

        if (p1 != null && p2 != null) {
            String label = commonLabel(p1, p2);

            if (label != null) {
                double gap = Math.abs(time(p2, label) - time(p1, label));

                passport.addStat(
                        context.getString(R.string.session_stat_gap_p2),
                        context.getString(R.string.session_unit_seconds, format(gap))
                );
            }
        }

        if (p1 != null && p10 != null
                && valid(p1.q3) && valid(p10.q3)) {

            double gap = neuroExplanation.seconds(p10.q3)
                    - neuroExplanation.seconds(p1.q3);

            passport.addStat(
                    context.getString(R.string.session_stat_gap_p10),
                    context.getString(R.string.session_unit_seconds,
                            format(Math.abs(gap)))
            );
        }

        Map<String, List<QualiEntry>> byTeam = new LinkedHashMap<>();

        for (QualiEntry entry : sorted) {
            List<QualiEntry> team = byTeam.get(entry.constructorId);

            if (team == null) {
                team = new ArrayList<>();
                byTeam.put(entry.constructorId, team);
            }

            team.add(entry);
        }

        sessionPassport.Section duels = null;

        for (List<QualiEntry> team : byTeam.values()) {
            if (team.size() < 2) {
                continue;
            }

            QualiEntry a = team.get(0);
            QualiEntry b = team.get(1);
            String label = commonLabel(a, b);

            if (label == null) {
                continue;
            }

            double timeA = time(a, label);
            double timeB = time(b, label);

            QualiEntry faster = timeA <= timeB ? a : b;
            QualiEntry slower = faster == a ? b : a;

            if (duels == null) {
                duels = passport.addSection(
                        context.getString(R.string.session_quali_duels));
            }

            duels.add(new sessionPassport.Row(
                    faster.code,
                    faster.constructorId,
                    context.getString(R.string.session_duel_tag, slower.code, label),
                    format(Math.abs(timeA - timeB))
            ));
        }

        return passport.isEmpty() ? null : passport;
    }

    private static boolean valid(String time) {
        return !Double.isNaN(neuroExplanation.seconds(time));
    }

    /** The deepest session both drivers reached, or null. */
    private static String commonLabel(QualiEntry a, QualiEntry b) {
        if (valid(a.q3) && valid(b.q3)) {
            return "Q3";
        }

        if (valid(a.q2) && valid(b.q2)) {
            return "Q2";
        }

        if (valid(a.q1) && valid(b.q1)) {
            return "Q1";
        }

        return null;
    }

    private static double time(QualiEntry entry, String label) {
        switch (label) {
            case "Q3":
                return neuroExplanation.seconds(entry.q3);
            case "Q2":
                return neuroExplanation.seconds(entry.q2);
            default:
                return neuroExplanation.seconds(entry.q1);
        }
    }

    private static String format(double seconds) {
        return String.format(Locale.US, "%.3f", seconds);
    }

    private static String formatPoints(double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((int) value);
        }

        return String.valueOf(value);
    }

    private static String teamName(String constructorId) {
        if (constructorId == null || constructorId.isEmpty()) {
            return "";
        }

        StringBuilder builder = new StringBuilder();

        for (String part : constructorId.split("_")) {
            if (part.isEmpty()) {
                continue;
            }

            if (builder.length() > 0) {
                builder.append(' ');
            }

            builder.append(part.substring(0, 1).toUpperCase(Locale.ROOT))
                    .append(part.substring(1));
        }

        return builder.toString();
    }
}
