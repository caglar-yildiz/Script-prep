package com.scriptprep.app;

import static com.scriptprep.app.Ui.DANGER;
import static com.scriptprep.app.Ui.TEXT;
import static com.scriptprep.app.Ui.TEXT_SECONDARY;
import static com.scriptprep.app.Ui.TEXT_TERTIARY;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseUser;
import com.scriptprep.app.Ui.Kind;
import com.scriptprep.app.Ui.Type;

/**
 * The ensemble account actions shared by Settings and the ensemble screen: linking or signing in
 * with Google or with an email and password, verifying the email, changing the name, signing out
 * and deleting the account.
 */
final class EnsembleAccount {
    interface Listener {
        /** A request started; show progress. */
        void busy();

        /** The account changed, or the request ended; redraw. */
        void changed(Ensemble.Connection connection);
    }

    /** The autofill hint password managers use to offer a new strong password (androidx HintConstants). */
    // The values of View.AUTOFILL_HINT_EMAIL_ADDRESS and AUTOFILL_HINT_PASSWORD (API 26) and of
    // AndroidX's HintConstants.AUTOFILL_HINT_NEW_PASSWORD, written out for older Android versions.
    private static final String EMAIL_HINT = "emailAddress";
    private static final String PASSWORD_HINT = "password";
    private static final String NEW_PASSWORD_HINT = "newPassword";

    private EnsembleAccount() {}

    /** One line saying whether the identity lives on this device only or in a Google account. */
    static String status(Context context, Ensemble ensemble) {
        FirebaseUser user = ensemble.user();
        if (user == null) {
            return context.getString(R.string.ensemble_account_none);
        }
        if (ensemble.linked() && ensemble.usesPassword() && !ensemble.usesGoogle()) {
            String linked = context.getString(R.string.ensemble_account_email,
                user.getEmail() == null ? "" : user.getEmail());
            return ensemble.emailUnverified()
                ? linked + " " + context.getString(R.string.email_unverified_detail) : linked;
        }
        if (ensemble.linked()) {
            return context.getString(R.string.ensemble_account_linked,
                user.getEmail() == null ? "" : user.getEmail());
        }
        return context.getString(R.string.ensemble_account_device);
    }

    /**
     * Signs in with Google, or links Google to this device's identity. When the Google account
     * already has its own identity, asks before switching to it.
     */
    static void connectGoogle(Activity activity, Ensemble ensemble, Listener listener) {
        listener.busy();
        ensemble.connectGoogle(activity, new Ensemble.Callback<>() {
            @Override
            public void done(Ensemble.Connection value) {
                if (value == Ensemble.Connection.LINKED) {
                    Toast.makeText(activity, R.string.ensemble_linked, Toast.LENGTH_LONG).show();
                }
                listener.changed(value);
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                listener.changed(null);
                if (failure == Ensemble.Failure.COLLISION) {
                    confirmSwitch(activity, ensemble, listener);
                } else {
                    report(activity, failure);
                }
            }
        });
    }

