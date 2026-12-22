package com.scriptprep.app;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The bar at the bottom of the app's main screens. */
final class Tabs {
    enum Tab {
        PRACTISE(R.string.tab_practise, R.drawable.ic_headphones),
        READY(R.string.tab_ready, R.drawable.ic_book),
        TEAM(R.string.tab_team, R.drawable.ic_people),
        PROFILE(R.string.tab_profile, R.drawable.ic_person);

        final int label;
        final int icon;

        Tab(int label, int icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    interface Listener {
        void open(Tab tab);
    }

    private Tabs() {}

    /** Fills the footer of a main screen. The team's tab shows in builds that carry a Firebase project. */
    static void fill(LinearLayout footer, Context context, Ui ui, Tab selected, Listener listener) {
        footer.setBackgroundColor(Ui.SURFACE);
        footer.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(12));
        LinearLayout row = new LinearLayout(context);
        for (Tab tab : Tab.values()) {
            if (tab == Tab.TEAM && !Ensemble.available(context)) {
                continue;
            }
            row.addView(item(context, ui, tab, tab == selected, listener), new LinearLayout.LayoutParams(0, -2, 1));
        }
        footer.addView(row, Ui.matchWidth());
    }

    private static View item(Context context, Ui ui, Tab tab, boolean on, Listener listener) {
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setMinimumHeight(ui.dp(52));
        FrameLayout pill = new FrameLayout(context);
        if (on) {
            pill.setBackground(ui.shape(Ui.ACCENT, 15));
        }
        pill.addView(ui.icon(tab.icon, on ? Ui.ON_ACCENT : Ui.TEXT_SECONDARY, 22),
            new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
        item.addView(pill, new LinearLayout.LayoutParams(ui.dp(60), ui.dp(30)));
        TextView label = ui.text(context.getString(tab.label), Ui.Type.CAPTION, on ? Ui.TEXT : Ui.TEXT_SECONDARY);
        label.setTextSize(12);
        label.setTypeface(on ? Ui.BOLD : Ui.MEDIUM);
        label.setSingleLine(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.topMargin = ui.dp(4);
        item.addView(label, params);
        item.setBackground(ui.rippleMask(0x1FFFFFFF, 20));
        item.setClickable(true);
        item.setFocusable(true);
        item.setSelected(on);
        item.setContentDescription(context.getString(tab.label));
        item.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.TabWidget");
            }
        });
        item.setOnClickListener(view -> {
            if (!on) {
                listener.open(tab);
            }
        });
        return item;
    }
}
