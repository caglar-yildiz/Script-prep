package com.scriptprep.app;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A panel that comes up from the bottom of the screen, for tools and choices. */
final class Sheet {
    final LinearLayout body;
    private final Dialog dialog;
    private final LinearLayout panel;
    private final Ui ui;

    /** {@code done} is the button beside the title; without one the panel closes from its own rows. */
    Sheet(Activity activity, Ui ui, String title, String done) {
        dialog = new Dialog(activity, R.style.Theme_ScriptPrep_Sheet);
        this.ui = ui;
        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Ui.SURFACE);
        float round = ui.dp(30);
        shape.setCornerRadii(new float[] {round, round, round, round, 0, 0, 0, 0});
        panel.setBackground(shape);
        panel.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20));

        LinearLayout heading = new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = ui.text(title, Ui.Type.TITLE, Ui.TEXT);
        name.setTextSize(22);
        name.setTypeface(Ui.BOLD);
        heading.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (done != null) {
            LinearLayout close = ui.button(done, 0, Ui.Kind.TONAL, view -> dialog.dismiss());
            close.setMinimumHeight(ui.dp(44));
            heading.addView(close);
        }
        panel.addView(heading, Ui.matchWidth());

        ScrollView scroll = new ScrollView(activity);
        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
        panel.addView(scroll, ui.spaced(14));
        dialog.setContentView(panel);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            if (android.os.Build.VERSION.SDK_INT < 35) {
                // Android 15 keeps the navigation bar clear; the panel's own padding covers it.
                window.setNavigationBarColor(Ui.SURFACE);
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.62f);
        }
        panel.setOnApplyWindowInsetsListener((view, insets) -> {
            @SuppressWarnings("deprecation")
            int bottom = android.os.Build.VERSION.SDK_INT >= 30
                ? insets.getInsets(WindowInsets.Type.navigationBars()).bottom : insets.getSystemWindowInsetBottom();
            panel.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20) + bottom);
            return insets;
        });
    }

    /** A choice made with {@link Ui#pickCard}, one step lighter than the panel it lies on. */
    void add(LinearLayout choice) {
        if (!choice.isSelected()) {
            choice.setBackground(ui.ripple(ui.shape(Ui.SURFACE_HIGH, 22), 0x22FFFFFF));
        }
        body.addView(choice, ui.spaced(body.getChildCount() == 0 ? 0 : 10));
    }

    /** What cannot be undone stands apart, in red. */
    void addDanger(int icon, String title, String detail, android.view.View.OnClickListener action) {
        LinearLayout row = ui.listRow(icon, title, detail, null, action);
        row.setBackground(ui.ripple(ui.shape(0xFF46262A, 22), 0x22FFFFFF));
        ((android.widget.ImageView) row.getChildAt(0)).setImageTintList(
            android.content.res.ColorStateList.valueOf(0xFFFFB3AC));
        LinearLayout labels = (LinearLayout) row.getChildAt(1);
        for (int i = 0; i < labels.getChildCount(); i++) {
            ((TextView) labels.getChildAt(i)).setTextColor(0xFFFFB3AC);
        }
        body.addView(row, ui.spaced(14));
    }

    void addCancel(String label) {
        body.addView(ui.button(label, 0, Ui.Kind.TONAL, view -> dialog.dismiss()), ui.spaced(12));
    }

    /** A list that scrolls by itself in place of {@link #body}. */
    void fill(android.view.View list, int height) {
        panel.removeViewAt(1);
        LinearLayout.LayoutParams params = ui.spaced(12);
        params.height = height;
        panel.addView(list, params);
    }

    void show() {
        dialog.show();
    }

    void dismiss() {
        dialog.dismiss();
    }

    boolean showing() {
        return dialog.isShowing();
    }
}