    private static void confirmSwitch(Activity activity, Ensemble ensemble, Listener listener) {
        if (activity.isDestroyed()) {
            return;
        }
        new AlertDialog.Builder(activity)
            .setTitle(R.string.ensemble_switch_title)
            .setMessage(R.string.ensemble_switch_body)
            .setPositiveButton(R.string.ensemble_switch_action, (dialog, which) -> {
                listener.busy();
                ensemble.switchToPending(new Ensemble.Callback<>() {
                    @Override
                    public void done(Ensemble.Connection value) {
                        listener.changed(value);
                    }

                    @Override
                    public void failed(Ensemble.Failure failure) {
                        listener.changed(null);
                        report(activity, failure);
                    }
                });
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    static void askName(Activity activity, Ensemble ensemble, Listener listener) {
        Ui ui = new Ui(activity);
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setText(ensemble.name());
        field.setSelection(field.getText().length());
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS
            | InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(Ensemble.MAX_NAME_LENGTH)});
        field.setTextColor(TEXT);
        FrameLayout frame = new FrameLayout(activity);
        frame.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        frame.addView(field);
        new AlertDialog.Builder(activity)
            .setTitle(R.string.ensemble_rename)
            .setView(frame)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                String name = Ensemble.cleanName(field.getText().toString());
                if (name.isEmpty()) {
                    return;
                }
                ensemble.rename(name, new Ensemble.Callback<>() {
                    @Override
                    public void done(Void value) {
                        listener.changed(null);
                    }

                    @Override
                    public void failed(Ensemble.Failure failure) {
                        listener.changed(null);
                        report(activity, failure);
                    }
                });
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    // ------------------------------------------------------------ Email and password

    /**
     * Asks for an email and password to sign in with, or to make an account with. Without an
     * identity it opens on signing in; with a device-only identity, on making an account, which
     * links the email to it. Errors are shown in the form, which stays open until it succeeds.
     */
    static void connectEmail(Activity activity, Ensemble ensemble, Listener listener) {
        connectEmail(activity, ensemble, listener, ensemble.user() != null, "");
    }

    private static void connectEmail(Activity activity, Ensemble ensemble, Listener listener,
                                     boolean create, String typedEmail) {
        if (activity.isDestroyed()) {
            return;
        }
        Ui ui = new Ui(activity);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(ui.dp(24), ui.dp(4), ui.dp(24), 0);

        TextView intro = ui.text(activity.getString(create
            ? (ensemble.user() == null ? R.string.email_create_intro_new : R.string.email_create_intro_link)
            : R.string.email_sign_in_intro), Type.BODY, TEXT_SECONDARY);
        form.addView(intro, Ui.matchWidth());

        EditText email = field(activity, ui, R.string.email_address,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setText(typedEmail);
        autofill(email, EMAIL_HINT);
        form.addView(email, ui.spaced(16));

        EditText password = field(activity, ui, create ? R.string.email_new_password : R.string.email_password,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        autofill(password, create ? NEW_PASSWORD_HINT : PASSWORD_HINT);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE);
        form.addView(password, ui.spaced(10));
        if (create) {
            TextView rule = ui.text(activity.getString(R.string.email_password_rule,
                Ensemble.MIN_NEW_PASSWORD_LENGTH), Type.CAPTION, TEXT_TERTIARY);
            form.addView(rule, ui.spaced(6));
        }

        TextView error = ui.text("", Type.BODY, DANGER);
        error.setVisibility(View.GONE);
        // Read out as soon as it appears, so a screen reader user hears why nothing happened.
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        form.addView(error, ui.spaced(10));

        ProgressBar progress = new ProgressBar(activity);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32));
        progressParams.topMargin = ui.dp(10);
        progressParams.gravity = Gravity.CENTER_HORIZONTAL;
        form.addView(progress, progressParams);

        LinearLayout links = new LinearLayout(activity);
        links.setOrientation(LinearLayout.VERTICAL);
        links.setGravity(Gravity.START);
        form.addView(links, ui.spaced(6));

        AlertDialog dialog = new AlertDialog.Builder(activity)
            .setTitle(create ? R.string.email_create_title : R.string.email_sign_in_title)
            .setView(form)
            .setPositiveButton(create ? R.string.email_create_action : R.string.email_sign_in_action, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create();

        // Switching between signing in and making an account keeps what was typed.
        links.addView(ui.button(activity.getString(create ? R.string.email_have_account : R.string.email_no_account),
            0, Kind.TEXT, view -> {
                dialog.dismiss();
                connectEmail(activity, ensemble, listener, !create, email.getText().toString());
            }), new LinearLayout.LayoutParams(-2, -2));
        if (!create) {
            links.addView(ui.button(activity.getString(R.string.email_forgot), 0, Kind.TEXT,
                view -> sendReset(activity, ensemble, email, error)), new LinearLayout.LayoutParams(-2, -2));
        }

        Runnable submit = () -> {
            String address = email.getText().toString().trim();
            String secret = password.getText().toString();
            error.setVisibility(View.GONE);
            if (!Ensemble.validEmail(address)) {
                email.setError(activity.getString(R.string.email_invalid));
                email.requestFocus();
                return;
            }
            int minimum = create ? Ensemble.MIN_NEW_PASSWORD_LENGTH : Ensemble.MIN_PASSWORD_LENGTH;
            if (secret.length() < minimum) {
                password.setError(activity.getString(R.string.email_password_rule, minimum));
                password.requestFocus();
                return;
            }
            if (!create && ensemble.user() != null) {
                // Signing in leaves this device's identity, as switching to a Google account's does.
                dialog.dismiss();
                confirmEmailSwitch(activity, ensemble, listener, address, secret);
                return;
            }
            setBusy(dialog, progress, links, true);
            Ensemble.Callback<Ensemble.Connection> done = new Ensemble.Callback<>() {
                @Override
                public void done(Ensemble.Connection value) {
                    // The screen may have closed while Firebase answered; the identity is saved anyway.
                    if (activity.isDestroyed()) {
                        return;
                    }
                    dialog.dismiss();
                    announce(activity, value, address);
                    listener.changed(value);
                }

                @Override
                public void failed(Ensemble.Failure failure) {
                    if (activity.isDestroyed()) {
                        return;
                    }
                    setBusy(dialog, progress, links, false);
                    showError(error, failure);
                }
            };
            if (create) {
                ensemble.createWithEmail(address, secret, done);
            } else {
                ensemble.signInWithEmail(address, secret, done);
            }
        };
        password.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE) {
                submit.run();
                return true;
            }
            return false;
        });
        dialog.setOnShowListener(shown ->
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(view -> submit.run()));
        dialog.show();
    }

    private static EditText field(Activity activity, Ui ui, int hint, int inputType) {
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setInputType(inputType);
        // A password input type switches the font to monospace; keep the app's font.
        field.setTypeface(Typeface.DEFAULT);
        field.setHint(hint);
        field.setTextColor(TEXT);
        field.setHintTextColor(TEXT_TERTIARY);
        field.setTextSize(16);
        field.setBackground(ui.dialogFieldBackground());
        field.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        return field;
    }

    /** Lets a password manager fill the field (Android 8 and newer). */
    private static void autofill(EditText field, String hint) {
        if (Build.VERSION.SDK_INT >= 26) {
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
            field.setAutofillHints(hint);
        }
    }

    private static void setBusy(AlertDialog dialog, ProgressBar progress, View links, boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        links.setEnabled(!busy);
        links.setAlpha(busy ? 0.4f : 1f);
        Button positive = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (positive != null) {
            positive.setEnabled(!busy);
        }
        dialog.setCancelable(!busy);
    }

    private static void showError(TextView error, Ensemble.Failure failure) {
        int message = message(failure);
        if (message == 0) {
            error.setVisibility(View.GONE);
            return;
        }
        error.setText(message);
        error.setVisibility(View.VISIBLE);
    }

    private static void announce(Activity activity, Ensemble.Connection connection, String address) {
        if (connection == Ensemble.Connection.CREATED || connection == Ensemble.Connection.LINKED) {
            Toast.makeText(activity, activity.getString(R.string.email_verification_sent, address),
                Toast.LENGTH_LONG).show();
        }
    }

    private static void sendReset(Activity activity, Ensemble ensemble, EditText email, TextView error) {
        String address = email.getText().toString().trim();
        if (!Ensemble.validEmail(address)) {
            email.setError(activity.getString(R.string.email_invalid));
            email.requestFocus();
            return;
        }
        ensemble.sendPasswordReset(address, new Ensemble.Callback<>() {
            @Override
            public void done(Void value) {
                error.setVisibility(View.GONE);
                Toast.makeText(activity, activity.getString(R.string.email_reset_sent, address),
                    Toast.LENGTH_LONG).show();
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                showError(error, failure);
            }
        });
    }

    private static void confirmEmailSwitch(Activity activity, Ensemble ensemble, Listener listener,
                                           String address, String password) {
        if (activity.isDestroyed()) {
            return;
        }
        new AlertDialog.Builder(activity)
            .setTitle(R.string.email_switch_title)
            .setMessage(R.string.email_switch_body)
            .setPositiveButton(R.string.ensemble_switch_action, (d, which) -> {
                listener.busy();
                ensemble.signInWithEmail(address, password, new Ensemble.Callback<>() {
                    @Override
                    public void done(Ensemble.Connection value) {
                        listener.changed(value);
                    }

                    @Override
                    public void failed(Ensemble.Failure failure) {
                        listener.changed(null);
                        report(activity, failure);
                        if (failure == Ensemble.Failure.WRONG_PASSWORD) {
                            // Still on this device's identity: let them try the password again.
                            connectEmail(activity, ensemble, listener, false, address);
                        }
                    }
                });
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * For an email identity not verified yet: checks whether the link was opened, and sends a new
     * one when it was not.
     */
    static void verifyEmail(Activity activity, Ensemble ensemble, Listener listener) {
        ensemble.checkOrResendVerification(new Ensemble.Callback<>() {
            @Override
            public void done(Boolean verified) {
                FirebaseUser user = ensemble.user();
                String address = user == null || user.getEmail() == null ? "" : user.getEmail();
                Toast.makeText(activity, verified ? activity.getString(R.string.email_verified)
                    : activity.getString(R.string.email_verification_sent, address), Toast.LENGTH_LONG).show();
                listener.changed(null);
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                report(activity, failure);
            }
        });
    }

    /** Asks for the password of an email identity before deleting it. */
    private static void askPasswordThenDelete(Activity activity, Ensemble ensemble, Listener listener) {
        Ui ui = new Ui(activity);
        EditText password = field(activity, ui, R.string.email_password,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        autofill(password, PASSWORD_HINT);
        FrameLayout frame = new FrameLayout(activity);
        frame.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        frame.addView(password);
        new AlertDialog.Builder(activity)
            .setTitle(R.string.email_confirm_password)
            .setView(frame)
            .setPositiveButton(R.string.account_delete, (dialog, which) -> {
                String secret = password.getText().toString();
                if (secret.isEmpty()) {
                    return;
                }
                deleteNow(activity, ensemble, listener, secret);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Only a linked identity can sign out: a device-only one could not come back. */
    static void confirmSignOut(Activity activity, Ensemble ensemble, Listener listener) {
        new AlertDialog.Builder(activity)
            .setTitle(R.string.ensemble_sign_out)
            .setMessage(R.string.ensemble_sign_out_body)
            .setPositiveButton(R.string.ensemble_sign_out, (dialog, which) ->
                ensemble.signOut(activity, () -> listener.changed(null)))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Asks before deleting the identity with the groups it created and its recordings. */
    static void confirmDelete(Activity activity, Ensemble ensemble, Listener listener) {
        new AlertDialog.Builder(activity)
            .setTitle(R.string.account_delete_title)
            .setMessage(R.string.account_delete_body)
            .setPositiveButton(R.string.account_delete, (dialog, which) -> {
                // An email identity is confirmed with its password; a Google one with Google.
                if (ensemble.linked() && ensemble.usesPassword() && !ensemble.usesGoogle()) {
                    askPasswordThenDelete(activity, ensemble, listener);
                } else {
                    deleteNow(activity, ensemble, listener, null);
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private static void deleteNow(Activity activity, Ensemble ensemble, Listener listener, String password) {
        listener.busy();
        Toast.makeText(activity, R.string.account_deleting, Toast.LENGTH_SHORT).show();
        ensemble.deleteAccount(activity, password, new Ensemble.Callback<>() {
            @Override
            public void done(Void value) {
                Toast.makeText(activity, R.string.account_deleted, Toast.LENGTH_LONG).show();
                listener.changed(null);
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                listener.changed(null);
                report(activity, failure);
            }
        });
    }

    static void report(Context context, Ensemble.Failure failure) {
        int message = message(failure);
        if (message != 0) {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show();
        }
    }

    private static int message(Ensemble.Failure failure) {
        return switch (failure) {
            case CANCELLED -> 0;
            case SIGN_IN_AGAIN -> R.string.account_delete_sign_in_again;
            case NOT_CONFIGURED -> R.string.ensemble_error_config;
            case NO_ACCOUNT -> R.string.ensemble_error_no_account;
            case NETWORK -> R.string.ensemble_error_network;
            case NOT_FOUND -> R.string.ensemble_error_not_found;
            case DENIED -> R.string.ensemble_error_denied;
            case WRONG_PASSWORD -> R.string.email_error_wrong;
            case EMAIL_IN_USE -> R.string.email_error_in_use;
            case WEAK_PASSWORD -> R.string.email_error_weak;
            case TOO_MANY_ATTEMPTS -> R.string.email_error_too_many;
            case COLLISION, UNKNOWN -> R.string.ensemble_error_unknown;
        };
    }
}
