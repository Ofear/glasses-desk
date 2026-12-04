package org.smallview.ray;

import android.Manifest;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class PairActivity extends Activity {
    private static final String LAST_PORT = "wirelessPort";
    private static final int NOTIFICATION_PERMISSION = 1;
    private TextView status;
    private EditText pairingPort, pairingCode, connectionPort;
    private Button notifyButton, settingsButton, pairButton, connectButton, forgetButton, doneButton;
    private SharedPreferences prefs;
    private boolean wasConnected;
    private LinearLayout manual;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = Session.prefs(this);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        setContentView(R.layout.activity_pair);
        ScrollView page = findViewById(R.id.pair_page);
        LinearLayout column = findViewById(R.id.pair_column);
        page.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets space = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            page.setPadding(space.left, space.top, space.right, space.bottom);
            if (insets.isVisible(WindowInsets.Type.ime())) page.post(() -> {
                View focus = getCurrentFocus();
                if (focus instanceof EditText) focus.requestRectangleOnScreen(
                        new android.graphics.Rect(0, 0, focus.getWidth(), focus.getHeight()), true);
            });
            return insets;
        });
        page.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            int width = Math.min(dp(580), r - l - page.getPaddingLeft() - page.getPaddingRight());
            if (width > 0 && column.getLayoutParams().width != width) {
                android.view.ViewGroup.LayoutParams params = column.getLayoutParams();
                params.width = width;
                column.setLayoutParams(params);
            }
        });
        status = findViewById(R.id.pair_status);
        LinearLayout form = findViewById(R.id.notification_card);
        notifyButton = button(form, PairIdentity.saved(this) ? "Pair again from notification" : "Pair from notification", this::startNotificationPair);
        notifyButton.setBackgroundResource(R.drawable.home_primary);
        notifyButton.setTextColor(0xff231b36);
        settingsButton = button(form, "Open notification settings", this::openNotificationSettings);
        settingsButton.setVisibility(View.GONE);
        doneButton = findViewById(R.id.pair_done);
        doneButton.setOnClickListener(v -> {
            if (Bridge.connected()) setResult(RESULT_OK);
            finish();
        });
        LinearLayout manualCard = findViewById(R.id.manual_card);
        manual = new LinearLayout(this);
        manual.setOrientation(LinearLayout.VERTICAL);
        Button showManual = button(manualCard, "Enter ports by hand", null);
        showManual.setOnClickListener(v -> {
            boolean expand = manual.getVisibility() != View.VISIBLE;
            manual.setVisibility(expand ? View.VISIBLE : View.GONE);
            showManual.setStateDescription(expand ? "Expanded" : "Collapsed");
            if (expand) {
                if (prefs.contains(LAST_PORT)) connectionPort.requestFocus();
                else pairingPort.requestFocus();
            }
        });
        manual.setVisibility(saved != null && saved.getBoolean("manual") ? View.VISIBLE : View.GONE);
        showManual.setStateDescription(manual.getVisibility() == View.VISIBLE ? "Expanded" : "Collapsed");
        manualCard.addView(manual);
        title(manual, "1. Pair once", 18);
        text(manual, "Use split screen to keep Settings and Glasses Desk open together. In Settings, open Developer options. Turn on Wireless debugging. Tap Pair device with pairing code.", 15);
        text(manual, "The port is the last number after the colon in the address.", 15);
        pairingPort = numberField(manual, "Pairing port", 5, false);
        pairingCode = numberField(manual, "6-digit pairing code", 6, true);
        pairButton = button(manual, "Pair", this::pairPhone);

        title(manual, "2. Connect", 18);
        text(manual, "Use the port on the main Wireless debugging page. It can change when Wi-Fi restarts.", 15);
        connectionPort = numberField(manual, "Connection port", 5, false);
        int port = prefs.getInt(LAST_PORT, 0);
        if (port != 0) connectionPort.setText(Integer.toString(port));
        connectButton = button(manual, "Connect", this::connectPhone);
        LinearLayout footer = findViewById(R.id.pair_footer);
        text(footer, "To remove access on Android, open Wireless debugging. Under Paired devices, tap GlassesDesk, then choose Forget. Older pairs can appear as Small or Small Screen.", 15);
        forgetButton = button(footer, "Forget pairing in this app", this::forgetPhone);
        wasConnected = Bridge.connected();
        if (wasConnected) {
            status.setText("Connected. Tap Done to return.");
        } else if (PairIdentity.saved(this)) {
            status.setText("Pairing saved. You can reconnect or pair again.");
        } else {
            status.setText("Use the code from Android Settings.");
        }
        column.requestFocus();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("manual", manual.getVisibility() == View.VISIBLE);
    }

    @Override protected void onResume() {
        super.onResume();
        if (getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            settingsButton.setVisibility(View.GONE);
        }
        notifyButton.setText(PairIdentity.saved(this) ? "Pair again from notification" : "Pair from notification");
        boolean connected = Bridge.connected();
        if (connected) status.setText("Connected. Tap Done to return.");
        else if (wasConnected) status.setText("Connection closed. Check Wireless debugging.");
        wasConnected = connected;
    }

    private void startNotificationPair() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION);
            return;
        }
        showNotification();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != NOTIFICATION_PERMISSION) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            showNotification();
        } else {
            settingsButton.setVisibility(View.VISIBLE);
            status.setText("To use the code in a notification, allow notifications in Settings. You can also enter ports by hand.");
        }
    }

    private void showNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) {
            status.setText("Allow notifications for Glasses Desk. Then tap Pair from notification again.");
            openNotificationSettings();
            return;
        }
        NotificationChannel channel = manager.getNotificationChannel(PairNotice.CHANNEL_ID);
        if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) {
            status.setText("Turn on pairing notifications. Then tap Pair from notification again.");
            openSettings(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, PairNotice.CHANNEL_ID));
            return;
        }
        PairNotice.show(this);
        status.setText("In Settings, open Wireless debugging and tap Pair device with pairing code. Reply to the notification.");
        openSettings(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
    }

    private void openNotificationSettings() {
        openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void openSettings(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException ex) {
            status.setText("Open Settings on your phone to continue.");
        }
    }

    private void pairPhone() {
        int port = readPort(pairingPort);
        if (port == 0) return;
        String code = pairingCode.getText().toString();
        if (!code.matches("[0-9]{6}")) {
            pairingCode.setError("Enter all 6 digits.");
            pairingCode.requestFocus();
            return;
        }
        pairingCode.getText().clear();
        setBusy(true);
        status.setText("Pairing with this phone…");
        Bridge.pair(getApplicationContext(), port, code, ok -> {
            if (isFinishing() || isDestroyed()) return;
            setBusy(false);
            if (ok) {
                pairingPort.getText().clear();
                status.setText("Paired. Enter the port from the main Wireless debugging page.");
                connectionPort.requestFocus();
            } else {
                status.setText("Pairing failed. Open a new pairing code. Check the pairing port.");
                pairingCode.setError("Open a new code. Check the pairing port.");
                pairingCode.requestFocus();
            }
        });
    }

    private void connectPhone() {
        int port = readPort(connectionPort);
        if (port == 0) return;
        setBusy(true);
        status.setText("Connecting to this phone…");
        Bridge.connect(getApplicationContext(), port, ok -> {
            if (ok) prefs.edit().putInt(LAST_PORT, port).apply();
            if (isFinishing() || isDestroyed()) return;
            setBusy(false);
            status.setText(ok ? "Connected. Tap Done to return."
                    : "Connection failed. Check the port on the main Wireless debugging page. If Android forgot this app, pair again.");
            if (ok) {
                android.view.inputmethod.InputMethodManager ime =
                        getSystemService(android.view.inputmethod.InputMethodManager.class);
                ime.hideSoftInputFromWindow(connectionPort.getWindowToken(), 0);
                doneButton.requestFocus();
                doneButton.requestRectangleOnScreen(new android.graphics.Rect(0, 0, doneButton.getWidth(), doneButton.getHeight()));
            } else {
                connectionPort.setError("Check the connection port on the Wireless debugging page.");
                connectionPort.requestFocus();
            }
        });
    }

    private void forgetPhone() {
        PairNotice.cancel(this);
        notifyButton.setText("Pair from notification");
        Bridge.forget(getApplicationContext());
        prefs.edit().remove(LAST_PORT).apply();
        pairingCode.getText().clear();
        pairingPort.getText().clear();
        connectionPort.getText().clear();
        status.setText("Pairing removed from this app. Also tap Forget in Android Settings.");
    }

    private int readPort(EditText field) {
        String value = field.getText().toString();
        if (value.matches("[0-9]{1,5}")) {
            int port = Integer.parseInt(value);
            if (port > 0 && port <= 65535) return port;
        }
        field.setError("Enter a port from 1 to 65535.");
        field.requestFocus();
        return 0;
    }

    private void setBusy(boolean busy) {
        notifyButton.setEnabled(!busy);
        pairingPort.setEnabled(!busy);
        pairingCode.setEnabled(!busy);
        connectionPort.setEnabled(!busy);
        pairButton.setEnabled(!busy);
        connectButton.setEnabled(!busy);
        forgetButton.setEnabled(!busy);
        doneButton.setEnabled(!busy);
    }

    private EditText numberField(LinearLayout parent, String name, int digits, boolean secret) {
        EditText field = new EditText(this);
        field.setHint(name);
        field.setContentDescription(name);
        field.setSingleLine();
        field.setMinHeight(dp(48));
        field.setTextColor(getColor(R.color.home_text));
        field.setHintTextColor(getColor(R.color.home_muted));
        field.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.home_accent)));
        field.setInputType(InputType.TYPE_CLASS_NUMBER
                | (secret ? InputType.TYPE_NUMBER_VARIATION_PASSWORD : 0));
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setSaveEnabled(false);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(digits)});
        parent.addView(field, -1, -2);
        return field;
    }

    private Button button(LinearLayout parent, String name, Runnable action) {
        Button button = new Button(this, null, 0, R.style.PairButton);
        button.setAllCaps(false);
        button.setText(name);
        if (action != null) button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(8);
        parent.addView(button, layout);
        return button;
    }

    private TextView text(LinearLayout parent, String message, int size) {
        TextView view = new TextView(this);
        view.setText(message);
        view.setTextSize(size);
        view.setTextColor(getColor(R.color.home_muted));
        view.setPadding(0, dp(5), 0, dp(5));
        parent.addView(view, -1, -2);
        return view;
    }

    private void title(LinearLayout parent, String message, int size) {
        TextView heading = text(parent, message, size);
        heading.setPadding(0, dp(16), 0, dp(4));
        heading.setTextColor(getColor(R.color.home_text));
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setAccessibilityHeading(true);
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }
}
