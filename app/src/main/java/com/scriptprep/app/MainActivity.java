package com.scriptprep.app;

import static com.scriptprep.app.Ui.ACCENT;
import static com.scriptprep.app.Ui.ACCENT_CONTAINER;
import static com.scriptprep.app.Ui.BACKGROUND;
import static com.scriptprep.app.Ui.ON_ACCENT_CONTAINER;
import static com.scriptprep.app.Ui.OUTLINE_SOFT;
import static com.scriptprep.app.Ui.SURFACE;
import static com.scriptprep.app.Ui.SURFACE_HIGH;
import static com.scriptprep.app.Ui.SURFACE_HIGHEST;
import static com.scriptprep.app.Ui.TEAL;
import static com.scriptprep.app.Ui.TEAL_CONTAINER;
import static com.scriptprep.app.Ui.TEXT;
import static com.scriptprep.app.Ui.TEXT_SECONDARY;
import static com.scriptprep.app.Ui.TEXT_TERTIARY;
import static com.scriptprep.app.Ui.VIOLET;
import static com.scriptprep.app.Ui.VIOLET_CONTAINER;
import static com.scriptprep.app.Ui.VIOLET_TEXT;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.scriptprep.app.RehearsalOptions.Mode;
import com.scriptprep.app.RehearsalOptions.Visibility;
import com.scriptprep.app.Ui.Kind;
import com.scriptprep.app.Ui.Type;

