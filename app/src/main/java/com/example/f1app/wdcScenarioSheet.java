package com.example.f1app;

import static com.example.f1app.MainActivity.getStringByName;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What the tapped driver needs at the next event. Built like wdcRulesSheet. */
public class wdcScenarioSheet extends rulesBaseSheet {

    private static final String NAMES = "names";
    private static final String POINTS = "points";
    private static final String TARGET = "target";
    private static final String PLACE = "place";
    private static final String HOLDER = "holder";
    private static final String FIGHT = "fight";
    private static final String SETTLED = "settled";
    private static final String HAS_NEXT = "has_next";
    private static final String SPRINT = "sprint";
    private static final String AFTER_POINTS = "after_points";
    private static final String AFTER_EVENTS = "after_events";
    private static final String RACE_KEY = "race_key";
    private static final String SEASON = "season";
    private static final String MINUS = "\u2212";
    private static final int MAX_RIVALS = 5;

    private String[] names;
    private String[] codes;
    private wdcScenario.Input in;
    private wdcScenario.Result result;
    private String event;

    static wdcScenarioSheet newInstance(String[] names, int[] points, int target, int place,
                                        int holder, int[] fight, boolean settled,
                                        @Nullable wdcStandings.Next next, String season) {
        Bundle args = new Bundle();
        args.putStringArray(NAMES, names);
        args.putIntArray(POINTS, points);
        args.putInt(TARGET, target);
        args.putInt(PLACE, place);
        args.putInt(HOLDER, holder);
        args.putIntArray(FIGHT, fight);
        args.putBoolean(SETTLED, settled);
        args.putBoolean(HAS_NEXT, next != null);
        args.putBoolean(SPRINT, next != null && next.sprint);
        args.putInt(AFTER_POINTS, next == null ? 0 : next.pointsAfter());
        args.putInt(AFTER_EVENTS, next == null ? 0 : next.eventsAfter());
        args.putString(RACE_KEY, next == null ? "" : next.raceKey);
        args.putString(SEASON, season == null ? "" : season);

        wdcScenarioSheet sheet = new wdcScenarioSheet();
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle state) {

        Bundle a = requireArguments();
        names = a.getStringArray(NAMES);
        int[] points = a.getIntArray(POINTS);

        if (names == null || points == null || names.length != points.length) {
            dismissAllowingStateLoss();
            return new View(requireContext());
        }

        codes = new String[names.length];

        for (int i = 0; i < names.length; i++) {
            codes[i] = wdcScenario.code(names[i]);
        }

        boolean hasNext = a.getBoolean(HAS_NEXT);

        in = new wdcScenario.Input(points, a.getInt(TARGET), a.getInt(PLACE), a.getInt(HOLDER),
                a.getIntArray(FIGHT), a.getBoolean(SETTLED), hasNext, a.getBoolean(SPRINT),
                a.getInt(AFTER_POINTS), a.getInt(AFTER_EVENTS));
        result = wdcScenario.analyze(in);
        event = eventName(a.getString(RACE_KEY, ""), a.getString(SEASON, ""));

        String title = in.settled
                ? getString(R.string.wdc_sc_title_settled, in.place)
                : getString(R.string.wdc_sc_title, in.place);

        String lead = getString(R.string.wdc_sc_lead_driver,
                names[in.target], in.target + 1, points[in.target]);

        if (hasNext) {
            lead += "\n" + getString(in.sprint
                    ? R.string.wdc_sc_lead_next_sprint
                    : R.string.wdc_sc_lead_next, event);
        } else {
            lead += "\n" + getString(R.string.wdc_sc_lead_over);
        }

        LinearLayout root = start(title, lead);

        switch (result.kind) {
            case wdcScenario.KIND_OVER:
                simpleCard(R.string.wdc_sc_label_over, R.string.wdc_sc_over_body);
                break;
            case wdcScenario.KIND_SETTLED:
                simpleCard(R.string.wdc_sc_label_settled, R.string.wdc_sc_settled_body);
                break;
            case wdcScenario.KIND_HOLDER:
                lockOrFarCard();
                break;
            default:
                // chaser: "take" is the main card; "lock" only if it is possible and is not
                // the same thing (with one event left, taking and locking the place coincide)
                takeCard();

                if (result.eventsLeft > 1 && result.lock != null) {
                    lockCard();
                }
                break;
        }

        rivalsCard();
        done(() -> { });
        return root;
    }

    // ---------- cards ----------

    private void simpleCard(int label, int body) {
        LinearLayout card = card(14);
        label(card, getString(label));
        body(card, getString(body), 8);
    }

    /** The holder always gets a card: the lock, or the honest "not at the next event". */
    private void lockOrFarCard() {
        if (result.lock != null) {
            lockCard();
            return;
        }

        LinearLayout card = card(14);
        label(card, getString(R.string.wdc_sc_label_far));
        body(card, farText(), 8);
    }

    private void lockCard() {
        LinearLayout card = card(14);
        label(card, getString(R.string.wdc_sc_label_lock));
        body(card, lockText(), 8);
    }

