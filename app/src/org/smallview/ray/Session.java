package org.smallview.ray;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.view.Display;

final class Session {
    static final String DISPLAY = "screen";
    static final String STATUS = "status";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("viewer", Context.MODE_PRIVATE);
    }

    static void report(Context c, String message) {
        prefs(c).edit().putString(STATUS, message).remove("openTask").apply();
    }

    static void reportOpen(Activity window, String message) {
        prefs(window).edit().putString(STATUS, message).putInt("openTask", window.getTaskId()).apply();
    }

    static Display[] displays(Context c) {
        return c.getSystemService(DisplayManager.class).getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
    }

    static void open(Activity phone, Display glasses) {
        if (phone.getDisplay() == null || phone.getDisplay().getDisplayId() != Display.DEFAULT_DISPLAY) {
            report(phone, "Open Small Screen on the phone. Turn DeX off and use screen mirroring.");
            return;
        }
        closeViews(phone, -1);
        Intent stage = new Intent(phone, MovieWindow.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                .putExtra(DISPLAY, glasses == null ? -1 : glasses.getDisplayId());
        phone.startActivity(stage);
    }

    static void closeViews(Context context, int onlyTask) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        for (ActivityManager.AppTask task : manager.getAppTasks()) {
            try {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                if (onlyTask >= 0 && info.taskId != onlyTask) continue;
                ComponentName component = info.baseIntent.getComponent();
                if (component == null) continue;
                String name = component.getClassName();
                if (name.equals(MovieWindow.class.getName())) {
                    task.finishAndRemoveTask();
                }
            } catch (IllegalArgumentException ignored) {
                // Android already removed the task after a disconnect.
            }
        }
    }
}
