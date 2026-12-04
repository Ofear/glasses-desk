package org.smallview.ray;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;

final class WindowLayout {
    private WindowLayout() {}

    static void save(MovieWindow owner, String pkg, Rect actual, int width, int height) {
        if (actual.isEmpty() || width <= 0 || height <= 0) return;
        SharedPreferences.Editor edit = Session.prefs(owner).edit();
        String key = "layout." + pkg;
        if (actual.equals(owner.defaultWindow())) edit.remove(key);
        else edit.putString(key, width + " " + height + " " + actual.flattenToString());
        edit.apply();
    }

    static Rect restore(Context context, String pkg, int width, int height) {
        String entry = Session.prefs(context).getString("layout." + pkg, "");
        String[] part = entry.split(" ", 3);
        if (part.length != 3 || width <= 0 || height <= 0) return null;
        try {
            int oldWidth = Integer.parseInt(part[0]), oldHeight = Integer.parseInt(part[1]);
            Rect box = Rect.unflattenFromString(part[2]);
            if (oldWidth <= 0 || oldHeight <= 0 || box == null || box.isEmpty()) return null;
            float x = (float)width / oldWidth, y = (float)height / oldHeight;
            Rect scaled = new Rect(Math.round(box.left*x), Math.round(box.top*y),
                    Math.round(box.right*x), Math.round(box.bottom*y));
            return scaled.intersect(0, 0, width, height) ? scaled : null;
        } catch (NumberFormatException invalid) { return null; }
    }

    static void clear(Context context, String pkg) {
        Session.prefs(context).edit().remove("layout." + pkg).apply();
    }

    static boolean whole(Context context, String pkg) {
        SharedPreferences prefs = Session.prefs(context);
        boolean hasOldChromeSize = ChromeZoom.usesWindowSize(pkg,android.os.Build.VERSION.SDK_INT)
                && prefs.contains("text." + pkg);
        return prefs.getBoolean("whole." + pkg,hasOldChromeSize);
    }

    static void whole(Context context, String pkg, boolean value) {
        Session.prefs(context).edit().putBoolean("whole." + pkg,value).apply();
    }

    static int text(Context context, String pkg) {
        SharedPreferences prefs = Session.prefs(context);
        int defaultText = ChromeZoom.usesWindowSize(pkg,android.os.Build.VERSION.SDK_INT)
                ? 100 : prefs.getInt("contentPercent",65);
        return prefs.getInt("text." + pkg, defaultText);
    }

    static void text(Context context, String pkg, int percent) {
        Session.prefs(context).edit().putInt("text." + pkg, percent).apply();
    }
}
