package org.smallview.ray;

import android.app.ActivityManager;
import android.content.AttributionSource;
import android.content.Context;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.*;
import android.view.*;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

/** Owns one Android display for the window selected on the paired phone. */
public final class WindowDisplay extends Binder {
    static final int RESIZE = FIRST_CALL_TRANSACTION,
            TOUCH = RESIZE + 1,
            BACK = TOUCH + 1,
            RETURN = BACK + 1;
    private final CountDownLatch stop = new CountDownLatch(1);
    private final Context context;
    private final int user;
    private final String key;
    private final int controllerUid;
    private final TaskControl tasks;
    private VirtualDisplay display;
    private int displayId, task, uid;
    private String pkg;
    private Rect original;
    private boolean returnFullscreen;
    private Object input;
    private Method inject, setDisplay;

    private WindowDisplay(Context context, int user, String key) throws Exception {
        this.context = context;
        this.user = user;
        this.key = key;
        controllerUid =
                (Integer)
                        android.content.pm.PackageManager.class
                                .getMethod(
                                        "getPackageUidAsUser", String.class, int.class, int.class)
                                .invoke(context.getPackageManager(), "org.smallview.ray", 0, user);
        tasks = new TaskControl();
    }

    private Bundle call(String method, Bundle args) throws Exception {
        String authority = BlackoutProvider.URI.getAuthority();
        Class<?> am = Class.forName("android.app.IActivityManager");
        Object manager = ActivityManager.class.getMethod("getService").invoke(null);
        IBinder handle = new Binder();
        Object holder =
                am.getMethod(
                                "getContentProviderExternal",
                                String.class,
                                int.class,
                                IBinder.class,
                                String.class)
                        .invoke(manager, authority, user, handle, "Small Screen content display");
        if (holder == null) return null;
        try {
            Object provider = holder.getClass().getField("provider").get(holder);
            AttributionSource shell =
                    new AttributionSource.Builder(android.os.Process.myUid())
                            .setPackageName("com.android.shell")
                            .build();
            return (Bundle)
                    Class.forName("android.content.IContentProvider")
                            .getMethod(
                                    "call",
                                    AttributionSource.class,
                                    String.class,
                                    String.class,
                                    String.class,
                                    Bundle.class)
                            .invoke(provider, shell, authority, method, key, args);
        } finally {
            am.getMethod(
                            "removeContentProviderExternalAsUser",
                            String.class,
                            IBinder.class,
                            int.class)
                    .invoke(manager, authority, handle, user);
        }
    }

    private static boolean protectedWindow(int display, int task, boolean wholeDisplay)
            throws Exception {
        ProcessBuilder command =
                new ProcessBuilder("/system/bin/dumpsys", "-t", "1", "window", "visible-apps");
        java.lang.Process dump = command.start();
        boolean onDisplay = false, matches = false, secure = false;
        try (java.io.BufferedReader lines =
                new java.io.BufferedReader(new java.io.InputStreamReader(dump.getInputStream()))) {
            for (String line; (line = lines.readLine()) != null; ) {
                String value = line.trim();
                if (value.startsWith("Window #")) {
                    if (onDisplay && (wholeDisplay || matches) && secure) return true;
                    onDisplay = false;
                    matches = false;
                    secure = false;
                } else if (value.startsWith("mDisplayId=")) {
                    onDisplay = value.startsWith("mDisplayId=" + display + " ");
                    matches = value.contains(" rootTaskId=" + task + " ");
                } else if (value.startsWith("fl="))
                    secure = (" " + value.substring(3) + " ").contains(" SECURE ");
            }
            return (onDisplay && (wholeDisplay || matches) && secure) || dump.waitFor() != 0;
        } finally {
            dump.destroy();
        }
    }

