package com.example.f1app;

/** When the "session ended" notification may fire, per session type. */
final class sessionEndPolicy {

    static final long MINUTE_MS = 60_000L;
    /** Pause between two checks of the results. */
    static final long STEP_MS = 5 * MINUTE_MS;
    /** Alarms are not exact to the millisecond. */
    static final long SLACK_MS = 5_000L;

    static final class Policy {
        /** First check of the results, from the session start. */
        final long firstCheckMs;
        /** The notification goes out at this moment even without results. */
        final long deadlineMs;
        /** Used when the results cannot be reached: the average end of the session. */
        final long offlineMs;
        /** Jolpica endpoint, null for sessions it has no results for. */
        final String endpoint;
        /** The array with the classification inside the race object. */
        final String array;
        /** Extra OpenF1 race_control filter for the chequered flag, null: do not ask OpenF1. */
        final String openF1Filter;

        Policy(long firstCheckMs, long deadlineMs, long offlineMs,
               String endpoint, String array, String openF1Filter) {
            this.firstCheckMs = firstCheckMs;
            this.deadlineMs = deadlineMs;
            this.offlineMs = offlineMs;
            this.endpoint = endpoint;
            this.array = array;
            this.openF1Filter = openF1Filter;
        }

        boolean checksResults() {
            return endpoint != null;
        }

        boolean usesOpenF1() {
            return openF1Filter != null;
        }
    }

    private sessionEndPolicy() {
    }

    private static Policy fixed(long minutes) {
        long ms = minutes * MINUTE_MS;
        return new Policy(ms, ms, ms, null, null, null);
    }

    /** Null for a session this class does not know: the caller keeps the old timing. */
    static Policy of(String eventKey) {
        if (eventKey == null) {
            return null;
        }

        switch (eventKey) {
            case "race_event":
                return new Policy(75 * MINUTE_MS, 150 * MINUTE_MS, 105 * MINUTE_MS,
                        "results", "Results", "");
            case "sprint_event":
                return new Policy(30 * MINUTE_MS, 55 * MINUTE_MS, 35 * MINUTE_MS,
                        "sprint", "SprintResults", "");
            case "quali_event":
                // every segment ends with a chequered flag: only the third one is the end
                return new Policy(55 * MINUTE_MS, 80 * MINUTE_MS, 65 * MINUTE_MS,
                        "qualifying", "QualifyingResults", "&qualifying_phase=3");
            case "sprint_quali_event":
                return fixed(50);
            case "first_practice_event":
            case "second_practice_event":
            case "third_practice_event":
                return fixed(60);
            default:
                return null;
        }
    }

    static boolean deadlineReached(long now, long startMillis, Policy policy) {
        return now + SLACK_MS >= startMillis + policy.deadlineMs;
    }

    /** The next check, never later than the deadline. */
    static long nextCheckAt(long now, long startMillis, Policy policy) {
        return Math.min(now + STEP_MS, startMillis + policy.deadlineMs);
    }

    static long offlineAt(long startMillis, Policy policy) {
        return startMillis + policy.offlineMs;
    }

    /** The first alarm; when the window is already open (reboot, app update) it is now. */
    static long firstAlarmAt(long now, long startMillis, Policy policy) {
        return Math.max(now, startMillis + policy.firstCheckMs);
    }
}
