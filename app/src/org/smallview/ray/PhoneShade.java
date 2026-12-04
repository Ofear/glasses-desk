package org.smallview.ray;

import android.app.ActivityManager;
import android.content.AttributionSource;
import android.os.Binder;
import android.os.IBinder;
import android.os.Bundle;
import android.view.SurfaceControl;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import java.io.BufferedReader;
import java.io.InputStreamReader;

public final class PhoneShade {
    private static volatile long lastPulse;

    public static void main(String[] args) {
        if (android.os.Process.myUid() != 2000 || (args.length != 1 && args.length != 3)) return;
        try {
            Looper.prepareMainLooper();
            int id = Integer.parseInt(args[0]);
            if (id <= Display.DEFAULT_DISPLAY) return;
            Object glasses = displayInfo(id);
            String uniqueId = (String) glasses.getClass().getField("uniqueId").get(glasses);
            if (!isLiveMirror(id, uniqueId)) return;
            if (args.length == 1) {
                if (glasses.getClass().getField("type").getInt(glasses) == 5)
                    legacyVirtualMirror(id, uniqueId);
                return;
            }
            markBuffer(Integer.parseInt(args[1]), args[2]);
            System.out.println("SHADE_READY");
        } catch (Exception | LinkageError e) {
            android.util.Log.w("SmallScreen", "Phone shade stopped", e);
            System.out.println("UNAVAILABLE");
        }
    }

    private static void markBuffer(int user, String session) throws Exception {
        String authority = BlackoutProvider.URI.getAuthority();
        if (user < 0) throw new IllegalArgumentException("Invalid phone user");
        IBinder token = new Binder();
        Class<?> am = Class.forName("android.app.IActivityManager");
        Object manager = ActivityManager.class.getMethod("getService").invoke(null);
        Object holder = am.getMethod("getContentProviderExternal", String.class, int.class, IBinder.class,
                String.class).invoke(manager, authority, user, token, "Small Screen phone shade");
        if (holder == null) throw new IllegalStateException("Phone shade is closed");
        Bundle result;
        try {
            Object provider = holder.getClass().getField("provider").get(holder);
            AttributionSource caller = new AttributionSource.Builder(android.os.Process.myUid())
                    .setPackageName("com.android.shell").build();
            java.lang.reflect.Method call = Class.forName("android.content.IContentProvider")
                    .getMethod("call", AttributionSource.class, String.class, String.class, String.class, Bundle.class);
            result = (Bundle) call.invoke(provider, caller, authority, "buffer", session, null);
            if (result == null) throw new IllegalStateException("Shade request ended");
            SurfaceControl layer = result.getParcelable("layer");
            if (layer == null) throw new IllegalStateException("Missing black buffer");
            try (SurfaceControl.Transaction flags = new SurfaceControl.Transaction()) {
                SurfaceControl.Transaction.class.getMethod("setSkipScreenshot", SurfaceControl.class, boolean.class)
                        .invoke(flags, layer, true);
                Bundle extras = new Bundle();
                extras.putParcelable("flags", flags);
                if (call.invoke(provider, caller, authority, "flags", session, extras) == null)
                    throw new IllegalStateException("Shade request ended");
            } finally { layer.release(); }
        } finally {
            am.getMethod("removeContentProviderExternalAsUser", String.class, IBinder.class, int.class)
                    .invoke(manager, authority, token, user);
        }
    }

    // Android 12 and 13 do not have the accessibility display attachment. Keep their virtual mirror path.
    private static void legacyVirtualMirror(int id, String uniqueId) throws Exception {
        SurfaceControl.Builder builder = new SurfaceControl.Builder().setName("Small Screen phone shade");
        SurfaceControl.Builder.class.getMethod("setColorLayer").invoke(builder);
        SurfaceControl layer = builder.build();
        try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
            Class<SurfaceControl.Transaction> type = SurfaceControl.Transaction.class;
            type.getMethod("setLayerStack", SurfaceControl.class, int.class).invoke(tx, layer, 0);
            type.getMethod("setSkipScreenshot", SurfaceControl.class, boolean.class).invoke(tx, layer, true);
            type.getMethod("setColor", SurfaceControl.class, float[].class).invoke(tx, layer, new float[]{0,0,0});
            android.graphics.Rect cover = new android.graphics.Rect(0, 0, 16384, 16384);
            if (android.os.Build.VERSION.SDK_INT >= 33) tx.setCrop(layer, cover);
            else type.getMethod("setWindowCrop", SurfaceControl.class, android.graphics.Rect.class).invoke(tx, layer, cover);
            tx.setLayer(layer, Integer.MAX_VALUE).setVisibility(layer, true).apply();
            try { waitForRelease(id, uniqueId); } finally { tx.setVisibility(layer, false).apply(); }
        } finally { layer.release(); }
    }

    private static void waitForRelease(int id, String uniqueId) throws Exception {
        lastPulse = SystemClock.elapsedRealtime();
        Thread input = new Thread(() -> {
            try {
                int c;
                while ((c = System.in.read()) != -1 && c != 'q') {
                    if (c == '.') lastPulse = SystemClock.elapsedRealtime();
                }
            } catch (java.io.IOException closed) {
                // Closing the paired connection also restores the phone.
            } finally { lastPulse = 0; }
        }, "Panel input");
        input.setDaemon(true);
        input.start();
        System.out.println("SHADE_READY");
        System.out.flush();
        long checked = SystemClock.elapsedRealtime();
        while (lastPulse != 0 && SystemClock.elapsedRealtime() - lastPulse < 4000) {
            Thread.sleep(100);
            if (SystemClock.elapsedRealtime() - checked >= 1500) {
                if (!isLiveMirror(id, uniqueId)) return;
                checked = SystemClock.elapsedRealtime();
            }
        }
    }

    private static Object displayInfo(int id) throws ReflectiveOperationException {
        Class<?> manager = Class.forName("android.hardware.display.DisplayManagerGlobal");
        Object instance = manager.getMethod("getInstance").invoke(null);
        Object info = manager.getMethod("getDisplayInfo", int.class).invoke(instance, id);
        if (info == null) throw new IllegalStateException("Display disconnected");
        return info;
    }

    private static boolean isLiveMirror(int id, String uniqueId) throws Exception {
        Object info = displayInfo(id);
        Class<?> type = info.getClass();
        if (uniqueId == null || !uniqueId.equals(type.getField("uniqueId").get(info))
                || type.getField("state").getInt(info) != Display.STATE_ON) return false;
        int kind = type.getField("type").getInt(info);
        if (kind == 2) return true; // Glasses Mode accepts the connected external display.
        if (kind != 5) return false;
        Process dump = new ProcessBuilder("/system/bin/dumpsys", "-t", "2", "display").start();
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(dump.getInputStream()))) {
            return MirrorTarget.copiesPhone(lines, uniqueId, id);
        } finally { dump.destroy(); }
    }
}
