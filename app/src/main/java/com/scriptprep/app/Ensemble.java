package com.scriptprep.app;

import android.app.Activity;
import android.content.Context;
import android.os.CancellationSignal;

import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.auth.UserInfo;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Ensemble rehearsal: a text shared by a cast, each member taking roles.
 *
 * <pre>
 * users/{uid}/productions/{id}      the user's own index of productions they belong to
 * invites/{code}                    invite code → production id
 * productions/{id}                  title, text, category, language, ownerUid, inviteCode
 * productions/{id}/members/{uid}    name, roles, owner, code
 * productions/{id}/recordings/{id}  recorded lines (next step)
 * </pre>
 *
 * Access is enforced by firestore.rules: only members read a production, and a non-member
 * becomes one only with its invite code.
 */
final class Ensemble {
    /** Letters and digits that cannot be confused when read aloud or typed. */
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 6;
    /** Prefix of the local library copy of a production, so rehearsal works offline. */
    static final String LOCAL_PREFIX = "ensemble:";
    private static final SecureRandom RANDOM = new SecureRandom();

    interface Callback<T> {
        void done(T value);

        void failed(Failure failure);
    }

    enum Failure {
        CANCELLED, NOT_CONFIGURED, NO_ACCOUNT, COLLISION, NETWORK, NOT_FOUND, DENIED, SIGN_IN_AGAIN,
        /** Email sign-in: the email or password is wrong, or there is no account with that email. */
        WRONG_PASSWORD,
        /** Email sign-up: another identity already uses this email. */
        EMAIL_IN_USE,
        /** Email sign-up: Firebase refused the password as too weak. */
        WEAK_PASSWORD,
        /** Firebase blocked further attempts from this device for a while. */
        TOO_MANY_ATTEMPTS,
        UNKNOWN
    }

    static final class Production {
        final String id;
        final String title;
        final String text;
        final TextCategory category;
        final ScriptLanguage language;
        final String ownerUid;
        final String inviteCode;

        Production(DocumentSnapshot document) {
            id = document.getId();
            title = string(document, "title");
            text = string(document, "text");
            category = TextCategory.fromSavedValue(document.getString("category"));
            language = ScriptLanguage.fromCode(document.getString("language"));
            ownerUid = string(document, "ownerUid");
            inviteCode = string(document, "inviteCode");
        }
    }

    static final class Member {
        final String uid;
        final String name;
        final List<String> roles;
        final boolean owner;

