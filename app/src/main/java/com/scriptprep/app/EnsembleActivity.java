package com.scriptprep.app;

import static com.scriptprep.app.Ui.ACCENT;
import static com.scriptprep.app.Ui.ACCENT_CONTAINER;
import static com.scriptprep.app.Ui.BACKGROUND;
import static com.scriptprep.app.Ui.SURFACE;
import static com.scriptprep.app.Ui.TEXT;
import static com.scriptprep.app.Ui.TEXT_SECONDARY;
import static com.scriptprep.app.Ui.TEXT_TERTIARY;
import static com.scriptprep.app.Ui.VIOLET;
import static com.scriptprep.app.Ui.VIOLET_CONTAINER;
import static com.scriptprep.app.Ui.VIOLET_TEXT;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseUser;
import com.scriptprep.app.Ui.Kind;
import com.scriptprep.app.Ui.Type;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ensemble rehearsal: sign in, share a text with the cast or join one with an invite code,
 * and take roles. Rehearsing hands a local copy of the text back to {@link MainActivity}.
 */
public final class EnsembleActivity extends Activity {
    static final String RESULT_SCRIPT_ID = "script_id";
    static final String RESULT_ROLE = "role";
    /** The scene chosen in the group, an index into the text's sections; absent for the whole text. */
    static final String RESULT_SECTION = "section";
    /** Result: the user wants to add a new text, which is shared as soon as it is saved. */
    static final String RESULT_ADD_TEXT = "add_text";
    /** Asks the main screen to open Premium, after a second group was turned down. */
    static final String RESULT_OPEN_PREMIUM = "open_premium";
    /** Extra: a text just saved in the library, to share right away. */
    static final String EXTRA_SHARE_SCRIPT = "share_script";
    /** Opens straight on one group, as back does from a shared text opened there. */
    static final String EXTRA_OPEN = "open_production";
    /** The tab picked in the bar at the bottom, for the main screens to open. */
    static final String RESULT_TAB = "open_tab";
    private static final int MAX_GROUP_NAME = 80;
    /** Invite links: https://…/join/?c=CODE opens memoeverything://join/CODE. */
    static final String INVITE_PAGE = "https://caglar-yildiz.github.io/Script-prep/join/?c=";

    private enum Screen { LIST, PICK, DETAIL }

    private Ui ui;
    private Ensemble ensemble;
    private EnsembleRecordings recordings;
    /** The scene picked in the open group for recording and rehearsing; -1 for the whole text. */
    private int sceneChoice = -1;
    private ScriptLibrary library;
    private Screen screen = Screen.LIST;
    private boolean busy;

    private List<Ensemble.Entry> entries;
    private Ensemble.Production production;
    private List<Ensemble.Member> members;
    private String openId;
    /** An invite code from a link, joined once the user has an identity. */
    private String pendingCode;

