package org.smallview.ray;

import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

/** The one-pixel listener receives outside taps without taking them away from the app. */
final class WindowTools {
    private static final long IDLE_MS = 4000;
    private final DarkPhoneService service;
    private final WindowManager wm;
    private final CarouselControls carousel;
    private final Handler handler = new Handler(android.os.Looper.getMainLooper());
    private final Runnable hide = this::hideBar;
    private MovieWindow stage;
    private View listener;
    private LinearLayout bar;
    private WindowManager.LayoutParams layout;
    private ViewingWindow target;
    private boolean reading, dragging, pressingBar, pendingOpenTouch;
    private boolean paneTouched;
    private int touchCount;
    private long touched;
    private final Rect dragStart = new Rect(), dragBox = new Rect();
    private float downX, downY;
    private boolean moved;
    private FrameLayout editor, drawer;
    private ArrangePad pad;
    private WindowMotion motion;

    WindowTools(DarkPhoneService service) {
        this.service = service;
        wm = service.getSystemService(WindowManager.class);
        carousel = new CarouselControls(service, wm, this);
    }

    void bind(MovieWindow owner) {
        if (owner == stage) return;
        clear();
        if (owner == null) return;
        View sensor = new View(service);
        sensor.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sensor.setOnTouchListener((v,e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE && !dragging) touch();
            return false;
        });
        WindowManager.LayoutParams p = params(1, 1);
        p.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        p.setTitle("Small Screen window touch");
        wm.addView(sensor, p);
        listener = sensor;
        stage = owner;
        carousel.show(owner);
    }

    WindowManager.LayoutParams params(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        p.setFitInsetsTypes(0);
        p.gravity = Gravity.LEFT | Gravity.TOP;
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return p;
    }

    private void touch() {
        MovieWindow owner = stage;
        if (owner != null && owner.carouselActive()) return;
        if (editor != null || drawer != null) return;
        if (owner == null || (!owner.openingWindow() && !owner.hasViewingWindows())) { hideBar(); return; }
        pendingOpenTouch = owner.openingWindow();
        touched = SystemClock.uptimeMillis();
        paneTouched = false;
        touchCount++;
        handler.removeCallbacks(hide);
        if (owner.hasViewingWindows()) readFocus(owner);
    }

    void touchPane(ViewingWindow item) {
        if (editor != null || drawer != null || stage == null) return;
        if (stage.carouselActive() && (!stage.workspacePinned() || stage.movingWorkspace())) return;
        touched = SystemClock.uptimeMillis();
        paneTouched = true;
        touchCount++;
        if (target != item || bar == null) show(item);
        handler.removeCallbacks(hide);
        handler.postDelayed(hide,IDLE_MS);
    }

    void windowReady(MovieWindow owner) {
        if (!pendingOpenTouch || stage != owner) return;
        pendingOpenTouch = false;
        if (SystemClock.uptimeMillis() - touched < IDLE_MS) {
            touchCount++;
            readFocus(owner);
        }
    }

    private void readFocus(MovieWindow owner) {
        if (reading) return;
        int count = touchCount;
        reading = true;
        Bridge.focusedTask(owner, item -> {
            reading = false;
            if (owner != stage || !owner.hasViewingWindows() || owner.carouselActive()
                    || dragging || pressingBar || editor != null || drawer != null) return;
            if (count != touchCount) {
                if (!paneTouched) readFocus(owner);
                return;
            }
            long remaining = touched + IDLE_MS - SystemClock.uptimeMillis();
            if (item == null || item.minimized || remaining <= 0) {
                if (!Bridge.connected()) service.reconnectAfterWake();
                if (!pendingOpenTouch || remaining <= 0) hideBar();
                return;
            }
            pendingOpenTouch = false;
            if (target != item) show(item);
            handler.removeCallbacks(hide);
            handler.postDelayed(hide, remaining);
            watchRelease(item, count, false);
        });
    }

    private void watchRelease(ViewingWindow item, int count, boolean wasHeld) {
        if (target != item || count != touchCount || dragging || pressingBar || editor != null || drawer != null) return;
        Bridge.touchingWindow(item, held -> {
            if (target != item || count != touchCount || dragging || pressingBar || editor != null || drawer != null) return;
            if (held || wasHeld) {
                handler.removeCallbacks(hide);
                handler.postDelayed(hide, IDLE_MS);
            }
            if (held) handler.postDelayed(() -> watchRelease(item, count, true), 100);
        });
    }

    private void show(ViewingWindow item) {
        hideBar();
        boolean pinned = stage.workspacePinned();
        Rect shown = pinned ? pinnedBounds(item) : item.bounds;
        if (shown == null) return;
        target = item;
        dragBox.set(item.bounds);
        bar = new LinearLayout(service) {
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    pressingBar = true;
                    handler.removeCallbacks(hide);
                }
                boolean handled = super.dispatchTouchEvent(event);
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    pressingBar = false;
                    if (bar == this && editor == null) {
                        handler.removeCallbacks(hide);
                        handler.postDelayed(hide, IDLE_MS);
                    }
                }
                return handled;
            }
        };
        bar.setGravity(Gravity.CENTER);
        bar.setBackgroundResource(R.drawable.home_card);
        View move = icon(bar, R.drawable.window_move, "Move / resize", false, this::editWindow);
        if (!pinned) move.setOnTouchListener((v,e) -> drag(e, v));
        icon(bar, R.drawable.window_add, "Add app", false, () -> afterMove(() -> openDrawer(item)));
        icon(bar, R.drawable.window_hide, "Hide", false, () -> action(false));
        icon(bar, R.drawable.window_close, "Close", false, () -> action(true));
        icon(bar, R.drawable.window_back, "Back", false, () -> {
            MovieWindow owner = stage;
            ViewingWindow app = target;
            if (app == null) return;
            hideBar();
            Bridge.windowAction(owner, "back", app, null, ok -> {
                if (stage == owner && !ok)
                    android.widget.Toast.makeText(service, "Tap the app first, then tap Back.", 0).show();
            });
        });
        if (stage.canStartCarousel())
            icon(bar, R.drawable.window_carousel, "Switch windows", false, () -> {
                MovieWindow owner = stage;
                afterMove(() -> {
                    if (owner.workspacePinned()) owner.unpinWorkspace();
                    else owner.startCarousel(item);
                });
            });
        if (pinned || stage.canPinFrom(item))
            icon(bar, R.drawable.window_pin, pinned ? "Return to original window layout" : "Pin open windows",
                    pinned, () -> {
                MovieWindow owner = stage;
                afterMove(() -> {
                    if (owner.workspacePinned()) owner.endCarousel();
                    else owner.pinFrom(item);
                });
            });
        layout = params(1, dp(42));
        layout.setTitle(CurveScene.CONTROLS_TITLE);
        if (pinned) placePinned(shown);
        else place(shown);
        wm.addView(bar, layout);
        LinearLayout toolbar = bar;
        toolbar.getViewTreeObserver().addOnPreDrawListener(() -> {
            if (stage != null && bar == toolbar) {
                int[] position = new int[2];
                toolbar.getLocationOnScreen(position);
                CurveService.controlsChanged(stage,new CurveScene.Pane(position[0],position[1],
                        position[0]+toolbar.getWidth(),position[1]+toolbar.getHeight(),0));
            }
            return true;
        });
        if (!pinned) startMotion();
    }

    private void editWindow() {
        MovieWindow owner = stage;
        ViewingWindow item = target;
        if (!owner.workspacePinned()) {
            handler.post(this::openEditor);
            return;
        }
        afterMove(() -> owner.endCarousel(item, () -> {
            if (stage != owner || target != null || drawer != null || owner.carouselActive()
                    || owner.windowById(item.id) != item || item.minimized) return;
            target = item;
            dragBox.set(item.bounds);
            openEditor();
        }));
    }

    private void openDrawer(ViewingWindow previous) {
        MovieWindow owner = stage;
        if (drawer != null || owner == null) return;
        drawer = new FrameLayout(service);
        drawer.setBackgroundColor(android.graphics.Color.BLACK);
        AppPicker apps = new AppPicker(owner, component -> {
            closeDrawer();
            if (component.getPackageName().equals(previous.pkg)) owner.selectFromDrawer(component, previous);
            else owner.endCarousel(previous, () -> owner.selectFromDrawer(component, previous));
        }, () -> {
            closeDrawer();
            owner.endCarousel(previous, owner::drawerSizes);
        });
        apps.updateHidden(owner.hiddenApps());
        Rect box = owner.defaultWindow();
        drawer.addView(apps, new FrameLayout.LayoutParams(box.width(), box.height(), Gravity.CENTER));
        drawer.setOnTouchListener((v, event) -> apps.onPad(event));
        WindowManager.LayoutParams p = params(-1, -1);
        p.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        p.setTitle("Small Screen app drawer");
        wm.addView(drawer, p);
        drawer.setFocusableInTouchMode(true);
        drawer.requestFocus();
        drawer.setOnKeyListener((v, key, event) -> {
            if (key != android.view.KeyEvent.KEYCODE_BACK) return apps.dispatchKeyEvent(event);
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) closeDrawer();
            return true;
        });
    }

    private void closeDrawer() {
        remove(drawer);
        drawer = null;
    }

    private void action(boolean close) {
        MovieWindow owner = stage;
        ViewingWindow item = target;
        if (item != null && owner != null) afterMove(() ->
                owner.endCarousel(item, () -> owner.dismissWindow(item, close)));
    }

    private void afterMove(Runnable action) {
        MovieWindow owner = stage;
        WindowMotion active = motion;
        hideBar();
        Runnable apply = () -> { if (stage == owner && owner.sessionActive()) action.run(); };
        if (active == null) apply.run();
        else active.whenFinished(apply);
    }

    private Button button(LinearLayout row, String label, Runnable action) {
        Button button = new Button(service, null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setSingleLine();
        button.setPadding(0,0,0,0);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setContentDescription(label);
        button.setTextColor(service.getColor(R.color.home_text));
        if (action != null) button.setOnClickListener(v -> action.run());
        row.addView(button, new LinearLayout.LayoutParams(0,-1,1f));
        return button;
    }

    private View icon(LinearLayout row, int resource, String label, boolean selected, Runnable action) {
        android.widget.ImageButton button = new android.widget.ImageButton(service);
        button.setImageResource(resource);
        button.setScaleType(row == bar ? android.widget.ImageView.ScaleType.CENTER_INSIDE
                : android.widget.ImageView.ScaleType.CENTER);
        button.setImageTintList(android.content.res.ColorStateList.valueOf(
                service.getColor(selected ? R.color.home_panel : R.color.home_text)));
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setCornerRadius(dp(22));
        background.setColor(selected ? service.getColor(R.color.home_accent) : android.graphics.Color.TRANSPARENT);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x55CABAFF),background,null));
        button.setContentDescription(label);
        button.setTooltipText(label);
        button.setSelected(selected);
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0,-1,1);
        cell.setMargins(dp(2),dp(2),dp(2),dp(2));
        row.addView(button,cell);
        return button;
    }

    private void place(Rect box) {
        int canvasWidth = stage.canvasWidth();
        int left = Math.max(0, Math.min(box.left, canvasWidth - 1));
        int right = Math.min(box.right, canvasWidth);
        int visibleWidth = Math.max(1, right - left);
        layout.y = Math.max(0, box.top - layout.height);
        int clearEdge = Math.min(layout.height, Math.max(0, (visibleWidth - bar.getChildCount() * dp(48)) / 2));
        int width = layout.y + layout.height > box.top ? visibleWidth - 2 * clearEdge : visibleWidth;
        layout.width = Math.min(width, dp(408));
        layout.x = left + (visibleWidth - layout.width) / 2;
        CurveService.controlsChanged(stage,new CurveScene.Pane(layout.x,layout.y,
                layout.x+layout.width,layout.y+layout.height,0));
    }

    private Rect pinnedBounds(ViewingWindow item) {
        Rect bounds = new Rect();
        if (item.pane == null || item.pane.getAlpha() == 0f || !item.pane.getGlobalVisibleRect(bounds)) return null;
        int[] rootLocation = new int[2];
        item.pane.getRootView().getLocationOnScreen(rootLocation);
        bounds.offset(rootLocation[0], rootLocation[1]);
        return bounds;
    }

    private void placePinned(Rect box) {
        int[] origin = stage.screenOrigin();
        layout.width = Math.min(stage.canvasWidth(), dp(408));
        layout.x = Math.max(origin[0],
                Math.min(origin[0] + stage.canvasWidth() - layout.width, box.centerX() - layout.width / 2));
        layout.y = Math.max(origin[1], box.top - layout.height);
    }

    void roomFrameChanged(MovieWindow owner) {
        if (stage != owner || bar == null || target == null || pressingBar || !owner.workspacePinned()) return;
        Rect box = pinnedBounds(target);
        if (box == null) {
            hideBar();
            return;
        }
        int x = layout.x, y = layout.y;
        placePinned(box);
        if (Math.abs(x - layout.x) >= dp(6) || Math.abs(y - layout.y) >= dp(6)) {
            wm.updateViewLayout(bar, layout);
        } else {
            layout.x = x;
            layout.y = y;
        }
    }

    private WindowShape shape() {
        return new WindowShape(stage.canvasWidth(), stage.canvasHeight(), dp(96), dp(60));
    }

    private void startMotion() {
        if (motion != null) return;
        motion = new WindowMotion(stage, target, this::measured, (ended, ok) -> {
            if (motion != ended) return;
            motion = null;
            if (!ok) {
                hideBar();
                android.widget.Toast.makeText(service, "Window layout stopped. Tap the app to try again.", 0).show();
            }
        });
        WindowMotion previous = stage.motion;
        stage.motion = motion;
        if (previous == null) motion.start();
        else previous.whenFinished(motion::start);
    }

    private void measured(WindowMotion source, Rect request, Rect actual) {
        if (motion != source) return;
        if (pad != null) pad.measured(request, actual);
        else if (bar != null && request.equals(dragBox)) {
            dragBox.set(actual);
            place(actual);
            wm.updateViewLayout(bar, layout);
        }
    }

    private void openEditor() {
        if (editor != null || target == null || stage == null) return;
        handler.removeCallbacks(hide);
        startMotion();
        remove(bar);
        bar = null;
        CurveService.controlsChanged(stage,null);
        stage.curveEditor = true;
        editor = new FrameLayout(service) {
            private boolean handleGesture;

            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN)
                    handleGesture = pad != null && pad.onHandle(event.getX(), event.getY());
                if (!handleGesture || pad == null) return super.dispatchTouchEvent(event);
                // Keep a resize handle usable even when the settings row covers its edge.
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) handleGesture = false;
                return pad.dispatchTouchEvent(event);
            }
        };
        pad = new ArrangePad(service, dragBox, shape(), motion::update);
        editor.addView(pad, new FrameLayout.LayoutParams(-1,-1));
        LinearLayout actions = new LinearLayout(service);
        actions.setBackgroundResource(R.drawable.home_card);
        icon(actions, R.drawable.snap_left, "Left half", false, () -> pad.half(false));
        icon(actions, R.drawable.snap_right, "Right half", false, () -> pad.half(true));
        if (target.pane != null) {
            ContentPane pane = target.pane;
            button(actions,"Normal view",() -> afterMove(() -> pane.normalView(
                    () -> Bridge.changeText(pane.owner,pane.item))));
        }
        icon(actions, R.drawable.window_done, "Done", false, this::hideBar);
        FrameLayout.LayoutParams buttons = new FrameLayout.LayoutParams(
                Math.min(stage.canvasWidth(), dp(target.pane == null ? 240 : 354)), dp(52), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        buttons.topMargin = dp(4);
        editor.addView(actions, buttons);
        LinearLayout settings = new LinearLayout(service);
        settings.setGravity(Gravity.CENTER);
        settings.setBackgroundResource(R.drawable.home_card);
        TextView text = new TextView(service);
        text.setTextColor(service.getColor(R.color.home_text));
        text.setTextSize(12);
        int saved = WindowLayout.text(service, target.pkg);
        text.setMinWidth((int)Math.ceil(text.getPaint().measureText(sizeLabel(150))));
        text.setText(sizeLabel(saved));
        settings.addView(text);
        android.widget.SeekBar slider = new android.widget.SeekBar(service);
        slider.setContentDescription("Text size for this app");
        slider.setTooltipText("Text changes may wait for a video to stop.");
        slider.setMax(110);
        slider.setProgress(saved - 40);
        settings.addView(slider, new LinearLayout.LayoutParams(dp(110), -1));
        slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            private boolean tracking;

            public void onStartTrackingTouch(android.widget.SeekBar bar) { tracking = true; }

            public void onProgressChanged(android.widget.SeekBar bar, int value, boolean user) {
                if (!user || target == null) return;
                int percent = value + 40;
                text.setText(sizeLabel(percent));
                if (tracking) return;
                WindowLayout.text(service, target.pkg, percent);
                handler.removeCallbacks(applyText);
                handler.postDelayed(applyText, 220);
            }

            public void onStopTrackingTouch(android.widget.SeekBar bar) {
                tracking = false;
                if (target != null) {
                    WindowLayout.text(service, target.pkg, bar.getProgress() + 40);
                    handler.removeCallbacks(applyText);
                    applyText.run();
                }
            }
        });
        button(settings, "Reset position", () -> {
            pad.reset(stage.defaultWindow());
            motion.reset();
        });
        FrameLayout.LayoutParams settingsBox = new FrameLayout.LayoutParams(
                Math.min(stage.canvasWidth(), dp(292)), dp(40), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        settingsBox.bottomMargin = dp(4);
        settings.setPadding(dp(10),0,dp(4),0);
        boolean chrome = "com.android.chrome".equals(target.pkg)
                && !ChromeZoom.usesWindowSize(target.pkg,android.os.Build.VERSION.SDK_INT);
        if (chrome) {
            settingsBox.width = Math.min(stage.canvasWidth(), dp(382));
            button(settings, "Page zoom", () -> {
                MovieWindow owner = stage;
                ViewingWindow app = target;
                hideBar();
                Bridge.windowAction(owner, "chromeMenu", app, null, ok -> {
                    if (!ok) android.widget.Toast.makeText(service,
                            "Open Chrome’s menu, then Zoom or Settings and Accessibility.",
                            android.widget.Toast.LENGTH_LONG).show();
                });
            });
        }
        editor.addView(settings, settingsBox);
        if (CurveService.supported()) {
            LinearLayout curves = new LinearLayout(service);
            curves.setBackgroundResource(R.drawable.home_card);
            for (int side : new int[]{-1, 0, 1}) {
                final int direction = side;
                String label = side < 0 ? "Curve left" : side > 0 ? "Curve right" : "Flat";
                boolean chosen = CurveService.setting(service,target.pkg) == side;
                int image = side < 0 ? R.drawable.curve_left : side > 0 ? R.drawable.curve_right : R.drawable.curve_flat;
                icon(curves,image,label,chosen,() -> {
                    MovieWindow owner = stage;
                    ViewingWindow app = target;
                    afterMove(() -> CurveService.choose(service,owner,app,direction));
                });
            }
            FrameLayout.LayoutParams row = new FrameLayout.LayoutParams(Math.min(stage.canvasWidth(),dp(190)),dp(52),
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            row.bottomMargin = dp(47);
            editor.addView(curves,row);
        } else {
            TextView hint = new TextView(service);
            hint.setText("Drag to move  ·  Pinch to resize  ·  Pull an edge to change shape");
            hint.setTextColor(service.getColor(R.color.home_text));
            hint.setTextSize(12);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(dp(12),dp(4),dp(12),dp(4));
            hint.setBackgroundResource(R.drawable.home_card);
            FrameLayout.LayoutParams footer = new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            footer.bottomMargin = dp(47);
            editor.addView(hint, footer);
        }
        WindowManager.LayoutParams lp = params(-1,-1);
        lp.setTitle("Small Screen arrange window");
        wm.addView(editor, lp);
        followAppFrame(pad, target);

    }

    private String sizeLabel(int percent) {
        return "Text " + percent + "%";
    }

    private final Runnable applyText = () -> {
        if (stage == null || target == null) return;
        MovieWindow owner = stage;
        ViewingWindow app = target;
        int percent = WindowLayout.text(owner,app.pkg);
        boolean chrome = ChromeZoom.usesWindowSize(app.pkg,android.os.Build.VERSION.SDK_INT);
        if (app.pane != null) {
            owner.contentSize(app,percent);
        } else if (android.os.Build.VERSION.SDK_INT >= 33 && (chrome || CurveService.setting(owner,app.pkg) == 0)) {
            Bridge.windowProtection(app, protection -> {
                if (!owner.sessionActive() || owner.windowById(app.id) != app
                        || WindowLayout.text(owner,app.pkg) != percent) return;
                if (protection == WindowProtection.State.CLEAR) owner.contentSize(app,percent);
                else Bridge.changeText(owner,app);
            });
        } else Bridge.changeText(owner,app);
    };

    private void followAppFrame(ArrangePad activePad, ViewingWindow app) {
        if (pad != activePad || target != app) return;
        if (activePad.fingerDown()) {
            handler.postDelayed(() -> followAppFrame(activePad, app), 120);
            return;
        }
        long snapshot = activePad.revision();
        Bridge.visibleFrame(app, rect -> {
            if (pad != activePad || target != app) return;
            activePad.showFrame(rect, snapshot);
            handler.postDelayed(() -> followAppFrame(activePad, app), 120);
        });
    }

    private boolean drag(MotionEvent e, View grip) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                handler.removeCallbacks(hide);
                dragging = true;
                moved = false;
                grip.requestUnbufferedDispatch(e);
                downX = e.getRawX(); downY = e.getRawY();
                dragStart.set(dragBox);
                startMotion();
                return true;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                float dx = e.getRawX()-downX, dy = e.getRawY()-downY;
                if (Math.hypot(dx,dy) > ViewConfiguration.get(service).getScaledTouchSlop()) moved = true;
                if (moved && motion != null) {
                    stage.curveEditor = true;
                    dragBox.set(shape().drag(dragStart,0,dx,dy));
                    motion.update(dragBox);
                    place(dragBox);
                    wm.updateViewLayout(bar,layout);
                }
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    dragging = false;
                    stage.curveEditor = false;
                    if (!moved) grip.performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (dragging) hideBar();
                return true;
            default: return true;
        }
    }

    private int dp(int value) { return Math.round(value * service.getResources().getDisplayMetrics().density); }
    private void remove(View v) {
        if (v != null && v.isAttachedToWindow()) {
            try { wm.removeViewImmediate(v); } catch (IllegalArgumentException removed) {}
        }
    }

    void hideFor(ViewingWindow item) { if (item == target) hideBar(); }

    void carouselChanged(MovieWindow owner) {
        if (stage != owner) return;
        if (owner.carouselActive() && bar != null) hideBar();
        carousel.show(owner);
    }

    void hideBar() {
        if (handler.hasCallbacks(applyText)) {
            handler.removeCallbacks(applyText);
            applyText.run();
        }
        pendingOpenTouch = false;
        handler.removeCallbacks(hide);
        dragging = false;
        pressingBar = false;
        if (motion != null) { motion.finish(); motion = null; }
        if (stage != null) {
            stage.curveEditor = false;
            CurveService.controlsChanged(stage,null);
        }
        remove(editor);
        editor = null;
        pad = null;
        remove(bar);
        bar = null;
        target = null;
    }

    void clear() {
        carousel.clear();
        closeDrawer();
        hideBar();
        remove(listener);
        listener = null;
        stage = null;
    }
}
