package org.smallview.ray;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.view.Display;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.Locale;

public final class MainActivity extends Activity implements DisplayManager.DisplayListener,
        SharedPreferences.OnSharedPreferenceChangeListener {
    private TextView connection, distanceLabel, fieldLabel, percent, status;
    private View apps, optics, opticsRow, darkRow, pairRow, batteryRow, gamingRow;
    private SeekBar widthBar, depthBar, fieldBar;
    private Display glasses;
    private int depth, fov;
    private HomePreview sample;
    private SharedPreferences prefs;
    private SetupChecklist setup;
    private LocalAdbPorts discovery;
    private int openRequest;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = Session.prefs(this);
        if (state == null) Session.report(this, "");
        setContentView(R.layout.activity_home);
        View page = findViewById(R.id.home_page);
        View column = findViewById(R.id.home_column);
        android.content.res.Configuration config = getResources().getConfiguration();
        boolean wide = config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                && config.screenWidthDp >= 600;
        if (wide) {
            findViewById(R.id.swipe_hint).setVisibility(View.GONE);
            LinearLayout content = findViewById(R.id.home_content);
            content.setOrientation(LinearLayout.HORIZONTAL);
            column.setPadding(dp(14), dp(5), dp(14), dp(8));
            LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -2, 0.95f);
            LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -2, 1);
            right.setMarginStart(dp(16));
            findViewById(R.id.preview_column).setLayoutParams(left);
            findViewById(R.id.actions_column).setLayoutParams(right);
        }
        getWindow().setDecorFitsSystemWindows(false);
        page.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        page.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            int width = Math.min(dp(wide ? 940 : 580), r - l - v.getPaddingLeft() - v.getPaddingRight());
            if (width > 0 && column.getLayoutParams().width != width) {
                android.view.ViewGroup.LayoutParams params = column.getLayoutParams();
                params.width = width;
                column.setLayoutParams(params);
            }
        });

        setup = new SetupChecklist(this, findViewById(wide ? R.id.actions_column : R.id.preview_column));
        connection = findViewById(R.id.connection);
        sample = findViewById(R.id.preview);
        percent = findViewById(R.id.width_value);
        widthBar = findViewById(R.id.width_slider);
        status = findViewById(R.id.status);
        apps = findViewById(R.id.open_apps);
        buttonRole(apps);
        apps.setOnClickListener(v -> openApps());
        findViewById(R.id.size_pins).setOnClickListener(v -> SizeMenu.show(this, this::loadSize));
        findViewById(R.id.close_view).setOnClickListener(v -> {
            Session.closeViews(this, -1);
            Session.report(this, "View closed.");
        });

        LinearLayout list = findViewById(R.id.control_list);
        opticsRow = row(list, "Distance & field of view", R.drawable.home_tune, 0xffe9b79c, 0xff3b302d,
                v -> expandOptics(optics.getVisibility() != View.VISIBLE));
        optics = getLayoutInflater().inflate(R.layout.home_optics, list, false);
        list.addView(optics);
        distanceLabel = optics.findViewById(R.id.distance_value);
        fieldLabel = optics.findViewById(R.id.fov_value);
        depthBar = optics.findViewById(R.id.distance_slider);
        fieldBar = optics.findViewById(R.id.fov_slider);
        expandOptics(state != null && state.getBoolean("optics"));
        darkRow = row(list, "Window controls & dark mode", R.drawable.home_moon, 0xffb4caff, 0xff293448,
                v -> GlassesOptions.phoneScreen(this));
        batteryRow = row(list,"Phone battery",R.drawable.home_battery,0xffa0ee99,0xff28392c,
                v -> PhoneBatteryBadge.settings(this));
        gamingRow = row(list, "Gaming", R.drawable.home_crosshair, 0xffa0ee99, 0xff28392c,
                v -> GamingCrosshair.settings(this));
        pairRow = row(list, "Pair this phone", R.drawable.home_link, 0xffa4d9ca, 0xff273b36,
                v -> startActivity(new Intent(this, PairActivity.class)));

        bindSlider(widthBar);
        bindSlider(depthBar);
        bindSlider(fieldBar);
        loadSize();
    }

    private View row(LinearLayout list, String name, int icon, int tint, int bg, View.OnClickListener action) {
        if (list.getChildCount() > 0) {
            View divider = new View(this);
            divider.setBackgroundColor(getColor(R.color.home_line));
            LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, dp(1));
            line.setMarginStart(dp(65));
            list.addView(divider, line);
        }
        View row = getLayoutInflater().inflate(R.layout.home_row, list, false);
        ImageView image = row.findViewById(R.id.row_icon);
        image.setImageResource(icon);
        image.setColorFilter(tint);
        image.setBackground(rounded(bg, 11));
        TextView label = row.findViewById(R.id.row_label);
        label.setText(name);
        row.setContentDescription(name);
        buttonRole(row);
        row.setOnClickListener(action);
        list.addView(row);
        return row;
    }

    private void buttonRole(View view) {
        view.setScreenReaderFocusable(true);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo node) {
                super.onInitializeAccessibilityNodeInfo(host, node);
                node.setClassName(Button.class.getName());
            }
        });
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private void detail(View row, String text) {
        ((TextView) row.findViewById(R.id.row_detail)).setText(text);
        row.setStateDescription(text);
    }

    private void expandOptics(boolean open) {
        optics.setVisibility(open ? View.VISIBLE : View.GONE);
        opticsRow.findViewById(R.id.row_chevron).setRotation(open ? -90 : 90);
        updateOpticsState();
    }

    private void updateOpticsState() {
        TextView summary = opticsRow.findViewById(R.id.row_detail);
        String state = optics.getVisibility() == View.VISIBLE ? "Expanded" : "Collapsed";
        opticsRow.setStateDescription(state + ". " + summary.getText());
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("optics", optics.getVisibility() == View.VISIBLE);
    }

    private void openApps() {
        refreshDisplay();
        if (Bridge.connected()) {
            showApps();
            return;
        }
        if (!PairIdentity.saved(this)) {
            startActivity(new Intent(this, PairActivity.class));
            return;
        }
        int request = ++openRequest;
        apps.setEnabled(false);
        apps.setAlpha(.65f);
        Session.report(this, "Connecting to this phone…");
        int port = prefs.getInt("wirelessPort", 0);
        if (port > 0) connectSaved(request, port, true);
        else findConnection(request, 0);
    }

    private boolean current(int request) {
        return openRequest == request && !isDestroyed() && !isFinishing();
    }

    private void connectSaved(int request, int port, boolean discoverOnFailure) {
        Bridge.connect(this, port, ok -> {
            if (!current(request)) return;
            if (ok) {
                prefs.edit().putInt("wirelessPort", port).apply();
                showApps();
            } else if (discoverOnFailure) findConnection(request, port);
            else reconnectHelp();
        });
    }

    private void findConnection(int request, int failedPort) {
        discovery = new LocalAdbPorts(this, LocalAdbPorts.CONNECT, failedPort, port -> {
            discovery = null;
            if (!current(request)) return;
            if (port > 0) {
                prefs.edit().putInt("wirelessPort", port).apply();
                showApps();
            } else reconnectHelp();
        });
        discovery.start();
    }

    private void reconnectHelp() {
        apps.setEnabled(true);
        apps.setAlpha(1f);
        refreshSetup();
        Session.report(this, "Pairing is saved. Check Wi-Fi and Wireless debugging.");
        EditText port = new EditText(this);
        port.setSingleLine();
        port.setHint("Connection port");
        port.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle("Reconnect this phone")
                .setMessage("Turn on Wireless debugging. Enter the port from that page. If Android forgot Glasses Desk, use Manage pairing on the home page.")
                .setView(port).setPositiveButton("Connect", null)
                .setNeutralButton("Wireless settings", null)
                .setNegativeButton("Cancel", null).show();
        dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> setup.wirelessSettings());
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = port.getText().toString();
            int number = value.matches("[0-9]{1,5}") ? Integer.parseInt(value) : 0;
            if (number < 1 || number > 65535) { port.setError("Enter the connection port."); return; }
            dialog.dismiss();
            apps.setEnabled(false);
            apps.setAlpha(.65f);
            connectSaved(++openRequest, number, false);
        });
    }

    private void showApps() {
        apps.setEnabled(true);
        apps.setAlpha(1f);
        Session.open(this, glasses);
    }

    private void refreshDisplay() {
        Display[] screens = Session.displays(this);
        glasses = screens.length == 1 ? screens[0] : null;
        boolean attached = glasses != null;
        connection.setText(attached ? "Connected" : screens.length > 1 ? "Displays" : "No display");
        int tint = attached ? 0xff9fdbc3 : 0xffc3becd;
        connection.setTextColor(tint);
        connection.setBackground(rounded(attached ? 0xff20362f : 0xff2a2931, 15));
        GradientDrawable dot = rounded(tint, 8);
        dot.setBounds(0, 0, dp(6), dp(6));
        connection.setCompoundDrawablesRelative(dot, null, null, null);
        connection.setContentDescription(attached ? "Display connected: " + glasses.getName() : connection.getText());
        boolean paired = PairIdentity.saved(this);
        if (paired) connection.setText(attached ? "Glasses connected · Phone paired" : (screens.length == 0 ? "Phone paired · No display" : "Phone paired · Multiple displays"));
        String title = paired ? "Phone paired" : "Pair this phone";
        ((TextView) pairRow.findViewById(R.id.row_label)).setText(title);
        pairRow.setContentDescription(title);
        detail(pairRow, Bridge.connected() ? "Connected · Manage pairing"
                : paired ? "Saved on this phone · Manage pairing" : "Connect with a pairing code");
    }

    private void showControl(View row, boolean show) {
        LinearLayout list = (LinearLayout) row.getParent();
        int index = list.indexOfChild(row);
        row.setVisibility(show ? View.VISIBLE : View.GONE);
        list.getChildAt(index - 1).setVisibility(row.getVisibility());
    }

    private void refreshSetup() {
        boolean paired = PairIdentity.saved(this);
        boolean enabled = GlassesOptions.darkModeEnabled(this);
        setup.refresh(paired, enabled);
        showControl(pairRow, paired);
        showControl(darkRow, enabled);
        detail(darkRow, enabled ? "Window tools on · Manage shortcut" : "Turn on move, close and dark mode");
        detail(gamingRow, GamingCrosshair.enabled(this)
                ? (enabled ? "Crosshair on" : "Crosshair on · Turn on window controls first")
                : "Crosshair off");
        detail(batteryRow,prefs.getBoolean(PhoneBatteryBadge.ENABLED,false)
                ? (enabled ? "On · Set position and opacity" : "On · Turn on window controls first")
                : "Off · Show a small battery percent");
    }

    private void bindSlider(SeekBar bar) {
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int value, boolean fromUser) {
                if (!fromUser) return;
                if (b == widthBar) {
                    int[] pair = Picture.forPercent(value, fov);
                    depth = pair[0];
                    fov = pair[1];
                } else if (b == depthBar) depth = value;
                else fov = value;
                prefs.edit().putInt("depth", depth).putInt("fov", fov).apply();
                updatePicture();
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
    }

    private void loadSize() {
        depth = prefs.getInt("depth", Picture.DEFAULT_DEPTH);
        fov = prefs.getInt("fov", Picture.DEFAULT_FOV);
        updatePicture();
    }

    private void updatePicture() {
        double scale = Picture.scale(depth, fov);
        int width = (int) Math.round(scale * 100);
        String distance = String.format(Locale.getDefault(), "%.1f×", depth / 10.0);
        String field = fov + "°";
        percent.setText(width + "%");
        detail(opticsRow, distance + " distance  ·  " + field + " field of view");
        updateOpticsState();
        distanceLabel.setText("Window distance  " + distance);
        fieldLabel.setText("Field of view  " + field);
        widthBar.setProgress(width);
        depthBar.setProgress(depth);
        fieldBar.setProgress(fov);
        widthBar.setStateDescription(width + "%");
        depthBar.setStateDescription(distance);
        fieldBar.setStateDescription(field);
        sample.setScale(scale);
    }

    private int dp(float value) { return Math.round(getResources().getDisplayMetrics().density * value); }

    private void refreshStatus() {
        String message = prefs.getString(Session.STATUS, "");
        status.setText(message);
        status.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    @Override protected void onStart() {
        super.onStart();
        loadSize();
        getSystemService(DisplayManager.class).registerDisplayListener(this, null);
        prefs.registerOnSharedPreferenceChangeListener(this);
        refreshDisplay();
        refreshStatus();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshDisplay();
        refreshSetup();
    }

    @Override protected void onStop() {
        openRequest++;
        if (!apps.isEnabled()) Session.report(this, "");
        if (discovery != null) { discovery.close(); discovery = null; }
        apps.setEnabled(true);
        apps.setAlpha(1f);
        getSystemService(DisplayManager.class).unregisterDisplayListener(this);
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        super.onStop();
    }

    @Override public void onDisplayAdded(int id) { refreshDisplay(); }
    @Override public void onDisplayChanged(int id) { refreshDisplay(); }
    @Override public void onDisplayRemoved(int id) {
        if (glasses != null && glasses.getDisplayId() == id) Session.report(this, "Glasses disconnected.");
        refreshDisplay();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (PhoneBatteryBadge.ENABLED.equals(key) || GamingCrosshair.ENABLED.equals(key)) refreshSetup();
        if (Session.STATUS.equals(key)) refreshStatus();
        if ("wirelessPort".equals(key)) { refreshDisplay(); refreshSetup(); }
    }
}
