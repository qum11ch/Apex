package com.example.f1app;

import android.animation.AnimatorInflater;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.widget.CompoundButtonCompat;

/**
 * Two required checkboxes shown above the register button: the user is at least
 * 14 years old, and accepts the privacy policy and the terms of use.
 * Each row is a checkbox plus a separate label, so the box stays level with the
 * first line of a multi-line label. The register button is dimmed to half opacity
 * while it is disabled.
 */
public final class registrationConsentBlock {

    static final String PRIVACY_URL = "https://qum11ch.github.io/Apex/privacy/";
    static final String TERMS_URL = "https://qum11ch.github.io/Apex/terms/";

    /**
     * True for a moment after a link of a label was tapped. The tap on a link also reaches the click
     * listener of the label (the view posts its click after the touch), so without this flag the box
     * under the label would be ticked just by opening a document. Main thread only.
     */
    private static boolean linkTapped;

    private final CheckBox ageBox;
    private final CheckBox termsBox;

    private registrationConsentBlock(CheckBox ageBox, CheckBox termsBox) {
        this.ageBox = ageBox;
        this.termsBox = termsBox;
    }

    public boolean isAccepted() {
        return ageBox.isChecked() && termsBox.isChecked();
    }

    /** Call from the onClick of a link span of a label that toggles a box (here and in termsGate). */
    static void markLinkTapped(View widget) {
        linkTapped = true;
        widget.postDelayed(() -> linkTapped = false, 400);
    }

    /** The click listener of a label: toggles the box, except when the tap was meant for a link. */
    static View.OnClickListener toggleUnlessLinkTapped(CheckBox box) {
        return view -> {
            if (linkTapped) {
                linkTapped = false;
                return;
            }

            box.toggle();
        };
    }

    /**
     * Inserts the block between the favourite cards and the register button.
     * The layout file does not have to change.
     */
    public static registrationConsentBlock attach(Activity activity, Runnable onChanged) {
        View buttonLayout = activity.findViewById(R.id.registerButton_layout);
        View anchor = activity.findViewById(R.id.favDriverTeams_layout);
        View registerButton = activity.findViewById(R.id.registerButton);
        ViewGroup parent = (ViewGroup) buttonLayout.getParent();

        float density = activity.getResources().getDisplayMetrics().density;

        // half opacity whenever the button is disabled, whoever changes its state
        registerButton.setStateListAnimator(
                AnimatorInflater.loadStateListAnimator(activity, R.animator.register_button_state)
        );

        CheckBox ageBox = checkBox(activity, onChanged);
        CheckBox termsBox = checkBox(activity, onChanged);

        LinearLayout block = new LinearLayout(activity);
        block.setId(View.generateViewId());
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(row(activity, ageBox, activity.getString(R.string.reg_consent_age)));

        View termsRow = row(activity, termsBox, termsText(activity));
        LinearLayout.LayoutParams termsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        termsParams.topMargin = Math.round(12 * density);
        block.addView(termsRow, termsParams);

        RelativeLayout.LayoutParams blockParams = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        blockParams.addRule(RelativeLayout.BELOW, anchor.getId());
        blockParams.topMargin = Math.round(20 * density);
        parent.addView(block, blockParams);

        RelativeLayout.LayoutParams buttonParams =
                (RelativeLayout.LayoutParams) buttonLayout.getLayoutParams();
        buttonParams.addRule(RelativeLayout.BELOW, block.getId());
        buttonLayout.setLayoutParams(buttonParams);

        return new registrationConsentBlock(ageBox, termsBox);
    }

    private static LinearLayout row(Activity activity, CheckBox box, CharSequence text) {
        float density = activity.getResources().getDisplayMetrics().density;

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        row.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // inflated from XML so it gets exactly the same text appearance and weight
        // as the section titles (TextStyle.Gram.Regular.ForInfo + textStyle=normal)
        TextView label = (TextView) LayoutInflater.from(activity)
                .inflate(R.layout.view_register_consent_label, row, false);
        label.setText(text);
        label.setLinkTextColor(ContextCompat.getColor(activity, R.color.text_color_main));
        label.setMovementMethod(LinkMovementMethod.getInstance());
        // the box drawable has its own inner padding; this puts the first text line level with it
        label.setPadding(0, Math.round(6 * density), 0, 0);
        ((LinearLayout.LayoutParams) label.getLayoutParams())
                .setMarginStart(Math.round(8 * density));
        label.setOnClickListener(toggleUnlessLinkTapped(box));
        row.addView(label);
        return row;
    }

    private static CheckBox checkBox(Activity activity, Runnable onChanged) {
        CheckBox box = new CheckBox(activity);
        box.setMinWidth(0);
        box.setMinHeight(0);
        box.setPadding(0, 0, 0, 0);

        int main = ContextCompat.getColor(activity, R.color.text_color_main);
        int grey = ContextCompat.getColor(activity, R.color.grey);

        CompoundButtonCompat.setButtonTintList(box, new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{main, grey}
        ));
        box.setOnCheckedChangeListener((button, checked) -> onChanged.run());
        return box;
    }

    private static CharSequence termsText(Activity activity) {
        String privacy = activity.getString(R.string.reg_consent_privacy_link);
        String terms = activity.getString(R.string.reg_consent_terms_link);
        String full = activity.getString(R.string.reg_consent_terms, privacy, terms);

        SpannableString text = new SpannableString(full);
        link(activity, text, full, privacy, PRIVACY_URL);
        link(activity, text, full, terms, TERMS_URL);
        return text;
    }

    private static void link(
            Activity activity,
            SpannableString text,
            String full,
            String label,
            String url
    ) {
        int start = full.indexOf(label);

        if (start < 0) {
            return;
        }

        text.setSpan(new ClickableSpan() {
            @Override
            public void onClick(@NonNull View widget) {
                // the label must not toggle its box for this tap
                markLinkTapped(widget);

                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (ActivityNotFoundException ignored) {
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
}
