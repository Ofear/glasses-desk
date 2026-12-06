package org.smallview.ray;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

public final class MovieWindow extends ExternalActivity {
    private AppPicker picker;
    private LiveSizeControls sizing;
    private FrameLayout screen;
    private final Rect bounds = new Rect();
    private volatile boolean selected;
    volatile boolean stageVisible;
    volatile WindowMotion motion;
    private boolean opening, arranging;
    private boolean launchRequested;
    private long ignoreMarginUntil;
    private boolean adding, marginDown;
    private int pickerVisit;
    private ViewingWindow lastNative;
    private final java.util.LinkedHashMap<Integer, ViewingWindow> windows = new java.util.LinkedHashMap<>();
    private final java.util.List<ViewingWindow> replacedWindows = new java.util.ArrayList<>();
    private boolean returningToPhone;
    private boolean restoringPhone;
    private int hostedDisplays;
    private final Handler homeChecks = new Handler(Looper.getMainLooper());
    private int homeCheckGeneration;
    private final Runnable checkHome = this::checkPhoneHome;

    boolean curveEditor;
    CurveScene.Pane curveControls, curveBattery;
    boolean hasSavedCurves() {
        for (ViewingWindow w : windows.values())
            if (!w.minimized && w.pane == null && CurveService.setting(this,w.pkg) != 0) return true;
        return false;
    }
    void curveWindows(java.util.Map<Integer,String> packages, java.util.Map<Integer,Integer> sides) {
        for (ViewingWindow w : windows.values()) {
            if (w.minimized || w.pane != null) continue;
            packages.put(w.id,w.pkg);
            sides.put(w.id,CurveService.setting(this,w.pkg));
        }
    }

    ViewingWindow touchedPane;

    int[] screenOrigin() {
        int[] origin = new int[2];
        screen.getLocationOnScreen(origin);
        return origin;
    }

    void touchPane(ContentPane pane) {
        touchedPane = pane.item;
        pane.bringToFront();
        DarkPhoneService.touchPane(this,pane.item);
    }

    void updatePaneFocus() {
        boolean curvedPane = false;
        boolean chromePane = false;
        boolean nativeWindow = false;
        for (ViewingWindow w : windows.values()) {
            if (w.minimized) continue;
            if (w.pane == null) nativeWindow = true;
            else {
                curvedPane |= w.pane.hasOwnCurve();
                chromePane |= ChromeZoom.usesWindowSize(w.pkg,android.os.Build.VERSION.SDK_INT);
            }
        }
        int flag = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        boolean noFocus = (getWindow().getAttributes().flags & flag) != 0;
        boolean keepNativeInFront = selected && (chromePane || (curvedPane && nativeWindow));
        if (keepNativeInFront && !noFocus) getWindow().addFlags(flag);
        else if (!keepNativeInFront && noFocus) getWindow().clearFlags(flag);
    }

    boolean hasContentPane() {
        for (ViewingWindow w : windows.values()) if (!w.minimized && w.pane != null) return true;
        return false;
    }

    private void displayPanes(boolean visible) {
        for (ViewingWindow w : windows.values()) if (w.pane != null) {
            boolean show = visible && !w.minimized;
            w.pane.setAlpha(show ? 1f : 0f);
            if (show) w.pane.bringToFront();
        }
        if (!visible) picker.bringToFront();
    }

    ContentPane contentSize(ViewingWindow item, int value) {
        if (item.pane == null) {
            item.pane = new ContentPane(this,item,value);
            int curve = CurveService.setting(this,item.pkg);
            if (curve != 0 && ChromeZoom.usesWindowSize(item.pkg,android.os.Build.VERSION.SDK_INT))
                item.pane.curve(curve);
            screen.addView(item.pane);
            updatePaneFocus();
        } else item.pane.zoom(value);
        return item.pane;
    }

    void removePane(ContentPane pane) {
        if (pane.item.pane != pane) return;
        DarkPhoneService.paneRemoved(pane.item);
        pane.item.pane = null;
        updatePaneFocus();
        if (touchedPane == pane.item) touchedPane = null;
        screen.post(() -> { if (pane.getParent()==screen) screen.removeView(pane); });
    }

