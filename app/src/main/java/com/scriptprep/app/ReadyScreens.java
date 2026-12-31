package com.scriptprep.app;

import static com.scriptprep.app.Ui.ACCENT;
import static com.scriptprep.app.Ui.ON_ACCENT_CONTAINER;
import static com.scriptprep.app.Ui.SURFACE;
import static com.scriptprep.app.Ui.SURFACE_HIGH;
import static com.scriptprep.app.Ui.TEXT;
import static com.scriptprep.app.Ui.TEXT_SECONDARY;
import static com.scriptprep.app.Ui.TEXT_TERTIARY;
import static com.scriptprep.app.Ui.VIOLET;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.scriptprep.app.ReadyTexts.Filter;
import com.scriptprep.app.ReadyTexts.Monologue;
import com.scriptprep.app.ReadyTexts.Play;
import com.scriptprep.app.ReadyTexts.ShortScene;
import com.scriptprep.app.RehearsalOptions.Visibility;
import com.scriptprep.app.Ui.Kind;
import com.scriptprep.app.Ui.Type;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The ready plays, scenes and monologues: their lists, their pages, and learning a monologue part by part. */
final class ReadyScreens {
    enum Page { LIST, PLAY, ROLE, MONOLOGUE, MEMORIZE }

    enum Action { ADD, PRACTISE, LISTEN, FILM }

    /** What someone picked to work on: a text for the library, and where to start in it. */
    static final class Choice {
        final Action action;
        final String id;
        final String title;
        final String text;
        final TextCategory category;
        final ScriptLanguage language;
        /** The scene to start with, or -1 for the whole text; {@code sections} is how many there are. */
        final int section;
        final int sections;
        final String role;

        Choice(Action action, String id, String title, String text, TextCategory category, ScriptLanguage language,
            int section, int sections, String role) {
            this.action = action;
            this.id = id;
            this.title = title;
            this.text = text;
            this.category = category;
            this.language = language;
            this.section = section;
            this.sections = sections;
            this.role = role;
        }
    }

    /** The frame these screens are drawn in. */
    interface Host {
        LinearLayout content();

        LinearLayout header();

        LinearLayout topBar(int icon, String title, Runnable navigate);

        LinearLayout footerBar();

        void render();

        /** Draws again what was waiting for a download, if it is still on the screen. */
        void loaded();

        /** Whether the page of a play or its roles is on the screen. */
        boolean onPlay();

        void notify(int message);

        void open(Page page);

        void back();

        void choose(Choice choice);
    }

    private static final String LANGUAGE_PREFERENCE = "ready_language";
    /** The part of a monologue to go on with. */
    private static final String PART_PREFIX = "memorize_part_";

    private final Activity activity;
    private final Ui ui;
    private final SharedPreferences preferences;
    private final Host host;

    private ReadyTexts.Kind kind = ReadyTexts.Kind.PLAYS;
    private final Map<ReadyTexts.Kind, Filter> filters = new HashMap<>();
    private String query = "";
    private String playSlug;
    /** Set when the role is picked for a short scene that is not in one of the plays. */
    private String sceneId;
    private int openAct = -1;
    private int section = -1;
    private String role;
    private String monologueId;
    private String openNote = "happening";
    private int part;
    private Visibility visibility = Visibility.FULL;
    private boolean peek;

    /** The lists are being downloaded, or that did not work. */
    private boolean loading;
    private boolean failed;
    /** The same for the text of the open play or scene. */
    private boolean textLoading;
    private boolean textFailed;
    /** What someone tapped before the text was there. */
    private Runnable afterText;
    /** Something on the screen is drawn without the texts it needs. */
    private boolean waiting;

    private String parsedKey;
    private Scene parsed;

    ReadyScreens(Activity activity, Ui ui, SharedPreferences preferences, Host host) {
        this.activity = activity;
        this.ui = ui;
        this.preferences = preferences;
        this.host = host;
    }

    // ---------------------------------------------------------------- State

    void save(Bundle state) {
        state.putString("ready_kind", kind.name());
        for (Map.Entry<ReadyTexts.Kind, Filter> entry : filters.entrySet()) {
            state.putString("ready_filter_" + entry.getKey(), entry.getValue().name());
        }
        state.putString("ready_query", query);
        state.putString("ready_play", playSlug);
        state.putString("ready_scene", sceneId);
        state.putInt("ready_act", openAct);
        state.putInt("ready_section", section);
        state.putString("ready_role", role);
        state.putString("ready_monologue", monologueId);
        state.putString("ready_note", openNote);
        state.putInt("ready_part", part);
        state.putString("ready_visibility", visibility.name());
        state.putBoolean("ready_peek", peek);
    }

    void restore(Bundle state) {
        kind = ReadyTexts.Kind.valueOf(state.getString("ready_kind", kind.name()));
        for (ReadyTexts.Kind value : ReadyTexts.Kind.values()) {
            String saved = state.getString("ready_filter_" + value);
            if (saved != null) {
                filters.put(value, Filter.valueOf(saved));
            }
        }
        query = state.getString("ready_query", "");
        playSlug = state.getString("ready_play");
        sceneId = state.getString("ready_scene");
        openAct = state.getInt("ready_act", -1);
        section = state.getInt("ready_section", -1);
        role = state.getString("ready_role");
        monologueId = state.getString("ready_monologue");
        openNote = state.getString("ready_note");
        part = state.getInt("ready_part");
        visibility = Visibility.valueOf(state.getString("ready_visibility", Visibility.FULL.name()));
        peek = state.getBoolean("ready_peek");
    }

