package org.smallview.ray;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityButtonController;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ResolveInfo;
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
    private GamingCrosshair crosshair;
    private boolean reconnecting;
    private LocalAdbPorts wakeConnection;

    private boolean phoneReady() {
        return getSystemService(PowerManager.class).isInteractive()
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private void updateTools() {
        boolean show = phoneReady() && stage != null && stage.stageVisible
                && !stage.returningToPhone() && !CurveService.waitingForConsent();
        if (tools != null) tools.bind(show && shade == null ? stage : null);
        if (battery != null) battery.bind(show ? stage : null);
        boolean showCrosshair = show && displayId > 0 && GamingCrosshair.enabled(this);
        updateCrosshair(showCrosshair && !CurveService.showingCurve(stage));
        CurveService.updateCrosshair(show ? stage : null, showCrosshair);
    }

    private void updateCrosshair(boolean show) {
        WindowManager windows = getSystemService(WindowManager.class);
        if (!show) {
            if (crosshair != null) {
                try { windows.removeViewImmediate(crosshair); }
                catch (IllegalArgumentException alreadyRemoved) {}
                finally { crosshair = null; }
            }
            return;
        }
        if (crosshair != null) {
            crosshair.applySaved();
            WindowManager.LayoutParams params = (WindowManager.LayoutParams) crosshair.getLayoutParams();
            int left = params.x, top = params.y;
            crosshair.placeOverlay(windows, params);
            if (left != params.x || top != params.y) windows.updateViewLayout(crosshair, params);
            return;
        }
        GamingCrosshair mark = new GamingCrosshair(this);
        try {
            windows.addView(mark, mark.overlayParams(windows));
            crosshair = mark;
        } catch (WindowManager.BadTokenException unavailable) {
            android.util.Log.w("GlassesDesk", "Could not show the crosshair", unavailable);
        }
    }

    static void crosshairSettingsChanged() {
        if (service != null) service.updateTools();
    }

    static void curveRequestChanged() {
        if (service != null) service.updateTools();
    }

    static void batterySettingsChanged() {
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

    static void carouselChanged(MovieWindow owner) {
        if (stage == owner && service != null && service.tools != null) service.tools.carouselChanged(owner);
    }
    static void roomFrameChanged(MovieWindow owner) {
        if (stage == owner && service != null && service.tools != null) service.tools.roomFrameChanged(owner);
    }

    private int displayId = -1;
    private final AccessibilityButtonController.AccessibilityButtonCallback shortcut =
            new AccessibilityButtonController.AccessibilityButtonCallback() {
        @Override public void onClicked(AccessibilityButtonController controller) {
            if (shade != null) { stopShade(); return; }
            refresh();
            if (stage == null || !stage.stageVisible || stage.returningToPhone()
                    || displayId <= 0 || !Bridge.connected()) {
                Toast.makeText(DarkPhoneService.this, "Connect your glasses and open glasses home first.",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (phoneReady()) startShade();
        }
    };
    private final BroadcastReceiver phonePower = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                stopShade();
                return;
            }
            refresh();
            updateTools();
            reconnectAfterWake();
        }
    };

    static void enter(MovieWindow owner) {
        stage = owner;
        if (service != null) { service.refresh(); service.updateTools(); }
    }

    static void pause(MovieWindow owner) {
        if (stage == owner && service != null) service.stopShade();
    }

    static void reconnect(MovieWindow owner) {
        if (stage == owner && service != null) service.reconnectAfterWake();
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
        IntentFilter power = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        power.addAction(Intent.ACTION_SCREEN_ON);
        power.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(phonePower, power);
        refresh();
    }

    void reconnectAfterWake() {
        MovieWindow owner = stage;
        if (!phoneReady() || owner == null || reconnecting || !PairIdentity.saved(this)) return;
        if (!owner.stageVisible && !owner.sessionActive() && !owner.returningToPhone()) return;
        if (Bridge.connected()) {
            if (owner.returningToPhone()) owner.finishPhoneReturn();
            return;
        }
        reconnecting = true;
        int port = Session.prefs(this).getInt("wirelessPort", 0);
        if (port == 0) discoverAfterWake(port);
        else Bridge.connect(this, port, ok -> {
            if (ok || service != this || !phoneReady() || stage == null) {
                reconnecting = false;
                if (ok && service == this) connectionRestored();
            }
            else discoverAfterWake(port);
        });
    }

    private void discoverAfterWake(int failedPort) {
        wakeConnection = new LocalAdbPorts(this, LocalAdbPorts.CONNECT, failedPort, found -> {
            reconnecting = false;
            wakeConnection = null;
            if (found > 0) {
                Session.prefs(this).edit().putInt("wirelessPort", found).apply();
                connectionRestored();
            }
        });
        wakeConnection.start();
    }

    private void connectionRestored() {
        if (stage == null || !phoneReady()) return;
        if (stage.returningToPhone()) stage.finishPhoneReturn();
        else Bridge.resumeKeyboard(stage);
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
        displayId = found;
        stopShade();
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
    @Override public void onDisplayChanged(int id) {
        refresh();
        if (id == Display.DEFAULT_DISPLAY) {
            if (battery != null) battery.reposition();
            if (crosshair != null) updateTools();
        }
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (stage == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || event.getPackageName() == null || event.getClassName() == null || !phoneReady()) return;
        if (android.os.Build.VERSION.SDK_INT >= 33 && event.getDisplayId() != Display.DEFAULT_DISPLAY) return;
        ResolveInfo home = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        if (home == null || !home.activityInfo.packageName.contentEquals(event.getPackageName())) return;
        String actualClass = home.activityInfo.targetActivity == null
                ? home.activityInfo.name : home.activityInfo.targetActivity;
        if (actualClass.contentEquals(event.getClassName())) stage.returnToPhone();
    }
    @Override public void onInterrupt() { stopShade(); }
    @Override public void onDestroy() {
        if (tools != null) { tools.clear(); tools = null; }
        if (battery != null) { battery.bind(null); battery = null; }
        displayId = -1;
        stopShade();
        if (service == this) {
            getAccessibilityButtonController().unregisterAccessibilityButtonCallback(shortcut);
            service = null;
            unregisterReceiver(phonePower);
            getSystemService(DisplayManager.class).unregisterDisplayListener(this);
        }
        if (wakeConnection != null) wakeConnection.close();
        super.onDestroy();
    }
}