    void hostedDisplayStarted() { hostedDisplays++; }

    void hostedDisplayFinished() {
        hostedDisplays--;
        if (returningToPhone) finishPhoneReturn();
    }

    void revealNativeNeighbors(ViewingWindow hosted) {
        if (!sessionActive() || !stageVisible || windows.get(hosted.id) != hosted || hosted.minimized) return;
        for (ViewingWindow window : windows.values()) {
            if (window.pane == null && !window.minimized && !Rect.intersects(hosted.bounds, window.bounds))
                Bridge.raiseNativeNeighbor(this, window);
        }
    }

    void contentClosed(ViewingWindow item) {
        if (windows.get(item.id) != item) return;
        windows.remove(item.id);
        updatePaneFocus();
        if (sessionActive()) raiseRemaining(new java.util.ArrayList<>(windows.values()),0,false);
    }

    int canvasWidth() { return screen.getWidth(); }
    int canvasHeight() { return screen.getHeight(); }
    boolean openingWindow() { return opening && sessionActive() && stageVisible; }
    boolean hasViewingWindows() { return selected && !windows.isEmpty() && stageVisible; }
    ViewingWindow windowById(int id) { return windows.get(id); }
    ViewingWindow visibleWindow(String pkg) {
        for (ViewingWindow w : windows.values()) if (!w.minimized && w.pkg.equals(pkg)) return w;
        return null;
    }

    void windowOpened(ViewingWindow item) {
        ViewingWindow current=windows.get(item.id);
        if (current!=null && current.pane!=null && current.pkg.equals(item.pkg)) return;
        for (ViewingWindow old : new java.util.ArrayList<>(windows.values())) {
            if (old.pkg.equals(item.pkg) && old.id!=item.id) {
                if (old.pane!=null) old.pane.end();
                windows.remove(old.id);
                replacedWindows.add(old);
            }
        }
        lastNative = item;
        item.pickerWidth = bounds.width();
        windows.put(item.id, item);
        updatePaneFocus();
        DarkPhoneService.windowReady(this);
        displayPanes(true);
        boolean chrome = ChromeZoom.usesWindowSize(item.pkg,android.os.Build.VERSION.SDK_INT);
        if (WindowLayout.whole(this,item.pkg)
                && (chrome || CurveService.setting(this,item.pkg)==0) && android.os.Build.VERSION.SDK_INT>=33)
            screen.post(() -> { if (sessionActive() && windows.get(item.id)==item) contentSize(item,WindowLayout.text(this,item.pkg)); });
        else CurveService.restore(this,item);
    }
    java.util.List<ViewingWindow> windowsToRaise(String nextPackage) {
        java.util.List<ViewingWindow> show = new java.util.ArrayList<>();
        if (adding) for (ViewingWindow window : windows.values())
            if (!window.minimized && !window.pkg.equals(nextPackage)) show.add(window);
        return show;
    }

    Rect defaultWindow() { return new Rect(bounds); }

    void chooseAnother() {
        adding = true;
        showPicker();
        bringPickerForward();
    }

    void selectFromDrawer(ComponentName app, ViewingWindow previous) {
        if (!sessionActive()) return;
        if (previous.pkg.equals(app.getPackageName()) && windows.get(previous.id) == previous
                && !previous.minimized) {
            if (previous.pane != null) {
                picker.recordOpened(app);
                return;
            }
            Bridge.windowAction(this, "inspect", previous, null, stillFocused -> {
                if (!sessionActive()) return;
                if (stillFocused) picker.recordOpened(app);
                else openFromHome(app);
            });
        } else openFromHome(app);
    }

    private void openFromHome(ComponentName app) {
        chooseAnother();
        openApp(app);
    }

    void drawerSizes() {
        chooseAnother();
        if (!sizing.visible()) toggleSizeEdit();
    }

    private void bringPickerForward() {
        for (ActivityManager.AppTask task : getSystemService(ActivityManager.class).getAppTasks()) {
            if (task.getTaskInfo().taskId == getTaskId()) { task.moveToFront(); break; }
        }
    }

