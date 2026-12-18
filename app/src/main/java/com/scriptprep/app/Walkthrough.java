package com.scriptprep.app;

import static com.scriptprep.app.Ui.ACCENT;
import static com.scriptprep.app.Ui.ACCENT_CONTAINER;
import static com.scriptprep.app.Ui.BACKGROUND;
import static com.scriptprep.app.Ui.SURFACE_HIGHEST;
import static com.scriptprep.app.Ui.TEXT;
import static com.scriptprep.app.Ui.TEXT_SECONDARY;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.scriptprep.app.Ui.Kind;
import com.scriptprep.app.Ui.Type;

/**
 * The tour a new user sees once, after the splash: what the app does, page by page, with a Skip
 * button on every page. It ends on a choice between the sample scene and adding a first text, and
 * Settings → App tour shows it again. Like the splash it lies on the window's decor view, so the
 * screens that render() puts in place underneath stay as they are.
 */
final class Walkthrough {
    static final String SEEN_PREFERENCE = "walkthrough_seen";

    interface Listener {
        /** The tour ended: skipped, finished, or closed with Back. */
        void finished(Ending ending);
    }

    enum Ending { SKIPPED, SAMPLE, START }

    private static final class Page {
        final int icon;
        final int title;
        final int body;

        Page(int icon, int title, int body) {
            this.icon = icon;
            this.title = title;
            this.body = body;
        }
    }

    private static final Page[] PAGES = {
        new Page(0, R.string.walkthrough_welcome_title, R.string.walkthrough_welcome_body),
        new Page(R.drawable.ic_texts, R.string.walkthrough_add_title, R.string.walkthrough_add_body),
        new Page(R.drawable.ic_person, R.string.walkthrough_role_title, R.string.walkthrough_role_body),
        new Page(R.drawable.ic_eye, R.string.walkthrough_memorize_title, R.string.walkthrough_memorize_body),
        new Page(R.drawable.ic_mic, R.string.walkthrough_more_title, R.string.walkthrough_more_body),
    };
    private static final long PAGE_FADE = 180;
    private static final int SWIPE_DISTANCE = 64;

    private final Activity activity;
    private final Ui ui;
    private final Listener listener;
    private final FrameLayout root;
    private final LinearLayout page;
    private final LinearLayout dots;
    private final LinearLayout actions;
    private final TextView skip;
    private int index;

    /** A fresh start from the launcher by someone who has not seen the tour yet. */
    static boolean wanted(SharedPreferences preferences, Bundle state, Intent intent) {
        return Splash.wanted(state, intent) && !preferences.getBoolean(SEEN_PREFERENCE, false);
    }

    /**
     * Shows the tour over the whole window and remembers that it was seen. {@code source} says where
     * it was opened ("first_launch" or "settings") for the usage events.
     */
    static Walkthrough show(Activity activity, Ui ui, SharedPreferences preferences, String source,
        Listener listener) {
        preferences.edit().putBoolean(SEEN_PREFERENCE, true).apply();
        Analytics.log(activity, Analytics.TUTORIAL_BEGIN, Analytics.params(Analytics.PARAM_SOURCE, source));
        Walkthrough walkthrough = new Walkthrough(activity, ui, listener);
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        decor.addView(walkthrough.root, new FrameLayout.LayoutParams(-1, -1));
        walkthrough.showPage(0);
        return walkthrough;
    }

    private Walkthrough(Activity activity, Ui ui, Listener listener) {
        this.activity = activity;
        this.ui = ui;
        this.listener = listener;

        root = new FrameLayout(activity);
        root.setBackgroundColor(BACKGROUND);
        // Nothing underneath can be tapped or read out while the tour is open.
        root.setClickable(true);
        root.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 28) {
            root.setAccessibilityPaneTitle(activity.getString(R.string.walkthrough_title));
        }

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(activity);
        top.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        top.setPadding(ui.dp(8), ui.dp(6), ui.dp(12), ui.dp(6));
        top.setMinimumHeight(ui.dp(60));
        skip = ui.text(activity.getString(R.string.walkthrough_skip), Type.LABEL, TEXT_SECONDARY);
        skip.setTextSize(15);
        skip.setGravity(Gravity.CENTER);
        skip.setMinHeight(ui.dp(48));
        skip.setMinWidth(ui.dp(48));
        skip.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        skip.setBackground(ui.rippleMask(0x2EFFFFFF, 999));
        skip.setClickable(true);
        skip.setFocusable(true);
        skip.setOnClickListener(view -> close(Ending.SKIPPED));
        top.addView(skip, new LinearLayout.LayoutParams(-2, -2));
        column.addView(top, Ui.matchWidth());

