package com.example.f1app;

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
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.widget.CompoundButtonCompat;
import androidx.core.widget.TextViewCompat;

/**
 * Two required checkboxes shown above the register button: the user is at least
 * 14 years old, and accepts the privacy policy and the terms of use.
 * Each row is a checkbox plus a separate label, so the box stays level with the
 * first line of a multi-line label.
 */
public final class registrationConsentBlock {

    static final String PRIVACY_URL = "https://qum11ch.github.io/Apex/privacy/";
    static final String TERMS_URL = "https://qum11ch.github.io/Apex/terms/";

    private final CheckBox ageBox;
    private final CheckBox termsBox;

    private registrationConsentBlock(CheckBox ageBox, CheckBox termsBox) {
        this.ageBox = ageBox;
        this.termsBox = termsBox;
    }

    public boolean isAccepted() {
        return ageBox.isChecked() && termsBox.isChecked();
    }

    /** Full opacity when the button can be pressed, half transparent otherwise. */
    public static void applyButtonLook(View button) {
        button.setAlpha(button.isEnabled() ? 1f : 0.5f);
    }

    /**
     * Inserts the block between the favourite cards and the register button.
     * The layout file does not have to change.
     */
    public static registrationConsentBlock attach(Activity activity, Runnable onChanged) {
        View buttonLayout = activity.findViewById(R.id.registerButton_layout);
        View anchor = activity.findViewById(R.id.favDriverTeams_layout);
        ViewGroup parent = (ViewGroup) buttonLayout.getParent();

        float density = activity.getResources().getDisplayMetrics().density;

        CheckBox ageBox = checkBox(activity, onChanged);
        TextView ageLabel = label(activity, activity.getString(R.string.reg_consent_age));
        ageLabel.setOnClickListener(view -> ageBox.toggle());

        CheckBox termsBox = checkBox(activity, onChanged);
        TextView termsLabel = label(activity, termsText(activity));
        termsLabel.setOnClickListener(view -> termsBox.toggle());

        LinearLayout block = new LinearLayout(activity);
        block.setId(View.generateViewId());
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(row(activity, ageBox, ageLabel));

        View termsRow = row(activity, termsBox, termsLabel);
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

    private static LinearLayout row(Activity activity, CheckBox box, TextView label) {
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

        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
        );
        labelParams.setMarginStart(Math.round(8 * density));
        row.addView(label, labelParams);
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

    private static TextView label(Activity activity, CharSequence text) {
        float density = activity.getResources().getDisplayMetrics().density;

        TextView label = new TextView(activity);
        label.setText(text);
        TextViewCompat.setTextAppearance(label, R.style.TextStyle_Gram_Regular_ForInfo);

        int main = ContextCompat.getColor(activity, R.color.text_color_main);
        label.setTextColor(main);
        label.setLinkTextColor(main);
        label.setMovementMethod(LinkMovementMethod.getInstance());
        // the box drawable has its own inner padding; this puts the first text line level with it
        label.setPadding(0, Math.round(6 * density), 0, 0);
        return label;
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
