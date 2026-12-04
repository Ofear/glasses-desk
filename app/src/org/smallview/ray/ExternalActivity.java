package org.smallview.ray;

import android.app.Activity;
import android.os.Bundle;
import android.hardware.display.DisplayManager;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

abstract class ExternalActivity extends Activity implements DisplayManager.DisplayListener {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getSystemService(DisplayManager.class).registerDisplayListener(this, null);
        WindowInsetsController bars = getWindow().getDecorView().getWindowInsetsController();
        if (bars != null) {
            bars.hide(WindowInsets.Type.systemBars());
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    @Override public void onDisplayAdded(int id) {}
    @Override public void onDisplayChanged(int id) {}
    @Override public void onDisplayRemoved(int id) {
        if (id == getIntent().getIntExtra(Session.DISPLAY, -1)) {
            Session.report(this, "Glasses disconnected.");
            finishAndRemoveTask();
        }
    }

    @Override protected void onDestroy() {
        getSystemService(DisplayManager.class).unregisterDisplayListener(this);
        super.onDestroy();
    }
}
