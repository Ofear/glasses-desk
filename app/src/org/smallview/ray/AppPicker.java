package org.smallview.ray;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

final class AppPicker extends FrameLayout {
    private static final int ALL = 0, RECENT = 1, SIZE = 2, EXIT = 3, PREVIOUS = 4, NEXT = 5;
    private static final int WHITE = Color.WHITE;
    private static final String[] MENU = {"All apps", "Recent apps", "Size", "Exit glasses home"};
    private final Activity activity;
    private final Consumer<ComponentName> onChoose;
    private final Runnable onSizes;
    private final SharedPreferences prefs;
    private final List<Entry> entries = new ArrayList<>();
    private final List<View> rings = new ArrayList<>();
    private final View[] tools = new View[MENU.length];
    private List<Entry> installed = new ArrayList<>();
    private PickerPage layout = new PickerPage(1, 1);
    private static final int HIDDEN = 6;
    private TextView shelf;
    private Set<String> hidden = java.util.Collections.emptySet();
    private int tab, selected, generation;

    void updateHidden(Set<String> packages) {
        hidden = packages;
        if (hidden.isEmpty()) {
            if (tab == HIDDEN) tab = ALL;
            if (menuFocus == HIDDEN) menuFocus = ALL;
        }
        filterApps();
    }
    private int menuFocus = -1;
    private float downX, downY, previousX, previousY;
    private boolean tracking, dragged, loaded;
    private float swipeX, swipeY;
    private int textPercent;
    private String notice = "";

    AppPicker(Activity activity, Consumer<ComponentName> onChoose, Runnable onSizes) {
        super(activity);
        this.activity = activity;
        this.onChoose = onChoose;
        this.onSizes = onSizes;
        prefs = activity.getSharedPreferences("picker", Context.MODE_PRIVATE);
        textPercent = Session.prefs(activity).getInt("contentPercent", 65);
        setBackgroundColor(Color.BLACK);
        setFocusableInTouchMode(true);
        requestFocus();
        refresh();
    }

    void refresh() {
        Context app = activity.getApplicationContext();
        int load = ++generation;
        new Thread(() -> {
            List<Entry> available = findApps(app);
            activity.runOnUiThread(() -> {
                if (load != generation || activity.isFinishing() || activity.isDestroyed()) return;
                installed = available;
                loaded = true;
                filterApps();
            });
        }, "app-picker").start();
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (changed == this && visibility == VISIBLE && activity != null) refresh();
    }

    void recordOpened(ComponentName component) {
        String saved = prefs.getString("recent", "");
        prefs.edit().putString("recent", RecentApps.opened(saved, component.getPackageName())).apply();
        selected = 0;
        filterApps();
    }

    private void filterApps() {
        Map<String, Entry> available = new LinkedHashMap<>();
        for (Entry entry : installed) available.put(entry.component.getPackageName(), entry);
        entries.clear();
        for (String name : tab == HIDDEN ? hidden : RecentApps.read(prefs.getString("recent", ""))) {
            Entry entry = available.remove(name);
            if (entry != null) entries.add(entry);
        }
        if (tab == ALL) entries.addAll(available.values());
        selected = Math.min(selected, Math.max(0, entries.size() - 1));
        drawPage();
    }

    private static List<Entry> findApps(Context app) {
        PackageManager pm = app.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<Entry> apps = new ArrayList<>();
        Set<String> packages = new HashSet<>();
        for (ResolveInfo info : pm.queryIntentActivities(launcher, 0)) {
            ActivityInfo item = info.activityInfo;
            if (item == null || !item.exported || !item.enabled || app.getPackageName().equals(item.packageName)
                    || !packages.add(item.packageName)) continue;
            apps.add(new Entry(info, info.loadLabel(pm).toString()));
        }
        Collator order = Collator.getInstance();
        apps.sort((a, b) -> order.compare(a.label, b.label));
        return apps;
    }

    void showMessage(String text) {
        notice = text;
        drawPage();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layout = new PickerPage(toDp(w), toDp(h));
        post(this::drawPage);
    }

