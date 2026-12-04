package org.smallview.ray;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

final class SizeMenu {
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Runnable changed;
    private final SeekBar width;
    private final TextView label;
    private final Button pin;
    private final LinearLayout pins;

    static void show(Activity activity, Runnable changed) {
        show(activity, changed, null);
    }

    static void show(Activity activity, Runnable changed, View frame) {
        new SizeMenu(activity, changed, frame);
    }

    static double scale(SharedPreferences prefs) {
        return Picture.scale(prefs.getInt("depth", Picture.DEFAULT_DEPTH),
                prefs.getInt("fov", Picture.DEFAULT_FOV));
    }

    private SizeMenu(Activity activity, Runnable changed, View frame) {
        this.activity = activity;
        this.changed = changed;
        prefs = Session.prefs(activity);
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(22), dp(14), dp(22), dp(18));
        body.setBackgroundResource(R.drawable.home_card);

        LinearLayout heading = new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Screen size", 21, Color.WHITE);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button done = button(heading, "Done", dialog::dismiss);
        done.setBackgroundResource(R.drawable.home_primary);
        done.setTextColor(0xff231b36);
        body.addView(heading);
        TextView caption = text("Picture width", 14, activity.getColor(R.color.home_muted));
        caption.setPadding(0, dp(12), 0, 0);
        body.addView(caption);
        label = text("", 38, Color.WHITE);
        body.addView(label);
        width = new SeekBar(activity, null, 0, R.style.HomeSlider);
        width.setContentDescription("Picture width");
        width.setMin(25);
        width.setMax(96);
        body.addView(width, new LinearLayout.LayoutParams(-1, dp(40)));
        LinearLayout actions = new LinearLayout(activity);
        pin = button(actions, "", this::togglePin);
        body.addView(actions);
        HorizontalScrollView strip = new HorizontalScrollView(activity);
        strip.setHorizontalScrollBarEnabled(false);
        pins = new LinearLayout(activity);
        strip.addView(pins);
        body.addView(strip);
        TextView textSize = text("App text and buttons", 15, Color.WHITE);
        textSize.setPadding(0, dp(12), 0, dp(4));
        body.addView(textSize);
        android.widget.RadioGroup choices = new android.widget.RadioGroup(activity);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        int current = prefs.getInt("contentPercent", 65);
        for (int percent : new int[]{65, 80, 100}) {
            android.widget.RadioButton option = new android.widget.RadioButton(activity);
            option.setId(View.generateViewId());
            option.setText(percent + "%");
            option.setContentDescription("App text and buttons " + percent + "%");
            option.setTextColor(activity.getColor(R.color.home_text));
            option.setButtonTintList(ColorStateList.valueOf(activity.getColor(R.color.home_accent)));
            choices.addView(option, new LinearLayout.LayoutParams(0, -2, 1));
            option.setChecked(percent == current);
            option.setOnClickListener(v -> {
                prefs.edit().putInt("contentPercent", percent).apply();
                changed.run();
            });
        }
        body.addView(choices);
        width.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) {
                    int[] values = Picture.forPercent(value, prefs.getInt("fov", Picture.DEFAULT_FOV));
                    apply(values[0], values[1]);
                }
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        refresh();
        ScrollView page = new ScrollView(activity);
        page.addView(body);
        dialog.setContentView(page);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(.35f);
        }
        dialog.show();
        if (window == null) return;
        if (frame == null) {
            int screen = activity.getWindowManager().getCurrentWindowMetrics().getBounds().width();
            window.setLayout(Math.min(dp(380), screen - dp(24)), WindowManager.LayoutParams.WRAP_CONTENT);
            return;
        }
        if (window.getInsetsController() != null) {
            window.getInsetsController().hide(android.view.WindowInsets.Type.systemBars());
        }
        Runnable fit = () -> {
            int w = Math.min(dp(380), frame.getWidth());
            int h = frame.getHeight();
            if (w <= 0 || h <= 0) return;
            boolean compact = w < dp(265);
            choices.setOrientation(compact ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            for (int i = 0; i < choices.getChildCount(); i++) {
                choices.getChildAt(i).setLayoutParams(new android.widget.RadioGroup.LayoutParams(
                        compact ? -1 : 0, -2, compact ? 0 : 1));
            }
            page.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST));
            window.setLayout(w, Math.min(h, page.getMeasuredHeight()));
        };
        View.OnLayoutChangeListener listener = (v,l,t,r,b,ol,ot,or,ob) -> {
            if (r-l != or-ol || b-t != ob-ot) fit.run();
        };
        frame.addOnLayoutChangeListener(listener);
        dialog.setOnDismissListener(d -> frame.removeOnLayoutChangeListener(listener));
        fit.run();
    }

    private TextView text(String value, int size, int color) {
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private int percent() { return (int) Math.round(100 * scale(prefs)); }

    private void apply(int depth, int field) {
        prefs.edit().putInt("depth", depth).putInt("fov", field).apply();
        changed.run();
        refresh();
    }

    private void togglePin() {
        String key = "pinnedSize." + percent();
        if (prefs.contains(key)) {
            prefs.edit().remove(key).apply();
        } else {
            int encoded = prefs.getInt("depth", Picture.DEFAULT_DEPTH) * 100
                    + prefs.getInt("fov", Picture.DEFAULT_FOV);
            prefs.edit().putInt(key, encoded).apply();
        }
        refresh();
    }

    private void refresh() {
        int current = percent();
        label.setText(current + "%");
        width.setProgress(current);
        width.setStateDescription(current + "%");
        pin.setText(prefs.contains("pinnedSize." + current) ? "Unpin this size" : "Pin this size");
        pins.removeAllViews();
        for (int i = 25; i <= 96; i++) {
            int size = prefs.getInt("pinnedSize." + i, 0);
            if (size == 0) continue;
            Button chip = button(pins, i + "%", () -> apply(size / 100, size % 100));
            chip.setContentDescription("Use pinned size " + i + "%");
        }
        pins.setPadding(0, pins.getChildCount() > 0 ? dp(8) : 0, 0, 0);
        pins.setVisibility(pins.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private Button button(LinearLayout row, String title, Runnable click) {
        Button button = new Button(activity);
        button.setAllCaps(false);
        button.setText(title);
        button.setOnClickListener(v -> click.run());
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setMinHeight(dp(40));
        button.setMinimumHeight(dp(40));
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setBackgroundResource(R.drawable.home_pill);
        button.setTextColor(activity.getColor(R.color.home_accent));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-2, dp(40));
        layout.setMarginEnd(dp(5));
        row.addView(button, layout);
        return button;
    }
}
