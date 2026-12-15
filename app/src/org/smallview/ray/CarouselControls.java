package org.smallview.ray;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class CarouselControls {
    private final Context context;
    private final WindowManager windows;
    private final WindowTools tools;
    private final List<View> overlays = new ArrayList<>();
    private MovieWindow owner;
    private Map<Integer, Rect> shown;
    private boolean pinned, canPin, moving;

    CarouselControls(Context context, WindowManager windows, WindowTools tools) {
        this.context = context;
        this.windows = windows;
        this.tools = tools;
    }

    void show(MovieWindow stage) {
        if (stage == null || !stage.carouselActive() || stage.showingWorkspacePrompt()) { clear(); return; }
        Map<Integer, Rect> slots = stage.carouselFrames();
        if (stage == owner && slots.equals(shown) && pinned == stage.workspacePinned()
                && canPin == stage.canPinWorkspace() && moving == stage.movingWorkspace()) return;
        clear();
        owner = stage;
        shown = slots;
        pinned = stage.workspacePinned();
        canPin = stage.canPinWorkspace();
        moving = stage.movingWorkspace();
        boolean sides = stage.workspaceHasSides();
        int[] origin = stage.screenOrigin();
        int width = stage.canvasWidth(), height = stage.canvasHeight();
        Rect center = null;
        for (Map.Entry<Integer, Rect> slot : slots.entrySet()) {
            if (stage.carouselCenter(stage.windowById(slot.getKey()))) center = slot.getValue();
        }
        if (center == null) return;
        int bottom = origin[1] + Math.round(height * .875f);
        if (!pinned && sides) addWindowPads(stage, slots, origin, width, height, center, bottom);
        LinearLayout menu = new LinearLayout(context);
        menu.setBackgroundResource(R.drawable.home_card);
        if (pinned) button(menu, "Recenter", "Recenter the pinned workspace", stage::recenterWorkspace);
        else if (sides) button(menu, "‹", "Previous app", () -> stage.stepCarousel(-1));
        button(menu, "Back", "Back in the active app", stage::carouselBack);
        if (pinned) {
            if (stage.workspaceWide()) {
                button(menu, moving ? "Done" : "Move", moving ? "Finish moving windows" : "Move windows",
                        stage::toggleWorkspaceMove);
            }
            button(menu, "Unpin", "Return to the window switcher", stage::unpinWorkspace);
        }
        else {
            button(menu, "Exit", "Exit window switcher", stage::endCarousel);
            if (canPin) {
                button(menu, "Pin", "Pin the open live apps", stage::pinWorkspace);
                button(menu, "Wide view", "Wide view", stage::showWidePrompt);
            }
            if (sides) button(menu, "›", "Next app", () -> stage.stepCarousel(1));
        }
        int menuWidth = Math.min(width, dp(!pinned && canPin ? 400 : stage.workspaceWide() ? 320 : 270));
        int menuHeight = Math.min(dp(44), Math.max(1, origin[1] + height - bottom - dp(2)));
        int left = origin[0] + (width - menuWidth) / 2;
        add(menu, new Rect(left, bottom, left + menuWidth, bottom + menuHeight));
    }

    private void addWindowPads(MovieWindow stage, Map<Integer, Rect> slots, int[] origin,
            int width, int height, Rect center, int bottom) {
        addPad(new Rect(origin[0], origin[1], center.left, bottom), -1);
        addPad(new Rect(center.right, origin[1], origin[0] + width, bottom), -1);
        for (Map.Entry<Integer, Rect> slot : slots.entrySet()) {
            ViewingWindow item = stage.windowById(slot.getKey());
            if (item == null || stage.carouselCenter(item)) continue;
            Rect target = new Rect(slot.getValue());
            target.inset(0, -Math.round(height * .07f));
            if (target.centerX() < center.centerX()) {
                target.left = Math.max(origin[0], target.left);
                target.right = Math.min(center.left, target.right);
            } else {
                target.left = Math.max(center.right, target.left);
                target.right = Math.min(origin[0] + width, target.right);
            }
            addPad(target, item.id);
        }
    }

    private void addPad(Rect frame, int task) {
        View pad = new View(context);
        MovieWindow stage = owner;
        if (task >= 0) {
            ViewingWindow app = stage.windowById(task);
            String name = app.pkg;
            try {
                android.content.pm.PackageManager pm = context.getPackageManager();
                name = pm.getApplicationLabel(pm.getApplicationInfo(app.pkg, 0)).toString();
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
            pad.setContentDescription("Bring " + name + " to the middle");
            pad.setOnClickListener(v -> stage.selectCarousel(task));
        } else {
            pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        pad.setOnTouchListener(new View.OnTouchListener() {
            private float x, y;
            private boolean multiple;
            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = event.getRawX();
                        y = event.getRawY();
                        multiple = false;
                        return true;
                    case MotionEvent.ACTION_POINTER_DOWN:
                        multiple = true;
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (multiple || owner != stage) return true;
                        float dx = event.getRawX() - x, dy = event.getRawY() - y;
                        int direction = CarouselLayout.swipe(dx, dy, dp(24));
                        if (direction != 0) stage.stepCarousel(direction);
                        else if (task >= 0 && Math.hypot(dx, dy) < dp(16)) view.performClick();
                        return true;
                    default:
                        return true;
                }
            }
        });
        add(pad, frame);
    }

    private void button(LinearLayout row, String text, String label, Runnable action) {
        Button button = new Button(context);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(0, 0, 0, 0);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setTextColor(context.getColor(R.color.home_text));
        button.setText(text);
        button.setContentDescription(label);
        button.setOnClickListener(v -> action.run());
        row.addView(button, new LinearLayout.LayoutParams(0, -1, 1f));
    }

    private void add(View view, Rect frame) {
        if (frame.isEmpty()) return;
        WindowManager.LayoutParams p = tools.params(frame.width(), frame.height());
        p.x = frame.left;
        p.y = frame.top;
        p.setTitle("Glasses Desk window switcher");
        windows.addView(view, p);
        overlays.add(view);
    }

    private int dp(int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    void clear() {
        for (View view : overlays) if (view.getParent() != null) windows.removeView(view);
        overlays.clear();
        owner = null;
        shown = null;
    }
}
