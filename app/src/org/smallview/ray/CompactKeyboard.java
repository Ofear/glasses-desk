package org.smallview.ray;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

public final class CompactKeyboard extends InputMethodService {
    static final boolean AVAILABLE = false;

    static final String ID = "org.smallview.ray/.CompactKeyboard";
    private static volatile Target target;

    private static final class Target {
        final MovieWindow owner;
        final String pkg;
        final Rect box;
        Target(MovieWindow owner, String pkg, Rect box) {
            this.owner = owner;
            this.pkg = pkg;
            this.box = new Rect(box);
        }
    }

    static void begin(MovieWindow owner, String pkg, Rect box) { target = new Target(owner, pkg, box); }

    static void end(MovieWindow owner) {
        Target current = target;
        if (current != null && current.owner == owner) target = null;
    }

    private LinearLayout keys;
    private boolean shift, numbers;
    private int height;
    private float keyTextSize;

    private Rect editorBox() {
        Target current = target;
        EditorInfo editor = getCurrentInputEditorInfo();
        if (current == null || editor == null || !current.pkg.equals(editor.packageName)
                || !current.owner.sessionActive()) return null;
        return current.box;
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public void onConfigureWindow(Window w, boolean fullscreen, boolean candidatesOnly) {
        super.onConfigureWindow(w, fullscreen, candidatesOnly);
        position(w);
    }

    private void position(Window window) {
        Rect box = editorBox();
        if (box == null || window == null) return;
        float density = getResources().getDisplayMetrics().density;
        int desired = Math.max(box.height() / 2, Math.round(145 * density));
        height = Math.max(1, Math.min(Math.round(box.height() * .72f), Math.min(desired, Math.round(220 * density))));
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDecorFitsSystemWindows(false);
        window.setNavigationBarContrastEnforced(false);
        window.setNavigationBarColor(Color.TRANSPARENT);
        WindowManager.LayoutParams p = window.getAttributes();
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.x = box.left;
        p.y = box.bottom - height;
        p.width = box.width();
        p.height = height;
        p.setFitInsetsTypes(0);
        p.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        window.setAttributes(p);
    }

    @Override public View onCreateInputView() {
        keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.VERTICAL);
        keys.setBackgroundColor(0xff222226);
        keys.setOnApplyWindowInsetsListener((view, insets) -> {
            reserveSystemButtons();
            return insets;
        });
        keys.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> reserveSystemButtons());
        return keys;
    }

    private void reserveSystemButtons() {
        if (keys == null || getWindow() == null || getWindow().getWindow() == null) return;
        android.view.WindowInsets insets = getWindow().getWindow().getDecorView().getRootWindowInsets();
        if (insets == null) return;
        int bars = android.view.WindowInsets.Type.systemBars();
        int bottom = Math.min(insets.getInsetsIgnoringVisibility(bars).bottom,
                insets.getInsets(bars | android.view.WindowInsets.Type.displayCutout()).bottom);
        if (keys.getPaddingBottom() != bottom) keys.setPadding(0, 0, 0, bottom);
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (editorBox() == null) {
            if (!switchToPreviousInputMethod()) getSystemService(InputMethodManager.class).showInputMethodPicker();
            requestHideSelf(0);
            return;
        }
        if (!restarting) {
            shift = false;
            int type = info.inputType & android.text.InputType.TYPE_MASK_CLASS;
            numbers = type == android.text.InputType.TYPE_CLASS_NUMBER || type == android.text.InputType.TYPE_CLASS_PHONE;
        }
        position(getWindow().getWindow());
        drawKeys();
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        keys.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
        return row;
    }

    private void drawKeys() {
        Rect box = editorBox();
        if (keys == null || box == null) return;
        keyTextSize = Math.min(height / 8f, box.width() / 20f);
        keys.removeAllViews();
        String[] rows = numbers ? new String[]{"1234567890", "@#$%&-+()", "!?.,:;/"}
                : new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        for (int i = 0; i < rows.length; i++) {
            LinearLayout line = row();
            if (i == 2) key(line, "⇧", "Shift", 1.4f, () -> { numbers = false; shift = !shift; drawKeys(); });
            for (char c : rows[i].toCharArray()) {
                String text = String.valueOf(c);
                String value = shift && !numbers ? text.toUpperCase(Locale.ROOT) : text;
                key(line, value, value, 1, () -> {
                    commit(value);
                    if (shift) { shift = false; drawKeys(); }
                });
            }
            if (i == 2) key(line, "⌫", "Delete", 1.4f, () -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL));
        }
        LinearLayout last = row();
        key(last, numbers ? "ABC" : "123", "Letters and numbers", 1.4f,
                () -> { numbers = !numbers; shift = false; drawKeys(); });
        key(last, "⌄", "Hide keyboard", 1, () -> requestHideSelf(0));
        key(last, "Space", "Space", 3.5f, () -> commit(" "));
        key(last, ".", "Period", .85f, () -> commit("."));
        EditorInfo e = getCurrentInputEditorInfo();
        CharSequence title = e.actionLabel != null ? e.actionLabel : getTextForImeAction(e.imeOptions);
        String action = title == null || title.length() == 0 ? "Enter" : title.toString();
        key(last, action, action, 1.8f, () -> {
            InputConnection input = getCurrentInputConnection();
            if (e.actionLabel != null && input != null && input.performEditorAction(e.actionId)) return;
            if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        });
        keys.setMinimumHeight(height);
    }

    private void commit(String text) {
        InputConnection input = getCurrentInputConnection();
        if (input != null) input.commitText(text, 1);
    }

    private void key(LinearLayout row, String label, String description, float weight, Runnable action) {
        TextView key = new TextView(this);
        key.setText(label);
        key.setTextColor(Color.WHITE);
        key.setGravity(Gravity.CENTER);
        key.setSingleLine();
        key.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, keyTextSize);
        key.setContentDescription(description);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xff45454b);
        bg.setCornerRadius(Math.max(2f, height / 35f));
        key.setBackground(bg);
        key.setOnClickListener(v -> { if (editorBox() != null) action.run(); });
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, -1, weight);
        int gap = Math.max(1, height / 100);
        layout.setMargins(gap, gap, gap, gap);
        row.addView(key, layout);
    }
}