    private void run() throws Exception {
        Bundle spec = call("content.surface", null);
        if (spec == null) return;
        pkg = spec.getString("package");
        uid = spec.getInt("uid");
        task = spec.getInt("task");
        int picker = spec.getInt("picker");
        original = spec.getParcelable("frame");
        boolean allowPlayback = TaskPlayback.allowsHostedPlayback(pkg);
        if (pkg == null
                || original == null
                || CurveScene.protectedApp(pkg)
                || !tasks.selected(pkg, uid, task, picker)
                || (!allowPlayback && TaskPlayback.reported(pkg, uid))
                || protectedWindow(0, task, false)) return;
        Surface surface = spec.getParcelable("surface");
        IBinder owner = spec.getBinder("owner");
        if (surface == null || owner == null) return;
        owner.linkToDeath(stop::countDown, 0);
        int w = spec.getInt("width"), h = spec.getInt("height"), dpi = spec.getInt("density");
        if (!validSize(w, h, dpi)) return;
        boolean moved = false;
        boolean hidden = false;
        try {
            int trusted =
                    DisplayManager.class.getField("VIRTUAL_DISPLAY_FLAG_TRUSTED").getInt(null);
            display =
                    context.getSystemService(DisplayManager.class)
                            .createVirtualDisplay(
                                    "Small Screen · " + pkg,
                                    w,
                                    h,
                                    dpi,
                                    surface,
                                    DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                                            | DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                                            | trusted);
            if (display == null) return;
            displayId = display.getDisplay().getDisplayId();
            Bundle check = new Bundle();
            check.putInt("display", displayId);
            if (call("content.allowed", check) == null || !tasks.selected(pkg, uid, task, picker))
                return;
            Class<?> service = Class.forName("android.os.ServiceManager");
            Object token = service.getMethod("getService", String.class).invoke(null, "input");
            Class<?> iface = Class.forName("android.hardware.input.IInputManager");
            input =
                    Class.forName(iface.getName() + "$Stub")
                            .getMethod("asInterface", IBinder.class)
                            .invoke(null, token);
            inject =
                    iface.getMethod(
                            "injectInputEventToTarget", InputEvent.class, int.class, int.class);
            setDisplay = InputEvent.class.getMethod("setDisplayId", int.class);
            tasks.moveDisplay(task, displayId);
            moved = true;
            tasks.displayLayout(pkg, uid, task, displayId, null);
            if (!tasks.onDisplay(pkg, uid, task, displayId)) return;
            Bundle connected = new Bundle();
            connected.putBinder("control", this);
            if (call("content.ready", connected) == null) return;
            System.out.println("CONTENT_READY");
            System.out.flush();
            Thread reader =
                    new Thread(
                            () -> {
                                try {
                                    System.in.read();
                                } catch (java.io.IOException ignored) {
                                }
                                stop.countDown();
                            });
            reader.setDaemon(true);
            reader.start();
            while (!stop.await(1, java.util.concurrent.TimeUnit.SECONDS)) {
                if (!owner.isBinderAlive()) break;
                int visible = tasks.visibleTaskOnDisplay(displayId);
                if (visible == -1) {
                    if (stop.await(200, java.util.concurrent.TimeUnit.MILLISECONDS)) break;
                    visible = tasks.visibleTaskOnDisplay(displayId);
                    hidden = visible == -1;
                }
                if (visible != task
                        || !tasks.onDisplay(pkg, uid, task, displayId)
                        || protectedWindow(displayId, task, true)
                        || (!allowPlayback && TaskPlayback.reported(pkg, uid))) break;
            }
        } finally {
            try {
                if (moved && tasks.onDisplay(pkg, uid, task, displayId)) {
                    Bundle current = null;
                    try {
                        current = call("content.frame", null);
                    } catch (Exception controllerClosed) {
                        /* Use the last frame sent by the controller. */
                    }
                    Rect last = current == null ? null : current.getParcelable("frame");
                    tasks.moveDisplay(task, 0);
                    if (returnFullscreen || (current != null && current.getBoolean("returnFullscreen")))
                        tasks.restorePhone(pkg, uid, task);
                    else {
                        tasks.displayLayout(pkg, uid, task, 0, last == null ? original : last);
                        if (hidden) tasks.lowerGuest(pkg, uid, task);
                    }
                }
                if (moved && (hidden || !tasks.onDisplay(pkg, uid, task, 0))) {
                    call("content.gone", null);
                }
            } finally {
                if (display != null) display.release();
                surface.release();
            }
        }
    }

    private static boolean validSize(int w, int h, int dpi) {
        return w > 0 && h > 0 && w <= 4096 && h <= 4096 && dpi >= 72 && dpi <= 1600;
    }

    private void send(InputEvent event) throws Exception {
        setDisplay.invoke(event, displayId);
        if (!Boolean.TRUE.equals(inject.invoke(input, event, 0, uid)))
            android.util.Log.i("SmallScreen", "The app did not take the touch on its display.");
    }

    @Override
    protected synchronized boolean onTransact(int code, Parcel data, Parcel reply, int flags)
            throws RemoteException {
        if (getCallingUid() != controllerUid || display == null || stop.getCount() == 0)
            return false;
        long identity = clearCallingIdentity();
        try {
            switch (code) {
                case RESIZE:
                    int w = data.readInt(), h = data.readInt(), dpi = data.readInt();
                    if (validSize(w, h, dpi)) display.resize(w, h, dpi);
                    break;
                case TOUCH:
                    MotionEvent touch = MotionEvent.CREATOR.createFromParcel(data);
                    try {
                        if (touch.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) send(touch);
                    } finally {
                        touch.recycle();
                    }
                    break;
                case BACK:
                    long now = SystemClock.uptimeMillis();
                    send(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0));
                    send(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0));
                    break;
                case RETURN:
                    original = Rect.CREATOR.createFromParcel(data);
                    returnFullscreen = data.readBoolean();
                    stop.countDown();
                    break;
                default:
                    return false;
            }
            return true;
        } catch (Exception unavailable) {
            stop.countDown();
            return false;
        } finally {
            restoreCallingIdentity(identity);
        }
    }

    public static void main(String[] args) {
        if (android.os.Process.myUid() != 2000 || args.length != 2) return;
        try {
            String key = UUID.fromString(args[1]).toString();
            Looper.prepareMainLooper();
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("systemMain").invoke(null);
            Context system = (Context) at.getMethod("getSystemContext").invoke(thread);
            new WindowDisplay(
                            system.createPackageContext("com.android.shell", 0),
                            Integer.parseInt(args[0]),
                            key)
                    .run();
        } catch (Exception | LinkageError e) {
            android.util.Log.w("SmallScreen", "Content display unavailable", e);
        }
    }
}
