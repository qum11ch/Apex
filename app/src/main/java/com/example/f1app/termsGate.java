package com.example.f1app;

import android.animation.AnimatorInflater;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.widget.CompoundButtonCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;

import java.util.HashMap;
import java.util.Map;

/**
 * The current terms of use and privacy policy must be accepted by every signed-in user, with the
 * same two confirmations as at registration: the age (14+) and the acceptance of both documents
 * together with the processing of personal data (see registrationConsentBlock).
 *
 * The dialog is the layout dialog_terms_update, shown like the other dialogs of the app.
 *
 * The acceptance lives in termsAcceptance/{uid} (version, acceptedAt), outside the profile, so the
 * profile migration cannot overwrite it and it does not touch the profile rules. The question is
 * asked only after the profile migration is complete (users/{uid}/usernameMigrationComplete) and
 * never on the sign-in, registration, reset-password, legal-info and splash screens.
 *
 * Declining signs the user out and opens the app as a guest; nothing stored on the device is
 * cleared. The acceptance is kept on the device at once and sent to the database; a write that
 * did not reach the database is repeated at the next check. The record is deleted together
 * with the account (cleanupDeletedAccount, the privacy policy, section 6).
 *
 * A link of the dialog opens a document in the browser over the screen. The screen then leaves the
 * front, but the dialog must wait for the user with its ticks, so while a document is being opened
 * (openingDocument) release() keeps it; the flag is dropped when the screen comes back. A tap on a
 * link must not tick the box of its label: see registrationConsentBlock.markLinkTapped.
 */
final class termsGate {

    /**
     * The date of the published edition of both documents (docs/privacy and docs/terms).
     * Raise it, and the date in terms_gate_message (values and values-ru), when they change.
     */
    static final String TERMS_VERSION = "2026-12-04";

    private static final String TAG = "TermsGate";
    private static final String PREFS = "terms_gate";
    private static final String NODE = "termsAcceptance";

    private static boolean checking;
    private static Dialog dialog;
    private static Activity owner;

    /** A document of the dialog is being opened: the dialog stays under it, with its ticks. */
    private static boolean openingDocument;

    private termsGate() {
    }

    /** True when the accepted edition is the current one or a newer one. */
    static boolean covers(String accepted) {
        return accepted != null && accepted.compareTo(TERMS_VERSION) >= 0;
    }

    /** The user has just accepted the terms elsewhere (registration): no question is needed. */
    static void rememberAccepted(Context context, String uid) {
        if (uid == null || uid.isEmpty()) {
            return;
        }

        prefs(context).edit()
                .putString(acceptedKey(uid), TERMS_VERSION)
                .putString(syncedKey(uid), TERMS_VERSION)
                .apply();
    }

    private static boolean excluded(Activity activity) {
        return activity instanceof logInPageActivity
                || activity instanceof registerPageActivity
                || activity instanceof resetPageActivity
                || activity instanceof legalInfoActivity
                || activity instanceof splashActivity
                || activity instanceof splashNotificationActivity;
    }

    /** Called when any screen comes to the front. Quick for a user who has accepted. */
    static void check(Activity activity) {
        if (!(activity instanceof AppCompatActivity) || excluded(activity)
                || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        // the screen is back from the document: the dialog is still there, as the user left it
        if (owner == activity) {
            openingDocument = false;
        }

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null || checking || (dialog != null && dialog.isShowing())) {
            return;
        }

        final String uid = user.getUid();
        final Context app = activity.getApplicationContext();
        SharedPreferences prefs = prefs(app);

        if (covers(prefs.getString(acceptedKey(uid), null))) {
            if (!covers(prefs.getString(syncedKey(uid), null))) {
                writeAcceptance(app, uid);
            }

            return;
        }

        checking = true;
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();

        root.child("users").child(uid).child("usernameMigrationComplete").get()
                .addOnCompleteListener(migration -> {
                    if (!migration.isSuccessful()) {
                        checking = false;
                        Log.w(TAG, "Cannot read the migration state: no question");
                        return;
                    }

                    Object flag = migration.getResult().getValue();
                    boolean complete = Boolean.TRUE.equals(flag)
                            || "true".equalsIgnoreCase(String.valueOf(flag));

                    if (!complete) {
                        // the sign-in screen finishes the migration first
                        checking = false;
                        Log.i(TAG, "Profile migration is not complete: no question yet");
                        return;
                    }

                    root.child(NODE).child(uid).child("version").get()
                            .addOnCompleteListener(version -> {
                                checking = false;

                                if (!version.isSuccessful()) {
                                    Log.w(TAG, "Cannot read the accepted edition: no question");
                                    return;
                                }

                                String accepted = safeValue.string(version.getResult().getValue());
                                FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

                                if (current == null || !uid.equals(current.getUid())) {
                                    return;
                                }

                                if (covers(accepted)) {
                                    rememberAccepted(app, uid);
                                    return;
                                }

                                if (activity.isFinishing() || activity.isDestroyed()) {
                                    return;
                                }

                                show(activity, uid);
                            });
                });
    }

    /**
     * The screen leaves the front: its dialog goes away and is asked again when it returns. Not
     * when it leaves for a document of the dialog itself: the dialog waits under the browser.
     */
    static void release(Activity activity) {
        if (owner == activity && openingDocument) {
            return;
        }

        if (owner == activity && dialog != null) {
            dialog.dismiss();
        }

        if (owner == activity) {
            owner = null;
            dialog = null;
        }
    }

