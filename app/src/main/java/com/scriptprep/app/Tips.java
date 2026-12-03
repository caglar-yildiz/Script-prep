package com.scriptprep.app;

import static com.scriptprep.app.Ui.ACCENT;
import static com.scriptprep.app.Ui.OUTLINE;
import static com.scriptprep.app.Ui.SURFACE_HIGH;
import static com.scriptprep.app.Ui.TEXT;
import static com.scriptprep.app.Ui.TEXT_SECONDARY;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.scriptprep.app.Ui.Kind;
import com.scriptprep.app.Ui.Type;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Short tips that point at a control the first time a screen is opened: the screen dims, the
 * control stays lit, and a card next to it says what it does. Each set of tips is shown once;
 * "Skip tips" turns all of them off. Controls are found by tag rather than held, because render()
 * builds a new screen often; a tip whose control is not on the screen is left out.
 */
final class Tips {
    private static final String PREFIX = "tips_seen_";
    private static final String ALL_OFF = "tips_off";
    private static final int DIM = 0xB3000000;
    private static final long SETTLE_MILLIS = 400;

    static final class Tip {
        final String tag;
        final int title;
        final int body;

        Tip(String tag, int title, int body) {
            this.tag = tag;
            this.title = title;
            this.body = body;
        }
    }

    private final Activity activity;
    private final Ui ui;
    private final List<Tip> tips;
    private final Spotlight spotlight;
    private final LinearLayout card;
    private int index = -1;

    private Tips(Activity activity, Ui ui, List<Tip> tips) {
        this.activity = activity;
        this.ui = ui;
        this.tips = tips;
        spotlight = new Spotlight(activity, ui);
        // A tap anywhere moves on, as most apps' tips do.
        spotlight.setOnClickListener(view -> next());
        spotlight.setClickable(true);
        card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(ui.dp(18), ui.dp(16), ui.dp(12), ui.dp(8));
        card.setBackground(ui.outlined(SURFACE_HIGH, 20, OUTLINE));
        card.setElevation(ui.dp(8));
        card.setClickable(true);
        card.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        spotlight.addView(card, new FrameLayout.LayoutParams(-1, -2));
    }

    /**
     * Shows the tips of a screen once, after its layout is done. Nothing happens when they were
     * seen before, when all tips were turned off, or when tips are already on the screen.
     */
    static Tips showOnce(Activity activity, Ui ui, SharedPreferences preferences, String set, Tip... tips) {
        if (preferences.getBoolean(ALL_OFF, false) || preferences.getBoolean(PREFIX + set, false)) {
            return null;
        }
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        for (int i = 0; i < decor.getChildCount(); i++) {
            if (decor.getChildAt(i) instanceof Spotlight) {
                return null;
            }
        }
        preferences.edit().putBoolean(PREFIX + set, true).apply();
        Tips shown = new Tips(activity, ui, Arrays.asList(tips));
        decor.addView(shown.spotlight, new FrameLayout.LayoutParams(-1, -1));
        // Wait for the screen underneath to be laid out, so the controls have their places, and
        // give the user a moment to see it first.
        shown.spotlight.postDelayed(shown::next, SETTLE_MILLIS);
        return shown;
    }

    /** Turns every tip off, for "Skip tips", and turns them back on for the app tour in Settings. */
    static void setAllOff(SharedPreferences preferences, boolean off) {
        SharedPreferences.Editor editor = preferences.edit().putBoolean(ALL_OFF, off);
        if (!off) {
            for (String key : new ArrayList<>(preferences.getAll().keySet())) {
                if (key.startsWith(PREFIX)) {
                    editor.remove(key);
                }
            }
        }
        editor.apply();
    }

    boolean showing() {
        return spotlight.getParent() != null;
    }

    /** Back closes the tips rather than the screen under them. */
    void close() {
        ViewGroup parent = (ViewGroup) spotlight.getParent();
        if (parent != null) {
            parent.removeView(spotlight);
        }
    }

    private void skipAll() {
        setAllOff(activity.getSharedPreferences("script_prep", Context.MODE_PRIVATE), true);
        close();
    }

