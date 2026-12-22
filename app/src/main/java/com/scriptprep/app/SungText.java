package com.scriptprep.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.widget.ScrollView;
import android.widget.TextView;

/** A line whose words light up as they are read, like the lyrics of a song. */
@SuppressLint({"ViewConstructor", "AppCompatCustomView"})
final class SungText extends TextView {
    private static final int CHECK_MILLIS = 70;

    private final SpeechMeter meter;
    private final ForegroundColorSpan ahead;
    private final Runnable check = this::update;
    private SpannableString line;
    private int heard = -1;

    SungText(Context context, SpeechMeter meter, int aheadColor) {
        super(context);
        this.meter = meter;
        ahead = new ForegroundColorSpan(aheadColor);
    }

    void sing(String text) {
        line = new SpannableString(text);
        setText(line, BufferType.SPANNABLE);
        update();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(check);
        super.onDetachedFromWindow();
    }

    private void update() {
        removeCallbacks(check);
        int now = meter.heard();
        if (now != heard) {
            heard = now;
            android.text.Spannable text = (android.text.Spannable) getText();
            text.removeSpan(ahead);
            if (now < text.length()) {
                text.setSpan(ahead, now, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            keepInView(now);
        }
        if (isAttachedToWindow() && now < line.length()) {
            postDelayed(check, CHECK_MILLIS);
        }
    }

    /** A long line scrolls along with the voice. */
    private void keepInView(int index) {
        android.view.ViewParent parent = getParent();
        int top = getTop();
        while (parent instanceof android.view.View view && !(parent instanceof ScrollView)) {
            top += view.getTop();
            parent = view.getParent();
        }
        if (parent instanceof ScrollView scroll && getLayout() != null && scroll.getHeight() > 0) {
            int bottom = top + getPaddingTop() + getLayout().getLineBottom(getLayout().getLineForOffset(index));
            if (bottom > scroll.getScrollY() + scroll.getHeight() * 3 / 4) {
                scroll.smoothScrollTo(0, bottom - scroll.getHeight() / 2);
            }
        }
    }
}