    private static void show(Activity host, String uid) {
        Dialog built = new Dialog(host);
        built.setContentView(R.layout.dialog_terms_update);
        built.setCancelable(false);
        built.setCanceledOnTouchOutside(false);

        Window window = built.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        CheckBox ageBox = built.findViewById(R.id.termsGateAgeBox);
        CheckBox termsBox = built.findViewById(R.id.termsGateTermsBox);
        TextView ageLabel = built.findViewById(R.id.termsGateAgeLabel);
        TextView termsLabel = built.findViewById(R.id.termsGateTermsLabel);
        Button accept = built.findViewById(R.id.termsGateAcceptButton);
        Button decline = built.findViewById(R.id.termsGateDeclineButton);

        tint(host, ageBox);
        tint(host, termsBox);

        // the label text is a tap target too; the links inside the second one open the documents
        // and must not tick its box
        ageLabel.setOnClickListener(view -> ageBox.toggle());
        termsLabel.setText(termsText(host));
        termsLabel.setLinkTextColor(ContextCompat.getColor(host, R.color.text_color_main));
        termsLabel.setMovementMethod(LinkMovementMethod.getInstance());
        termsLabel.setOnClickListener(registrationConsentBlock.toggleUnlessLinkTapped(termsBox));

        // "Accept" works only with both confirmations, like the register button (dimmed when off)
        accept.setStateListAnimator(
                AnimatorInflater.loadStateListAnimator(host, R.animator.register_button_state));
        accept.setEnabled(false);

        Runnable sync = () -> accept.setEnabled(ageBox.isChecked() && termsBox.isChecked());
        ageBox.setOnCheckedChangeListener((button, checked) -> sync.run());
        termsBox.setOnCheckedChangeListener((button, checked) -> sync.run());

        Context app = host.getApplicationContext();

        accept.setOnClickListener(view -> {
            built.dismiss();
            accept(app, uid);
        });

        decline.setOnClickListener(view -> {
            built.dismiss();
            decline(host);
        });

        dialog = built;
        owner = host;
        openingDocument = false;
        built.show();

        if (window != null) {
            int width = (int) (host.getResources().getDisplayMetrics().widthPixels * 0.92f);
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static void tint(Activity activity, CheckBox box) {
        int main = ContextCompat.getColor(activity, R.color.text_color_main);
        int grey = ContextCompat.getColor(activity, R.color.grey);

        CompoundButtonCompat.setButtonTintList(box, new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{main, grey}
        ));
    }

    /** The same text and links as the second checkbox of the registration. */
    private static CharSequence termsText(Activity activity) {
        String privacy = activity.getString(R.string.reg_consent_privacy_link);
        String terms = activity.getString(R.string.reg_consent_terms_link);
        String full = activity.getString(R.string.reg_consent_terms, privacy, terms);

        SpannableString text = new SpannableString(full);
        link(activity, text, full, privacy, registrationConsentBlock.PRIVACY_URL);
        link(activity, text, full, terms, registrationConsentBlock.TERMS_URL);
        return text;
    }

    private static void link(Activity activity, Spannable text, String full, String label,
                             String url) {
        int start = full.indexOf(label);

        if (start < 0) {
            return;
        }

        text.setSpan(new ClickableSpan() {
            @Override
            public void onClick(@NonNull View widget) {
                // the label must not toggle its box for this tap
                registrationConsentBlock.markLinkTapped(widget);

                // the screen goes to the background for the document: the dialog stays
                openingDocument = true;

                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (RuntimeException ignored) {
                    // no browser installed: the screen does not leave
                    openingDocument = false;
                }
            }

            @Override
            public void updateDrawState(@NonNull TextPaint paint) {
                super.updateDrawState(paint);
                paint.setUnderlineText(true);
            }
        }, start, start + label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void accept(Context app, String uid) {
        prefs(app).edit().putString(acceptedKey(uid), TERMS_VERSION).apply();
        writeAcceptance(app, uid);
    }

    /** The user does not accept: a guest from now on. Nothing on the device is cleared. */
    private static void decline(Activity activity) {
        Log.i(TAG, "The terms were declined: the user signs out");

        FirebaseAuth.getInstance().signOut();

        Intent home = new Intent(activity, MainActivity.class);
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity.startActivity(home);
    }

    /** The time is the server's: the rules accept only ServerValue.TIMESTAMP. */
    private static void writeAcceptance(Context app, String uid) {
        Map<String, Object> value = new HashMap<>();
        value.put("version", TERMS_VERSION);
        value.put("acceptedAt", ServerValue.TIMESTAMP);

        FirebaseDatabase.getInstance().getReference(NODE).child(uid).setValue(value)
                .addOnSuccessListener(unused -> prefs(app).edit()
                        .putString(syncedKey(uid), TERMS_VERSION).apply())
                .addOnFailureListener(error ->
                        Log.w(TAG, "The acceptance is not saved yet, it is repeated later", error));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String acceptedKey(String uid) {
        return "accepted_" + uid;
    }

    private static String syncedKey(String uid) {
        return "synced_" + uid;
    }
}
