package com.example.f1app;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/** Data for the session summary strip and its details sheet. */
final class sessionPassport implements Serializable {

    /** Legacy line, kept until the old card classes are removed. */
    static final class Line implements Serializable {
        final String text;
        final boolean heading;

        Line(String text, boolean heading) {
            this.text = text;
            this.heading = heading;
        }
    }

    static final class Stat implements Serializable {
        final String label;
        final String value;

        Stat(String label, String value) {
            this.label = label;
            this.value = value;
        }
    }

    static final class Row implements Serializable {
        final String title;
        final String constructorId;
        final String tag;
        final String value;

        Row(String title, String constructorId, String tag, String value) {
            this.title = title == null ? "" : title;
            this.constructorId = constructorId;
            this.tag = tag == null ? "" : tag;
            this.value = value == null ? "" : value;
        }
    }

    static final class Section implements Serializable {
        final String title;
        final List<Row> rows = new ArrayList<>();

        Section(String title) {
            this.title = title;
        }

        void add(Row row) {
            rows.add(row);
        }
    }

    /** One team card of the qualifying sheet: badge, driver lines and grey pills. */
    static final class TeamDuel implements Serializable {
        final String constructorId;
        final String team;
        final String badge;
        final List<String> lines = new ArrayList<>();
        final List<String> pills = new ArrayList<>();

        TeamDuel(String constructorId, String team, String badge) {
            this.constructorId = constructorId;
            this.team = team == null ? "" : team;
            this.badge = badge == null ? "" : badge;
        }
    }

    final String title;
    final List<String> summary = new ArrayList<>();
    final List<Line> details = new ArrayList<>();
    final List<Stat> stats = new ArrayList<>();
    final List<Section> sections = new ArrayList<>();
    final List<TeamDuel> teamDuels = new ArrayList<>();
    String teamDuelsTitle = "";

    sessionPassport(String title) {
        this.title = title;
    }

    void addSummary(String text) {
        summary.add(text);
    }

    void addHeading(String text) {
        details.add(new Line(text, true));
    }

    void addDetail(String text) {
        details.add(new Line(text, false));
    }

    void addStat(String label, String value) {
        stats.add(new Stat(label, value));
    }

    Section addSection(String title) {
        Section section = new Section(title);
        sections.add(section);
        return section;
    }

    void addTeamDuel(TeamDuel duel) {
        teamDuels.add(duel);
    }

    boolean hasDetails() {
        return !sections.isEmpty() || !teamDuels.isEmpty();
    }

    boolean isEmpty() {
        return stats.isEmpty() && sections.isEmpty() && teamDuels.isEmpty();
    }
}
