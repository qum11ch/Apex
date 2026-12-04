package com.example.f1app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The current terms of use and privacy policy must be accepted by every signed-in user, with the
 * same two confirmations as at registration: the age (14+) and the acceptance of both documents
 * together with the processing of personal data (see registrationConsentBlock).
 *
 * The acceptance lives in termsAcceptance/{uid} (version, acceptedAt), outside the profile, so the
 * profile migration cannot overwrite it and it does not touch the profile rules. The question is
 * asked only after the profile migration is complete (users/{uid}/usernameMigrationComplete) and
 * never on the sign-in, registration, reset-password, legal-info and splash screens.
 *
 * Declining signs the user out and opens the app as a guest; nothing stored on the device is
 * cleared. The acceptance is kept on the device at once and sent to the database; a write that
 * did not reach the database is repeated at the next check. The record must be deleted together
 * with the account (the privacy policy, section 6).
 */
final class termsGate {

    /**
     * The date of the published edition of both documents (docs/privacy and docs/terms).
     * Raise it, and the date in the two dialog texts below, when the documents change.
     */
    static final String TERMS_VERSION = "2026-12-04";

    private static final String TAG = "TermsGate";
    private static final String PREFS = "terms_gate";
    private static final String NODE = "termsAcceptance";

    private static boolean checking;
    private static AlertDialog dialog;
    private static Activity owner;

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

                                show((AppCompatActivity) activity, uid);
                            });
                });
    }

    /** The screen leaves the front: its dialog goes away and is asked again when it returns. */
    static void release(Activity activity) {
        if (owner == activity && dialog != null) {
            dialog.dismiss();
        }

        if (owner == activity) {
            owner = null;
            dialog = null;
        }
    }

    private static void show(AppCompatActivity host, String uid) {
        boolean ru = "ru".equals(Locale.getDefault().getLanguage());
        float density = host.getResources().getDisplayMetrics().density;

        LinearLayout body = new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Math.round(20 * density), Math.round(8 * density),
                Math.round(20 * density), 0);

        TextView intro = new TextView(host);
        intro.setText(ru
                ? "Мы обновили Политику конфиденциальности и Пользовательское соглашение (редакция от 4 декабря 2026 г.). Чтобы продолжить пользоваться аккаунтом, подтвердите возраст и примите документы."
                : "We have updated the Privacy Policy and the Terms of Use (edition of December 4, 2026). To keep using your account, please confirm your age and accept the documents.");
        body.addView(intro);

        CheckBox ageBox = new CheckBox(host);
        CheckBox termsBox = new CheckBox(host);
        body.addView(row(host, ageBox, host.getString(R.string.reg_consent_age),
                Math.round(16 * density)));
        body.addView(row(host, termsBox, termsText(host), Math.round(8 * density)));

        TextView note = new TextView(host);
        note.setTextSize(13);
        note.setPadding(0, Math.round(16 * density), 0, Math.round(8 * density));
        note.setText(ru
                ? "Если вы не согласны, нажмите «Выйти из аккаунта»: приложение останется доступным без аккаунта, а ваши данные сохранятся в аккаунте до его удаления. Удалить их можно, войдя в аккаунт (Настройки → «Удалить аккаунт»), или написав на f1.app@mail.ru."
                : "If you do not agree, tap \"Sign out\": the app stays available without an account, and your data stays in the account until it is deleted. You can delete it by signing in (Settings → Delete account) or by writing to f1.app@mail.ru.");
        body.addView(note);

        ScrollView scroll = new ScrollView(host);
        scroll.addView(body);

        AlertDialog built = new AlertDialog.Builder(host)
                .setTitle(ru ? "Обновлённое соглашение" : "Updated terms")
                .setView(scroll)
                .setCancelable(false)
                .setPositiveButton(ru ? "Принять" : "Accept",
                        (d, which) -> accept(host.getApplicationContext(), uid))
                .setNegativeButton(ru ? "Выйти из аккаунта" : "Sign out",
                        (d, which) -> decline(host))
                .create();

        built.setCanceledOnTouchOutside(false);

        // "Accept" works only with both confirmations, like the register button
        built.setOnShowListener(shown -> {
            Button accept = built.getButton(AlertDialog.BUTTON_POSITIVE);
            accept.setEnabled(false);

            Runnable sync = () -> accept.setEnabled(ageBox.isChecked() && termsBox.isChecked());
            ageBox.setOnCheckedChangeListener((button, checked) -> sync.run());
            termsBox.setOnCheckedChangeListener((button, checked) -> sync.run());
        });

        dialog = built;
        owner = host;
        built.show();
    }

    /** A checkbox and a separate label, so the box stays level with the first line of the label. */
    private static View row(Activity activity, CheckBox box, CharSequence text, int topMargin) {
        float density = activity.getResources().getDisplayMetrics().density;

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = topMargin;
        row.setLayoutParams(rowParams);

        row.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView label = new TextView(activity);
        label.setText(text);
        label.setMovementMethod(LinkMovementMethod.getInstance());
        label.setPadding(0, Math.round(6 * density), 0, 0);
        label.setOnClickListener(view -> box.toggle());

        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelParams.setMarginStart(Math.round(8 * density));
        row.addView(label, labelParams);

        return row;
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
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (RuntimeException ignored) {
                    // no browser installed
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
