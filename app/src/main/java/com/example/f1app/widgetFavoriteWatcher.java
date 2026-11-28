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

        reference = FirebaseDatabase.getInstance().getReference()
                .child("users").child(uid).child("choiceDriver");

        listener = new ValueEventListener() {
            private boolean initial = true;

            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String value = snapshot.getValue(String.class);

                if (value != null && (value.isEmpty() || "null".equals(value))) {
                    value = null;
                }

                if (initial) {
                    initial = false;
                    widgetFavoriteDriver.profileChoiceSeen(app, uid, value);
                    return;
                }

                widgetFavoriteDriver.requestRefresh(app);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // the periodic refresh still catches up
            }
        };

        reference.addValueEventListener(listener);
    }

    static void detach() {
        if (reference != null && listener != null) {
            reference.removeEventListener(listener);
        }

        reference = null;
        listener = null;
    }
}