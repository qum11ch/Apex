package com.example.f1app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses seasonal award ids such as season_2027_place_1 or season_2027_participant. */
final class seasonAwardId {
    static final int MIN_YEAR = 2026;
    static final int MAX_YEAR = 2100;
    private static final Pattern PATTERN =
            Pattern.compile("^season_(\\d{4})_(?:participant|place_([123]))$");

    final int year;
    /** 0 for participant, otherwise the place 1..3. */
    final int rank;

    private seasonAwardId(int year, int rank) {
        this.year = year;
        this.rank = rank;
    }

    static seasonAwardId parse(String id) {
        if (id == null) return null;
        Matcher matcher = PATTERN.matcher(id);
        if (!matcher.matches()) return null;
        int year = Integer.parseInt(matcher.group(1));
        if (year < MIN_YEAR || year > MAX_YEAR) return null;
        String place = matcher.group(2);
        return new seasonAwardId(year, place == null ? 0 : Integer.parseInt(place));
    }

    static String yearOf(String id) {
        seasonAwardId parsed = parse(id);
        return parsed == null ? null : String.valueOf(parsed.year);
    }
}
