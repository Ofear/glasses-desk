package org.smallview.ray;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

final class PhoneBatteryBadge {
    static final String ENABLED = "showPhoneBattery";
    private static final String OPACITY = "phoneBatteryOpacity";
    private static final String HORIZONTAL = "phoneBatteryHorizontal";
    private static final String VERTICAL = "phoneBatteryVertical";
    private static final int WIDTH = 48;
    private static final int HEIGHT = 26;
    private final DarkPhoneService service;
    private final WindowManager windows;
    private MovieWindow owner;
    private TextView badge;
    private int level = -1;
    private boolean charging;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) { update(intent); }
    };

    PhoneBatteryBadge(DarkPhoneService service) {
        this.service = service;
        windows = service.getSystemService(WindowManager.class);
    }

    void bind(MovieWindow stage) {
        if (stage != null && !Session.prefs(stage).getBoolean(ENABLED,false)) stage = null;
        if (stage == owner) {
            reposition();
            if (badge != null && level >= 0) draw(badge,level,opacity(owner),charging);
            return;
        }
        if (owner != null) {
            CurveService.batteryChanged(owner,null);
            service.unregisterReceiver(changes);
            if (badge.isAttachedToWindow()) {
                try { windows.removeViewImmediate(badge); }
                catch (IllegalArgumentException removed) {}
            }
            owner = null;
            badge = null;
            level = -1;
            charging = false;
        }
        if (stage == null) return;
        owner = stage;
        badge = preview(service);
        WindowManager.LayoutParams box = new WindowManager.LayoutParams(
                dp(service,WIDTH),dp(service,HEIGHT),WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        box.gravity = Gravity.TOP | Gravity.LEFT;
        box.setFitInsetsTypes(0);
        box.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        box.setTitle(CurveScene.BATTERY_TITLE);
        place(box);
        TextView label = badge;
        MovieWindow current = owner;
        label.getViewTreeObserver().addOnPreDrawListener(() -> {
            if (badge != label || owner != current) return true;
            int[] position = new int[2];
            label.getLocationOnScreen(position);
            CurveService.batteryChanged(current,new CurveScene.Pane(
                    position[0],position[1],position[0]+label.getWidth(),position[1]+label.getHeight(),0));
            return true;
        });
        try {
            windows.addView(label,box);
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

    void reposition() {
        if (badge == null || !badge.isAttachedToWindow()) return;
        WindowManager.LayoutParams box = (WindowManager.LayoutParams)badge.getLayoutParams();
        int left = box.x, top = box.y;
        place(box);
        if (box.x != left || box.y != top) windows.updateViewLayout(badge,box);
    }

    private void place(WindowManager.LayoutParams box) {
        Point size = new Point();
        windows.getDefaultDisplay().getRealSize(size);
        WindowMetrics metrics = windows.getMaximumWindowMetrics();
        Insets insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.displayCutout() | WindowInsets.Type.navigationBars());
        SharedPreferences prefs = Session.prefs(service);
        box.x = BatteryBadgeStyle.offset(size.x,box.width,Math.max(dp(service,12),insets.left),
                Math.max(dp(service,12),insets.right),prefs.getInt(HORIZONTAL,BatteryBadgeStyle.DEFAULT_HORIZONTAL));
        box.y = BatteryBadgeStyle.offset(size.y,box.height,Math.max(dp(service,10),insets.top),
                Math.max(dp(service,10),insets.bottom),prefs.getInt(VERTICAL,BatteryBadgeStyle.DEFAULT_VERTICAL));
    }

    private void update(Intent status) {
        if (owner == null || status == null) return;
        int reading = status.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
        int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE,0);
        if (reading < 0 || scale <= 0) return;
        level = Math.min(100,Math.round(100f * reading / scale));
        charging = isCharging(status);
        draw(badge,level,opacity(owner),charging);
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
        TextView hint = new TextView(activity);
        hint.setText("Tap or drag to move the battery.");
        options.addView(hint);
        FrameLayout screen = new FrameLayout(activity);
        screen.setBackgroundResource(R.drawable.home_card);
        screen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout.LayoutParams screenSize = new LinearLayout.LayoutParams(-1,dp(activity,120));
        screenSize.topMargin = dp(activity,8);
        options.addView(screen,screenSize);
        TextView sample = preview(activity);
        screen.addView(sample,new FrameLayout.LayoutParams(dp(activity,WIDTH),dp(activity,HEIGHT),
                Gravity.TOP | Gravity.LEFT));
        SeekBar horizontal = positionSlider(activity,options,"Left to right",
                prefs.getInt(HORIZONTAL,BatteryBadgeStyle.DEFAULT_HORIZONTAL));
        SeekBar vertical = positionSlider(activity,options,"Top to bottom",
                prefs.getInt(VERTICAL,BatteryBadgeStyle.DEFAULT_VERTICAL));
        Button reset = new Button(activity);
        reset.setText("Reset position");
        options.addView(reset,new LinearLayout.LayoutParams(-2,-2));
        reset.setOnClickListener(v -> {
            horizontal.setProgress(BatteryBadgeStyle.DEFAULT_HORIZONTAL);
            vertical.setProgress(BatteryBadgeStyle.DEFAULT_VERTICAL);
        });
        int inset = dp(activity,8);
        screen.setOnTouchListener((view,event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) view.getParent().requestDisallowInterceptTouchEvent(true);
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                horizontal.setProgress(BatteryBadgeStyle.positionAt(event.getX(),screen.getWidth(),sample.getWidth(),inset));
                vertical.setProgress(BatteryBadgeStyle.positionAt(event.getY(),screen.getHeight(),sample.getHeight(),inset));
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
                view.getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        });
        BatteryManager battery = activity.getSystemService(BatteryManager.class);
        int level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        boolean charging = isCharging(activity.registerReceiver(null,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
        int example = level >= 0 && level <= 100 ? level : 75;
        Runnable refresh = () -> {
            int percent = slider.getProgress();
            clarity.setText("Opacity " + percent + "%");
            draw(sample,example,percent,charging);
            sample.setTranslationX(BatteryBadgeStyle.offset(screen.getWidth(),sample.getWidth(),
                    inset,inset,horizontal.getProgress()));
            sample.setTranslationY(BatteryBadgeStyle.offset(screen.getHeight(),sample.getHeight(),
                    inset,inset,vertical.getProgress()));
        };
        refresh.run();
        screen.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> refresh.run());
        SeekBar.OnSeekBarChangeListener changes = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar,int value,boolean fromUser) { refresh.run(); }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        };
        slider.setOnSeekBarChangeListener(changes);
        horizontal.setOnSeekBarChangeListener(changes);
        vertical.setOnSeekBarChangeListener(changes);
        ScrollView page = new ScrollView(activity);
        page.addView(options);
        new AlertDialog.Builder(activity).setTitle("Phone battery").setView(page)
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Done",(dialog,which) -> {
                    prefs.edit().putBoolean(ENABLED,show.isChecked()).putInt(OPACITY,slider.getProgress())
                            .putInt(HORIZONTAL,horizontal.getProgress()).putInt(VERTICAL,vertical.getProgress()).apply();
                    DarkPhoneService.batterySettingsChanged();
                })
                .show();
    }

    private static SeekBar positionSlider(Context context,LinearLayout options,String name,int value) {
        TextView label = new TextView(context);
        label.setText(name);
        options.addView(label);
        SeekBar bar = new SeekBar(context);
        bar.setContentDescription(name);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setMax(100);
        bar.setProgress(BatteryBadgeStyle.position(value));
        options.addView(bar,new LinearLayout.LayoutParams(-1,dp(context,42)));
        return bar;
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

    private static void draw(TextView view,int level,int percent,boolean charging) {
        view.setText(level + "%");
        view.setContentDescription("Phone battery " + level + "%" + (charging ? ", charging" : ""));
        ColorStateList color = ColorStateList.valueOf(BatteryBadgeStyle.color(level));
        view.setTextColor(color);
        view.setCompoundDrawablePadding(dp(view.getContext(),2));
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(charging ? R.drawable.battery_charge : 0,0,0,0);
        view.setCompoundDrawableTintList(color);
        view.setAlpha(percent / 100f);
    }

    private static boolean isCharging(Intent status) {
        return status != null && status.getIntExtra(BatteryManager.EXTRA_STATUS,
                BatteryManager.BATTERY_STATUS_UNKNOWN) == BatteryManager.BATTERY_STATUS_CHARGING;
    }

    private static int opacity(Context context) {
        return BatteryBadgeStyle.opacity(Session.prefs(context).getInt(OPACITY,BatteryBadgeStyle.DEFAULT_OPACITY));
    }

    private static int dp(Context context,int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
