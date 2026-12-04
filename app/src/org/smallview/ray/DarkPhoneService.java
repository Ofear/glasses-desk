package org.smallview.ray;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityButtonController;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DarkPhoneService extends AccessibilityService implements DisplayManager.DisplayListener {
    private static MovieWindow stage;
    private static DarkPhoneService service;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AtomicBoolean shade;
    private Thread writer;
    private GlassesBlackout blackout;
    private java.util.UUID shadeId;
    private boolean attached;
    private final Runnable timeout = this::stopShade;
    private final Runnable checkPairing = new Runnable() {
        @Override public void run() {
            if (shade == null) return;
            if (Bridge.connected()) handler.postDelayed(this, 2000);
            else stopShade();
        }
    };
    private View touchGuard;
    private WindowTools tools;
    private PhoneBatteryBadge battery;

    private void updateTools() {
        if (tools != null) tools.bind(shade == null && !CurveService.waitingForConsent() ? stage : null);
        if (battery != null) battery.bind(CurveService.waitingForConsent() ? null : stage);
    }

    static void curveRequestChanged() {
        if (service != null) service.updateTools();
    }

    static void windowReady(MovieWindow owner) {
        if (service != null && service.tools != null) service.tools.windowReady(owner);
    }

    static void touchPane(MovieWindow owner, ViewingWindow item) {
        if (stage == owner && service != null && service.tools != null) service.tools.touchPane(item);
    }

    static void paneRemoved(ViewingWindow item) {
        if (service != null && service.tools != null) service.tools.hideFor(item);
    }

    static void hideWindowTools() {
        if (service != null && service.tools != null) service.tools.hideBar();
    }
    private int displayId = -1;
    private final AccessibilityButtonController.AccessibilityButtonCallback shortcut =
            new AccessibilityButtonController.AccessibilityButtonCallback() {
        @Override public void onClicked(AccessibilityButtonController controller) {
            if (shade != null) { stopShade(); return; }
            refresh();
            if (displayId <= 0 || !Bridge.connected()) {
                Toast.makeText(DarkPhoneService.this, "Connect your glasses and open glasses home first.",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (getSystemService(PowerManager.class).isInteractive()
                    && !getSystemService(KeyguardManager.class).isKeyguardLocked()) startShade();
        }
    };
    private final BroadcastReceiver sleep = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { stopShade(); }
    };

    static void enter(MovieWindow owner) {
        stage = owner;
        if (service != null) { service.refresh(); service.updateTools(); }
    }

    static void leave(MovieWindow owner) {
        if (stage != owner) return;
        stage = null;
        if (service != null) { service.refresh(); service.updateTools(); }
    }

    @Override protected void onServiceConnected() {
        if (service == this) return;
        service = this;
        tools = new WindowTools(this);
        battery = new PhoneBatteryBadge(this);
        updateTools();
        getAccessibilityButtonController().registerAccessibilityButtonCallback(shortcut, handler);
        getSystemService(DisplayManager.class).registerDisplayListener(this, handler);
        registerReceiver(sleep, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        refresh();
    }

    private void refresh() {
        int found = -1;
        if (stage != null) {
            Display[] glasses = Session.displays(this);
            int expected = stage.getIntent().getIntExtra(Session.DISPLAY, -1);
            for (Display d : glasses) {
                if (expected > 0 && d.getDisplayId() == expected && d.getState() != Display.STATE_OFF)
                    found = d.getDisplayId();
            }
        }
        if (found == displayId) return;
        stopShade();
        displayId = found;
    }

    private void startShade() {
        AtomicBoolean request = new AtomicBoolean(true);
        shade = request;
        CurveService.preparingShade(true);
        updateTools();
        handler.postDelayed(timeout, 5500);
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            try {
                blockTouch();
                blackout = new GlassesBlackout();
                shadeId = BlackoutProvider.begin(blackout.layer());
            } catch (RuntimeException unavailable) {
                stopShade();
                Toast.makeText(this, "Android could not open the phone shade.", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        writer = Bridge.shadePhone(this, displayId, shadeId, request, ready -> {
            if (shade != request) return;
            if (ready) {
                handler.removeCallbacks(timeout);
                if (blackout == null) handler.postDelayed(timeout, 3500);
                else handler.postDelayed(checkPairing, 2000);
                try {
                    if (!attached && blackout != null) {
                        blackout.attach(this, BlackoutProvider.take(shadeId));
                        captureDarkTouches(true);
                        attached = true;
                        CurveService.preparingShade(false);
                    }
                    if (touchGuard == null) blockTouch();
                    return;
                }
                catch (RuntimeException unavailable) { /* Restore the phone if its touch guard fails. */ }
            }
            stopShade();
            Toast.makeText(this, android.os.Build.VERSION.SDK_INT < 34
                    ? "Wired dark mode needs Android 14 or later."
                    : "Dark mode stopped. Check screen mirroring and phone pairing.",
                    Toast.LENGTH_SHORT).show();
        });
    }

    private boolean darkTouchDown;

    private void captureDarkTouches(boolean enabled) {
        if (android.os.Build.VERSION.SDK_INT < 34) return;
        android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        info.setMotionEventSources(enabled ? android.view.InputDevice.SOURCE_TOUCHSCREEN : 0);
        setServiceInfo(info);
        darkTouchDown = false;
    }

    @Override public void onMotionEvent(android.view.MotionEvent event) {
        if (!attached) return;
        int action = event.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN) darkTouchDown = true;
        if (action == android.view.MotionEvent.ACTION_CANCEL) darkTouchDown = false;
        if (action == android.view.MotionEvent.ACTION_UP && darkTouchDown) stopShade();
    }

    private void blockTouch() {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        params.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        params.screenOrientation = getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRotation()
                == android.view.Surface.ROTATION_270 ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
        params.setFitInsetsTypes(0);
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        params.setTitle("Small Screen touch guard");
        View guard = new View(this);
        guard.setContentDescription("Show phone screen");
        guard.setOnClickListener(v -> stopShade());
        getSystemService(WindowManager.class).addView(guard, params);
        touchGuard = guard;
    }

    private void stopShade() {
        handler.removeCallbacks(checkPairing);
        handler.removeCallbacks(timeout);
        if (shade != null) { shade.set(false); shade = null; }
        CurveService.preparingShade(false);
        if (writer != null) { writer.interrupt(); writer = null; }
        BlackoutProvider.end(shadeId);
        shadeId = null;
        if (blackout != null) {
            blackout.close();
            blackout = null;
        }
        if (attached) captureDarkTouches(false);
        attached = false;
        if (touchGuard != null) {
            try { getSystemService(WindowManager.class).removeViewImmediate(touchGuard); }
            catch (IllegalArgumentException alreadyRemoved) { /* Android removed the window first. */ }
            finally { touchGuard = null; }
        }
        updateTools();
    }

    @Override public void onDisplayAdded(int id) { refresh(); }
    @Override public void onDisplayRemoved(int id) { refresh(); }
    @Override public void onDisplayChanged(int id) { refresh(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() { stopShade(); }
    @Override public void onDestroy() {
        if (tools != null) { tools.clear(); tools = null; }
        if (battery != null) { battery.bind(null); battery = null; }
        stopShade();
        if (service == this) {
            getAccessibilityButtonController().unregisterAccessibilityButtonCallback(shortcut);
            service = null;
            unregisterReceiver(sleep);
            getSystemService(DisplayManager.class).unregisterDisplayListener(this);
        }
        super.onDestroy();
    }
}