    private LinearLayout header;
    private LinearLayout footer;
    /** The only group opens by itself; not again after opening it failed. */
    private boolean openedOnly;
    private LinearLayout content;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.wrapLegacyContext(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        ensemble = new Ensemble(this);
        recordings = new EnsembleRecordings(this);
        library = new ScriptLibrary(getSharedPreferences("script_prep", MODE_PRIVATE));
        drawBehindSystemBars();
        if (state != null) {
            screen = Screen.valueOf(state.getString("screen", Screen.LIST.name()));
            openId = state.getString("open_id");
            sceneChoice = state.getInt("scene_choice", -1);
            pendingCode = state.getString("pending_code");
        } else {
            pendingCode = inviteCode(getIntent());
        }
        String toShare = state == null ? getIntent().getStringExtra(EXTRA_SHARE_SCRIPT) : null;
        ScriptLibrary.Script shareNow = toShare == null ? null : findScript(toShare);
        String openNow = state == null ? getIntent().getStringExtra(EXTRA_OPEN) : null;
        if (shareNow != null && ensemble.user() != null) {
            share(shareNow);
        } else if (pendingCode != null && ensemble.user() != null) {
            join(pendingCode);
        } else if (openNow != null && ensemble.user() != null) {
            open(openNow);
        } else if (screen == Screen.DETAIL && openId != null) {
            open(openId);
        } else {
            if (screen == Screen.DETAIL) {
                screen = Screen.LIST;
            }
            refreshList();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("screen", screen.name());
        state.putString("open_id", openId);
        state.putInt("scene_choice", sceneChoice);
        state.putString("pending_code", pendingCode);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String code = inviteCode(intent);
        if (code == null) {
            return;
        }
        if (ensemble.user() == null) {
            pendingCode = code;
            render();
        } else {
            join(code);
        }
    }

    /** The invite code in memoeverything://join/CODE or an invite page link, if any. */
    static String inviteCode(Intent intent) {
        android.net.Uri data = intent == null ? null : intent.getData();
        if (data == null) {
            return null;
        }
        String code = "join".equals(data.getHost()) ? data.getLastPathSegment() : data.getQueryParameter("c");
        code = code == null ? "" : Ensemble.normalizeCode(code);
        return code.length() == Ensemble.CODE_LENGTH ? code : null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (screen == Screen.LIST || screen == Screen.DETAIL && entries != null && entries.size() == 1) {
            super.onBackPressed();
        } else {
            showList();
        }
    }

    // ------------------------------------------------------------ Navigation

    private void showList() {
        sceneChoice = -1;
        screen = Screen.LIST;
        production = null;
        members = null;
        openId = null;
        refreshList();
    }

    private void refreshList() {
        if (ensemble.user() == null) {
            entries = null;
            render();
            return;
        }
        busy = true;
        render();
        ensemble.list(new Ensemble.Callback<>() {
            @Override
            public void done(List<Ensemble.Entry> value) {
                busy = false;
                entries = value;
                if (value.size() == 1 && !openedOnly && screen == Screen.LIST) {
                    openedOnly = true;
                    open(value.get(0).id);
                    return;
                }
                render();
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                entries = new ArrayList<>();
                report(failure);
                render();
            }
        });
    }

    private void open(String productionId) {
        screen = Screen.DETAIL;
        openId = productionId;
        busy = true;
        render();
        ensemble.load(productionId, new Ensemble.Callback<>() {
            @Override
            public void done(Ensemble.Production value) {
                production = value;
                // Keep a local copy, so the text can be rehearsed offline.
                saveLocalCopy(value);
                loadMembers();
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                report(failure);
                showList();
            }
        });
    }

    private void loadMembers() {
        ensemble.members(production.id, new Ensemble.Callback<>() {
            @Override
            public void done(List<Ensemble.Member> value) {
                openedOnly = false;
                busy = false;
                members = value;
                recordings.rememberCast(production.id, value);
                render();
                syncRecordings(null);
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                members = new ArrayList<>();
                report(failure);
                render();
            }
        });
    }

    /** Fetches the cast's new recordings, then redraws and runs the follow-up, if any. */
    private void syncRecordings(Runnable then) {
        if (production == null) {
            return;
        }
        String id = production.id;
        recordings.sync(id, ok -> {
            if (isDestroyed() || production == null || !production.id.equals(id)) {
                return;
            }
            if (then != null) {
                then.run();
            } else if (screen == Screen.DETAIL && !busy) {
                render();
            }
        });
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        // Back from recording: show the new count.
        if (screen == Screen.DETAIL && production != null && !busy) {
            render();
        }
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
                | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout());
            return new int[] {value.left, value.top, value.right, value.bottom};
        }
        return new int[] {insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
            insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom()};
    }

    private void render() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(BACKGROUND);
        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        column.addView(header, Ui.matchWidth());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        column.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(28));
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        column.addView(footer, Ui.matchWidth());

        if (ensemble.user() == null) {
            renderSignIn();
        } else {
            switch (screen) {
                case LIST -> renderList();
                case PICK -> renderPick();
                case DETAIL -> renderDetail();
            }
        }
        if (screen != Screen.PICK || ensemble.user() == null) {
            Tabs.fill(footer, this, ui, Tabs.Tab.TEAM, this::openTab);
        }
        int below = footer.getPaddingBottom();
        boolean tabs = footer.getChildCount() > 0;
        column.setOnApplyWindowInsetsListener((view, insets) -> {
            int[] bars = systemInsets(insets);
            view.setPadding(bars[0], bars[1], bars[2], tabs ? 0 : bars[3]);
            footer.setPadding(footer.getPaddingLeft(), footer.getPaddingTop(), footer.getPaddingRight(),
                below + (tabs ? bars[3] : 0));
            return insets;
        });
        setContentView(column);
    }

    private void openTab(Tabs.Tab tab) {
        deliver(new Intent().putExtra(RESULT_TAB, tab.name()));
        noTransition();
    }

    @SuppressWarnings("deprecation")
    private void noTransition() {
        overridePendingTransition(0, 0);
    }

    /** Hands a wish to the main screens, also when this screen was opened from an invite link. */
    private void deliver(Intent result) {
        if (getCallingActivity() == null) {
            result.setClass(this, MainActivity.class);
            result.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(result);
        } else {
            setResult(RESULT_OK, result);
        }
        finish();
    }

    /** A main screen's title with a button beside it. */
    private void tabTitle(int more, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.dp(56));
        row.addView(ui.text(getString(R.string.team_title), Type.DISPLAY, TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        if (action != null) {
            row.addView(ui.iconButton(R.drawable.ic_more, getString(more), TEXT_SECONDARY, 0, 48, view -> action.run()));
        }
        content.addView(row, ui.spaced(8));
    }

    private LinearLayout topBar(String title, Runnable navigate) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        bar.setMinimumHeight(ui.dp(60));
        bar.addView(ui.iconButton(R.drawable.ic_back, getString(R.string.action_back), TEXT, 0, 48,
            view -> navigate.run()));
        TextView label = ui.text(title == null ? "" : title, Type.TITLE, TEXT);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelParams.leftMargin = ui.dp(4);
        bar.addView(label, labelParams);
        header.addView(bar, Ui.matchWidth());
        return bar;
    }

    private void pageTitle(String overline, String title, String subtitle) {
        if (overline != null) {
            TextView label = ui.text(overline, Type.OVERLINE, ACCENT);
            content.addView(label, ui.spaced(12));
        }
        content.addView(ui.text(title, Type.DISPLAY, TEXT), ui.spaced(overline == null ? 16 : 6));
        if (subtitle != null) {
            content.addView(ui.text(subtitle, Type.BODY_LARGE, TEXT_SECONDARY), ui.spaced(8));
        }
    }

    private void sectionLabel(String label) {
        content.addView(ui.text(label, Type.SUBTITLE, TEXT), ui.spaced(28));
    }

    private void spinner() {
        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
        params.topMargin = ui.dp(40);
        params.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(progress, params);
    }

    // ------------------------------------------------------------ Identity

    private EditText nameField;

    private void renderSignIn() {
        tabTitle(0, null);
        pageTitle(null, getString(pendingCode == null
            ? R.string.ensemble_sign_in_title : R.string.ensemble_invited_title),
            getString(R.string.ensemble_sign_in_body));
        if (busy) {
            spinner();
            return;
        }
        String typed = nameField == null ? ensemble.name() : nameField.getText().toString();
        nameField = new EditText(this);
        nameField.setHint(R.string.ensemble_name_hint);
        nameField.setSingleLine(true);
        nameField.setText(typed);
        nameField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS
            | InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
        nameField.setFilters(new InputFilter[] {new InputFilter.LengthFilter(Ensemble.MAX_NAME_LENGTH)});
        nameField.setTextColor(TEXT);
        nameField.setHintTextColor(TEXT_TERTIARY);
        nameField.setTextSize(17);
        nameField.setBackground(ui.fieldBackground());
        nameField.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        content.addView(ui.text(getString(R.string.ensemble_name_label), Type.LABEL, TEXT_SECONDARY), ui.spaced(28));
        content.addView(nameField, ui.spaced(8));

        content.addView(ui.button(getString(pendingCode == null ? R.string.ensemble_start
            : R.string.ensemble_join_action), R.drawable.ic_next, Kind.PRIMARY, view -> start()), ui.spaced(20));
        TextView note = ui.text(getString(R.string.ensemble_device_note), Type.CAPTION, TEXT_TERTIARY);
        content.addView(note, ui.spaced(14));

        sectionLabel(getString(R.string.ensemble_returning));
        content.addView(ui.button(getString(R.string.ensemble_sign_in), R.drawable.ic_person, Kind.TONAL,
            view -> connectGoogle()), ui.spaced(10));
        content.addView(ui.button(getString(R.string.email_sign_in_title), R.drawable.ic_mail, Kind.OUTLINE,
            view -> connectEmail()), ui.spaced(10));
        TextView privacy = ui.text(getString(R.string.ensemble_privacy_note), Type.CAPTION, TEXT_TERTIARY);
        content.addView(privacy, ui.spaced(16));
    }

    private void start() {
        String name = Ensemble.cleanName(nameField.getText().toString());
        if (name.isEmpty()) {
            nameField.setError(getString(R.string.ensemble_name_needed));
            nameField.requestFocus();
            return;
        }
        busy = true;
        render();
        ensemble.start(name, new Ensemble.Callback<>() {
            @Override
            public void done(FirebaseUser value) {
                busy = false;
                afterSignIn();
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                report(failure);
                render();
            }
        });
    }

    private void afterSignIn() {
        nameField = null;
        if (pendingCode != null) {
            join(pendingCode);
        } else {
            showList();
        }
    }

    /** Signs in with Google, or links it to this device's identity when there is one. */
    private void connectGoogle() {
        boolean linking = ensemble.user() != null;
        EnsembleAccount.connectGoogle(this, ensemble, new EnsembleAccount.Listener() {
            @Override
            public void busy() {
                busy = true;
                render();
            }

            @Override
            public void changed(Ensemble.Connection connection) {
                busy = false;
                if (connection == Ensemble.Connection.SIGNED_IN && !linking) {
                    afterSignIn();
                } else if (connection == Ensemble.Connection.SIGNED_IN) {
                    showList();
                } else {
                    render();
                }
            }
        });
    }

    /**
     * Signs in with an email and password, or makes an account with them; with an identity on this
     * device, the email is linked to it.
     */
    private void connectEmail() {
        boolean linking = ensemble.user() != null;
        if (!linking && nameField != null) {
            // A new email account takes the name typed above, like starting without one does.
            ensemble.rememberName(Ensemble.cleanName(nameField.getText().toString()));
        }
        EnsembleAccount.connectEmail(this, ensemble, new EnsembleAccount.Listener() {
            @Override
            public void busy() {
                busy = true;
                render();
            }

            @Override
            public void changed(Ensemble.Connection connection) {
                busy = false;
                if (connection == null || connection == Ensemble.Connection.LINKED) {
                    render();
                    return;
                }
                if (linking) {
                    showList();
                } else {
                    afterSignIn();
                }
                if (ensemble.name().isEmpty()) {
                    // The cast sees this name; an account made in Settings may not have one yet.
                    EnsembleAccount.askName(EnsembleActivity.this, ensemble, accountChanged);
                }
            }
        });
    }

    /** Offers the two ways to keep this device's identity: a Google account or an email. */
    private void chooseLink() {
        String[] ways = {getString(R.string.ensemble_link), getString(R.string.email_link)};
        new AlertDialog.Builder(this)
            .setTitle(R.string.ensemble_account)
            .setItems(ways, (d, which) -> {
                if (which == 0) {
                    connectGoogle();
                } else {
                    connectEmail();
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Redraws after an account change made from a dialog. */
    private final EnsembleAccount.Listener accountChanged = new EnsembleAccount.Listener() {
        @Override
        public void busy() {
            busy = true;
            render();
        }

        @Override
        public void changed(Ensemble.Connection connection) {
            busy = false;
            if (ensemble.user() == null) {
                entries = null;
                screen = Screen.LIST;
                render();
            } else if (production != null) {
                loadMembers();
            } else {
                render();
            }
        }
    };

    private void showAccount() {
        boolean linked = ensemble.linked();
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
            .setTitle(ensemble.name().isEmpty() ? getString(R.string.ensemble_account) : ensemble.name())
            .setMessage(EnsembleAccount.status(this, ensemble))
            .setNeutralButton(R.string.ensemble_rename,
                (d, which) -> EnsembleAccount.askName(this, ensemble, accountChanged));
        if (linked) {
            dialog.setPositiveButton(R.string.ensemble_sign_out,
                (d, which) -> EnsembleAccount.confirmSignOut(this, ensemble, accountChanged));
        } else {
            dialog.setPositiveButton(R.string.ensemble_link_account, (d, which) -> chooseLink());
        }
        dialog.setNegativeButton(android.R.string.cancel, null).show();
    }

    // ------------------------------------------------------------ List

    private void renderList() {
        tabTitle(R.string.ensemble_account, this::showAccount);
        if (busy || entries == null) {
            spinner();
            return;
        }
        if (entries.isEmpty()) {
            LinearLayout empty = ui.card(VIOLET_CONTAINER, null);
            empty.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20));
            empty.addView(ui.text(getString(R.string.ensemble_sign_in_title), Type.TITLE, TEXT));
            empty.addView(ui.text(getString(R.string.ensemble_empty), Type.BODY, VIOLET_TEXT), ui.spaced(4));
            content.addView(empty, ui.spaced(12));
        }
        for (Ensemble.Entry entry : entries) {
            LinearLayout card = ui.card(VIOLET_CONTAINER, view -> open(entry.id));
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(ui.dp(20), ui.dp(20), ui.dp(16), ui.dp(20));
            TextView name = ui.serif(entry.title.isEmpty() ? getString(R.string.imported_title) : entry.title, 22, TEXT);
            name.setTypeface(Ui.SERIF_MEDIUM);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(ui.icon(R.drawable.ic_chevron_right, VIOLET, 22));
            content.addView(card, ui.spaced(10));
        }
        addJoinRows();
    }

    /** Joining with a code and starting a group, under the groups there are. */
    private void addJoinRows() {
        content.addView(ui.box(List.of(
            ui.listRow(R.drawable.ic_people, getString(R.string.ensemble_join), getString(R.string.team_join_detail),
                view -> askCode()),
            ui.listRow(R.drawable.ic_add, getString(R.string.team_new), getString(R.string.team_new_detail), view -> {
                screen = Screen.PICK;
                render();
            }))), ui.spaced(20));
    }

    private void askCode() {
        EditText field = new EditText(this);
        field.setHint(R.string.ensemble_join_hint);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(12)});
        field.setTextColor(TEXT);
        field.setHintTextColor(TEXT_TERTIARY);
        field.setLetterSpacing(0.2f);
        FrameLayout frame = new FrameLayout(this);
        frame.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        frame.addView(field);
        new AlertDialog.Builder(this)
            .setTitle(R.string.ensemble_join)
            .setView(frame)
            .setPositiveButton(R.string.ensemble_join_action, (dialog, which) -> join(field.getText().toString()))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
        field.requestFocus();
    }

    private void join(String code) {
        pendingCode = null;
        busy = true;
        render();
        ensemble.lookUp(code, new Ensemble.Callback<>() {
            @Override
            public void done(String productionId) {
                busy = false;
                whenGroupAllowed(productionId, () -> joinNow(code));
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                // Joining reports a wrong code or no connection the usual way.
                joinNow(code);
            }
        });
    }

    private void joinNow(String code) {
        busy = true;
        render();
        ensemble.join(code, new Ensemble.Callback<>() {
            @Override
            public void done(String productionId) {
                busy = false;
                open(productionId);
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                report(failure);
                refreshList();
            }
        });
    }

    // ------------------------------------------------------------ Share a text

    private void renderPick() {
        topBar(getString(R.string.ensemble_share), this::showList);
        pageTitle(null, getString(R.string.ensemble_pick_text), getString(R.string.ensemble_pick_text_detail));
        if (busy) {
            spinner();
            return;
        }
        List<ScriptLibrary.Script> shareable = new ArrayList<>();
        for (ScriptLibrary.Script script : library.list()) {
            // Copies of shared texts are already shared; texts without roles have no cast.
            if (!script.id.startsWith(Ensemble.LOCAL_PREFIX) && script.category.hasRoles()
                && !Scene.parse(script.text).roles.isEmpty()) {
                shareable.add(script);
            }
        }
        if (shareable.isEmpty()) {
            renderNoTexts();
            return;
        }
        boolean first = true;
        for (ScriptLibrary.Script script : shareable) {
            Scene parsed = Scene.parse(script.text);
            LinearLayout card = ui.card(SURFACE, view -> share(script));
            card.addView(ui.text(script.title.isEmpty() ? getString(R.string.imported_title) : script.title,
                Type.SUBTITLE, TEXT));
            TextView meta = ui.text(getResources().getQuantityString(R.plurals.role_count,
                parsed.roles.size(), parsed.roles.size()) + " · "
                + getResources().getQuantityString(R.plurals.line_count, parsed.lines.size(), parsed.lines.size()),
                Type.BODY, TEXT_SECONDARY);
            meta.setPadding(0, ui.dp(3), 0, 0);
            card.addView(meta);
            content.addView(card, ui.spaced(first ? 24 : 8));
            first = false;
        }
        content.addView(ui.button(getString(R.string.ensemble_add_text), R.drawable.ic_add, Kind.TONAL,
            view -> addText()), ui.spaced(16));
    }

    /** Nothing to share yet: add a text, try the sample scene, or join someone else's group. */
    private void renderNoTexts() {
        LinearLayout card = ui.card(SURFACE, null);
        card.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20));
        card.addView(ui.iconTile(R.drawable.ic_texts, ACCENT, ACCENT_CONTAINER, 48));
        card.addView(ui.text(getString(R.string.ensemble_no_texts_title), Type.TITLE, TEXT), ui.spaced(16));
        card.addView(ui.text(getString(R.string.ensemble_no_texts), Type.BODY, TEXT_SECONDARY), ui.spaced(6));
        card.addView(ui.button(getString(R.string.ensemble_add_text), R.drawable.ic_add, Kind.PRIMARY,
            view -> addText()), ui.spaced(20));
        card.addView(ui.button(getString(R.string.ensemble_share_sample), R.drawable.ic_play, Kind.TONAL,
            view -> shareSample()), ui.spaced(10));
        content.addView(card, ui.spaced(24));

        content.addView(ui.text(getString(R.string.ensemble_invited_question), Type.BODY, TEXT_SECONDARY),
            ui.spaced(24));
        content.addView(ui.button(getString(R.string.ensemble_join), R.drawable.ic_people, Kind.TEXT,
            view -> askCode()), ui.spaced(4));
    }

    /** Goes to the text creation screens; the new text is shared once saved. */
    private void addText() {
        Intent result = new Intent().putExtra(RESULT_ADD_TEXT, true);
        deliver(result);
    }

    /** Shares the built-in sample scene, so a cast can try ensemble rehearsal right away. */
    private void shareSample() {
        ScriptLanguage language = ScriptLanguage.forLocale(getResources().getConfiguration().getLocales().get(0));
        share(new ScriptLibrary.Script("sample", getString(R.string.sample_title), getString(R.string.sample_script),
            TextCategory.ROLE_REHEARSAL, language));
    }

    private ScriptLibrary.Script findScript(String id) {
        for (ScriptLibrary.Script script : library.list()) {
            if (script.id.equals(id)) {
                return script;
            }
        }
        return null;
    }

    /** Asks for the group's name, starting from the text's title, then creates the group. */
    private void share(ScriptLibrary.Script script) {
        whenGroupAllowed(null, () -> {
            String suggested = script.title.isEmpty() ? getString(R.string.imported_title) : script.title;
            askGroupName(R.string.ensemble_group_name_title, suggested, name -> create(script, name));
        });
    }

    /**
     * Runs next when the user may be in one more group: always with Premium, otherwise only while
     * they are in none (see {@link GroupLimit}). When their groups cannot be read, for example
     * offline, it goes ahead; creating or joining fails offline anyway.
     */
    private void whenGroupAllowed(String target, Runnable next) {
        if (Premium.isActive(getSharedPreferences("script_prep", MODE_PRIVATE))) {
            next.run();
            return;
        }
        busy = true;
        render();
        ensemble.list(new Ensemble.Callback<>() {
            @Override
            public void done(List<Ensemble.Entry> value) {
                busy = false;
                List<String> ids = new ArrayList<>();
                for (Ensemble.Entry entry : value) {
                    ids.add(entry.id);
                }
                render();
                if (GroupLimit.mayAdd(false, ids, target)) {
                    next.run();
                } else {
                    showGroupPaywall();
                }
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                render();
                next.run();
            }
        });
    }

    private void showGroupPaywall() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.ensemble_more_groups_title)
            .setMessage(R.string.ensemble_more_groups_message)
            .setPositiveButton(R.string.paywall_open, (dialog, which) -> openPremium())
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Hands over to the main screen's Premium page. */
    private void openPremium() {
        Intent result = new Intent().putExtra(RESULT_OPEN_PREMIUM, true);
        deliver(result);
    }

    private void create(ScriptLibrary.Script script, String title) {
        busy = true;
        render();
        ensemble.create(title, script.text, script.category, script.language, new Ensemble.Callback<>() {
            @Override
            public void done(String productionId) {
                busy = false;
                // The shared text becomes the group's copy, so the library lists it once.
                library.rekey(script.id, Ensemble.LOCAL_PREFIX + productionId, title);
                open(productionId);
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                report(failure);
                render();
            }
        });
    }

    // ------------------------------------------------------------ A production

    private boolean isOwner() {
        FirebaseUser user = ensemble.user();
        return production != null && user != null && user.getUid().equals(production.ownerUid);
    }

    private Ensemble.Member me() {
        FirebaseUser user = ensemble.user();
        if (members == null || user == null) {
            return null;
        }
        for (Ensemble.Member member : members) {
            if (member.uid.equals(user.getUid())) {
                return member;
            }
        }
        return null;
    }

    private void renderDetail() {
        if (production == null || members == null || busy) {
            topBar(null, this::showList);
            spinner();
            return;
        }
        if (entries != null && entries.size() == 1) {
            tabTitle(R.string.team_options, this::showGroupActions);
        } else {
            topBar(null, this::showList).addView(ui.iconButton(R.drawable.ic_more, getString(R.string.team_options),
                TEXT_SECONDARY, 0, 48, view -> showGroupActions()));
        }
        Scene parsed = production.category.parse(production.text, getString(R.string.solo_role));
        Ensemble.Member me = me();
        List<String> mine = me == null ? new ArrayList<>() : me.roles;

        LinearLayout group = ui.card(VIOLET_CONTAINER, null);
        group.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20));
        TextView title = ui.serif(production.title, 28, TEXT);
        title.setTypeface(Ui.SERIF_MEDIUM);
        title.setLineSpacing(0, 1.05f);
        group.addView(title);
        String detail = getResources().getQuantityString(R.plurals.team_members, members.size(), members.size());
        if (!mine.isEmpty()) {
            detail += " · " + getString(R.string.team_your_roles, properNames(mine));
        }
        group.addView(ui.text(detail, Type.BODY, VIOLET_TEXT), ui.spaced(3));
        LinearLayout invite = new LinearLayout(this);
        invite.setGravity(Gravity.CENTER_VERTICAL);
        invite.setPadding(ui.dp(18), ui.dp(9), ui.dp(9), ui.dp(9));
        invite.setBackground(ui.shape(BACKGROUND, 22));
        LinearLayout codeLabels = new LinearLayout(this);
        codeLabels.setOrientation(LinearLayout.VERTICAL);
        codeLabels.addView(ui.text(getString(R.string.ensemble_invite_code), Type.CAPTION, TEXT_SECONDARY));
        TextView code = ui.text(production.inviteCode, Type.HEADLINE, TEXT);
        code.setTextSize(22);
        code.setLetterSpacing(0.12f);
        code.setSingleLine(true);
        codeLabels.addView(code);
        codeLabels.setContentDescription(getString(R.string.ensemble_invite_code) + ": " + production.inviteCode
            + ". " + getString(R.string.ensemble_copy_code));
        codeLabels.setOnClickListener(view -> copyCode());
        invite.addView(codeLabels, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout send = new LinearLayout(this);
        send.setGravity(Gravity.CENTER);
        send.setMinimumHeight(ui.dp(48));
        send.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        send.setBackground(ui.ripple(ui.shape(VIOLET, 999), 0x33000000));
        send.addView(ui.icon(R.drawable.ic_share, Ui.ON_VIOLET, 20));
        TextView sendLabel = ui.text(getString(R.string.team_send), Type.SUBTITLE, Ui.ON_VIOLET);
        sendLabel.setPadding(ui.dp(8), 0, 0, 0);
        send.addView(sendLabel);
        send.setContentDescription(getString(R.string.ensemble_send_code));
        send.setClickable(true);
        send.setFocusable(true);
        send.setOnClickListener(view -> sendCode());
        invite.addView(send);
        group.addView(invite, ui.spaced(18));
        LinearLayout rehearse = ui.button(getString(R.string.team_rehearse), R.drawable.ic_play, Kind.PRIMARY,
            view -> rehearse(mine.isEmpty() ? null : mine.get(0)));
        rehearse.setMinimumHeight(ui.dp(56));
        group.addView(rehearse, ui.spaced(14));
        content.addView(group, ui.spaced(8));

        List<View> rows = new ArrayList<>();
        if (!mine.isEmpty()) {
            int total = RecordLinesActivity.ownLines(parsed, mine).size();
            int done = 0;
            for (Scene.Line[] pair : RecordLinesActivity.ownLines(parsed, mine)) {
                if (recordings.mine(production.id, EnsembleRecordings.lineKey(pair[0].role, pair[0].text)) != null) {
                    done++;
                }
            }
            rows.add(ui.listRow(R.drawable.ic_mic, getString(R.string.record_title),
                getString(R.string.record_progress, done, total), view -> startActivity(
                    RecordLinesActivity.intent(this, production, mine, ensemble.name(), sceneChoice))));
        }
        rows.add(ui.listRow(R.drawable.ic_person, getString(R.string.ensemble_my_roles),
            mine.isEmpty() ? getString(R.string.ensemble_choose_roles) : properNames(mine),
            view -> chooseRoles(parsed.roles, mine)));
        if (hasNamedSections(parsed)) {
            if (sceneChoice >= parsed.sections.size()) {
                sceneChoice = -1;
            }
            rows.add(ui.valueRow(R.drawable.ic_list, getString(R.string.scene_title),
                sceneLabel(parsed, sceneChoice), view -> chooseScene(parsed)));
        }
        content.addView(ui.box(rows), ui.spaced(16));
        content.addView(ui.text(getString(R.string.ensemble_recordings_hint), Type.CAPTION, TEXT_TERTIARY),
            ui.spaced(10));

        sectionLabel(getString(R.string.team_who));
        Map<String, List<String>> cast = new LinkedHashMap<>();
        for (String role : parsed.roles) {
            cast.put(role, new ArrayList<>());
        }
        List<String> waiting = new ArrayList<>();
        for (Ensemble.Member member : members) {
            for (String role : member.roles) {
                List<String> actors = cast.get(role);
                if (actors != null) {
                    actors.add(memberName(member));
                }
            }
            if (member.roles.isEmpty()) {
                waiting.add(memberName(member));
            }
        }
        List<View> roles = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : cast.entrySet()) {
            boolean open = entry.getValue().isEmpty();
            roles.add(castRow(RoleNames.proper(entry.getKey(), production.language.locale),
                open ? getString(R.string.ensemble_role_open) : TextUtils.join(", ", entry.getValue()), open));
        }
        for (String name : waiting) {
            roles.add(castRow(name, getString(R.string.ensemble_no_roles), false));
        }
        content.addView(ui.box(roles), ui.spaced(12));
        if (entries != null && entries.size() == 1) {
            addJoinRows();
        }
    }

    private LinearLayout castRow(String name, String value, boolean open) {
        TextView actor = ui.text(value, open ? Type.SUBTITLE : Type.BODY_LARGE, open ? ACCENT : TEXT_SECONDARY);
        actor.setGravity(Gravity.END);
        actor.setMaxWidth(ui.dp(180));
        LinearLayout row = ui.listRow(0, name, null, actor, null);
        row.setMinimumHeight(ui.dp(56));
        return row;
    }

    private String properNames(List<String> roles) {
        List<String> names = new ArrayList<>();
        for (String role : roles) {
            names.add(RoleNames.proper(role, production.language.locale));
        }
        return TextUtils.join(", ", names);
    }

    private String memberName(Ensemble.Member member) {
        String name = member.name.isEmpty() ? getString(R.string.ensemble_unnamed) : member.name;
        Ensemble.Member me = me();
        return me != null && me.uid.equals(member.uid) ? getString(R.string.ensemble_you, name) : name;
    }

    private static boolean hasNamedSections(Scene parsed) {
        for (Scene.Section part : parsed.sections) {
            if (!part.title.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private String sceneLabel(Scene parsed, int index) {
        if (index < 0) {
            return getString(R.string.record_whole_text);
        }
        String sceneTitle = parsed.sections.get(index).title;
        return sceneTitle.isEmpty() ? getString(R.string.scene_title) + " " + (index + 1) : sceneTitle;
    }

    /** Picks the scene that recording and Rehearse start in. */
    private void chooseScene(Scene parsed) {
        String[] items = new String[parsed.sections.size() + 1];
        for (int i = -1; i < parsed.sections.size(); i++) {
            items[i + 1] = sceneLabel(parsed, i);
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.scene_title)
            .setSingleChoiceItems(items, sceneChoice + 1, (dialog, which) -> {
                dialog.dismiss();
                sceneChoice = which - 1;
                render();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void chooseRoles(List<String> roles, List<String> mine) {
        String[] items = roles.toArray(new String[0]);
        boolean[] checked = new boolean[items.length];
        for (int i = 0; i < items.length; i++) {
            checked[i] = mine.contains(items[i]);
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.ensemble_choose_roles)
            .setMultiChoiceItems(items, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                List<String> chosen = new ArrayList<>();
                for (int i = 0; i < items.length; i++) {
                    if (checked[i]) {
                        chosen.add(items[i]);
                    }
                }
                saveRoles(chosen);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void saveRoles(List<String> roles) {
        busy = true;
        ensemble.setRoles(production.id, roles, new Ensemble.Callback<>() {
            @Override
            public void done(Void value) {
                loadMembers();
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                report(failure);
            }
        });
    }

    private void sendCode() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, getString(R.string.ensemble_share_message,
            production.title, production.inviteCode) + "\n" + INVITE_PAGE + production.inviteCode);
        startActivity(Intent.createChooser(send, getString(R.string.ensemble_send_code)));
    }

    private void copyCode() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.ensemble_invite_code),
            production.inviteCode));
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(this, R.string.ensemble_code_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void showGroupActions() {
        boolean owner = isOwner();
        Sheet sheet = new Sheet(this, ui, getString(R.string.team_options), null);
        List<View> rows = new ArrayList<>();
        if (owner) {
            rows.add(ui.listRow(R.drawable.ic_edit, getString(R.string.team_rename), production.title, null, view -> {
                sheet.dismiss();
                askGroupName(R.string.ensemble_rename_group, production.title, this::renameGroup);
            }));
        }
        rows.add(ui.listRow(R.drawable.ic_share, getString(R.string.team_send_code), production.inviteCode, null,
            view -> {
                sheet.dismiss();
                sendCode();
            }));
        rows.add(ui.listRow(R.drawable.ic_person, getString(R.string.ensemble_account), ensemble.name(), null,
            view -> {
                sheet.dismiss();
                showAccount();
            }));
        for (View row : rows) {
            sheet.body.addView(ui.divider(0));
            row.setPadding(0, ui.dp(10), 0, ui.dp(10));
            sheet.body.addView(row, Ui.matchWidth());
        }
        sheet.addDanger(R.drawable.ic_delete, getString(owner ? R.string.ensemble_delete : R.string.ensemble_leave),
            getString(owner ? R.string.team_delete_detail : R.string.team_leave_detail), view -> {
                sheet.dismiss();
                confirmLeaveOrDelete(owner);
            });
        sheet.addCancel(getString(R.string.sheet_cancel));
        sheet.show();
    }

    private void confirmLeaveOrDelete(boolean owner) {
        new AlertDialog.Builder(this)
            .setMessage(getString(owner ? R.string.ensemble_delete_confirm : R.string.ensemble_leave_confirm,
                production.title))
            .setPositiveButton(owner ? R.string.ensemble_delete : R.string.ensemble_leave,
                (dialog, which) -> leaveOrDelete(owner))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void askGroupName(int title, String suggested, java.util.function.Consumer<String> chosen) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setText(suggested);
        field.setSelectAllOnFocus(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(MAX_GROUP_NAME)});
        field.setTextColor(TEXT);
        FrameLayout frame = new FrameLayout(this);
        frame.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        frame.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(title)
            .setView(frame)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = field.getText().toString().trim().replaceAll("\\s+", " ");
            if (name.isEmpty()) {
                field.setError(getString(R.string.ensemble_group_name_needed));
                return;
            }
            dialog.dismiss();
            chosen.accept(name);
        }));
        dialog.show();
        field.requestFocus();
    }

    private void renameGroup(String name) {
        Ensemble.Production target = production;
        busy = true;
        render();
        ensemble.rename(target.id, name, new Ensemble.Callback<>() {
            @Override
            public void done(Void value) {
                busy = false;
                open(target.id);
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                report(failure);
                render();
            }
        });
    }

    private void leaveOrDelete(boolean owner) {
        Ensemble.Production target = production;
        busy = true;
        Ensemble.Callback<Void> callback = new Ensemble.Callback<>() {
            @Override
            public void done(Void value) {
                busy = false;
                // The text stays in the library as an ordinary text.
                library.rekey(Ensemble.LOCAL_PREFIX + target.id, java.util.UUID.randomUUID().toString(),
                    target.title);
                recordings.forget(target.id);
                showList();
            }

            @Override
            public void failed(Ensemble.Failure failure) {
                busy = false;
                report(failure);
            }
        };
        if (owner) {
            ensemble.delete(target, callback);
        } else {
            ensemble.leave(target.id, callback);
        }
    }

    private void saveLocalCopy(Ensemble.Production value) {
        FirebaseUser user = ensemble.user();
        if (user != null && user.getUid().equals(value.ownerUid)) {
            // Groups shared before the library kept one copy left the original behind; fold it in.
            for (ScriptLibrary.Script script : library.list()) {
                if (!script.id.startsWith(Ensemble.LOCAL_PREFIX) && script.text.equals(value.text)
                    && findScript(Ensemble.LOCAL_PREFIX + value.id) != null) {
                    library.delete(script.id);
                } else if (!script.id.startsWith(Ensemble.LOCAL_PREFIX) && script.text.equals(value.text)) {
                    library.rekey(script.id, Ensemble.LOCAL_PREFIX + value.id, value.title);
                }
            }
        }
        library.put(Ensemble.LOCAL_PREFIX + value.id, value.title, value.text, value.category, value.language);
    }

    private void rehearse(String role) {
        busy = true;
        render();
        // Offline the sync fails quickly and the rehearsal uses the recordings already here.
        syncRecordings(() -> {
            busy = false;
            startRehearsal(role);
        });
    }

    private void startRehearsal(String role) {
        saveLocalCopy(production);
        Intent result = new Intent();
        result.putExtra(RESULT_SCRIPT_ID, Ensemble.LOCAL_PREFIX + production.id);
        if (role != null) {
            result.putExtra(RESULT_ROLE, role);
        }
        if (sceneChoice >= 0) {
            result.putExtra(RESULT_SECTION, sceneChoice);
        }
        deliver(result);
    }

    // ------------------------------------------------------------ Errors

    private void report(Ensemble.Failure failure) {
        if (!isDestroyed()) {
            EnsembleAccount.report(this, failure);
        }
    }
}
