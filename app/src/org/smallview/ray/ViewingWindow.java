package org.smallview.ray;

import android.graphics.Rect;

final class ViewingWindow {
    final String pkg;
    final int uid, id;
    final Rect bounds;
    int pickerWidth;
    boolean minimized;
    boolean returningToPhone;
    ContentPane pane;

    ViewingWindow(String pkg, int uid, int id, Rect bounds) {
        this.pkg = pkg;
        this.uid = uid;
        this.id = id;
        this.bounds = new Rect(bounds);
    }
}
