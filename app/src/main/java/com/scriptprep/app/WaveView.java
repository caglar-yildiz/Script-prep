package com.scriptprep.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;

/** Bars that move with the voice that is heard, like in a music app; calm while the app waits for one. */
final class WaveView extends View {
    enum Motion { STILL, WAITING, LISTENING, READING }

    private static final int BARS = 41;
    private static final int FRAME_MILLIS = 33;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SpeechMeter meter;
    private final Motion motion;
    private final boolean moving;
    private float shown;

    WaveView(Context context, SpeechMeter meter, Motion motion, int color) {
        super(context);
        this.meter = meter;
        this.motion = motion;
        moving = motion != Motion.STILL && animationsOn(context);
        paint.setColor(color);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** False when the phone's animations are turned off. */
    static boolean animationsOn(Context context) {
        return Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        double time = moving ? SystemClock.uptimeMillis() / 1000d : 0.4;
        float target = switch (motion) {
            case STILL -> 0;
            case WAITING -> 0.45f;
            case LISTENING -> Math.max(0.18f, meter.microphoneLevel());
            case READING -> {
                float level = meter.level();
                // A voice that does not say how loud it is still moves like speech.
                yield level < 0 ? 0.55f + 0.3f * (float) Math.sin(time * 5.3) * (float) Math.sin(time * 2.1) : level;
            }
        };
        // Up at once, down slowly, as level meters do.
        shown = !moving ? target : target > shown ? shown + (target - shown) * 0.6f : shown + (target - shown) * 0.22f;
        float pace = motion == Motion.WAITING ? 1.6f : 7f;
        float step = getWidth() / (float) BARS;
        float width = Math.min(step * 0.5f, getResources().getDisplayMetrics().density * 4);
        paint.setStrokeWidth(width);
        float middle = getHeight() / 2f;
        for (int i = 0; i < BARS; i++) {
            double outward = 1 - Math.abs(i - BARS / 2) / 22d;
            double shape = 0.45 + 0.55 * Math.abs(Math.sin(i * 1.7) * Math.cos(i * 0.6));
            double beat = 0.62 + 0.38 * Math.sin(time * pace + i * 1.9 + Math.sin(i * 0.7) * 3);
            double height = Math.max(0.07, outward * shape * beat * shown * 1.25);
            float half = Math.max(0.5f, (float) Math.min(1, height) * (getHeight() - width) / 2);
            float x = step * (i + 0.5f);
            canvas.drawLine(x, middle - half, x, middle + half, paint);
        }
        if (moving) {
            postInvalidateDelayed(FRAME_MILLIS);
        }
    }
}