    private void takeCard() {
        LinearLayout card = card(14);
        label(card, getString(R.string.wdc_sc_label_take));

        String rival = result.rival >= 0 ? names[result.rival] : "";

        if (result.takeBest == null || result.take == null) {
            body(card, getString(R.string.wdc_sc_take_impossible,
                    result.maxGain, rival, result.gap), 8);
            return;
        }

        StringBuilder text = new StringBuilder(
                getString(R.string.wdc_sc_take_need, result.needMore, rival));

        text.append("\n").append(getString(R.string.wdc_sc_event_line, event,
                plainOrConditional(result.take)));

        if (result.take.own < result.takeBest.own) {
            String best = bestText();
            String example = result.takeBest.caps.isEmpty()
                    ? getString(R.string.wdc_sc_take_example_free, best)
                    : getString(R.string.wdc_sc_take_example, best,
                    conditions(result.takeBest.caps));

            text.append("\n").append(example);
        }

        if (result.take.caps.size() > 2) {
            text.append("\n").append(getString(R.string.wdc_sc_more_rivals,
                    result.take.caps.size() - 2));
        }

        body(card, text.toString(), 8);
    }

    private void rivalsCard() {
        if (result.kind != wdcScenario.KIND_HOLDER && result.kind != wdcScenario.KIND_CHASER) {
            return;
        }

        List<Integer> rivals = new ArrayList<>();

        for (int j : in.fight) {
            if (j != in.target && j >= 0 && j < in.points.length) {
                rivals.add(j);
            }
        }

        if (rivals.isEmpty()) {
            return;
        }

        int mine = in.points[in.target];
        rivals.sort((x, y) -> Integer.compare(
                Math.abs(in.points[x] - mine), Math.abs(in.points[y] - mine)));

        LinearLayout card = card(14);
        label(card, getString(R.string.wdc_sc_label_rivals));

        for (int i = 0; i < rivals.size() && i < MAX_RIVALS; i++) {
            int j = rivals.get(i);
            int diff = in.points[j] - mine;
            String gap = diff > 0 ? "+" + diff : diff < 0 ? MINUS + Math.abs(diff) : "0";

            fact(card, getString(R.string.wdc_sc_rival_row, names[j], in.points[j]),
                    gap, i == 0 ? 12 : 10);
        }

        body(card, getString(R.string.wdc_sc_note), 14);
    }

    // ---------- texts ----------

    private String lockText() {
        wdcScenario.Plan plan = result.lock;
        StringBuilder text = new StringBuilder(getString(R.string.wdc_sc_event_line,
                event, plainOrConditional(plan)));

        if (plan.caps.size() > 2) {
            text.append("\n").append(getString(R.string.wdc_sc_more_rivals, plan.caps.size() - 2));
        }

        if (!plan.caps.isEmpty() && result.lockSafeOwn > plan.own) {
            text.append("\n").append(getString(R.string.wdc_sc_safe, ownText(result.lockSafeOwn)));
        }

        return text.toString();
    }

    private String farText() {
        String text = in.eventsAfter > 0
                ? getString(R.string.wdc_sc_lock_impossible, in.eventsAfter, in.pointsAfter)
                : getString(R.string.wdc_sc_lock_last);

        if (result.rival >= 0) {
            text += "\n" + getString(result.kind == wdcScenario.KIND_HOLDER
                            ? R.string.wdc_sc_avg_holder
                            : R.string.wdc_sc_avg_chaser,
                    names[result.rival], Math.abs(result.gap),
                    result.averagePerEvent, result.eventsLeft);
        }

        return text;
    }

    private String plainOrConditional(wdcScenario.Plan plan) {
        String own = ownText(plan.own);

        return plan.caps.isEmpty()
                ? getString(R.string.wdc_sc_do, own)
                : getString(R.string.wdc_sc_do_if, own, conditions(plan.caps));
    }

    private String ownText(int own) {
        if (own <= 0) {
            return getString(R.string.wdc_sc_own_any);
        }

        if (in.sprint) {
            return getString(R.string.wdc_sc_own_points, own);
        }

        int place = wdcScenario.positionAtLeast(own);
        return getString(R.string.wdc_sc_own_position, place, wdcScenario.racePoints(place));
    }

    private String bestText() {
        return in.sprint
                ? getString(R.string.wdc_sc_win_both, result.maxGain)
                : getString(R.string.wdc_sc_win, result.maxGain);
    }

    /** At most two rivals by name; all of them are in the calculation anyway. */
    private String conditions(List<wdcScenario.Cap> caps) {
        String first = capText(caps.get(0));

        return caps.size() == 1
                ? first
                : getString(R.string.wdc_sc_join, first, capText(caps.get(1)));
    }

    private String capText(wdcScenario.Cap cap) {
        String who = codes[cap.driver];

        if (cap.max <= 0) {
            return getString(R.string.wdc_sc_cap_zero, who);
        }

        if (in.sprint) {
            return getString(R.string.wdc_sc_cap_points, who, cap.max);
        }

        int place = wdcScenario.positionAtMost(cap.max);
        return getString(R.string.wdc_sc_cap_position, who, place, wdcScenario.racePoints(place));
    }

    private String eventName(String raceKey, String season) {
        if (raceKey == null || raceKey.isEmpty()) {
            return "";
        }

        int id = getStringByName(raceKey.toLowerCase(Locale.ROOT).replaceAll("\\s+", "_") + "_text");
        String name = id == 0 ? raceKey : getString(id);

        return season == null || season.isEmpty() ? name : name + " " + season;
    }
}