    /** Whether the open page's text is still there: an update can take one away while the app is closed. */
    boolean complete() {
        Play play = play();
        Monologue monologue = monologue();
        return (playSlug == null || play != null && section < play.sections.size())
            && (sceneId == null || shortScene() != null)
            && (monologueId == null || monologue != null && part <= monologue.parts.size());
    }

    void forget() {
        playSlug = null;
        sceneId = null;
        monologueId = null;
        openAct = -1;
        section = -1;
        role = null;
        part = 0;
        parsed = null;
        afterText = null;
    }

    /** What the page shows, so redrawing it keeps its place and another one starts at the top. */
    String scrollKey() {
        return kind + "|" + playSlug + "|" + sceneId + "|" + monologueId + "|" + part;
    }

    /** The language of the ready texts: the one picked here, otherwise the app's own where there are texts. */
    ScriptLanguage language() {
        String saved = preferences.getString(LANGUAGE_PREFERENCE, null);
        if (saved != null) {
            ScriptLanguage picked = ScriptLanguage.fromCode(saved);
            if (ReadyTexts.LANGUAGES.contains(picked)) {
                return picked;
            }
        }
        return ReadyTexts.languageFor(ScriptLanguage.fromCode(
            activity.getResources().getConfiguration().getLocales().get(0).getLanguage()));
    }

    /** The lists, or null while they are not on the phone yet. */
    ReadyTexts texts() {
        return store().texts(language());
    }

    private ReadyStore store() {
        return ReadyStore.get(activity);
    }

    // ---------------------------------------------------------------- Downloads

    /** Gets the newest lists from the site: when the app opens, and when a list is missing. */
    void refresh() {
        if (loading || texts() != null && store().recent()) {
            return;
        }
        loading = true;
        failed = false;
        ScriptLanguage wanted = language();
        store().update(wanted, worked -> {
            loading = false;
            if (activity.isDestroyed()) {
                return;
            }
            if (texts() == null) {
                store().adopt();
            }
            failed = !worked && wanted == language();
            loaded();
        });
    }

    private void loaded() {
        if (waiting) {
            waiting = false;
            host.loaded();
        }
    }

    /** Shows lists that were downloaded meanwhile; only while no page of a ready text is open. */
    void adoptNew() {
        if (store().adopt()) {
            forget();
        }
        // Opening a list without texts tries again by itself.
        failed = false;
    }

    private String textPath() {
        Play play = play();
        ShortScene scene = play == null ? shortScene() : null;
        return play != null ? texts().path(play) : scene != null ? texts().path(scene) : null;
    }

    private boolean hasText() {
        String path = textPath();
        return path != null && store().has(path);
    }

    private void loadText() {
        String path = textPath();
        if (textLoading || path == null) {
            return;
        }
        textLoading = true;
        textFailed = false;
        store().fetch(language(), path, worked -> {
            textLoading = false;
            if (activity.isDestroyed()) {
                return;
            }
            if (!path.equals(textPath()) && host.onPlay() && !hasText()) {
                // Another text was opened meanwhile, and its page waits for its own.
                loadText();
                return;
            }
            if (!hasText() && host.onPlay() && store().adopt()) {
                // The site changed since the lists were read.
                parsed = null;
                if (!complete()) {
                    forget();
                    host.open(Page.LIST);
                    return;
                }
            }
            textFailed = !hasText();
            Runnable then = afterText;
            afterText = null;
            if (then != null && host.onPlay()) {
                if (textFailed) {
                    host.notify(R.string.ready_failed);
                } else {
                    then.run();
                }
            }
            loaded();
        });
    }

