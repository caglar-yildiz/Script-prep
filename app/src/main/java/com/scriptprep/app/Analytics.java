package com.scriptprep.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import com.google.firebase.FirebaseApp;
import com.google.firebase.analytics.FirebaseAnalytics;

/**
 * The few usage events that show whether new users get from installing to a first rehearsal, sent
 * to Firebase (Google Analytics for Firebase). Crashlytics needs no code: once Firebase starts it
 * reports crashes by itself.
 *
 * <p>Nothing is sent when the build has no {@code google-services.json}: Firebase then never
 * starts and every call here does nothing. No text, title, role or line ever goes into an event;
 * only what kind of step happened.
 *
 * <p>Firebase logs {@code first_open} by itself, so the first launch needs no event here.
 */
final class Analytics {
    /** The tour opened: on the first launch, or from Settings → App tour. */
    static final String TUTORIAL_BEGIN = "tutorial_begin";
    /** The tour ended on its last page with a choice (the sample scene or a first text). */
    static final String TUTORIAL_COMPLETE = "tutorial_complete";
    /** The tour was closed early with Skip or Back. */
    static final String TUTORIAL_SKIP = "tutorial_skip";
    /** The first text this install saved to its library. */
    static final String FIRST_TEXT_ADDED = "first_text_added";
    /** The first rehearsal this install started. */
    static final String FIRST_REHEARSAL_START = "first_rehearsal_start";
    /** Every rehearsal started, so repeat use shows too. */
    static final String REHEARSAL_START = "rehearsal_start";
    /** A rehearsal run to its last line. */
    static final String REHEARSAL_COMPLETE = "rehearsal_complete";

    static final String PARAM_SOURCE = "source";
    static final String PARAM_ENDING = "ending";
    static final String PARAM_PAGE = "page";
    static final String PARAM_CATEGORY = "category";
    static final String PARAM_MODE = "mode";

    /** Set once this install has been checked for texts made before analytics existed. */
    private static final String SETUP_PREFERENCE = "analytics_setup";
    private static final String FIRST_TEXT_PREFERENCE = "analytics_first_text";
    private static final String FIRST_REHEARSAL_PREFERENCE = "analytics_first_rehearsal";

    private Analytics() {}

    /**
     * Runs once per install, on the first launch of a version with analytics. Someone updating
     * from an older version who already has texts is not new, so the "first" events stay quiet
     * for them and only real first steps of new users are counted.
     */
    static void setUp(SharedPreferences preferences, ScriptLibrary library) {
        if (preferences.getBoolean(SETUP_PREFERENCE, false)) {
            return;
        }
        SharedPreferences.Editor editor = preferences.edit().putBoolean(SETUP_PREFERENCE, true);
        if (!library.list().isEmpty()) {
            editor.putBoolean(FIRST_TEXT_PREFERENCE, true).putBoolean(FIRST_REHEARSAL_PREFERENCE, true);
        }
        editor.apply();
    }

    static void log(Context context, String event) {
        log(context, event, null);
    }

    static void log(Context context, String event, Bundle params) {
        Context app = context.getApplicationContext();
        if (FirebaseApp.getApps(app).isEmpty()) {
            return;
        }
        try {
            FirebaseAnalytics.getInstance(app).logEvent(event, params);
        } catch (RuntimeException error) {
            // Measuring must never break the app.
        }
    }

    /** Logs {@link #FIRST_TEXT_ADDED} the first time this install saves a text, never again. */
    static void textSaved(Context context, SharedPreferences preferences, String source, String category) {
        if (preferences.getBoolean(FIRST_TEXT_PREFERENCE, false)) {
            return;
        }
        preferences.edit().putBoolean(FIRST_TEXT_PREFERENCE, true).apply();
        log(context, FIRST_TEXT_ADDED, params(PARAM_SOURCE, source, PARAM_CATEGORY, category));
    }

    /** Logs every rehearsal start, and {@link #FIRST_REHEARSAL_START} for the first one. */
    static void rehearsalStarted(Context context, SharedPreferences preferences, String mode, String category) {
        Bundle params = params(PARAM_MODE, mode, PARAM_CATEGORY, category);
        if (!preferences.getBoolean(FIRST_REHEARSAL_PREFERENCE, false)) {
            preferences.edit().putBoolean(FIRST_REHEARSAL_PREFERENCE, true).apply();
            log(context, FIRST_REHEARSAL_START, params);
        }
        log(context, REHEARSAL_START, params);
    }

    /** A bundle of string parameters, given as name, value, name, value. */
    static Bundle params(String... namesAndValues) {
        Bundle bundle = new Bundle();
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            if (namesAndValues[i + 1] != null) {
                bundle.putString(namesAndValues[i], namesAndValues[i + 1]);
            }
        }
        return bundle;
    }
}
