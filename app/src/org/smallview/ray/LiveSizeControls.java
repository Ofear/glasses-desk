package org.smallview.ray;

import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Two narrow control strips leave the real app picker visible in the middle. */
final class LiveSizeControls {
    private final MovieWindow owner;
    private final FrameLayout screen;
    private final SharedPreferences prefs;
    private final LinearLayout upper, lower;
    private final Runnable changed;

    LiveSizeControls(MovieWindow owner, FrameLayout screen, Runnable changed) {
        this.owner = owner;
        this.screen = screen;
        this.changed = changed;
        prefs = Session.prefs(owner);
        upper = strip(Gravity.TOP);
        lower = strip(Gravity.BOTTOM);
        slider(upper, "Picture width", 25, 96, (int)Math.round(100 * SizeMenu.scale(prefs)), true);
        Button pins = action(upper, "Pins");
        pins.setOnClickListener(v -> SizeMenu.show(owner, this::refresh));
        action(upper, "Done").setOnClickListener(v -> owner.endSizeEdit());
        slider(lower, "Text and buttons", 50, 100, prefs.getInt("contentPercent", 65), false);
        upper.setVisibility(View.GONE);
        lower.setVisibility(View.GONE);
    }

    void open() {
        refresh();
        upper.setVisibility(View.VISIBLE);
        lower.setVisibility(View.VISIBLE);
    }

    void close() {
        upper.setVisibility(View.GONE);
        lower.setVisibility(View.GONE);
    }

    private void refresh() {
        ((SeekBar)upper.getChildAt(1)).setProgress((int)Math.round(100 * SizeMenu.scale(prefs)));
        ((SeekBar)lower.getChildAt(1)).setProgress(prefs.getInt("contentPercent", 65));
        changed.run();
    }

    boolean visible() { return upper.getVisibility() == View.VISIBLE; }
    int stripHeight() { return dp(40); }

    void position(int previewHeight) {
        int width = Math.min(dp(520), screen.getWidth() - dp(12));
        int margin = Math.max(0, (screen.getHeight() - previewHeight) / 2 - stripHeight());
        for (LinearLayout row : new LinearLayout[]{upper, lower}) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams)row.getLayoutParams();
            if (lp.width == width && lp.topMargin == (row == upper ? margin : 0)
                    && lp.bottomMargin == (row == lower ? margin : 0)) continue;
            lp.width = width;
            lp.topMargin = row == upper ? margin : 0;
            lp.bottomMargin = row == lower ? margin : 0;
            row.setLayoutParams(lp);
        }
    }

    private LinearLayout strip(int gravity) {
        LinearLayout row = new LinearLayout(owner);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), 0, dp(5), 0);
        row.setBackgroundResource(R.drawable.home_card);
        row.setClickable(true);
        screen.addView(row, new FrameLayout.LayoutParams(-2, stripHeight(), gravity | Gravity.CENTER_HORIZONTAL));
        return row;
    }

    private void slider(LinearLayout row, String title, int min, int max, int value, boolean picture) {
        TextView label = new TextView(owner);
        label.setTextColor(owner.getColor(R.color.home_text));
        label.setTextSize(12);
        label.setText(title + "  " + value + "%");
        row.addView(label);
        SeekBar bar = new SeekBar(owner, null, 0, R.style.HomeSlider);
        bar.setContentDescription(title);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(value);
        row.addView(bar, new LinearLayout.LayoutParams(0, -1, 1));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
            public void onProgressChanged(SeekBar bar, int percent, boolean user) {
                if (user) {
                    if (picture) {
                        int[] pair = Picture.forPercent(percent, prefs.getInt("fov", Picture.DEFAULT_FOV));
                        prefs.edit().putInt("depth", pair[0]).putInt("fov", pair[1]).apply();
                    } else prefs.edit().putInt("contentPercent", percent).apply();
                    changed.run();
                }
                label.setText(title + "  " + percent + "%");
                bar.setStateDescription(percent + "%");
            }
        });
    }

    private Button action(LinearLayout row, String name) {
        Button button = new Button(owner);
        button.setText(name);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(10), 0, dp(10), 0);
        button.setBackgroundResource(R.drawable.home_pill);
        button.setTextColor(owner.getColor(R.color.home_accent));
        row.addView(button, new LinearLayout.LayoutParams(-2, dp(32)));
        return button;
    }

    private int dp(int value) {
        return Math.round(value * owner.getResources().getDisplayMetrics().density);
    }
}
