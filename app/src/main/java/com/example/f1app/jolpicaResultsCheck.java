package com.example.f1app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** One short request: has Jolpica already published the classification of a session? */
final class jolpicaResultsCheck {

    static final int READY = 0;
    static final int NOT_READY = 1;
    static final int UNREACHABLE = 2;

    private static final String BASE = "https://api.jolpi.ca/ergast/f1/";

    private jolpicaResultsCheck() {
    }

    /** Blocking: call it from a background thread. */
    static int check(String season, int round, sessionEndPolicy.Policy policy) {
        if (!policy.checksResults()) {
            return UNREACHABLE;
        }

        HttpURLConnection connection = null;

        try {
            URL url = new URL(BASE + season + "/" + round + "/" + policy.endpoint
                    + ".json?limit=1");
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("Accept", "application/json");

            int code = connection.getResponseCode();

            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return NOT_READY;
            }

            if (code != HttpURLConnection.HTTP_OK) {
                return UNREACHABLE;
            }

            return hasResults(read(connection.getInputStream()), policy.array)
                    ? READY
                    : NOT_READY;
        } catch (IOException | JSONException | RuntimeException error) {
            return UNREACHABLE;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /** An empty Races list means the session has no classification yet. */
    static boolean hasResults(String body, String array) throws JSONException {
        JSONArray races = new JSONObject(body)
                .getJSONObject("MRData")
                .getJSONObject("RaceTable")
                .getJSONArray("Races");

        if (races.length() == 0) {
            return false;
        }

        JSONArray rows = races.getJSONObject(0).optJSONArray(array);
        return rows != null && rows.length() > 0;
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
