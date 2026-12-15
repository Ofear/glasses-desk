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
    private int carouselTask = -1;
    private boolean soloCarousel;
    private volatile int carouselRevision;
    private final java.util.Set<Integer> carouselHostAttempts = new java.util.HashSet<>();

    private GtMotion workspaceMotion;
    private boolean glassesPinned;
    private android.app.AlertDialog workspacePrompt;
    private boolean showWideNext;
    private float lastWorkspaceAngle = Float.NaN, lastWorkspacePitch;
    private float[] workspaceLevel;
    private final java.util.Map<Integer, RoomLayout.Spot> roomSpots = new java.util.LinkedHashMap<>();
    private boolean movingWorkspace;
    private RoomDrag roomDrag;
    private int workspaceVisibleCount = -1;
    private long nextPoseLog;

    private static final class RoomDrag {
        final int id;
        final float offsetX, offsetY;
        float x, y;

        RoomDrag(int id, float x, float y, RoomLayout.Point center) {
            this.id = id;
            this.x = x;
            this.y = y;
            offsetX = (float)center.x - x;
            offsetY = (float)center.y - y;
        }
    }
    private int workspaceFocus = -1;

    private final Runnable workspaceFrame = this::drawWorkspace;

    boolean showingWorkspacePrompt() { return workspacePrompt != null; }
    boolean workspacePinned() { return glassesPinned || workspaceMotion != null; }
    boolean workspaceWide() { return workspaceMotion != null; }
    boolean canPinWorkspace() { return CarouselLayout.canPin(carouselTasks(), carouselTask); }

    void pinWorkspace() {
        if (workspacePinned() || showingWorkspacePrompt() || !carouselActive() || !stageVisible) return;
        if (!canPinWorkspace()) return;
        if (!GtMotion.connected(this)) {
            cancelSoloPin();
            workspaceMessage("Connect the RayNeo GT glasses to this phone.");
            return;
        }
        showWorkspacePrompt(new android.app.AlertDialog.Builder(this)
                .setTitle("Pin with the glasses")
                .setMessage("Set the GT Max to Pinned with its mode button. The glasses will hold the windows together.")
                .setNegativeButton("Cancel", (dialog, which) -> cancelSoloPin())
                .setNeutralButton("Wide view", (dialog, which) -> showWideNext = true)
                .setPositiveButton("Use Pinned", null), this::startGlassesPin);
    }

    void showWidePrompt() {
        if (workspacePinned() || showingWorkspacePrompt() || !carouselActive() || !stageVisible
                || !canPinWorkspace()) return;
        if (!GtMotion.connected(this)) {
            cancelSoloPin();
            workspaceMessage("Connect the RayNeo GT glasses to this phone.");
            return;
        }
        showWorkspacePrompt(new android.app.AlertDialog.Builder(this)
                .setTitle("Wide view test")
                .setMessage("Set the GT Max to Follow. Turn your head to look around. Tap Move to drag a window to a new spot.")
                .setNegativeButton("Cancel", (dialog, which) -> cancelSoloPin())
                .setPositiveButton("Start wide view", null), this::startWideWorkspace);
    }

    private void showWorkspacePrompt(android.app.AlertDialog.Builder builder, Runnable start) {
        workspacePrompt = builder.create();
        workspacePrompt.setOnCancelListener(dialog -> cancelSoloPin());
        workspacePrompt.setOnDismissListener(dialog -> {
            workspacePrompt = null;
            if (showWideNext) {
                showWideNext = false;
                showWidePrompt();
            } else if (stageVisible) {
                DarkPhoneService.carouselChanged(this);
            }
        });
        DarkPhoneService.carouselChanged(this);
        workspacePrompt.show();
        android.app.AlertDialog prompt = workspacePrompt;
        prompt.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (!workspaceWindowsReady()) {
                workspaceMessage("Wait for the windows to load. Protected windows cannot be pinned.");
                return;
            }
            prompt.dismiss();
            start.run();
        });
    }

    private void cancelSoloPin() {
        if (soloCarousel && !workspacePinned()) endCarousel();
    }

    private void startGlassesPin() {
        if (workspacePinned() || !carouselActive() || !stageVisible || !workspaceWindowsReady()) return;
        if (!GtMotion.connected(this)) {
            cancelSoloPin();
            workspaceMessage("Connect the RayNeo GT glasses to this phone.");
            return;
        }
        glassesPinned = true;
        workspaceFocus = carouselTask;
        paintGlassesPin();
        DarkPhoneService.carouselChanged(this);
        android.util.Log.i("GlassesDeskMotion", "Glasses Pinned view started");
    }

    private void paintGlassesPin() {
        java.util.List<Integer> ids = carouselTasks();
        for (java.util.Map.Entry<Integer, Rect> frame : carouselFrames().entrySet()) {
            ViewingWindow item = windows.get(frame.getKey());
            int side = CarouselLayout.slot(ids, carouselTask, item.id);
            item.pane.setTranslationZ(side == CarouselLayout.CENTER ? 2f : 1f);
            item.pane.present(frame.getValue(), side, false);
        }
    }

    private void startWideWorkspace() {
        if (workspacePinned() || !carouselActive() || !stageVisible || !workspaceWindowsReady()) return;
        GtMotion motion = new GtMotion(this, message -> {
            unpinWorkspace();
            workspaceMessage(message);
        });
        if (!motion.start()) {
            cancelSoloPin();
            workspaceMessage("Connect the RayNeo GT glasses to this phone.");
            return;
        }
        workspaceMotion = motion;
        workspaceLevel = null;
        java.util.List<Integer> ids = carouselTasks();
        for (int id : ids) {
            int side = CarouselLayout.slot(ids, carouselTask, id);
            roomSpots.put(id, new RoomLayout.Spot(side * HeadTurn.SPACING, 0));
        }
        android.util.Log.i("GlassesDeskMotion", "Wide view started with " + ids.size() + " live apps");
        workspaceFocus = carouselTask;
        lastWorkspaceAngle = Float.NaN;
        DarkPhoneService.carouselChanged(this);
        workspaceMessage("Look straight ahead for a moment.");
        screen.postOnAnimation(workspaceFrame);
    }

    void recenterWorkspace() {
        if (glassesPinned) {
            workspaceMessage("Hold the GT Max mode button to recenter the glasses.");
            return;
        }
        if (!workspaceWide() || workspaceMotion.pose() == null) return;
        roomDrag = null;
        workspaceLevel = null;
        workspaceMotion.recenter();
        workspaceMessage("Look ahead for a moment.");
        lastWorkspaceAngle = Float.NaN;
    }

    boolean movingWorkspace() { return movingWorkspace; }
    boolean workspaceHasSides() { return carouselTasks().size() > 1; }

    void toggleWorkspaceMove() {
        if (!workspaceWide() || !Float.isFinite(lastWorkspaceAngle)) return;
        movingWorkspace = !movingWorkspace;
        roomDrag = null;
        layoutWorkspace(lastWorkspaceAngle, lastWorkspacePitch);
        DarkPhoneService.carouselChanged(this);
    }

    boolean dragRoomWindow(ContentPane pane, MotionEvent event) {
        if (!movingWorkspace || !Float.isFinite(lastWorkspaceAngle)) return false;
        int action = event.getActionMasked();
        int[] origin = screenOrigin();
        float x = event.getRawX() - origin[0], y = event.getRawY() - origin[1];
        if (action == MotionEvent.ACTION_DOWN) {
            RoomLayout.Spot spot = roomSpots.get(pane.item.id);
            if (spot == null || pane.getAlpha() == 0f) return false;
            RoomLayout.Point center = RoomLayout.project(spot, lastWorkspaceAngle, lastWorkspacePitch,
                    canvasWidth(), canvasHeight());
            if (center == null) return false;
            roomDrag = new RoomDrag(pane.item.id, x, y, center);
        } else if (roomDrag != null && roomDrag.id == pane.item.id) {
            if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                roomDrag.x = x;
                roomDrag.y = y;
            }
            if (action == MotionEvent.ACTION_UP) {
                roomSpots.put(roomDrag.id, dragSpot(lastWorkspaceAngle, lastWorkspacePitch));
                android.util.Log.i("GlassesDeskMotion", "Moved room window " + roomDrag.id);
                roomDrag = null;
            } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
                roomDrag = null;
            }
        }
        layoutWorkspace(lastWorkspaceAngle, lastWorkspacePitch);
        return true;
    }

    private RoomLayout.Spot dragSpot(float yaw, float pitch) {
        return RoomLayout.spotAt(roomDrag.x + roomDrag.offsetX, roomDrag.y + roomDrag.offsetY,
                yaw, pitch, canvasWidth(), canvasHeight());
    }

    void unpinWorkspace() {
        if (workspaceHasSides()) stopWorkspace(true);
        else endCarousel();
    }

    private void stopWorkspace(boolean restore) {
        if (!workspacePinned()) return;
        if (workspaceMotion != null) workspaceMotion.stop();
        glassesPinned = false;
        android.util.Log.i("GlassesDeskMotion", "Pin mode stopped");
        workspaceMotion = null;
        roomSpots.clear();
        workspaceVisibleCount = -1;
        movingWorkspace = false;
        roomDrag = null;
        workspaceFocus = -1;
        screen.removeCallbacks(workspaceFrame);
        for (ViewingWindow item : windows.values()) if (item.pane != null) item.pane.setTranslationZ(0);
        if (restore) refreshCarousel(false);
    }

    private boolean workspaceWindowsReady() {
        java.util.List<Integer> ids = carouselTasks();
        if (!CarouselLayout.canPin(ids, carouselTask)) return false;
        if (workspacePinned() && !ids.contains(workspaceFocus)) return false;
        for (int id : ids) {
            ContentPane pane = windows.get(id).pane;
            if (pane == null || !pane.isReady()) return false;
        }
        return true;
    }

    private void workspaceMessage(String message) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void drawWorkspace() {
        if (!workspaceWide() || !stageVisible) return;
        if (!workspaceWindowsReady()) {
            unpinWorkspace();
            return;
        }
        GtMotion.Pose pose = workspaceMotion.pose();
        if (pose != null) {
            float angle = HeadTurn.steadyView(lastWorkspaceAngle, pose.yaw);
            if (workspaceLevel == null) workspaceLevel = pose.gravity;
            float pitch = HeadTurn.gtMaxPitch(workspaceLevel, pose.displayGravity);
            if (!Float.isFinite(pitch)) pitch = Float.isFinite(lastWorkspaceAngle) ? lastWorkspacePitch : 0f;
            else if (Float.isFinite(lastWorkspaceAngle)) pitch = HeadTurn.steadyView(lastWorkspacePitch, pitch);
            if (angle != lastWorkspaceAngle || pitch != lastWorkspacePitch) {
                layoutWorkspace(angle, pitch);
                lastWorkspaceAngle = angle;
                lastWorkspacePitch = pitch;
            }
            if (SystemClock.elapsedRealtime() >= nextPoseLog
                    && android.util.Log.isLoggable("GlassesDeskPose", android.util.Log.DEBUG)) {
                nextPoseLog = SystemClock.elapsedRealtime() + 500;
                android.util.Log.d("GlassesDeskPose", "turn=" + angle + " height=" + pitch
                        + " gravity=" + java.util.Arrays.toString(pose.gravity));
            }
        }
        screen.postOnAnimation(workspaceFrame);
    }

    private void layoutWorkspace(float angle, float pitch) {
        int[] origin = screenOrigin();
        int width = canvasWidth(), height = canvasHeight();
        java.util.List<Integer> ids = carouselTasks();
        int visible = 0;
        for (int id : ids) {
            ViewingWindow item = windows.get(id);
            boolean dragging = roomDrag != null && roomDrag.id == id;
            RoomLayout.Spot spot = dragging ? dragSpot(angle, pitch) : roomSpots.get(id);
            if (spot == null) continue;
            RoomLayout.Point point = RoomLayout.project(spot, angle, pitch, width, height);
            if (point == null || point.x < -width / 2f || point.x > width * 1.5f
                    || point.y < -height / 2f || point.y > height * 1.5f) {
                item.pane.presentPinned(null, 0);
                continue;
            }
            Rect frame = carouselFrame(item, origin[0] + (int)Math.round(point.x),
                    origin[1] + (int)Math.round(point.y), Math.round(width * .52f), Math.round(height * .78f));
            item.pane.setTranslationZ(dragging ? 3f : (float)point.depth);
            int turn = (int)Math.round(Math.max(-55, Math.min(55, -HeadTurn.relativeAngle(spot.yaw, angle))));
            item.pane.presentPinned(frame, turn);
            visible++;
        }
        if (visible != workspaceVisibleCount) {
            workspaceVisibleCount = visible;
            android.util.Log.i("GlassesDeskMotion", "Room windows in view: " + visible);
        }
        DarkPhoneService.roomFrameChanged(this);
    }

    boolean carouselActive() { return carouselTask >= 0; }
    boolean carouselCenter(ViewingWindow item) { return item != null && item.id == carouselTask; }
    boolean canPlaceCarousel(int revision) {
        return revision == carouselRevision && stageVisible && !isFinishing() && !isDestroyed();
    }

    private java.util.List<Integer> carouselTasks() {
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        for (ViewingWindow item : windows.values()) if (!item.minimized) ids.add(item.id);
        return ids;
    }

    boolean canStartCarousel() {
        return sessionActive() && stageVisible && !opening && carouselTasks().size() >= 2;
    }

    boolean canPinFrom(ViewingWindow current) {
        return sessionActive() && stageVisible && !opening && CarouselLayout.canPin(carouselTasks(), current.id);
    }

    void startCarousel(ViewingWindow current) {
        if (carouselActive() || !canStartCarousel()) return;
        beginCarousel(current);
    }

    void pinFrom(ViewingWindow current) {
        if (carouselActive() || !canPinFrom(current)) return;
        if (!GtMotion.connected(this)) {
            cancelSoloPin();
            workspaceMessage("Connect the RayNeo GT glasses to this phone.");
            return;
        }
        beginCarousel(current);
        pinWorkspace();
    }

    private void beginCarousel(ViewingWindow current) {
        java.util.List<Integer> ids = carouselTasks();
        soloCarousel = ids.size() == 1;
        carouselTask = ids.contains(current.id) ? current.id : ids.get(0);
        CurveService.pauseForCarousel(this);
        refreshCarousel(false);
    }

    void selectCarousel(int id) {
        if (workspacePinned() || !carouselActive() || id == carouselTask || !carouselTasks().contains(id)) return;
        carouselTask = id;
        if (windows.get(id).pane == null) carouselHostAttempts.remove(id);
        refreshCarousel(true);
    }

    void stepCarousel(int direction) {
        if (carouselActive()) selectCarousel(CarouselLayout.step(carouselTasks(), carouselTask, direction));
    }

    java.util.Map<Integer, Rect> carouselFrames() {
        java.util.Map<Integer, Rect> frames = new java.util.LinkedHashMap<>();
        ViewingWindow middle = windows.get(carouselTask);
        if (middle == null) return frames;
        int[] origin = screenOrigin();
        int width = canvasWidth(), height = canvasHeight();
        int y = origin[1] + Math.round(height * .45f);
        Rect center = carouselFrame(middle, origin[0] + width / 2, y,
                Math.round(width * .54f), Math.round(height * .82f));
        java.util.List<Integer> ids = carouselTasks();
        for (int id : ids) {
            int slot = CarouselLayout.slot(ids, carouselTask, id);
            if (slot == CarouselLayout.OFFSCREEN) continue;
            if (slot == CarouselLayout.CENTER) {
                frames.put(id, center);
                continue;
            }
            ViewingWindow side = windows.get(id);
            int sideHeight = Math.min(Math.round(height * .63f), Math.round(center.height() * .78f));
            Rect frame = carouselFrame(side, 0, y, Math.round(width * .40f), sideHeight);
            int x = CarouselLayout.sideCenter(slot, width, center.left - origin[0],
                    center.right - origin[0], frame.width());
            frame.offset(origin[0] + x, 0);
            frames.put(id, frame);
        }
        return frames;
    }

    private Rect carouselFrame(ViewingWindow item, int x, int y, int width, int height) {
        Rect box = item.bounds;
        if (box.width() > 0 && box.height() > 0) {
            float scale = Math.min(width / (float)box.width(), height / (float)box.height());
            width = Math.round(box.width() * scale);
            height = Math.round(box.height() * scale);
        }
        return new Rect(x - width / 2, y - height / 2, x - width / 2 + width, y - height / 2 + height);
    }

    private Rect nativeSideFrame(Rect frame, Rect center) {
        if (frame == null) return new Rect();
        Rect visible = new Rect(frame);
        int[] origin = screenOrigin();
        visible.left = Math.max(origin[0], visible.left);
        visible.right = Math.min(origin[0] + canvasWidth(), visible.right);
        if (visible.centerX() < center.centerX()) visible.right = Math.min(visible.right, center.left);
        else visible.left = Math.max(visible.left, center.right);
        return visible;
    }

    private void refreshCarousel(boolean animate) {
        if (!carouselActive() || !sessionActive() || canvasWidth() < 1) return;
        if (workspacePinned()) {
            if (workspaceWindowsReady()) {
                if (glassesPinned) paintGlassesPin();
                else lastWorkspaceAngle = Float.NaN;
                DarkPhoneService.carouselChanged(this);
                return;
            }
            stopWorkspace(false);
        }
        java.util.List<Integer> ids = carouselTasks();
        if (ids.isEmpty() || (ids.size() == 1 && !soloCarousel)) { endCarousel(); return; }
        if (!ids.contains(carouselTask)) carouselTask = ids.get(0);
        java.util.Map<Integer, Rect> frames = carouselFrames();
        ViewingWindow center = windows.get(carouselTask);
        java.util.Map<ViewingWindow, Rect> nativeFrames = new java.util.LinkedHashMap<>();
        for (int id : ids) {
            ViewingWindow item = windows.get(id);
            Rect frame = frames.get(id);
            if (item.pane != null) item.pane.present(frame, CarouselLayout.slot(ids, carouselTask, id), animate);
            else if (item != center) nativeFrames.put(item, nativeSideFrame(frame, frames.get(center.id)));
        }
        if (center.pane != null) {
            touchedPane = center;
            center.pane.bringToFront();
        } else {
            touchedPane = null;
            nativeFrames.put(center, frames.get(center.id));
        }
        updatePaneFocus();
        DarkPhoneService.carouselChanged(this);
        int revision = ++carouselRevision;
        Bridge.placeCarousel(this, nativeFrames, center.pane == null ? center.id : 0, revision, ok -> {
            if (!canPlaceCarousel(revision) || !carouselActive()) return;
            if (!ok) {
                endCarousel();
                android.widget.Toast.makeText(this, "Could not place the open windows.", 0).show();
                return;
            }
            if (center.pane != null) center.pane.focusCarousel();
            // Let Android finish placing native windows before moving them to another display.
            screen.postDelayed(() -> {
                if (!canPlaceCarousel(revision) || !carouselActive()) return;
                for (int id : frames.keySet()) tryCarouselHost(windows.get(id));
            }, 650);
        });
    }

    private void tryCarouselHost(ViewingWindow item) {
        if (android.os.Build.VERSION.SDK_INT < 33 || item == null || item.pane != null
                || !carouselHostAttempts.add(item.id)) return;
        Bridge.windowProtection(item, state -> {
            if (!carouselActive() || !stageVisible || !sessionActive()
                    || windows.get(item.id) != item || !carouselFrames().containsKey(item.id)) {
                carouselHostAttempts.remove(item.id);
                return;
            }
            if (state != WindowProtection.State.CLEAR || item.pane != null) return;
            ContentPane pane = new ContentPane(this, item, WindowLayout.text(this, item.pkg));
            pane.carouselOnly();
            item.pane = pane;
            screen.addView(pane);
            refreshCarousel(false);
        });
    }

    void carouselHostFinished() {
        if (carouselActive() && stageVisible) refreshCarousel(false);
    }

    void carouselBack() {
        ViewingWindow center = windows.get(workspacePinned() ? workspaceFocus : carouselTask);
        if (center != null) Bridge.windowAction(this, "back", center, null, ok -> {});
    }

    void endCarousel() { endCarousel(null, null); }

    void endCarousel(ViewingWindow target, Runnable ready) {
        if (!carouselActive()) {
            if (ready != null) ready.run();
            return;
        }
        boolean waitForTarget = target != null && target.pane != null && target.pane.isCarouselOnly();
        stopWorkspace(false);
        carouselTask = -1;
        soloCarousel = false;
        carouselHostAttempts.clear();
        int revision = ++carouselRevision;
        java.util.Map<ViewingWindow, Rect> nativeFrames = new java.util.LinkedHashMap<>();
        for (ViewingWindow item : windows.values()) {
            if (item.minimized) continue;
            if (item.pane == null) nativeFrames.put(item, new Rect(item.bounds));
            else if (item.pane.isCarouselOnly()) {
                item.pane.returnThen(() -> restoreCarouselWindow(item, revision, item == target ? ready : null));
            }
            else item.pane.endPresentation();
        }
        updatePaneFocus();
        DarkPhoneService.carouselChanged(this);
        int focus = target != null && nativeFrames.containsKey(target) ? target.id : 0;
        Bridge.placeCarousel(this, nativeFrames, focus, revision, ok -> {
            if (!waitForTarget) finishCarouselExit(revision, ok, ready);
        });
    }

    private void restoreCarouselWindow(ViewingWindow item, int revision, Runnable ready) {
        if (!canPlaceCarousel(revision) || carouselActive() || returningToPhone()
                || windows.get(item.id) != item || item.minimized) return;
        Bridge.placeCarousel(this, java.util.Collections.singletonMap(item, new Rect(item.bounds)),
                ready == null ? 0 : item.id, revision, ok -> {
                    if (!ok || !canPlaceCarousel(revision)) {
                        finishCarouselExit(revision, false, ready);
                        return;
                    }
                    Bridge.changeText(this, item);
                    if (ready != null) Bridge.windowAction(this, "inspect", item, null,
                            confirmed -> finishCarouselExit(revision, confirmed, ready));
                });
    }

    private void finishCarouselExit(int revision, boolean restored, Runnable ready) {
        if (ready == null || !canPlaceCarousel(revision) || carouselActive() || !sessionActive()
                || returningToPhone()) return;
        if (restored) ready.run();
        else workspaceMessage("The window could not return to its old layout. Tap it to try again.");
    }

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
        if (workspacePinned() && workspaceFocus != pane.item.id) {
            workspaceFocus = pane.item.id;
            pane.focusCarousel();
        }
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
        boolean keepNativeInFront = selected && (chromePane || (curvedPane && nativeWindow)
                || (carouselActive() && nativeWindow && hasContentPane()));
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
        if (carouselActive()) { refreshCarousel(false); return; }
        if (!sessionActive() || !stageVisible || windows.get(hosted.id) != hosted || hosted.minimized) return;
        for (ViewingWindow window : windows.values()) {
            if (window.pane == null && !window.minimized && !Rect.intersects(hosted.bounds, window.bounds))
                Bridge.raiseNativeNeighbor(this, window);
        }
    }

    void contentClosed(ViewingWindow item) {
        if (windows.get(item.id) != item) return;
        windows.remove(item.id);
        if (carouselActive()) { refreshCarousel(false); return; }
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
        if (carouselActive()) { refreshCarousel(false); return; }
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
            if (r-l != or-ol || b-t != ob-ot) {
                sizePicker();
                refreshCarousel(false);
            }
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
        else if (carouselActive()) carouselBack();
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
        endCarousel();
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
        if (carouselActive()) return true;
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
                && !opening && !arranging && !hasContentPane() && !carouselActive();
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
        if (carouselActive()) refreshCarousel(false);
        screen.postDelayed(() -> Bridge.resumeKeyboard(this), 500);
    }

    @Override protected void onStop() {
        stageVisible = false;
        if (workspacePrompt != null) workspacePrompt.dismiss();
        stopWorkspace(false);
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
        stopWorkspace(false);
        carouselRevision++;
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
        stopWorkspace(false);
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