    java.util.Set<String> hiddenApps() {
        java.util.Set<String> packages = new java.util.LinkedHashSet<>();
        for (ViewingWindow item : windows.values()) if (item.minimized) packages.add(item.pkg);
        return packages;
    }

    void dismissWindow(ViewingWindow item, boolean close) {
        arranging = true;
        Bridge.windowAction(this, close ? "close" : "lower", item, null, ok -> {
            if (!ok || !sessionActive()) {
                arranging = false;
                if (!ok && sessionActive()) android.widget.Toast.makeText(this, "Tap the app and try again.", 0).show();
                return;
            }
            if (close) windows.remove(item.id);
            else {
                item.minimized = true;
                if (item.pane!=null) item.pane.setAlpha(0f);
                if (item==touchedPane) touchedPane=null;
                android.widget.Toast.makeText(this, "Window saved in Hidden windows.", 0).show();
            }
            updatePaneFocus();
            raiseRemaining(new java.util.ArrayList<>(windows.values()), 0, false);
        });
    }

    private void raiseRemaining(java.util.List<ViewingWindow> items, int index, boolean visible) {
        if (!sessionActive() || !stageVisible) { arranging = false; return; }
        if (index >= items.size()) {
            arranging = false;
            updatePaneFocus();
            if (!visible) { showPicker(); bringPickerForward(); }
            return;
        }
        ViewingWindow next = items.get(index);
        if (next.minimized) { raiseRemaining(items, index + 1, visible); return; }
        Bridge.windowAction(this, "raise", next, null, ok -> {
            if (!ok && stageVisible && sessionActive() && Bridge.connected()) windows.remove(next.id);
            raiseRemaining(items, index + 1, visible || ok);
        });
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        CurveService.enter(this);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.BLACK);
        picker = new AppPicker(this, this::openApp, this::toggleSizeEdit);
        screen.addView(picker, new FrameLayout.LayoutParams(1, 1, Gravity.CENTER));
        sizing = new LiveSizeControls(this, screen, this::sizePicker);
        screen.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r-l != or-ol || b-t != ob-ot) sizePicker();
        });
        screen.setOnTouchListener((v, event) -> marginTouch(event));
        setContentView(screen);
        Session.reportOpen(this, "Glasses home is open.");
    }

    private void toggleSizeEdit() {
        if (sizing.visible()) endSizeEdit();
        else { sizing.open(); sizePicker(); }
    }

    void endSizeEdit() { sizing.close(); sizePicker(); }

    @Override public void onBackPressed() {
        if (sizing.visible()) endSizeEdit();
        else if (sessionActive() && hasContentPane()) {
            ViewingWindow current=touchedPane;
            for (ViewingWindow candidate : windows.values())
                if (current==null && !candidate.minimized && candidate.pane!=null) current=candidate;
            if (current!=null && !current.minimized && current.pane!=null) current.pane.back();
        } else super.onBackPressed();
    }

    private void sizePicker() {
        int width = screen.getWidth();
        int height = screen.getHeight();
        if (width < 1 || height < 1) return;
        int canvasWidth = Math.min(width, height * 16 / 9);
        int canvasHeight = Math.round(canvasWidth * 9f / 16);
        double scale = SizeMenu.scale(Session.prefs(this));
        int[] box = Picture.centered(canvasWidth, canvasHeight, scale);
        int w = box[2] - box[0], h = box[3] - box[1];
        FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) picker.getLayoutParams();
        float previewScale = Math.min(1f, Math.max(1, height - 2 * sizing.stripHeight()) / (canvasHeight * .96f));
        int previewHeight = sizing.visible() ? Math.max(1, Math.round(h * previewScale)) : h;
        layout.width = Math.round((float) w * previewHeight / h);
        layout.height = previewHeight;
        picker.setContentPercent(Session.prefs(this).getInt("contentPercent", 65));
        if (sizing.visible()) sizing.position(previewHeight);
        picker.setLayoutParams(layout);
        int[] origin = new int[2];
        screen.getLocationOnScreen(origin);
        int x = origin[0] + (width-w)/2, y = origin[1] + (height-h)/2;
        bounds.set(x, y, x+w, y+h);
    }

    private void openApp(ComponentName app) {
        if (selected || bounds.isEmpty()) return;
        if (sizing.visible()) endSizeEdit();
        selected = true;
        opening = true;
        launchRequested = true;
        homeCheckGeneration++;
        scheduleHomeCheck();
        marginDown = false;
        ViewingWindow existing = null;
        for (ViewingWindow item : windows.values()) {
            if (item.pkg.equals(app.getPackageName())) { existing = item; break; }
        }
        if (existing != null && existing.pane != null) {
            java.util.List<ViewingWindow> others=windowsToRaise(app.getPackageName());
            picker.setVisibility(View.INVISIBLE);
            if (!existing.minimized && existing.pickerWidth != bounds.width()) {
                WindowLayout.clear(this, existing.pkg);
                existing.bounds.set(bounds);
                existing.pane.place(bounds);
            }
            existing.pickerWidth = bounds.width();
            existing.minimized=false;
            updatePaneFocus();
            Rect chosenBounds = existing.bounds;
            others.removeIf(other -> other.pane == null && Rect.intersects(chosenBounds, other.bounds));
            displayPanes(true);
            existing.pane.bringToFront();
            touchedPane=existing;
            lastNative=null;
            if (!others.isEmpty()) raiseRemaining(others,0,true);
            opening=false;
            picker.recordOpened(app);
            return;
        }
        Rect start = existing == null
                ? WindowLayout.restore(this, app.getPackageName(), canvasWidth(), canvasHeight()) : null;
        boolean useNewWidth = existing != null && !existing.minimized && existing.pickerWidth != bounds.width();
        Bridge.openApp(this, app, start != null ? start : new Rect(bounds), existing, ok -> {
            if (!sessionActive()) return;
            if (!ok && !hasWindowFocus()) {
                Bridge.checkPhoneHome(this, atHome -> {
                    if (!sessionActive()) return;
                    if (atHome) returnToPhone();
                    else finishAppOpen(app, useNewWidth, false);
                });
                return;
            }
            finishAppOpen(app, useNewWidth, ok);
        });
    }

    private void finishAppOpen(ComponentName app, boolean useNewWidth, boolean ok) {
        opening = false;
        if (!ok) {
            if (hasWindowFocus()) onAppSizeLost();
            else android.widget.Toast.makeText(this, "Android kept the app open. Tap the black edge for the list.", 0).show();
            return;
        }
        picker.setVisibility(View.INVISIBLE);
        if (useNewWidth) WindowLayout.clear(this, app.getPackageName());
        picker.recordOpened(app);
        if (hasWindowFocus()) showPickerIfFocusStays();
    }

    boolean sessionActive() {
        return selected && !isFinishing() && !isDestroyed();
    }

    void onAppSizeLost() {
        if (!sessionActive()) return;
        showPicker();
        picker.showMessage("This app could not use the chosen size. Choose another app or try a larger size.");
    }

    private void showPicker() {
        Bridge.endKeyboard(this);
        Bridge.parkWindow(this);
        DarkPhoneService.hideWindowTools();
        pickerVisit++;
        marginDown = false;
        selected = false;
        updatePaneFocus();
        displayPanes(false);
        opening = false;
        picker.updateHidden(hiddenApps());
        picker.setVisibility(View.VISIBLE);
        ignoreMarginUntil = SystemClock.uptimeMillis() + 250;
    }

    private boolean marginTouch(MotionEvent event) {
        if (selected) {
            if (opening) return true;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) marginDown = true;
            if (action == MotionEvent.ACTION_UP && marginDown) chooseAnother();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) marginDown = false;
            return true;
        }
        if (SystemClock.uptimeMillis() < ignoreMarginUntil) return true;
        return picker.onPad(event);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused && opening) picker.setVisibility(View.INVISIBLE);
        if (focused && selected && !opening && !arranging) showPickerIfFocusStays();
    }

    private void showPickerIfFocusStays() {
        int visit = pickerVisit;
        screen.postDelayed(() -> {
            ViewingWindow guest = lastNative;
            if (guest == null || guest.returningToPhone || !waitingOnHome(visit)) return;
            Bridge.checkGuest(this, guest, state -> {
                if (lastNative != guest || guest.returningToPhone || !waitingOnHome(visit)) return;
                if ("GONE".equals(state) || "HIDDEN".equals(state)) {
                    if ("GONE".equals(state)) windows.remove(guest.id);
                    lastNative = null;
                    showPicker();
                }
            });
        }, 400);
    }

    private boolean waitingOnHome(int visit) {
        return visit == pickerVisit && hasWindowFocus() && sessionActive()
                && !opening && !arranging && !hasContentPane();
    }

    private void scheduleHomeCheck() {
        homeChecks.removeCallbacks(checkHome);
        homeChecks.postDelayed(checkHome, 700);
    }

    private boolean hasWindowsToRestore() {
        return launchRequested || !windows.isEmpty() || !replacedWindows.isEmpty();
    }

    private void checkPhoneHome() {
        if (returningToPhone || isFinishing() || isDestroyed() || !hasWindowsToRestore()) return;
        int generation = homeCheckGeneration;
        Bridge.checkPhoneHome(this, atHome -> {
            if (generation != homeCheckGeneration || returningToPhone || isFinishing() || isDestroyed()) return;
            if (atHome && hasWindowsToRestore()) returnToPhone();
            else if (hasWindowsToRestore()) scheduleHomeCheck();
        });
    }

    @Override protected void onStart() {
        super.onStart();
        stageVisible = true;
        homeCheckGeneration++;
        if (hasWindowsToRestore()) scheduleHomeCheck();
        DarkPhoneService.enter(this);
        screen.postDelayed(() -> Bridge.resumeKeyboard(this), 500);
    }

    @Override protected void onStop() {
        stageVisible = false;
        if (hasWindowsToRestore() && !returningToPhone) {
            homeChecks.removeCallbacks(checkHome);
            homeChecks.post(checkHome);
        }
        DarkPhoneService.pause(this);
        super.onStop();
        Bridge.endKeyboard(this);
    }

    boolean returningToPhone() { return returningToPhone; }

    void returnToPhone() {
        if (returningToPhone || isFinishing() || isDestroyed()) return;
        returningToPhone = true;
        homeChecks.removeCallbacks(checkHome);
        selected = false;
        DarkPhoneService.pause(this);
        CurveService.leave(this);
        for (ViewingWindow window : windows.values()) if (window.pane != null) window.pane.end();
        finishPhoneReturn();
    }

    void finishPhoneReturn() {
        if (!returningToPhone || restoringPhone || hostedDisplays != 0 || isFinishing() || isDestroyed()) return;
        if (!Bridge.connected()) {
            DarkPhoneService.reconnect(this);
            return;
        }
        restoringPhone = true;
        java.util.List<ViewingWindow> apps = new java.util.ArrayList<>(replacedWindows);
        apps.addAll(windows.values());
        Bridge.restorePhone(this, apps, restored -> {
            restoringPhone = false;
            if (restored) finishAndRemoveTask();
            else if (Bridge.connected()) homeChecks.postDelayed(this::finishPhoneReturn, 500);
            else DarkPhoneService.reconnect(this);
        });
    }

    @Override public void onDisplayRemoved(int id) {
        if (id != getIntent().getIntExtra(Session.DISPLAY, -1)) return;
        Session.report(this, "Glasses disconnected.");
        returnToPhone();
    }

    @Override protected void onDestroy() {
        homeChecks.removeCallbacksAndMessages(null);
        DarkPhoneService.leave(this);
        for (ViewingWindow w : windows.values()) if (w.pane!=null) w.pane.end();
        Bridge.endKeyboard(this);
        CurveService.leave(this);
        Bridge.endScale(this);
        selected = false;
        if (isFinishing() && Session.prefs(this).getInt("openTask", -1) == getTaskId())
            Session.report(this, "View closed.");
        super.onDestroy();
    }
}
