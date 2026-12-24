package com.scriptprep.app;

import static com.scriptprep.app.Ui.ACCENT;
import static com.scriptprep.app.Ui.ACCENT_CONTAINER;
import static com.scriptprep.app.Ui.BACKGROUND;
import static com.scriptprep.app.Ui.DANGER;
import static com.scriptprep.app.Ui.SURFACE;
import static com.scriptprep.app.Ui.SURFACE_HIGHEST;
import static com.scriptprep.app.Ui.TEXT;
import static com.scriptprep.app.Ui.TEXT_SECONDARY;
import static com.scriptprep.app.Ui.TEXT_TERTIARY;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.scriptprep.app.Ui.Kind;
import com.scriptprep.app.Ui.Type;

import java.io.File;
import java.io.IOException;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Records the actor's own lines for an ensemble production, one line at a time, with the cue
 * line above it. Each take is kept on the device and uploaded for the rest of the cast.
 */
public final class RecordLinesActivity extends Activity {
    private static final String TAG = "ScriptPrep";
    static final String EXTRA_PRODUCTION = "production";
    static final String EXTRA_TITLE = "title";
    static final String EXTRA_TEXT = "text";
    static final String EXTRA_CATEGORY = "category";
    static final String EXTRA_ROLES = "roles";
    static final String EXTRA_NAME = "name";
    /** The scene to start in, an index into the text's sections; -1 or absent for the whole text. */
    static final String EXTRA_SECTION = "section";
    private static final int REQUEST_MICROPHONE = 21;
    /** Recordings shorter than this are treated as a slip of the finger. */
    private static final long MIN_MILLIS = 400;

    /** One of the actor's lines and the line before it that cues it. */
    private static final class Take {
        final Scene.Line line;
        final Scene.Line cue;
        final String key;

        /** Where the line first comes in the text. */
        final int position;

        Take(Scene.Line line, Scene.Line cue, int position) {
            this.line = line;
            this.cue = cue;
            this.key = EnsembleRecordings.lineKey(line.role, line.text);
            this.position = position;
        }
    }

    private enum State { IDLE, RECORDING, PLAYING }

    private final Handler main = new Handler(Looper.getMainLooper());
    /** The actor's lines in the scene being recorded: all of them, or one section's. */
    private final List<Take> takes = new ArrayList<>();
    private final List<Take> allTakes = new ArrayList<>();
    private Scene scene;
    private List<String> roles;
    /** The section being recorded, or -1 for the whole text. */
    private int section = -1;
    private final Set<String> uploading = new HashSet<>();
    private Ui ui;
    private EnsembleRecordings recordings;
    private String productionId;
    private String title;
    private String name;
    private int index;
    private State state = State.IDLE;