    private int page() { return selected / layout.capacity; }
    private int pageCount() { return Math.max(1, (entries.size() + layout.capacity - 1) / layout.capacity); }

    private void drawPage() {
        int w = getWidth(), h = getHeight();
        if (w <= 1 || h <= 1) return;
        removeAllViews();
        rings.clear();
        shelf = null;
        int pad = Math.min(dp(12), w / 40);
        int button = Math.min(dp(43), Math.min(Math.max(dp(22), w / 10), h / MENU.length - dp(2)));
        int railWidth = button + 2 * dp(3);
        int railHeight = button * MENU.length + 2 * dp(3);
        int railLeft = Math.max(pad, Math.round(w * .09f - railWidth / 2f));
        drawMenu(railLeft, (h - railHeight) / 2, railWidth, railHeight, button);

        int left = railLeft + railWidth + pad;
        int right = w - Math.max(pad, w / 32);
        int footer = pageCount() > 1 ? dp(PickerPage.pagerHeight(toDp(h))) : pad;
        int top = pad;
        if (!notice.isEmpty()) {
            int height = Math.min(dp(46), h / 4);
            TextView status = label(notice, 12);
            status.setMaxLines(2);
            status.setEllipsize(TextUtils.TruncateAt.END);
            status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            place(status, left, 0, right - left, height);
            top = height;
        }
        if (notice.isEmpty() && (toDp(h) >= 205 || !hidden.isEmpty())) {
            int headingHeight = Math.min(dp(32), Math.max(dp(18), h / 5));
            TextView heading = label(tab == HIDDEN ? "Hidden windows" : tab == RECENT ? "Recent apps" : "All apps", 19);
            heading.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            heading.setAccessibilityHeading(true);
            int hiddenWidth = hidden.isEmpty() ? 0 : Math.min(dp(142), right-left);
            if (!hidden.isEmpty()) {
                String title = tab == HIDDEN ? "All apps" : "Hidden windows (" + hidden.size() + ")";
                shelf = label(title, 14);
                shelf.setSingleLine();
                shelf.setGravity(Gravity.CENTER);
                shelf.setBackgroundResource(R.drawable.home_pill);
                shelf.setContentDescription(title);
                shelf.setOnClickListener(v -> useMenu(tab == HIDDEN ? ALL : HIDDEN));
                place(shelf, right-hiddenWidth, top, hiddenWidth, headingHeight);
            }
            if (right-left-hiddenWidth > dp(48))
                place(heading, left, top, right-left-hiddenWidth, headingHeight);
            top += headingHeight;
        }
        int first = page() * layout.capacity;
        int pageSize = Math.min(layout.capacity, entries.size() - first);
        if (pageSize == 0) {
            String empty = !loaded ? "Loading apps…" : tab == RECENT ? "No recent apps yet." : "No apps to open.";
            place(label(empty, 14), left, top, right - left, h - top - footer);
        } else {
            float stepX = Math.min((right - left) / (float) layout.columns, dp(164));
            int usedRows = layout.rowOf(pageSize - 1) + 1;
            float stepY = Math.min((h - top - footer) / (float) layout.rows, dp(138));
            int labelHeight = Math.min(dp(23), Math.max(dp(11), (int) (stepY * .24f)));
            float maxDiameter = Math.min(dp(80), Math.min(stepX * .67f, stepY - labelHeight - dp(6)));
            int diameter = Math.max(1, Math.round(maxDiameter * textPercent / 100f));
            float middle = (left + right) / 2f;
            float middleY = (top + h - footer) / 2f;
            for (int row = 0; row < usedRows; row++) {
                int count = layout.count(row, pageSize);
                int y = Math.round(middleY + (row - (usedRows - 1) / 2f) * stepY);
                for (int col = 0; col < count; col++) {
                    int x = Math.round(middle + (col - (count - 1) / 2f) * stepX);
                    addApp(first + layout.start(row) + col, x, y, (int) stepX, diameter, labelHeight);
                }
            }
        }
        if (pageCount() > 1) drawPages(left, right, h, footer);
        highlight();
    }

