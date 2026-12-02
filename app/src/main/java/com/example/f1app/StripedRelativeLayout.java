package com.example.f1app;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.widget.RelativeLayout;

public class StripedRelativeLayout extends RelativeLayout {

    private boolean backgroundLocked;

    public StripedRelativeLayout(Context context) {
        super(context);
    }

    public StripedRelativeLayout(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public StripedRelativeLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);

        TypedArray array = context.obtainStyledAttributes(
                attrs, R.styleable.StripedRelativeLayout, defStyleAttr, 0);
        try {
            // Read after super(): the XML background is applied first, later calls are ignored.
            backgroundLocked = array.getBoolean(
                    R.styleable.StripedRelativeLayout_lockBackground, false);
        } finally {
            array.recycle();
        }
    }

    @Override
    public void setBackground(Drawable background) {
        if (backgroundLocked) {
            return;
        }
        super.setBackground(background);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void setBackgroundDrawable(Drawable background) {
        if (backgroundLocked) {
            return;
        }
        super.setBackgroundDrawable(background);
    }

    @Override
    public void setBackgroundResource(int resid) {
        if (backgroundLocked) {
            return;
        }
        super.setBackgroundResource(resid);
    }

    @Override
    public void setBackgroundColor(int color) {
        if (backgroundLocked) {
            return;
        }
        super.setBackgroundColor(color);
    }

    @Override
    protected int getSuggestedMinimumHeight() {
        return getMinimumHeight();
    }
}