    private void next() {
        if (!showing()) {
            return;
        }
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        while (++index < tips.size()) {
            View target = decor.findViewWithTag(tips.get(index).tag);
            if (target != null && target.isShown() && target.getWidth() > 0) {
                // Bring a control below the fold into view first, then light it once it has moved.
                target.requestRectangleOnScreen(new Rect(0, 0, target.getWidth(), target.getHeight()), true);
                Tip tip = tips.get(index);
                spotlight.post(() -> point(target, tip));
                return;
            }
        }
        close();
    }

    private void point(View target, Tip tip) {
        int[] where = new int[2];
        target.getLocationInWindow(where);
        int[] origin = new int[2];
        spotlight.getLocationInWindow(origin);
        int pad = ui.dp(6);
        RectF hole = new RectF(where[0] - origin[0] - pad, where[1] - origin[1] - pad,
            where[0] - origin[0] + target.getWidth() + pad, where[1] - origin[1] + target.getHeight() + pad);
        spotlight.setHole(hole);

        card.removeAllViews();
        TextView title = ui.text(activity.getString(tip.title), Type.SUBTITLE, TEXT);
        if (Build.VERSION.SDK_INT >= 28) {
            title.setAccessibilityHeading(true);
        }
        card.addView(title);
        card.addView(ui.text(activity.getString(tip.body), Type.BODY, TEXT_SECONDARY), ui.spaced(6));
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int remaining = remainingAfter(index);
        if (remaining > 0) {
            row.addView(ui.button(activity.getString(R.string.tips_skip), 0, Kind.TEXT, view -> skipAll()),
                new LinearLayout.LayoutParams(-2, -2));
        }
        row.addView(new View(activity), new LinearLayout.LayoutParams(0, 0, 1));
        TextView counter = ui.text(activity.getString(R.string.walkthrough_step, position(index), total()),
            Type.CAPTION, ACCENT);
        counter.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(counter);
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(-2, -2);
        nextParams.leftMargin = ui.dp(8);
        row.addView(ui.button(activity.getString(remaining > 0 ? R.string.walkthrough_next : R.string.tips_done),
            0, Kind.TEXT, view -> next()), nextParams);
        card.addView(row, ui.spaced(4));

        // Under the control when there is room, else above it.
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) card.getLayoutParams();
        int margin = ui.dp(16);
        params.leftMargin = margin;
        params.rightMargin = margin;
        boolean below = hole.centerY() < spotlight.getHeight() / 2f;
        if (below) {
            params.gravity = Gravity.TOP;
            params.topMargin = Math.round(hole.bottom) + ui.dp(12);
            params.bottomMargin = 0;
        } else {
            params.gravity = Gravity.BOTTOM;
            params.bottomMargin = spotlight.getHeight() - Math.round(hole.top) + ui.dp(12);
            params.topMargin = 0;
        }
        card.setLayoutParams(params);
        card.setAlpha(0f);
        card.animate().alpha(1f).setDuration(160);
    }

    /** Tips still to come after this one whose controls are on the screen. */
    private int remainingAfter(int current) {
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        int count = 0;
        for (int i = current + 1; i < tips.size(); i++) {
            View target = decor.findViewWithTag(tips.get(i).tag);
            if (target != null && target.isShown()) {
                count++;
            }
        }
        return count;
    }

    private int total() {
        return position(index) + remainingAfter(index);
    }

    /** The number of this tip among those that could be shown. */
    private int position(int current) {
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        int count = 0;
        for (int i = 0; i <= current; i++) {
            View target = decor.findViewWithTag(tips.get(i).tag);
            if (i == current || target != null && target.isShown()) {
                count++;
            }
        }
        return count;
    }

    /** Dims the window except a rounded window around the control a tip is about. */
    private static final class Spotlight extends FrameLayout {
        private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float radius;
        private RectF hole;

        Spotlight(Context context, Ui ui) {
            super(context);
            setWillNotDraw(false);
            dim.setColor(DIM);
            ring.setColor(ACCENT);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(ui.dp(2));
            radius = ui.dp(16);
        }

        void setHole(RectF value) {
            hole = value;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            path.reset();
            path.setFillType(Path.FillType.EVEN_ODD);
            path.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            if (hole != null) {
                path.addRoundRect(hole, radius, radius, Path.Direction.CW);
            }
            canvas.drawPath(path, dim);
            if (hole != null) {
                canvas.drawRoundRect(hole, radius, radius, ring);
            }
        }
    }
}
