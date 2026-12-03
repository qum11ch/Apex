package com.example.f1app;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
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
    private static final int MAX_LOSERS = 3;
    private static final int MAX_TEAMS = 5;
    private static final String MINUS = "\u2212";
    private static final String DASH = "\u2014";
    private static final String DOT = " \u00b7 ";

    /** Jolpica constructorId -> the name people use. Unknown ids fall back to Title Case. */
    private static final Map<String, String> TEAM_NAMES = new HashMap<>();

    static {
        TEAM_NAMES.put("mclaren", "McLaren");
        TEAM_NAMES.put("rb", "Racing Bulls");
        TEAM_NAMES.put("red_bull", "Red Bull");
        TEAM_NAMES.put("aston_martin", "Aston Martin");
        TEAM_NAMES.put("alphatauri", "AlphaTauri");
        TEAM_NAMES.put("alfa", "Alfa Romeo");
        TEAM_NAMES.put("toro_rosso", "Toro Rosso");
        TEAM_NAMES.put("racing_point", "Racing Point");
        TEAM_NAMES.put("force_india", "Force India");
        TEAM_NAMES.put("haas", "Haas");
        TEAM_NAMES.put("sauber", "Sauber");
        TEAM_NAMES.put("kick_sauber", "Kick Sauber");
        TEAM_NAMES.put("audi", "Audi");
        TEAM_NAMES.put("cadillac", "Cadillac");
        TEAM_NAMES.put("ferrari", "Ferrari");
        TEAM_NAMES.put("mercedes", "Mercedes");
        TEAM_NAMES.put("williams", "Williams");
        TEAM_NAMES.put("alpine", "Alpine");
        TEAM_NAMES.put("renault", "Renault");
    }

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
        int leadLap = 0;

        List<RaceEntry> climbers = new ArrayList<>();
        List<RaceEntry> losers = new ArrayList<>();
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

            // "Finished" is the status of everyone who ended on the leader's lap.
            if ("Finished".equalsIgnoreCase(entry.status == null ? "" : entry.status.trim())) {
                leadLap++;
            }

            if ("R".equals(entry.positionText)) {
                retired++;
                retirements.add(entry);
            }

            // grid 0 means a pit-lane start, it says nothing about places gained or lost.
            if (entry.finish > 0 && entry.grid > 0) {
                if (entry.grid > entry.finish) {
                    climbers.add(entry);
                } else if (entry.finish > entry.grid) {
                    losers.add(entry);
                }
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
        Collections.sort(losers, (a, b) ->
                (b.finish - b.grid) - (a.finish - a.grid));

        boolean hasGap = winner != null && second != null
                && second.timeText != null
                && second.timeText.startsWith("+");

        if (hasGap) {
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

        if (hasGap || leadLap > 0) {
            sessionPassport.Section section =
                    passport.addSection(context.getString(R.string.session_x_gaps));

            if (hasGap) {
                section.add(new sessionPassport.Row(
                        context.getString(R.string.session_x_gap_p2),
                        null,
                        second.code,
                        context.getString(R.string.session_unit_seconds,
                                second.timeText.substring(1))
                ));
            }

            if (leadLap > 0) {
                // The count stays bare: the "of 22" next to it already explains it.
                section.add(new sessionPassport.Row(
                        context.getString(R.string.session_x_lead_lap),
                        null,
                        context.getString(R.string.session_x_of_total, entries.size()),
                        String.valueOf(leadLap)
                ));
            }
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
                        context.getString(R.string.session_x_unit_places,
                                "+" + (entry.grid - entry.finish))
                ));
            }
        }

        if (!losers.isEmpty()) {
            sessionPassport.Section section =
                    passport.addSection(context.getString(R.string.session_x_losers));

            for (int i = 0; i < losers.size() && i < MAX_LOSERS; i++) {
                RaceEntry entry = losers.get(i);

                section.add(new sessionPassport.Row(
                        entry.code,
                        entry.constructorId,
                        context.getString(R.string.session_climb_tag,
                                entry.grid, entry.finish),
                        context.getString(R.string.session_x_unit_places,
                                MINUS + (entry.finish - entry.grid))
                ));
            }
        }

        if (!retirements.isEmpty()) {
            sessionPassport.Section section =
                    passport.addSection(context.getString(R.string.session_race_retirements));

            for (int i = 0; i < retirements.size() && i < MAX_LISTED; i++) {
                RaceEntry entry = retirements.get(i);

                section.add(new sessionPassport.Row(
                        entry.code,
                        entry.constructorId,
                        "",
                        statusLabel(context, entry.status)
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
                        context.getString(R.string.session_x_unit_points,
                                formatPoints(team.getValue()))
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
            int segment = Math.min(reached(p1), reached(p2));

            if (segment > 0) {
                double gap = Math.abs(seconds(p2, segment) - seconds(p1, segment));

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

        passport.teamDuelsTitle = context.getString(R.string.session_quali_duels);

        for (sessionPassport.TeamDuel duel : buildTeamDuels(context, sorted)) {
            passport.addTeamDuel(duel);
        }

        return passport.isEmpty() ? null : passport;
    }

    private static final class Draft {
        final sessionPassport.TeamDuel duel;
        final int segment;
        final double time;

        Draft(sessionPassport.TeamDuel duel, int segment, double time) {
            this.duel = duel;
            this.segment = segment;
            this.time = time;
        }
    }

    /**
     * One card per constructor. The winner of the duel is always the driver with the
     * better final position. Teams are ordered by their best result: Q3 first (by Q3
     * time), then Q2, then Q1. Each card has exactly one pill. A team whose drivers have
     * no times at all still gets a card: the places only, at the end of the list.
     */
    private static List<sessionPassport.TeamDuel> buildTeamDuels(
            Context context, List<QualiEntry> sorted) {

        Map<String, List<QualiEntry>> byTeam = new LinkedHashMap<>();

        for (QualiEntry entry : sorted) {
            if (entry.constructorId == null || entry.constructorId.isEmpty()) {
                continue;
            }

            List<QualiEntry> team = byTeam.get(entry.constructorId);

            if (team == null) {
                team = new ArrayList<>();
                byTeam.put(entry.constructorId, team);
            }

            team.add(entry);
        }

        List<Draft> drafts = new ArrayList<>();

        for (Map.Entry<String, List<QualiEntry>> item : byTeam.entrySet()) {
            List<QualiEntry> team = item.getValue();

            // The two best classified drivers of the constructor.
            QualiEntry a = team.get(0);
            QualiEntry b = team.size() > 1 ? team.get(1) : null;

            int reachedA = reached(a);
            int reachedB = b == null ? 0 : reached(b);
            int best = Math.max(reachedA, reachedB);

            if (best == 0) {
                // The API knows the order but has no times yet: the places only.
                sessionPassport.TeamDuel fallback =
                        positionOnlyDuel(context, item.getKey(), a, b);

                if (fallback != null) {
                    drafts.add(new Draft(fallback, 0, Double.NaN));
                }

                continue;
            }

            double bestTime = Double.NaN;

            if (reachedA == best) {
                bestTime = seconds(a, best);
            }

            if (reachedB == best) {
                double other = seconds(b, best);
                bestTime = Double.isNaN(bestTime) ? other : Math.min(bestTime, other);
            }

            sessionPassport.TeamDuel duel = new sessionPassport.TeamDuel(
                    item.getKey(), teamName(item.getKey()), label(best));

            if (b == null) {
                duel.lines.add(driverLine(a, reachedA));
            } else {
                QualiEntry winner = beats(a, b) ? a : b;
                QualiEntry loser = winner == a ? b : a;
                int winnerSegment = reached(winner);
                int loserSegment = reached(loser);

                duel.lines.add(driverLine(winner, winnerSegment));
                duel.lines.add(driverLine(loser, loserSegment));

                if (winnerSegment == loserSegment) {
                    // Same deepest segment: the delta of the times in it.
                    double timeWinner = seconds(winner, winnerSegment);
                    double timeLoser = seconds(loser, loserSegment);
                    double delta = Math.abs(timeWinner - timeLoser);

                    if (delta < 0.0005) {
                        duel.pills.add("=");
                    } else {
                        // The sign is honest even if the winner is slower on paper.
                        duel.pills.add(winner.code + " "
                                + (timeWinner <= timeLoser ? MINUS : "+")
                                + secondsText(context, delta));
                    }
                } else {
                    // Different segments: never use the time of the lower segment.
                    duel.pills.add(winner.code + DOT
                            + context.getString(R.string.session_x_vs,
                            label(winnerSegment),
                            loserSegment > 0 ? label(loserSegment) : DASH));
                }
            }

            drafts.add(new Draft(duel, best, bestTime));
        }

        Collections.sort(drafts, (x, y) -> {
            if (x.segment != y.segment) {
                return Integer.compare(y.segment, x.segment);
            }

            double tx = Double.isNaN(x.time) ? Double.MAX_VALUE : x.time;
            double ty = Double.isNaN(y.time) ? Double.MAX_VALUE : y.time;

            return Double.compare(tx, ty);
        });

        List<sessionPassport.TeamDuel> result = new ArrayList<>();

        for (Draft draft : drafts) {
            result.add(draft.duel);
        }

        return result;
    }

    /**
     * The card of a team with no times at all: "RUS \u00b7 P1 vs P2", no seconds.
     * Null when even the places are unknown.
     */
    private static sessionPassport.TeamDuel positionOnlyDuel(
            Context context, String constructorId, QualiEntry a, QualiEntry b) {

        if (a.position <= 0) {
            return null;
        }

        sessionPassport.TeamDuel duel = new sessionPassport.TeamDuel(
                constructorId, teamName(constructorId), DASH);

        if (b == null || b.position <= 0) {
            duel.lines.add(driverLine(a, 0));
            return duel;
        }

        QualiEntry winner = beats(a, b) ? a : b;
        QualiEntry loser = winner == a ? b : a;

        duel.lines.add(driverLine(winner, 0));
        duel.lines.add(driverLine(loser, 0));
        duel.pills.add(winner.code + DOT
                + context.getString(R.string.session_x_vs,
                "P" + winner.position, "P" + loser.position));

        return duel;
    }

    /**
     * True when a wins the duel against b: the better final position decides.
     * Only if a position is missing, the deeper segment and then the time decide.
     */
    private static boolean beats(QualiEntry a, QualiEntry b) {
        if (a.position > 0 && b.position > 0 && a.position != b.position) {
            return a.position < b.position;
        }

        int reachedA = reached(a);
        int reachedB = reached(b);

        if (reachedA != reachedB) {
            return reachedA > reachedB;
        }

        if (reachedA == 0) {
            return true;
        }

        return seconds(a, reachedA) <= seconds(b, reachedB);
    }

    /** "P1 \u00b7 NOR \u00b7 Q3 1:27.470". The position is the anchor of the line. */
    private static String driverLine(QualiEntry entry, int segment) {
        String position = entry.position > 0 ? "P" + entry.position + DOT : "";

        if (segment <= 0) {
            return position + entry.code + DOT + DASH;
        }

        return position + entry.code + DOT + label(segment) + " " + raw(entry, segment);
    }

    private static boolean valid(String time) {
        return time != null
                && !time.trim().isEmpty()
                && !Double.isNaN(neuroExplanation.seconds(time));
    }

    /** The deepest segment this driver has a valid time in: 3, 2, 1 or 0. */
    private static int reached(QualiEntry entry) {
        if (valid(entry.q3)) {
            return 3;
        }

        if (valid(entry.q2)) {
            return 2;
        }

        return valid(entry.q1) ? 1 : 0;
    }

    private static String label(int segment) {
        return segment == 3 ? "Q3" : segment == 2 ? "Q2" : "Q1";
    }

    private static String raw(QualiEntry entry, int segment) {
        String value = segment == 3 ? entry.q3 : segment == 2 ? entry.q2 : entry.q1;

        return valid(value) ? value.trim() : DASH;
    }

    private static double seconds(QualiEntry entry, int segment) {
        String value = segment == 3 ? entry.q3 : segment == 2 ? entry.q2 : entry.q1;

        return valid(value) ? neuroExplanation.seconds(value) : Double.NaN;
    }

    private static String secondsText(Context context, double seconds) {
        return context.getString(R.string.session_unit_seconds, format(seconds));
    }

    /**
     * Maps the Jolpica status to a readable reason. Known reasons keep their meaning,
     * the generic "Retired" and anything unknown fall back to the plain word.
     */
    static String statusLabel(Context context, String raw) {
        String fallback = context.getString(R.string.session_x_status_fallback);

        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }

        String[] keys = context.getResources().getStringArray(R.array.session_status_keys);
        String[] values = context.getResources().getStringArray(R.array.session_status_values);

        for (int i = 0; i < keys.length && i < values.length; i++) {
            if (keys[i].equalsIgnoreCase(raw.trim())) {
                return values[i];
            }
        }

        return fallback;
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

    /** McLaren, Racing Bulls, Red Bull: the known ids are mapped, others are Title Cased. */
    static String teamName(String constructorId) {
        if (constructorId == null || constructorId.isEmpty()) {
            return "";
        }

        String known = TEAM_NAMES.get(constructorId.toLowerCase(Locale.ROOT));

        if (known != null) {
            return known;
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
