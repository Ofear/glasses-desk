package org.smallview.ray;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

final class GamingCrosshair extends View {
    static final String ENABLED = "gamingCrosshair";
    private static final String SHAPE = "gamingCrosshairShape";
    private static final String COLOR = "gamingCrosshairColor";
    private static final String SIZE = "gamingCrosshairSize";
    private static final String X = "gamingCrosshairX";
    private static final String Y = "gamingCrosshairY";
    private static final String[] SHAPES = {"Dot", "Cross", "Circle"};
    private static final String[] COLORS = {"White", "Green", "Red", "Cyan"};
    private static final int[] PALETTE = {Color.WHITE, 0xff59ff73, 0xffff5454, 0xff51eaff};
    private static final int MIN_SIZE = 8;
    private static final int MAX_SIZE = 40;
    private static final int DEFAULT_SIZE = 20;
    private static final int VIEW_SIZE = MAX_SIZE + 8;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int shape, color, size;
    private int horizontal, vertical;
    private int dragPointer = -1;
    private boolean windowPositionsMark;

    GamingCrosshair(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setStrokeCap(Paint.Cap.ROUND);
        applySaved();
    }

    static boolean enabled(Context context) {
        return Session.prefs(context).getBoolean(ENABLED, false);
    }

    void applySaved() {
        SharedPreferences prefs = Session.prefs(getContext());
        setPosition(prefs.getInt(X, CrosshairPosition.CENTER), prefs.getInt(Y, CrosshairPosition.CENTER));
        setMark(choice(prefs, SHAPE, 1, SHAPES), choice(prefs, COLOR, 1, COLORS),
                Math.max(MIN_SIZE, Math.min(MAX_SIZE, prefs.getInt(SIZE, DEFAULT_SIZE))));
    }

    private static int choice(SharedPreferences prefs, String key, int fallback, String[] labels) {
        int selected = prefs.getInt(key, fallback);
        return selected >= 0 && selected < labels.length ? selected : fallback;
    }

    private void setMark(int shape, int color, int size) {
        this.shape = shape;
        this.color = color;
        this.size = size;
        invalidate();
    }

    private void setPosition(int x, int y) {
        horizontal = CrosshairPosition.clamp(x);
        vertical = CrosshairPosition.clamp(y);
        invalidate();
    }

    WindowManager.LayoutParams overlayParams(WindowManager windows) {
        windowPositionsMark = true;
        int side = dp(getContext(), VIEW_SIZE);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                side, side, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.setFitInsetsTypes(0);
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        params.setTitle(CurveScene.CROSSHAIR_TITLE);
        placeOverlay(windows, params);
        return params;
    }

    void placeOverlay(WindowManager windows, WindowManager.LayoutParams params) {
        Point screen = new Point();
        windows.getDefaultDisplay().getRealSize(screen);
        params.x = CrosshairPosition.offset(screen.x, params.width, horizontal);
        params.y = CrosshairPosition.offset(screen.y, params.height, vertical);
    }

