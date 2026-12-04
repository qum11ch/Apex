package com.example.f1app;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

public final class jolpicaPointsLoader {
    public interface Callback {
        void onLoaded(Result result);
        void onError(String message);
    }

    public static final class Result {
        public final double pointsA,pointsB;
        public final int round;
        public final String idA,idB;

        Result(double a, double b, int round, String idA, String idB) {
            pointsA=a;
            pointsB=b;
            this.round=round;
            this.idA=idA;
            this.idB=idB;
        }
    }

    private static final class Table {
        final int round;
        final JSONArray entries;

        Table(int round, JSONArray entries) {
            this.round = round;
            this.entries = entries;
        }
    }

    private static final Handler MAIN=new Handler(Looper.getMainLooper());

    public void load(boolean teams, String season, Integer afterRound, String idA, String titleA,
                     String idB, String titleB, Callback callback) {
        if (idA == null || idB == null || idA.equals(idB)) {
            MAIN.post(()->callback.onError("Invalid participants"));
            return;
        }
        request(teams, season, afterRound, idA, titleA, idB, titleB, callback);
    }

    public void loadSingle(boolean team, String season, Integer afterRound,
                           String id, String title, Callback callback) {
        if (id == null){
            MAIN.post(()->callback.onError("Invalid participant"));
            return;
        }
        request(team, season, afterRound, id, title, id, title, callback);
    }

    private void request(boolean teams, String season, Integer requested, String a, String an,
                         String b, String bn, Callback callback) {
        if (season == null || !season.matches("\\d{4}") || (requested != null && requested<0)) {
            MAIN.post(()->callback.onError("Invalid standings period"));
            return;
        }

        if (requested != null && requested == 0) {
            MAIN.post(()->callback.onLoaded(new Result(0,0,0,null,null)));
            return;
        }

        MAIN.post(()->loadLatest(teams, season, requested, a, an, b, bn, callback));
    }

    private static void loadLatest(boolean teams, String season, Integer requested, String a,
                                   String an, String b, String bn, Callback callback) {
        final standingsRepository.Kind kind = teams
                ? standingsRepository.Kind.CONSTRUCTORS
                : standingsRepository.Kind.DRIVERS;

        standingsRepository.load(kind, season, null, latestTable -> {
            try {
                if (latestTable == null) throw new Exception("Standings unavailable");

                Table latest = read(latestTable.json, teams, season, null);
                int effective = predictionStandingsPeriod.resolve(requested, latest.round);

                if (effective == latest.round) {
                    deliver(latest, latest, teams, season, requested, a, an, b, bn, callback);
                    return;
                }

                standingsRepository.load(kind, season, effective, periodTable -> {
                    try {
                        if (periodTable == null) throw new Exception("Standings unavailable");

                        Table table = read(periodTable.json, teams, season, effective);

                        if (table.round > effective) throw new Exception("Unsafe future standings response");

                        deliver(table, latest, teams, season, requested, a, an, b, bn, callback);
                    } catch (Exception e) {
                        fail(e, season, requested, a, b, callback);
                    }
                });
            } catch (Exception e) {
                fail(e, season, requested, a, b, callback);
            }
        });
    }

    private static void deliver(Table table, Table latest, boolean teams, String season,
                                Integer requested, String a, String an, String b, String bn,
                                Callback callback) {
        try {
            Double pa = null,pb = null;String ia = null,ib = null;
            for (int i = 0; i < table.entries.length(); i++) {
                JSONObject entry = table.entries.getJSONObject(i);
                JSONObject entity = entry.getJSONObject(teams ? "Constructor":"Driver");
                double points = entry.getDouble("points");

                if (!Double.isFinite(points)) throw new Exception("Invalid points");

                String id = entity.getString(teams?"constructorId":"driverId");

                if(match(entity, teams, a, an)){
                    pa=points;ia=id;
                }

                if(match(entity, teams, b, bn)){
                    pb=points;
                    ib=id;
                }
            }
            if (pa == null || pb == null)
                throw new Exception("Participant not found: " + a + " / " + b
                        + "; season=" + season + "; round=" + table.round);

            Result result = new Result(pa, pb, table.round, ia, ib);
            Log.d("StandingsPoints","season=" + season + " requested=" + requested
                    + " latest=" + latest.round + " used=" + table.round + " teams=" + teams);
            callback.onLoaded(result);
        } catch (Exception e) {
            fail(e, season, requested, a, b, callback);
        }
    }

    private static void fail(Exception e, String season, Integer requested, String a, String b,
                             Callback callback) {
        Log.e("StandingsPoints","Failed: season=" + season + " requested=" + requested
                + " participantA=" + a + " participantB=" + b, e);
        callback.onError(e.toString());
    }

    private static Table read(JSONObject json, boolean teams, String season, Integer round)
            throws Exception {
        JSONObject mr = json.getJSONObject("MRData");
        JSONArray lists = mr.getJSONObject("StandingsTable").getJSONArray("StandingsLists");
        if (lists.length()!=1) throw new Exception("Standings unavailable");
        JSONObject table = lists.getJSONObject(0);
        if(!season.equals(table.getString("season")))throw new Exception("Season mismatch");
        int represented=table.getInt("round");
        if(represented<0||(round!=null&&represented>round))throw new Exception("Round mismatch");
        JSONArray entries=table.getJSONArray(teams?"ConstructorStandings":"DriverStandings");
        if(entries.length()<mr.optInt("total",entries.length()))throw new Exception("Incomplete standings");
        return new Table(represented, entries);
    }

    /** red_bull (Jolpica) and redbull (our protocols) are the same team. */
    private static String norm(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static boolean sameId(String wanted, String found) {
        String x = norm(wanted);
        return !x.isEmpty() && x.equals(norm(found));
    }

    private static boolean match(JSONObject e,boolean team,String id,String title) {
        if(team)return sameId(id, e.optString("constructorId"));
        return sameId(id, e.optString("driverId"))||id.equals(e.optString("code"))
                ||(title!=null&&title.equals((e.optString("givenName")+" "+e.optString("familyName")).trim()));
    }
}