        page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(ui.dp(32), 0, ui.dp(32), 0);
        // A screen reader reads each new page out as it comes in.
        page.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        column.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));

        dots = new LinearLayout(activity);
        dots.setGravity(Gravity.CENTER);
        dots.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        column.addView(dots, ui.spaced(8));

        actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setPadding(ui.dp(24), ui.dp(20), ui.dp(24), ui.dp(20));
        column.addView(actions, Ui.matchWidth());

        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int[] bars = systemInsets(insets);
            column.setPadding(bars[0], bars[1], bars[2], bars[3]);
            return insets;
        });

        listenForSwipes(activity, ui);
    }

    /**
     * Swiping left and right turns the pages, like the tour of most apps. It is only a shortcut:
     * Back and Next do the same, and are what screen readers and switch access use, so the touch
     * listener has no click of its own to report.
     */
    @SuppressLint("ClickableViewAccessibility")
    private void listenForSwipes(Activity activity, Ui ui) {
        GestureDetector swipes = new GestureDetector(activity, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent event) {
                return true;
            }

            @Override
            public boolean onFling(MotionEvent start, MotionEvent end, float velocityX, float velocityY) {
                if (start == null) {
                    return false;
                }
                float dx = end.getX() - start.getX();
                if (Math.abs(dx) < ui.dp(SWIPE_DISTANCE) || Math.abs(dx) < Math.abs(end.getY() - start.getY())) {
                    return false;
                }
                boolean forward = (dx < 0) != (root.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);
                if (forward && index < PAGES.length - 1) {
                    showPage(index + 1);
                } else if (!forward && index > 0) {
                    showPage(index - 1);
                }
                return true;
            }
        });
        root.setOnTouchListener((view, event) -> swipes.onTouchEvent(event));
    }

    @SuppressWarnings("deprecation")
    private static int[] systemInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets value = insets.getInsets(WindowInsets.Type.systemBars()
                | WindowInsets.Type.displayCutout());
            return new int[] {value.left, value.top, value.right, value.bottom};
        }
        return new int[] {insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
            insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom()};
    }

    /** Back goes to the previous page, and from the first page closes the tour. */
    boolean back() {
        if (index > 0) {
            showPage(index - 1);
        } else {
            close(Ending.SKIPPED);
        }
        return true;
    }

    boolean showing() {
        return root.getParent() != null;
    }

    private void close(Ending ending) {
        if (!showing()) {
            return;
        }
        if (ending == Ending.SKIPPED) {
            // Which page people leave on shows which page loses them.
            Analytics.log(activity, Analytics.TUTORIAL_SKIP,
                Analytics.params(Analytics.PARAM_PAGE, String.valueOf(index + 1)));
        } else {
            Analytics.log(activity, Analytics.TUTORIAL_COMPLETE, Analytics.params(Analytics.PARAM_ENDING,
                ending == Ending.SAMPLE ? "sample" : "first_text"));
        }
        root.animate().alpha(0f).setDuration(PAGE_FADE).withEndAction(() -> {
            ViewGroup parent = (ViewGroup) root.getParent();
            if (parent != null) {
                parent.removeView(root);
            }
        });
        listener.finished(ending);
    }

    private void showPage(int target) {
        boolean first = page.getChildCount() == 0;
        index = target;
        if (first) {
            fill();
            return;
        }
        page.animate().alpha(0f).setDuration(PAGE_FADE / 2).withEndAction(() -> {
            fill();
            page.setAlpha(0f);
            page.animate().alpha(1f).setDuration(PAGE_FADE).setInterpolator(new DecelerateInterpolator());
        });
    }

    private void fill() {
        Page current = PAGES[index];
        boolean last = index == PAGES.length - 1;
        page.removeAllViews();
        page.addView(new View(activity), new LinearLayout.LayoutParams(-1, 0, 1));
        if (current.icon == 0) {
            ImageView badge = new ImageView(activity);
            badge.setImageResource(R.drawable.memo_badge);
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            page.addView(badge, new LinearLayout.LayoutParams(ui.dp(112), ui.dp(112)));
        } else {
            FrameLayout tile = ui.iconTile(current.icon, ACCENT, ACCENT_CONTAINER, 112);
            tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            page.addView(tile);
        }
        TextView step = ui.text(activity.getString(R.string.walkthrough_step, index + 1, PAGES.length),
            Type.OVERLINE, ACCENT);
        step.setGravity(Gravity.CENTER);
        page.addView(step, ui.spaced(36));
        TextView title = ui.text(activity.getString(current.title), Type.HEADLINE, TEXT);
        title.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 28) {
            title.setAccessibilityHeading(true);
        }
        page.addView(title, ui.spaced(10));
        TextView body = ui.text(activity.getString(current.body), Type.BODY_LARGE, TEXT_SECONDARY);
        body.setGravity(Gravity.CENTER);
        page.addView(body, ui.spaced(14));
        page.addView(new View(activity), new LinearLayout.LayoutParams(-1, 0, 1));

        dots.removeAllViews();
        for (int i = 0; i < PAGES.length; i++) {
            View dot = new View(activity);
            dot.setBackground(ui.shape(i == index ? ACCENT : SURFACE_HIGHEST, 999));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(i == index ? 22 : 8), ui.dp(8));
            params.leftMargin = ui.dp(4);
            params.rightMargin = ui.dp(4);
            dots.addView(dot, params);
        }

        actions.removeAllViews();
        skip.setVisibility(last ? View.INVISIBLE : View.VISIBLE);
        if (last) {
            actions.addView(ui.button(activity.getString(R.string.walkthrough_start), R.drawable.ic_add,
                Kind.PRIMARY, view -> close(Ending.START)), Ui.matchWidth());
            actions.addView(ui.button(activity.getString(R.string.sample_button), R.drawable.ic_play,
                Kind.TONAL, view -> close(Ending.SAMPLE)), ui.spaced(10));
        } else {
            LinearLayout row = new LinearLayout(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            if (index > 0) {
                row.addView(ui.button(activity.getString(R.string.action_back), 0, Kind.TEXT,
                    view -> showPage(index - 1)), new LinearLayout.LayoutParams(-2, -2));
            }
            row.addView(new View(activity), new LinearLayout.LayoutParams(0, 0, 1));
            row.addView(ui.button(activity.getString(R.string.walkthrough_next), 0, Kind.PRIMARY,
                view -> showPage(index + 1)), new LinearLayout.LayoutParams(-2, -2));
            actions.addView(row, Ui.matchWidth());
        }
    }
}
