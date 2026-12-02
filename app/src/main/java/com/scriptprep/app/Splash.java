package com.scriptprep.app;

import static com.scriptprep.app.Ui.BACKGROUND;
import static com.scriptprep.app.Ui.TEXT;
import static com.scriptprep.app.Ui.TEXT_SECONDARY;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.scriptprep.app.Ui.Type;

/**
 * The screen shown while the app opens. It starts where the launch screen ends (the badge in the
 * middle of the app background, see Theme.ScriptPrep.Launch), brings in the name and tagline
 * under it, then fades into the app. The iOS app's SplashView does the same.
 */
final class Splash {
    /** splash_badge is drawn in the 288dp frame the Android 12 launch screen gives its icon. */
    private static final int BADGE_FRAME = 288;
    /** From the middle of the window to the name: half the 108dp badge and a gap. */
    private static final int WORDS_TOP = 54 + 24;
    private static final long WORDS_DELAY = 150;
    private static final long WORDS_DURATION = 400;
    /**
     * How long the whole splash stays once the name and tagline are fully in. It is counted from
     * then, not from the start, so the work of a cold start cannot use it up.
     */
    private static final long HOLD = 800;
    private static final long FADE_DURATION = 300;

    private Splash() {}

    /** Only a fresh start from the launcher shows it, not a screen restored after the app was closed. */
    static boolean wanted(Bundle state, Intent intent) {
        return state == null && intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
            && intent.hasCategory(Intent.CATEGORY_LAUNCHER);
    }

    /**
     * Lays the splash over the whole window. It sits on the window's decor view rather than in the
     * content, so the screens that render() puts in place underneath do not replace it.
     */
    static void show(Activity activity, Ui ui) {
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        FrameLayout splash = new FrameLayout(activity);
        splash.setBackgroundColor(BACKGROUND);
        // Taps wait for the app underneath; screen readers go straight to it.
        splash.setClickable(true);
        splash.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        ImageView badge = new ImageView(activity);
        badge.setImageResource(R.drawable.splash_badge);
        splash.addView(badge, new FrameLayout.LayoutParams(ui.dp(BADGE_FRAME), ui.dp(BADGE_FRAME), Gravity.CENTER));

        // Two equal halves: the name and tagline start at the top of the lower one, under the badge.
        LinearLayout halves = new LinearLayout(activity);
        halves.setOrientation(LinearLayout.VERTICAL);
        halves.addView(new View(activity), new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout words = new LinearLayout(activity);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setGravity(Gravity.CENTER_HORIZONTAL);
        words.setPadding(ui.dp(32), ui.dp(WORDS_TOP), ui.dp(32), 0);
        halves.addView(words, new LinearLayout.LayoutParams(-1, 0, 1));
        splash.addView(halves, new FrameLayout.LayoutParams(-1, -1));

        TextView name = ui.text(activity.getString(R.string.app_name), Type.DISPLAY, TEXT);
        name.setGravity(Gravity.CENTER);
        words.addView(name, Ui.matchWidth());
        TextView tagline = ui.serif(activity.getString(R.string.memo_tagline), 19, TEXT_SECONDARY);
        tagline.setTypeface(Typeface.SERIF, Typeface.ITALIC);
        tagline.setGravity(Gravity.CENTER);
        words.addView(tagline, ui.spaced(8));

        decor.addView(splash, new FrameLayout.LayoutParams(-1, -1));

        words.setAlpha(0f);
        words.setTranslationY(ui.dp(8));
        words.animate().alpha(1f).translationY(0f).setStartDelay(WORDS_DELAY).setDuration(WORDS_DURATION)
            .setInterpolator(new DecelerateInterpolator())
            .withEndAction(() -> splash.postDelayed(() -> splash.animate().alpha(0f).setDuration(FADE_DURATION)
                .withEndAction(() -> decor.removeView(splash)), HOLD));
    }
}
