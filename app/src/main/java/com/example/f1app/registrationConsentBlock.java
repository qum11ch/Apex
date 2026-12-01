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
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.widget.CompoundButtonCompat;
import androidx.core.widget.TextViewCompat;

/**
 * Two required checkboxes shown above the register button: the user is at least
 * 14 years old, and accepts the privacy policy and the terms of use.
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

    /**
     * Inserts the block between the favourite cards and the register button.
     * The layout file does not have to change.
     */
    public static registrationConsentBlock attach(Activity activity, Runnable onChanged) {
        View buttonLayout = activity.findViewById(R.id.registerButton_layout);
        View anchor = activity.findViewById(R.id.favDriverTeams_layout);
        ViewGroup parent = (ViewGroup) buttonLayout.getParent();

        float density = activity.getResources().getDisplayMetrics().density;

        CheckBox ageBox = box(
                activity,
                activity.getString(R.string.reg_consent_age),
                onChanged
        );
        CheckBox termsBox = box(activity, termsText(activity), onChanged);

        LinearLayout block = new LinearLayout(activity);
        block.setId(View.generateViewId());
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(ageBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout.LayoutParams termsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        termsParams.topMargin = Math.round(8 * density);
        block.addView(termsBox, termsParams);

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

    private static CheckBox box(Activity activity, CharSequence text, Runnable onChanged) {
        CheckBox box = new CheckBox(activity);
        box.setText(text);
        TextViewCompat.setTextAppearance(box, R.style.TextStyle_Gram_Regular_ForInfo);

        int main = ContextCompat.getColor(activity, R.color.text_color_main);
        int grey = ContextCompat.getColor(activity, R.color.grey);

        box.setTextColor(main);
        box.setLinkTextColor(main);
        CompoundButtonCompat.setButtonTintList(box, new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{main, grey}
        ));
        box.setMovementMethod(LinkMovementMethod.getInstance());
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
