package org.smallview.ray;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Build;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

final class PhoneBatteryBadge {
    static final String ENABLED = "showPhoneBattery";
    private static final String OPACITY = "phoneBatteryOpacity";
    private final DarkPhoneService service;
    private MovieWindow owner;
    private TextView badge;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) { update(intent); }
    };

    PhoneBatteryBadge(DarkPhoneService service) { this.service = service; }

    void bind(MovieWindow stage) {
        if (stage != null && !Session.prefs(stage).getBoolean(ENABLED,false)) stage = null;
        if (stage == owner) return;
        if (owner != null) {
            CurveService.batteryChanged(owner,null);
            service.unregisterReceiver(changes);
            if (badge.isAttachedToWindow()) {
                try { service.getSystemService(WindowManager.class).removeViewImmediate(badge); }
                catch (IllegalArgumentException removed) {}
            }
            owner = null;
            badge = null;
        }
        if (stage == null) return;
        owner = stage;
        badge = preview(service);
        WindowManager.LayoutParams box = new WindowManager.LayoutParams(
                dp(service,48),dp(service,26),WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        box.gravity = Gravity.TOP | Gravity.RIGHT;
        box.x = dp(service,12);
        box.y = dp(service,10);
        box.setFitInsetsTypes(0);
        box.setTitle(CurveScene.BATTERY_TITLE);
        TextView label = badge;
        MovieWindow current = owner;
        label.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (badge != label || owner != current) return;
            int[] position = new int[2];
            label.getLocationOnScreen(position);
            CurveService.batteryChanged(current,new CurveScene.Pane(
                    position[0],position[1],position[0]+label.getWidth(),position[1]+label.getHeight(),0));
        });
        try {
            service.getSystemService(WindowManager.class).addView(label,box);
        } catch (WindowManager.BadTokenException unavailable) {
            owner = null;
            badge = null;
            return;
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent initial = Build.VERSION.SDK_INT >= 33
                ? service.registerReceiver(changes,filter,Context.RECEIVER_NOT_EXPORTED)
                : service.registerReceiver(changes,filter);
        update(initial);
    }

    private void update(Intent status) {
        if (owner == null || status == null) return;
        int level = status.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
        int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE,0);
        if (level < 0 || scale <= 0) return;
        draw(badge,Math.min(100,Math.round(100f * level / scale)),opacity(owner));
    }

    static void settings(Activity activity) {
        SharedPreferences prefs = Session.prefs(activity);
        LinearLayout options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(dp(activity,24),dp(activity,12),dp(activity,24),dp(activity,10));
        Switch show = new Switch(activity);
        show.setText("Show phone battery");
        show.setChecked(prefs.getBoolean(ENABLED,false));
        options.addView(show,new LinearLayout.LayoutParams(-1,dp(activity,48)));
        TextView clarity = new TextView(activity);
        options.addView(clarity);
        SeekBar slider = new SeekBar(activity);
        slider.setContentDescription("Battery opacity");
        slider.setMin(BatteryBadgeStyle.MIN_OPACITY);
        slider.setMax(100);
        slider.setProgress(opacity(activity));
        options.addView(slider,new LinearLayout.LayoutParams(-1,dp(activity,48)));
        TextView sample = preview(activity);
        options.addView(sample,new LinearLayout.LayoutParams(dp(activity,48),dp(activity,26)));
        int level = activity.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        int example = level >= 0 && level <= 100 ? level : 75;
        Runnable refresh = () -> {
            int percent = slider.getProgress();
            clarity.setText("Opacity " + percent + "%");
            draw(sample,example,percent);
        };
        refresh.run();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar,int value,boolean fromUser) { refresh.run(); }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        new AlertDialog.Builder(activity).setTitle("Phone battery").setView(options)
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Done",(dialog,which) -> prefs.edit()
                        .putBoolean(ENABLED,show.isChecked()).putInt(OPACITY,slider.getProgress()).apply())
                .show();
    }

    private static TextView preview(Context context) {
        TextView view = new TextView(context);
        view.setTextSize(12);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(context,10));
        bg.setColor(0xed181820);
        view.setBackground(bg);
        return view;
    }

    private static void draw(TextView view,int level,int percent) {
        view.setText(level + "%");
        view.setContentDescription("Phone battery " + level + "%");
        view.setTextColor(ColorStateList.valueOf(BatteryBadgeStyle.color(level)));
        view.setAlpha(percent / 100f);
    }

    private static int opacity(Context context) {
        return BatteryBadgeStyle.opacity(Session.prefs(context).getInt(OPACITY,BatteryBadgeStyle.DEFAULT_OPACITY));
    }

    private static int dp(Context context,int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
