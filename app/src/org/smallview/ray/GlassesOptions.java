package org.smallview.ray;

import android.app.Activity;
import android.app.AlertDialog;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.view.accessibility.AccessibilityManager;
import android.content.Intent;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

final class GlassesOptions {
    static boolean keyboardEnabled(Activity activity) {
        for (InputMethodInfo ime : activity.getSystemService(InputMethodManager.class).getEnabledInputMethodList())
            if (CompactKeyboard.ID.equals(ime.getId())) return true;
        return false;
    }

    static void keyboard(Activity activity) {
        boolean enabled = keyboardEnabled(activity);
        boolean use = Session.prefs(activity).getBoolean("useCompactKeyboard", false);
        new AlertDialog.Builder(activity).setTitle("Keyboard in glasses")
                .setMessage(enabled && use ? "The small keyboard is on for apps you open here. Your phone keyboard comes back when you leave."
                        : "Use a small English keyboard for search. First allow Glasses Desk keyboard in Android settings. Open an app from the glasses list to use it.")
                .setPositiveButton(enabled ? "Use small keyboard" : "Enable in Settings", (d, w) -> {
                    Session.prefs(activity).edit().putBoolean("useCompactKeyboard", true).apply();
                    if (!enabled) activity.startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
                })
                .setNegativeButton("Use phone keyboard", (d, w) ->
                        Session.prefs(activity).edit().putBoolean("useCompactKeyboard", false).apply())
                .setNeutralButton("Close", null).show();
    }

    static boolean darkModeEnabled(Activity activity) {
        for (AccessibilityServiceInfo service : activity.getSystemService(AccessibilityManager.class)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (new android.content.ComponentName(activity, DarkPhoneService.class).equals(
                    android.content.ComponentName.unflattenFromString(service.getId()))) return true;
        }
        return false;
    }

    static void phoneScreen(Activity activity) {
        boolean enabled = darkModeEnabled(activity);
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle("Window controls & dark mode");
        dialog.setMessage("In Accessibility, turn on Glasses Desk dark mode to use the window bar. Touch an app for its window bar. Tap Move / resize to drag, pinch, or pull an edge. Hide puts the app in Hidden windows on glasses home. For a black phone, also choose an Android shortcut. Use it on glasses home or while watching.\n\nTap the dark phone to bring it back. Unplugging the glasses also brings it back. Wired dark mode needs Android 14 or later.");
        dialog.setPositiveButton(enabled ? "Change settings" : "Open settings", (d,w) ->
                activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNegativeButton("Close", null).show();
    }
}
