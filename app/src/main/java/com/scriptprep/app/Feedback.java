package com.scriptprep.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;

import java.util.Locale;

/**
 * Settings → Send feedback and Rate the app, and the review request after a few rehearsals. Feedback is an email to the support address (the
 * one the support page at {@link StudioVoices#WORKER}/support shows), with the app version and
 * phone model filled in, since those are the first questions about any problem.
 */
final class Feedback {
    /** The support address; the Worker's SUPPORT_EMAIL (worker/wrangler.toml) is the same. */
    static final String ADDRESS = "cayildiz01@gmail.com";

    private Feedback() {}

    static void send(Activity activity, String version) {
        String details = activity.getString(R.string.feedback_details, version,
            Build.VERSION.RELEASE, Build.MANUFACTURER + " " + Build.MODEL,
            Locale.getDefault().toLanguageTag());
        Intent email = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, new String[] {ADDRESS})
            .putExtra(Intent.EXTRA_SUBJECT, activity.getString(R.string.feedback_subject))
            .putExtra(Intent.EXTRA_TEXT, "\n\n" + details);
        try {
            activity.startActivity(email);
        } catch (ActivityNotFoundException noEmailApp) {
            // No email app: the support page in the browser has the address and other ways in.
            open(activity, Uri.parse(StudioVoices.WORKER + "/support"));
        }
    }

    /** Opens the app's Google Play page, in the Play Store app when there is one. */
    static void rate(Activity activity) {
        String id = activity.getPackageName();
        Intent store = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + id))
            .setPackage("com.android.vending");
        try {
            activity.startActivity(store);
        } catch (ActivityNotFoundException noPlayStore) {
            open(activity, Uri.parse("https://play.google.com/store/apps/details?id=" + id));
        }
    }

    /**
     * Asks for a review in Google Play's own sheet over the app. Play decides whether it appears
     * (it does not, for example, in builds not installed from Play, or once the actor has been
     * asked often) and does not say whether the actor rated, so nothing follows it.
     */
    static void askForReview(Activity activity) {
        ReviewManager manager = ReviewManagerFactory.create(activity);
        manager.requestReviewFlow().addOnCompleteListener(request -> {
            if (request.isSuccessful() && !activity.isFinishing() && !activity.isDestroyed()) {
                manager.launchReviewFlow(activity, request.getResult());
            }
        });
    }

    private static void open(Activity activity, Uri page) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, page));
        } catch (ActivityNotFoundException noBrowser) {
            Toast.makeText(activity, R.string.feedback_no_app, Toast.LENGTH_LONG).show();
        }
    }
}
