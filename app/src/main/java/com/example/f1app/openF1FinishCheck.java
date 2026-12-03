package com.example.f1app;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * The first step of the finish check: did OpenF1 record a chequered flag for the session?
 *
 * The free plan has no live data, so during a session OpenF1 may answer 401/403 or an empty
 * list. Every such answer is simply "not known": the caller goes on to Jolpica.
 * The sessions endpoint is not used: its date_end is the planned end, not the real one.
 */
final class openF1FinishCheck {

    private static final String BASE = "https://api.openf1.org/v1/race_control?flag=CHEQUERED";
    private static final long WINDOW_MS = 4L * 60 * 60 * 1000;
    private static final DateTimeFormatter UTC =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);

    private openF1FinishCheck() {
    }

    /** The flags of the time window that starts with the session. */
    static String url(long startMillis, sessionEndPolicy.Policy policy) {
        return BASE + policy.openF1Filter
                + "&date%3E=" + UTC.format(Instant.ofEpochMilli(startMillis))
                + "&date%3C" + UTC.format(Instant.ofEpochMilli(startMillis + WINDOW_MS));
    }

    /** Blocking: call it from a background thread. False on any doubt. */
    static boolean finished(long startMillis, sessionEndPolicy.Policy policy) {
        if (!policy.usesOpenF1()) {
            return false;
        }

        HttpURLConnection connection = null;

        try {
            connection = (HttpURLConnection) new URL(url(startMillis, policy)).openConnection();
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(3000);
            connection.setRequestProperty("Accept", "application/json");

            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return false;
            }

            return new JSONArray(read(connection.getInputStream())).length() > 0;
        } catch (IOException | JSONException | RuntimeException error) {
            return false;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String read(InputStream stream) throws IOException {
        StringBuilder text = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;

            while ((line = reader.readLine()) != null) {
                text.append(line);
            }
        }

        return text.toString();
    }
}
