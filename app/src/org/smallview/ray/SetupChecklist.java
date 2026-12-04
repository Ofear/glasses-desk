package org.smallview.ray;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

final class SetupChecklist {
    private final Activity home;
    private final LinearLayout card;
    private final Button developer, wireless, notifications, pair, controls;
    private final NotificationManager notices;
    private final TextView controlsHint;

    SetupChecklist(Activity home, LinearLayout parent) {
        this.home = home;
        notices = home.getSystemService(NotificationManager.class);
        card = new LinearLayout(home, null, 0, R.style.PairCard);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams area = new LinearLayout.LayoutParams(-1, -2);
        area.topMargin = dp(12);
        parent.addView(card, 0, area);
        TextView title = new TextView(home, null, 0, R.style.HomeHeading);
        title.setText("Finish setup");
        title.setAccessibilityHeading(true);
        card.addView(title);
        developer = action("Turn on developer options", this::developerSettings);
        wireless = action("Turn on wireless debugging", this::wirelessSettings);
        pair = action("Pair this phone", () -> home.startActivity(new Intent(home, PairActivity.class)));
        notifications = action("Allow pairing notifications (optional)", this::allowNotifications);
        controls = action("Turn on window controls", () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        controlsHint = new TextView(home, null, 0, R.style.HomeDetail);
        controlsHint.setText("In Accessibility, choose Glasses Desk dark mode.");
        controlsHint.setPadding(0, dp(5), 0, 0);
        card.addView(controlsHint);
    }

    private int dp(int value) {
        return Math.round(home.getResources().getDisplayMetrics().density * value);
    }

    private Button action(String name, Runnable go) {
        Button button = new Button(home, null, 0, R.style.PairButton);
        button.setText(name);
        button.setOnClickListener(v -> go.run());
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(6);
        card.addView(button, size);
        return button;
    }

    // Some phones do not expose this setting to apps. Keep a route to Settings in that case.
    private int setting(String key, int fallback) {
        try { return Settings.Global.getInt(home.getContentResolver(), key, fallback); }
        catch (SecurityException unavailable) { return -1; }
    }

    void refresh(boolean paired, boolean enabled) {
        boolean connected = Bridge.connected();
        boolean devOff = !connected && setting(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 0;
        int wirelessState = setting("adb_wifi_enabled", -1);
        if (wirelessState < 0 && connected) wirelessState = 1;
        developer.setVisibility(devOff ? View.VISIBLE : View.GONE);
        wireless.setText(wirelessState < 0 ? "Check wireless debugging" : "Turn on wireless debugging");
        wireless.setVisibility(!devOff && wirelessState != 1 ? View.VISIBLE : View.GONE);
        controls.setVisibility(enabled ? View.GONE : View.VISIBLE);
        controlsHint.setVisibility(controls.getVisibility());
        pair.setVisibility(paired ? View.GONE : View.VISIBLE);
        notifications.setVisibility(!paired && (!notices.areNotificationsEnabled() || channelBlocked())
                ? View.VISIBLE : View.GONE);
        boolean missing = devOff || wirelessState != 1 || !enabled || !paired;
        card.setVisibility(missing ? View.VISIBLE : View.GONE);
    }

    private boolean channelBlocked() {
        NotificationChannel channel = notices.getNotificationChannel(PairNotice.CHANNEL_ID);
        return channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE;
    }

    private void allowNotifications() {
        if (notices.areNotificationsEnabled() && channelBlocked()) {
            open(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, home.getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, PairNotice.CHANNEL_ID));
        } else {
            open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, home.getPackageName()));
        }
    }

    void wirelessSettings() {
        open(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
    }

    private void developerSettings() {
        new AlertDialog.Builder(home).setTitle("Turn on developer options")
                .setMessage("On your Galaxy, open Software information. Tap Build number seven times. Then return to Glasses Desk.")
                .setPositiveButton("About phone", (d,w) -> open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)))
                .setNegativeButton("Cancel", null).show();
    }

    private void open(Intent intent) {
        try { home.startActivity(intent); }
        catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(home, "Open Settings on your phone to continue.", Toast.LENGTH_LONG).show();
        }
    }
}