    private MediaRecorder recorder;
    private File recordingFile;
    private long recordingStarted;
    /** The loudest input of the take so far; 0 means the microphone gave nothing but silence. */
    private int peakLevel;
    /** The microphone was just allowed: start the take once the screen is back in front. */
    private boolean startWhenResumed;
    private boolean resumed;
    private MediaPlayer player;
    private TextView timer;
    private final SpeechMeter meter = new SpeechMeter();
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (state == State.RECORDING && timer != null) {
                long elapsed = SystemClock.elapsedRealtime() - recordingStarted;
                timer.setText(getString(R.string.record_timer, clock(elapsed), clock(EnsembleRecordings.MAX_MILLIS)));
                int now = sampleLevel();
                // Shows the voice coming in, so a take that hears nothing is noticed while recording.
                meter.microphone(SpeechMeter.loudness(now / 32767f));
                main.postDelayed(this, 80);
            }
        }
    };

    static Intent intent(Context context, Ensemble.Production production, List<String> roles, String name,
                         int section) {
        return new Intent(context, RecordLinesActivity.class)
            .putExtra(EXTRA_PRODUCTION, production.id)
            .putExtra(EXTRA_TITLE, production.title)
            .putExtra(EXTRA_TEXT, production.text)
            .putExtra(EXTRA_CATEGORY, production.category.name())
            .putStringArrayListExtra(EXTRA_ROLES, new ArrayList<>(roles))
            .putExtra(EXTRA_NAME, name)
            .putExtra(EXTRA_SECTION, section);
    }

    /** The actor's distinct lines, each with its cue; a repeated line is recorded once. */
    static List<Scene.Line[]> ownLines(Scene scene, List<String> roles) {
        List<Scene.Line[]> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < scene.lines.size(); i++) {
            Scene.Line line = scene.lines.get(i);
            if (!roles.contains(line.role) || !seen.add(EnsembleRecordings.lineKey(line.role, line.text))) {
                continue;
            }
            Scene.Line cue = null;
            for (int j = i - 1; j >= 0; j--) {
                if (!roles.contains(scene.lines.get(j).role)) {
                    cue = scene.lines.get(j);
                    break;
                }
            }
            result.add(new Scene.Line[] {line, cue});
        }
        return result;
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.wrapLegacyContext(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        recordings = new EnsembleRecordings(this);
        Intent intent = getIntent();
        productionId = intent.getStringExtra(EXTRA_PRODUCTION);
        title = intent.getStringExtra(EXTRA_TITLE);
        name = intent.getStringExtra(EXTRA_NAME);
        roles = intent.getStringArrayListExtra(EXTRA_ROLES);
        String text = intent.getStringExtra(EXTRA_TEXT);
        if (productionId == null || text == null || roles == null || roles.isEmpty()) {
            finish();
            return;
        }
        TextCategory category = TextCategory.fromSavedValue(intent.getStringExtra(EXTRA_CATEGORY));
        scene = category.parse(text, getString(R.string.solo_role));
        Map<String, Integer> firstPosition = new HashMap<>();
        for (int i = 0; i < scene.lines.size(); i++) {
            Scene.Line line = scene.lines.get(i);
            firstPosition.putIfAbsent(EnsembleRecordings.lineKey(line.role, line.text), i);
        }
        for (Scene.Line[] pair : ownLines(scene, roles)) {
            String key = EnsembleRecordings.lineKey(pair[0].role, pair[0].text);
            allTakes.add(new Take(pair[0], pair[1], firstPosition.getOrDefault(key, 0)));
        }
        int startSection = state == null ? intent.getIntExtra(EXTRA_SECTION, -1) : state.getInt("section", -1);
        selectSection(hasNamedSections() ? startSection : -1);
        index = state == null ? firstMissing() : Math.min(state.getInt("index"), Math.max(0, takes.size() - 1));
        drawBehindSystemBars();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("index", index);
        state.putInt("section", section);
    }

    // ------------------------------------------------------------ Scenes

    private boolean hasNamedSections() {
        for (Scene.Section part : scene.sections) {
            if (!part.title.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** Records one section's lines, or all of them with -1. */
    private void selectSection(int target) {
        section = target >= 0 && target < scene.sections.size() ? target : -1;
        takes.clear();
        for (Take take : allTakes) {
            if (inSection(take.position)) {
                takes.add(take);
            }
        }
    }

    private boolean inSection(int position) {
        if (section < 0) {
            return true;
        }
        Scene.Section part = scene.sections.get(section);
        return position >= part.start && position < part.end;
    }

    private String sectionLabel(int target) {
        if (target < 0) {
            return getString(R.string.record_whole_text);
        }
        String sectionTitle = scene.sections.get(target).title;
        return sectionTitle.isEmpty() ? getString(R.string.scene_title) + " " + (target + 1) : sectionTitle;
    }

    private void chooseSection() {
        String[] items = new String[scene.sections.size() + 1];
        items[0] = sectionLabel(-1);
        for (int i = 0; i < scene.sections.size(); i++) {
            Scene.Section part = scene.sections.get(i);
            int total = 0;
            int done = 0;
            for (Take take : allTakes) {
                if (take.position >= part.start && take.position < part.end) {
                    total++;
                    if (recordings.mine(productionId, take.key) != null) {
                        done++;
                    }
                }
            }
            items[i + 1] = sectionLabel(i) + " · " + getString(R.string.record_progress, done, total);
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.scene_title)
            .setSingleChoiceItems(items, section + 1, (dialog, which) -> {
                dialog.dismiss();
                stopPlaying();
                selectSection(which - 1);
                index = firstMissing();
                render();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * Shows the scene around the line being recorded: every line, the actor's own marked, the
     * current one highlighted. Tapping one of the actor's lines goes to it.
     */
    private void showScene() {
        if (state == State.RECORDING) {
            return;
        }
        int start = 0;
        int end = scene.lines.size();
        if (section >= 0) {
            start = scene.sections.get(section).start;
            end = scene.sections.get(section).end;
        }
        Take current = takes.isEmpty() ? null : takes.get(index);
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8));
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(section >= 0 ? sectionLabel(section) : title)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .create();
        View currentRow = null;
        for (int i = start; i < end; i++) {
            Scene.Line line = scene.lines.get(i);
            boolean own = roles.contains(line.role);
            boolean isCurrent = current != null && i == current.position;
            LinearLayout row = ui.card(isCurrent ? ACCENT_CONTAINER : (own ? SURFACE_HIGHEST : SURFACE), null);
            row.addView(ui.text(line.role, Type.OVERLINE, own ? ACCENT : TEXT_TERTIARY));
            row.addView(ui.serif(line.text, 16, own ? TEXT : TEXT_SECONDARY), ui.spaced(4));
            int target = takeAt(i);
            if (own && target >= 0) {
                row.setOnClickListener(view -> {
                    dialog.dismiss();
                    go(target);
                });
            }
            list.addView(row, ui.spaced(i == start ? 0 : 6));
            if (isCurrent) {
                currentRow = row;
            }
        }
        View scrollTo = currentRow;
        dialog.show();
        if (scrollTo != null) {
            scroll.post(() -> scroll.scrollTo(0, Math.max(0, scrollTo.getTop() - ui.dp(80))));
        }
    }

    /** The index in the recorded list of the take at a text position, or -1. */
    private int takeAt(int position) {
        Scene.Line line = scene.lines.get(position);
        String key = EnsembleRecordings.lineKey(line.role, line.text);
        for (int i = 0; i < takes.size(); i++) {
            if (takes.get(i).key.equals(key)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (startWhenResumed) {
            startWhenResumed = false;
            main.post(this::startRecording);
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onStop() {
        // Leaving the screen ends a take without saving it.
        if (state == State.RECORDING) {
            stopRecording(false);
        }
        stopPlaying();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        releaseRecorder();
        stopPlaying();
        super.onDestroy();
    }

    private int firstMissing() {
        for (int i = 0; i < takes.size(); i++) {
            if (recordings.mine(productionId, takes.get(i).key) == null) {
                return i;
            }
        }
        return 0;
    }

    private int recordedCount() {
        int count = 0;
        for (Take take : takes) {
            if (recordings.mine(productionId, take.key) != null) {
                count++;
            }
        }
        return count;
    }

    // ------------------------------------------------------------ Frame

    @SuppressWarnings("deprecation")
    private void drawBehindSystemBars() {
        Window window = getWindow();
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

    private void render() {
        timer = null;
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(BACKGROUND);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        bar.setMinimumHeight(ui.dp(60));
        bar.addView(ui.iconButton(R.drawable.ic_close, getString(R.string.action_close), TEXT, 0, 48,
            view -> finish()));
        TextView label = ui.text(getString(R.string.record_title), Type.TITLE, TEXT);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelParams.leftMargin = ui.dp(4);
        bar.addView(label, labelParams);
        if (!takes.isEmpty()) {
            bar.addView(ui.text(getString(R.string.line_progress, index + 1, takes.size()), Type.LABEL, TEXT_SECONDARY));
        }
        bar.addView(ui.iconButton(R.drawable.ic_list, getString(R.string.record_show_scene), TEXT, 0, 48,
            view -> showScene()));
        column.addView(bar, Ui.matchWidth());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        column.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(20));
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(16));
        footer.setBackgroundColor(SURFACE);
        column.addView(footer, Ui.matchWidth());

        if (hasNamedSections()) {
            // The scene being recorded; tap to record another one or the whole text.
            LinearLayout chooser = new LinearLayout(this);
            chooser.setGravity(Gravity.CENTER_VERTICAL);
            View chip = ui.chip(getString(R.string.scene_title) + ": " + sectionLabel(section),
                R.drawable.ic_list, ACCENT, ACCENT_CONTAINER);
            chip.setOnClickListener(view -> {
                if (state != State.RECORDING) {
                    chooseSection();
                }
            });
            chooser.addView(chip);
            content.addView(chooser, ui.spaced(8));
        }
        if (takes.isEmpty()) {
            content.addView(ui.text(getString(R.string.record_no_lines), Type.BODY_LARGE, TEXT_SECONDARY),
                ui.spaced(16));
        } else {
            renderTake(content, footer);
        }

        column.setOnApplyWindowInsetsListener((view, insets) -> {
            int[] bars = systemInsets(insets);
            view.setPadding(bars[0], bars[1], bars[2], bars[3]);
            return insets;
        });
        setContentView(column);
    }

    private void renderTake(LinearLayout content, LinearLayout footer) {
        Take take = takes.get(index);
        LinearLayout progress = ui.progress(recordedCount(), takes.size());
        progress.setContentDescription(getString(R.string.record_progress, recordedCount(), takes.size()));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, ui.dp(6));
        progressParams.topMargin = ui.dp(content.getChildCount() > 0 ? 16 : 4);
        content.addView(progress, progressParams);

        if (take.cue != null) {
            String who = RoleNames.proper(take.cue.role, Locale.getDefault());
            android.text.SpannableString cue = new android.text.SpannableString(who + ": " + take.cue.text);
            cue.setSpan(new android.text.style.ForegroundColorSpan(Ui.VIOLET), 0, who.length() + 1, 0);
            TextView cueText = ui.text(cue, Type.BODY_LARGE, TEXT_SECONDARY);
            cueText.setMaxLines(4);
            cueText.setEllipsize(TextUtils.TruncateAt.START);
            content.addView(cueText, ui.spaced(18));
        }
        content.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        TextView you = ui.text(getString(R.string.record_you, RoleNames.proper(take.line.role, Locale.getDefault())),
            Type.SUBTITLE, ACCENT);
        content.addView(you, ui.spaced(20));
        TextView line = ui.serif(take.line.text, take.line.text.length() > 200 ? 24 : 32, TEXT);
        line.setTypeface(Ui.SERIF_MEDIUM);
        line.setLineSpacing(0, 1.12f);
        content.addView(line, ui.spaced(10));
        content.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));

        File mine = recordings.mine(productionId, take.key);
        boolean has = mine != null;
        boolean active = state == State.RECORDING;
        if (active) {
            timer = ui.text(getString(R.string.record_timer, clock(0), clock(EnsembleRecordings.MAX_MILLIS)),
                Type.TITLE, DANGER);
            timer.setGravity(Gravity.CENTER);
            content.addView(timer, ui.spaced(12));
            content.addView(new WaveView(this, meter, WaveView.Motion.LISTENING, ACCENT), waveSize());
        }
        FrameLayout record = ui.iconButton(active ? R.drawable.ic_stop : R.drawable.ic_mic,
            getString(active ? R.string.record_stop : has ? R.string.record_again : R.string.record_start),
            Ui.ON_ACCENT, active ? DANGER : ACCENT, 104, view -> {
                if (state == State.RECORDING) {
                    stopRecording(true);
                } else {
                    startRecording();
                }
            });
        View glyph = record.getChildAt(0);
        glyph.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(44), ui.dp(44), Gravity.CENTER));
        LinearLayout.LayoutParams recordParams = new LinearLayout.LayoutParams(ui.dp(104), ui.dp(104));
        recordParams.gravity = Gravity.CENTER_HORIZONTAL;
        recordParams.topMargin = ui.dp(20);
        content.addView(record, recordParams);
        TextView hint = ui.text(getString(active ? R.string.record_tap_stop : uploading.contains(take.key)
            ? R.string.record_uploading : has ? R.string.record_done_again : R.string.record_tap),
            Type.BODY_LARGE, TEXT_SECONDARY);
        hint.setGravity(Gravity.CENTER);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(hint, ui.spaced(12));
        if (has && !active) {
            LinearLayout delete = ui.button(getString(R.string.action_delete), R.drawable.ic_delete, Kind.TEXT,
                view -> confirmDelete(take));
            LinearLayout.LayoutParams deleteParams = ui.wrapSpaced(2);
            deleteParams.gravity = Gravity.CENTER_HORIZONTAL;
            content.addView(delete, deleteParams);
        }

        boolean playing = state == State.PLAYING;
        LinearLayout row = new LinearLayout(this);
        addStep(row, R.string.record_previous_short, R.drawable.ic_previous, !active && index > 0, () -> go(index - 1));
        addStep(row, playing ? R.string.record_stop : R.string.record_listen, playing ? R.drawable.ic_stop
            : R.drawable.ic_play, !active && has, () -> togglePlay(mine));
        addStep(row, R.string.record_next_short, R.drawable.ic_next, !active && index < takes.size() - 1,
            () -> go(index + 1));
        footer.addView(row, Ui.matchWidth());
        if (active) {
            main.post(tick);
        }
    }

    private LinearLayout.LayoutParams waveSize() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, ui.dp(56));
        params.topMargin = ui.dp(8);
        return params;
    }

    private void addStep(LinearLayout row, int label, int icon, boolean enabled, Runnable action) {
        LinearLayout button = ui.button(getString(label), icon, Kind.TONAL, view -> action.run());
        button.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(10));
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.4f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.leftMargin = row.getChildCount() > 0 ? ui.dp(8) : 0;
        row.addView(button, params);
    }

    private void go(int target) {
        stopPlaying();
        index = target;
        render();
    }

    private static String clock(long millis) {
        long seconds = millis / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    // ------------------------------------------------------------ Recording

    private void startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_MICROPHONE);
            return;
        }
        stopPlaying();
        releaseRecorder();
        recordingFile = new File(getCacheDir(), "take.m4a");
        recordingFile.delete();
        try {
            recorder = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : newLegacyRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioChannels(1);
            recorder.setAudioSamplingRate(44_100);
            recorder.setAudioEncodingBitRate(EnsembleRecordings.BIT_RATE);
            recorder.setMaxDuration(EnsembleRecordings.MAX_MILLIS);
            recorder.setOutputFile(recordingFile.getPath());
            recorder.setOnInfoListener((ignored, what, extra) -> {
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    main.post(() -> stopRecording(true));
                }
            });
            recorder.prepare();
            recorder.start();
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Could not start recording", error);
            releaseRecorder();
            Toast.makeText(this, R.string.record_failed, Toast.LENGTH_LONG).show();
            return;
        }
        recordingStarted = SystemClock.elapsedRealtime();
        peakLevel = 0;
        state = State.RECORDING;
        render();
    }

    @SuppressWarnings("deprecation")
    private static MediaRecorder newLegacyRecorder() {
        return new MediaRecorder();
    }

    private void stopRecording(boolean keep) {
        if (state != State.RECORDING) {
            return;
        }
        long millis = SystemClock.elapsedRealtime() - recordingStarted;
        sampleLevel();
        boolean finished;
        try {
            recorder.stop();
            finished = true;
        } catch (RuntimeException error) {
            // stop() throws when nothing was captured, for example after a very short tap.
            finished = false;
        }
        releaseRecorder();
        state = State.IDLE;
        main.removeCallbacks(tick);
        if (!keep || !finished || millis < MIN_MILLIS) {
            if (keep) {
                Toast.makeText(this, R.string.record_too_short, Toast.LENGTH_SHORT).show();
            }
            render();
            return;
        }
        if (peakLevel == 0) {
            // Android hands a muted microphone over as silence rather than as an error, for
            // example while the microphone is switched off in the quick settings or another app
            // holds it. Uploading that take would play silence in everyone's rehearsal.
            Analytics.log(this, "record_silent");
            render();
            new AlertDialog.Builder(this)
                .setMessage(R.string.record_silent)
                .setPositiveButton(android.R.string.ok, null)
                .show();
            return;
        }
        Take take = takes.get(index);
        byte[] audio;
        try {
            audio = readAll(recordingFile);
        } catch (IOException error) {
            Toast.makeText(this, R.string.record_failed, Toast.LENGTH_LONG).show();
            render();
            return;
        }
        if (audio.length > EnsembleRecordings.MAX_BYTES) {
            Toast.makeText(this, R.string.record_too_long, Toast.LENGTH_LONG).show();
            render();
            return;
        }
        uploading.add(take.key);
        recordings.save(productionId, take.key, take.line.role, audio, Math.min(millis, EnsembleRecordings.MAX_MILLIS),
            name == null ? "" : name, ok -> {
                uploading.remove(take.key);
                if (!ok && !isDestroyed()) {
                    Toast.makeText(this, R.string.record_upload_failed, Toast.LENGTH_LONG).show();
                }
                if (!isDestroyed() && state == State.IDLE) {
                    render();
                }
            });
        render();
    }

    /** Reads the loudest input since the last reading and keeps the take's peak. */
    private int sampleLevel() {
        if (recorder == null) {
            return 0;
        }
        int now;
        try {
            now = recorder.getMaxAmplitude();
        } catch (RuntimeException error) {
            return 0;
        }
        peakLevel = Math.max(peakLevel, now);
        return now;
    }

    private static byte[] readAll(File file) throws IOException {
        byte[] bytes = new byte[(int) file.length()];
        try (FileInputStream in = new FileInputStream(file)) {
            int read = 0;
            while (read < bytes.length) {
                int count = in.read(bytes, read, bytes.length - read);
                if (count < 0) {
                    throw new IOException("Recording ended early");
                }
                read += count;
            }
        }
        return bytes;
    }

    private void releaseRecorder() {
        if (recorder != null) {
            try {
                recorder.reset();
            } catch (RuntimeException ignored) {
                // Already stopped.
            }
            recorder.release();
            recorder = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_MICROPHONE) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                // The permission dialog is still in front here; a take started now can hear only
                // silence, so it starts once this screen is back.
                if (resumed) {
                    startRecording();
                } else {
                    startWhenResumed = true;
                }
            } else {
                Toast.makeText(this, R.string.record_permission, Toast.LENGTH_LONG).show();
            }
        }
    }

    // ------------------------------------------------------------ Listening and deleting

    private void togglePlay(File file) {
        if (state == State.PLAYING) {
            stopPlaying();
            render();
            return;
        }
        try {
            player = new MediaPlayer();
            player.setDataSource(file.getPath());
            player.setOnCompletionListener(done -> {
                stopPlaying();
                render();
            });
            player.prepare();
            player.start();
            state = State.PLAYING;
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Could not play a recording", error);
            stopPlaying();
            Toast.makeText(this, R.string.speech_failed, Toast.LENGTH_SHORT).show();
        }
        render();
    }

    private void stopPlaying() {
        if (player != null) {
            try {
                player.stop();
            } catch (RuntimeException ignored) {
                // Not started yet.
            }
            player.release();
            player = null;
        }
        if (state == State.PLAYING) {
            state = State.IDLE;
        }
    }

    private void confirmDelete(Take take) {
        new AlertDialog.Builder(this)
            .setMessage(R.string.record_delete_confirm)
            .setPositiveButton(R.string.action_delete, (dialog, which) -> {
                stopPlaying();
                recordings.delete(productionId, take.key, ok -> {
                    if (!ok && !isDestroyed()) {
                        Toast.makeText(this, R.string.record_upload_failed, Toast.LENGTH_LONG).show();
                    }
                });
                render();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }
}
