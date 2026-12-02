package com.example.f1app;

import java.util.ArrayList;
import java.util.List;

/** Data for the collapsible session summary card. */
final class sessionPassport {

    static final class Line {
        final String text;
        final boolean heading;

        Line(String text, boolean heading) {
            this.text = text;
            this.heading = heading;
        }
    }

    final String title;
    final List<String> summary = new ArrayList<>();
    final List<Line> details = new ArrayList<>();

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

    boolean isEmpty() {
        return summary.isEmpty() && details.isEmpty();
    }
}
