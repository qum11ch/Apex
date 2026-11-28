package com.example.f1app;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

/** Follows the favorite driver of the signed-in user, whichever screen changes it. */
final class widgetFavoriteWatcher {
    private static DatabaseReference driverRef;
    private static DatabaseReference teamRef;
    private static ValueEventListener driverListener;
    private static ValueEventListener teamListener;
    private static DatabaseReference reference;
    private static ValueEventListener listener;

    private widgetFavoriteWatcher() {
    }

    static void attach(Context context) {
        Context app = context.getApplicationContext();
        detach();

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            return;
        }

        String uid = user.getUid();
        DatabaseReference profile = FirebaseDatabase.getInstance().getReference()
                .child("users").child(uid);

        driverRef = profile.child("choiceDriver");
        driverListener = new ValueEventListener() {
            private boolean initial = true;

            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String value = snapshot.getValue(String.class);

                if (value != null && (value.isEmpty() || "null".equals(value))) {
                    value = null;
                }

                if (initial) {
                    initial = false;
                    String team = snapshot.getValue(String.class);
                    widgetFavoriteTeam.profileChoiceSeen(
                            app, uid, team == null || team.isEmpty() || "null".equals(team) ? null : team);
                    return;
                }

                widgetFavoriteTeam.requestRefresh(app);
                widgetFavoriteDriver.requestRefresh(app);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // the periodic refresh still catches up
            }
        };

        teamRef = profile.child("choiceTeam");
        teamListener = new ValueEventListener() {
            private boolean initial = true;

            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (initial) {
                    initial = false;
                    return;
                }

                if (widgetRegistry.hasFavorite(app)) {
                    widgetRefreshWorker.runFresh(app);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // the periodic refresh still catches up
            }
        };

        driverRef.addValueEventListener(driverListener);
        teamRef.addValueEventListener(teamListener);
    }

    static void detach() {
        if (driverRef != null && driverListener != null) {
            driverRef.removeEventListener(driverListener);
        }

        if (teamRef != null && teamListener != null) {
            teamRef.removeEventListener(teamListener);
        }

        driverRef = null;
        teamRef = null;
        driverListener = null;
        teamListener = null;
    }
}