        Member(DocumentSnapshot document) {
            uid = document.getId();
            name = string(document, "name");
            List<String> saved = new ArrayList<>();
            Object value = document.get("roles");
            if (value instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof String role) {
                        saved.add(role);
                    }
                }
            }
            roles = Collections.unmodifiableList(saved);
            owner = Boolean.TRUE.equals(document.getBoolean("owner"));
        }
    }

    /** A production in the user's own list, before its full text is loaded. */
    static final class Entry {
        final String id;
        final String title;

        Entry(String id, String title) {
            this.id = id;
            this.title = title;
        }
    }

    private final Context context;
    private final Executor mainExecutor;

    Ensemble(Context context) {
        this.context = context.getApplicationContext();
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        this.mainExecutor = main::post;
    }

    /** Whether this build carries a Firebase project (google-services.json). */
    static boolean available(Context context) {
        return !FirebaseApp.getApps(context.getApplicationContext()).isEmpty();
    }

    private FirebaseAuth auth() {
        return FirebaseAuth.getInstance();
    }

    private FirebaseFirestore store() {
        return FirebaseFirestore.getInstance();
    }

    FirebaseUser user() {
        return auth().getCurrentUser();
    }

    // ------------------------------------------------------------ Identity
    //
    // Everyone starts with an anonymous identity kept on the device, under the name they type.
    // Linking a Google account or an email and password keeps that identity, so the same groups,
    // roles and recordings open on a tablet or a new phone after signing in there.

    /** What connecting a Google account or an email did. */
    enum Connection {
        /** This device's identity is now linked to the Google account or the email. */
        LINKED,
        /** Signed in to the identity that Google account or email already had. */
        SIGNED_IN,
        /** A new identity was made for the email, and a verification link was sent to it. */
        CREATED
    }

    /** Firebase's minimum; the sign-up form asks for more (see {@link #MIN_NEW_PASSWORD_LENGTH}). */
    static final int MIN_PASSWORD_LENGTH = 6;
    static final int MIN_NEW_PASSWORD_LENGTH = 8;

    private static final String NAME_PREFERENCE = "ensemble_name";
    static final int MAX_NAME_LENGTH = 40;
    /** A Google credential already linked to another identity, kept until the user decides. */
    private AuthCredential pendingCredential;

    /** Whether the identity survives on other devices through a Google account or an email. */
    boolean linked() {
        FirebaseUser user = user();
        return user != null && !user.isAnonymous();
    }

    /** Whether the identity signs in with an email and password (rather than only with Google). */
    boolean usesPassword() {
        return hasProvider(EmailAuthProvider.PROVIDER_ID);
    }

    /** Whether Google can confirm this identity, for example before deleting it. */
    boolean usesGoogle() {
        return hasProvider(GoogleAuthProvider.PROVIDER_ID);
    }

    private boolean hasProvider(String provider) {
        FirebaseUser user = user();
        if (user == null) {
            return false;
        }
        for (UserInfo info : user.getProviderData()) {
            if (provider.equals(info.getProviderId())) {
                return true;
            }
        }
        return false;
    }

    /** An email identity whose owner has not opened the verification link yet. */
    boolean emailUnverified() {
        FirebaseUser user = user();
        return user != null && usesPassword() && !user.isEmailVerified();
    }

    String name() {
        String saved = context.getSharedPreferences("script_prep", Context.MODE_PRIVATE)
            .getString(NAME_PREFERENCE, "");
        if (!saved.isEmpty()) {
            return saved;
        }
        FirebaseUser user = user();
        String name = user == null ? null : user.getDisplayName();
        return name == null ? "" : name.trim();
    }

    /** Keeps a name typed before there is an identity, for the email account about to be made. */
    void rememberName(String name) {
        saveName(name);
    }

    private void saveName(String name) {
        context.getSharedPreferences("script_prep", Context.MODE_PRIVATE).edit()
            .putString(NAME_PREFERENCE, name).apply();
    }

    /** Starts with an anonymous identity on this device. */
    void start(String name, Callback<FirebaseUser> callback) {
        String clean = cleanName(name);
        saveName(clean);
        auth().signInAnonymously()
            .addOnSuccessListener(mainExecutor, result -> {
                // The profile name follows the identity to other devices once it is linked.
                result.getUser().updateProfile(new UserProfileChangeRequest.Builder()
                    .setDisplayName(clean).build());
                callback.done(result.getUser());
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    /** Changes the user's name here and in every group they belong to. */
    void rename(String name, Callback<Void> callback) {
        FirebaseUser user = user();
        if (user == null) {
            callback.failed(Failure.DENIED);
            return;
        }
        String clean = cleanName(name);
        saveName(clean);
        user.updateProfile(new UserProfileChangeRequest.Builder().setDisplayName(clean).build());
        list(new Callback<>() {
            @Override
            public void done(List<Entry> entries) {
                WriteBatch batch = store().batch();
                for (Entry entry : entries) {
                    batch.update(store().collection("productions").document(entry.id)
                        .collection("members").document(user.getUid()), "name", clean);
                }
                batch.commit()
                    .addOnSuccessListener(mainExecutor, ignored -> callback.done(null))
                    .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
            }

            @Override
            public void failed(Failure failure) {
                callback.failed(failure);
            }
        });
    }

    static String cleanName(String name) {
        String clean = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        return clean.length() > MAX_NAME_LENGTH ? clean.substring(0, MAX_NAME_LENGTH).trim() : clean;
    }

    /**
     * The OAuth web client the Firebase project created for Google sign-in, if any. Looked up by
     * name because google-services.json only carries it once Google sign-in is turned on.
     */
    @android.annotation.SuppressLint("DiscouragedApi")
    private String webClientId() {
        int id = context.getResources().getIdentifier("default_web_client_id", "string", context.getPackageName());
        return id == 0 ? null : context.getString(id);
    }

    /**
     * Links a Google account to this device's identity, or signs in with it when nobody is
     * signed in yet. Fails with {@link Failure#COLLISION} when that Google account already has
     * its own identity; {@link #switchToPending} then moves to it.
     */
    void connectGoogle(Activity activity, Callback<Connection> callback) {
        askGoogle(activity, new Callback<>() {
            @Override
            public void done(AuthCredential credential) {
                useGoogle(credential, callback);
            }

            @Override
            public void failed(Failure failure) {
                callback.failed(failure);
            }
        });
    }

    /** Lets the user pick a Google account and returns its Firebase credential. */
    private void askGoogle(Activity activity, Callback<AuthCredential> callback) {
        String clientId = webClientId();
        if (clientId == null || clientId.isEmpty()) {
            callback.failed(Failure.NOT_CONFIGURED);
            return;
        }
        GetCredentialRequest request = new GetCredentialRequest.Builder()
            .addCredentialOption(new GetSignInWithGoogleOption.Builder(clientId).build())
            .build();
        CredentialManager.create(activity).getCredentialAsync(activity, request, new CancellationSignal(),
            mainExecutor, new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                @Override
                public void onResult(GetCredentialResponse response) {
                    Credential credential = response.getCredential();
                    if (!(credential instanceof CustomCredential custom)
                        || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(custom.getType())) {
                        callback.failed(Failure.UNKNOWN);
                        return;
                    }
                    String token = GoogleIdTokenCredential.createFrom(custom.getData()).getIdToken();
                    callback.done(GoogleAuthProvider.getCredential(token, null));
                }

                @Override
                public void onError(GetCredentialException error) {
                    if (error instanceof GetCredentialCancellationException) {
                        callback.failed(Failure.CANCELLED);
                    } else if (error instanceof NoCredentialException) {
                        callback.failed(Failure.NO_ACCOUNT);
                    } else {
                        callback.failed(Failure.UNKNOWN);
                    }
                }
            });
    }

    private void useGoogle(AuthCredential credential, Callback<Connection> callback) {
        FirebaseUser user = user();
        if (user == null) {
            signInWith(credential, callback);
            return;
        }
        user.linkWithCredential(credential)
            .addOnSuccessListener(mainExecutor, result -> callback.done(Connection.LINKED))
            .addOnFailureListener(mainExecutor, error -> {
                if (error instanceof FirebaseAuthUserCollisionException) {
                    pendingCredential = credential;
                    callback.failed(Failure.COLLISION);
                } else {
                    callback.failed(failure(error));
                }
            });
    }

    /** Leaves this device's identity for the one the Google account already has. */
    void switchToPending(Callback<Connection> callback) {
        AuthCredential credential = pendingCredential;
        pendingCredential = null;
        if (credential == null) {
            callback.failed(Failure.UNKNOWN);
            return;
        }
        signInWith(credential, callback);
    }

    private void signInWith(AuthCredential credential, Callback<Connection> callback) {
        auth().signInWithCredential(credential)
            .addOnSuccessListener(mainExecutor, result -> {
                // Use the name this identity had, not the one typed on this device.
                String name = result.getUser().getDisplayName();
                saveName(name == null ? "" : cleanName(name));
                callback.done(Connection.SIGNED_IN);
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    // ------------------------------------------------------------ Email and password

    static boolean validEmail(String email) {
        return email != null && android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches();
    }

    /**
     * Makes an email and password identity. With an identity on this device, the email is linked
     * to it (like linking Google), so its groups stay; otherwise a new identity is made under the
     * name typed on the ensemble screen, if any. Either way a verification link goes to the email.
     */
    void createWithEmail(String email, String password, Callback<Connection> callback) {
        String address = email.trim();
        FirebaseUser user = user();
        auth().useAppLanguage();
        if (user != null) {
            user.linkWithCredential(EmailAuthProvider.getCredential(address, password))
                .addOnSuccessListener(mainExecutor, result -> {
                    result.getUser().sendEmailVerification();
                    callback.done(Connection.LINKED);
                })
                .addOnFailureListener(mainExecutor, error -> callback.failed(emailFailure(error)));
            return;
        }
        auth().createUserWithEmailAndPassword(address, password)
            .addOnSuccessListener(mainExecutor, result -> {
                FirebaseUser created = result.getUser();
                String name = name();
                if (!name.isEmpty()) {
                    created.updateProfile(new UserProfileChangeRequest.Builder().setDisplayName(name).build());
                }
                created.sendEmailVerification();
                callback.done(Connection.CREATED);
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(emailFailure(error)));
    }

    /**
     * Signs in to the identity an email already has. An identity on this device is left for it,
     * as when switching to a Google account's identity: the caller asks first.
     */
    void signInWithEmail(String email, String password, Callback<Connection> callback) {
        auth().signInWithEmailAndPassword(email.trim(), password)
            .addOnSuccessListener(mainExecutor, result -> {
                String name = result.getUser().getDisplayName();
                saveName(name == null ? "" : cleanName(name));
                callback.done(Connection.SIGNED_IN);
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(emailFailure(error)));
    }

    /**
     * Sends a link to choose a new password. Firebase does not say whether the email has an
     * account, so neither does the app.
     */
    void sendPasswordReset(String email, Callback<Void> callback) {
        auth().useAppLanguage();
        auth().sendPasswordResetEmail(email.trim())
            .addOnSuccessListener(mainExecutor, ignored -> callback.done(null))
            .addOnFailureListener(mainExecutor, error -> {
                Failure failure = emailFailure(error);
                // An unknown address is not reported, so nobody can test which emails have accounts.
                if (failure == Failure.WRONG_PASSWORD) {
                    callback.done(null);
                } else {
                    callback.failed(failure);
                }
            });
    }

    /**
     * Checks whether the verification link was opened since the identity was loaded, and sends a
     * new link when it was not. Done with true when the email is verified now.
     */
    void checkOrResendVerification(Callback<Boolean> callback) {
        FirebaseUser user = user();
        if (user == null) {
            callback.failed(Failure.DENIED);
            return;
        }
        user.reload()
            .addOnSuccessListener(mainExecutor, ignored -> {
                FirebaseUser fresh = user();
                if (fresh == null) {
                    callback.failed(Failure.DENIED);
                } else if (fresh.isEmailVerified()) {
                    callback.done(true);
                } else {
                    auth().useAppLanguage();
                    fresh.sendEmailVerification()
                        .addOnSuccessListener(mainExecutor, sent -> callback.done(false))
                        .addOnFailureListener(mainExecutor, error -> callback.failed(emailFailure(error)));
                }
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(emailFailure(error)));
    }

    private static Failure emailFailure(Exception error) {
        if (error instanceof FirebaseAuthWeakPasswordException) {
            return Failure.WEAK_PASSWORD;
        }
        if (error instanceof FirebaseAuthUserCollisionException) {
            return Failure.EMAIL_IN_USE;
        }
        if (error instanceof FirebaseAuthInvalidCredentialsException
            || error instanceof FirebaseAuthInvalidUserException) {
            return Failure.WRONG_PASSWORD;
        }
        if (error instanceof FirebaseTooManyRequestsException) {
            return Failure.TOO_MANY_ATTEMPTS;
        }
        return failure(error);
    }

    /** Signs out of a linked identity; it comes back by signing in with Google or the email again. */
    void signOut(Activity activity, Runnable done) {
        auth().signOut();
        saveName("");
        CredentialManager.create(activity).clearCredentialStateAsync(new ClearCredentialStateRequest(),
            new CancellationSignal(), mainExecutor, new CredentialManagerCallback<Void, ClearCredentialException>() {
                @Override
                public void onResult(Void result) {
                    done.run();
                }

                @Override
                public void onError(ClearCredentialException error) {
                    done.run();
                }
            });
    }

    /**
     * Deletes the user's identity and what it left in groups: the groups they created (with
     * everyone's recordings in them), their membership and recordings in groups they joined, and
     * the account itself. A Google-linked identity is confirmed with Google first, which also gives
     * Firebase the fresh sign-in it wants before deleting; an email identity is confirmed with its
     * password (see {@link #deleteAccount(Activity, String, Callback)}).
     */
    void deleteAccount(Activity activity, Callback<Void> callback) {
        deleteAccount(activity, null, callback);
    }

    /**
     * Like {@link #deleteAccount(Activity, Callback)}, confirming an email identity with its
     * password instead of with Google.
     */
    void deleteAccount(Activity activity, String password, Callback<Void> callback) {
        FirebaseUser user = user();
        if (user == null) {
            callback.done(null);
            return;
        }
        if (!linked()) {
            removeAccount(activity, user, callback);
            return;
        }
        if (password != null && user.getEmail() != null) {
            user.reauthenticate(EmailAuthProvider.getCredential(user.getEmail(), password))
                .addOnSuccessListener(mainExecutor, ignored -> removeAccount(activity, user, callback))
                .addOnFailureListener(mainExecutor, error -> callback.failed(emailFailure(error)));
            return;
        }
        askGoogle(activity, new Callback<>() {
            @Override
            public void done(AuthCredential credential) {
                user.reauthenticate(credential)
                    .addOnSuccessListener(mainExecutor, ignored -> removeAccount(activity, user, callback))
                    .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
            }

            @Override
            public void failed(Failure failure) {
                callback.failed(failure);
            }
        });
    }

    private void removeAccount(Activity activity, FirebaseUser user, Callback<Void> callback) {
        list(new Callback<>() {
            @Override
            public void done(List<Entry> entries) {
                removeAll(user.getUid(), entries, 0, () -> user.delete()
                    .addOnSuccessListener(mainExecutor, ignored -> signOut(activity, () -> callback.done(null)))
                    .addOnFailureListener(mainExecutor, error -> {
                        if (!(error instanceof FirebaseAuthRecentLoginRequiredException)) {
                            callback.failed(failure(error));
                        } else if (user.isAnonymous()) {
                            // A device-only identity has no way to sign in again. Its groups and
                            // recordings are gone; drop its name so nothing personal is left, and leave it.
                            user.updateProfile(new UserProfileChangeRequest.Builder().setDisplayName(null).build())
                                .addOnCompleteListener(mainExecutor, done -> signOut(activity, () -> callback.done(null)));
                        } else {
                            callback.failed(Failure.SIGN_IN_AGAIN);
                        }
                    }), callback);
            }

            @Override
            public void failed(Failure failure) {
                callback.failed(failure);
            }
        });
    }

    /** Deletes the groups the user owns and leaves the others, one at a time. */
    private void removeAll(String uid, List<Entry> entries, int index, Runnable then, Callback<Void> callback) {
        if (index >= entries.size()) {
            then.run();
            return;
        }
        String productionId = entries.get(index).id;
        Callback<Void> next = new Callback<>() {
            @Override
            public void done(Void value) {
                removeAll(uid, entries, index + 1, then, callback);
            }

            @Override
            public void failed(Failure failure) {
                if (failure == Failure.NOT_FOUND) {
                    done(null);
                } else {
                    callback.failed(failure);
                }
            }
        };
        load(productionId, new Callback<>() {
            @Override
            public void done(Production production) {
                if (production.ownerUid.equals(uid)) {
                    delete(production, next);
                } else {
                    leave(productionId, next);
                }
            }

            @Override
            public void failed(Failure failure) {
                // Already gone or no longer a member: load has dropped it from the user's own list.
                if (failure == Failure.NOT_FOUND || failure == Failure.DENIED) {
                    next.done(null);
                } else {
                    callback.failed(failure);
                }
            }
        });
    }

    private String displayName() {
        return name();
    }

    // ------------------------------------------------------------ Productions

    /** The productions the user created or joined, newest first. */
    void list(Callback<List<Entry>> callback) {
        FirebaseUser user = user();
        if (user == null) {
            callback.done(Collections.emptyList());
            return;
        }
        store().collection("users").document(user.getUid()).collection("productions")
            .orderBy("joinedAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener(mainExecutor, snapshot -> {
                List<Entry> entries = new ArrayList<>();
                for (QueryDocumentSnapshot document : snapshot) {
                    entries.add(new Entry(document.getId(), string(document, "title")));
                }
                callback.done(entries);
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    /** Shares a text: the owner becomes the first member and gets an invite code. */
    void create(String title, String text, TextCategory category, ScriptLanguage language,
                Callback<String> callback) {
        create(title, text, category, language, callback, 3);
    }

    private void create(String title, String text, TextCategory category, ScriptLanguage language,
                        Callback<String> callback, int attempts) {
        FirebaseUser user = user();
        if (user == null) {
            callback.failed(Failure.DENIED);
            return;
        }
        String uid = user.getUid();
        DocumentReference production = store().collection("productions").document();
        String code = newCode();
        Timestamp now = Timestamp.now();

        Map<String, Object> data = new HashMap<>();
        data.put("title", title);
        data.put("text", text);
        data.put("category", category.name());
        data.put("language", language.code);
        data.put("ownerUid", uid);
        data.put("inviteCode", code);
        data.put("createdAt", now);
        data.put("updatedAt", now);

        Map<String, Object> invite = new HashMap<>();
        invite.put("productionId", production.getId());
        invite.put("ownerUid", uid);

        WriteBatch batch = store().batch();
        batch.set(production, data);
        batch.set(store().collection("invites").document(code), invite);
        batch.set(production.collection("members").document(uid), member(code, true));
        batch.set(index(uid, production.getId()), indexEntry(title));
        batch.commit()
            .addOnSuccessListener(mainExecutor, ignored -> callback.done(production.getId()))
            .addOnFailureListener(mainExecutor, error -> {
                // An invite code already in use is refused by the rules; try another one.
                if (attempts > 1 && failure(error) == Failure.DENIED) {
                    create(title, text, category, language, callback, attempts - 1);
                } else {
                    callback.failed(failure(error));
                }
            });
    }

    /** Joins the production an invite code points to and returns its id. */
    void join(String rawCode, Callback<String> callback) {
        FirebaseUser user = user();
        String code = normalizeCode(rawCode);
        if (user == null) {
            callback.failed(Failure.DENIED);
            return;
        }
        if (code.length() != CODE_LENGTH) {
            callback.failed(Failure.NOT_FOUND);
            return;
        }
        String uid = user.getUid();
        store().collection("invites").document(code).get()
            .addOnSuccessListener(mainExecutor, invite -> {
                String productionId = invite.getString("productionId");
                if (!invite.exists() || productionId == null) {
                    callback.failed(Failure.NOT_FOUND);
                    return;
                }
                DocumentReference production = store().collection("productions").document(productionId);
                DocumentReference self = production.collection("members").document(uid);
                self.get().addOnCompleteListener(mainExecutor, existing -> {
                    if (existing.isSuccessful() && existing.getResult().exists()) {
                        // Already a member: only make sure the production is in the user's list.
                        production.get().addOnSuccessListener(mainExecutor, document ->
                            index(uid, productionId).set(indexEntry(string(document, "title")))
                                .addOnCompleteListener(mainExecutor, ignored -> callback.done(productionId)))
                            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
                        return;
                    }
                    self.set(member(code, false))
                        .addOnSuccessListener(mainExecutor, ignored -> production.get()
                            .addOnSuccessListener(mainExecutor, document ->
                                index(uid, productionId).set(indexEntry(string(document, "title")))
                                    .addOnSuccessListener(mainExecutor, done -> callback.done(productionId))
                                    .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error))))
                            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error))))
                        .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
                });
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    /** The group an invite code opens, without joining it. */
    void lookUp(String rawCode, Callback<String> callback) {
        String code = normalizeCode(rawCode);
        if (user() == null || code.length() != CODE_LENGTH) {
            callback.failed(Failure.NOT_FOUND);
            return;
        }
        store().collection("invites").document(code).get()
            .addOnSuccessListener(mainExecutor, invite -> {
                String productionId = invite.getString("productionId");
                if (!invite.exists() || productionId == null) {
                    callback.failed(Failure.NOT_FOUND);
                } else {
                    callback.done(productionId);
                }
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    void load(String productionId, Callback<Production> callback) {
        store().collection("productions").document(productionId).get()
            .addOnSuccessListener(mainExecutor, document -> {
                if (document.exists()) {
                    Production production = new Production(document);
                    // Keep the name in the user's own list current after the owner renames it.
                    FirebaseUser user = user();
                    if (user != null) {
                        index(user.getUid(), productionId).update("title", production.title);
                    }
                    callback.done(production);
                } else {
                    forget(productionId);
                    callback.failed(Failure.NOT_FOUND);
                }
            })
            .addOnFailureListener(mainExecutor, error -> {
                Failure failure = failure(error);
                if (failure == Failure.DENIED) {
                    // Removed from the cast, or the production was deleted.
                    forget(productionId);
                }
                callback.failed(failure);
            });
    }

    /** Renames a group; only its owner may. */
    void rename(String productionId, String title, Callback<Void> callback) {
        Map<String, Object> update = new HashMap<>();
        update.put("title", title);
        update.put("updatedAt", Timestamp.now());
        store().collection("productions").document(productionId).update(update)
            .addOnSuccessListener(mainExecutor, ignored -> callback.done(null))
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    void members(String productionId, Callback<List<Member>> callback) {
        store().collection("productions").document(productionId).collection("members")
            .orderBy("joinedAt")
            .get()
            .addOnSuccessListener(mainExecutor, snapshot -> {
                List<Member> members = new ArrayList<>();
                for (QueryDocumentSnapshot document : snapshot) {
                    members.add(new Member(document));
                }
                callback.done(members);
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    void setRoles(String productionId, List<String> roles, Callback<Void> callback) {
        FirebaseUser user = user();
        if (user == null) {
            callback.failed(Failure.DENIED);
            return;
        }
        Map<String, Object> update = new HashMap<>();
        update.put("roles", new ArrayList<>(roles));
        update.put("name", displayName());
        store().collection("productions").document(productionId).collection("members")
            .document(user.getUid()).update(update)
            .addOnSuccessListener(mainExecutor, ignored -> callback.done(null))
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    /** Leaves a production the user joined; their recordings go with them. */
    void leave(String productionId, Callback<Void> callback) {
        FirebaseUser user = user();
        if (user == null) {
            callback.failed(Failure.DENIED);
            return;
        }
        String uid = user.getUid();
        DocumentReference production = store().collection("productions").document(productionId);
        production.collection("recordings").whereEqualTo("uid", uid).get()
            .addOnSuccessListener(mainExecutor, recordings -> {
                WriteBatch batch = store().batch();
                for (QueryDocumentSnapshot recording : recordings) {
                    batch.delete(recording.getReference());
                }
                batch.delete(production.collection("members").document(uid));
                batch.delete(index(uid, productionId));
                batch.commit()
                    .addOnSuccessListener(mainExecutor, ignored -> callback.done(null))
                    .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
            })
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    /** Deletes a production the user owns, with its members, recordings and invite code. */
    void delete(Production production, Callback<Void> callback) {
        FirebaseUser user = user();
        if (user == null) {
            callback.failed(Failure.DENIED);
            return;
        }
        DocumentReference reference = store().collection("productions").document(production.id);
        reference.collection("recordings").get()
            .addOnSuccessListener(mainExecutor, recordings -> reference.collection("members").get()
                .addOnSuccessListener(mainExecutor, members -> {
                    // Recordings are deleted in their own batches first: a batch holds at most 500 writes.
                    List<DocumentReference> pending = new ArrayList<>();
                    for (QueryDocumentSnapshot recording : recordings) {
                        pending.add(recording.getReference());
                    }
                    deleteAll(pending, () -> {
                        WriteBatch batch = store().batch();
                        for (QueryDocumentSnapshot member : members) {
                            if (!member.getId().equals(user.getUid())) {
                                batch.delete(member.getReference());
                            }
                        }
                        batch.delete(store().collection("invites").document(production.inviteCode));
                        batch.delete(reference.collection("members").document(user.getUid()));
                        batch.delete(reference);
                        batch.delete(index(user.getUid(), production.id));
                        batch.commit()
                            .addOnSuccessListener(mainExecutor, ignored -> callback.done(null))
                            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
                    }, callback);
                })
                .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error))))
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    private void deleteAll(List<DocumentReference> documents, Runnable then, Callback<Void> callback) {
        if (documents.isEmpty()) {
            then.run();
            return;
        }
        int end = Math.min(400, documents.size());
        WriteBatch batch = store().batch();
        for (DocumentReference document : documents.subList(0, end)) {
            batch.delete(document);
        }
        List<DocumentReference> rest = new ArrayList<>(documents.subList(end, documents.size()));
        batch.commit()
            .addOnSuccessListener(mainExecutor, ignored -> deleteAll(rest, then, callback))
            .addOnFailureListener(mainExecutor, error -> callback.failed(failure(error)));
    }

    /** Drops a production the user can no longer open from their own list. */
    private void forget(String productionId) {
        FirebaseUser user = user();
        if (user != null) {
            index(user.getUid(), productionId).delete();
        }
    }

    // ------------------------------------------------------------ Helpers

    private DocumentReference index(String uid, String productionId) {
        return store().collection("users").document(uid).collection("productions").document(productionId);
    }

    private static Map<String, Object> indexEntry(String title) {
        Map<String, Object> entry = new HashMap<>();
        entry.put("title", title);
        entry.put("joinedAt", Timestamp.now());
        return entry;
    }

    private Map<String, Object> member(String code, boolean owner) {
        Map<String, Object> member = new HashMap<>();
        member.put("name", displayName());
        member.put("roles", new ArrayList<String>());
        member.put("owner", owner);
        member.put("code", code);
        member.put("joinedAt", Timestamp.now());
        return member;
    }

    static String newCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    /** Upper-cases a typed code and drops spaces, dashes and other separators. */
    static String normalizeCode(String raw) {
        StringBuilder code = new StringBuilder();
        for (char c : raw.toUpperCase(java.util.Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                code.append(c);
            }
        }
        return code.toString();
    }

    private static String string(DocumentSnapshot document, String field) {
        String value = document.getString(field);
        return value == null ? "" : value;
    }

    private static Failure failure(Exception error) {
        if (error instanceof FirebaseFirestoreException firestore) {
            return switch (firestore.getCode()) {
                case PERMISSION_DENIED, UNAUTHENTICATED -> Failure.DENIED;
                case NOT_FOUND -> Failure.NOT_FOUND;
                case UNAVAILABLE, DEADLINE_EXCEEDED -> Failure.NETWORK;
                default -> Failure.UNKNOWN;
            };
        }
        if (error instanceof com.google.firebase.FirebaseNetworkException) {
            return Failure.NETWORK;
        }
        return Failure.UNKNOWN;
    }
}