    private void addApp(int index, int x, int y, int width, int diameter, int labelHeight) {
        Entry entry = entries.get(index);
        FrameLayout tile = new FrameLayout(activity);
        tile.setContentDescription(entry.label);
        tile.setOnClickListener(v -> {
            selected = index;
            menuFocus = -1;
            activate();
        });
        int gap = dp(3);
        int tileHeight = diameter + labelHeight + gap;
        place(tile, x - width / 2, y - tileHeight / 2, width, tileHeight);
        FrameLayout ring = new FrameLayout(activity);
        tile.addView(ring, new LayoutParams(diameter, diameter, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        rings.add(ring);
        if (entry.icon == null) entry.icon = entry.info.loadIcon(activity.getPackageManager());
        ImageView icon = new ImageView(activity);
        icon.setBackground(shape(activity.getColor(R.color.home_panel), 0, diameter));
        icon.setClipToOutline(true);
        icon.setImageDrawable(entry.icon);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int inside = Math.max(1, diameter - 2 * dp(4));
        ring.addView(icon, new LayoutParams(inside, inside, Gravity.CENTER));
        TextView name = label(entry.label, toDp(labelHeight) < 17 ? 10 : 13);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(name, new LayoutParams(-1, labelHeight, Gravity.BOTTOM));
    }

    private void drawMenu(int x, int y, int width, int height, int button) {
        LinearLayout rail = new LinearLayout(activity);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER);
        rail.setBackground(shape(activity.getColor(R.color.home_panel), activity.getColor(R.color.home_line), width / 3));
        place(rail, x, y, width, height);
        for (int i = 0; i < MENU.length; i++) {
            final int index = i;
            Glyph icon = new Glyph(i);
            icon.setContentDescription(MENU[i]);
            icon.setOnClickListener(v -> useMenu(index));
            tools[i] = icon;
            rail.addView(icon, new LinearLayout.LayoutParams(button, button));
        }
    }

    private void drawPages(int left, int right, int h, int height) {
        LinearLayout strip = new LinearLayout(activity);
        strip.setGravity(Gravity.CENTER);
        int arrowWidth = dp(PickerPage.arrowWidth(toDp(right - left)));
        int dotWidth = Math.max(1, Math.min(dp(23), (right - left - 2 * arrowWidth) / 2));
        int room = (right - left - 2 * arrowWidth) / dotWidth;
        int shown = Math.min(pageCount(), Math.max(1, Math.min(7, room)));
        int start = Math.max(0, Math.min(pageCount() - shown, page() - shown / 2));
        addPageArrow(strip, -1, arrowWidth, height);
        for (int i = start; i < start + shown; i++) {
            final int pageNumber = i;
            FrameLayout hit = new FrameLayout(activity);
            hit.setContentDescription("Page " + (i + 1) + " of " + pageCount());
            hit.setOnClickListener(v -> goToPage(pageNumber));
            View dot = new View(activity);
            int diameter = Math.min(dp(i == page() ? 7 : 5), height / 2);
            dot.setBackground(shape(i == page() ? activity.getColor(R.color.home_accent) : 0xff635d76, 0, diameter));
            hit.addView(dot, new LayoutParams(diameter, diameter, Gravity.CENTER));
            strip.addView(hit, new LinearLayout.LayoutParams(dotWidth, height));
        }
        addPageArrow(strip, 1, arrowWidth, height);
        place(strip, left, h - height, right - left, height);
    }

    private void addPageArrow(LinearLayout strip, int direction, int width, int height) {
        Glyph arrow = new Glyph(direction < 0 ? PREVIOUS : NEXT);
        arrow.setContentDescription(direction < 0 ? "Previous page" : "Next page");
        int target = page() + direction;
        arrow.setEnabled(target >= 0 && target < pageCount());
        arrow.setAlpha(arrow.isEnabled() ? 1f : .25f);
        arrow.setOnClickListener(v -> goToPage(target));
        strip.addView(arrow, new LinearLayout.LayoutParams(width, height));
    }

    private void goToPage(int target) {
        if (target < 0 || target >= pageCount()) return;
        selected = target * layout.capacity;
        menuFocus = -1;
        notice = "";
        drawPage();
    }

    private void useMenu(int index) {
        notice = "";
        if (index == EXIT) {
            activity.startActivity(new Intent(activity, MainActivity.class).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            activity.finishAndRemoveTask();
            return;
        }
        if (index == SIZE) {
            onSizes.run();
            return;
        }
        tab = index;
        selected = 0;
        menuFocus = index == HIDDEN ? -1 : index;
        filterApps();
    }

    private void activate() {
        if (menuFocus == HIDDEN) useMenu(tab == HIDDEN ? ALL : HIDDEN);
        else if (menuFocus >= 0) useMenu(menuFocus);
        else if (!entries.isEmpty()) {
            notice = "";
            onChoose.accept(entries.get(selected).component);
        }
    }

    private void move(int dx, int dy) {
        if (menuFocus >= 0 || entries.isEmpty()) {
            if (dx < 0 && page() > 0) { goToPage(page() - 1); return; }
            if (menuFocus == HIDDEN && dy > 0) menuFocus = ALL;
            else if (menuFocus == ALL && dy < 0 && shelf != null) menuFocus = HIDDEN;
            else if (dx > 0 && !entries.isEmpty()) menuFocus = -1;
            else if (menuFocus != HIDDEN) menuFocus = Math.max(0, Math.min(MENU.length - 1, Math.max(0, menuFocus) + dy));
        } else {
            int first = page() * layout.capacity;
            int slot = selected - first;
            int row = layout.rowOf(slot);
            int count = Math.min(entries.size() - first, layout.capacity);
            int start = layout.start(row);
            int end = start + layout.count(row, count) - 1;
            if (dx < 0 && slot == start) menuFocus = tab;
            else if (dx > 0 && slot == end && page() + 1 < pageCount()) { goToPage(page() + 1); return; }
            else if (dy < 0 && row == 0 && shelf != null) menuFocus = HIDDEN;
            else if (dy != 0) selected = first + layout.vertical(slot, dy, count);
            else selected = first + Math.max(start, Math.min(end, slot + dx));
        }
        if (!notice.isEmpty()) { notice = ""; drawPage(); }
        else highlight();
    }

    private void highlight() {
        if (shelf != null) shelf.setBackground(shape(activity.getColor(R.color.home_panel),
                menuFocus == HIDDEN ? WHITE : activity.getColor(R.color.home_line), dp(80)));
        int slot = selected % layout.capacity;
        for (int i = 0; i < rings.size(); i++) {
            rings.get(i).setBackground(menuFocus < 0 && slot == i ? shape(0xff302d3c, activity.getColor(R.color.home_accent), dp(120)) : null);
        }
        for (int i = 0; i < tools.length; i++) {
            View tool = tools[i];
            if (tool == null) continue;
            tool.setSelected(tab == i);
            tool.setBackground(shape(i == tab ? 0xff453957 : 0, i == menuFocus ? WHITE : 0, dp(80)));
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) activate();
            return true;
        }
        int dx = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : key == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int dy = key == KeyEvent.KEYCODE_DPAD_UP ? -1 : key == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        if (dx == 0 && dy == 0) return super.dispatchKeyEvent(event);
        if (event.getAction() == KeyEvent.ACTION_DOWN) move(dx, dy);
        return true;
    }

    public boolean onPad(MotionEvent event) {
        float x = event.getRawX(), y = event.getRawY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = previousX = x;
                downY = previousY = y;
                tracking = true;
                dragged = false;
                return true;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if (!tracking) return false;
                if (Math.hypot(x - downX, y - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) dragged = true;
                float dx = x - previousX, dy = y - previousY;
                int step = dp(32);
                if (Math.max(Math.abs(dx), Math.abs(dy)) >= step) {
                    if (Math.abs(dx) >= Math.abs(dy)) move((int) (dx / step), 0);
                    else move(0, (int) (dy / step));
                    previousX = x;
                    previousY = y;
                }
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    tracking = false;
                    if (!dragged) activate();
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                return true;
            default:
                return tracking;
        }
    }

    void setContentPercent(int value) {
        if (textPercent == value) return;
        textPercent = value;
        drawPage();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            swipeX = event.getX();
            swipeY = event.getY();
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dx = event.getX() - swipeX, dy = event.getY() - swipeY;
            if (Math.max(Math.abs(dx), Math.abs(dy)) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                return true;
            }
        }
        return super.onInterceptTouchEvent(event);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            float dx = event.getX() - swipeX, dy = event.getY() - swipeY;
            float delta = Math.abs(dx) >= Math.abs(dy) ? dx : dy;
            if (Math.abs(delta) >= dp(22)) goToPage(page() + (delta < 0 ? 1 : -1));
        }
        return true;
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
            float dy = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
            if (dy != 0) { goToPage(page() + (dy < 0 ? 1 : -1)); return true; }
        }
        return super.onGenericMotionEvent(event);
    }

    private void place(View view, int x, int y, int width, int height) {
        LayoutParams params = new LayoutParams(Math.max(1, width), Math.max(1, height));
        params.gravity = Gravity.LEFT | Gravity.TOP;
        params.leftMargin = x;
        params.topMargin = y;
        addView(view, params);
    }

    private TextView label(String text, int sp) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        view.setTextSize(sp * textPercent / 80f);
        view.setTextColor(WHITE);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        return view;
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(radius);
        background.setColor(fill);
        if (stroke != 0) background.setStroke(dp(2), stroke);
        return background;
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private int toDp(int n) { return Math.round(n / getResources().getDisplayMetrics().density); }

    private static final class Entry {
        final ResolveInfo info;
        final ComponentName component;
        final String label;
        Drawable icon;
        Entry(ResolveInfo info, String label) {
            this.info = info;
            this.label = label;
            component = new ComponentName(info.activityInfo.packageName, info.activityInfo.name);
        }
    }

    private final class Glyph extends View {
        private final int type;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(int type) { super(activity); this.type = type; }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            c.save();
            c.translate(getWidth() / 2f, getHeight() / 2f);
            float scale = Math.min(getWidth(), getHeight()) / 32f;
            c.scale(scale, scale);
            ink.setColor(isSelected() ? activity.getColor(R.color.home_accent) : WHITE);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setStrokeWidth(1.7f);
            ink.setStyle(Paint.Style.STROKE);
            if (type == PREVIOUS || type == NEXT) {
                int sign = type == PREVIOUS ? -1 : 1;
                ink.setStrokeWidth(2.5f);
                c.drawLine(-3 * sign, -6, 3 * sign, 0, ink);
                c.drawLine(3 * sign, 0, -3 * sign, 6, ink);
            } else if (type == EXIT) {
                c.drawLine(-5, -5, 5, 5, ink);
                c.drawLine(-5, 5, 5, -5, ink);
            } else if (type == ALL) {
                ink.setStyle(Paint.Style.FILL);
                for (int x = -5; x <= 5; x += 5) for (int y = -5; y <= 5; y += 5)
                    c.drawCircle(x, y, 1.35f, ink);
            } else if (type == RECENT) {
                c.drawCircle(0, 0, 6, ink);
                c.drawLine(0, -3.5f, 0, 0, ink);
                c.drawLine(0, 0, 3, 2, ink);
            } else {
                for (int dir : new int[]{-1, 1}) {
                    c.drawLine(6 * dir, 6 * dir, 6 * dir, 2 * dir, ink);
                    c.drawLine(6 * dir, 6 * dir, 2 * dir, 6 * dir, ink);
                }
                c.drawLine(-4, -4, 4, 4, ink);
            }
            c.restore();
        }
    }
}