    @Override protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float radius = Math.min(size * density, Math.min(getWidth(), getHeight()) - 6f * density) / 2f;
        if (radius <= 0f) return;
        canvas.save();
        int mark = dp(getContext(), VIEW_SIZE);
        float x = windowPositionsMark ? getWidth() / 2f : CrosshairPosition.anchor(getWidth(), mark, horizontal);
        float y = windowPositionsMark ? getHeight() / 2f : CrosshairPosition.anchor(getHeight(), mark, vertical);
        canvas.translate(x, y);
        drawMark(canvas, radius, density, Color.BLACK, true);
        drawMark(canvas, radius, density, PALETTE[color], false);
        canvas.restore();
    }

    private void drawMark(Canvas canvas, float radius, float density, int ink, boolean outline) {
        paint.setColor(ink);
        paint.setStrokeWidth((outline ? 4f : 2f) * density);
        paint.setStyle(Paint.Style.STROKE);
        if (shape == 0) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(0f, 0f, radius * 0.45f + (outline ? density : 0f), paint);
        } else if (shape == 1) {
            canvas.drawLine(-radius, 0f, radius, 0f, paint);
            canvas.drawLine(0f, -radius, 0f, radius, paint);
        } else {
            canvas.drawCircle(0f, 0f, radius, paint);
        }
    }

    private boolean dragPosition(View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            dragPointer = event.getPointerId(0);
            view.getParent().requestDisallowInterceptTouchEvent(true);
        } else if (action == MotionEvent.ACTION_POINTER_UP
                && event.getPointerId(event.getActionIndex()) == dragPointer) {
            dragPointer = event.getPointerId(event.getActionIndex() == 0 ? 1 : 0);
        }
        int index = event.findPointerIndex(dragPointer);
        if (index >= 0 && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE
                || action == MotionEvent.ACTION_UP)) {
            int mark = dp(getContext(), VIEW_SIZE);
            setPosition(CrosshairPosition.at(event.getX(index), view.getWidth(), mark),
                    CrosshairPosition.at(event.getY(index), view.getHeight(), mark));
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragPointer = -1;
            view.getParent().requestDisallowInterceptTouchEvent(false);
        }
        return true;
    }

    static void settings(Activity activity) {
        SharedPreferences prefs = Session.prefs(activity);
        LinearLayout options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(dp(activity, 24), dp(activity, 8), dp(activity, 24), dp(activity, 8));
        Switch show = new Switch(activity);
        show.setText("Show crosshair");
        show.setChecked(enabled(activity));
        options.addView(show, new LinearLayout.LayoutParams(-1, dp(activity, 48)));

        TextView moveHint = new TextView(activity);
        moveHint.setText("Drag the crosshair to move it.");
        options.addView(moveHint);
        FrameLayout preview = new FrameLayout(activity);
        preview.setBackgroundResource(R.drawable.home_card);
        options.addView(preview, new LinearLayout.LayoutParams(-1, dp(activity, 128)));
        GamingCrosshair sample = new GamingCrosshair(activity);
        preview.addView(sample, new FrameLayout.LayoutParams(-1, -1));
        preview.setOnTouchListener(sample::dragPosition);
        Button center = new Button(activity);
        center.setText("Reset to center");
        center.setOnClickListener(v -> sample.setPosition(CrosshairPosition.CENTER, CrosshairPosition.CENTER));
        options.addView(center, new LinearLayout.LayoutParams(-2, -2));

        Spinner shape = picker(activity, options, "Shape", SHAPES, choice(prefs, SHAPE, 1, SHAPES));
        Spinner color = picker(activity, options, "Color", COLORS, choice(prefs, COLOR, 1, COLORS));
        TextView sizeLabel = new TextView(activity);
        options.addView(sizeLabel);
        SeekBar size = new SeekBar(activity);
        size.setContentDescription("Crosshair size");
        size.setMin(MIN_SIZE);
        size.setMax(MAX_SIZE);
        size.setProgress(sample.size);
        options.addView(size, new LinearLayout.LayoutParams(-1, dp(activity, 44)));

        Runnable draw = () -> {
            sizeLabel.setText("Size " + size.getProgress());
            sample.setMark(shape.getSelectedItemPosition(), color.getSelectedItemPosition(), size.getProgress());
        };
        AdapterView.OnItemSelectedListener selection = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { draw.run(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        shape.setOnItemSelectedListener(selection);
        color.setOnItemSelectedListener(selection);
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { draw.run(); }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        draw.run();
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(options);
        new AlertDialog.Builder(activity).setTitle("Gaming crosshair").setView(scroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Done", (dialog, which) -> {
                    prefs.edit().putBoolean(ENABLED, show.isChecked())
                            .putInt(SHAPE, shape.getSelectedItemPosition())
                            .putInt(COLOR, color.getSelectedItemPosition())
                            .putInt(SIZE, size.getProgress())
                            .putInt(X, sample.horizontal).putInt(Y, sample.vertical).apply();
                    DarkPhoneService.crosshairSettingsChanged();
                }).show();
    }

    private static Spinner picker(Activity activity, LinearLayout options, String label, String[] choices, int value) {
        TextView name = new TextView(activity);
        name.setText(label);
        options.addView(name);
        Spinner picker = new Spinner(activity);
        picker.setContentDescription(label);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(adapter);
        picker.setSelection(value);
        options.addView(picker, new LinearLayout.LayoutParams(-1, dp(activity, 48)));
        return picker;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
