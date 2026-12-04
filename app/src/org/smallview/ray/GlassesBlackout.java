package org.smallview.ray;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceControl;

/** Black buffer, geometry and display attachment adapted from yumlevi/glasses-mode v0.4 (MIT). */
final class GlassesBlackout implements AutoCloseable {
    private final SurfaceControl layer;
    private Surface surface;

    GlassesBlackout() {
        int size = 16;
        layer = new SurfaceControl.Builder().setName("Small Screen phone shade")
                .setBufferSize(size, size).setFormat(PixelFormat.OPAQUE).setOpaque(true).build();
        try {
            surface = new Surface(layer);
            Canvas canvas = surface.lockCanvas(null);
            canvas.drawColor(Color.BLACK);
            surface.unlockCanvasAndPost(canvas);
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    SurfaceControl layer() { return layer; }

    void attach(AccessibilityService owner, SurfaceControl.Transaction flags) {
        try (SurfaceControl.Transaction t = flags) {
            t.setPosition(layer, -8000, -8000).setScale(layer, 1000f, 1000f)
                    .setLayer(layer, Integer.MAX_VALUE).setVisibility(layer, true).apply();
        }
        owner.attachAccessibilityOverlayToDisplay(Display.DEFAULT_DISPLAY, layer);
    }

    @Override public void close() {
        try (SurfaceControl.Transaction t = new SurfaceControl.Transaction()) {
            t.reparent(layer, null).apply();
        } catch (RuntimeException alreadyDetached) {
            android.util.Log.w("SmallScreen", "Phone shade was already detached", alreadyDetached);
        } finally {
            layer.release();
            if (surface != null) surface.release();
        }
    }
}