    /** In place of what is still being downloaded: a turning circle, or why it did not work and a way to try again. */
    private void addWaiting(LinearLayout content, boolean broken, Runnable retry) {
        waiting = true;
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        if (!broken) {
            ProgressBar circle = new ProgressBar(activity);
            circle.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
            box.addView(circle, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        }
        TextView message = ui.text(string(broken ? R.string.ready_failed : R.string.ready_loading), Type.BODY_LARGE,
            TEXT_SECONDARY);
        message.setGravity(Gravity.CENTER);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(message, ui.spaced(16));
        if (broken) {
            box.addView(ui.button(string(R.string.billing_retry), R.drawable.ic_replay, Kind.TONAL, view -> {
                retry.run();
                host.render();
            }), ui.wrapSpaced(16));
        }
        content.addView(box, ui.spaced(48));
    }

    /** Opens the list on one kind, with nothing searched or filtered. */
    void openList(ReadyTexts.Kind value) {
        kind = value;
        filters.remove(value);
        query = "";
        host.open(Page.LIST);
    }

    void render(Page page) {
        switch (page) {
            case LIST -> renderList();
            case PLAY -> renderPlay();
            case ROLE -> renderRole();
            case MONOLOGUE -> renderMonologue();
            case MEMORIZE -> renderMemorize();
        }
    }

    private String string(int id, Object... values) {
        return activity.getString(id, values);
    }

    // ---------------------------------------------------------------- Lists

    static int kindName(ReadyTexts.Kind kind) {
        return switch (kind) {
            case PLAYS -> R.string.ready_plays;
            case SCENES -> R.string.ready_scenes;
            case MONOLOGUES -> R.string.ready_monologues;
        };
    }

    static int[] counts(ReadyTexts texts) {
        return new int[] {texts.plays.size(), texts.scenes.size(), texts.monologues.size()};
    }

    /** Three small tiles that open the lists, for the first screen and the screen that adds a text. */
    LinearLayout kindTiles(int background, int color) {
        LinearLayout row = new LinearLayout(activity);
        ReadyTexts.Kind[] kinds = ReadyTexts.Kind.values();
        ReadyTexts texts = texts();
        int[] counts = texts == null ? null : counts(texts);
        waiting |= texts == null;
        for (int i = 0; i < kinds.length; i++) {
            ReadyTexts.Kind value = kinds[i];
            LinearLayout tile = new LinearLayout(activity);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setMinimumHeight(ui.dp(64));
            tile.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
            tile.setBackground(ui.ripple(ui.shape(background, 18), 0x22000000));
            if (counts != null) {
                TextView count = ui.text(String.valueOf(counts[i]), Type.TITLE, color);
                count.setTextSize(20);
                count.setTypeface(Ui.BOLD);
                count.setGravity(Gravity.CENTER);
                tile.addView(count);
            }
            TextView name = ui.text(string(kindName(value)), Type.CAPTION, color);
            name.setTypeface(Ui.MEDIUM);
            name.setSingleLine(true);
            name.setTextSize(14);
            name.setGravity(Gravity.CENTER);
            tile.addView(name);
            tile.setClickable(true);
            tile.setFocusable(true);
            tile.setContentDescription(string(kindName(value)) + (counts == null ? "" : ", " + counts[i]));
            tile.setOnClickListener(view -> openList(value));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
            params.leftMargin = i == 0 ? 0 : ui.dp(8);
            row.addView(tile, params);
        }
        return row;
    }

    private void renderList() {
        ReadyTexts texts = texts();
        LinearLayout header = host.header();
        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(8));
        header.addView(top, Ui.matchWidth());

        LinearLayout heading = new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(ui.text(string(R.string.tab_ready), Type.DISPLAY, TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout languageChip = ui.chip(string(language().label), R.drawable.ic_translate, TEXT_SECONDARY, SURFACE_HIGH);
        languageChip.setBackground(ui.ripple(ui.shape(SURFACE_HIGH, 22), 0x22FFFFFF));
        languageChip.setMinimumHeight(ui.dp(40));
        languageChip.setClickable(true);
        languageChip.setFocusable(true);
        languageChip.setContentDescription(string(R.string.ready_language) + ": " + string(language().label));
        languageChip.setOnClickListener(view -> chooseLanguage());
        heading.addView(languageChip);
        top.addView(heading, Ui.matchWidth());
        if (texts == null) {
            if (!failed) {
                refresh();
            }
            addWaiting(host.content(), failed, this::refresh);
            return;
        }

        ReadyTexts.Kind[] kinds = ReadyTexts.Kind.values();
        String[] names = new String[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            names[i] = string(kindName(kinds[i]));
        }
        top.addView(ui.segments(names, counts(texts), kind.ordinal(), SURFACE_HIGH, index -> {
            kind = kinds[index];
            query = "";
            host.render();
        }), ui.spaced(14));

        LinearLayout results = new LinearLayout(activity);
        results.setOrientation(LinearLayout.VERTICAL);
        top.addView(searchField(results), ui.spaced(12));

        LinearLayout content = host.content();
        FlowLayout chips = new FlowLayout(activity, ui.dp(8));
        for (Filter filter : Filter.of(kind)) {
            boolean on = filters.get(kind) == filter;
            chips.addView(ui.choiceChip(string(filterName(filter)), on, view -> {
                if (on) {
                    filters.remove(kind);
                } else {
                    filters.put(kind, filter);
                }
                host.render();
            }));
        }
        content.addView(chips, ui.spaced(0));
        content.addView(results, ui.spaced(14));
        fillResults(results);
    }

    private View searchField(LinearLayout results) {
        LinearLayout field = new LinearLayout(activity);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPadding(ui.dp(16), 0, ui.dp(8), 0);
        field.setBackground(ui.shape(SURFACE_HIGH, 24));
        field.setMinimumHeight(ui.dp(48));
        field.addView(ui.icon(R.drawable.ic_search, TEXT_SECONDARY, 22));
        EditText input = new EditText(activity);
        input.setId(R.id.ready_search);
        input.setBackground(null);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setTypeface(Ui.REGULAR);
        input.setTextSize(16);
        input.setTextColor(TEXT);
        input.setHintTextColor(TEXT_TERTIARY);
        input.setHint(switch (kind) {
            case PLAYS -> R.string.ready_search_plays;
            case SCENES -> R.string.ready_search_scenes;
            case MONOLOGUES -> R.string.ready_search_monologues;
        });
        input.setText(query);
        input.setPadding(ui.dp(10), ui.dp(10), ui.dp(8), ui.dp(10));
        View clear = ui.iconButton(R.drawable.ic_close, string(R.string.clear_text), TEXT_SECONDARY, 0, 44,
            view -> input.setText(""));
        clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        // Only the list changes while someone types, so the field keeps its place and the keyboard. It is
        // long, so it waits for a short pause.
        Runnable fill = () -> fillResults(results);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence value, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable value) {
                if (!value.toString().equals(query)) {
                    query = value.toString();
                    clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                    results.removeCallbacks(fill);
                    results.postDelayed(fill, 150);
                }
            }
        });
        field.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        field.addView(clear);
        return field;
    }

    private void fillResults(LinearLayout results) {
        results.removeAllViews();
        ReadyTexts texts = texts();
        if (texts == null) {
            return;
        }
        Filter filter = filters.get(kind);
        List<View> rows = new ArrayList<>();
        int plural = 0;
        switch (kind) {
            case PLAYS -> {
                plural = R.plurals.ready_play_count;
                for (Play play : texts.plays(query, filter)) {
                    rows.add(row(play, play.title, credit(play.author), TextUtils.join(" · ", firstThree(play.tags)),
                        view -> openPlay(play)));
                }
            }
            case SCENES -> {
                plural = R.plurals.ready_scene_count;
                for (ShortScene scene : texts.scenes(query, filter)) {
                    rows.add(row(null, scene.title, credit(scene.by), scene.meta, view -> openScene(scene)));
                }
            }
            case MONOLOGUES -> {
                plural = R.plurals.ready_monologue_count;
                for (Monologue monologue : texts.monologues(query, filter)) {
                    rows.add(row(null, monologue.quote, credit(monologue.by), TextUtils.join(" · ", monologue.tags),
                        view -> openMonologue(monologue.id)));
                }
            }
        }
        if (rows.isEmpty()) {
            TextView none = ui.text(string(R.string.ready_none), Type.BODY_LARGE, TEXT_SECONDARY);
            none.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            results.addView(none, ui.spaced(12));
            results.addView(ui.button(string(R.string.ready_clear), 0, Kind.TONAL, view -> {
                query = "";
                filters.remove(kind);
                host.render();
            }), ui.wrapSpaced(16));
            return;
        }
        TextView count = ui.text(activity.getResources().getQuantityString(plural, rows.size(), rows.size()),
            Type.BODY, TEXT_SECONDARY);
        results.addView(count, Ui.matchWidth());
        LinearLayout.LayoutParams first = (LinearLayout.LayoutParams) ui.divider(0).getLayoutParams();
        first.topMargin = ui.dp(8);
        for (int i = 0; i < rows.size(); i++) {
            View line = ui.divider(0);
            results.addView(line, i == 0 ? first : line.getLayoutParams());
            results.addView(rows.get(i), Ui.matchWidth());
        }
    }

    private static List<String> firstThree(List<String> values) {
        return values.subList(0, Math.min(3, values.size()));
    }

    /** The author without the translator, who is named on the text's own page. */
    static String credit(String by) {
        return by.replaceAll("\\s*[.·,(]\\s*(Çeviren|Çeviri|Translated|Translation|Traduzione|Tradotto|Traduttore)\\b.*", "");
    }

    private View row(Play cover, String title, String by, String meta, View.OnClickListener action) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, ui.dp(12), 0, ui.dp(12));
        row.setBackground(ui.rippleMask(0x1FFFFFFF, 12));
        if (cover != null) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(54), ui.dp(72));
            params.rightMargin = ui.dp(14);
            row.addView(new CoverView(activity, cover), params);
        }
        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = ui.serif(title, 19, TEXT);
        name.setTypeface(Ui.SERIF_MEDIUM);
        name.setLineSpacing(0, 1.05f);
        name.setMaxLines(3);
        name.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name);
        TextView author = ui.text(by, Type.BODY, TEXT_SECONDARY);
        author.setTextSize(14);
        author.setMaxLines(2);
        author.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(author, ui.spaced(2));
        TextView detail = ui.text(meta, Type.BODY, VIOLET);
        detail.setTextSize(14);
        labels.addView(detail, ui.spaced(2));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(ui.icon(R.drawable.ic_chevron_right, TEXT_SECONDARY, 22));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(action);
        return row;
    }

    private static int filterName(Filter filter) {
        return switch (filter) {
            case COMEDY -> R.string.ready_comedy;
            case DRAMA -> R.string.ready_drama;
            case TRAGEDY -> R.string.ready_tragedy;
            case SHORT -> R.string.ready_short;
            case FEW_ACTORS -> R.string.ready_few_actors;
            case MIXED -> R.string.ready_mixed;
            case MEN -> R.string.ready_men;
            case WOMEN -> R.string.ready_women;
            case FOR_WOMAN -> R.string.ready_for_woman;
            case FOR_MAN -> R.string.ready_for_man;
        };
    }

    private void chooseLanguage() {
        String[] labels = new String[ReadyTexts.LANGUAGES.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = string(ReadyTexts.LANGUAGES.get(i).label);
        }
        new AlertDialog.Builder(activity).setTitle(R.string.ready_language)
            .setSingleChoiceItems(labels, ReadyTexts.LANGUAGES.indexOf(language()), (dialog, index) -> {
                dialog.dismiss();
                preferences.edit().putString(LANGUAGE_PREFERENCE, ReadyTexts.LANGUAGES.get(index).code).apply();
                query = "";
                filters.clear();
                failed = false;
                host.render();
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    // ---------------------------------------------------------------- A play

    private void openPlay(Play play) {
        playSlug = play.slug;
        sceneId = null;
        role = null;
        section = -1;
        openAct = -1;
        textFailed = false;
        afterText = null;
        host.open(Page.PLAY);
    }

    private void openScene(ShortScene scene) {
        role = null;
        textFailed = false;
        afterText = null;
        if (scene.play != null) {
            playSlug = scene.play;
            sceneId = null;
            section = scene.section;
        } else {
            playSlug = null;
            sceneId = scene.id;
            section = -1;
        }
        host.open(Page.ROLE);
    }

    private Play play() {
        ReadyTexts texts = playSlug == null ? null : texts();
        return texts == null ? null : texts.play(playSlug);
    }

    private ShortScene shortScene() {
        ReadyTexts texts = sceneId == null ? null : texts();
        if (texts != null) {
            for (ShortScene scene : texts.scenes) {
                if (scene.id.equals(sceneId)) {
                    return scene;
                }
            }
        }
        return null;
    }

    /** The open play or scene as the rehearsal reads it. */
    private Scene parsed() {
        String key = language().code + "/" + playSlug + "/" + sceneId;
        if (parsed == null || !key.equals(parsedKey)) {
            parsed = Scene.parse(text());
            parsedKey = key;
        }
        return parsed;
    }

    /** The text of the open play or scene; only called once it is on the phone. */
    private String text() {
        String text = store().text(textPath());
        return text == null ? "" : text;
    }

    private void renderPlay() {
        host.topBar(R.drawable.ic_back, null, host::back);
        Play play = play();
        if (play == null) {
            return;
        }
        if (!hasText() && !textFailed) {
            // Most people go on to a role, so its text is on the way while they read about the play.
            loadText();
        }
        LinearLayout content = host.content();
        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new CoverView(activity, play), new LinearLayout.LayoutParams(ui.dp(108), ui.dp(144)));
        LinearLayout names = new LinearLayout(activity);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView title = ui.serif(play.title, play.title.length() > 18 ? 26 : 34, TEXT);
        title.setTypeface(Ui.SERIF_MEDIUM);
        title.setLineSpacing(0, 1f);
        names.addView(title);
        names.addView(ui.text(play.author, Type.BODY, TEXT_SECONDARY), ui.spaced(6));
        TextView tags = ui.text(TextUtils.join(" · ", play.tags), Type.LABEL, VIOLET);
        names.addView(tags, ui.spaced(6));
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(0, -2, 1);
        beside.leftMargin = ui.dp(18);
        head.addView(names, beside);
        content.addView(head, Ui.matchWidth());
        TextView lead = ui.text(play.lead, Type.BODY_LARGE, TEXT_SECONDARY);
        lead.setLineSpacing(ui.dp(4), 1);
        content.addView(lead, ui.spaced(20));

        if (!play.picks.isEmpty()) {
            content.addView(ui.text(string(R.string.ready_start_here), Type.SUBTITLE, TEXT), ui.spaced(24));
            List<View> rows = new ArrayList<>();
            for (ReadyTexts.Pick pick : play.picks) {
                rows.add(ui.listRow(0, pick.title, pick.meta, view -> {
                    if (pick.monologue != null) {
                        openMonologue(pick.monologue);
                    } else {
                        pickRole(pick.section);
                    }
                }));
            }
            content.addView(ui.box(rows), ui.spaced(10));
        }

        content.addView(ui.text(string(R.string.ready_all_scenes), Type.SUBTITLE, TEXT), ui.spaced(26));
        if (actCount(play) < 2) {
            List<View> rows = new ArrayList<>();
            for (int i = 0; i < play.sections.size(); i++) {
                rows.add(sectionRow(play, i));
            }
            content.addView(ui.box(rows), ui.spaced(10));
        } else {
            LinearLayout.LayoutParams gap = ui.spaced(10);
            LinearLayout acts = new LinearLayout(activity);
            acts.setOrientation(LinearLayout.VERTICAL);
            for (int act = 1; act <= actCount(play); act++) {
                addAct(acts, play, act);
            }
            acts.addView(ui.divider(0));
            content.addView(acts, gap);
        }
        TextView source = ui.text(play.source, Type.CAPTION, TEXT_TERTIARY);
        source.setLineSpacing(ui.dp(3), 1);
        content.addView(source, ui.spaced(26));

        LinearLayout actions = host.footerBar();
        LinearLayout row = new LinearLayout(activity);
        LinearLayout add = ui.button(string(R.string.ready_add), 0, Kind.TONAL, view -> {
            if (hasText()) {
                choose(Action.ADD, (String) null);
            } else {
                afterText = () -> choose(Action.ADD, (String) null);
                loadText();
            }
        });
        add.setMinimumHeight(ui.dp(56));
        row.addView(add, new LinearLayout.LayoutParams(0, -1, 0.75f));
        LinearLayout pick = ui.button(string(R.string.ready_pick_role), R.drawable.ic_person, Kind.PRIMARY,
            view -> pickRole(firstSection(play)));
        pick.setMinimumHeight(ui.dp(56));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, -1, 1);
        wide.leftMargin = ui.dp(10);
        row.addView(pick, wide);
        actions.addView(row, Ui.matchWidth());
    }

    /** The whole of a short play; the first suggested scene of a longer one, which is a better start. */
    private static int firstSection(Play play) {
        if (play.sections.size() < 2) {
            return -1;
        }
        for (ReadyTexts.Pick pick : play.picks) {
            if (pick.monologue == null && pick.section >= 0) {
                return pick.section;
            }
        }
        return 0;
    }

    private void addAct(LinearLayout list, Play play, int act) {
        List<View> rows = new ArrayList<>();
        for (int i = 0; i < play.sections.size(); i++) {
            if (play.sections.get(i).act == act) {
                rows.add(sectionRow(play, i));
            }
        }
        if (rows.isEmpty()) {
            return;
        }
        boolean open = openAct == act;
        String name = actName(play, act);
        String count = activity.getResources().getQuantityString(R.plurals.ready_scene_count, rows.size(), rows.size());
        list.addView(accordion(name + " · " + count, name.length(), open, view -> {
            openAct = open ? -1 : act;
            host.render();
        }));
        if (open) {
            LinearLayout.LayoutParams params = Ui.matchWidth();
            params.bottomMargin = ui.dp(12);
            list.addView(ui.box(rows), params);
        }
    }

    /** A heading that opens and closes what is under it. */
    private View accordion(String label, int strong, boolean open, View.OnClickListener action) {
        LinearLayout group = new LinearLayout(activity);
        group.setOrientation(LinearLayout.VERTICAL);
        group.addView(ui.divider(0));
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.dp(54));
        row.setBackground(ui.rippleMask(0x1FFFFFFF, 12));
        android.text.SpannableString text = new android.text.SpannableString(label);
        text.setSpan(new android.text.style.ForegroundColorSpan(TEXT_SECONDARY), strong, label.length(), 0);
        row.addView(ui.text(text, Type.SUBTITLE, TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(ui.icon(open ? R.drawable.ic_close : R.drawable.ic_add, ACCENT, 22));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(action);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View view, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.addAction(open ? android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE
                    : android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND);
            }

            @Override
            public boolean performAccessibilityAction(View view, int act, Bundle arguments) {
                if (act == android.view.accessibility.AccessibilityNodeInfo.ACTION_EXPAND
                    || act == android.view.accessibility.AccessibilityNodeInfo.ACTION_COLLAPSE) {
                    return view.performClick();
                }
                return super.performAccessibilityAction(view, act, arguments);
            }
        });
        group.addView(row, Ui.matchWidth());
        return group;
    }

    private static int actCount(Play play) {
        int count = 0;
        for (ReadyTexts.Section entry : play.sections) {
            count = Math.max(count, entry.act);
        }
        return count;
    }

    private String actName(Play play, int act) {
        return act <= play.acts.size() ? play.acts.get(act - 1) : string(R.string.act_number, act);
    }

    private String sectionName(ReadyTexts.Section entry) {
        String number = string(R.string.scene_number, entry.number);
        return entry.title.isEmpty() ? number : entry.title;
    }

    private View sectionRow(Play play, int index) {
        ReadyTexts.Section entry = play.sections.get(index);
        List<String> cast = new ArrayList<>();
        for (String name : entry.cast) {
            cast.add(properName(name));
        }
        LinearLayout row = ui.listRow(0, sectionName(entry), TextUtils.join(", ", cast), view -> pickRole(index));
        return row;
    }

    private String properName(String role) {
        return RoleNames.proper(role, language().locale);
    }

    // ---------------------------------------------------------------- Picking a role

    private void pickRole(int index) {
        section = index;
        sceneId = null;
        role = null;
        host.open(Page.ROLE);
    }

    private void renderRole() {
        host.topBar(R.drawable.ic_back, null, host::back);
        Play play = play();
        ShortScene scene = play == null ? shortScene() : null;
        if (play == null && scene == null) {
            return;
        }
        LinearLayout content = host.content();
        String title = play != null ? play.title : scene.title;
        TextView heading = ui.text(string(R.string.role_question), Type.DISPLAY, TEXT);
        content.addView(heading, ui.spaced(0));
        TextView from = ui.serif(title, 18, ON_ACCENT_CONTAINER);
        content.addView(from, ui.spaced(6));
        content.addView(ui.text(string(R.string.role_question_detail), Type.BODY_LARGE, TEXT_SECONDARY), ui.spaced(4));

        if (!hasText()) {
            if (!textFailed) {
                loadText();
            }
            addWaiting(content, textFailed, this::loadText);
            return;
        }
        Scene whole = parsed();
        Scene target = whole.forSection(section);
        if (play != null && play.sections.size() > 1) {
            ReadyTexts.Section entry = section < 0 ? null : play.sections.get(section);
            String value = entry == null ? string(R.string.ready_whole_play)
                : actCount(play) > 1 ? actName(play, entry.act) + " · " + sectionName(entry) : sectionName(entry);
            content.addView(ui.box(java.util.Collections.singletonList(
                ui.valueRow(R.drawable.ic_list, string(R.string.ready_section), value, view -> chooseSection(play)))),
                ui.spaced(18));
        } else if (scene != null && !scene.detail.isEmpty()) {
            TextView about = ui.text(scene.detail, Type.BODY, TEXT_SECONDARY);
            content.addView(about, ui.spaced(12));
        }

        Map<String, Integer> lines = new HashMap<>();
        for (Scene.Line line : target.lines) {
            lines.merge(line.role, 1, Integer::sum);
        }
        List<String> roles = new ArrayList<>(target.roles);
        roles.sort((a, b) -> Integer.compare(lines.getOrDefault(b, 0), lines.getOrDefault(a, 0)));
        if (role == null || !target.roles.contains(role)) {
            role = roles.get(0);
        }
        int top = 18;
        for (String name : roles) {
            int count = lines.getOrDefault(name, 0);
            content.addView(ui.pickCard(properName(name),
                activity.getResources().getQuantityString(R.plurals.line_count, count, count), name.equals(role), true,
                view -> {
                    role = name;
                    host.render();
                }), ui.spaced(top));
            top = 8;
        }
        LinearLayout start = ui.button(string(R.string.practice_start), R.drawable.ic_play, Kind.PRIMARY,
            view -> choose(Action.PRACTISE, role));
        start.setMinimumHeight(ui.dp(56));
        host.footerBar().addView(start, Ui.matchWidth());
    }

    private void chooseSection(Play play) {
        String[] labels = new String[play.sections.size() + 1];
        labels[0] = string(R.string.ready_whole_play);
        for (int i = 0; i < play.sections.size(); i++) {
            ReadyTexts.Section entry = play.sections.get(i);
            labels[i + 1] = actCount(play) > 1 ? actName(play, entry.act) + " · " + sectionName(entry) : sectionName(entry);
        }
        new AlertDialog.Builder(activity).setTitle(R.string.ready_section)
            .setSingleChoiceItems(labels, section + 1, (dialog, index) -> {
                dialog.dismiss();
                section = index - 1;
                host.render();
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void choose(Action action, String chosenRole) {
        Play play = play();
        ShortScene scene = play == null ? shortScene() : null;
        ReadyTexts texts = texts();
        host.choose(new Choice(action, texts.libraryId(play != null ? play.slug : "scene-" + scene.id),
            play != null ? play.title : scene.title, text(), TextCategory.ROLE_REHEARSAL, texts.language,
            action == Action.ADD ? -1 : section, play != null ? play.sections.size() : 1, chosenRole));
    }

    // ---------------------------------------------------------------- A monologue

    private void openMonologue(String id) {
        monologueId = id;
        openNote = "happening";
        host.open(Page.MONOLOGUE);
    }

    private Monologue monologue() {
        ReadyTexts texts = monologueId == null ? null : texts();
        return texts == null ? null : texts.monologue(monologueId);
    }

    private void renderMonologue() {
        host.topBar(R.drawable.ic_back, null, host::back);
        Monologue monologue = monologue();
        if (monologue == null) {
            return;
        }
        LinearLayout content = host.content();
        TextView quote = ui.serif(monologue.quote, 28, TEXT);
        quote.setTypeface(Ui.SERIF_MEDIUM);
        quote.setLineSpacing(0, 1.08f);
        content.addView(quote, ui.spaced(4));
        content.addView(ui.text(monologue.by, Type.BODY_LARGE, TEXT_SECONDARY), ui.spaced(8));
        content.addView(ui.text(TextUtils.join(" · ", monologue.tags), Type.LABEL, VIOLET), ui.spaced(6));

        LinearLayout card = ui.card(SURFACE, null);
        card.setPadding(ui.dp(20), ui.dp(18), ui.dp(20), ui.dp(20));
        for (int i = 0; i < monologue.parts.size(); i++) {
            ReadyTexts.Part piece = monologue.parts.get(i);
            if (!piece.name.isEmpty()) {
                card.addView(ui.text(piece.name, Type.OVERLINE, TEXT_TERTIARY), ui.spaced(i == 0 ? 0 : 20));
            }
            TextView lines = ui.serif(TextUtils.join(monologue.prose ? "\n\n" : "\n", piece.lines), 18, TEXT);
            lines.setLineSpacing(ui.dp(5), 1);
            lines.setTextIsSelectable(true);
            card.addView(lines, ui.spaced(6));
        }
        content.addView(card, ui.spaced(20));

        LinearLayout notes = new LinearLayout(activity);
        notes.setOrientation(LinearLayout.VERTICAL);
        note(notes, "happening", R.string.ready_happening, monologue.happening);
        note(notes, "how", R.string.ready_how, pairs(monologue.how, " "));
        note(notes, "words", R.string.ready_words, pairs(monologue.words, ": "));
        note(notes, "learn", R.string.ready_learn, TextUtils.join("\n\n", monologue.learn));
        note(notes, "source", R.string.ready_source, monologue.source);
        content.addView(notes, ui.spaced(20));

        LinearLayout actions = host.footerBar();
        int saved = Math.min(preferences.getInt(partKey(monologue), 0), monologue.parts.size() - 1);
        LinearLayout learn = ui.button(string(saved > 0 ? R.string.memorize_continue : R.string.memorize_start),
            R.drawable.ic_play, Kind.PRIMARY, view -> {
                part = Math.max(0, saved);
                visibility = Visibility.FULL;
                peek = false;
                choose(Action.ADD, monologue);
                host.open(Page.MEMORIZE);
            });
        learn.setMinimumHeight(ui.dp(56));
        actions.addView(learn, Ui.matchWidth());
        LinearLayout more = new LinearLayout(activity);
        more.addView(ui.button(string(R.string.listen_mode), R.drawable.ic_headphones, Kind.TONAL,
            view -> choose(Action.LISTEN, monologue)), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, -2, 1);
        second.leftMargin = ui.dp(10);
        more.addView(ui.button(string(R.string.ready_camera), R.drawable.ic_video, Kind.TONAL,
            view -> choose(Action.FILM, monologue)), second);
        actions.addView(more, ui.spaced(10));
    }

    private static CharSequence pairs(List<String[]> pairs, String join) {
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder();
        for (String[] pair : pairs) {
            if (text.length() > 0) {
                text.append("\n\n");
            }
            int start = text.length();
            text.append(pair[0]);
            text.setSpan(new android.text.style.ForegroundColorSpan(TEXT), start, text.length(), 0);
            text.append(join).append(pair[1]);
        }
        return text;
    }

    private void note(LinearLayout list, String key, int title, CharSequence body) {
        if (body == null || body.length() == 0) {
            return;
        }
        boolean open = key.equals(openNote);
        String label = string(title);
        list.addView(accordion(label, label.length(), open, view -> {
            openNote = open ? null : key;
            host.render();
        }));
        if (open) {
            TextView text = ui.text(body, Type.BODY_LARGE, TEXT_SECONDARY);
            text.setLineSpacing(ui.dp(4), 1);
            text.setPadding(0, 0, 0, ui.dp(18));
            list.addView(text, Ui.matchWidth());
        }
    }

    private void choose(Action action, Monologue monologue) {
        ReadyTexts texts = texts();
        String title = monologue.title;
        host.choose(new Choice(action, texts.libraryId("speech-" + monologue.id), title, monologue.text(),
            TextCategory.POEM_OR_MONOLOGUE, texts.language, -1, 1, null));
    }

    // ---------------------------------------------------------------- Learning a monologue

    private String partKey(Monologue monologue) {
        return PART_PREFIX + texts().libraryId("speech-" + monologue.id);
    }

    private void renderMemorize() {
        Monologue monologue = monologue();
        if (monologue == null) {
            host.topBar(R.drawable.ic_close, null, host::back);
            return;
        }
        int total = monologue.parts.size();
        part = Math.max(0, Math.min(part, total));
        boolean finished = part == total;
        String name = finished ? monologue.title : monologue.parts.get(part).name;
        LinearLayout bar = host.topBar(R.drawable.ic_close, name.isEmpty() ? monologue.title : name, host::back);
        TextView counter = ui.text(string(R.string.line_progress, Math.min(part + 1, total), total), Type.LABEL,
            TEXT_SECONDARY);
        counter.setPadding(ui.dp(8), 0, ui.dp(12), 0);
        bar.addView(counter);
        LinearLayout content = host.content();
        if (finished) {
            content.setGravity(Gravity.CENTER_VERTICAL);
            TextView done = ui.text(string(R.string.memorize_done), Type.DISPLAY, TEXT);
            done.setTextSize(36);
            content.addView(done, Ui.matchWidth());
            content.addView(ui.text(string(R.string.memorize_done_detail), Type.BODY_LARGE, TEXT_SECONDARY), ui.spaced(8));
            LinearLayout again = ui.button(string(R.string.memorize_harder), R.drawable.ic_replay, Kind.PRIMARY, view -> {
                Visibility[] levels = Visibility.values();
                visibility = levels[Math.min(visibility.ordinal() + 1, levels.length - 1)];
                move(monologue, 0);
            });
            again.setMinimumHeight(ui.dp(56));
            LinearLayout actions = host.footerBar();
            actions.addView(again, Ui.matchWidth());
            actions.addView(ui.button(string(R.string.finish_today), 0, Kind.TEXT, view -> host.back()), ui.spaced(4));
            return;
        }
        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(8));
        top.addView(ui.text(string(R.string.how_much_shows), Type.BODY, TEXT_SECONDARY));
        top.addView(ui.segments(visibilityNames(activity), null, visibility.ordinal(), SURFACE_HIGH, index -> {
            visibility = Visibility.values()[index];
            peek = false;
            host.render();
        }), ui.spaced(8));
        host.header().addView(top, Ui.matchWidth());

        content.setGravity(Gravity.CENTER_VERTICAL);
        List<String> shown = new ArrayList<>();
        for (String line : monologue.parts.get(part).lines) {
            shown.add(peek ? line : visibility.visibleText(line));
        }
        String text = TextUtils.join(monologue.prose ? "\n\n" : "\n", shown).trim();
        boolean hidden = text.isEmpty();
        TextView lines = ui.serif(hidden ? string(R.string.memorize_hidden) : text, 25, hidden ? TEXT_TERTIARY : TEXT);
        lines.setLineSpacing(ui.dp(9), 1);
        if (hidden) {
            lines.setTypeface(Ui.SERIF_ITALIC);
        }
        content.addView(lines, Ui.matchWidth());

        LinearLayout actions = host.footerBar();
        LinearLayout row = new LinearLayout(activity);
        LinearLayout look = ui.button(string(peek ? R.string.memorize_hide : R.string.memorize_show), R.drawable.ic_eye,
            Kind.TONAL, view -> {
                peek = !peek;
                host.render();
            });
        look.setMinimumHeight(ui.dp(56));
        look.setEnabled(visibility != Visibility.FULL);
        look.setAlpha(visibility == Visibility.FULL ? 0.5f : 1f);
        row.addView(look, new LinearLayout.LayoutParams(0, -1, 0.65f));
        LinearLayout next = ui.button(string(part + 1 < total ? R.string.memorize_next : R.string.memorize_finish),
            R.drawable.ic_next, Kind.PRIMARY, view -> move(monologue, part + 1));
        next.setMinimumHeight(ui.dp(56));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, -1, 1);
        wide.leftMargin = ui.dp(10);
        row.addView(next, wide);
        actions.addView(row, Ui.matchWidth());
    }

    private void move(Monologue monologue, int target) {
        part = target;
        peek = false;
        preferences.edit().putInt(partKey(monologue), target >= monologue.parts.size() ? 0 : target).apply();
        host.render();
    }

    /** Back inside the learning screen goes a part back first; false when there is none. */
    boolean stepBack() {
        Monologue monologue = monologue();
        if (monologue == null || part == 0) {
            return false;
        }
        move(monologue, part - 1);
        return true;
    }

    static String[] visibilityNames(Activity activity) {
        return new String[] {activity.getString(R.string.show_all), activity.getString(R.string.show_first_word),
            activity.getString(R.string.show_initials), activity.getString(R.string.show_none)};
    }
}