import java.io.IOException;
import java.text.NumberFormat;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int MAX_SCRIPT_LENGTH = 150_000;
    /** Longer PDFs ask which pages to import. */
    private static final int PAGE_CHOICE_FROM = 30;
    private static final int MAX_TITLE_LENGTH = 80;
    private static final int IMPORT_TEXT = 1;
    private static final int IMPORT_PDF = 2;
    private static final int EXPORT_BACKUP = 3;
    private static final int IMPORT_BACKUP = 4;
    private static final int ENSEMBLE = 5;
    private static final int IMPORT_PHOTOS = 6;
    private static final int TAKE_PHOTO = 7;
    private static final int REQUEST_CAMERA = 12;
    private static final String SPEED_PREFERENCE = "reading_speed";
    private static final float[] SPEEDS = {0.75f, 1f, 1.25f, 1.5f};
    private static final int SNACKBAR_DURATION = 6000;
    private static final String VOICE_PREFERENCE = "tts_voice";
    private static final String HANDS_FREE_PREFERENCE = "hands_free";
    private static final String TURN_CUE_PREFERENCE = "turn_cue";
    private static final String AI_VOICE_PREFERENCE = "ai_voice";
    private static final int TURN_CUE_MILLIS = 180;
    private static final int REQUEST_MICROPHONE = 11;
    private static final double LINE_SAID = 0.6;
    private static final double LINE_CLEAN = 0.8;
    private static final int LISTEN_RETRIES = 6;
    /** Most of a line was heard but not its end: a silence this long after that still moves on. */
    private static final int UNSURE_END_MILLIS = 3000;
    private enum Screen { HOME, SOURCE, NEW_TEXT, EDITOR, SECTIONS, SETUP, READER, REHEARSAL, VOICES, SETTINGS, VOICE_SETTINGS, ACCOUNT, PREMIUM, LINES, NOTES,
        READY, READY_PLAY, READY_ROLE, READY_MONOLOGUE, MEMORIZE }
    private enum SpeechState { LOADING, READY, UNAVAILABLE }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService imports = Executors.newSingleThreadExecutor();
    /** Every installed device voice, in all languages. */
    private final List<Voice> installedVoices = new ArrayList<>();
    private final Set<Integer> revealedLines = new TreeSet<>();
    private final Set<Integer> retriedLines = new TreeSet<>();
    private final Set<Integer> missedLines = new TreeSet<>();
    private ArrayList<Integer> reviewBase;
    private HandsFree handsFree;
    private ToneGenerator turnCue;
    private NeuralVoice neural;
    private StudioVoices studio;
    /** Studio voice preparation of the open scene: lines ready and partner lines in all; -1 until counted. */
    /** Which voice reads the lines: one choice for device, on-device AI and studio voices. */
    private static final String VOICE_ENGINE_PREFERENCE = "voice_engine";

    private enum Engine { DEVICE, AI, STUDIO }

    private static final String NOTIFICATIONS_ASKED = "notifications_asked";
    /** Per shared text: false when the actor would rather hear the app's voices than the cast. */
    private static final String TEAM_RECORDINGS_PREFIX = "team_recordings_";
    /** Rehearsals run to the last line since the app last asked for a store review. */
    private static final String REVIEW_COMPLETED_PREFERENCE = "review_completed";
    /** When the app last asked for a store review, or the actor opened the store page to rate. */
    private static final String REVIEW_ASKED_PREFERENCE = "review_asked_at";
    /** Lets the finished screen show before Google Play's review sheet comes up over it. */
    private static final int REVIEW_DELAY_MILLIS = 1500;
    private static final int NOTIFICATIONS_REQUEST = 4713;
    private Billing billing;
    private boolean listening;
    private boolean listeningPaused;
    private final HeardText heardText = new HeardText();
    /** Moves on once the end of the line was heard and nothing followed. */
    private Runnable lineEnd;
    private double bestCoverage;
    private int listenAttempts;
    private TextView heardView;
    private final Map<String, Scene> parsedCache = new HashMap<>();
    private SharedPreferences preferences;
    private ScriptLibrary library;
    private Ui ui;
    private ReadyScreens ready;

    private FrameLayout screenRoot;
    private LinearLayout header;
    private LinearLayout content;
    private LinearLayout footer;
    private FrameLayout overlay;
    private EditText titleField;
    private EditText editor;
    private View snackbarView;
    private ScrollView scrollView;
    private String scrollViewKey;
    /** Download progress labels and bars, updated in place so the screen is not redrawn. */
    private final List<TextView> downloadLabels = new ArrayList<>();
    /** Studio progress texts on the setup screen, updated in place while lines are prepared. */
    private final List<TextView> studioEngineLabels = new ArrayList<>();
    private final List<TextView> studioProgressLabels = new ArrayList<>();
    /** The character voices screen was opened to check the cast before studio voices are prepared. */
    private boolean castCheck;
    private boolean guessingCast;
    private final List<LinearLayout> downloadBars = new ArrayList<>();

    private TextToSpeech speech;
    private SpeechState speechState = SpeechState.LOADING;
    private String activeUtterance;
    private int utteranceNumber;
    private boolean autoPlayPending;
    private boolean playbackFailed;
    /** Whether this run already reached its last line, so going back and on again counts it once. */
    private boolean runCompleted;
    private boolean visible;
    private boolean importing;
    /** Progress shown while scanned PDF pages are read; null while the file itself is read. */
    private String importStatus;
    private TextView importLabel;
    /** How far the import is, 0 to 1, or below 0 while unknown. */
    private float importFraction = -1;
    private ProgressBar importBar;
    /** Page photos taken with the camera for the import in progress, in order. */
    private final ArrayList<Uri> takenPhotos = new ArrayList<>();
    /** Where the camera app is writing the next page photo. */
    private Uri pendingPhoto;
    /** Collects unsure lines of the import in progress. */
    private OcrReview importReview;
    /** Unsure lines of the text open in the editor, and how many of them were already checked. */
    private List<OcrReview.Item> reviewItems = Collections.emptyList();
    private int reviewIndex;
    /** Pages left after an import that reached the text limit; offered in the editor. */
    private RemainingPages remainingPages;
    /** What to know about the text that was just imported, such as pages that did not fit. */
    private String newTextNotice = "";
    private boolean nameTidied;
    /** Versions of the text before each change made on the editing screens, for Undo. */
    private final java.util.ArrayDeque<Edit> edits = new java.util.ArrayDeque<>();
    private boolean editingRoles;

    /** The line being read, for the moving bars and the words that light up. */
    private final SpeechMeter meter = new SpeechMeter();
    /** The line the rehearsal showed last; another one slides in. */
    private String shownLine = "";
    private Sheet sheet;
    /** The device voice's line that {@link #meter} follows; its thread reads these. */
    private volatile String meteredUtterance;
    private volatile int soundRate;
    private volatile int soundChannels = 1;
    /** Set from the import screen's cancel button; the import thread checks it between steps. */
    private volatile boolean importCancelled;
    private String activePreview;

    private Screen screen = Screen.HOME;
    /** Where the Premium screen goes back to: Settings, or the screen that asked for Premium. */
    private Screen premiumReturn = Screen.SETTINGS;
    /** The yearly plan is picked first. */
    private boolean monthlyChosen;
    /** The tier chosen on the paywall: Premium Plus rather than Premium. */
    private boolean plusChosen;
    private TextCategory category = TextCategory.ROLE_REHEARSAL;
    /** Language of the open text. */
    private ScriptLanguage language = ScriptLanguage.TURKISH;
    /** Whether the user chose the text language, so it is not guessed again. */
    private boolean languagePicked;
    /** Language whose default voice the settings screen is showing. */
    private ScriptLanguage settingsLanguage;
    private String scriptId;
    private String scriptTitle = "";
    private String script = "";
    private String savedTitle = "";
    private String savedScript = "";
    private Screen editorReturn = Screen.HOME;
    /** Where the line editor goes back to. */
    private Screen linesReturn = Screen.SETUP;
    /** The screens back goes through, oldest first; the library (HOME) is never in it. */
    private final ArrayList<Screen> history = new ArrayList<>();
    /**
     * The shared text's production when it was opened from the ensemble screen; back from the
     * text's first screen returns to that group rather than to the library.
     */
    private String ensembleReturn;
    private Scene fullScene;
    private Scene scene;
    private int sectionIndex = -1;
    private String role;
    private int position;
    private Mode mode = Mode.PRACTICE;
    private Visibility lineVisibility = Visibility.FULL;
    private boolean revealLine;
    /** Whether the line being read now uses the AI voice. */
    private boolean aiSpeaking;
    /** Whether the line being read now is a cast member's recording. */
    private boolean recordingSpeaking;
    /** Whether the line being read now is a studio voice recording. */
    private boolean studioSpeaking;
    /** Plays a studio voice sample on the character voices screen. */
    private android.media.MediaPlayer previewPlayer;
    private android.media.MediaPlayer recordingPlayer;
    /** Cast recordings of the open shared text, loaded once per text. */
    private EnsembleRecordings.Voices castRecordings;
    private String castRecordingsFor;
    /** The text being created goes to ensemble rehearsal to be shared once it is saved. */
    private boolean shareAfterSave;

    /** The first-run tour, while it is on the screen. */
    private Walkthrough walkthrough;
    /** Tips pointing at the controls of a screen, while they are on the screen. */
    private Tips tips;
    private static final String TIP_MODES = "tip:modes";
    private static final String TIP_VISIBILITY = "tip:visibility";
    private static final String TIP_HANDS_FREE = "tip:hands_free";
    private static final String TIP_FLOW = "tip:flow";
    private static final String TIP_PREVIOUS = "tip:previous";
    private static final String TIP_NEXT = "tip:next";

    private String snackbarMessage;
    private String snackbarActionLabel;
    private Runnable snackbarAction;
    private final Runnable hideSnackbar = this::dismissSnackbar;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.wrapLegacyContext(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        // The manifest theme only draws the launch screen; the app itself has a plain background.
        setTheme(R.style.Theme_ScriptPrep);
        super.onCreate(state);
        AppLanguage.migrateLegacyChoice(this);
        ui = new Ui(this);
        preferences = getSharedPreferences("script_prep", MODE_PRIVATE);
        library = new ScriptLibrary(preferences);
        ready = new ReadyScreens(this, ui, preferences, readyHost());
        Analytics.setUp(preferences, library);
        neural = NeuralVoice.get(this);
        studio = StudioVoices.get(this);
        neural.setListener(this::onNeuralVoiceChanged);
        neural.setProgressListener(this::updateDownloadProgress);
        billing = new Billing(this, preferences);
        billing.setListener(this::onBillingChanged);
        // The rehearsal notification's Stop: end the rehearsal and its sound and listening.
        RehearsalService.onStop = () -> main.post(() -> {
            cancelSpeech();
            stopListening();
            if (screen == Screen.REHEARSAL && !isDestroyed()) {
                render();
            }
        });
        billing.setExtraListener(this::onExtraPaid);
        drawBehindSystemBars();
        if (state != null) {
            scriptTitle = state.getString("title", "");
            savedTitle = state.getString("saved_title", scriptTitle);
            scriptId = state.getString("script_id");
            // A text of the library is read from there again: a whole play twice in the saved state
            // is more than Android lets an app keep.
            ScriptLibrary.Script stored = scriptId == null ? null : library.find(scriptId);
            script = state.getString("script", stored == null ? "" : stored.text);
            savedScript = state.getString("saved_script", stored == null ? script : stored.text);
            ready.restore(state);
            editorReturn = Screen.valueOf(state.getString("editor_return", Screen.HOME.name()));
            String restoredScreen = state.getString("screen", Screen.HOME.name());
            screen = "ROLES".equals(restoredScreen) ? Screen.SETUP : Screen.valueOf(restoredScreen);
            premiumReturn = Screen.valueOf(state.getString("premium_return", Screen.SETTINGS.name()));
            linesReturn = Screen.valueOf(state.getString("lines_return", Screen.SETUP.name()));
            ArrayList<String> savedHistory = state.getStringArrayList("history");
            if (savedHistory != null) {
                for (String name : savedHistory) {
                    history.add("ROLES".equals(name) ? Screen.SETUP : Screen.valueOf(name));
                }
            }
            if (!ready.complete()) {
                // An update took the open text away while the app was closed.
                ready.forget();
                List<Screen> pages = List.of(Screen.READY_PLAY, Screen.READY_ROLE, Screen.READY_MONOLOGUE, Screen.MEMORIZE);
                history.removeAll(pages);
                screen = pages.contains(screen) ? Screen.READY : screen;
            }
            ensembleReturn = state.getString("ensemble_return");
            ArrayList<Uri> photos = state.getParcelableArrayList("taken_photos");
            if (photos != null) {
                takenPhotos.addAll(photos);
            }
            pendingPhoto = state.getParcelable("pending_photo");
            category = TextCategory.fromSavedValue(state.getString("category"));
            language = ScriptLanguage.fromCode(state.getString("language"));
            fullScene = parseScript(script);
            sectionIndex = state.getInt("section_index", -1);
            scene = fullScene.forSection(sectionIndex);
            reviewBase = state.getIntegerArrayList("review_base");
            if (reviewBase != null) {
                scene = scene.subset(reviewBase);
            }
            restoreSet(revealedLines, state.getIntegerArrayList("revealed_lines"));
            restoreSet(retriedLines, state.getIntegerArrayList("retried_lines"));
            restoreSet(missedLines, state.getIntegerArrayList("missed_lines"));
            role = state.getString("role");
            position = Math.min(state.getInt("position"), scene.lines.size());
            mode = Mode.valueOf(state.getString("mode", Mode.PRACTICE.name()));
            lineVisibility = Visibility.valueOf(state.getString("line_visibility", Visibility.FULL.name()));
            revealLine = state.getBoolean("reveal_line");
            shareAfterSave = state.getBoolean("share_after_save");
            if (screen == Screen.SETUP || screen == Screen.READER || screen == Screen.REHEARSAL
                || screen == Screen.VOICES || screen == Screen.LINES || screen == Screen.NEW_TEXT) {
                ensureRole();
            }
        }
        render();
        // The tour lies under the splash, which fades into it.
        if (Walkthrough.wanted(preferences, state, getIntent())) {
            showWalkthrough("first_launch");
        }
        if (Splash.wanted(state, getIntent())) {
            Splash.show(this, ui);
        }
        speech = new TextToSpeech(this, status -> main.post(() -> prepareSpeech(status)));
        if (state == null) {
            openFromIntent(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        openFromIntent(intent);
    }

    /** A shared text the ensemble screen asks to rehearse when it was opened from an invite link. */
    private void openFromIntent(Intent intent) {
        if (intent != null && intent.hasExtra(EnsembleActivity.RESULT_TAB)) {
            Tabs.Tab tab = Tabs.Tab.valueOf(intent.getStringExtra(EnsembleActivity.RESULT_TAB));
            intent.removeExtra(EnsembleActivity.RESULT_TAB);
            openTab(tab);
        } else if (intent != null && intent.getBooleanExtra(EnsembleActivity.RESULT_OPEN_PREMIUM, false)) {
            intent.removeExtra(EnsembleActivity.RESULT_OPEN_PREMIUM);
            openPremium();
        } else if (intent != null && intent.getBooleanExtra(EnsembleActivity.RESULT_ADD_TEXT, false)) {
            intent.removeExtra(EnsembleActivity.RESULT_ADD_TEXT);
            startTextForEnsemble();
        } else if (intent != null && intent.hasExtra(EnsembleActivity.RESULT_SCRIPT_ID)) {
            openEnsembleCopy(intent.getStringExtra(EnsembleActivity.RESULT_SCRIPT_ID),
                intent.getStringExtra(EnsembleActivity.RESULT_ROLE),
                intent.getIntExtra(EnsembleActivity.RESULT_SECTION, -1));
            intent.removeExtra(EnsembleActivity.RESULT_SCRIPT_ID);
        }
    }

    @SuppressWarnings("deprecation")
    private void drawBehindSystemBars() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 29) {
            window.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 35) {
            // Android 15 always draws apps edge to edge, behind clear system bars.
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        } else {
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        ImportService.clearResult(this);
        // Subscriptions can change outside the app, for example a cancellation in Google Play.
        billing.connect();
        ready.refresh();
        if (screen == Screen.REHEARSAL) {
            // Back on the rehearsal after Android recreated the app, or after the notification's
            // Stop: the service has to run again for the rehearsal to go on in the background.
            RehearsalService.start(this, scriptTitle);
            main.post(this::listenIfNeeded);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        boolean editing = screen == Screen.EDITOR && editor != null;
        if (screen == Screen.NEW_TEXT) {
            keepNewName();
        }
        String open = editing ? editor.getText().toString() : script;
        ScriptLibrary.Script stored = scriptId == null ? null : library.find(scriptId);
        if (stored == null || !stored.text.equals(open)) {
            state.putString("script", open);
        }
        if (stored == null ? !savedScript.equals(open) : !stored.text.equals(savedScript)) {
            state.putString("saved_script", savedScript);
        }
        ready.save(state);
        state.putString("title", editing ? titleField.getText().toString() : scriptTitle);
        state.putString("saved_title", savedTitle);
        state.putString("script_id", scriptId);
        state.putString("editor_return", editorReturn.name());
        state.putString("category", category.name());
        state.putString("language", language.code);
        state.putString("screen", screen.name());
        state.putString("premium_return", premiumReturn.name());
        state.putString("lines_return", linesReturn.name());
        ArrayList<String> savedHistory = new ArrayList<>();
        for (Screen entry : history) {
            savedHistory.add(entry.name());
        }
        state.putStringArrayList("history", savedHistory);
        state.putString("ensemble_return", ensembleReturn);
        // The camera app can push this activity out of memory while a page photo is taken.
        state.putParcelableArrayList("taken_photos", takenPhotos);
        state.putParcelable("pending_photo", pendingPhoto);
        state.putString("role", role);
        state.putInt("section_index", sectionIndex);
        state.putInt("position", position);
        state.putString("mode", mode.name());
        state.putString("line_visibility", lineVisibility.name());
        state.putBoolean("reveal_line", revealLine);
        state.putBoolean("share_after_save", shareAfterSave);
        state.putIntegerArrayList("review_base", reviewBase);
        state.putIntegerArrayList("revealed_lines", new ArrayList<>(revealedLines));
        state.putIntegerArrayList("retried_lines", new ArrayList<>(retriedLines));
        state.putIntegerArrayList("missed_lines", new ArrayList<>(missedLines));
    }

    private static void restoreSet(Set<Integer> target, ArrayList<Integer> values) {
        target.clear();
        if (values != null) {
            target.addAll(values);
        }
    }

    @Override
    protected void onStop() {
        visible = false;
        // A rehearsal goes on in the background while its service runs; anything else stops.
        if (!rehearsalActive()) {
            cancelSpeech();
            stopListening();
            if (screen == Screen.REHEARSAL) {
                render();
            }
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        cancelSpeech();
        releasePreviewPlayer();
        neural.setListener(null);
        neural.setProgressListener(null);
        billing.end();
        if (isFinishing()) {
            neural.unload();
            RehearsalService.stop(this);
        }
        RehearsalService.onStop = null;
        if (handsFree != null) {
            handsFree.destroy();
        }
        if (turnCue != null) {
            turnCue.release();
            turnCue = null;
        }
        imports.shutdownNow();
        main.removeCallbacksAndMessages(null);
        if (speech != null) {
            speech.shutdown();
            speech = null;
        }
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (walkthrough != null && walkthrough.showing()) {
            walkthrough.back();
            return;
        }
        if (tips != null && tips.showing()) {
            tips.close();
            return;
        }
        if (screen == Screen.EDITOR) {
            leaveEditor();
        } else if (screen == Screen.PREMIUM) {
            // Premium can be opened over a running rehearsal, which back never steps into otherwise.
            show(premiumReturn, false);
        } else if (screen == Screen.REHEARSAL) {
            show(Screen.SETUP, false);
        } else if (screen == Screen.MEMORIZE && ready.stepBack()) {
            return;
        } else if (screen != Screen.HOME) {
            goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ENSEMBLE) {
            if (resultCode == RESULT_OK && data != null && data.hasExtra(EnsembleActivity.RESULT_TAB)) {
                openTab(Tabs.Tab.valueOf(data.getStringExtra(EnsembleActivity.RESULT_TAB)));
            } else if (resultCode == RESULT_OK && data != null && data.getBooleanExtra(EnsembleActivity.RESULT_OPEN_PREMIUM, false)) {
                openPremium();
            } else if (resultCode == RESULT_OK && data != null && data.getBooleanExtra(EnsembleActivity.RESULT_ADD_TEXT, false)) {
                startTextForEnsemble();
            } else if (resultCode == RESULT_OK && data != null) {
                openEnsembleCopy(data.getStringExtra(EnsembleActivity.RESULT_SCRIPT_ID),
                    data.getStringExtra(EnsembleActivity.RESULT_ROLE),
                    data.getIntExtra(EnsembleActivity.RESULT_SECTION, -1));
            }
            return;
        }
        if ((requestCode == EXPORT_BACKUP || requestCode == IMPORT_BACKUP)
            && resultCode == RESULT_OK && data != null && data.getData() != null) {
            if (requestCode == EXPORT_BACKUP) {
                writeBackup(data.getData());
            } else {
                readBackup(data.getData());
            }
            return;
        }
        if (requestCode == TAKE_PHOTO) {
            if (resultCode == RESULT_OK && pendingPhoto != null) {
                takenPhotos.add(pendingPhoto);
            }
            pendingPhoto = null;
            if (!takenPhotos.isEmpty()) {
                askForMorePhotos();
            }
            return;
        }
        if (requestCode == IMPORT_PHOTOS) {
            if (resultCode == RESULT_OK && data != null) {
                List<Uri> picked = new ArrayList<>();
                if (data.getClipData() != null) {
                    for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                        picked.add(data.getClipData().getItemAt(i).getUri());
                    }
                } else if (data.getData() != null) {
                    picked.add(data.getData());
                }
                if (picked.size() > PhotoOcr.MAX_PHOTOS) {
                    notifyUser(getString(R.string.photo_too_many, PhotoOcr.MAX_PHOTOS));
                    picked = picked.subList(0, PhotoOcr.MAX_PHOTOS);
                }
                if (!picked.isEmpty()) {
                    startPhotoImport(new ArrayList<>(picked), false);
                }
            }
            return;
        }
        if ((requestCode != IMPORT_TEXT && requestCode != IMPORT_PDF)
            || resultCode != RESULT_OK || data == null) {
            return;
        }
        Uri uri = data.getData();
        if (uri == null) {
            return;
        }
        startImport(uri, requestCode == IMPORT_PDF, 0, 0);
    }

    /**
     * Reads a picked file. For a PDF, {@code firstPage} and {@code lastPage} (from 1) choose the
     * pages; 0 reads a short PDF whole and asks which pages of a long one to read.
     */
    private void startImport(Uri uri, boolean pdf, int firstPage, int lastPage) {
        importReview = pdf ? new OcrReview(getApplicationContext()) : null;
        importing = true;
        importStatus = null;
        importFraction = -1;
        importCancelled = false;
        render();
        runImport(pdf, () -> {
            if (!pdf) {
                deliverImport(ScriptImport.readText(getApplicationContext(), uri, MAX_SCRIPT_LENGTH),
                    null);
                return;
            }
            ScriptImport.PdfFile file = ScriptImport.openPdf(getApplicationContext(), uri, this::isImportStopped);
            int pages = file.source.pageCount;
            if (firstPage > 0) {
                readPdfPages(uri, file, Math.min(firstPage, pages), Math.min(lastPage, pages));
            } else if (pages > PAGE_CHOICE_FROM) {
                main.post(() -> choosePages(uri, file));
            } else {
                readPdfPages(uri, file, 1, pages);
            }
        });
    }

    private record Edit(String text, String role) {}

    /** The pages of an imported PDF that did not fit, to import next as a separate text. */
    private static final class RemainingPages {
        final Uri uri;
        final int firstPage;
        final int lastPage;

        RemainingPages(Uri uri, int firstPage, int lastPage) {
            this.uri = uri;
            this.firstPage = firstPage;
            this.lastPage = lastPage;
        }
    }

    /** Work that runs off the main thread while the import spinner shows. */
    private interface ImportStep {
        void run() throws IOException;
    }

    private void runImport(boolean pdf, ImportStep step) {
        runImport(pdf ? R.string.pdf_import_failed : R.string.import_failed, step);
    }

    /** The user stopped the import here or from its notification. */
    private boolean isImportStopped() {
        return importCancelled || ImportService.stopRequested();
    }

    private void runImport(int failure, ImportStep step) {
        // Keeps the import going while the user is in another app or the screen is off.
        ImportService.start(this, importStatus == null ? getString(R.string.importing) : importStatus);
        imports.execute(() -> {
            try {
                step.run();
            } catch (ScriptImport.CancelledException error) {
                main.post(this::finishImport);
            } catch (ScriptImport.LengthLimitException error) {
                main.post(() -> failImport(R.string.import_too_long));
            } catch (PdfScriptReader.NoTextException error) {
                main.post(() -> failImport(failure == R.string.photo_import_failed
                    ? R.string.photo_no_text : R.string.pdf_no_text));
            } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError error) {
                Log.w("ScriptPrep", "Could not import a script", error);
                main.post(() -> failImport(failure));
            }
        });
    }

    /** The share of the import bar for reading scanned pages; tidying them takes the rest. */
    private static final float READING_SHARE = 0.6f;

    /** Shows which page is being read, then how far Gemini has tidied the text. */
    private PdfOcr.Progress importProgress(int reading) {
        return new PdfOcr.Progress() {
            // Reading the pages fills the first part of the bar, Gemini's tidying the rest.
            @Override
            public void page(int done, int total) {
                main.post(() -> showImportStatus(getString(reading, done + 1, total),
                    READING_SHARE * done / Math.max(1, total)));
            }

            @Override
            public void tidying(int done, int total) {
                main.post(() -> showImportStatus(getString(R.string.importing_tidying, done, total),
                    READING_SHARE + (1 - READING_SHARE) * done / Math.max(1, total)));
            }
        };
    }

    /** Runs on the import thread. */
    private void readPdfPages(Uri uri, ScriptImport.PdfFile file, int first, int last) throws IOException {
        ScriptImport.Result result = ScriptImport.readPdf(getApplicationContext(), file, first, last,
            MAX_SCRIPT_LENGTH, importProgress(R.string.importing_scanned), this::isImportStopped, importReview);
        deliverImport(result, uri);
    }

    /** A long PDF often holds more than the play, or the play starts late: ask which pages to read. */
    private void choosePages(Uri uri, ScriptImport.PdfFile file) {
        if (importCancelled || isDestroyed() || screen != Screen.SOURCE) {
            file.source.close();
            finishImport();
            return;
        }
        int pages = file.source.pageCount;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        form.addView(ui.text(getString(R.string.pdf_pages_message, pages, PdfScriptReader.MAX_RANGE),
            Type.BODY, TEXT_SECONDARY));
        LinearLayout row = horizontal();
        EditText firstField = pageField(R.string.pdf_pages_first, 1);
        EditText lastField = pageField(R.string.pdf_pages_last, Math.min(pages, PdfScriptReader.MAX_RANGE));
        LinearLayout firstColumn = new LinearLayout(this);
        firstColumn.setOrientation(LinearLayout.VERTICAL);
        firstColumn.addView(ui.text(getString(R.string.pdf_pages_first), Type.LABEL, TEXT_SECONDARY));
        firstColumn.addView(firstField, ui.spaced(6));
        LinearLayout lastColumn = new LinearLayout(this);
        lastColumn.setOrientation(LinearLayout.VERTICAL);
        lastColumn.addView(ui.text(getString(R.string.pdf_pages_last), Type.LABEL, TEXT_SECONDARY));
        lastColumn.addView(lastField, ui.spaced(6));
        row.addView(firstColumn, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lastParams = new LinearLayout.LayoutParams(0, -2, 1);
        lastParams.leftMargin = ui.dp(12);
        row.addView(lastColumn, lastParams);
        form.addView(row, ui.spaced(16));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(R.string.pdf_pages_title)
            .setView(scroll)
            .setPositiveButton(R.string.pdf_pages_import, null)
            .setNegativeButton(android.R.string.cancel, (shown, which) -> {
                file.source.close();
                finishImport();
            })
            .setOnCancelListener(shown -> {
                file.source.close();
                finishImport();
            })
            .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            int first = pageNumber(firstField);
            int last = pageNumber(lastField);
            if (first < 1 || first > pages) {
                firstField.setError(getString(R.string.pdf_pages_invalid, pages));
                firstField.requestFocus();
                return;
            }
            if (last < first || last > pages) {
                lastField.setError(getString(R.string.pdf_pages_invalid, pages));
                lastField.requestFocus();
                return;
            }
            if (last - first + 1 > PdfScriptReader.MAX_RANGE) {
                lastField.setError(getString(R.string.pdf_pages_too_many, PdfScriptReader.MAX_RANGE));
                lastField.requestFocus();
                return;
            }
            dialog.dismiss();
            hideKeyboard();
            runImport(true, () -> readPdfPages(uri, file, first, last));
        }));
        dialog.show();
    }

    private EditText pageField(int hint, int value) {
        EditText field = field(hint, String.valueOf(value), InputType.TYPE_CLASS_NUMBER, 4);
        field.setSingleLine(true);
        field.setSelectAllOnFocus(true);
        return field;
    }

    private static int pageNumber(EditText field) {
        try {
            return Integer.parseInt(field.getText().toString().trim());
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    /** Runs on the import thread: hands the read text to the screen that asks for a role and a name. */
    private void deliverImport(ScriptImport.Result result, Uri pdf) {
        ScriptLibrary.Script imported = result.script;
        TextCategory kind = NewText.kind(imported.text);
        // Only unsure lines that made it into the text are worth checking.
        List<OcrReview.Item> unsure = new ArrayList<>();
        if (importReview != null) {
            for (OcrReview.Item item : importReview.items()) {
                if (OcrText.locate(imported.text, item.text, 0) != null) {
                    unsure.add(item);
                }
            }
        }
        main.post(() -> {
            boolean wanted = !isImportStopped();
            finishImport();
            if (wanted && !visible) {
                ImportService.finish(this, getString(R.string.import_notification_done));
            }
            if (wanted && !isDestroyed() && screen == Screen.SOURCE) {
                reviewItems = unsure;
                reviewIndex = 0;
                remainingPages = pdf != null && result.cutShort()
                    ? new RemainingPages(pdf, result.lastPage + 1, result.requestedLastPage) : null;
                newTextNotice = importNotice(result);
                String title = NewText.tidyName(imported.title, Locale.getDefault());
                nameTidied = !title.isEmpty() && !title.equals(imported.title.trim());
                openNewText(title.isEmpty() ? getString(R.string.imported_title) : title, imported.text, kind);
            }
        });
    }

    /** A text that is not in the library yet: which role is yours, and what is it called? */
    private void openNewText(String title, String text, TextCategory kind) {
        scriptId = null;
        scriptTitle = title;
        script = text;
        category = kind;
        sectionIndex = -1;
        reviewBase = null;
        languagePicked = false;
        ScriptLanguage detected = LanguageGuess.guess(text);
        if (detected != null) {
            language = detected;
        }
        readNewText();
        // Back from here never returns to the page the text was written on.
        show(Screen.NEW_TEXT, screen != Screen.EDITOR);
    }

    private void readNewText() {
        fullScene = parseScript(script);
        scene = fullScene;
        ensureRole();
    }

    /** What the preview should say about scanned pages and pages left for another import. */
    private String importNotice(ScriptImport.Result result) {
        StringBuilder notice = new StringBuilder();
        if (result.cutShort()) {
            notice.append(getString(R.string.pdf_pages_cut_short, result.firstPage, result.lastPage,
                result.lastPage + 1, result.requestedLastPage));
        }
        if (result.scannedPages > 0) {
            if (notice.length() > 0) {
                notice.append("\n\n");
            }
            notice.append(getResources().getQuantityString(result.photos ? R.plurals.photo_pages_notice
                : R.plurals.scanned_pages_notice, result.scannedPages, result.scannedPages));
        }
        if (result.tidiedPages < result.tidyPages) {
            if (notice.length() > 0) {
                notice.append("\n\n");
            }
            notice.append(getString(R.string.tidy_partial, result.tidiedPages, result.tidyPages));
            if (result.tidyFailure != null && Premium.canSwitchForTesting(this)) {
                // Test builds say why, so a failure can be traced.
                notice.append("\n\n(").append(result.tidyFailure).append(')');
            }
        }
        return notice.toString();
    }

    private void cancelImport() {
        importCancelled = true;
        importStatus = getString(R.string.import_cancelling);
        render();
    }

    private void showImportStatus(String status) {
        showImportStatus(status, importFraction);
    }

    /** Shows what the import is doing and how far it is ({@code fraction} below 0 while unknown). */
    private void showImportStatus(String status, float fraction) {
        if (importCancelled) {
            return;
        }
        importStatus = status;
        importFraction = fraction;
        if (importing && importLabel != null) {
            importLabel.setText(status);
        }
        if (importing) {
            ImportService.update(this, status, fraction);
        }
        if (importing && importBar != null) {
            importBar.setIndeterminate(fraction < 0);
            if (fraction >= 0) {
                importBar.setProgress(Math.round(fraction * 1000), true);
            }
        }
    }

    private void finishImport() {
        ImportService.finish(this, null);
        importing = false;
        importStatus = null;
        importLabel = null;
        importBar = null;
        importFraction = -1;
        if (!isDestroyed() && screen == Screen.SOURCE) {
            render();
        }
    }

    private void failImport(int message) {
        finishImport();
        if (visible) {
            notifyUser(message);
        } else {
            ImportService.finish(this, getString(message));
        }
    }

    // ---------------------------------------------------------------- Speech

    private void prepareSpeech(int status) {
        if (speech == null) {
            return;
        }
        if (status == TextToSpeech.SUCCESS) {
            int listenerStatus = speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                    if (id.equals(meteredUtterance)) {
                        meter.started();
                    }
                }

                @Override
                public void onBeginSynthesis(String id, int rate, int format, int channels) {
                    // Only this format is measured; for others the bars move by themselves.
                    soundRate = id.equals(meteredUtterance) && format == AudioFormat.ENCODING_PCM_16BIT ? rate : 0;
                    soundChannels = channels;
                }

                @Override
                public void onAudioAvailable(String id, byte[] audio) {
                    if (soundRate > 0 && id.equals(meteredUtterance)) {
                        meter.addPcm16(audio, soundRate, soundChannels);
                    }
                }

                @Override
                public void onRangeStart(String id, int start, int end, int frame) {
                    if (id.equals(meteredUtterance)) {
                        meter.reached(end);
                    }
                }

                @Override
                public void onDone(String id) {
                    main.post(() -> finishSpeech(id, false));
                }

                @Override
                public void onError(String id) {
                    main.post(() -> finishSpeech(id, true));
                }
            });
            speechState = listenerStatus == TextToSpeech.SUCCESS
                ? SpeechState.READY : SpeechState.UNAVAILABLE;
            if (speechState == SpeechState.READY) {
                loadVoices();
            }
        } else {
            speechState = SpeechState.UNAVAILABLE;
        }
        boolean shouldPlay = autoPlayPending && visible;
        autoPlayPending = false;
        if (screen == Screen.REHEARSAL) {
            if (shouldPlay && speechState == SpeechState.READY) {
                playCurrent();
            } else {
                render();
            }
        } else if (onProfile()) {
            render();
        }
    }

    private void finishSpeech(String id, boolean failed) {
        if (id.equals(activePreview)) {
            activePreview = null;
            if (failed) {
                notifyUser(R.string.speech_failed);
            }
            return;
        }
        if (!id.equals(activeUtterance)) {
            return;
        }
        activeUtterance = null;
        if (failed) {
            playbackFailed = true;
            render();
        } else {
            moveTo(position + 1, true);
        }
    }

    private void cancelSpeech() {
        autoPlayPending = false;
        meteredUtterance = null;
        meter.end();
        releaseRecordingPlayer();
        if (activeUtterance != null || activePreview != null) {
            activeUtterance = null;
            activePreview = null;
            speech.stop();
            neural.stop();
        }
    }

    private void playCurrent() {
        if (!rehearsalActive() || screen != Screen.REHEARSAL || position >= scene.lines.size()) {
            return;
        }
        Scene.Line line = scene.lines.get(position);
        if (!RehearsalOptions.shouldSpeak(mode, role, line.role)) {
            return;
        }
        java.io.File recorded = castRecording(line);
        if (recorded != null && playRecording(recorded, line.text, false)) {
            return;
        }
        java.io.File directed = studioAudio(line);
        if (directed != null && playRecording(directed, line.text, true)) {
            return;
        }
        if (useAiVoice() && neural.state() != NeuralVoice.State.FAILED) {
            playWithAiVoice(line);
            return;
        }
        if (speechState == SpeechState.LOADING) {
            autoPlayPending = true;
        } else if (deviceVoiceAvailable(language)) {
            cancelSpeech();
            stopListening();
            playbackFailed = false;
            aiSpeaking = false;
            recordingSpeaking = false;
            studioSpeaking = false;
            VoiceCast.Part part = premium() ? currentCast().get(line.role) : null;
            VoiceCast.apply(speech, part, castVoices(), defaultVoice(), language.locale);
            speech.setSpeechRate((part == null ? 1f : part.pace.rate) * readingSpeed());
            activeUtterance = "line-" + ++utteranceNumber;
            meter.begin(line.text, (part == null ? 1f : part.pace.rate) * readingSpeed());
            meteredUtterance = activeUtterance;
            if (speech.speak(line.text, TextToSpeech.QUEUE_FLUSH, null, activeUtterance)
                == TextToSpeech.ERROR) {
                activeUtterance = null;
                playbackFailed = true;
            }
        }
        render();
    }

    private void moveTo(int target, boolean autoPlay) {
        cancelSpeech();
        stopListening();
        int previous = position;
        position = target;
        rememberPosition();
        if (!runCompleted && !scene.lines.isEmpty() && target >= scene.lines.size() && previous < target) {
            runCompleted = true;
            rehearsalCompleted();
        }
        revealLine = false;
        playbackFailed = false;
        if (autoPlay && position < scene.lines.size()
            && RehearsalOptions.shouldSpeak(mode, role, scene.lines.get(position).role)) {
            playCurrent();
        } else {
            render();
            prefetchAhead();
            if (cueTurn()) {
                // Let the beep finish before the microphone starts listening.
                main.postDelayed(this::listenIfNeeded, TURN_CUE_MILLIS + 150);
            } else {
                listenIfNeeded();
            }
        }
    }

    /** Whether a shared text plays the cast's recordings; off, the app's voices read every line. */
    private boolean useTeamRecordings() {
        return scriptId == null || preferences.getBoolean(TEAM_RECORDINGS_PREFIX + scriptId, true);
    }

    /** The cast member's recording of a line in a shared text, if one is on this device and in use. */
    private java.io.File castRecording(Scene.Line line) {
        if (scriptId == null || !scriptId.startsWith(Ensemble.LOCAL_PREFIX) || !useTeamRecordings()) {
            return null;
        }
        if (castRecordings == null || !scriptId.equals(castRecordingsFor)) {
            String productionId = scriptId.substring(Ensemble.LOCAL_PREFIX.length());
            if (!scriptId.equals(castRecordingsFor)) {
                syncCastRecordings(scriptId, productionId);
            }
            castRecordings = EnsembleRecordings.Voices.load(this, productionId, fullScene);
            castRecordingsFor = scriptId;
        }
        return castRecordings.find(line);
    }

    /**
     * Fetches the cast's newer takes of a shared text opened from the library rather than from the
     * ensemble screen; the next line then plays them. Offline it fails quietly.
     */
    private void syncCastRecordings(String id, String productionId) {
        if (!Ensemble.available(this)) {
            return;
        }
        new EnsembleRecordings(this).sync(productionId, ok -> {
            if (ok && id.equals(castRecordingsFor)) {
                castRecordings = null;
            }
        });
    }

    /**
     * Plays a recorded line, a cast member's or a studio voice's; returns false when it cannot, so a
     * voice reads it instead.
     */
    private boolean playRecording(java.io.File file, String text, boolean studioLine) {
        cancelSpeech();
        stopListening();
        playbackFailed = false;
        aiSpeaking = false;
        String id = "line-" + ++utteranceNumber;
        android.media.MediaPlayer player = new android.media.MediaPlayer();
        try {
            player.setDataSource(file.getPath());
            player.prepare();
            float speed = readingSpeed();
            if (speed != 1f) {
                player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
            }
        } catch (java.io.IOException | RuntimeException error) {
            Log.w("ScriptPrep", "Could not play a cast recording", error);
            player.release();
            return false;
        }
        player.setOnCompletionListener(done -> main.post(() -> {
            releaseRecordingPlayer();
            finishSpeech(id, false);
        }));
        player.setOnErrorListener((failed, what, extra) -> {
            main.post(() -> {
                releaseRecordingPlayer();
                finishSpeech(id, true);
            });
            return true;
        });
        recordingPlayer = player;
        activeUtterance = id;
        recordingSpeaking = !studioLine;
        studioSpeaking = studioLine;
        player.start();
        meter.begin(text, 1);
        meter.follow(player);
        new Thread(() -> {
            try {
                meter.setLevels(text, Loudness.read(file));
            } catch (java.io.IOException | RuntimeException error) {
                // The bars then move by themselves.
                Log.w("ScriptPrep", "Could not measure a recording", error);
            }
        }, "loudness").start();
        render();
        return true;
    }

    private void releaseRecordingPlayer() {
        if (recordingPlayer != null) {
            try {
                recordingPlayer.stop();
            } catch (RuntimeException ignored) {
                // Already finished.
            }
            recordingPlayer.release();
            recordingPlayer = null;
        }
    }

    /** Beeps when the rehearsal reaches one of the actor's own lines. */
    private boolean cueTurn() {
        if (mode != Mode.PRACTICE || !rehearsalActive() || screen != Screen.REHEARSAL || !isMyTurn()
            || !preferences.getBoolean(TURN_CUE_PREFERENCE, true)) {
            return false;
        }
        try {
            if (turnCue == null) {
                turnCue = new ToneGenerator(AudioManager.STREAM_MUSIC, 70);
            }
            turnCue.startTone(ToneGenerator.TONE_PROP_BEEP, TURN_CUE_MILLIS);
            return true;
        } catch (RuntimeException error) {
            // Some devices refuse to create a tone generator; the rehearsal goes on silently.
            turnCue = null;
            return false;
        }
    }

    // ---------------------------------------------------------------- Frame

    private void show(Screen target) {
        show(target, true);
    }

    /**
     * Goes to a screen. With remember, the current screen is kept for back, unless the target is
     * already on the way back, which makes this a step back to it.
     */
    private void show(Screen target, boolean remember) {
        if (tabOf(target) != null) {
            history.clear();
            ensembleReturn = null;
            ready.adoptNew();
        } else {
            int earlier = history.indexOf(target);
            if (earlier >= 0) {
                history.subList(earlier, history.size()).clear();
            } else if (remember && target != screen && screen != Screen.HOME
                // Back never goes into a rehearsal, which would start reading lines again, and
                // leaves Premium the way it came (see onBackPressed).
                && screen != Screen.REHEARSAL && screen != Screen.PREMIUM) {
                history.add(screen);
            }
        }
        if (target == Screen.HOME) {
            // Leaving the text creation screens: a text made later is not for the cast.
            shareAfterSave = false;
        }
        cancelSpeech();
        stopListening();
        if (target != Screen.REHEARSAL && reviewBase != null) {
            reviewBase = null;
            scene = fullScene.forSection(sectionIndex);
        }
        if (target != Screen.VOICES) {
            castCheck = false;
        }
        screen = target;
        // The rehearsal keeps going while the user is in another app (see RehearsalService).
        if (target == Screen.REHEARSAL) {
            RehearsalService.start(this, scriptTitle);
        } else {
            RehearsalService.stop(this);
        }
        render();
    }

    /**
     * Opens the rehearsal at a line. Its service starts first, so the rehearsal goes on when the user
     * switches to another app or turns the screen off.
     */
    private void beginRehearsal(int line) {
        Analytics.rehearsalStarted(this, preferences, mode.name().toLowerCase(Locale.ROOT),
            category.name());
        screen = Screen.REHEARSAL;
        RehearsalService.start(this, scriptTitle);
        moveTo(line, true);
    }

    /**
     * Whether the rehearsal runs: on screen, or in the background while the rehearsal service
     * keeps the app alive (another app, the screen off).
     */
    private boolean rehearsalActive() {
        return visible || (screen == Screen.REHEARSAL && RehearsalService.isRunning());
    }

    /** Turning the phone redraws the screen; the rehearsal is not interrupted. */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        render();
    }

    private void returnToLibrary() {
        show(Screen.HOME);
    }

    /**
     * Back: the screen this one was opened from. From a shared text's first screen it goes back to
     * its ensemble group when it was opened there, otherwise to the library.
     */
    private void goBack() {
        Screen previous = history.isEmpty() ? Screen.HOME : history.remove(history.size() - 1);
        if (needsText(previous) && fullScene == null) {
            previous = Screen.HOME;
        }
        if (previous != Screen.HOME) {
            show(previous, false);
            return;
        }
        String production = ensembleReturn;
        returnToLibrary();
        if (production != null && Ensemble.available(this)) {
            openEnsemble(production);
        }
    }

    private static boolean needsText(Screen target) {
        return target == Screen.SECTIONS || target == Screen.SETUP || target == Screen.READER
            || target == Screen.REHEARSAL || target == Screen.VOICES || target == Screen.LINES
            || target == Screen.NOTES || target == Screen.NEW_TEXT;
    }

    /** Opens the Premium screen; back returns to the screen it was opened from. */
    private void openPremium() {
        premiumReturn = screen == Screen.PREMIUM ? premiumReturn : screen;
        show(Screen.PREMIUM);
    }

    // ---------------------------------------------------------------- Main screens

    /** The tab a main screen belongs to; null for the screens that are opened from one. */
    private static Tabs.Tab tabOf(Screen target) {
        return switch (target) {
            case HOME -> Tabs.Tab.PRACTISE;
            case READY -> Tabs.Tab.READY;
            case SETTINGS -> Tabs.Tab.PROFILE;
            default -> null;
        };
    }

    private void openTab(Tabs.Tab tab) {
        hideKeyboard();
        switch (tab) {
            case PRACTISE -> show(Screen.HOME);
            case READY -> show(Screen.READY);
            case TEAM -> {
                openEnsemble();
                noTransition();
            }
            case PROFILE -> show(Screen.SETTINGS);
        }
    }

    /** Tabs change in place, also the one with its own activity. */
    @SuppressWarnings("deprecation")
    private void noTransition() {
        overridePendingTransition(0, 0);
    }

    private static Screen screenOf(ReadyScreens.Page page) {
        return switch (page) {
            case LIST -> Screen.READY;
            case PLAY -> Screen.READY_PLAY;
            case ROLE -> Screen.READY_ROLE;
            case MONOLOGUE -> Screen.READY_MONOLOGUE;
            case MEMORIZE -> Screen.MEMORIZE;
        };
    }

    private ReadyScreens.Host readyHost() {
        return new ReadyScreens.Host() {
            @Override
            public LinearLayout content() {
                return content;
            }

            @Override
            public LinearLayout header() {
                return header;
            }

            @Override
            public LinearLayout topBar(int icon, String title, Runnable navigate) {
                return MainActivity.this.topBar(icon, title, navigate);
            }

            @Override
            public LinearLayout footerBar() {
                return MainActivity.this.footerBar();
            }

            @Override
            public void render() {
                MainActivity.this.render();
            }

            @Override
            public void loaded() {
                if (screen == Screen.HOME || screen == Screen.READY || screen == Screen.READY_ROLE) {
                    MainActivity.this.render();
                }
            }

            @Override
            public boolean onPlay() {
                return screen == Screen.READY_PLAY || screen == Screen.READY_ROLE;
            }

            @Override
            public void notify(int message) {
                notifyUser(message);
            }

            @Override
            public void open(ReadyScreens.Page page) {
                show(screenOf(page));
            }

            @Override
            public void back() {
                goBack();
            }

            @Override
            public void choose(ReadyScreens.Choice choice) {
                openReadyText(choice);
            }
        };
    }

    /**
     * Puts a ready text in the library and starts with it. A copy that is already there is kept as it
     * is, with the user's own edits; when its scenes changed, they pick the scene themselves.
     */
    private void openReadyText(ReadyScreens.Choice choice) {
        ScriptLibrary.Script entry = library.find(choice.id);
        if (entry == null) {
            library.put(choice.id, choice.title, choice.text, choice.category, choice.language);
            Analytics.textSaved(this, preferences, "ready_text", choice.category.name());
            entry = library.find(choice.id);
        }
        if (choice.action == ReadyScreens.Action.ADD) {
            // The memorising screen adds its text quietly on the way.
            if (screen != Screen.READY_MONOLOGUE) {
                notifyUser(R.string.ready_added);
            }
            return;
        }
        category = entry.category;
        language = entry.language;
        Scene parsed = parseScript(entry.text);
        if (parsed.roles.isEmpty()) {
            openEditor(entry.id, entry.title, entry.text);
            return;
        }
        scriptId = entry.id;
        scriptTitle = entry.title;
        script = entry.text;
        fullScene = parsed;
        reviewBase = null;
        boolean sameScenes = choice.section < 0 || parsed.sections.size() == choice.sections;
        sectionIndex = sameScenes && choice.section < parsed.sections.size() ? choice.section : -1;
        scene = parsed.forSection(sectionIndex);
        rememberSection();
        if (choice.role != null && scene.roles.contains(choice.role)) {
            pickRole(choice.role);
        }
        ensureRole();
        if (choice.action == ReadyScreens.Action.FILM) {
            if (premium()) {
                openVideo();
            } else {
                showPaywall(R.string.selftape_title);
            }
            return;
        }
        history.clear();
        if (!sameScenes) {
            show(Screen.SECTIONS, false);
            return;
        }
        mode = choice.action == ReadyScreens.Action.LISTEN ? Mode.LISTEN : Mode.PRACTICE;
        resetReport();
        beginRehearsal(0);
    }

    private static final String SECTION_PREFIX = "section_";

    /** Remembers the scene someone works on, so the text opens there the next time. */
    private void rememberSection() {
        if (scriptId != null) {
            preferences.edit().putInt(SECTION_PREFIX + scriptId, sectionIndex).apply();
        }
    }

    /**
     * Identifies what the screen shows. Redrawing the same view keeps the scroll position;
     * moving to another screen, text or rehearsal line starts at the top.
     */
    private String scrollKey() {
        return screen + "|" + scriptId + "|" + sectionIndex + "|" + ready.scrollKey()
            + (screen == Screen.REHEARSAL ? "|" + position : "");
    }

    private void render() {
        int keptScroll = scrollView != null && scrollKey().equals(scrollViewKey) ? scrollView.getScrollY() : 0;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BACKGROUND);
        screenRoot = root;

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        column.addView(header, Ui.matchWidth());

        FrameLayout body = new FrameLayout(this);
        column.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        scrollView = scroll;
        scrollViewKey = scrollKey();

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(28));
        content.setFocusableInTouchMode(true);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));

        overlay = new FrameLayout(this);
        overlay.setClipChildren(false);
        body.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        column.addView(footer, Ui.matchWidth());

        titleField = null;
        editor = null;
        downloadLabels.clear();
        studioEngineLabels.clear();
        studioProgressLabels.clear();
        downloadBars.clear();
        snackbarView = null;
        switch (screen) {
            case HOME -> renderLibrary();
            case SETTINGS -> renderSettings();
            case VOICE_SETTINGS -> renderVoiceSettings();
            case ACCOUNT -> renderAccount();
            case PREMIUM -> renderPremium();
            case SOURCE -> renderSource();
            case NEW_TEXT -> renderNewText();
            case EDITOR -> renderEditor();
            case SECTIONS -> renderSections();
            case SETUP -> renderSetup();
            case READER -> renderReader();
            case REHEARSAL -> renderRehearsal();
            case VOICES -> renderVoices();
            case LINES -> renderLines();
            case NOTES -> renderNotes();
            case READY -> ready.render(ReadyScreens.Page.LIST);
            case READY_PLAY -> ready.render(ReadyScreens.Page.PLAY);
            case READY_ROLE -> ready.render(ReadyScreens.Page.ROLE);
            case READY_MONOLOGUE -> ready.render(ReadyScreens.Page.MONOLOGUE);
            case MEMORIZE -> ready.render(ReadyScreens.Page.MEMORIZE);
        }
        if (tabOf(screen) != null) {
            Tabs.fill(footer, this, ui, tabOf(screen), this::openTab);
        }
        if (snackbarMessage != null) {
            addSnackbar();
        }

        int footerLeft = footer.getPaddingLeft();
        int footerTop = footer.getPaddingTop();
        int footerRight = footer.getPaddingRight();
        int footerBottom = footer.getPaddingBottom();
        boolean hasFooter = footer.getChildCount() > 0;
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int[] bars = systemInsets(insets);
            column.setPadding(bars[0], bars[1], bars[2], hasFooter ? 0 : bars[3]);
            footer.setPadding(footerLeft, footerTop, footerRight, footerBottom + (hasFooter ? bars[3] : 0));
            return insets;
        });
        setContentView(root);
        if (keptScroll > 0) {
            scroll.post(() -> scroll.scrollTo(0, keptScroll));
        }
        keepScreenOnWhileRehearsing();
        showTipsOnce();
    }

    /** The first time the rehearsal setup and the rehearsal open, point out their main controls. */
    private void showTipsOnce() {
        if (walkthrough != null && walkthrough.showing() || tips != null && tips.showing()) {
            return;
        }
        if (screen == Screen.SETUP) {
            tips = Tips.showOnce(this, ui, preferences, "setup",
                new Tips.Tip(TIP_MODES, R.string.tip_modes_title, R.string.tip_modes_body),
                new Tips.Tip(TIP_VISIBILITY, R.string.tip_visibility_title, R.string.tip_visibility_body),
                new Tips.Tip(TIP_HANDS_FREE, R.string.tip_hands_free_title, R.string.tip_hands_free_body));
        } else if (screen == Screen.REHEARSAL && scene != null && position < scene.lines.size()) {
            tips = Tips.showOnce(this, ui, preferences, "rehearsal",
                new Tips.Tip(TIP_FLOW, R.string.tip_flow_title, R.string.tip_flow_body),
                new Tips.Tip(TIP_PREVIOUS, R.string.tip_previous_title, R.string.tip_previous_body),
                new Tips.Tip(TIP_NEXT, R.string.tip_next_title, R.string.tip_next_body));
        }
    }

    /** Shows the tour; it ends on the sample scene or on adding a first text, as the user picks. */
    private void showWalkthrough(String source) {
        if (tips != null) {
            tips.close();
        }
        walkthrough = Walkthrough.show(this, ui, preferences, source, ending -> {
            walkthrough = null;
            switch (ending) {
                case START -> show(Screen.READY);
                case SAMPLE -> openSample();
                case SKIPPED -> {
                    if (screen == Screen.SETUP || screen == Screen.REHEARSAL) {
                        showTipsOnce();
                    }
                }
            }
        });
    }

    /**
     * Like a video player, keeps the screen on while a rehearsal runs, so the phone does not
     * lock in the middle of a scene; it may sleep again once the scene ends or the user leaves.
     */
    private void keepScreenOnWhileRehearsing() {
        boolean rehearsing = screen == Screen.REHEARSAL && scene != null && position < scene.lines.size();
        if (rehearsing) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    @SuppressWarnings("deprecation")
    private static int[] systemInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets value = insets.getInsets(WindowInsets.Type.systemBars()
                | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout());
            return new int[] {value.left, value.top, value.right, value.bottom};
        }
        return new int[] {insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
            insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom()};
    }

    /** A top app bar with a navigation icon, an optional title and trailing actions. */
    private LinearLayout topBar(int navigationIcon, String title, Runnable navigate) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        bar.setMinimumHeight(ui.dp(60));
        if (navigationIcon != 0) {
            int description = navigationIcon == R.drawable.ic_close ? R.string.action_close : R.string.action_back;
            bar.addView(ui.iconButton(navigationIcon, getString(description), TEXT, 0, 48,
                view -> navigate.run()));
        }
        TextView label = ui.text(title == null ? "" : title, Type.TITLE, TEXT);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelParams.leftMargin = ui.dp(navigationIcon == 0 ? 12 : 4);
        bar.addView(label, labelParams);
        header.addView(bar, Ui.matchWidth());
        return bar;
    }

    private FrameLayout barAction(LinearLayout bar, int drawable, int description, View.OnClickListener action) {
        FrameLayout button = ui.iconButton(drawable, getString(description), TEXT_SECONDARY, 0, 48, action);
        bar.addView(button);
        return button;
    }

    private TextView pageTitle(String overline, String title, String subtitle) {
        if (overline != null) {
            content.addView(ui.text(overline, Type.OVERLINE, ACCENT), ui.spaced(12));
        }
        TextView heading = ui.text(title, Type.DISPLAY, TEXT);
        content.addView(heading, ui.spaced(overline == null ? 16 : 6));
        if (subtitle != null) {
            TextView detail = ui.text(subtitle, Type.BODY_LARGE, TEXT_SECONDARY);
            content.addView(detail, ui.spaced(8));
        }
        return heading;
    }

    private void sectionLabel(int label) {
        content.addView(ui.text(getString(label), Type.SUBTITLE, TEXT), ui.spaced(28));
    }

    private LinearLayout footerBar() {
        footer.setBackground(topBorder());
        footer.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12));
        return footer;
    }

    private LayerDrawable topBorder() {
        LayerDrawable surface = new LayerDrawable(new Drawable[] {
            new ColorDrawable(OUTLINE_SOFT), new ColorDrawable(SURFACE)
        });
        surface.setLayerInset(1, 0, ui.dp(1), 0, 0);
        return surface;
    }

    private LinearLayout horizontal() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private static LinearLayout.LayoutParams weighted(int leftMargin, Ui ui) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.leftMargin = ui.dp(leftMargin);
        return params;
    }

    // ---------------------------------------------------------------- Home tabs

    private void renderLibrary() {
        LinearLayout brand = horizontal();
        brand.setPadding(ui.dp(14), ui.dp(10), ui.dp(20), ui.dp(6));
        brand.addView(ui.icon(R.drawable.memo_mark, ACCENT, 38));
        TextView name = ui.text(getString(R.string.app_name), Type.SUBTITLE, TEXT);
        name.setTextSize(16);
        name.setTypeface(Ui.BOLD);
        brand.addView(name, weighted(4, ui));
        header.addView(brand, Ui.matchWidth());

        List<ScriptLibrary.Script> scripts = library.list();
        boolean resume = addResumeCard(scripts);
        if (scripts.isEmpty() && !resume) {
            renderEmptyLibrary();
            return;
        }

        LinearLayout ways = horizontal();
        ways.setGravity(Gravity.TOP);
        ways.addView(homeTile(R.drawable.ic_book, R.string.tab_ready, R.string.home_ready_short, true,
            view -> show(Screen.READY)), new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, -1, 1);
        second.leftMargin = ui.dp(12);
        ways.addView(homeTile(R.drawable.ic_add, R.string.home_add_short_title, R.string.home_add_short, false,
            view -> startNewText()), second);
        content.addView(ways, ui.spaced(resume ? 20 : 8));

        if (!scripts.isEmpty()) {
            content.addView(ui.text(getString(R.string.home_texts), Type.SUBTITLE, TEXT), ui.spaced(28));
            List<View> rows = new ArrayList<>();
            for (ScriptLibrary.Script entry : scripts) {
                rows.add(scriptRow(entry));
            }
            content.addView(ui.box(rows), ui.spaced(12));
        }
        if (preferences.getString(RESUME_PREFIX + "sample", null) == null) {
            content.addView(centered(ui.button(getString(R.string.sample_button), 0, Kind.TEXT,
                view -> openSample())), ui.spaced(8));
        }
    }

    private static LinearLayout centered(LinearLayout view) {
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private LinearLayout homeTile(int drawable, int title, int detail, boolean violet, View.OnClickListener action) {
        LinearLayout tile = ui.card(violet ? VIOLET_CONTAINER : SURFACE_HIGH, action);
        tile.setPadding(ui.dp(16), ui.dp(18), ui.dp(12), ui.dp(16));
        tile.setMinimumHeight(ui.dp(120));
        tile.addView(ui.icon(drawable, violet ? VIOLET : ACCENT, 28));
        tile.addView(ui.text(getString(title), Type.SUBTITLE, TEXT), ui.spaced(12));
        TextView more = ui.text(getString(detail), Type.BODY, violet ? Ui.VIOLET_TEXT : TEXT_SECONDARY);
        more.setTextSize(14);
        tile.addView(more, ui.spaced(1));
        return tile;
    }

    private static final String LAST_REHEARSED = "last_rehearsed";

    /** The text someone stopped in the middle of, to go on with one tap; false when there is none. */
    private boolean addResumeCard(List<ScriptLibrary.Script> scripts) {
        String id = preferences.getString(LAST_REHEARSED, null);
        String value = id == null ? null : preferences.getString(RESUME_PREFIX + id, null);
        if (value == null) {
            return false;
        }
        ScriptLibrary.Script entry = null;
        for (ScriptLibrary.Script script : scripts) {
            if (script.id.equals(id)) {
                entry = script;
            }
        }
        boolean sample = "sample".equals(id);
        if (entry == null && !sample) {
            return false;
        }
        org.json.JSONObject saved;
        try {
            saved = new org.json.JSONObject(value);
        } catch (org.json.JSONException error) {
            return false;
        }
        int line = saved.optInt("position") + 1;
        int total = Math.max(1, saved.optInt("total"));
        LinearLayout card = ui.card(ACCENT_CONTAINER, null);
        card.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20));
        card.addView(ui.text(getString(R.string.home_resume), Type.OVERLINE, ON_ACCENT_CONTAINER));
        TextView title = ui.serif(sample ? getString(R.string.sample_title) : entry.title, 28, TEXT);
        title.setTypeface(Ui.SERIF_MEDIUM);
        title.setLineSpacing(0, 1.05f);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title, ui.spaced(2));
        List<String> where = new ArrayList<>();
        if (!saved.optString("title").isEmpty()) {
            where.add(saved.optString("title"));
        }
        boolean roles = sample || entry.category.hasRoles();
        if (roles && !saved.optString("role").isEmpty() && !"LISTEN".equals(saved.optString("mode"))) {
            where.add(getString(R.string.home_resume_role, properName(saved.optString("role"))));
        }
        where.add(getString(roles ? R.string.home_resume_lines : R.string.line_progress, line, total));
        card.addView(ui.text(TextUtils.join(" · ", where), Type.BODY, ON_ACCENT_CONTAINER), ui.spaced(4));
        LinearLayout progress = ui.progress(line, total);
        LinearLayout.LayoutParams bar = new LinearLayout.LayoutParams(-1, ui.dp(6));
        bar.topMargin = ui.dp(14);
        card.addView(progress, bar);
        ScriptLibrary.Script target = entry;
        LinearLayout go = ui.button(getString(R.string.next_line), R.drawable.ic_play, Kind.PRIMARY, view -> {
            if (target == null) {
                openSample();
            } else {
                openSavedScript(target);
            }
            continueSaved();
        });
        go.setMinimumHeight(ui.dp(56));
        card.addView(go, ui.spaced(16));
        content.addView(card, ui.spaced(4));
        return true;
    }

    /** ECE → Ece, by the rules of the open text's language. */
    private String properName(String name) {
        return RoleNames.proper(name, language.locale);
    }

    private LinearLayout scriptRow(ScriptLibrary.Script entry) {
        LinearLayout row = horizontal();
        row.setMinimumHeight(ui.dp(66));
        row.setPadding(ui.dp(18), ui.dp(11), ui.dp(4), ui.dp(11));
        row.setBackground(ui.ripple(null, 0x1FFFFFFF));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = ui.serif(entry.title.isEmpty() ? getString(R.string.imported_title) : entry.title, 19, TEXT);
        name.setTypeface(Ui.SERIF_MEDIUM);
        name.setLineSpacing(0, 1.05f);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name);
        TextView meta = ui.text(scriptSummary(entry), Type.BODY, TEXT_SECONDARY);
        meta.setTextSize(14);
        meta.setMaxLines(2);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(meta, ui.spaced(2));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout more = ui.iconButton(R.drawable.ic_more,
            getString(R.string.text_actions, entry.title), TEXT_SECONDARY, 0, 44, null);
        more.setOnClickListener(view -> showScriptMenu(view, entry));
        row.addView(more);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(view -> openSavedScript(entry));
        row.setOnLongClickListener(view -> {
            showScriptMenu(more, entry);
            return true;
        });
        return row;
    }

    private void showScriptMenu(View anchor, ScriptLibrary.Script entry) {
        PopupMenu menu = new PopupMenu(this, anchor, Gravity.END);
        menu.getMenu().add(0, 1, 0, R.string.action_practice);
        menu.getMenu().add(0, 2, 1, R.string.edit_scene);
        menu.getMenu().add(0, 3, 2, R.string.action_delete);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1 -> openSavedScript(entry);
                case 2 -> {
                    category = entry.category;
                    language = entry.language;
                    openEditor(entry.id, entry.title, entry.text);
                }
                case 3 -> confirmDelete(entry);
                default -> {
                    return false;
                }
            }
            return true;
        });
        menu.show();
    }

    private String scriptSummary(ScriptLibrary.Script entry) {
        List<String> parts = new ArrayList<>();
        if (entry.id.startsWith(Ensemble.LOCAL_PREFIX)) {
            parts.add(getString(R.string.ensemble_title));
        } else if (!entry.category.hasRoles()) {
            parts.add(getString(categoryTitle(entry.category)));
        }
        if (entry.language != interfaceLanguage()) {
            parts.add(getString(entry.language.label));
        }
        ReadyTexts.Play play = ReadyTexts.playOf(this, entry.id);
        if (play != null) {
            // A whole play is long to read through just for its counts.
            parts.add(ReadyScreens.credit(play.author));
        } else {
            Scene parsed = parsedForSummary(entry);
            parts.add(getResources().getQuantityString(entry.category.hasRoles() ? R.plurals.line_count
                : R.plurals.part_count, parsed.lines.size(), parsed.lines.size()));
        }
        String savedRole = entry.category.hasRoles() ? preferences.getString(ROLE_PREFIX + entry.id, null) : null;
        if (savedRole != null) {
            parts.add(getString(R.string.home_resume_role, RoleNames.proper(savedRole, entry.language.locale)));
        }
        return TextUtils.join(" · ", parts);
    }

    private Scene parsedForSummary(ScriptLibrary.Script entry) {
        String key = entry.id + ':' + entry.category.name() + ':' + entry.text.length() + ':' + entry.text.hashCode();
        Scene parsed = parsedCache.get(key);
        if (parsed == null) {
            parsed = entry.category.parse(entry.text, getString(R.string.solo_role));
            if (parsedCache.size() > 32) {
                parsedCache.clear();
            }
            parsedCache.put(key, parsed);
        }
        return parsed;
    }

    private void openSample() {
        category = TextCategory.ROLE_REHEARSAL;
        openSavedScript(new ScriptLibrary.Script(null, getString(R.string.sample_title),
            getString(R.string.sample_script), TextCategory.ROLE_REHEARSAL, interfaceLanguage()));
        if (fullScene != null) {
            studio.installSample(fullScene, language);
            render();
        }
    }

    private void renderEmptyLibrary() {
        TextView title = ui.text(getString(R.string.home_first_title), Type.DISPLAY, TEXT);
        title.setTextSize(38);
        title.setLetterSpacing(-0.02f);
        title.setLineSpacing(0, 0.98f);
        content.addView(title, ui.spaced(28));

        LinearLayout readyCard = ui.card(ACCENT, view -> show(Screen.READY));
        readyCard.setPadding(ui.dp(16), ui.dp(20), ui.dp(16), ui.dp(16));
        readyCard.addView(homeHeading(R.drawable.ic_book, R.string.home_ready_title, R.string.home_ready_detail,
            Ui.ON_ACCENT, Ui.ON_ACCENT, Ui.ON_ACCENT), Ui.matchWidth());
        readyCard.addView(ready.kindTiles(0xFFFFC6AE, Ui.ON_ACCENT), ui.spaced(16));
        content.addView(readyCard, ui.spaced(32));

        LinearLayout own = ui.card(SURFACE_HIGH, view -> startNewText());
        own.setPadding(ui.dp(16), ui.dp(18), ui.dp(16), ui.dp(18));
        own.addView(homeHeading(R.drawable.ic_add, R.string.home_add_title, R.string.home_add_detail, ACCENT, TEXT,
            TEXT_SECONDARY), Ui.matchWidth());
        content.addView(own, ui.spaced(14));
        if (Ensemble.available(this)) {
            LinearLayout join = ui.card(SURFACE_HIGH, view -> openEnsemble());
            join.setPadding(ui.dp(16), ui.dp(18), ui.dp(16), ui.dp(18));
            join.addView(homeHeading(R.drawable.ic_people, R.string.home_join_title, R.string.home_join_detail, ACCENT,
                TEXT, TEXT_SECONDARY), Ui.matchWidth());
            content.addView(join, ui.spaced(10));
        }
        content.addView(centered(ui.button(getString(R.string.home_sample), 0, Kind.TEXT, view -> openSample())),
            ui.spaced(12));
    }

    /** An icon, a name with a detail, and an arrow, for the large cards of the first screen. */
    private LinearLayout homeHeading(int drawable, int title, int detail, int iconColor, int color, int detailColor) {
        LinearLayout row = horizontal();
        LinearLayout.LayoutParams glyph = new LinearLayout.LayoutParams(ui.dp(30), ui.dp(30));
        glyph.leftMargin = ui.dp(4);
        row.addView(ui.icon(drawable, iconColor, 30), glyph);
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = ui.text(getString(title), Type.TITLE, color);
        name.setTextSize(19);
        labels.addView(name);
        labels.addView(ui.text(getString(detail), Type.BODY, detailColor), ui.spaced(1));
        row.addView(labels, weighted(14, ui));
        row.addView(ui.icon(R.drawable.ic_chevron_right, color, 24));
        return row;
    }

    /** Adds a text: how it comes in is asked first, what kind it is follows from what was read. */
    private void startNewText() {
        category = TextCategory.ROLE_REHEARSAL;
        language = interfaceLanguage();
        show(Screen.SOURCE);
    }

    /** Adds a text with characters to share with the cast: paste, type or import it. */
    private void startTextForEnsemble() {
        category = TextCategory.ROLE_REHEARSAL;
        shareAfterSave = true;
        show(Screen.SOURCE);
    }

    @SuppressWarnings("deprecation")
    private void shareWithEnsemble(String id) {
        startActivityForResult(new Intent(this, EnsembleActivity.class)
            .putExtra(EnsembleActivity.EXTRA_SHARE_SCRIPT, id), ENSEMBLE);
    }

    /** Settings: the ensemble identity, Google or email linking and sign-in, name, sign-out and deletion. */
    private void renderEnsembleAccount() {
        if (!Ensemble.available(this)) {
            return;
        }
        Ensemble ensemble = new Ensemble(this);
        EnsembleAccount.Listener redraw = new EnsembleAccount.Listener() {
            @Override
            public void busy() {}

            @Override
            public void changed(Ensemble.Connection connection) {
                if (onProfile() && !isDestroyed()) {
                    render();
                }
            }
        };
        content.addView(ui.text(EnsembleAccount.status(this, ensemble), Type.BODY, TEXT_SECONDARY), ui.spaced(8));
        LinearLayout account = ui.card(SURFACE, null);
        account.setPadding(0, ui.dp(4), 0, ui.dp(4));
        if (ensemble.user() == null) {
            account.addView(ui.listRow(R.drawable.ic_people, getString(R.string.ensemble_title),
                getString(R.string.ensemble_home_detail), view -> openEnsemble()), Ui.matchWidth());
            account.addView(ui.divider(0));
            account.addView(ui.listRow(R.drawable.ic_person, getString(R.string.ensemble_sign_in),
                getString(R.string.ensemble_returning), view -> EnsembleAccount.connectGoogle(this, ensemble, redraw)),
                Ui.matchWidth());
            account.addView(ui.divider(0));
            account.addView(ui.listRow(R.drawable.ic_mail, getString(R.string.email_sign_in_title),
                getString(R.string.email_sign_in_detail), view -> EnsembleAccount.connectEmail(this, ensemble, redraw)),
                Ui.matchWidth());
        } else {
            String name = ensemble.name();
            account.addView(ui.listRow(R.drawable.ic_person, getString(R.string.ensemble_rename),
                name.isEmpty() ? getString(R.string.ensemble_unnamed) : name,
                view -> EnsembleAccount.askName(this, ensemble, redraw)), Ui.matchWidth());
            account.addView(ui.divider(0));
            if (ensemble.linked()) {
                if (ensemble.emailUnverified()) {
                    account.addView(ui.listRow(R.drawable.ic_mail, getString(R.string.email_verify),
                        getString(R.string.email_verify_detail, ensemble.user().getEmail()),
                        view -> EnsembleAccount.verifyEmail(this, ensemble, redraw)), Ui.matchWidth());
                    account.addView(ui.divider(0));
                }
                account.addView(ui.listRow(R.drawable.ic_close, getString(R.string.ensemble_sign_out),
                    ensemble.user().getEmail(), view -> EnsembleAccount.confirmSignOut(this, ensemble, redraw)),
                    Ui.matchWidth());
            } else {
                account.addView(ui.listRow(R.drawable.ic_people, getString(R.string.ensemble_link),
                    getString(R.string.ensemble_link_detail), view -> EnsembleAccount.connectGoogle(this, ensemble, redraw)),
                    Ui.matchWidth());
                account.addView(ui.divider(0));
                account.addView(ui.listRow(R.drawable.ic_mail, getString(R.string.email_link),
                    getString(R.string.email_link_detail), view -> EnsembleAccount.connectEmail(this, ensemble, redraw)),
                    Ui.matchWidth());
            }
            account.addView(ui.divider(0));
            account.addView(ui.listRow(R.drawable.ic_delete, getString(R.string.account_delete),
                getString(R.string.account_delete_detail), view -> EnsembleAccount.confirmDelete(this, ensemble, redraw)),
                Ui.matchWidth());
        }
        content.addView(account, ui.spaced(10));
    }

    @SuppressWarnings("deprecation")
    private void openEnsemble() {
        startActivityForResult(new Intent(this, EnsembleActivity.class), ENSEMBLE);
    }

    /** Opens the ensemble screen on one group, as back does from a text opened there. */
    @SuppressWarnings("deprecation")
    private void openEnsemble(String productionId) {
        startActivityForResult(new Intent(this, EnsembleActivity.class)
            .putExtra(EnsembleActivity.EXTRA_OPEN, productionId), ENSEMBLE);
    }

    /**
     * Opens the local copy of a shared text, starting with the actor's first role and, when one was
     * picked in the group, in that scene.
     */
    private void openEnsembleCopy(String id, String ensembleRole, int section) {
        if (id == null) {
            return;
        }
        // The ensemble screen has just synced; read the recordings again.
        castRecordings = null;
        for (ScriptLibrary.Script entry : library.list()) {
            if (entry.id.equals(id)) {
                if (ensembleRole != null) {
                    role = ensembleRole;
                    preferences.edit().putString(ROLE_PREFIX + id, ensembleRole).apply();
                }
                openSavedScript(entry);
                ensembleReturn = id.substring(Ensemble.LOCAL_PREFIX.length());
                if (fullScene != null && section >= 0 && section < fullScene.sections.size()) {
                    selectSection(section);
                }
                return;
            }
        }
    }

    private void feature(LinearLayout parent, int drawable, int title, int description) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, ui.dp(11), 0, ui.dp(11));
        row.addView(ui.icon(drawable, VIOLET, 28));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(ui.text(getString(title), Type.SUBTITLE, TEXT));
        labels.addView(ui.text(getString(description), Type.BODY, TEXT_SECONDARY), ui.spaced(2));
        row.addView(labels, weighted(16, ui));
        parent.addView(row, Ui.matchWidth());
    }

    // ---------------------------------------------------------------- Settings

    private void loadVoices() {
        Set<Voice> voices = speech.getVoices();
        if (voices != null) {
            for (Voice voice : voices) {
                Set<String> features = voice.getFeatures();
                if (voice.getLocale() != null
                    && (features == null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) {
                    installedVoices.add(voice);
                }
            }
        }
        Collections.sort(installedVoices, (first, second) -> first.getName().compareTo(second.getName()));
    }

    /** Offline voices for a language, in a stable order that the settings numbering follows. */
    private List<Voice> offlineVoices(ScriptLanguage target) {
        List<Voice> voices = new ArrayList<>();
        for (Voice voice : installedVoices) {
            if (target.code.equals(voice.getLocale().getLanguage()) && !voice.isNetworkConnectionRequired()) {
                voices.add(voice);
            }
        }
        return voices;
    }

    /** Character voices for a language: offline voices first, then online ones. */
    private List<Voice> castVoices(ScriptLanguage target) {
        List<Voice> voices = offlineVoices(target);
        for (Voice voice : installedVoices) {
            if (target.code.equals(voice.getLocale().getLanguage()) && voice.isNetworkConnectionRequired()) {
                voices.add(voice);
            }
        }
        return voices;
    }

    private List<Voice> castVoices() {
        return castVoices(language);
    }

    /** Turkish keeps the original key so earlier choices survive. */
    private static String voiceKey(ScriptLanguage target) {
        return target == ScriptLanguage.TURKISH ? VOICE_PREFERENCE : VOICE_PREFERENCE + "_" + target.code;
    }

    private int selectedVoiceIndex(ScriptLanguage target) {
        String name = preferences.getString(voiceKey(target), "");
        List<Voice> voices = offlineVoices(target);
        for (int i = 0; i < voices.size(); i++) {
            if (voices.get(i).getName().equals(name)) {
                return i + 1;
            }
        }
        return 0;
    }

    private boolean deviceVoiceAvailable(ScriptLanguage target) {
        return speechState == SpeechState.READY
            && speech.isLanguageAvailable(target.locale) >= TextToSpeech.LANG_AVAILABLE;
    }

    /** The interface language mapped to a text language. */
    @SuppressWarnings("deprecation")
    private ScriptLanguage interfaceLanguage() {
        return ScriptLanguage.forLocale(getResources().getConfiguration().locale);
    }

    /** The profile: Premium, then short boxes; the longer settings open on their own screens. */
    private void renderSettings() {
        content.addView(ui.text(getString(R.string.tab_profile), Type.DISPLAY, TEXT), ui.spaced(8));
        Ensemble ensemble = Ensemble.available(this) ? new Ensemble(this) : null;
        boolean signedIn = ensemble != null && ensemble.user() != null;
        if (signedIn && !ensemble.name().isEmpty()) {
            content.addView(ui.text(ensemble.name(), Type.BODY_LARGE, TEXT_SECONDARY), ui.spaced(2));
        }

        LinearLayout premiumCard = ui.card(VIOLET_CONTAINER, view -> openPremium());
        premiumCard.setOrientation(LinearLayout.HORIZONTAL);
        premiumCard.setGravity(Gravity.CENTER_VERTICAL);
        premiumCard.setPadding(ui.dp(20), ui.dp(18), ui.dp(16), ui.dp(18));
        premiumCard.addView(ui.icon(R.drawable.ic_star, VIOLET, 24));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(ui.text(getString(premium() ? R.string.premium_active_title : R.string.profile_premium),
            Type.SUBTITLE, TEXT));
        labels.addView(ui.text(getString(premium() ? R.string.premium_active_description
            : R.string.profile_premium_detail), Type.BODY, VIOLET_TEXT), ui.spaced(2));
        premiumCard.addView(labels, weighted(16, ui));
        premiumCard.addView(ui.icon(R.drawable.ic_chevron_right, VIOLET, 22));
        content.addView(premiumCard, ui.spaced(16));

        sectionLabel(R.string.settings_tab);
        Engine engine = voiceEngine();
        content.addView(ui.box(List.of(
            ui.listRow(R.drawable.ic_volume, getString(R.string.profile_voice),
                getString(!premium() || engine == Engine.DEVICE ? R.string.voice_engine_device
                    : engine == Engine.AI ? R.string.ai_voice_title : R.string.studio_title),
                view -> show(Screen.VOICE_SETTINGS)),
            ui.listRow(R.drawable.ic_translate, getString(R.string.language_title),
                getString(AppLanguage.current(this).label), view -> showLanguageOptions()))), ui.spaced(12));

        List<View> mine = new ArrayList<>();
        if (ensemble != null) {
            boolean linked = signedIn && ensemble.linked();
            mine.add(ui.listRow(R.drawable.ic_person,
                getString(linked ? R.string.profile_account : R.string.profile_account_link),
                linked ? ensemble.user().getEmail() : getString(R.string.profile_account_detail),
                view -> show(Screen.ACCOUNT)));
        }
        int count = library.list().size();
        mine.add(ui.listRow(R.drawable.ic_file, getString(R.string.profile_backup),
            getResources().getQuantityString(R.plurals.library_count, count, count), view -> showBackup(count)));
        content.addView(ui.box(mine), ui.spaced(14));

        content.addView(ui.box(List.of(
            ui.listRow(R.drawable.ic_eye, getString(R.string.walkthrough_title),
                getString(R.string.profile_tour_detail), view -> {
                    // The tour turns the tips of each screen back on, too.
                    Tips.setAllOff(preferences, false);
                    showWalkthrough("settings");
                }),
            ui.listRow(R.drawable.ic_feedback, getString(R.string.feedback_title), null,
                view -> Feedback.send(this, appVersion())),
            ui.listRow(R.drawable.ic_info, getString(R.string.settings_about),
                getString(R.string.profile_about_detail), view -> showAbout()))), ui.spaced(14));
    }

    private void showBackup(int count) {
        Sheet sheet = new Sheet(this, ui, getString(R.string.profile_backup), null);
        sheet.body.addView(ui.text(getString(R.string.backup_description), Type.BODY, TEXT_SECONDARY));
        sheet.body.addView(new View(this), new LinearLayout.LayoutParams(1, ui.dp(14)));
        addSheetRow(sheet, ui.listRow(R.drawable.ic_file, getString(R.string.backup_export),
            getResources().getQuantityString(R.plurals.library_count, count, count), view -> {
                sheet.dismiss();
                startBackupExport();
            }));
        addSheetRow(sheet, ui.listRow(R.drawable.ic_texts, getString(R.string.backup_import),
            getString(R.string.backup_import_detail), view -> {
                sheet.dismiss();
                startBackupImport();
            }));
        sheet.show();
    }

    private void showAbout() {
        Sheet sheet = new Sheet(this, ui, getString(R.string.app_name), null);
        sheet.body.addView(ui.text(getString(R.string.settings_version) + " " + appVersion(), Type.BODY,
            TEXT_SECONDARY));
        sheet.body.addView(new View(this), new LinearLayout.LayoutParams(1, ui.dp(14)));
        addSheetRow(sheet, ui.listRow(R.drawable.ic_star, getString(R.string.rate_title),
            getString(R.string.rate_detail), view -> {
                sheet.dismiss();
                markReviewAsked();
                Feedback.rate(this);
            }));
        addSheetRow(sheet, ui.listRow(R.drawable.ic_book, getString(R.string.licenses_title),
            getString(R.string.licenses_value), view -> {
                sheet.dismiss();
                showLicenses();
            }));
        sheet.show();
    }

    private void addSheetRow(Sheet sheet, LinearLayout row) {
        sheet.body.addView(ui.divider(0));
        row.setPadding(0, ui.dp(12), 0, ui.dp(12));
        sheet.body.addView(row, Ui.matchWidth());
    }

    /** Which device voice reads each language, and the AI voice. */
    private void renderVoiceSettings() {
        topBar(R.drawable.ic_back, getString(R.string.profile_voice), this::goBack);
        TextView explanation = ui.text(getString(R.string.voice_settings_description), Type.BODY, TEXT_SECONDARY);
        content.addView(explanation, ui.spaced(8));
        LinearLayout voice = ui.card(SURFACE, null);
        voice.setPadding(0, ui.dp(4), 0, ui.dp(4));
        if (settingsLanguage == null) {
            settingsLanguage = interfaceLanguage();
        }
        voice.addView(ui.listRow(R.drawable.ic_translate, getString(R.string.voice_language),
            getString(settingsLanguage.label), view -> chooseLanguage(settingsLanguage, picked -> {
                settingsLanguage = picked;
                render();
            })), Ui.matchWidth());
        voice.addView(ui.divider(0));
        if (!deviceVoiceAvailable(settingsLanguage)) {
            voice.addView(ui.listRow(R.drawable.ic_volume, getString(R.string.voice_settings),
                getString(speechState == SpeechState.LOADING ? R.string.speech_loading : R.string.speech_unavailable),
                null), Ui.matchWidth());
        } else {
            int selected = selectedVoiceIndex(settingsLanguage);
            String current = selected == 0 ? getString(R.string.voice_default)
                : getString(R.string.voice_option, selected);
            if (offlineVoices(settingsLanguage).isEmpty()) {
                voice.addView(ui.listRow(R.drawable.ic_volume, getString(R.string.voice_choose),
                    current + "\n" + getString(R.string.voice_no_alternatives), null), Ui.matchWidth());
            } else {
                voice.addView(ui.listRow(R.drawable.ic_volume, getString(R.string.voice_choose), current,
                    view -> showVoiceOptions()), Ui.matchWidth());
            }
            voice.addView(ui.divider(0));
            voice.addView(ui.listRow(R.drawable.ic_play, getString(R.string.voice_preview),
                settingsLanguage.sample, view -> previewVoice()), Ui.matchWidth());
        }
        content.addView(voice, ui.spaced(12));

        renderAiVoiceSettings();
    }

    private void renderAccount() {
        topBar(R.drawable.ic_back, getString(R.string.profile_account), this::goBack);
        renderEnsembleAccount();
    }

    /** The profile and the screens opened from it show the state of voices, billing and the account. */
    private boolean onProfile() {
        return screen == Screen.SETTINGS || screen == Screen.VOICE_SETTINGS || screen == Screen.ACCOUNT;
    }
    @SuppressWarnings("deprecation")
    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException error) {
            return "";
        }
    }

    private void previewVoice() {
        cancelSpeech();
        VoiceCast.apply(speech, null, castVoices(settingsLanguage), defaultVoice(settingsLanguage),
            settingsLanguage.locale);
        activePreview = "preview-" + ++utteranceNumber;
        if (speech.speak(settingsLanguage.sample, TextToSpeech.QUEUE_FLUSH,
            null, activePreview) != TextToSpeech.SUCCESS) {
            activePreview = null;
            notifyUser(R.string.speech_failed);
        }
    }

    private interface LanguagePick {
        void picked(ScriptLanguage value);
    }

    private void chooseLanguage(ScriptLanguage current, LanguagePick pick) {
        ScriptLanguage[] options = ScriptLanguage.values();
        String[] labels = new String[options.length];
        for (int i = 0; i < options.length; i++) {
            labels[i] = getString(options[i].label);
        }
        new AlertDialog.Builder(this).setTitle(R.string.text_language)
            .setSingleChoiceItems(labels, current.ordinal(), (dialog, index) -> {
                dialog.dismiss();
                if (options[index] != current) {
                    pick.picked(options[index]);
                }
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void showLanguageOptions() {
        AppLanguage[] available = AppLanguage.values();
        String[] labels = new String[available.length];
        for (int i = 0; i < available.length; i++) {
            labels[i] = getString(available[i].label);
        }
        new AlertDialog.Builder(this).setTitle(R.string.language_title)
            .setSingleChoiceItems(labels, AppLanguage.current(this).ordinal(), (dialog, index) -> {
                dialog.dismiss();
                available[index].apply(this);
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void showVoiceOptions() {
        ScriptLanguage target = settingsLanguage;
        List<Voice> voices = offlineVoices(target);
        String[] labels = new String[voices.size() + 1];
        labels[0] = getString(R.string.voice_default);
        for (int i = 0; i < voices.size(); i++) {
            labels[i + 1] = getString(R.string.voice_option, i + 1);
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.voice_choose)
            .setSingleChoiceItems(labels, selectedVoiceIndex(target), (dialog, choice) -> {
                cancelSpeech();
                if (choice == 0) {
                    if (speech.setLanguage(target.locale) < TextToSpeech.LANG_AVAILABLE) {
                        notifyUser(R.string.voice_change_failed);
                        return;
                    }
                    preferences.edit().remove(voiceKey(target)).apply();
                } else {
                    Voice voice = voices.get(choice - 1);
                    if (speech.setVoice(voice) != TextToSpeech.SUCCESS) {
                        notifyUser(R.string.voice_change_failed);
                        return;
                    }
                    preferences.edit().putString(voiceKey(target), voice.getName()).apply();
                }
                dialog.dismiss();
                render();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    // ---------------------------------------------------------------- New text flow

    private void renderSource() {
        topBar(R.drawable.ic_close, null, this::goBack);
        pageTitle(null, getString(R.string.choose_text_source), getString(R.string.add_text_detail));
        if (importing) {
            renderImporting();
            return;
        }
        LinearLayout main = horizontal();
        sourceTile(main, R.drawable.ic_pdf, R.string.add_pdf, R.string.add_pdf_detail, view -> openImportPicker(true));
        sourceTile(main, R.drawable.ic_photo_camera, R.string.add_photo, R.string.add_photo_detail,
            view -> choosePhotoSource());
        content.addView(main, ui.spaced(22));
        content.addView(ui.box(List.of(
            ui.listRow(R.drawable.ic_paste, getString(R.string.add_paste), getString(R.string.add_paste_detail),
                view -> pasteFromClipboard()),
            ui.listRow(R.drawable.ic_file, getString(R.string.add_file), getString(R.string.add_file_detail),
                view -> openImportPicker(false)),
            ui.listRow(R.drawable.ic_edit, getString(R.string.add_write), getString(R.string.add_write_detail),
                view -> writeNewText()))), ui.spaced(12));
        if (shareAfterSave) {
            return;
        }
        LinearLayout card = ui.card(VIOLET_CONTAINER, null);
        card.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
        card.addView(ui.text(getString(R.string.add_no_text), Type.TITLE, TEXT));
        card.addView(ui.text(getString(R.string.add_no_text_detail), Type.BODY, Ui.VIOLET_TEXT), ui.spaced(2));
        card.addView(ready.kindTiles(VIOLET, Ui.ON_VIOLET), ui.spaced(14));
        content.addView(card, ui.spaced(20));
    }

    private void sourceTile(LinearLayout row, int drawable, int title, int detail, View.OnClickListener action) {
        LinearLayout tile = ui.card(ACCENT_CONTAINER, action);
        tile.setPadding(ui.dp(18), ui.dp(18), ui.dp(14), ui.dp(18));
        tile.setMinimumHeight(ui.dp(132));
        tile.addView(ui.icon(drawable, ACCENT, 32));
        tile.addView(ui.text(getString(title), Type.TITLE, TEXT), ui.spaced(16));
        tile.addView(ui.text(getString(detail), Type.BODY, ON_ACCENT_CONTAINER), ui.spaced(2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.leftMargin = row.getChildCount() > 0 ? ui.dp(12) : 0;
        row.addView(tile, params);
    }

    private void renderImporting() {
        LinearLayout loading = ui.card(SURFACE, null);
        loading.setPadding(ui.dp(18), ui.dp(20), ui.dp(18), ui.dp(20));
        LinearLayout status = horizontal();
        status.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        status.addView(spinner, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
        TextView label = ui.text(importStatus == null ? getString(R.string.importing) : importStatus,
            Type.SUBTITLE, TEXT);
        importLabel = label;
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.addView(label, weighted(16, ui));
        loading.addView(status, Ui.matchWidth());
        // Reading scanned pages and tidying them can take minutes: a bar shows how far it is.
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(SURFACE_HIGHEST));
        bar.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        bar.setIndeterminate(importFraction < 0);
        bar.setProgress(Math.round(Math.max(0, importFraction) * 1000));
        importBar = bar;
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            ui.dp(6));
        barParams.topMargin = ui.dp(16);
        loading.addView(bar, barParams);
        content.addView(loading, ui.spaced(24));
        if (!importCancelled) {
            LinearLayout cancel = ui.button(getString(android.R.string.cancel), R.drawable.ic_close,
                Kind.TEXT, view -> cancelImport());
            content.addView(cancel, ui.wrapSpaced(8));
        }
    }

    // ---------------------------------------------------------------- Photo import

    private void choosePhotoSource() {
        String[] choices = {getString(R.string.photo_take), getString(R.string.photo_pick)};
        new AlertDialog.Builder(this)
            .setTitle(R.string.create_import_photo)
            .setItems(choices, (dialog, which) -> {
                if (which == 0) {
                    takenPhotos.clear();
                    clearPhotoFolder();
                    takePhoto();
                } else {
                    openPhotoPicker();
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    @SuppressWarnings("deprecation")
    private void openPhotoPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, IMPORT_PHOTOS);
        } catch (ActivityNotFoundException error) {
            notifyUser(R.string.photo_import_failed);
        }
    }

    /** The camera permission is declared for video practice, so the camera app needs it granted. */
    private void takePhoto() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.CAMERA}, REQUEST_CAMERA);
            return;
        }
        File folder = new File(getCacheDir(), "photos");
        if (!folder.isDirectory() && !folder.mkdirs()) {
            notifyUser(R.string.photo_import_failed);
            return;
        }
        File file = new File(folder, "page-" + (takenPhotos.size() + 1) + "-" + System.currentTimeMillis() + ".jpg");
        Uri target = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".photos", file);
        Intent intent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
            .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, target)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(android.content.ClipData.newRawUri("", target));
        pendingPhoto = target;
        try {
            startActivityForResult(intent, TAKE_PHOTO);
        } catch (ActivityNotFoundException error) {
            pendingPhoto = null;
            notifyUser(R.string.photo_camera_missing);
        }
    }

    private void askForMorePhotos() {
        int count = takenPhotos.size();
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
            .setTitle(getResources().getQuantityString(R.plurals.photo_taken, count, count))
            .setMessage(R.string.photo_more_message)
            .setPositiveButton(R.string.photo_read, (dialog, which) ->
                startPhotoImport(new ArrayList<>(takenPhotos), true))
            .setNegativeButton(android.R.string.cancel, (dialog, which) -> {
                takenPhotos.clear();
                clearPhotoFolder();
            })
            .setCancelable(false);
        if (count < PhotoOcr.MAX_PHOTOS) {
            builder.setNeutralButton(R.string.photo_more, (dialog, which) -> takePhoto());
        }
        builder.show();
    }

    private void startPhotoImport(List<Uri> photos, boolean taken) {
        importReview = new OcrReview(getApplicationContext());
        String title = getString(R.string.photo_title);
        takenPhotos.clear();
        importing = true;
        importStatus = null;
        importFraction = -1;
        importCancelled = false;
        if (screen != Screen.SOURCE) {
            show(Screen.SOURCE);
        } else {
            render();
        }
        runImport(R.string.photo_import_failed, () -> {
            try {
                ScriptImport.Result result = ScriptImport.readPhotos(getApplicationContext(), photos, title,
                    MAX_SCRIPT_LENGTH, importProgress(R.string.importing_photo), this::isImportStopped,
                    importReview);
                deliverImport(result, null);
            } finally {
                if (taken) {
                    clearPhotoFolder();
                }
            }
        });
    }

    private void clearPhotoFolder() {
        File[] files = new File(getCacheDir(), "photos").listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
    }

    private int categoryTitle(TextCategory selected) {
        return switch (selected) {
            case ROLE_REHEARSAL -> R.string.category_role;
            case SPEECH -> R.string.category_speech;
            case POEM_OR_MONOLOGUE -> R.string.category_poem;
        };
    }

    private void pasteFromClipboard() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
        CharSequence value = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).coerceToText(this);
        if (value == null || value.toString().trim().isEmpty()) {
            notifyUser(R.string.empty_clipboard);
            return;
        }
        if (value.length() > MAX_SCRIPT_LENGTH) {
            notifyUser(R.string.import_too_long);
            return;
        }
        String text = value.toString().trim();
        clearImportNotes();
        openNewText("", text, NewText.kind(text));
    }

    private void writeNewText() {
        clearImportNotes();
        category = TextCategory.ROLE_REHEARSAL;
        openEditor(null, "", "");
    }

    private void clearImportNotes() {
        remainingPages = null;
        reviewItems = Collections.emptyList();
        newTextNotice = "";
        nameTidied = false;
    }

    // ---- A new text: your role and its name ----

    private void renderNewText() {
        topBar(R.drawable.ic_close, null, this::leaveNewText);
        boolean roles = category.hasRoles();
        int lines = fullScene.lines.size();
        if (roles && fullScene.roles.isEmpty()) {
            pageTitle(null, getString(R.string.new_text_title), getString(R.string.invalid_scene));
        } else if (roles) {
            pageTitle(null, getString(R.string.role_question), getString(R.string.found_roles,
                getResources().getQuantityString(R.plurals.line_count, lines, lines),
                getResources().getQuantityString(R.plurals.role_count, fullScene.roles.size(), fullScene.roles.size())));
            Map<String, Integer> counts = new java.util.HashMap<>();
            for (Scene.Line line : fullScene.lines) {
                counts.merge(line.role, 1, Integer::sum);
            }
            for (int i = 0; i < fullScene.roles.size(); i++) {
                String name = fullScene.roles.get(i);
                int count = counts.getOrDefault(name, 0);
                content.addView(ui.pickCard(RoleNames.proper(name, language.locale),
                    getResources().getQuantityString(R.plurals.line_count, count, count), name.equals(role), false,
                    view -> {
                        keepNewName();
                        role = name;
                        render();
                    }), ui.spaced(i == 0 ? 20 : 10));
            }
        } else {
            pageTitle(null, getString(R.string.new_text_title), getString(R.string.found_parts,
                getResources().getQuantityString(R.plurals.part_count, lines, lines)));
        }

        content.addView(ui.text(getString(R.string.new_text_name), Type.SUBTITLE, TEXT), ui.spaced(26));
        titleField = field(R.string.script_title_hint, scriptTitle,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, MAX_TITLE_LENGTH);
        titleField.setSingleLine(true);
        content.addView(titleField, ui.spaced(10));
        if (nameTidied) {
            content.addView(ui.text(getString(R.string.new_text_tidied), Type.CAPTION, TEXT_SECONDARY), ui.spaced(6));
        }

        if (!newTextNotice.isEmpty()) {
            LinearLayout notice = ui.card(SURFACE, null);
            notice.addView(ui.text(newTextNotice, Type.BODY, TEXT_SECONDARY), Ui.matchWidth());
            content.addView(notice, ui.spaced(18));
        }
        addImportChecks();

        List<View> rows = new ArrayList<>();
        rows.add(ui.listRow(R.drawable.ic_edit, getString(R.string.new_text_wrong),
            getString(R.string.new_text_wrong_detail), view -> editNewText()));
        rows.add(ui.listRow(R.drawable.ic_quote, getString(roles ? R.string.kind_scene
            : category == TextCategory.SPEECH ? R.string.kind_speech : R.string.kind_poem),
            getString(R.string.kind_change), view -> chooseKind()));
        rows.add(ui.valueRow(R.drawable.ic_translate, getString(R.string.text_language), getString(language.label),
            view -> chooseLanguage(language, picked -> {
                keepNewName();
                language = picked;
                languagePicked = true;
                render();
            })));
        content.addView(ui.box(rows), ui.spaced(22));

        LinearLayout start = ui.button(getString(shareAfterSave ? R.string.save_and_share
            : severalSections() ? R.string.script_save : R.string.save_and_start), 0, Kind.PRIMARY,
            view -> saveNewText());
        start.setMinimumHeight(ui.dp(56));
        footerBar().addView(start, Ui.matchWidth());
        content.requestFocus();
    }

    /** Lines read from a scan that need a look. */
    private void addUnsureLines() {
        int unsureLeft = reviewItems.size() - reviewIndex;
        if (unsureLeft > 0) {
            LinearLayout unsure = ui.card(SURFACE, null);
            unsure.addView(ui.text(getResources().getQuantityString(R.plurals.ocr_review_message, unsureLeft,
                unsureLeft), Type.BODY, TEXT), Ui.matchWidth());
            unsure.addView(ui.button(getString(R.string.ocr_review_start), R.drawable.ic_eye, Kind.TEXT, view -> {
                if (screen == Screen.NEW_TEXT) {
                    editNewText();
                }
                reviewLine(reviewIndex);
            }), ui.wrapSpaced(4));
            content.addView(unsure, ui.spaced(14));
        }
    }

    /** Lines to look at and pages that did not fit. */
    private void addImportChecks() {
        addUnsureLines();
        if (remainingPages != null) {
            LinearLayout rest = ui.card(ACCENT_CONTAINER, null);
            rest.addView(ui.text(getString(R.string.pdf_rest_message, remainingPages.firstPage,
                remainingPages.lastPage), Type.BODY, ON_ACCENT_CONTAINER), Ui.matchWidth());
            rest.addView(ui.button(getString(R.string.pdf_rest_import), R.drawable.ic_pdf, Kind.TEXT,
                view -> saveAndImportRest()), ui.wrapSpaced(4));
            content.addView(rest, ui.spaced(14));
        }
    }

    /** Keeps the typed name while the screen is built again. */
    private void keepNewName() {
        if (titleField != null) {
            scriptTitle = titleField.getText().toString();
        }
    }

    private void editNewText() {
        keepNewName();
        savedTitle = scriptTitle;
        savedScript = script;
        editorReturn = Screen.NEW_TEXT;
        show(Screen.EDITOR);
    }

    private void chooseKind() {
        keepNewName();
        TextCategory[] kinds = TextCategory.values();
        int[] names = {R.string.kind_scene_option, R.string.kind_speech_option, R.string.kind_poem_option};
        openSheet(R.string.kind_question, null);
        for (int i = 0; i < kinds.length; i++) {
            TextCategory kind = kinds[i];
            int count = kind.parse(script, getString(R.string.solo_role)).lines.size();
            sheet.add(ui.pickCard(getString(names[i]), getResources().getQuantityString(kind.hasRoles()
                ? R.plurals.line_count : R.plurals.part_count, count, count), kind == category, false, view -> {
                    sheet.dismiss();
                    category = kind;
                    readNewText();
                    render();
                }));
        }
        sheet.show();
    }

    private void leaveNewText() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.discard_title)
            .setMessage(R.string.discard_message)
            .setPositiveButton(R.string.discard_confirm, (dialog, which) -> {
                clearImportNotes();
                hideKeyboard();
                returnToLibrary();
            })
            .setNegativeButton(R.string.keep_editing, null)
            .show();
    }

    private void saveNewText() {
        String title = titleField.getText().toString().trim();
        if (title.isEmpty()) {
            titleField.requestFocus();
            titleField.setError(getString(R.string.script_name_required));
            return;
        }
        if (fullScene.roles.isEmpty()) {
            notifyUser(R.string.invalid_scene);
            return;
        }
        scriptTitle = title;
        clearImportNotes();
        scriptId = library.save(null, title, script, category, language);
        Analytics.textSaved(this, preferences, "editor", category.name());
        savedTitle = title;
        savedScript = script;
        hideKeyboard();
        if (category.hasRoles()) {
            pickRole(role);
        }
        if (shareAfterSave) {
            shareAfterSave = false;
            returnToLibrary();
            shareWithEnsemble(scriptId);
            return;
        }
        history.clear();
        if (severalSections()) {
            show(Screen.SECTIONS, false);
            return;
        }
        rememberSection();
        mode = Mode.PRACTICE;
        resetReport();
        beginRehearsal(0);
    }

    private Scene parseScript(String value) {
        return category.parse(value, getString(R.string.solo_role));
    }

    @SuppressWarnings("deprecation")
    private void openImportPicker(boolean pdf) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(pdf ? "application/pdf" : "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (!pdf) {
            // Fountain and Final Draft files often have no specific type, so any file is offered.
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"text/plain",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/xml", "text/xml", "application/octet-stream", "text/*"});
        }
        try {
            startActivityForResult(intent, pdf ? IMPORT_PDF : IMPORT_TEXT);
        } catch (ActivityNotFoundException error) {
            notifyUser(pdf ? R.string.pdf_import_failed : R.string.import_failed);
        }
    }

    private void openSavedScript(ScriptLibrary.Script entry) {
        category = entry.category;
        language = entry.language;
        Scene parsed = parseScript(entry.text);
        if (parsed.roles.isEmpty()) {
            openEditor(entry.id, entry.title, entry.text);
            return;
        }
        scriptId = entry.id;
        scriptTitle = entry.title;
        script = entry.text;
        beginScript(parsed);
    }

    // ---------------------------------------------------------------- Editor

    private void openEditor(String id, String title, String text) {
        scriptId = id;
        scriptTitle = title;
        script = text;
        savedTitle = title;
        savedScript = text;
        editorReturn = Screen.HOME;
        languagePicked = id != null;
        ScriptLanguage detected = id == null ? LanguageGuess.guess(text) : null;
        if (detected != null) {
            language = detected;
        }
        show(Screen.EDITOR);
        if (detected != null && detected != interfaceLanguage()) {
            notifyUser(getString(R.string.language_detected, getString(detected.label)));
        }
    }

    /** Edits the open text and comes back to the current screen afterwards. */
    private void editCurrent() {
        savedTitle = scriptTitle;
        savedScript = script;
        editorReturn = screen;
        show(Screen.EDITOR);
    }

    private void renderEditor() {
        boolean added = scriptId == null;
        LinearLayout bar = topBar(R.drawable.ic_close, getString(added && editorReturn != Screen.NEW_TEXT
            ? R.string.add_write : R.string.edit_title),
            this::leaveEditor);
        if (!added) {
            barAction(bar, R.drawable.ic_delete, R.string.action_delete, view -> deleteCurrent());
        }
        if (!added && category.hasRoles() && fullScene != null && editorReturn != Screen.HOME) {
            content.addView(editTabs(2), ui.spaced(4));
        }
        addUnsureLines();

        titleField = field(R.string.script_title_hint, scriptTitle,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, MAX_TITLE_LENGTH);
        titleField.setSingleLine(true);
        if (!added) {
            // A new text is named on the screen after this one.
            content.addView(fieldLabel(R.string.new_text_name, null), ui.spaced(18));
            content.addView(titleField, ui.spaced(8));
        }
        TextView counter = ui.text("", Type.CAPTION, TEXT_TERTIARY);
        content.addView(fieldLabel(R.string.script_label, counter), ui.spaced(added ? 8 : 22));
        editor = field(category.hasRoles() ? R.string.script_hint : R.string.solo_hint, script,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, textLimit());
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setMinLines(10);
        editor.setTypeface(Ui.SERIF);
        editor.setLineSpacing(ui.dp(4), 1f);
        content.addView(editor, ui.spaced(8));
        updateCounter(counter, editor.length());
        editor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence value, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable value) {
                updateCounter(counter, value.length());
            }
        });
        content.addView(ui.button(getString(R.string.clear_text), R.drawable.ic_close, Kind.TEXT,
            view -> clearEditorText()), ui.wrapSpaced(4));

        LinearLayout tip = ui.card(SURFACE, null);
        tip.setOrientation(LinearLayout.HORIZONTAL);
        tip.addView(ui.icon(R.drawable.ic_info, TEXT_SECONDARY, 20));
        tip.addView(ui.text(getString(category.hasRoles() ? R.string.editor_description : R.string.solo_description),
            Type.BODY, TEXT_SECONDARY), weighted(12, ui));
        content.addView(tip, ui.spaced(12));
        if (!added) {
            content.addView(ui.box(List.of(ui.valueRow(R.drawable.ic_translate, getString(R.string.text_language),
                getString(language.label), view -> chooseLanguage(language, picked -> {
                    // Keep what was typed while the screen is rebuilt.
                    scriptTitle = titleField.getText().toString();
                    script = editor.getText().toString();
                    language = picked;
                    render();
                })))), ui.spaced(12));
        }

        LinearLayout done = ui.button(getString(added && editorReturn != Screen.NEW_TEXT
            ? R.string.next_line : R.string.edit_done),
            added ? 0 : R.drawable.ic_check, Kind.PRIMARY, view -> saveEditor());
        done.setMinimumHeight(ui.dp(56));
        footerBar().addView(done, Ui.matchWidth());
        content.requestFocus();
    }

    /** The longest text a field takes; a ready play that is longer can still be corrected. */
    private int textLimit() {
        return Math.max(MAX_SCRIPT_LENGTH, script.length() + 2000);
    }

    /** Lines, characters and plain text: three ways to correct the same text. */
    private LinearLayout editTabs(int selected) {
        return ui.segments(new String[] {getString(R.string.edit_lines_tab), getString(R.string.edit_roles_tab),
            getString(R.string.edit_text_tab)}, null, selected, SURFACE_HIGH, index -> {
                if (screen == Screen.EDITOR && editorChanged() && !keepEditorText()) {
                    return;
                }
                hideKeyboard();
                editingRoles = index == 1;
                if (index == 2) {
                    editorReturn = linesReturn;
                    savedTitle = scriptTitle;
                    savedScript = script;
                    show(Screen.EDITOR, false);
                } else {
                    show(Screen.LINES, false);
                }
            });
    }

    /** Saves what was typed as plain text before another way of editing it opens. */
    private boolean keepEditorText() {
        String typed = editor.getText().toString().trim();
        if (parseScript(typed).roles.isEmpty()) {
            editor.requestFocus();
            editor.setError(getString(R.string.invalid_scene));
            return false;
        }
        String title = titleField.getText().toString().trim();
        if (!title.isEmpty()) {
            scriptTitle = title;
        }
        edits.push(new Edit(savedScript, role));
        return saveText(typed);
    }

    private LinearLayout fieldLabel(int label, TextView trailing) {
        LinearLayout row = horizontal();
        TextView text = ui.text(getString(label), Type.LABEL, TEXT_SECONDARY);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        if (trailing != null) {
            row.addView(trailing);
        }
        return row;
    }

    private void updateCounter(TextView counter, int length) {
        NumberFormat format = NumberFormat.getIntegerInstance();
        counter.setText(getString(R.string.character_counter, format.format(length), format.format(textLimit())));
    }

    private EditText field(int hintId, String value, int inputType, int length) {
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        field.setTextColor(TEXT);
        field.setHintTextColor(TEXT_TERTIARY);
        field.setTextSize(16);
        field.setInputType(inputType);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(length)});
        field.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        field.setBackground(ui.fieldBackground());
        field.setHint(hintId);
        field.setText(value);
        return field;
    }

    private void clearEditorText() {
        String previous = editor.getText().toString();
        if (previous.isEmpty()) {
            return;
        }
        editor.setText("");
        editor.requestFocus();
        showSnackbar(getString(R.string.text_cleared), getString(R.string.undo), () -> {
            if (editor != null) {
                editor.setText(previous);
                editor.setSelection(editor.length());
            }
        });
    }

    private boolean editorChanged() {
        return editor != null && (!editor.getText().toString().equals(savedScript)
            || !titleField.getText().toString().equals(savedTitle));
    }

    private void leaveEditor() {
        if (!editorChanged()) {
            exitEditor();
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.discard_title)
            .setMessage(R.string.discard_message)
            .setPositiveButton(R.string.discard_confirm, (dialog, which) -> exitEditor())
            .setNegativeButton(R.string.keep_editing, null)
            .show();
    }

    private void exitEditor() {
        if (editorReturn == Screen.NEW_TEXT) {
            // The text itself stays; only what was typed here is dropped.
            script = savedScript;
            readNewText();
        } else {
            clearImportNotes();
        }
        hideKeyboard();
        goBack();
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null && editor != null) {
            keyboard.hideSoftInputFromWindow(editor.getWindowToken(), 0);
        }
    }

    /** Shows an unsure line next to its picture from the page, to correct it in the text. */
    private void reviewLine(int index) {
        if (editor == null || screen != Screen.EDITOR) {
            return;
        }
        if (index >= reviewItems.size()) {
            reviewIndex = reviewItems.size();
            notifyUser(R.string.ocr_review_done);
            script = editor.getText().toString();
            render();
            return;
        }
        reviewIndex = index;
        OcrReview.Item item = reviewItems.get(index);
        String text = editor.getText().toString();
        int cursor = Math.max(0, editor.getSelectionEnd());
        int[] found = OcrText.locate(text, item.text, cursor);

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        form.addView(ui.text(getString(R.string.ocr_review_page, item.page), Type.LABEL, TEXT_SECONDARY));
        android.widget.ImageView picture = new android.widget.ImageView(this);
        picture.setAdjustViewBounds(true);
        picture.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        picture.setBackgroundColor(0xFFFFFFFF);
        picture.setImageBitmap(android.graphics.BitmapFactory.decodeFile(item.image.getPath()));
        picture.setContentDescription(getString(R.string.ocr_review_picture));
        form.addView(picture, ui.spaced(8));
        EditText lineField = field(R.string.line_text, found == null ? item.text : text.substring(found[0], found[1]),
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            4000);
        lineField.setTypeface(Ui.SERIF);
        lineField.setEnabled(found != null);
        form.addView(lineField, ui.spaced(12));
        if (found == null) {
            form.addView(ui.text(getString(R.string.ocr_review_missing), Type.BODY, TEXT_SECONDARY), ui.spaced(8));
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.ocr_review_title, index + 1, reviewItems.size()))
            .setView(scroll)
            .setPositiveButton(found == null ? R.string.ocr_review_next : R.string.ocr_review_save, (dialog, which) -> {
                if (found != null) {
                    String fixed = lineField.getText().toString().trim().replaceAll("[ \\t]+", " ");
                    if (!fixed.isEmpty() && editor.getText().toString().equals(text)) {
                        editor.getText().replace(found[0], found[1], fixed);
                        editor.setSelection(Math.min(editor.length(), found[0] + fixed.length()));
                    }
                }
                reviewLine(index + 1);
            })
            .setNeutralButton(R.string.ocr_review_skip, (dialog, which) -> {
                if (found != null) {
                    editor.setSelection(Math.min(editor.length(), found[1]));
                }
                reviewLine(index + 1);
            })
            .setNegativeButton(R.string.action_close, (dialog, which) -> {
                script = editor.getText().toString();
                render();
            })
            .show();
    }

    /** Saves the pages read so far as a text of its own, then reads the ones that did not fit. */
    private void saveAndImportRest() {
        RemainingPages rest = remainingPages;
        String title = titleField.getText().toString().trim();
        if (rest == null || title.isEmpty()) {
            saveNewText();
            return;
        }
        library.save(null, title, script, category, language);
        Analytics.textSaved(this, preferences, "pdf_part", category.name());
        notifyUser(R.string.saved);
        hideKeyboard();
        clearImportNotes();
        scriptId = null;
        show(Screen.SOURCE);
        startImport(rest.uri, true, rest.firstPage, rest.lastPage);
    }

    private void saveEditor() {
        String candidate = editor.getText().toString().trim();
        if (candidate.isEmpty()) {
            editor.requestFocus();
            editor.setError(getString(R.string.script_text_required));
            return;
        }
        if (scriptId == null) {
            hideKeyboard();
            // Written here or corrected after an import: next come the role and the name.
            boolean corrected = editorReturn == Screen.NEW_TEXT;
            script = candidate;
            if (corrected) {
                readNewText();
                show(Screen.NEW_TEXT);
            } else {
                openNewText(scriptTitle, candidate, NewText.kind(candidate));
            }
            return;
        }
        String title = titleField.getText().toString().trim();
        if (title.isEmpty()) {
            titleField.requestFocus();
            titleField.setError(getString(R.string.script_name_required));
            return;
        }
        Scene parsed = parseScript(candidate);
        if (editorReturn != Screen.HOME && parsed.roles.isEmpty()) {
            editor.requestFocus();
            editor.setError(getString(category.hasRoles() ? R.string.invalid_scene : R.string.script_text_required));
            return;
        }
        scriptId = library.save(scriptId, title, candidate, category, language);
        Analytics.textSaved(this, preferences, "editor", category.name());
        scriptTitle = title;
        script = candidate;
        savedTitle = title;
        savedScript = candidate;
        hideKeyboard();
        notifyUser(R.string.saved);
        if (editorReturn == Screen.HOME) {
            returnToLibrary();
        } else {
            beginScript(parsed);
        }
    }

    // ---------------------------------------------------------------- Backup file

    @SuppressWarnings("deprecation")
    private void startBackupExport() {
        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new java.util.Date());
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "memo-everything-" + date + ".json");
        try {
            startActivityForResult(intent, EXPORT_BACKUP);
        } catch (ActivityNotFoundException error) {
            notifyUser(R.string.backup_write_failed);
        }
    }

    @SuppressWarnings("deprecation")
    private void startBackupImport() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"application/json", "text/plain",
                "application/octet-stream"});
        try {
            startActivityForResult(intent, IMPORT_BACKUP);
        } catch (ActivityNotFoundException error) {
            notifyUser(R.string.backup_read_failed);
        }
    }

    private void writeBackup(Uri target) {
        imports.execute(() -> {
            try {
                String json = library.exportJson();
                try (java.io.OutputStream output = getContentResolver().openOutputStream(target, "wt")) {
                    if (output == null) {
                        throw new IOException("No output stream");
                    }
                    output.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                int count = library.list().size();
                main.post(() -> notifyUser(getResources().getQuantityString(R.plurals.backup_exported, count, count)));
            } catch (IOException | org.json.JSONException | RuntimeException error) {
                Log.w("ScriptPrep", "Could not write a backup", error);
                main.post(() -> notifyUser(R.string.backup_write_failed));
            }
        });
    }

    private void readBackup(Uri source) {
        imports.execute(() -> {
            try {
                StringBuilder json = new StringBuilder();
                try (java.io.InputStream input = getContentResolver().openInputStream(source)) {
                    if (input == null) {
                        throw new IOException("No input stream");
                    }
                    java.io.Reader reader = new java.io.InputStreamReader(input,
                        java.nio.charset.StandardCharsets.UTF_8);
                    char[] buffer = new char[8192];
                    int read;
                    while ((read = reader.read(buffer)) != -1) {
                        json.append(buffer, 0, read);
                        if (json.length() > 64L * 1024 * 1024) {
                            throw new IOException("Backup too large");
                        }
                    }
                }
                int count = library.importJson(json.toString());
                main.post(() -> {
                    parsedCache.clear();
                    notifyUser(getResources().getQuantityString(R.plurals.backup_imported, count, count));
                    render();
                });
            } catch (IOException | org.json.JSONException | RuntimeException error) {
                Log.w("ScriptPrep", "Could not read a backup", error);
                main.post(() -> notifyUser(R.string.backup_read_failed));
            }
        });
    }

    // ---------------------------------------------------------------- Delete

    private void confirmDelete(ScriptLibrary.Script entry) {
        String name = entry.title.isEmpty() ? getString(R.string.imported_title) : entry.title;
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title, name))
            .setMessage(R.string.delete_message)
            .setPositiveButton(R.string.action_delete, (dialog, which) -> deleteScript(entry))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void deleteCurrent() {
        for (ScriptLibrary.Script entry : library.list()) {
            if (entry.id.equals(scriptId)) {
                confirmDelete(entry);
                return;
            }
        }
    }

    private void deleteScript(ScriptLibrary.Script entry) {
        int index = library.delete(entry.id);
        if (index < 0) {
            return;
        }
        if (entry.id.equals(scriptId)) {
            hideKeyboard();
            scriptId = null;
            scriptTitle = "";
            script = "";
            savedTitle = "";
            savedScript = "";
            fullScene = null;
            editorReturn = Screen.HOME;
        }
        String name = entry.title.isEmpty() ? getString(R.string.imported_title) : entry.title;
        snackbarMessage = getString(R.string.text_deleted, name);
        snackbarActionLabel = getString(R.string.undo);
        snackbarAction = () -> {
            library.restore(entry, index);
            if (screen == Screen.HOME) {
                render();
            }
        };
        main.removeCallbacks(hideSnackbar);
        main.postDelayed(hideSnackbar, SNACKBAR_DURATION);
        returnToLibrary();
    }

    // ---------------------------------------------------------------- Snackbar

    private void showSnackbar(String message, String actionLabel, Runnable action) {
        snackbarMessage = message;
        snackbarActionLabel = actionLabel;
        snackbarAction = action;
        if (snackbarView != null) {
            overlay.removeView(snackbarView);
        }
        addSnackbar();
        main.removeCallbacks(hideSnackbar);
        main.postDelayed(hideSnackbar, SNACKBAR_DURATION);
    }

    private void addSnackbar() {
        LinearLayout bar = horizontal();
        bar.setBackground(ui.shape(SURFACE_HIGHEST, 14));
        bar.setElevation(ui.dp(8));
        bar.setPadding(ui.dp(16), ui.dp(4), ui.dp(4), ui.dp(4));
        bar.setMinimumHeight(ui.dp(52));
        TextView message = ui.text(snackbarMessage, Type.BODY, TEXT);
        message.setMaxLines(2);
        message.setEllipsize(TextUtils.TruncateAt.END);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bar.addView(message, new LinearLayout.LayoutParams(0, -2, 1));
        if (snackbarAction != null) {
            Runnable action = snackbarAction;
            bar.addView(ui.button(snackbarActionLabel, 0, Kind.TEXT, view -> {
                dismissSnackbar();
                action.run();
            }));
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        params.setMargins(ui.dp(12), 0, ui.dp(12), ui.dp(12));
        overlay.addView(bar, params);
        snackbarView = bar;
    }

    private void dismissSnackbar() {
        main.removeCallbacks(hideSnackbar);
        snackbarMessage = null;
        snackbarAction = null;
        if (snackbarView != null && snackbarView.getParent() instanceof FrameLayout parent) {
            parent.removeView(snackbarView);
        }
        snackbarView = null;
    }

    // ---------------------------------------------------------------- Sections

    private void beginScript(Scene parsed) {
        fullScene = parsed;
        // The scene worked on the last time; a text with scenes that was never opened asks for one.
        int savedSection = scriptId == null ? -2 : preferences.getInt(SECTION_PREFIX + scriptId, -2);
        boolean knownSection = savedSection >= -1 && savedSection < parsed.sections.size();
        sectionIndex = knownSection ? savedSection : -1;
        scene = parsed.forSection(sectionIndex);
        // The role picked the last time this text was open, rather than its first role.
        String savedRole = preferences.getString(roleKey(), null);
        if (savedRole != null && parsed.roles.contains(savedRole)) {
            role = savedRole;
        }
        ensureRole();
        // A text opens fresh: back from its first screen leaves it, not the editor it was saved in.
        history.clear();
        show(severalSections() && !knownSection ? Screen.SECTIONS : Screen.SETUP, false);
    }

    private boolean hasNamedSections() {
        if (fullScene != null) {
            for (Scene.Section section : fullScene.sections) {
                if (!section.title.isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Only a text with more than one scene asks which one to work on. */
    private boolean severalSections() {
        return hasNamedSections() && fullScene.sections.size() > 1;
    }

    private void renderSections() {
        LinearLayout bar = topBar(R.drawable.ic_back, null, this::goBack);
        barAction(bar, R.drawable.ic_edit, R.string.edit_scene, view -> editLines());
        pageTitle(scriptTitle, getString(R.string.choose_scene), null);

        LinearLayout whole = ui.card(ACCENT_CONTAINER, view -> selectSection(-1));
        whole.setBackground(ui.ripple(ui.outlined(ACCENT_CONTAINER, 20, 0x40F4A98A), 0x22FFFFFF));
        whole.setOrientation(LinearLayout.HORIZONTAL);
        whole.setGravity(Gravity.CENTER_VERTICAL);
        whole.addView(ui.iconTile(R.drawable.ic_book, Ui.ON_ACCENT, ACCENT, 44));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(ui.text(getString(R.string.entire_script), Type.SUBTITLE, ON_ACCENT_CONTAINER));
        TextView meta = ui.text(getResources().getQuantityString(R.plurals.line_count,
            fullScene.lines.size(), fullScene.lines.size()), Type.BODY, ON_ACCENT_CONTAINER);
        meta.setAlpha(0.75f);
        labels.addView(meta);
        whole.addView(labels, weighted(14, ui));
        whole.addView(ui.icon(R.drawable.ic_chevron_right, ON_ACCENT_CONTAINER, 22));
        content.addView(whole, ui.spaced(24));

        // With a role chosen, the scenes it is in stand out and the others step back.
        boolean marked = category.hasRoles() && role != null && fullScene.roles.contains(role);
        if (category.hasRoles() && fullScene.roles.size() > 1) {
            LinearLayout chip = ui.chip(marked ? getString(R.string.sections_your_role, role)
                : getString(R.string.choose_practice_role), R.drawable.ic_person, ON_ACCENT_CONTAINER, ACCENT_CONTAINER);
            chip.setBackground(ui.ripple(ui.shape(ACCENT_CONTAINER, 999), 0x22FFFFFF));
            chip.setOnClickListener(view -> chooseSectionsRole());
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setContentDescription(getString(R.string.choose_practice_role));
            content.addView(chip, ui.wrapSpaced(14));
        }

        sectionLabel(R.string.sections_label);
        LinearLayout list = ui.card(SURFACE, null);
        list.setPadding(0, ui.dp(4), 0, ui.dp(4));
        for (int i = 0; i < fullScene.sections.size(); i++) {
            int index = i;
            Scene.Section section = fullScene.sections.get(i);
            String title = section.title.isEmpty() ? getString(R.string.untitled_scene, i + 1) : section.title;
            int count = section.end - section.start;
            String detail = getResources().getQuantityString(R.plurals.line_count, count, count);
            int mine = -1;
            if (marked) {
                mine = 0;
                for (int line = section.start; line < section.end; line++) {
                    mine += role.equals(fullScene.lines.get(line).role) ? 1 : 0;
                }
                detail += " · " + (mine > 0 ? getResources().getQuantityString(R.plurals.scene_role_lines, mine, mine)
                    : getString(R.string.scene_role_absent));
            }
            LinearLayout row = sectionRow(i + 1, title, detail, view -> selectSection(index), mine);
            list.addView(row, Ui.matchWidth());
            if (i < fullScene.sections.size() - 1) {
                list.addView(ui.divider(0));
            }
        }
        content.addView(list, ui.spaced(10));
    }

    /** The role whose scenes the list marks; it is also the role practised next. */
    private void chooseSectionsRole() {
        String[] choices = fullScene.roles.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle(R.string.choose_practice_role)
            .setSingleChoiceItems(choices, fullScene.roles.indexOf(role), (dialog, index) -> {
                pickRole(choices[index]);
                dialog.dismiss();
                render();
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    /**
     * A scene in the list. {@code mine} is how many of its lines are the chosen role's: the number
     * is in the accent colour when there are some, and the row steps back when there are none; below
     * 0 no role is marked.
     */
    private LinearLayout sectionRow(int number, String title, String detail, View.OnClickListener action, int mine) {
        LinearLayout row = horizontal();
        row.setMinimumHeight(ui.dp(64));
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(12), ui.dp(12));
        row.setBackground(ui.ripple(null, 0x1FFFFFFF));
        row.setOnClickListener(action);
        row.setClickable(true);
        row.setFocusable(true);
        boolean in = mine > 0;
        TextView badge = ui.text(String.format(Locale.ROOT, "%02d", number), Type.LABEL,
            in ? ON_ACCENT_CONTAINER : TEXT_SECONDARY);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(in ? ui.outlined(ACCENT_CONTAINER, 12, ACCENT) : ui.shape(SURFACE_HIGHEST, 12));
        row.addView(badge, new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = ui.text(title, Type.SUBTITLE, TEXT);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name);
        labels.addView(ui.text(detail, Type.CAPTION, in ? ACCENT : TEXT_TERTIARY));
        row.addView(labels, weighted(14, ui));
        row.addView(ui.icon(R.drawable.ic_chevron_right, TEXT_TERTIARY, 22));
        if (mine == 0) {
            row.setAlpha(0.5f);
        }
        return row;
    }

    private void selectSection(int index) {
        sectionIndex = index;
        scene = fullScene.forSection(index);
        rememberSection();
        ensureRole();
        show(Screen.SETUP);
    }

    private void notifyUser(String message) {
        if (!isDestroyed()) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    private void notifyUser(int message) {
        if (!isDestroyed()) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    private void ensureRole() {
        if (!scene.roles.isEmpty() && !scene.roles.contains(role)) {
            role = scene.roles.get(0);
        }
    }

    // ---------------------------------------------------------------- Setup

    private String currentSectionTitle() {
        if (sectionIndex >= 0 && sectionIndex < fullScene.sections.size()) {
            String title = fullScene.sections.get(sectionIndex).title;
            return title.isEmpty() ? getString(R.string.untitled_scene, sectionIndex + 1) : title;
        }
        return getString(R.string.entire_script);
    }

    private void renderSetup() {
        LinearLayout bar = topBar(R.drawable.ic_back, null, this::onBackPressed);
        barAction(bar, R.drawable.ic_edit, R.string.edit_scene, view -> editLines());
        if (scriptId != null) {
            barAction(bar, R.drawable.ic_delete, R.string.action_delete, view -> deleteCurrent());
        }
        boolean roles = category.hasRoles();
        TextView title = ui.serif(scriptTitle, 32, TEXT);
        title.setTypeface(Ui.SERIF_MEDIUM);
        title.setLineSpacing(0, 1.08f);
        content.addView(title, ui.spaced(4));
        int lines = scene.lines.size();
        String size = getResources().getQuantityString(roles ? R.plurals.line_count : R.plurals.part_count, lines, lines);
        if (roles) {
            size += " · " + getResources().getQuantityString(R.plurals.role_count, scene.roles.size(),
                scene.roles.size());
        }
        content.addView(ui.text(size, Type.BODY_LARGE, TEXT_SECONDARY), ui.spaced(6));
        resumeCard();

        List<View> choices = new ArrayList<>();
        if (roles) {
            choices.add(ui.valueRow(R.drawable.ic_person, getString(R.string.text_role),
                role == null ? "" : RoleNames.proper(role, language.locale), view -> showRoleOptions()));
        }
        if (severalSections()) {
            choices.add(ui.valueRow(R.drawable.ic_list, getString(R.string.text_section), currentSectionTitle(),
                view -> show(Screen.SECTIONS)));
        }
        if (!choices.isEmpty()) {
            content.addView(ui.box(choices), ui.spaced(18));
        }

        sectionLabel(R.string.tools_title);
        LinearLayout first = horizontal();
        View visible = setupTool(first, R.drawable.ic_eye, R.string.tool_my_line,
            ReadyScreens.visibilityNames(this)[lineVisibility.ordinal()], false, view -> showVisibilityChoice());
        visible.setTag(TIP_VISIBILITY);
        LinearLayout voice = setupTool(first, R.drawable.ic_volume, R.string.tool_partner, engineSummary(), false,
            view -> show(Screen.VOICES));
        if (studioReads()) {
            studioEngineLabels.add((TextView) voice.getTag(R.id.tool_value));
        }
        content.addView(first, ui.spaced(12));
        LinearLayout second = horizontal();
        setupTool(second, R.drawable.ic_next, R.string.tool_speed, speedName(readingSpeed()), false,
            view -> showTools());
        setupTool(second, R.drawable.ic_mic, R.string.tool_hands_free,
            getString(handsFreeEnabled() ? R.string.tool_on : R.string.tool_off), !premium(),
            view -> toggleHandsFree()).setTag(TIP_HANDS_FREE);
        content.addView(second, ui.spaced(10));

        sectionLabel(R.string.with_text);
        List<View> more = new ArrayList<>();
        more.add(ui.listRow(R.drawable.ic_video, getString(R.string.film_title), getString(R.string.film_detail),
            premium() ? ui.icon(R.drawable.ic_chevron_right, TEXT_TERTIARY, 22) : ui.premiumBadge(), view -> film()));
        if (Ensemble.available(this) && roles && scriptId != null) {
            String id = scriptId;
            if (id.startsWith(Ensemble.LOCAL_PREFIX)) {
                more.add(ui.listRow(R.drawable.ic_people, getString(R.string.ensemble_title),
                    getString(R.string.text_team_open_detail),
                    view -> openEnsemble(id.substring(Ensemble.LOCAL_PREFIX.length()))));
            } else {
                more.add(ui.listRow(R.drawable.ic_people, getString(R.string.share_team_title),
                    getString(R.string.share_team_detail), view -> shareWithEnsemble(id)));
            }
        }
        more.add(ui.listRow(R.drawable.ic_book, getString(R.string.read_script), null, view -> show(Screen.READER)));
        content.addView(ui.box(more), ui.spaced(12));

        LinearLayout row = horizontal();
        row.setTag(TIP_MODES);
        LinearLayout listen = ui.button(getString(R.string.listen_mode), R.drawable.ic_headphones, Kind.TONAL,
            view -> startRun(Mode.LISTEN));
        listen.setMinimumHeight(ui.dp(56));
        row.addView(listen, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout start = ui.button(getString(R.string.practice_start), R.drawable.ic_play, Kind.PRIMARY,
            view -> startRun(Mode.PRACTICE));
        start.setMinimumHeight(ui.dp(56));
        row.addView(start, weighted(10, ui));
        footerBar().addView(row, Ui.matchWidth());
    }

    private void startRun(Mode chosen) {
        mode = chosen;
        ensureRole();
        resetReport();
        beginRehearsal(0);
    }

    private void film() {
        if (premium()) {
            openVideo();
        } else {
            showPaywall(R.string.selftape_title);
        }
    }

    private LinearLayout setupTool(LinearLayout row, int drawable, int title, String value, boolean locked,
        View.OnClickListener action) {
        LinearLayout tile = ui.card(SURFACE, action);
        tile.setPadding(ui.dp(16), ui.dp(16), ui.dp(12), ui.dp(14));
        LinearLayout top = horizontal();
        top.addView(ui.icon(drawable, ACCENT, 26));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (locked) {
            top.addView(ui.premiumBadge());
        }
        top.setMinimumHeight(ui.dp(28));
        tile.addView(top, Ui.matchWidth());
        tile.addView(ui.text(getString(title), Type.SUBTITLE, TEXT), ui.spaced(12));
        TextView current = ui.text(value, Type.BODY, TEXT_SECONDARY);
        current.setMaxLines(2);
        tile.addView(current, ui.spaced(1));
        tile.setTag(R.id.tool_value, current);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.leftMargin = row.getChildCount() > 0 ? ui.dp(10) : 0;
        row.addView(tile, params);
        return tile;
    }

    /** True when a studio is preparing or has prepared this scene's lines for a premium user. */
    private boolean studioReads() {
        return voiceEngine() == Engine.STUDIO && premium() && category.hasRoles();
    }

    private String engineSummary() {
        if (studioReads()) {
            Scene voiced = studioScene();
            int done = studio.isPreparing(studioJobKey()) ? studio.currentDone()
                : studio.readyCount(voiced, language, studioCasting());
            return getString(R.string.studio_title) + "\n" + getString(R.string.studio_ready, done, voiced.lines.size());
        }
        if (voiceEngine() == Engine.STUDIO && scriptId == null) {
            return getString(R.string.studio_title);
        }
        return getString(useAiVoice() ? R.string.ai_voice_title : R.string.voice_engine_device);
    }

    private String speedName(float value) {
        return getString(value < 0.9f ? R.string.speed_slow : value < 1.1f ? R.string.speed_normal
            : value < 1.4f ? R.string.speed_fast : R.string.speed_faster);
    }

    // ---- Rehearsal tools, on the text's page and during the rehearsal ----

    /** How much of the actor's lines shows, each choice with one of their own lines as an example. */
    private void showVisibilityChoice() {
        Visibility[] values = Visibility.values();
        String[] names = ReadyScreens.visibilityNames(this);
        String example = "";
        for (int i = Math.min(position, Math.max(0, scene.lines.size() - 1)); i < scene.lines.size(); i++) {
            if (scene.lines.get(i).role.equals(role)) {
                example = scene.lines.get(i).text;
                break;
            }
        }
        if (example.length() > 70) {
            example = example.substring(0, SpeechMeter.wordEnd(example, 60)) + "…";
        }
        openSheet(R.string.tools_visibility_question, null);
        for (int i = 0; i < values.length; i++) {
            Visibility value = values[i];
            String shown = value == Visibility.HIDDEN || example.isEmpty() ? getString(value == Visibility.HIDDEN
                ? R.string.line_hidden : visibilityLabel(value))
                : value.visibleText(example);
            sheet.add(ui.pickCard(names[i], shown, value == lineVisibility, false, view -> {
                sheet.dismiss();
                setVisibility(value);
            }));
        }
        sheet.show();
    }

    private void setVisibility(Visibility value) {
        lineVisibility = value;
        revealLine = false;
        render();
    }

    private void openSheet(int title, String done) {
        if (sheet != null) {
            sheet.dismiss();
        }
        sheet = new Sheet(this, ui, getString(title), done);
    }

    private void showTools() {
        openSheet(R.string.tools_title, getString(R.string.tools_done));
        fillTools();
        sheet.show();
    }

    /** The screen under the panel and the panel itself show a changed choice at once. */
    private void toolsChanged() {
        render();
        fillTools();
    }

    private void fillTools() {
        LinearLayout list = sheet.body;
        list.removeAllViews();
        boolean rehearsing = screen == Screen.REHEARSAL;
        if (mode == Mode.PRACTICE || !rehearsing) {
            list.addView(ui.text(getString(R.string.tools_visibility_question), Type.SUBTITLE, TEXT));
            list.addView(ui.segments(ReadyScreens.visibilityNames(this), null, lineVisibility.ordinal(), BACKGROUND,
                index -> {
                    lineVisibility = Visibility.values()[index];
                    revealLine = false;
                    toolsChanged();
                }), ui.spaced(10));
        }
        list.addView(ui.text(getString(R.string.tools_speed_question), Type.SUBTITLE, TEXT), ui.spaced(18));
        String[] speeds = new String[SPEEDS.length];
        int selected = 1;
        for (int i = 0; i < SPEEDS.length; i++) {
            speeds[i] = speedName(SPEEDS[i]);
            if (Math.abs(SPEEDS[i] - readingSpeed()) < 0.01f) {
                selected = i;
            }
        }
        list.addView(ui.segments(speeds, null, selected, BACKGROUND, index -> {
            preferences.edit().putFloat(SPEED_PREFERENCE, SPEEDS[index]).apply();
            toolsChanged();
        }), ui.spaced(10));

        List<View> rows = new ArrayList<>();
        int away = rehearsing && !isMyTurn() ? nextTurn() - position : -1;
        if (away > 3) {
            rows.add(ui.listRow(R.drawable.ic_next, getResources().getQuantityString(R.plurals.jump_to_turn, away, away),
                null, view -> {
                    sheet.dismiss();
                    moveTo(position + away - 3, true);
                }));
        }
        rows.add(ui.listRow(R.drawable.ic_volume, getString(R.string.cast_title), engineSummary(), view -> {
            sheet.dismiss();
            show(Screen.VOICES);
        }));
        Scene.Line current = rehearsing && position < scene.lines.size() ? scene.lines.get(position) : null;
        if (current != null && premium() && studioAudio(current) != null) {
            // A studio line that did not come out right can be fixed from here.
            rows.add(ui.listRow(R.drawable.ic_edit, getString(R.string.fix_title), null, view -> {
                sheet.dismiss();
                openFix(current);
            }));
        }
        if (mode == Mode.PRACTICE || !rehearsing) {
            boolean on = handsFreeEnabled();
            rows.add(ui.listRow(R.drawable.ic_mic, getString(R.string.tool_hands_free),
                getString(R.string.tool_hands_free_detail), premium() ? ui.toggle(on) : ui.premiumBadge(), view -> {
                    if (!premium()) {
                        sheet.dismiss();
                    }
                    toggleHandsFree();
                    if (sheet.showing()) {
                        fillTools();
                    }
                }));
            boolean cue = preferences.getBoolean(TURN_CUE_PREFERENCE, true);
            rows.add(ui.listRow(R.drawable.ic_feedback, getString(R.string.tools_cue),
                getString(R.string.tools_cue_detail), ui.toggle(cue), view -> {
                    preferences.edit().putBoolean(TURN_CUE_PREFERENCE, !cue).apply();
                    toolsChanged();
                }));
        }
        if (sharedText()) {
            // A shared text: the cast's recordings, or the voices the actor picked in the app.
            boolean team = useTeamRecordings();
            rows.add(ui.listRow(R.drawable.ic_people, getString(R.string.team_voices_title),
                getString(team ? R.string.team_voices_on : R.string.team_voices_off), ui.toggle(team), view -> {
                    preferences.edit().putBoolean(TEAM_RECORDINGS_PREFIX + scriptId, !team).apply();
                    toolsChanged();
                }));
        }
        if (rehearsing) {
            rows.add(ui.listRow(R.drawable.ic_list, getString(R.string.tools_jump), null, view -> {
                sheet.dismiss();
                showOverview();
            }));
        }
        for (int i = 0; i < rows.size(); i++) {
            View line = ui.divider(0);
            list.addView(line, i == 0 ? spacedDivider() : (LinearLayout.LayoutParams) line.getLayoutParams());
            rows.get(i).setPadding(0, ui.dp(10), 0, ui.dp(10));
            list.addView(rows.get(i), Ui.matchWidth());
        }
    }

    private LinearLayout.LayoutParams spacedDivider() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, ui.dp(1)));
        params.topMargin = ui.dp(18);
        return params;
    }

    /** How fast partner lines are read, on top of each character's own pace. */
    private float readingSpeed() {
        float value = preferences.getFloat(SPEED_PREFERENCE, 1f);
        return value > 0.5f && value < 2f ? value : 1f;
    }

    private boolean sharedText() {
        return category.hasRoles() && scriptId != null && scriptId.startsWith(Ensemble.LOCAL_PREFIX);
    }

    // ---------------------------------------------------------------- Line editor

    private void editLines() {
        edits.clear();
        editingRoles = false;
        if (!category.hasRoles()) {
            editCurrent();
            return;
        }
        linesReturn = screen;
        show(Screen.LINES);
    }

    private void renderLines() {
        LinearLayout bar = topBar(R.drawable.ic_close, getString(R.string.edit_title), () -> show(linesReturn));
        LinearLayout undo = ui.button(getString(R.string.undo), 0, Kind.TEXT, view -> undoEdit());
        undo.setEnabled(!edits.isEmpty());
        undo.setAlpha(edits.isEmpty() ? 0.4f : 1f);
        bar.addView(undo);
        content.addView(editTabs(editingRoles ? 1 : 0), ui.spaced(4));

        LinearLayout done = ui.button(getString(R.string.edit_done), R.drawable.ic_check, Kind.PRIMARY,
            view -> show(linesReturn));
        done.setMinimumHeight(ui.dp(56));
        if (editingRoles) {
            content.addView(ui.text(getString(R.string.edit_roles_hint), Type.BODY, TEXT_SECONDARY), ui.spaced(16));
            List<View> rows = new ArrayList<>();
            for (String name : fullScene.roles) {
                int count = 0;
                for (Scene.Line line : fullScene.lines) {
                    count += line.role.equals(name) ? 1 : 0;
                }
                rows.add(ui.listRow(R.drawable.ic_person, name,
                    getResources().getQuantityString(R.plurals.line_count, count, count),
                    view -> renameSavedRole(name)));
            }
            content.addView(ui.box(rows), ui.spaced(12));
            footerBar().addView(done, Ui.matchWidth());
            return;
        }

        // Only the scene that is worked on; the whole play when none was picked.
        List<Scene.Line> lines = fullScene.lines;
        boolean one = sectionIndex >= 0 && sectionIndex < fullScene.sections.size();
        int from = one ? fullScene.sections.get(sectionIndex).start : 0;
        int to = one ? fullScene.sections.get(sectionIndex).end : lines.size();
        String section = "";
        for (int i = from; i < to; i++) {
            Scene.Line line = lines.get(i);
            boolean heading = !line.section.equals(section) && !line.section.isEmpty();
            if (heading) {
                content.addView(ui.text(line.section, Type.OVERLINE, TEXT_TERTIARY), ui.spaced(20));
            }
            section = line.section;
            content.addView(lineCard(i, line), ui.spaced(i == from && !heading ? 16 : 8));
        }

        LinearLayout row = horizontal();
        LinearLayout add = ui.button(getString(R.string.line_add), R.drawable.ic_add, Kind.TONAL,
            view -> editLine(to, to > 0 ? lines.get(to - 1) : null, true));
        add.setMinimumHeight(ui.dp(56));
        row.addView(add, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(done, weighted(10, ui));
        footerBar().addView(row, Ui.matchWidth());
    }

    private void undoEdit() {
        if (edits.isEmpty()) {
            return;
        }
        Edit before = edits.pop();
        if (before.role() != null) {
            pickRole(before.role());
        }
        saveText(before.text());
    }

    private LinearLayout lineCard(int index, Scene.Line line) {
        boolean mine = line.role.equals(role);
        LinearLayout card = ui.card(mine ? ACCENT_CONTAINER : SURFACE, view -> editLine(index, line, false));
        card.setBackground(ui.ripple(ui.shape(mine ? ACCENT_CONTAINER : SURFACE, 18), 0x22FFFFFF));
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(ui.dp(16), ui.dp(12), ui.dp(4), ui.dp(12));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView who = ui.text(line.role, Type.CAPTION, mine ? ACCENT : VIOLET);
        who.setTypeface(Ui.BOLD);
        words.addView(who);
        words.addView(ui.serif(line.text, 17, TEXT), ui.spaced(2));
        for (String note : line.notes) {
            TextView direction = ui.serif(note, 15, TEXT_TERTIARY);
            direction.setTypeface(Ui.SERIF_ITALIC);
            words.addView(direction, ui.spaced(4));
        }
        card.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout more = ui.iconButton(R.drawable.ic_more, getString(R.string.text_actions, line.role),
            TEXT_SECONDARY, 0, 48, null);
        more.setOnClickListener(view -> showLineMenu(view, index, line));
        card.addView(more);
        card.setOnLongClickListener(view -> {
            showLineMenu(more, index, line);
            return true;
        });
        return card;
    }

    private void showLineMenu(View anchor, int index, Scene.Line line) {
        PopupMenu menu = new PopupMenu(this, anchor, Gravity.END);
        menu.getMenu().add(0, 1, 0, R.string.line_edit);
        menu.getMenu().add(0, 2, 1, R.string.line_add_below);
        menu.getMenu().add(0, 3, 2, R.string.line_note_below);
        menu.getMenu().add(0, 4, 3, R.string.line_add_above);
        menu.getMenu().add(0, 5, 4, R.string.line_delete);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1 -> editLine(index, line, false);
                case 2 -> editLine(index + 1, line, true);
                case 3 -> addNote(index, line);
                case 4 -> editLine(index, line, true);
                case 5 -> deleteLine(index);
                default -> {
                    return false;
                }
            }
            return true;
        });
        menu.show();
    }

    /**
     * Opens the line dialog. With {@code insert} a new line goes in at {@code index}, taking the
     * scene of {@code near}; otherwise the line at {@code index} changes.
     */
    private void editLine(int index, Scene.Line near, boolean insert) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);

        form.addView(ui.text(getString(R.string.line_role), Type.LABEL, TEXT_SECONDARY));
        EditText roleField = field(R.string.line_role, insert ? suggestedRole(index) : near.role,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, 40);
        roleField.setSingleLine(true);
        form.addView(roleField, ui.spaced(6));
        android.widget.HorizontalScrollView roleScroll = new android.widget.HorizontalScrollView(this);
        roleScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout roles = horizontal();
        for (String name : fullScene.roles) {
            TextView option = ui.chip(name, TEXT, SURFACE_HIGHEST);
            option.setBackground(ui.ripple(ui.shape(SURFACE_HIGHEST, 999), 0x22FFFFFF));
            option.setOnClickListener(view -> {
                roleField.setText(name);
                roleField.setSelection(name.length());
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.rightMargin = ui.dp(6);
            roles.addView(option, params);
        }
        roleScroll.addView(roles);
        form.addView(roleScroll, ui.spaced(8));

        form.addView(ui.text(getString(R.string.line_text), Type.LABEL, TEXT_SECONDARY), ui.spaced(16));
        EditText textField = field(R.string.line_text, insert ? "" : near.text,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            4000);
        textField.setMinLines(3);
        textField.setGravity(Gravity.TOP | Gravity.START);
        textField.setTypeface(Ui.SERIF);
        form.addView(textField, ui.spaced(6));

        form.addView(ui.text(getString(R.string.line_notes), Type.LABEL, TEXT_SECONDARY), ui.spaced(16));
        EditText notesField = field(R.string.line_note, insert ? "" : TextUtils.join("\n", near.notes),
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            2000);
        notesField.setGravity(Gravity.TOP | Gravity.START);
        form.addView(notesField, ui.spaced(6));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(insert ? R.string.line_add : R.string.line_edit)
            .setView(scroll)
            .setPositiveButton(R.string.script_save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = roleField.getText().toString().trim().replaceAll("\\s+", " ");
            String spoken = textField.getText().toString().trim().replaceAll("\\s+", " ");
            if (!Scene.isRoleName(name)) {
                roleField.setError(getString(R.string.line_role_invalid));
                roleField.requestFocus();
                return;
            }
            if (spoken.isEmpty()) {
                textField.setError(getString(R.string.line_text_required));
                textField.requestFocus();
                return;
            }
            List<String> notes = new ArrayList<>();
            for (String note : notesField.getText().toString().split("\n")) {
                if (!note.trim().isEmpty()) {
                    notes.add(note.trim());
                }
            }
            List<Scene.Line> lines = new ArrayList<>(fullScene.lines);
            String section = near != null ? near.section : lines.isEmpty() ? "" : lines.get(lines.size() - 1).section;
            Scene.Line changed = Scene.Line.of(existingRole(name), spoken, section, notes);
            if (insert) {
                lines.add(Math.max(0, Math.min(index, lines.size())), changed);
            } else {
                lines.set(index, changed);
            }
            if (saveLines(lines)) {
                dialog.dismiss();
            }
        }));
        dialog.show();
    }

    // ---------------------------------------------------------------- Characters

    /** Saves the text with one character renamed or joined with another. */
    private interface RoleEdit {
        void apply(List<Scene.Line> lines, String from, String to);
    }

    private void renameSavedRole(String name) {
        renameRole(fullScene, name, (lines, from, to) -> {
            boolean merged = fullScene.roles.contains(to);
            VoiceCast.Part voice = currentCast().get(from);
            String previousRole = role;
            edits.push(new Edit(script, previousRole));
            if (from.equals(role)) {
                pickRole(to);
            }
            if (!saveText(Scene.toText(lines))) {
                edits.pop();
                pickRole(previousRole);
                return;
            }
            if (!merged && voice != null) {
                Map<String, VoiceCast.Part> cast = currentCast();
                cast.put(to, voice);
                VoiceCast.save(preferences, castKey(), cast);
            }
            showSnackbar(getString(R.string.role_renamed, from, to), getString(R.string.undo), this::undoEdit);
        });
    }

    private void renameRole(Scene parsed, String from, RoleEdit edit) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        form.addView(ui.text(getString(R.string.role_rename_hint), Type.BODY, TEXT_SECONDARY));
        EditText nameField = field(R.string.line_role, from,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, 40);
        nameField.setSingleLine(true);
        nameField.setSelection(nameField.length());
        form.addView(nameField, ui.spaced(12));

        List<String> others = new ArrayList<>(parsed.roles);
        others.remove(from);
        if (!others.isEmpty()) {
            form.addView(ui.text(getString(R.string.role_merge_into), Type.LABEL, TEXT_SECONDARY), ui.spaced(16));
            android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
            scroll.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = horizontal();
            for (String name : others) {
                TextView option = ui.chip(name, TEXT, SURFACE_HIGHEST);
                option.setBackground(ui.ripple(ui.shape(SURFACE_HIGHEST, 999), 0x22FFFFFF));
                option.setOnClickListener(view -> {
                    nameField.setText(name);
                    nameField.setSelection(name.length());
                });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
                params.rightMargin = ui.dp(6);
                chips.addView(option, params);
            }
            scroll.addView(chips);
            form.addView(scroll, ui.spaced(8));
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(from)
            .setView(form)
            .setPositiveButton(R.string.script_save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String typed = nameField.getText().toString().trim().replaceAll("\\s+", " ");
            if (!Scene.isRoleName(typed)) {
                nameField.setError(getString(R.string.line_role_invalid));
                nameField.requestFocus();
                return;
            }
            // Typing another character's name in any case merges into that character's spelling.
            String to = typed;
            for (String name : others) {
                if (name.toLowerCase(language.locale).equals(typed.toLowerCase(language.locale))) {
                    to = name;
                }
            }
            dialog.dismiss();
            hideKeyboard();
            if (to.equals(from)) {
                return;
            }
            List<Scene.Line> lines = new ArrayList<>();
            for (Scene.Line line : parsed.lines) {
                lines.add(line.role.equals(from)
                    ? Scene.Line.of(to, line.text, line.section, line.notes) : line);
            }
            edit.apply(lines, from, to);
        }));
        dialog.show();
    }

    /** A new line most likely belongs to whoever answers the line before it. */
    private String suggestedRole(int index) {
        List<Scene.Line> lines = fullScene.lines;
        if (index > 0 && index - 2 >= 0 && index - 2 < lines.size()) {
            return lines.get(index - 2).role;
        }
        return role == null ? "" : role;
    }

    /** Reuses the spelling of a character that already exists, whatever case was typed. */
    private String existingRole(String name) {
        for (String existing : fullScene.roles) {
            if (existing.toLowerCase(language.locale).equals(name.toLowerCase(language.locale))) {
                return existing;
            }
        }
        return name;
    }

    private void addNote(int index, Scene.Line line) {
        EditText noteField = field(R.string.line_note, "",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            2000);
        FrameLayout frame = new FrameLayout(this);
        frame.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        frame.addView(noteField);
        new AlertDialog.Builder(this)
            .setTitle(R.string.line_note_below)
            .setView(frame)
            .setPositiveButton(R.string.script_save, (dialog, which) -> {
                String note = noteField.getText().toString().trim().replaceAll("\\s+", " ");
                if (note.isEmpty()) {
                    return;
                }
                List<String> notes = new ArrayList<>(line.notes);
                notes.add(note);
                List<Scene.Line> lines = new ArrayList<>(fullScene.lines);
                lines.set(index, Scene.Line.of(line.role, line.text, line.section, notes));
                saveLines(lines);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
        noteField.requestFocus();
    }

    private void deleteLine(int index) {
        List<Scene.Line> lines = new ArrayList<>(fullScene.lines);
        lines.remove(index);
        if (saveLines(lines)) {
            showSnackbar(getString(R.string.line_deleted), getString(R.string.undo), this::undoEdit);
        }
    }

    private boolean saveLines(List<Scene.Line> lines) {
        if (lines.isEmpty()) {
            notifyUser(R.string.invalid_scene);
            return false;
        }
        edits.push(new Edit(script, role));
        if (!saveText(Scene.toText(lines))) {
            edits.pop();
            return false;
        }
        return true;
    }

    private boolean saveText(String text) {
        if (text.length() > textLimit()) {
            notifyUser(R.string.import_too_long);
            return false;
        }
        String title = scriptTitle.trim().isEmpty() ? getString(R.string.sample_title) : scriptTitle;
        scriptId = library.save(scriptId, title, text, category, language);
        Analytics.textSaved(this, preferences, "line_edit", category.name());
        scriptTitle = title;
        script = text;
        savedTitle = title;
        savedScript = text;
        fullScene = parseScript(text);
        if (sectionIndex >= fullScene.sections.size()) {
            sectionIndex = -1;
        }
        scene = fullScene.forSection(sectionIndex);
        reviewBase = null;
        position = Math.min(position, scene.lines.size());
        ensureRole();
        parsedCache.clear();
        render();
        return true;
    }

    // ---------------------------------------------------------------- Rehearsal navigation

    /** The next line of the actor's role after the current one, or -1 when there is none. */
    private int nextTurn() {
        return category.hasRoles() || mode == Mode.PRACTICE
            ? RehearsalOptions.nextOwnLine(scene.lines, role, position) : -1;
    }

    private void showOverview() {
        List<Scene.Line> lines = scene.lines;
        android.widget.ListView list = new android.widget.ListView(this);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setAdapter(new android.widget.BaseAdapter() {
            @Override
            public int getCount() {
                return lines.size();
            }

            @Override
            public Object getItem(int index) {
                return lines.get(index);
            }

            @Override
            public long getItemId(int index) {
                return index;
            }

            @Override
            public View getView(int index, View reuse, android.view.ViewGroup parent) {
                Scene.Line line = lines.get(index);
                boolean mine = mode == Mode.PRACTICE && line.role.equals(role);
                boolean current = index == position;
                int color = current ? Ui.ON_ACCENT : TEXT;
                LinearLayout item = horizontal();
                item.setGravity(Gravity.TOP);
                item.setPadding(ui.dp(14), ui.dp(12), ui.dp(16), ui.dp(12));
                item.setBackground(ui.shape(current ? ACCENT : mine ? ACCENT_CONTAINER : 0x00000000, 18));
                TextView number = ui.text(String.valueOf(index + 1), Type.CAPTION, current ? color : TEXT_TERTIARY);
                number.setTypeface(Ui.MEDIUM);
                number.setMinWidth(ui.dp(34));
                item.addView(number);
                LinearLayout words = new LinearLayout(MainActivity.this);
                words.setOrientation(LinearLayout.VERTICAL);
                TextView who = ui.text(current ? line.role + " · " + getString(R.string.line_here) : line.role,
                    Type.CAPTION, current ? color : mine ? ACCENT : VIOLET);
                who.setTypeface(Ui.BOLD);
                words.addView(who);
                TextView text = ui.serif(line.text, 16, color);
                text.setMaxLines(2);
                text.setEllipsize(TextUtils.TruncateAt.END);
                words.addView(text, ui.spaced(2));
                item.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
                FrameLayout spaced = new FrameLayout(MainActivity.this);
                spaced.setPadding(0, ui.dp(3), 0, ui.dp(3));
                spaced.addView(item);
                return spaced;
            }
        });
        openSheet(R.string.tools_jump, getString(R.string.action_close));
        list.setOnItemClickListener((parent, view, index, id) -> {
            sheet.dismiss();
            moveTo(index, true);
        });
        sheet.fill(list, Math.round(getResources().getDisplayMetrics().heightPixels * 0.66f));
        list.setSelection(Math.max(0, position - 2));
        sheet.show();
    }

    // ---------------------------------------------------------------- Resume

    private static final String RESUME_PREFIX = "resume_";

    private String resumeKey() {
        return RESUME_PREFIX + (scriptId == null ? "sample" : scriptId);
    }

    private static final String ROLE_PREFIX = "role_";

    private String roleKey() {
        return ROLE_PREFIX + castKey();
    }

    /** Picks the actor's role and remembers it for this text, so it is still picked next time. */
    private void pickRole(String value) {
        role = value;
        if (value == null) {
            preferences.edit().remove(roleKey()).apply();
        } else {
            preferences.edit().putString(roleKey(), value).apply();
        }
    }

    /** Saves where the rehearsal is, so the text can continue from there later; a finished scene clears it. */
    private void rememberPosition() {
        if (screen != Screen.REHEARSAL || reviewBase != null) {
            return;
        }
        if (position >= scene.lines.size()) {
            preferences.edit().remove(resumeKey()).apply();
            return;
        }
        if (position <= 0) {
            // Starting over keeps the old place until the new run moves past the first line.
            return;
        }
        try {
            preferences.edit().putString(LAST_REHEARSED, castKey()).putString(resumeKey(), new org.json.JSONObject()
                .put("section", sectionIndex)
                .put("title", sectionIndex >= 0 ? currentSectionTitle() : "")
                .put("position", position)
                .put("total", scene.lines.size())
                .put("role", role == null ? "" : role)
                .put("mode", mode.name())
                .toString()).apply();
        } catch (org.json.JSONException ignored) {
            // Resuming is a convenience; the rehearsal goes on without it.
        }
    }

    /** The saved place in this text, or null when there is none or the text no longer has it. */
    private org.json.JSONObject savedPosition() {
        String value = preferences.getString(resumeKey(), null);
        if (value == null || fullScene == null) {
            return null;
        }
        try {
            org.json.JSONObject saved = new org.json.JSONObject(value);
            int section = saved.optInt("section", -1);
            if (section >= fullScene.sections.size()) {
                return null;
            }
            int lines = fullScene.forSection(section).lines.size();
            return saved.optInt("position") > 0 && saved.optInt("position") < lines ? saved : null;
        } catch (org.json.JSONException error) {
            return null;
        }
    }

    private void resumeCard() {
        org.json.JSONObject saved = savedPosition();
        if (saved == null) {
            return;
        }
        int section = saved.optInt("section", -1);
        Scene target = fullScene.forSection(section);
        int line = saved.optInt("position");
        String savedRole = saved.optString("role");
        Mode savedMode = "LISTEN".equals(saved.optString("mode")) ? Mode.LISTEN : Mode.PRACTICE;
        StringBuilder detail = new StringBuilder(getString(R.string.line_progress, line + 1, target.lines.size()));
        if (section >= 0) {
            String title = fullScene.sections.get(section).title;
            detail.append(" · ").append(title.isEmpty() ? getString(R.string.untitled_scene, section + 1) : title);
        }
        if (category.hasRoles() && savedMode == Mode.PRACTICE && target.roles.contains(savedRole)) {
            detail.append(" · ").append(savedRole);
        }
        LinearLayout card = ui.card(ACCENT_CONTAINER, view -> continueSaved());
        card.setBackground(ui.ripple(ui.outlined(ACCENT_CONTAINER, 20, 0x80F4A98A), 0x22FFFFFF));
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(ui.iconTile(R.drawable.ic_play, Ui.ON_ACCENT, ACCENT, 44));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(ui.text(getString(R.string.resume_title), Type.SUBTITLE, ON_ACCENT_CONTAINER));
        TextView info = ui.text(detail.toString(), Type.BODY, ON_ACCENT_CONTAINER);
        info.setAlpha(0.8f);
        labels.addView(info, ui.spaced(2));
        TextView preview = ui.serif(target.lines.get(line).text, 14, ON_ACCENT_CONTAINER);
        preview.setAlpha(0.7f);
        preview.setMaxLines(2);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(preview, ui.spaced(4));
        card.addView(labels, weighted(14, ui));
        card.addView(ui.icon(R.drawable.ic_chevron_right, ON_ACCENT_CONTAINER, 22));
        content.addView(card, ui.spaced(12));
    }

    /** Goes on where the open text was left; stays on its page when that place is gone. */
    private void continueSaved() {
        org.json.JSONObject saved = savedPosition();
        if (saved == null) {
            return;
        }
        sectionIndex = saved.optInt("section", -1);
        scene = fullScene.forSection(sectionIndex);
        reviewBase = null;
        mode = "LISTEN".equals(saved.optString("mode")) ? Mode.LISTEN : Mode.PRACTICE;
        if (scene.roles.contains(saved.optString("role"))) {
            role = saved.optString("role");
        }
        ensureRole();
        resetReport();
        beginRehearsal(saved.optInt("position"));
    }

    private void showRoleOptions() {
        String[] choices = scene.roles.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle(R.string.choose_practice_role)
            .setSingleChoiceItems(choices, scene.roles.indexOf(role), (dialog, index) -> {
                pickRole(choices[index]);
                dialog.dismiss();
                render();
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    private int visibilityLabel(Visibility value) {
        return switch (value) {
            case FULL -> R.string.visibility_full;
            case HINT -> R.string.visibility_hint;
            case INITIALS -> R.string.visibility_initials;
            case HIDDEN -> R.string.visibility_hidden;
        };
    }

    // ---------------------------------------------------------------- Reader

    private void renderReader() {
        topBar(R.drawable.ic_back, scriptTitle, () -> show(Screen.SETUP));
        SpannableStringBuilder transcript = new SpannableStringBuilder();
        String previousSection = "";
        for (Scene.Line line : scene.lines) {
            if (!line.section.isEmpty() && !line.section.equals(previousSection)) {
                if (transcript.length() > 0) {
                    transcript.append("\n");
                }
                int start = transcript.length();
                transcript.append(line.section.toUpperCase(Locale.getDefault())).append("\n\n");
                transcript.setSpan(new TypefaceSpan("sans-serif-medium"), start, transcript.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                transcript.setSpan(new RelativeSizeSpan(0.7f), start, transcript.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                transcript.setSpan(new ForegroundColorSpan(TEXT_TERTIARY), start, transcript.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                previousSection = line.section;
            }
            for (String note : line.notes) {
                appendStyled(transcript, note + "\n", Typeface.ITALIC, TEXT_TERTIARY);
            }
            if (category.hasRoles()) {
                int start = transcript.length();
                transcript.append(line.role).append("\n");
                boolean mine = line.role.equals(role);
                transcript.setSpan(new TypefaceSpan("sans-serif-medium"), start, transcript.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                transcript.setSpan(new RelativeSizeSpan(0.72f), start, transcript.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                transcript.setSpan(new ForegroundColorSpan(mine ? ACCENT : VIOLET), start, transcript.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            transcript.append(line.text).append("\n\n");
        }
        TextView manuscript = ui.serif(transcript, 19, TEXT);
        manuscript.setLineSpacing(ui.dp(5), 1);
        manuscript.setTextIsSelectable(true);
        content.addView(manuscript, ui.spaced(8));
    }

    private void appendStyled(SpannableStringBuilder text, String value, int style, int color) {
        int start = text.length();
        text.append(value);
        text.setSpan(new StyleSpan(style), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new ForegroundColorSpan(color), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    // ---------------------------------------------------------------- Rehearsal

    private void renderRehearsal() {
        int total = scene.lines.size();
        if (position == total) {
            renderCompleted(total);
            return;
        }
        screenRoot.setBackgroundColor(Ui.STAGE);
        String title = reviewBase != null ? getString(R.string.done_struggled_title)
            : hasNamedSections() && sectionIndex >= 0 ? currentSectionTitle() : scriptTitle;
        LinearLayout bar = topBar(R.drawable.ic_close, title, () -> show(Screen.SETUP));
        TextView counter = ui.text(getString(R.string.line_progress, position + 1, total), Type.LABEL, TEXT);
        counter.setTypeface(Ui.BOLD);
        counter.setPadding(ui.dp(8), 0, ui.dp(12), 0);
        counter.setContentDescription(getString(R.string.line_counter, position + 1, total));
        bar.addView(counter);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, ui.dp(6));
        progressParams.setMargins(ui.dp(20), 0, ui.dp(20), 0);
        header.addView(ui.progress(position, total), progressParams);

        Scene.Line line = scene.lines.get(position);
        boolean myTurn = isMyTurn();
        String name = RoleNames.proper(line.role, language.locale);
        TextView status = ui.text(!category.hasRoles()
            ? getString(myTurn ? R.string.solo_your_turn : R.string.turn_reading)
            : getString(myTurn ? R.string.turn_mine : R.string.turn_partner, name), Type.HEADLINE, myTurn ? ACCENT : VIOLET);
        status.setTextSize(22);
        status.setPadding(ui.dp(24), ui.dp(18), ui.dp(24), ui.dp(6));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        header.addView(status, Ui.matchWidth());

        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(16));
        if (position > 0) {
            content.addView(sideLine(scene.lines.get(position - 1).text));
        }
        String shown = myTurn && !revealLine ? lineVisibility.visibleText(line.text) : line.text;
        LinearLayout now = new LinearLayout(this);
        now.setOrientation(LinearLayout.VERTICAL);
        if (!line.notes.isEmpty()) {
            TextView directions = ui.serif(TextUtils.join("\n", line.notes), 17, TEXT_SECONDARY);
            directions.setTypeface(Ui.SERIF_ITALIC);
            directions.setPadding(0, 0, 0, ui.dp(6));
            now.addView(directions);
        }
        // Long lines are set smaller, so more of them is in view at once.
        int size = shown.length() > 400 ? 22 : shown.length() > 160 ? 26 : 32;
        if (!myTurn && activeUtterance != null) {
            SungText sung = new SungText(this, meter, 0x66F5F2F8);
            styleLine(sung, size, TEXT);
            sung.sing(line.text);
            now.addView(sung, Ui.matchWidth());
        } else {
            TextView dialogue = new TextView(this);
            styleLine(dialogue, shown.isEmpty() ? 24 : size, shown.isEmpty() ? TEXT_TERTIARY : TEXT);
            dialogue.setText(shown.isEmpty() ? getString(R.string.line_hidden) : shown);
            now.addView(dialogue, Ui.matchWidth());
        }
        content.addView(now, ui.spaced(position > 0 ? 22 : 0));
        if (position + 1 < total) {
            Scene.Line ahead = scene.lines.get(position + 1);
            boolean mineNext = mode == Mode.PRACTICE && ahead.role.equals(role);
            content.addView(sideLine(mineNext && lineVisibility != Visibility.FULL
                ? getString(R.string.line_yours) : ahead.text), ui.spaced(22));
        }
        slideIn();

        footer.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(16));
        boolean listens = myTurn && handsFreeEnabled();
        WaveView.Motion motion = myTurn ? listens && !listeningPaused ? WaveView.Motion.LISTENING
            : WaveView.Motion.WAITING : activeUtterance != null ? WaveView.Motion.READING : WaveView.Motion.STILL;
        LinearLayout.LayoutParams waveParams = new LinearLayout.LayoutParams(-1, ui.dp(68));
        waveParams.setMargins(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(6));
        footer.addView(new WaveView(this, meter, motion, myTurn ? ACCENT : VIOLET), waveParams);
        addHint(myTurn, listens);
        addRehearsalTools(line, myTurn);

        LinearLayout row = horizontal();
        FrameLayout previous = ui.iconButton(R.drawable.ic_previous, getString(R.string.previous_line),
            position > 0 ? TEXT : TEXT_TERTIARY, SURFACE_HIGHEST, 64, view -> {
                if (position > 0) {
                    markRetry(position - 1);
                    markRetry(position);
                    moveTo(position - 1, false);
                }
            });
        previous.setEnabled(position > 0);
        previous.setAlpha(position > 0 ? 1f : 0.5f);
        previous.setTag(TIP_PREVIOUS);
        row.addView(previous);
        LinearLayout next = ui.button(getString(R.string.next_line), R.drawable.ic_next, Kind.PRIMARY,
            view -> moveTo(position + 1, true));
        next.setMinimumHeight(ui.dp(64));
        next.setTag(TIP_NEXT);
        row.addView(next, weighted(10, ui));
        footer.addView(row, ui.spaced(12));
    }

    private void styleLine(TextView view, int size, int color) {
        view.setTypeface(Ui.SERIF_MEDIUM);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setLineSpacing(0, 1.12f);
    }

    /** The line before or after the current one. */
    private TextView sideLine(String text) {
        TextView view = ui.serif(text, 17, TEXT_TERTIARY);
        view.setMaxLines(3);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    /** A new line comes up from below, like the next line of a song. */
    private void slideIn() {
        String key = scrollKey();
        if (!key.equals(shownLine) && WaveView.animationsOn(this)) {
            content.setTranslationY(ui.dp(46));
            content.setAlpha(0.2f);
            content.animate().translationY(0).alpha(1).setDuration(380)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        }
        shownLine = key;
    }

    private void addHint(boolean myTurn, boolean listens) {
        heardView = null;
        TextView hint = ui.text("", Type.BODY, TEXT_SECONDARY);
        hint.setGravity(Gravity.CENTER);
        hint.setMaxLines(3);
        hint.setEllipsize(TextUtils.TruncateAt.START);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        footer.addView(hint, Ui.matchWidth());
        if (listens) {
            heardView = hint;
            updateListeningPanel();
            if (listeningPaused) {
                LinearLayout again = ui.button(getString(R.string.listen_again), R.drawable.ic_mic, Kind.TEXT, view -> {
                    listenIfNeeded();
                    render();
                });
                again.setMinimumHeight(ui.dp(48));
                footer.addView(again, Ui.matchWidth());
            }
        } else {
            hint.setText(myTurn ? R.string.speak_then_continue : speechMessage());
        }
        // A long wait for the actor's next line: jump to three lines before it to hear the cues.
        // Listening, too: the app reads every part, and the actor's own lines come up in their turn.
        int away = myTurn ? -1 : nextTurn() - position;
        if (away > 3) {
            LinearLayout skip = ui.button(getResources().getQuantityString(R.plurals.jump_to_turn, away, away),
                0, Kind.TEXT, view -> moveTo(position + away - 3, true));
            skip.setMinimumHeight(ui.dp(48));
            footer.addView(skip, Ui.matchWidth());
        }
    }

    private void addRehearsalTools(Scene.Line line, boolean myTurn) {
        LinearLayout tools = horizontal();
        if (mode == Mode.PRACTICE) {
            stageTool(tools, R.drawable.ic_eye, R.string.tool_my_line,
                ReadyScreens.visibilityNames(this)[lineVisibility.ordinal()], true, view -> showVisibilityChoice());
        }
        if (myTurn) {
            boolean covered = lineVisibility != Visibility.FULL && !revealLine;
            stageTool(tools, R.drawable.ic_lightbulb, R.string.tool_hint,
                getString(covered ? R.string.tool_hint_show : R.string.tool_hint_shown), covered, view -> {
                    revealLine = true;
                    revealedLines.add(position);
                    render();
                });
        } else {
            boolean playing = activeUtterance != null;
            boolean can = playing || speechState == SpeechState.READY || useAiVoice() || castRecording(line) != null
                || studioAudio(line) != null;
            stageTool(tools, playing ? R.drawable.ic_stop : R.drawable.ic_play, R.string.tool_partner,
                getString(playing ? R.string.tool_partner_stop : R.string.tool_partner_again), can, view -> {
                    if (activeUtterance == null) {
                        playCurrent();
                    } else {
                        cancelSpeech();
                        render();
                    }
                });
        }
        if (mode == Mode.PRACTICE) {
            boolean on = handsFreeEnabled();
            stageTool(tools, on ? R.drawable.ic_mic : R.drawable.ic_mic_off, R.string.tool_hands_free,
                getString(on ? R.string.tool_on : R.string.tool_off), true, view -> toggleHandsFree());
        } else {
            stageTool(tools, R.drawable.ic_list, R.string.edit_lines_tab,
                getString(R.string.line_progress, position + 1, scene.lines.size()), true, view -> showOverview());
        }
        stageTool(tools, R.drawable.ic_settings, R.string.tool_tools, getString(R.string.tool_tools_detail), true,
            view -> showTools()).setTag(TIP_FLOW);
        footer.addView(tools, ui.spaced(12));
    }

    private LinearLayout stageTool(LinearLayout row, int drawable, int title, String value, boolean enabled,
        View.OnClickListener action) {
        LinearLayout tool = new LinearLayout(this);
        tool.setOrientation(LinearLayout.VERTICAL);
        tool.setGravity(Gravity.CENTER);
        tool.setMinimumHeight(ui.dp(80));
        tool.setPadding(ui.dp(3), ui.dp(9), ui.dp(3), ui.dp(9));
        tool.setBackground(ui.ripple(ui.shape(SURFACE_HIGH, 20), 0x22FFFFFF));
        tool.addView(ui.icon(drawable, TEXT, 24));
        for (int i = 0; i < 2; i++) {
            TextView label = ui.text(i == 0 ? getString(title) : value, Type.CAPTION, i == 0 ? TEXT : TEXT_SECONDARY);
            label.setTypeface(i == 0 ? Ui.BOLD : Ui.REGULAR);
            label.setSingleLine(true);
            label.setGravity(Gravity.CENTER);
            label.setEllipsize(TextUtils.TruncateAt.END);
            if (Build.VERSION.SDK_INT >= 26) {
                label.setEllipsize(null);
                label.setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            }
            tool.addView(label, new LinearLayout.LayoutParams(-1, ui.dp(19)));
        }
        tool.setContentDescription(getString(title) + ", " + value);
        tool.setClickable(true);
        tool.setFocusable(true);
        tool.setEnabled(enabled);
        tool.setAlpha(enabled ? 1f : 0.5f);
        tool.setOnClickListener(action);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.leftMargin = row.getChildCount() > 0 ? ui.dp(8) : 0;
        row.addView(tool, params);
        return tool;
    }

    private void renderCompleted(int total) {
        topBar(R.drawable.ic_close, null, () -> show(Screen.SETUP));
        boolean practised = mode == Mode.PRACTICE && total > 0;
        Set<Integer> struggled = practised ? struggledLines() : Collections.emptySet();
        TextView title = ui.text(getString(category.hasRoles() ? R.string.done_title : R.string.done_title_solo),
            Type.DISPLAY, TEXT);
        title.setTextSize(40);
        title.setLineSpacing(0, 0.95f);
        content.addView(title, ui.spaced(12));
        content.addView(ui.text(!practised ? getString(R.string.completed_detail, total) : struggled.isEmpty()
            ? getString(R.string.results_clean) : getString(R.string.done_struggled, struggled.size(), total),
            Type.TITLE, TEXT_SECONDARY), ui.spaced(8));

        if (!struggled.isEmpty()) {
            LinearLayout heading = horizontal();
            heading.addView(ui.text(getString(R.string.done_struggled_title), Type.SUBTITLE, TEXT),
                new LinearLayout.LayoutParams(0, -2, 1));
            if (!premium()) {
                heading.addView(ui.premiumBadge());
            }
            content.addView(heading, ui.spaced(28));
            if (premium()) {
                addStruggledLines(struggled);
            } else {
                LinearLayout teaser = ui.card(SURFACE, view -> showPaywall(R.string.premium_review));
                teaser.addView(ui.text(getString(R.string.premium_review_description), Type.BODY, TEXT_SECONDARY));
                content.addView(teaser, ui.spaced(12));
            }
        }

        content.addView(ui.text(getString(R.string.done_next), Type.SUBTITLE, TEXT), ui.spaced(28));
        List<View> rows = new ArrayList<>();
        if (practised && lineVisibility != Visibility.HIDDEN) {
            Visibility harder = Visibility.values()[lineVisibility.ordinal() + 1];
            rows.add(ui.listRow(R.drawable.ic_eye, getString(R.string.done_harder), getString(switch (harder) {
                case HINT -> R.string.done_harder_word;
                case INITIALS -> R.string.done_harder_letters;
                default -> R.string.done_harder_none;
            }), view -> {
                lineVisibility = harder;
                restartRun();
            }));
        }
        rows.add(ui.listRow(R.drawable.ic_video, getString(R.string.film_title), getString(R.string.done_film_detail),
            premium() ? ui.icon(R.drawable.ic_chevron_right, TEXT_TERTIARY, 22) : ui.premiumBadge(), view -> film()));
        if (!struggled.isEmpty()) {
            rows.add(ui.listRow(R.drawable.ic_replay, getString(R.string.restart), null, view -> restartRun()));
        }
        if (total > 0) {
            rows.add(ui.listRow(R.drawable.ic_previous, getString(R.string.previous_line), null,
                view -> moveTo(position - 1, false)));
        }
        content.addView(ui.box(rows), ui.spaced(12));

        LinearLayout actions = footerBar();
        LinearLayout main = struggled.isEmpty()
            ? ui.button(getString(R.string.restart), R.drawable.ic_replay, Kind.PRIMARY, view -> restartRun())
            : ui.button(struggled.size() == 1 ? getString(R.string.results_practice_one)
                : getString(R.string.results_practice, struggled.size()), R.drawable.ic_play, Kind.PRIMARY,
                view -> {
                    if (premium()) {
                        startReview(struggled);
                    } else {
                        showPaywall(R.string.premium_review);
                    }
                });
        main.setMinimumHeight(ui.dp(56));
        actions.addView(main, Ui.matchWidth());
        LinearLayout finish = ui.button(getString(R.string.finish_today), 0, Kind.TEXT, view -> returnToLibrary());
        actions.addView(finish, ui.spaced(4));
    }

    private void restartRun() {
        resetReport();
        moveTo(0, true);
    }

    private void addStruggledLines(Set<Integer> struggled) {
        int shown = 0;
        for (int index : struggled) {
            if (shown++ == 6) {
                break;
            }
            LinearLayout item = ui.card(SURFACE, null);
            item.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16));
            TextView text = ui.serif(scene.lines.get(index).text, 20, TEXT);
            text.setMaxLines(3);
            text.setEllipsize(TextUtils.TruncateAt.END);
            item.addView(text);
            List<String> reasons = new ArrayList<>();
            if (revealedLines.contains(index)) {
                reasons.add(getString(R.string.reason_hint_long));
            }
            if (retriedLines.contains(index)) {
                reasons.add(getString(R.string.reason_retry_long));
            }
            if (missedLines.contains(index)) {
                reasons.add(getString(R.string.reason_missed_long));
            }
            item.addView(ui.text(TextUtils.join(" · ", reasons), Type.BODY, ON_ACCENT_CONTAINER), ui.spaced(4));
            content.addView(item, ui.spaced(10));
        }
    }

    // ---------------------------------------------------------------- Premium

    private boolean premium() {
        return Premium.isActive(preferences);
    }

    private boolean handsFreeEnabled() {
        return premium() && preferences.getBoolean(HANDS_FREE_PREFERENCE, false)
            && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** A row for a Premium feature: opens it on Premium, shows a lock and the paywall otherwise. */
    private LinearLayout premiumRow(int drawable, int title, String value, View trailing, Runnable open) {
        if (!premium()) {
            return ui.listRow(drawable, getString(title), value, ui.premiumBadge(), view -> showPaywall(title));
        }
        if (trailing != null) {
            return ui.listRow(drawable, getString(title), value, trailing, view -> open.run());
        }
        return ui.listRow(drawable, getString(title), value, view -> open.run());
    }

    private void showPaywall(int feature) {
        new AlertDialog.Builder(this)
            .setTitle(feature)
            .setMessage(getString(R.string.paywall_message, getString(feature)))
            .setPositiveButton(R.string.paywall_open, (dialog, which) -> openPremium())
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void setPremium(boolean active) {
        Premium.setTesting(preferences, active);
        if (!active) {
            stopListening();
        }
        notifyUser(active ? R.string.premium_now_on : R.string.premium_now_off);
        render();
    }

    private void renderPremium() {
        boolean active = premium();
        topBar(R.drawable.ic_close, null, () -> show(premiumReturn, false));
        boolean plusOwned = Billing.PLUS.equals(billing.ownedProduct());
        content.addView(ui.text(getString(!active ? R.string.premium_headline
            : plusOwned ? R.string.premium_plus_active_title : R.string.premium_active_title),
            Type.DISPLAY, TEXT), ui.spaced(8));
        if (active) {
            content.addView(ui.text(getString(R.string.premium_active_description), Type.BODY_LARGE, TEXT_SECONDARY),
                ui.spaced(6));
        }
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        feature(list, R.drawable.ic_volume, R.string.premium_voices, R.string.premium_voices_description);
        feature(list, R.drawable.ic_mic, R.string.premium_voice_cue, R.string.premium_voice_cue_description);
        feature(list, R.drawable.ic_video, R.string.premium_video, R.string.premium_video_description);
        feature(list, R.drawable.ic_insights, R.string.premium_review, R.string.premium_review_description);
        content.addView(list, ui.spaced(12));
        if (active) {
            content.addView(ui.text(getString(R.string.premium_where), Type.BODY, TEXT_TERTIARY), ui.spaced(16));
            if (Premium.isPurchased(preferences)) {
                content.addView(ui.button(getString(R.string.billing_manage), 0, Kind.OUTLINE,
                    view -> manageSubscription()), ui.spaced(20));
            }
            if (Premium.isPurchased(preferences) && !plusOwned && (billing.plan(Billing.PLUS, Billing.MONTHLY) != null
                || billing.plan(Billing.PLUS, Billing.YEARLY) != null)) {
                // Premium owners can move up to Premium Plus for more scripts a month.
                content.addView(ui.text(getString(R.string.premium_upgrade), Type.TITLE, TEXT), ui.spaced(28));
                content.addView(ui.text(getString(R.string.tier_plus_detail), Type.BODY, TEXT_SECONDARY),
                    ui.spaced(4));
                renderPlans(Billing.PLUS);
            }
        } else {
            renderPlans(null);
        }

        if (Premium.canSwitchForTesting(this)) {
            boolean testing = Premium.isTesting(preferences);
            LinearLayout note = ui.card(SURFACE, null);
            note.addView(ui.text(getString(R.string.premium_test_title), Type.SUBTITLE, TEXT));
            note.addView(ui.text(getString(R.string.premium_test_description), Type.BODY, TEXT_SECONDARY),
                ui.spaced(6));
            note.addView(ui.button(getString(testing ? R.string.premium_switch_off : R.string.premium_switch_on),
                0, Kind.TONAL, view -> setPremium(!testing)), ui.wrapSpaced(12));
            content.addView(note, ui.spaced(24));
        }
    }

    /**
     * The plans to buy: with {@code onlyProduct} null, a choice between Premium and Premium Plus
     * first; with {@link Billing#PLUS}, Premium Plus only, to upgrade.
     */
    private void renderPlans(String onlyProduct) {
        footerBar();
        Billing.Status status = billing.status();
        boolean upgrade = onlyProduct != null;
        if (!upgrade && billing.plan(Billing.PLUS, Billing.MONTHLY) == null
            && billing.plan(Billing.PLUS, Billing.YEARLY) == null) {
            plusChosen = false;
        }
        String product = upgrade ? onlyProduct : plusChosen ? Billing.PLUS : Billing.PRODUCT;
        Billing.Plan yearly = billing.plan(product, Billing.YEARLY);
        Billing.Plan monthly = billing.plan(product, Billing.MONTHLY);
        boolean plusOffered = billing.plan(Billing.PLUS, Billing.MONTHLY) != null
            || billing.plan(Billing.PLUS, Billing.YEARLY) != null;
        if (!upgrade && plusOffered && (yearly != null || monthly != null)) {
            LinearLayout tiers = new LinearLayout(this);
            tiers.setOrientation(LinearLayout.VERTICAL);
            tiers.addView(tierCard(R.string.tier_premium, R.string.tier_premium_detail, !plusChosen, () -> {
                plusChosen = false;
                render();
            }));
            tiers.addView(tierCard(R.string.tier_plus, R.string.tier_plus_detail, plusChosen, () -> {
                plusChosen = true;
                render();
            }), ui.spaced(10));
            content.addView(tiers, ui.spaced(20));
        } else if (!upgrade && (yearly != null || monthly != null)) {
            // Only Premium is sold: nothing to choose, but its monthly allowance is still said.
            content.addView(ui.text(getString(R.string.tier_premium_detail), Type.BODY, TEXT_SECONDARY), ui.spaced(20));
        }
        if (billing.isPending()) {
            content.addView(ui.text(getString(R.string.billing_pending), Type.BODY_LARGE, ON_ACCENT_CONTAINER),
                ui.spaced(10));
        }
        Billing.Plan chosen = monthlyChosen && monthly != null || yearly == null ? monthly : yearly;
        if (chosen == null) {
            LinearLayout card = ui.card(SURFACE, null);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            boolean loading = status == Billing.Status.CONNECTING;
            if (loading) {
                ProgressBar spinner = new ProgressBar(this);
                spinner.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
                card.addView(spinner, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
            }
            TextView message = ui.text(getString(loading ? R.string.billing_loading : R.string.billing_unavailable),
                Type.BODY, TEXT_SECONDARY);
            card.addView(message, weighted(loading ? 14 : 0, ui));
            if (!loading) {
                card.addView(ui.button(getString(R.string.billing_retry), 0, Kind.TEXT, view -> {
                    billing.connect();
                    render();
                }));
            }
            content.addView(card, ui.spaced(20));
        } else {
            if (yearly != null) {
                content.addView(planCard(yearly, R.string.plan_yearly, chosen == yearly, () -> {
                    monthlyChosen = false;
                    render();
                }), ui.spaced(20));
            }
            if (monthly != null) {
                content.addView(planCard(monthly, R.string.plan_monthly, chosen == monthly, () -> {
                    monthlyChosen = true;
                    render();
                }), ui.spaced(10));
            }
            LinearLayout buy = ui.button(getString(upgrade ? R.string.premium_upgrade : R.string.premium_go), 0,
                Kind.PRIMARY, view -> {
                if (!billing.purchase(this, chosen)) {
                    notifyUser(R.string.billing_failed);
                }
            });
            buy.setMinimumHeight(ui.dp(56));
            footer.addView(buy, Ui.matchWidth());
        }
        TextView terms = ui.text(getString(R.string.premium_cancel_any), Type.CAPTION, TEXT_SECONDARY);
        terms.setGravity(Gravity.CENTER);
        LinearLayout restore = ui.button(getString(R.string.billing_restore), 0, Kind.TEXT, view -> {
            billing.restore();
            notifyUser(R.string.billing_loading);
        });
        footer.addView(terms, ui.spaced(chosen == null ? 0 : 10));
        footer.addView(restore, Ui.matchWidth());
    }

    /** Premium or Premium Plus, with how many scripts a month it gives studio voices for. */
    private LinearLayout tierCard(int name, int detail, boolean chosen, Runnable pick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12));
        GradientDrawable surface = ui.shape(chosen ? ACCENT_CONTAINER : BACKGROUND, 22);
        surface.setStroke(ui.dp(2), chosen ? ACCENT : SURFACE_HIGHEST);
        card.setBackground(ui.ripple(surface, 0x22FFFFFF));
        card.addView(ui.text(getString(name), Type.TITLE, TEXT));
        card.addView(ui.text(getString(detail), Type.BODY, chosen ? ON_ACCENT_CONTAINER : TEXT_SECONDARY));
        card.setContentDescription(getString(name) + ", " + getString(detail));
        card.setClickable(true);
        card.setFocusable(true);
        card.setSelected(chosen);
        card.setOnClickListener(view -> pick.run());
        return card;
    }

    private LinearLayout planCard(Billing.Plan plan, int name, boolean chosen, Runnable pick) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(ui.dp(68));
        card.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12));
        GradientDrawable surface = ui.shape(chosen ? ACCENT_CONTAINER : BACKGROUND, 22);
        surface.setStroke(ui.dp(2), chosen ? ACCENT : SURFACE_HIGHEST);
        card.setBackground(ui.ripple(surface, 0x22FFFFFF));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(ui.text(getString(name), Type.TITLE, TEXT));
        String trial = trialLabel(plan.trial);
        String detail = plan.basePlan.equals(Billing.YEARLY) ? getString(R.string.plan_best_value) : null;
        detail = trial == null ? detail : detail == null ? trial : detail + " · " + trial;
        if (detail != null) {
            labels.addView(ui.text(detail, Type.BODY, chosen ? ON_ACCENT_CONTAINER : TEXT_SECONDARY));
        }
        card.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        TextView price = ui.text(priceLabel(plan), Type.SUBTITLE, TEXT);
        price.setGravity(Gravity.END);
        price.setMaxWidth(ui.dp(170));
        card.addView(price);
        card.setContentDescription(getString(name) + ", " + priceLabel(plan) + (detail == null ? "" : ", " + detail));
        card.setClickable(true);
        card.setFocusable(true);
        card.setSelected(chosen);
        card.setOnClickListener(view -> pick.run());
        return card;
    }

    private String priceLabel(Billing.Plan plan) {
        int[] period = Billing.duration(plan.period);
        if (period == null || period[0] != 1) {
            return plan.price;
        }
        return switch ((char) period[1]) {
            case 'W' -> getString(R.string.price_per_week, plan.price);
            case 'M' -> getString(R.string.price_per_month, plan.price);
            case 'Y' -> getString(R.string.price_per_year, plan.price);
            default -> plan.price;
        };
    }

    private String trialLabel(String period) {
        int[] trial = Billing.duration(period);
        if (trial == null) {
            return null;
        }
        int amount = trial[0];
        return switch ((char) trial[1]) {
            case 'D' -> getResources().getQuantityString(R.plurals.trial_days, amount, amount);
            case 'W' -> getResources().getQuantityString(R.plurals.trial_weeks, amount, amount);
            case 'M' -> getResources().getQuantityString(R.plurals.trial_months, amount, amount);
            default -> null;
        };
    }

    private void manageSubscription() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(
            "https://play.google.com/store/account/subscriptions?sku="
                + (billing.ownedProduct() == null ? Billing.PRODUCT : billing.ownedProduct())
                + "&package=" + getPackageName()));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            notifyUser(R.string.billing_failed);
        }
    }

    private void onBillingChanged() {
        studio.setSubscriptionTokens(billing.subscriptionTokens());
        if (!premium()) {
            stopListening();
        }
        if (screen == Screen.PREMIUM || onProfile() || screen == Screen.SETUP) {
            render();
        }
    }

    // ---------------------------------------------------------------- Character voices

    private String castKey() {
        return scriptId == null ? "sample" : scriptId;
    }

    private List<String> castVoiceNames() {
        List<String> names = new ArrayList<>();
        for (Voice voice : castVoices()) {
            names.add(voice.getName());
        }
        return names;
    }

    private Map<String, VoiceCast.Part> currentCast() {
        List<String> roles = fullScene == null ? Collections.emptyList() : fullScene.roles;
        return VoiceCast.load(preferences, castKey(), roles, castVoiceNames(), studio.genders(roles));
    }

    private Voice defaultVoice(ScriptLanguage target) {
        int index = selectedVoiceIndex(target);
        return index > 0 ? offlineVoices(target).get(index - 1) : null;
    }

    private Voice defaultVoice() {
        return defaultVoice(language);
    }

    private String voiceLabel(String name) {
        if (name.isEmpty()) {
            return getString(R.string.voice_default);
        }
        List<Voice> voices = castVoices();
        for (int i = 0; i < voices.size(); i++) {
            Voice voice = voices.get(i);
            if (voice.getName().equals(name)) {
                String label = getString(R.string.voice_option, i + 1);
                return voice.isNetworkConnectionRequired() ? getString(R.string.voice_online, label) : label;
            }
        }
        return getString(R.string.voice_default);
    }

    private void renderVoices() {
        LinearLayout bar = topBar(R.drawable.ic_back, getString(R.string.voices_title), () -> show(Screen.SETUP));
        // One voice reads the lines, so only its choices are shown: studio, AI or device voices.
        boolean studioCast = studioCastShown() && category.hasRoles();
        boolean ai = !studioCast && useAiVoice();
        LinearLayout actions = footerBar();
        if (castCheck && studioCast) {
            LinearLayout check = ui.card(ACCENT_CONTAINER, null);
            check.addView(ui.text(getString(R.string.cast_check_title), Type.SUBTITLE, ON_ACCENT_CONTAINER));
            check.addView(ui.text(getString(guessingCast ? R.string.cast_check_guessing : R.string.cast_check_body),
                Type.BODY, ON_ACCENT_CONTAINER), ui.spaced(4));
            content.addView(check, ui.spaced(8));
            LinearLayout confirm = ui.button(getString(R.string.cast_check_confirm), R.drawable.ic_check, Kind.PRIMARY,
                view -> confirmCastAndPrepare());
            confirm.setMinimumHeight(ui.dp(56));
            confirm.setEnabled(!guessingCast);
            confirm.setAlpha(guessingCast ? 0.5f : 1f);
            actions.addView(confirm, Ui.matchWidth());
        } else {
            LinearLayout done = ui.button(getString(R.string.tools_done), R.drawable.ic_check, Kind.PRIMARY,
                view -> show(Screen.SETUP));
            done.setMinimumHeight(ui.dp(56));
            actions.addView(done, Ui.matchWidth());
            addEngineCards(studioCast ? Engine.STUDIO : ai || voiceEngine() == Engine.AI ? Engine.AI : Engine.DEVICE);
            LinearLayout extras = ui.card(SURFACE, null);
            extras.setPadding(0, 0, 0, 0);
            addVoiceRows(extras);
            if (extras.getChildCount() > 0) {
                content.addView(extras, ui.spaced(12));
            }
        }
        if (!category.hasRoles()) {
            return;
        }

        if (!premium() && !studioCast) {
            // The free plan reads every character with the same device voice.
            content.addView(ui.box(List.of(ui.listRow(R.drawable.ic_people, getString(R.string.cast_title),
                getString(R.string.cast_value), ui.premiumBadge(), view -> showPaywall(R.string.cast_title)))),
                ui.spaced(28));
            return;
        }
        sectionLabel(R.string.cast_title);
        barAction(bar, R.drawable.ic_replay, R.string.cast_auto, view -> {
            VoiceCast.reset(preferences, castKey());
            render();
        });
        if (!studioCast && !ai && speechState != SpeechState.READY) {
            content.addView(ui.text(getString(speechState == SpeechState.LOADING ? R.string.speech_loading
                : R.string.speech_unavailable), Type.BODY_LARGE, TEXT), ui.spaced(12));
            return;
        }
        Map<String, VoiceCast.Part> cast = currentCast();
        for (String character : fullScene.roles) {
            content.addView(voiceCard(character, cast.get(character), studioCast, ai), ui.spaced(12));
        }
    }

    /** The device's voice, the AI voice or the studio's: who reads the other parts. */
    private void addEngineCards(Engine selected) {
        content.addView(ui.text(getString(R.string.voices_who), Type.SUBTITLE, TEXT), ui.spaced(8));
        int[] titles = {R.string.voice_engine_device, R.string.ai_voice_title, R.string.studio_title};
        int[] details = {R.string.voice_engine_device_detail, R.string.voice_engine_ai_detail,
            R.string.voice_engine_studio_detail};
        for (Engine engine : Engine.values()) {
            int index = engine.ordinal();
            if (engine == Engine.STUDIO && !category.hasRoles()) {
                continue;
            }
            boolean locked = engine != Engine.DEVICE && !premium() && !(engine == Engine.STUDIO && scriptId == null);
            LinearLayout card = ui.pickCard(getString(titles[index]), getString(details[index]), engine == selected,
                false, view -> pickVoiceEngine(engine));
            if (locked) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
                params.leftMargin = ui.dp(10);
                card.addView(ui.premiumBadge(), params);
            }
            content.addView(card, ui.spaced(index == 0 ? 12 : 10));
        }
    }

    private LinearLayout voiceCard(String character, VoiceCast.Part part, boolean studioCast, boolean ai) {
        LinearLayout card = ui.card(SURFACE, null);
        LinearLayout heading = horizontal();
        String name = RoleNames.proper(character, language.locale);
        heading.addView(ui.iconButton(R.drawable.ic_play, getString(R.string.cast_preview, name), ON_ACCENT_CONTAINER,
            ACCENT_CONTAINER, 52, view -> previewCharacter(character)));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(ui.text(character.equals(role) ? name + " · " + getString(R.string.cast_you) : name,
            Type.TITLE, TEXT));
        labels.addView(ui.text(studioCast ? studioVoiceLabel(part.speaker)
            : ai ? aiVoiceName(part.speaker) + " · " + aiVoiceGender(part.speaker) + " · " + aiVoiceTrait(part.speaker)
            : voiceLabel(part.voice), Type.BODY, TEXT_SECONDARY));
        heading.addView(labels, weighted(14, ui));
        LinearLayout change = ui.button(getString(R.string.voice_change), 0, Kind.TEXT, view -> {
            if (studioCast) {
                chooseStudioVoice(character);
            } else {
                chooseCharacterVoice(character);
            }
        });
        change.setContentDescription(getString(R.string.cast_voice_for, name));
        heading.addView(change);
        card.addView(heading, Ui.matchWidth());
        // The director sets each line's pace, so studio voices have no tone or pace to choose.
        if (!studioCast && !ai) {
            VoiceCast.Tone[] tones = VoiceCast.Tone.values();
            card.addView(ui.text(getString(R.string.cast_tone), Type.LABEL, TEXT_SECONDARY), ui.spaced(14));
            card.addView(ui.segments(new String[] {getString(R.string.tone_low), getString(R.string.tone_normal),
                getString(R.string.tone_high)}, null, part.tone.ordinal(), BACKGROUND,
                index -> updateCast(character, currentCast().get(character).withTone(tones[index]))), ui.spaced(6));
        }
        if (!studioCast) {
            VoiceCast.Pace[] paces = VoiceCast.Pace.values();
            card.addView(ui.text(getString(R.string.cast_pace), Type.LABEL, TEXT_SECONDARY), ui.spaced(12));
            card.addView(ui.segments(new String[] {getString(R.string.pace_slow), getString(R.string.pace_normal),
                getString(R.string.pace_fast)}, null, part.pace.ordinal(), BACKGROUND,
                index -> updateCast(character, currentCast().get(character).withPace(paces[index]))), ui.spaced(6));
        }
        return card;
    }

    private void updateCast(String character, VoiceCast.Part part) {
        Map<String, VoiceCast.Part> cast = currentCast();
        cast.put(character, part);
        VoiceCast.save(preferences, castKey(), cast);
        render();
    }

    /** "Kore · Female · Firm": a studio voice with its gender and character. */
    private String studioVoiceLabel(int speaker) {
        String[] traits = getResources().getStringArray(R.array.studio_voice_traits);
        int index = Math.max(0, Math.min(StudioVoices.CAST_VOICES.length - 1, speaker));
        return StudioVoices.CAST_VOICES[index] + " · " + aiVoiceGender(index) + " · " + traits[index];
    }

    /**
     * Plays how a character sounds with a studio voice: their own prepared line when there is one,
     * otherwise the voice's sample that comes with the app.
     */
    private void previewStudioVoice(String character, String voice) {
        cancelSpeech();
        releasePreviewPlayer();
        android.media.MediaPlayer player = new android.media.MediaPlayer();
        try {
            java.io.File prepared = null;
            for (Scene.Line line : fullScene.lines) {
                if (line.role.equals(character) && (prepared = studio.audio(line, language, voice)) != null) {
                    break;
                }
            }
            if (prepared != null) {
                player.setDataSource(prepared.getPath());
            } else {
                try (android.content.res.AssetFileDescriptor clip = getAssets().openFd(
                    StudioVoices.previewAsset(language, voice))) {
                    player.setDataSource(clip.getFileDescriptor(), clip.getStartOffset(), clip.getLength());
                }
            }
            player.prepare();
        } catch (java.io.IOException | RuntimeException error) {
            player.release();
            notifyUser(R.string.speech_failed);
            return;
        }
        player.setOnCompletionListener(done -> releasePreviewPlayer());
        previewPlayer = player;
        player.start();
    }

    private void releasePreviewPlayer() {
        if (previewPlayer != null) {
            previewPlayer.release();
            previewPlayer = null;
        }
    }

    private void chooseStudioVoice(String character) {
        CharSequence[] voices = new CharSequence[StudioVoices.CAST_VOICES.length];
        for (int i = 0; i < voices.length; i++) {
            voices[i] = studioVoiceLabel(i);
        }
        new AlertDialog.Builder(this).setTitle(getString(R.string.cast_studio_voice_for, character))
            .setSingleChoiceItems(voices, currentCast().get(character).speaker, (dialog, index) -> {
                dialog.dismiss();
                updateCast(character, currentCast().get(character).withSpeaker(index));
                previewStudioVoice(character, StudioVoices.CAST_VOICES[index]);
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void chooseCharacterVoice(String character) {
        if (useAiVoice()) {
            CharSequence[] speakers = new CharSequence[NeuralVoice.SPEAKERS];
            for (int i = 0; i < speakers.length; i++) {
                SpannableStringBuilder item = new SpannableStringBuilder(aiVoiceName(i)).append('\n');
                int start = item.length();
                item.append(aiVoiceGender(i)).append(" · ").append(aiVoiceTrait(i));
                item.setSpan(new RelativeSizeSpan(0.82f), start, item.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                item.setSpan(new ForegroundColorSpan(TEXT_SECONDARY), start, item.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                speakers[i] = item;
            }
            new AlertDialog.Builder(this).setTitle(getString(R.string.cast_voice_for, character))
                .setSingleChoiceItems(speakers, currentCast().get(character).speaker, (dialog, index) -> {
                    dialog.dismiss();
                    updateCast(character, currentCast().get(character).withSpeaker(index));
                    previewCharacter(character);
                })
                .setNegativeButton(android.R.string.cancel, null).show();
            return;
        }
        List<Voice> castVoices = castVoices();
        String[] labels = new String[castVoices.size() + 1];
        labels[0] = getString(R.string.voice_default);
        int selected = 0;
        String current = currentCast().get(character).voice;
        for (int i = 0; i < castVoices.size(); i++) {
            labels[i + 1] = voiceLabel(castVoices.get(i).getName());
            if (castVoices.get(i).getName().equals(current)) {
                selected = i + 1;
            }
        }
        new AlertDialog.Builder(this).setTitle(getString(R.string.cast_voice_for, character))
            .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                dialog.dismiss();
                String name = index == 0 ? "" : castVoices.get(index - 1).getName();
                updateCast(character, currentCast().get(character).withVoice(name));
                previewCharacter(character);
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void previewCharacter(String character) {
        if (studioCastShown()) {
            previewStudioVoice(character, StudioVoices.voiceOf(currentCast().get(character)));
            return;
        }
        if (speechState != SpeechState.READY && !useAiVoice()) {
            return;
        }
        String sample = language.sample;
        for (Scene.Line line : fullScene.lines) {
            if (line.role.equals(character)) {
                sample = line.text;
                break;
            }
        }
        if (useAiVoice()) {
            VoiceCast.Part part = currentCast().get(character);
            previewAiVoice(language, part.speaker, part.pace.rate, sample);
            return;
        }
        cancelSpeech();
        VoiceCast.apply(speech, currentCast().get(character), castVoices(), defaultVoice(), language.locale);
        activePreview = "preview-" + ++utteranceNumber;
        if (speech.speak(sample, TextToSpeech.QUEUE_FLUSH, null, activePreview) != TextToSpeech.SUCCESS) {
            activePreview = null;
            notifyUser(R.string.speech_failed);
        }
    }

    // ---------------------------------------------------------------- Studio voices

    /**
     * The studio voice audio of a line, when studio voices are chosen and the line is prepared. The
     * sample scene's come with the app and play for everyone, so they can be heard before buying.
     */
    private java.io.File studioAudio(Scene.Line line) {
        if ((!premium() && scriptId != null) || fullScene == null || voiceEngine() != Engine.STUDIO) {
            return null;
        }
        return studio.audio(line, language, studioCasting().voice(line.role));
    }

    /**
     * Each character's studio voice follows their voice in the cast (female or male). Read from
     * the saved cast only, so it can be asked from the preparing thread.
     */
    private StudioVoices.Casting studioCasting() {
        List<String> roles = fullScene == null ? Collections.emptyList() : new ArrayList<>(fullScene.roles);
        String key = castKey();
        return character -> StudioVoices.voiceOf(VoiceCast.load(preferences, key, roles, Collections.emptyList(),
            studio.genders(roles)).get(character));
    }

    private Engine voiceEngine() {
        String saved = preferences.getString(VOICE_ENGINE_PREFERENCE, null);
        if (saved != null) {
            try {
                return Engine.valueOf(saved);
            } catch (IllegalArgumentException ignored) {
                // A value from a later version.
            }
        }
        // Studio voices are the default; until a scene is prepared the AI or device voice reads.
        return Engine.STUDIO;
    }

    /** Whether the studio voice choices apply here: on Premium, or in the sample scene for everyone. */
    private boolean studioCastShown() {
        return voiceEngine() == Engine.STUDIO && (premium() || scriptId == null);
    }

    /** Practice options: the one choice of voice, then what that voice needs (download, preparing). */
    private void addVoiceRows(LinearLayout extras) {
        Engine engine = voiceEngine();
        Scene voiced = studioScene();
        int total = voiced == null ? 0 : voiced.lines.size();
        int done = engine != Engine.STUDIO || fullScene == null ? 0
            : studio.isPreparing(studioJobKey()) ? studio.currentDone() : studio.readyCount(voiced, language, studioCasting());
        if (engine == Engine.AI && premium() && NeuralVoice.isSupported()
            && neural.state() != NeuralVoice.State.INSTALLED && neural.state() != NeuralVoice.State.LOADING
            && neural.state() != NeuralVoice.State.READY) {
            addVoiceRow(extras, aiVoiceRow());
        }
        if (engine != Engine.STUDIO || !category.hasRoles()) {
            return;
        }
        if (!premium()) {
            return;
        }
        // Only this scene's own preparation shows here; another scene's may run, or this one may wait.
        boolean preparing = studio.isPreparing(studioJobKey());
        boolean waiting = studio.isQueued(studioJobKey());
        if (preparing) {
            boolean stopping = studio.isStopping();
            LinearLayout progressRow = ui.listRow(R.drawable.ic_star, getString(R.string.studio_title),
                getString(stopping ? R.string.studio_stopping : R.string.studio_progress, done, total),
                stopping ? null : ui.button(getString(R.string.studio_stop), 0, Kind.TEXT, view -> {
                    studio.cancel();
                    render();
                }), null);
            studioProgressLabels.add(rowDetail(progressRow));
            addVoiceRow(extras, progressRow);
        } else if (waiting) {
            addVoiceRow(extras, ui.listRow(R.drawable.ic_star, getString(R.string.studio_title),
                getString(R.string.studio_waiting), null));
        }
        boolean idle = !preparing && !waiting;
        // Lines whose answer could not be used twice wait for the actor (Director's notes) instead
        // of being tried again by every Prepare.
        int blocked = idle ? studio.blockedCount(voiced, language, studioCasting()) : 0;
        if (idle && (done > 0 || blocked > 0)) {
            String notesValue = blocked > 0
                ? getResources().getQuantityString(R.plurals.studio_blocked, blocked, blocked)
                : getString(R.string.notes_value);
            addVoiceRow(extras, ui.listRow(R.drawable.ic_list, getString(R.string.notes_title), notesValue,
                view -> show(Screen.NOTES)));
        }
        if (idle && done + blocked < total) {
            String detail = done == 0 ? getString(R.string.studio_none) : getString(R.string.studio_ready, done, total);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
            box.addView(ui.text(detail, Type.BODY, TEXT_SECONDARY));
            box.addView(ui.text(getString(R.string.studio_allowance), Type.CAPTION, TEXT_TERTIARY), ui.spaced(4));
            LinearLayout prepare = ui.button(getString(R.string.studio_prepare), R.drawable.ic_star, Kind.PRIMARY,
                view -> startStudio());
            prepare.setMinimumHeight(ui.dp(52));
            box.addView(prepare, ui.spaced(12));
            addVoiceRow(extras, box);
        }
    }

    private void addVoiceRow(LinearLayout box, View row) {
        if (box.getChildCount() > 0) {
            box.addView(ui.divider(0));
        }
        box.addView(row, Ui.matchWidth());
    }

    // ---------------------------------------------------------------- Director's notes

    /** Every line of the scene with what the director decided and how its voice was made. */
    private void renderNotes() {
        LinearLayout bar = topBar(R.drawable.ic_back, getString(R.string.notes_title), () -> show(Screen.SETUP));
        barAction(bar, R.drawable.ic_share, R.string.notes_share, view -> shareNotes());
        content.addView(ui.text(getString(R.string.notes_intro), Type.BODY, TEXT_SECONDARY), ui.spaced(8));
        LinearLayout reading = ui.card(ACCENT_CONTAINER, null);
        reading.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14));
        reading.addView(ui.text(getString(R.string.notes_reading), Type.SUBTITLE, ON_ACCENT_CONTAINER));
        reading.addView(ui.text(readingText(), Type.CAPTION, ON_ACCENT_CONTAINER), ui.spaced(6));
        content.addView(reading, ui.spaced(10));
        if (!studio.isPreparing(studioJobKey()) && !studio.isQueued(studioJobKey())) {
            LinearLayout actions = footerBar();
            actions.addView(ui.button(getString(R.string.notes_redirect), R.drawable.ic_replay, Kind.TONAL,
                view -> confirmRedirect()), Ui.matchWidth());
        }
        for (Scene.Line line : scene.lines) {
            LinearLayout card = ui.card(SURFACE, null);
            card.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14));
            card.addView(ui.text(line.role, Type.LABEL, ACCENT));
            card.addView(ui.text(line.text, Type.BODY_LARGE, TEXT), ui.spaced(2));
            card.addView(ui.text(noteText(line), Type.CAPTION, TEXT_SECONDARY), ui.spaced(8));
            if (premium() && studioAudio(line) != null) {
                card.addView(ui.button(getString(R.string.fix_action), R.drawable.ic_edit, Kind.TEXT, view -> openFix(line)),
                    ui.wrapSpaced(4));
            }
            Boolean failed = studio.failure(line, language);
            if (failed != null && studioAudio(line) == null) {
                card.addView(ui.text(getString(failed ? R.string.studio_failed_lasting : R.string.studio_failed_network),
                    Type.CAPTION, ACCENT), ui.spaced(8));
                card.addView(ui.button(getString(R.string.studio_retry), R.drawable.ic_replay, Kind.TEXT, view -> {
                    studio.retry(line, language);
                    show(Screen.SETUP);
                    prepareStudio();
                }), ui.wrapSpaced(4));
            }
            content.addView(card, ui.spaced(10));
        }
    }

    /** A line's note and voicing as plain text, for the screen and for sharing. */
    private String noteText(Scene.Line line) {
        StringBuilder text = new StringBuilder();
        for (String direction : line.notes) {
            text.append(getString(R.string.notes_script_direction, direction)).append('\n');
        }
        org.json.JSONObject note = studio.noteOf(line, language);
        if (note == null) {
            return text.append(getString(R.string.notes_not_directed)).toString();
        }
        text.append(getString(R.string.notes_delivery, note.optString("emotion"), note.optString("pace"))).append('\n');
        if (!note.optString("undertone").isEmpty()) {
            text.append(getString(R.string.notes_undertone, note.optString("undertone"))).append('\n');
        }
        if (!note.optString("note").isEmpty()) {
            text.append(getString(R.string.notes_subtext, note.optString("note"))).append('\n');
        }
        org.json.JSONArray segments = note.optJSONArray("segments");
        for (int i = 0; segments != null && i < segments.length(); i++) {
            org.json.JSONObject segment = segments.optJSONObject(i);
            if (segment == null) {
                continue;
            }
            text.append("• [").append(segment.optString("volume"));
            if (!segment.optString("style").isEmpty()) {
                text.append(", ").append(segment.optString("style"));
            }
            text.append("] ").append(segment.optString("text"));
            if (segment.optInt("pauseAfterMs") > 0) {
                text.append(" (").append(segment.optInt("pauseAfterMs")).append(" ms)");
            }
            text.append('\n');
        }
        org.json.JSONArray sayings = note.optJSONArray("pronunciations");
        for (int i = 0; sayings != null && i < sayings.length(); i++) {
            org.json.JSONObject saying = sayings.optJSONObject(i);
            if (saying != null) {
                text.append(getString(R.string.notes_pronounce, saying.optString("word"), saying.optString("say")))
                    .append('\n');
            }
        }
        String voice = studioCasting().voice(line.role);
        org.json.JSONObject voiced = studio.voicedOf(line, language, voice);
        if (voiced == null) {
            text.append(studio.audio(line, language, voice) == null ? getString(R.string.notes_not_voiced, voice)
                : getString(R.string.notes_voiced_unknown, voice));
        } else {
            text.append(getString(R.string.notes_voiced, voiced.optString("voice", voice),
                voiced.optString("model", "?"), voiced.optString("source", "?")));
            if (!voiced.optString("style").isEmpty()) {
                text.append('\n').append(getString(R.string.notes_style, voiced.optString("style")));
            }
            if (!voiced.optString("text").isEmpty()) {
                text.append('\n').append(getString(R.string.notes_sent, voiced.optString("text")));
            }
        }
        return text.toString();
    }

    /** What the director made of the play and of this scene, or why there is nothing yet. */
    private String readingText() {
        org.json.JSONObject analysis = studio.analysis(fullScene, language, StudioVoices.scriptId(castKey()));
        if (analysis == null) {
            return getString(R.string.notes_no_reading);
        }
        String context = StudioVoices.contextFor(analysis, scene.lines.isEmpty() ? "" : scene.lines.get(0).section);
        return context.isEmpty() ? getString(R.string.notes_no_reading) : context.trim();
    }

    /** Directs and voices the scene again, after the play is read again. */
    private void confirmRedirect() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.notes_redirect)
            .setMessage(R.string.notes_redirect_message)
            .setPositiveButton(R.string.notes_redirect, (dialog, which) -> {
                studio.forget(fullScene, scene, language, castKey());
                show(Screen.SETUP);
                prepareStudio();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void shareNotes() {
        StringBuilder all = new StringBuilder(getString(R.string.notes_title)).append(" · ").append(scriptTitle)
            .append(" · ").append(language.code).append("\n\n").append(getString(R.string.notes_reading))
            .append(":\n").append(readingText()).append("\n\n");
        for (Scene.Line line : scene.lines) {
            all.append(line.role).append(": ").append(line.text).append('\n').append(noteText(line)).append("\n\n");
        }
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, all.toString());
        startActivity(Intent.createChooser(send, getString(R.string.notes_share)));
    }

    // ---------------------------------------------------------------- Fixing one line

    private static final String[] FIX_WISHES = {"angrier", "calmer", "whisper", "shout", "tired", "scared", "sadder",
        "slower", "faster"};
    private static final int[] FIX_LABELS = {R.string.fix_angrier, R.string.fix_calmer, R.string.fix_whisper,
        R.string.fix_shout, R.string.fix_tired, R.string.fix_scared, R.string.fix_sadder, R.string.fix_slower,
        R.string.fix_faster};

    /** How a line is played now, in a few words: mood, undertone and each part's style. */
    private String currentReading(Scene.Line line) {
        org.json.JSONObject note = studio.noteOf(line, language);
        if (note == null) {
            return "";
        }
        StringBuilder reading = new StringBuilder(note.optString("emotion"));
        if (!note.optString("undertone").isEmpty()) {
            reading.append(" · ").append(note.optString("undertone"));
        }
        org.json.JSONArray segments = note.optJSONArray("segments");
        for (int i = 0; segments != null && i < segments.length(); i++) {
            org.json.JSONObject segment = segments.optJSONObject(i);
            if (segment != null && !segment.optString("style").isEmpty()) {
                reading.append(" · ").append(segment.optString("style"));
            }
        }
        return reading.toString();
    }

    /**
     * "Fix this line": the actor says how a studio line should change (quick wishes, own words, a
     * word said another way), hears the new take and keeps it or goes back to the old one.
     */
    private void openFix(Scene.Line line) {
        cancelSpeech();
        int left = studio.fixesLeft(line, language);
        if (left == 0) {
            notifyUser(R.string.fix_no_tries);
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        box.addView(ui.text(line.role + ": " + line.text, Type.BODY, TEXT));
        String reading = currentReading(line);
        if (!reading.isEmpty()) {
            box.addView(ui.text(getString(R.string.fix_now, reading), Type.CAPTION, TEXT_SECONDARY), ui.spaced(6));
        }
        boolean[] chosen = new boolean[FIX_WISHES.length];
        LinearLayout wishRow = null;
        for (int i = 0; i < FIX_WISHES.length; i++) {
            if (i % 3 == 0) {
                wishRow = horizontal();
                box.addView(wishRow, ui.spaced(i == 0 ? 12 : 6));
            }
            int index = i;
            TextView wish = ui.text(getString(FIX_LABELS[i]), Type.LABEL, TEXT_SECONDARY);
            wish.setGravity(Gravity.CENTER);
            wish.setMinHeight(ui.dp(38));
            wish.setBackground(ui.shape(SURFACE_HIGH, 999));
            wish.setOnClickListener(view -> {
                chosen[index] = !chosen[index];
                wish.setTextColor(chosen[index] ? Ui.ON_ACCENT : TEXT_SECONDARY);
                wish.setBackground(ui.shape(chosen[index] ? ACCENT : SURFACE_HIGH, 999));
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
            params.rightMargin = ui.dp(6);
            wishRow.addView(wish, params);
        }
        EditText request = field(R.string.fix_request_hint, "", android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 300);
        box.addView(request, ui.spaced(12));
        LinearLayout sayRow = horizontal();
        EditText word = field(R.string.fix_word_hint, "", android.text.InputType.TYPE_CLASS_TEXT, 40);
        EditText say = field(R.string.fix_say_hint, "", android.text.InputType.TYPE_CLASS_TEXT, 60);
        sayRow.addView(word, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams sayParams = new LinearLayout.LayoutParams(0, -2, 1);
        sayParams.leftMargin = ui.dp(8);
        sayRow.addView(say, sayParams);
        box.addView(sayRow, ui.spaced(8));
        box.addView(ui.text(getString(R.string.fix_tries, left), Type.CAPTION, TEXT_TERTIARY), ui.spaced(8));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.fix_title).setView(scroll)
            .setPositiveButton(R.string.fix_go, null).setNegativeButton(android.R.string.cancel, null).create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            List<String> wishes = new ArrayList<>();
            for (int i = 0; i < chosen.length; i++) {
                if (chosen[i]) {
                    wishes.add(FIX_WISHES[i]);
                }
            }
            String asked = request.getText().toString().trim();
            String spoken = word.getText().toString().trim();
            String saidAs = say.getText().toString().trim();
            if (wishes.isEmpty() && asked.isEmpty() && (spoken.isEmpty() || saidAs.isEmpty())) {
                notifyUser(R.string.fix_empty);
                return;
            }
            dialog.dismiss();
            makeTake(line, wishes, asked, spoken, saidAs);
        }));
        dialog.show();
    }

    private void makeTake(Scene.Line line, List<String> wishes, String asked, String spoken, String saidAs) {
        AlertDialog working = new AlertDialog.Builder(this).setTitle(R.string.fix_title)
            .setMessage(R.string.fix_working).setNegativeButton(android.R.string.cancel, null).create();
        working.show();
        String voice = studioCasting().voice(line.role);
        studio.fix(fullScene, line, language, scriptTitle, castKey(), voice, wishes, asked, spoken, saidAs,
            new StudioVoices.TakeResult() {
                @Override
                public void ready(StudioVoices.Take take) {
                    if (!working.isShowing() || isDestroyed()) {
                        studio.discard(take);
                        return;
                    }
                    working.dismiss();
                    chooseTake(line, take);
                }

                @Override
                public void failed(StudioVoices.Stop reason) {
                    working.dismiss();
                    if (!isDestroyed()) {
                        if (reason == StudioVoices.Stop.PREMIUM_REQUIRED) {
                            showPaywall(R.string.studio_title);
                            return;
                        }
                        notifyUser(reason == StudioVoices.Stop.FAILED ? R.string.fix_failed
                            : reason == StudioVoices.Stop.SCRIPT_LIMIT || reason == StudioVoices.Stop.EXTRA_SCRIPT
                            ? R.string.studio_script_limit : R.string.studio_monthly_limit);
                    }
                }
            });
    }

    /** The new take plays at once; the actor keeps it or keeps the old one. */
    private void chooseTake(Scene.Line line, StudioVoices.Take take) {
        playPreview(take.audio);
        String reading = take.note.optString("emotion")
            + (take.note.optString("undertone").isEmpty() ? "" : " · " + take.note.optString("undertone"));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.fix_ready_title)
            .setMessage(getString(R.string.fix_now, reading))
            .setPositiveButton(R.string.fix_keep, (shown, which) -> {
                releasePreviewPlayer();
                studio.keep(take, line, language);
                render();
            })
            .setNegativeButton(R.string.fix_revert, (shown, which) -> {
                releasePreviewPlayer();
                studio.discard(take);
            })
            .setNeutralButton(R.string.fix_listen, null)
            .setCancelable(false)
            .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            .setOnClickListener(view -> playPreview(take.audio)));
        dialog.show();
    }

    private void playPreview(java.io.File file) {
        cancelSpeech();
        releasePreviewPlayer();
        android.media.MediaPlayer player = new android.media.MediaPlayer();
        try {
            player.setDataSource(file.getPath());
            player.prepare();
        } catch (java.io.IOException | RuntimeException error) {
            player.release();
            return;
        }
        player.setOnCompletionListener(done -> releasePreviewPlayer());
        previewPlayer = player;
        player.start();
    }

    /** The value text of a list row, to change it without drawing the screen again. */
    private static TextView rowDetail(LinearLayout row) {
        LinearLayout labels = (LinearLayout) row.getChildAt(1);
        return (TextView) labels.getChildAt(labels.getChildCount() - 1);
    }

    /** Shows how many lines are ready without redrawing the setup screen, which would flicker. */
    private void updateStudioProgress(int done, int total) {
        for (TextView label : studioEngineLabels) {
            label.setText(getString(R.string.studio_title) + "\n" + getString(R.string.studio_ready, done, total));
        }
        if (!studio.isStopping()) {
            for (TextView label : studioProgressLabels) {
                label.setText(getString(R.string.studio_progress, done, total));
            }
        }
    }

    /**
     * The lines studio voices are made for: in an ensemble, lines a cast member has recorded play
     * that recording, so they are not voiced (nor paid for).
     */
    private Scene studioScene() {
        return scene == null ? null : scene.only(line -> castRecording(line) == null);
    }

    // ---------------------------------------------------------------- Extra scripts

    /** The scene waiting for an extra script to be bought, to prepare it once it is counted. */
    private String extraFor;

    /** This month's scripts are used: this script can be added for good with a one-time purchase. */
    private void offerExtraScript(String key) {
        String price = billing.extraPrice();
        new AlertDialog.Builder(this)
            .setTitle(R.string.extra_title)
            .setMessage(getString(R.string.extra_message, price == null ? getString(R.string.extra_price) : price))
            .setPositiveButton(R.string.extra_buy, (dialog, which) -> {
                extraFor = key;
                if (!billing.buyExtra(this)) {
                    extraFor = null;
                    notifyUser(R.string.extra_unavailable);
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** A paid extra script: the Worker checks and counts it, then the purchase is consumed. */
    private void onExtraPaid(List<String> tokens) {
        studio.redeemExtras(tokens, accepted -> {
            for (String token : accepted) {
                billing.consume(token);
            }
            if (accepted.isEmpty()) {
                notifyUser(R.string.extra_not_counted);
                return;
            }
            String waiting = extraFor;
            extraFor = null;
            notifyUser(R.string.extra_added);
            if (waiting != null && waiting.equals(studioJobKey()) && !isDestroyed()) {
                prepareStudio();
            }
        });
    }

    /** The scene on screen as studio voices see it: script, section and language. */
    private String studioJobKey() {
        return castKey() + "#" + sectionIndex + "#" + language.code;
    }

    private String castConfirmedKey() {
        return "studio_cast_confirmed_" + castKey();
    }

    /**
     * Preparing studio voices starts on the character voices screen: each voice is fixed once
     * prepared, so the user first checks that women and men have voices of their gender. The
     * director's gender guesses fill in the cast while the screen opens.
     */
    private void startStudio() {
        if (fullScene == null) {
            return;
        }
        if (preferences.getBoolean(castConfirmedKey(), false)) {
            confirmStudio();
            return;
        }
        if (studio.analysis(fullScene, language, StudioVoices.scriptId(castKey())) == null && !guessingCast) {
            guessingCast = true;
            studio.analyzeFirst(fullScene, language, scriptTitle, castKey(), () -> {
                guessingCast = false;
                if (screen == Screen.VOICES && !isDestroyed()) {
                    render();
                }
            });
        }
        show(Screen.VOICES);
        castCheck = true;
        render();
    }

    /** Keeps the checked cast, so later guesses cannot change a voice, and goes on to prepare. */
    private void confirmCastAndPrepare() {
        VoiceCast.save(preferences, castKey(), currentCast());
        preferences.edit().putBoolean(castConfirmedKey(), true).apply();
        castCheck = false;
        render();
        confirmStudio();
    }

    /** The screens that show how far the studio is with this scene. */
    private boolean onVoiceScreen() {
        return (screen == Screen.SETUP || screen == Screen.VOICES) && !isDestroyed();
    }

    private void chooseVoiceEngine() {
        int[] titles = {R.string.voice_engine_device, R.string.ai_voice_title, R.string.studio_title};
        int[] details = {R.string.voice_engine_device_detail, R.string.voice_engine_ai_detail,
            R.string.voice_engine_studio_detail};
        CharSequence[] items = new CharSequence[titles.length];
        for (int i = 0; i < items.length; i++) {
            SpannableStringBuilder item = new SpannableStringBuilder(getString(titles[i])).append('\n');
            int start = item.length();
            item.append(getString(details[i]));
            if (i > 0 && !premium() && !(i == 2 && scriptId == null)) {
                item.append(" · ").append(getString(R.string.premium_tab));
            }
            item.setSpan(new RelativeSizeSpan(0.82f), start, item.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            item.setSpan(new ForegroundColorSpan(TEXT_SECONDARY), start, item.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            items[i] = item;
        }
        new AlertDialog.Builder(this).setTitle(R.string.voice_engine_title)
            .setSingleChoiceItems(items, voiceEngine().ordinal(), (dialog, index) -> {
                dialog.dismiss();
                pickVoiceEngine(Engine.values()[index]);
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void pickVoiceEngine(Engine engine) {
        if (engine == Engine.AI) {
            if (!premium()) {
                showPaywall(R.string.ai_voice_title);
                return;
            }
            if (!NeuralVoice.isSupported()) {
                notifyUser(R.string.ai_voice_unsupported);
                return;
            }
            preferences.edit().putBoolean(AI_VOICE_PREFERENCE, true).apply();
            if (neural.state() == NeuralVoice.State.NOT_INSTALLED) {
                confirmAiDownload();
            } else {
                neural.load();
            }
        }
        if (engine == Engine.STUDIO && !premium() && scriptId != null) {
            showPaywall(R.string.studio_title);
            return;
        }
        preferences.edit().putString(VOICE_ENGINE_PREFERENCE, engine.name()).apply();
        render();
    }

    private void confirmStudio() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.studio_prepare)
            .setMessage(getString(R.string.studio_value) + "\n\n" + getString(R.string.studio_privacy))
            .setPositiveButton(R.string.studio_start, (dialog, which) -> prepareStudio())
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void prepareStudio() {
        String key = studioJobKey();
        if (fullScene == null || studio.isPreparing(key) || studio.isQueued(key)) {
            return;
        }
        studio.prepare(key, fullScene, studioScene(), language, scriptTitle, castKey(), studioCasting(),
            new StudioVoices.Progress() {
            @Override
            public void progress(int done, int total) {
                // Only the screen of the scene being prepared shows its progress.
                if (onVoiceScreen() && key.equals(studioJobKey())) {
                    updateStudioProgress(done, total);
                }
            }

            @Override
            public void finished(StudioVoices.Stop reason) {
                switch (reason) {
                    case DAILY_LIMIT -> notifyUser(R.string.studio_daily_limit);
                    case MONTHLY_LIMIT -> notifyUser(R.string.studio_monthly_limit);
                    case SCRIPT_LIMIT -> notifyUser(R.string.studio_script_limit);
                    case EXTRA_SCRIPT -> offerExtraScript(key);
                    case PREMIUM_REQUIRED -> showPaywall(R.string.studio_title);
                    case PARTIAL -> notifyUser(getString(R.string.studio_partial, studio.skippedLines()));
                    case FAILED -> notifyUser(R.string.studio_failed);
                    default -> { }
                }
                if (onVoiceScreen()) {
                    render();
                }
            }
        });
        // Keeps preparing while the user is in another app, with progress in a notification.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            && !preferences.getBoolean(NOTIFICATIONS_ASKED, false)) {
            preferences.edit().putBoolean(NOTIFICATIONS_ASKED, true).apply();
            requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATIONS_REQUEST);
        }
        StudioService.start(this, scriptTitle);
        render();
    }

    // ---------------------------------------------------------------- AI voice

    /** Whether lines are read by the on-device AI voice instead of the Android voice. */
    private boolean useAiVoice() {
        // With studio voices chosen, the AI voice (when the user has it) reads lines not yet prepared.
        if (!premium() || !NeuralVoice.isSupported() || !preferences.getBoolean(AI_VOICE_PREFERENCE, false)
            || voiceEngine() == Engine.DEVICE) {
            return false;
        }
        NeuralVoice.State state = neural.state();
        return state == NeuralVoice.State.INSTALLED || state == NeuralVoice.State.LOADING
            || state == NeuralVoice.State.READY || state == NeuralVoice.State.FAILED;
    }

    private void onNeuralVoiceChanged() {
        NeuralVoice.State state = neural.state();
        if (screen == Screen.REHEARSAL && autoPlayPending
            && (state == NeuralVoice.State.READY || state == NeuralVoice.State.FAILED)) {
            autoPlayPending = false;
            if (state == NeuralVoice.State.FAILED) {
                notifyUser(R.string.ai_voice_failed);
            }
            playCurrent();
            return;
        }
        if (state == NeuralVoice.State.READY && screen == Screen.REHEARSAL) {
            prefetchAhead();
        }
        if (onProfile() || screen == Screen.VOICES || screen == Screen.SETUP
            || (screen == Screen.REHEARSAL && activeUtterance == null)) {
            render();
        }
    }

    private void playWithAiVoice(Scene.Line line) {
        if (!neural.isReady()) {
            autoPlayPending = true;
            neural.load();
            render();
            return;
        }
        cancelSpeech();
        stopListening();
        playbackFailed = false;
        String id = "line-" + ++utteranceNumber;
        activeUtterance = id;
        meter.begin(line.text, readingSpeed());
        aiSpeaking = true;
        recordingSpeaking = false;
        studioSpeaking = false;
        VoiceCast.Part part = currentCast().get(line.role);
        neural.speak(line.text, language.code, part == null ? 0 : part.speaker,
            (part == null ? 1f : part.pace.rate) * readingSpeed(), 1f,
            new NeuralVoice.Playback() {
                @Override
                public void onStart(float[] samples, int rate) {
                    meter.addSamples(samples, rate);
                    meter.started();
                }

                @Override
                public void onDone() {
                    finishSpeech(id, false);
                }

                @Override
                public void onError() {
                    finishSpeech(id, true);
                }
            });
        render();
        prefetchAhead();
    }

    /** Prepares the next partner lines while the current one plays or the actor speaks. */
    private void prefetchAhead() {
        if (!useAiVoice() || !neural.isReady() || screen != Screen.REHEARSAL) {
            return;
        }
        Map<String, VoiceCast.Part> cast = currentCast();
        int found = 0;
        for (int i = position + 1; i < scene.lines.size() && found < 2; i++) {
            Scene.Line line = scene.lines.get(i);
            if (RehearsalOptions.shouldSpeak(mode, role, line.role)) {
                VoiceCast.Part part = cast.get(line.role);
                neural.prefetch(line.text, language.code, part == null ? 0 : part.speaker,
                    (part == null ? 1f : part.pace.rate) * readingSpeed());
                found++;
            }
        }
    }

    private void renderAiVoiceSettings() {
        sectionLabel(R.string.ai_voice_title);
        content.addView(ui.text(getString(R.string.ai_voice_description), Type.BODY, TEXT_SECONDARY), ui.spaced(8));
        LinearLayout card = ui.card(SURFACE, null);
        card.setPadding(0, ui.dp(4), 0, ui.dp(4));
        String size = getString(R.string.ai_voice_size, Math.round(NeuralVoice.downloadBytes() / 1_000_000.0));
        if (!NeuralVoice.isSupported()) {
            card.addView(ui.listRow(R.drawable.ic_star, getString(R.string.ai_voice_title),
                getString(R.string.ai_voice_unsupported), null), Ui.matchWidth());
        } else if (!premium()) {
            card.addView(ui.listRow(R.drawable.ic_star, getString(R.string.ai_voice_title), size,
                ui.premiumBadge(), view -> showPaywall(R.string.ai_voice_title)), Ui.matchWidth());
        } else {
            switch (neural.state()) {
                case NOT_INSTALLED -> card.addView(ui.listRow(R.drawable.ic_star,
                    getString(R.string.ai_voice_download), size, view -> confirmAiDownload()), Ui.matchWidth());
                case DOWNLOADING -> card.addView(downloadProgress(), Ui.matchWidth());
                case FAILED -> {
                    card.addView(ui.listRow(R.drawable.ic_star, getString(R.string.ai_voice_failed),
                        getString(R.string.ai_voice_failed_detail, neural.lastError()) + "\n"
                            + getString(R.string.ai_voice_retry), view -> {
                            neural.retry();
                        }), Ui.matchWidth());
                }
                default -> {
                    Engine engine = voiceEngine();
                    card.addView(ui.listRow(R.drawable.ic_star, getString(R.string.voice_engine_title),
                        getString(engine == Engine.DEVICE ? R.string.voice_engine_device
                            : engine == Engine.AI ? R.string.ai_voice_title : R.string.studio_title),
                        view -> chooseVoiceEngine()), Ui.matchWidth());
                    card.addView(ui.divider(0));
                    String status = neural.isReady() ? getString(R.string.ai_voice_preview_detail, aiVoiceName(0))
                        : getString(R.string.ai_voice_loading);
                    card.addView(ui.listRow(R.drawable.ic_play, getString(R.string.voice_preview), status,
                        view -> previewAiVoice(0)), Ui.matchWidth());
                    card.addView(ui.divider(0));
                    card.addView(ui.listRow(R.drawable.ic_delete, getString(R.string.ai_voice_delete), size,
                        view -> confirmAiDelete()), Ui.matchWidth());
                }
            }
        }
        content.addView(card, ui.spaced(12));
    }

    /** Premium AI voices are named and marked with a star; the names follow the app language. */
    private String aiVoiceName(int speaker) {
        String[] names = getResources().getStringArray(R.array.ai_voice_names);
        return "★ " + names[Math.max(0, Math.min(names.length - 1, speaker))];
    }

    /** Speakers 0–4 are Supertonic's female voices F1–F5, 5–9 the male voices M1–M5. */
    private String aiVoiceGender(int speaker) {
        return getString(speaker < NeuralVoice.SPEAKERS / 2 ? R.string.voice_female : R.string.voice_male);
    }

    private String aiVoiceTrait(int speaker) {
        String[] traits = getResources().getStringArray(R.array.ai_voice_traits);
        return traits[Math.max(0, Math.min(traits.length - 1, speaker))];
    }

    /** Practice options row: which voice reads the lines, with the next step to improve it. */
    private LinearLayout aiVoiceRow() {
        if (!NeuralVoice.isSupported()) {
            return ui.listRow(R.drawable.ic_star, getString(R.string.ai_voice_title),
                getString(R.string.ai_voice_unsupported), null);
        }
        if (!premium()) {
            return premiumRow(R.drawable.ic_star, R.string.ai_voice_title, getString(R.string.ai_voice_off), null,
                () -> { });
        }
        boolean on = preferences.getBoolean(AI_VOICE_PREFERENCE, false);
        return switch (neural.state()) {
            case NOT_INSTALLED -> ui.listRow(R.drawable.ic_star, getString(R.string.ai_voice_title),
                getString(R.string.ai_voice_tap_download, Math.round(NeuralVoice.downloadBytes() / 1_000_000.0)),
                ui.chip(getString(R.string.ai_voice_download_confirm), ON_ACCENT_CONTAINER, ACCENT_CONTAINER),
                view -> confirmAiDownload());
            case DOWNLOADING -> downloadProgress();
            case FAILED -> ui.listRow(R.drawable.ic_star, getString(R.string.ai_voice_failed),
                getString(R.string.ai_voice_failed_detail, neural.lastError()) + "\n"
                    + getString(R.string.ai_voice_retry), view -> neural.retry());
            default -> ui.listRow(R.drawable.ic_star, getString(R.string.ai_voice_title),
                getString(on ? R.string.ai_voice_on : R.string.ai_voice_off), ui.toggle(on), view -> {
                    preferences.edit().putBoolean(AI_VOICE_PREFERENCE, !on).apply();
                    if (!on) {
                        neural.load();
                    }
                    render();
                });
        };
    }

    /** Download status that updates itself in place while the files arrive. */
    private LinearLayout downloadProgress() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = ui.listRow(R.drawable.ic_star, getString(R.string.ai_voice_title),
            getString(R.string.ai_voice_keep_open),
            ui.button(getString(android.R.string.cancel), 0, Kind.TEXT, view -> neural.cancelDownload()), null);
        box.addView(row, Ui.matchWidth());
        TextView label = ui.text("", Type.LABEL, ACCENT);
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams labelParams = Ui.matchWidth();
        labelParams.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(6));
        box.addView(label, labelParams);
        LinearLayout bar = ui.progress(0, 100);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, ui.dp(4));
        barParams.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(12));
        box.addView(bar, barParams);
        downloadLabels.add(label);
        downloadBars.add(bar);
        updateDownloadProgress();
        return box;
    }

    private void updateDownloadProgress() {
        String text = neural.isWaitingForNetwork() ? getString(R.string.ai_voice_waiting)
            : getString(R.string.ai_voice_downloading, neural.progress());
        for (TextView label : downloadLabels) {
            label.setText(text);
        }
        for (LinearLayout bar : downloadBars) {
            Ui.setProgress(bar, neural.progress(), 100);
        }
    }

    private void confirmAiDownload() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.ai_voice_download)
            .setMessage(getString(R.string.ai_voice_download_message,
                Math.round(NeuralVoice.downloadBytes() / 1_000_000.0)))
            .setPositiveButton(R.string.ai_voice_download_confirm, (dialog, which) -> {
                preferences.edit().putBoolean(AI_VOICE_PREFERENCE, true)
                    .putString(VOICE_ENGINE_PREFERENCE, Engine.AI.name()).apply();
                neural.download();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void confirmAiDelete() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.ai_voice_delete)
            .setMessage(R.string.ai_voice_delete_message)
            .setPositiveButton(R.string.action_delete, (dialog, which) -> {
                SharedPreferences.Editor edit = preferences.edit().putBoolean(AI_VOICE_PREFERENCE, false);
                if (voiceEngine() == Engine.AI) {
                    edit.putString(VOICE_ENGINE_PREFERENCE, Engine.DEVICE.name());
                }
                edit.apply();
                neural.delete();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void previewAiVoice(int speaker) {
        ScriptLanguage target = settingsLanguage == null ? interfaceLanguage() : settingsLanguage;
        previewAiVoice(target, speaker, 1f, target.sample);
    }

    private void previewAiVoice(ScriptLanguage target, int speaker, float speed, String text) {
        if (!neural.isReady()) {
            neural.load();
            notifyUser(R.string.ai_voice_loading);
            return;
        }
        cancelSpeech();
        String id = "preview-" + ++utteranceNumber;
        activePreview = id;
        neural.speak(text, target.code, speaker, speed, 1f, new NeuralVoice.Playback() {
            @Override
            public void onDone() {
                finishSpeech(id, false);
            }

            @Override
            public void onError() {
                finishSpeech(id, true);
            }
        });
    }

    private void showLicenses() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.licenses_title)
            .setMessage(R.string.licenses_text)
            .setPositiveButton(android.R.string.ok, null)
            .show();
    }

    // ---------------------------------------------------------------- Video practice

    private void openVideo() {
        Map<String, VoiceCast.Part> cast = category.hasRoles() ? currentCast() : null;
        Voice fallback = defaultVoice();
        startActivity(VideoActivity.intent(this, scriptTitle, scene, role, category.hasRoles(), language, cast,
            fallback == null ? "" : fallback.getName(), useAiVoice(), readingSpeed()));
    }

    // ---------------------------------------------------------------- Hands-free cues

    private void toggleHandsFree() {
        if (!premium()) {
            showPaywall(R.string.premium_voice_cue);
            return;
        }
        if (handsFreeEnabled()) {
            preferences.edit().putBoolean(HANDS_FREE_PREFERENCE, false).apply();
            stopListening();
            render();
            return;
        }
        if (!HandsFree.isAvailable(this)) {
            notifyUser(R.string.hands_free_unavailable);
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_MICROPHONE);
            return;
        }
        preferences.edit().putBoolean(HANDS_FREE_PREFERENCE, true).apply();
        render();
        listenIfNeeded();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_CAMERA) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                takePhoto();
            } else {
                notifyUser(R.string.photo_camera_permission);
            }
            return;
        }
        if (requestCode != REQUEST_MICROPHONE) {
            return;
        }
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            preferences.edit().putBoolean(HANDS_FREE_PREFERENCE, true).apply();
            if (screen == Screen.REHEARSAL) {
                // The running service may lack the microphone, which it gets only with the permission.
                RehearsalService.start(this, scriptTitle);
            }
            render();
            listenIfNeeded();
        } else {
            notifyUser(R.string.hands_free_permission);
        }
    }

    private boolean isMyTurn() {
        return position < scene.lines.size()
            && !RehearsalOptions.shouldSpeak(mode, role, scene.lines.get(position).role);
    }

    private void listenIfNeeded() {
        if (!handsFreeEnabled() || !rehearsalActive() || screen != Screen.REHEARSAL || !isMyTurn()) {
            return;
        }
        cancelLineEnd();
        heardText.clear();
        bestCoverage = 0;
        listenAttempts = 0;
        listeningPaused = false;
        startListening();
    }

    private void startListening() {
        if (handsFree == null) {
            handsFree = new HandsFree(this);
        }
        int target = position;
        handsFree.start(new HandsFree.Listener() {
            private boolean stale() {
                return target != position || screen != Screen.REHEARSAL || !handsFreeEnabled() || !rehearsalActive();
            }

            @Override
            public void onListening() {
                if (!stale()) {
                    listening = true;
                    listeningPaused = false;
                    updateListeningPanel();
                }
            }

            @Override
            public void onPartial(String text) {
                if (!stale() && heardText.partial(text)) {
                    updateListeningPanel();
                    awaitLineEnd(target, false);
                }
            }

            @Override
            public void onLoudness(float decibels) {
                meter.heardVoice(decibels);
            }

            @Override
            public void onHeard(String text) {
                listening = false;
                if (stale()) {
                    return;
                }
                heardText.result(text);
                double said = heardCoverage(target);
                if (said > bestCoverage) {
                    // The line is coming along, however many pauses it has.
                    bestCoverage = said;
                    listenAttempts = 0;
                }
                if (awaitLineEnd(target, true) || ++listenAttempts < LISTEN_RETRIES) {
                    startListening();
                } else {
                    missedLines.add(target);
                    pauseListening();
                }
            }

            @Override
            public void onSilence() {
                listening = false;
                if (stale()) {
                    return;
                }
                heardText.keepRunning();
                if (++listenAttempts < LISTEN_RETRIES) {
                    startListening();
                } else {
                    pauseListening();
                }
            }

            @Override
            public void onFailure(boolean permanent) {
                listening = false;
                if (stale()) {
                    return;
                }
                if (permanent) {
                    cancelLineEnd();
                    preferences.edit().putBoolean(HANDS_FREE_PREFERENCE, false).apply();
                    notifyUser(R.string.hands_free_permission);
                    render();
                } else if (++listenAttempts < LISTEN_RETRIES) {
                    main.postDelayed(() -> {
                        if (!stale()) {
                            startListening();
                        }
                    }, 700);
                } else {
                    pauseListening();
                }
            }
        }, language.locale);
    }

    private double heardCoverage(int target) {
        return HandsFree.coverage(scene.lines.get(target).text, heardText.all(), language.locale);
    }

    /**
     * Moves on shortly after the end of the line was heard, unless more words come. When a result
     * ends with most of the line but not its last words, the actor may be holding a pause or may
     * have ended it differently: only a long silence then moves on. False when neither is the case.
     */
    private boolean awaitLineEnd(int target, boolean result) {
        int pause = LineEnd.pauseAfter(scene.lines.get(target).text, heardText.all(), language.locale);
        if (pause == LineEnd.NOT_YET && result && heardCoverage(target) >= LINE_SAID) {
            pause = UNSURE_END_MILLIS;
        }
        cancelLineEnd();
        if (pause == LineEnd.NOT_YET) {
            return false;
        }
        lineEnd = () -> {
            lineEnd = null;
            if (target != position || screen != Screen.REHEARSAL || !handsFreeEnabled() || !rehearsalActive()) {
                return;
            }
            if (heardCoverage(target) < LINE_CLEAN) {
                missedLines.add(target);
            }
            moveTo(target + 1, true);
        };
        main.postDelayed(lineEnd, pause);
        return true;
    }

    private void cancelLineEnd() {
        if (lineEnd != null) {
            main.removeCallbacks(lineEnd);
            lineEnd = null;
        }
    }

    private void pauseListening() {
        listening = false;
        listeningPaused = true;
        render();
    }

    private void stopListening() {
        listening = false;
        listeningPaused = false;
        cancelLineEnd();
        if (handsFree != null) {
            handsFree.stop();
        }
    }

    private void updateListeningPanel() {
        if (heardView == null) {
            return;
        }
        String heard = heardText.all();
        heardView.setText(listeningPaused ? getString(R.string.listening_paused)
            : heard.isEmpty() ? getString(R.string.listening) : getString(R.string.heard, heard));
    }

    // ---------------------------------------------------------------- Practice report

    private void resetReport() {
        revealedLines.clear();
        retriedLines.clear();
        missedLines.clear();
        runCompleted = false;
    }

    // ---------------------------------------------------------------- Store review

    /**
     * Counts a rehearsal run to its last line and, after a few over a few days, asks for a Google
     * Play review over the finished screen (see {@link ReviewPrompt}). A run that ends while the
     * app is in the background is counted, but the request waits for one the actor sees.
     */
    private void rehearsalCompleted() {
        Analytics.log(this, Analytics.REHEARSAL_COMPLETE, Analytics.params(Analytics.PARAM_MODE,
            mode.name().toLowerCase(Locale.ROOT), Analytics.PARAM_CATEGORY, category.name()));
        int completed = preferences.getInt(REVIEW_COMPLETED_PREFERENCE, 0) + 1;
        preferences.edit().putInt(REVIEW_COMPLETED_PREFERENCE, completed).apply();
        if (!visible || !ReviewPrompt.shouldAsk(completed, firstUse(), preferences.getLong(REVIEW_ASKED_PREFERENCE, 0),
            System.currentTimeMillis())) {
            return;
        }
        main.postDelayed(() -> {
            // The actor may have gone back to a line or left the rehearsal meanwhile.
            if (visible && screen == Screen.REHEARSAL && position >= scene.lines.size()) {
                markReviewAsked();
                Feedback.askForReview(this);
            }
        }, REVIEW_DELAY_MILLIS);
    }

    /** Starts the wait for the next request: after one, or after the actor opened the store page. */
    private void markReviewAsked() {
        preferences.edit()
            .putLong(REVIEW_ASKED_PREFERENCE, System.currentTimeMillis())
            .putInt(REVIEW_COMPLETED_PREFERENCE, 0)
            .apply();
    }

    /** When the app was installed, so the wait counts from the first day of use. */
    @SuppressWarnings("deprecation")
    private long firstUse() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).firstInstallTime;
        } catch (PackageManager.NameNotFoundException error) {
            return 0;
        }
    }

    private void markRetry(int index) {
        if (mode == Mode.PRACTICE && index >= 0 && index < scene.lines.size()
            && !RehearsalOptions.shouldSpeak(mode, role, scene.lines.get(index).role)) {
            retriedLines.add(index);
        }
    }

    private Set<Integer> struggledLines() {
        Set<Integer> struggled = new TreeSet<>(revealedLines);
        struggled.addAll(retriedLines);
        struggled.addAll(missedLines);
        for (java.util.Iterator<Integer> it = struggled.iterator(); it.hasNext();) {
            if (it.next() >= scene.lines.size()) {
                it.remove();
            }
        }
        return struggled;
    }

    /** Practises only the struggled lines, each preceded by its cue line. */
    private void startReview(Set<Integer> struggled) {
        List<Integer> base = reviewBase;
        TreeSet<Integer> keep = new TreeSet<>();
        for (int index : struggled) {
            int original = base == null ? index : base.get(index);
            keep.add(original);
            if (original > 0) {
                keep.add(original - 1);
            }
        }
        reviewBase = new ArrayList<>(keep);
        scene = fullScene.forSection(sectionIndex).subset(reviewBase);
        resetReport();
        moveTo(0, true);
    }

    private int speechMessage() {
        if (activeUtterance == null && useAiVoice() && !neural.isReady()
            && neural.state() != NeuralVoice.State.FAILED) {
            return R.string.ai_voice_loading;
        }
        if (activeUtterance != null) {
            if (recordingSpeaking) {
                return R.string.ensemble_recording_playing;
            }
            if (studioSpeaking) {
                return R.string.studio_playing;
            }
            if (aiSpeaking) {
                return R.string.ai_voice_playing;
            }
            return mode == Mode.LISTEN ? R.string.reading_playing : R.string.playing;
        }
        if (playbackFailed) {
            return R.string.speech_failed;
        }
        return switch (speechState) {
            case LOADING -> R.string.speech_loading;
            case READY -> !deviceVoiceAvailable(language) ? R.string.speech_unavailable
                : mode == Mode.LISTEN ? R.string.reading_ready : R.string.speech_ready;
            case UNAVAILABLE -> R.string.speech_unavailable;
        };
    }
}
