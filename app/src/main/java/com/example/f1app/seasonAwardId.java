package com.example.f1app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses seasonal award ids: season_2027_participant, season_2027_place_1 and the split places
 * season_2027_s1_place_1 / season_2027_s2_place_1. A split has no participant medal.
 */
final class seasonAwardId {
    static final int MIN_YEAR = 2026;
    static final int MAX_YEAR = 2100;
    /** The first season that uses the new medal art. Earlier seasons keep the original art. */
    static final int MODERN_ART_YEAR = 2027;
    static final int WHOLE = 0;
    static final int SPLIT_1 = 1;
    static final int SPLIT_2 = 2;
    private static final Pattern PATTERN =
            Pattern.compile("^season_(\\d{4})(?:_participant|(?:_s([12]))?_place_([123]))$");

    final int year;
    /** 0 for participant, otherwise the place 1..3. */
    final int rank;
    /** WHOLE for the whole season, SPLIT_1 or SPLIT_2 for a split. */
    final int part;

    private seasonAwardId(int year, int rank, int part) {
        this.year = year;
        this.rank = rank;
        this.part = part;
    }

    boolean modernArt() {
        return year >= MODERN_ART_YEAR;
    }

    static seasonAwardId parse(String id) {
        if (id == null) return null;
        Matcher matcher = PATTERN.matcher(id);
        if (!matcher.matches()) return null;
        int year = Integer.parseInt(matcher.group(1));
        if (year < MIN_YEAR || year > MAX_YEAR) return null;
        String split = matcher.group(2);
        String place = matcher.group(3);
        return new seasonAwardId(
                year,
                place == null ? 0 : Integer.parseInt(place),
                split == null ? WHOLE : Integer.parseInt(split));
    }

    static String yearOf(String id) {
        seasonAwardId parsed = parse(id);
        return parsed == null ? null : String.valueOf(parsed.year);
    }
}
