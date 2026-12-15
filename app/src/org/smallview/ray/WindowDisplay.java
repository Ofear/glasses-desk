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
            RETURN = BACK + 1,
            FOCUS = RETURN + 1;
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
    private boolean windowedBack;
    private final android.graphics.Point displaySize = new android.graphics.Point();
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

    private void run() throws Exception {
        Bundle spec = call("content.surface", null);
        if (spec == null) return;
        pkg = spec.getString("package");
        uid = spec.getInt("uid");
        task = spec.getInt("task");
        int picker = spec.getInt("picker");
        boolean carousel = spec.getBoolean("carousel");
        original = spec.getParcelable("frame");
        if (pkg == null
                || original == null
                || !canMove(picker, carousel)
                || !canShow(0, task)) return;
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
            if (call("content.allowed", check) == null || !canMove(picker, carousel)
                    || (carousel && !canShow(0, task)))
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
                        || !canShow(displayId, 0)) break;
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
                    if (returnFullscreen || !owner.isBinderAlive()
                            || (current != null && current.getBoolean("returnFullscreen")))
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

    private boolean canShow(int display, int window) throws Exception {
        WindowProtection.State state = WindowProtection.current().state(display, window);
        if (state == WindowProtection.State.PROTECTED) call("content.protected", null);
        return state == WindowProtection.State.CLEAR;
    }

    private boolean canMove(int picker, boolean carousel) throws Exception {
        return carousel ? tasks.visibleCarouselWindow(pkg, uid, task, picker) : tasks.selected(pkg, uid, task, picker);
    }

    private static boolean validSize(int w, int h, int dpi) {
        return w > 0 && h > 0 && w <= 4096 && h <= 4096 && dpi >= 72 && dpi <= 1600;
    }

    private void send(InputEvent event) throws Exception {
        setDisplay.invoke(event, displayId);
        if (!Boolean.TRUE.equals(inject.invoke(input, event, 0, uid)))
            android.util.Log.i("SmallScreen", "The app did not take the touch on its display.");
    }

    private void useWindowBounds() throws Exception {
        display.getDisplay().getRealSize(displaySize);
        tasks.displayLayout(pkg, uid, task, displayId, new Rect(0, 0, displaySize.x, displaySize.y));
    }

    private boolean prepareWindowedBack() {
        try {
            if (tasks.modeOnDisplay(pkg, uid, task, displayId) != 1
                    || !WindowProtection.hidesSystemBars(displayId, task)) return false;
            useWindowBounds();
            long deadline = SystemClock.uptimeMillis() + 500;
            do {
                SystemClock.sleep(100);
                if (tasks.modeOnDisplay(pkg, uid, task, displayId) == 6) {
                    windowedBack = true;
                    SystemClock.sleep(180);
                    return true;
                }
            } while (SystemClock.uptimeMillis() < deadline);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError unavailable) {
            android.util.Log.i("SmallScreen", "Use normal Back on this display", unavailable);
        }
        return false;
    }

    private void back() throws Exception {
        if (!tasks.onDisplay(pkg, uid, task, displayId)) return;
        boolean changed = prepareWindowedBack();
        if (!tasks.onDisplay(pkg, uid, task, displayId)) return;
        long now = SystemClock.uptimeMillis();
        for (int action = KeyEvent.ACTION_DOWN; action <= KeyEvent.ACTION_UP; action++) {
            KeyEvent event = new KeyEvent(now, SystemClock.uptimeMillis(), action, KeyEvent.KEYCODE_BACK, 0,
                    0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD);
            setDisplay.invoke(event, displayId);
            if (!Boolean.TRUE.equals(inject.invoke(input, event, 2, uid))) {
                if (changed && tasks.onDisplay(pkg, uid, task, displayId)) {
                    tasks.displayLayout(pkg, uid, task, displayId, null);
                    windowedBack = false;
                }
                return;
            }
        }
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
                    if (validSize(w, h, dpi)) {
                        display.resize(w, h, dpi);
                        if (windowedBack && tasks.modeOnDisplay(pkg, uid, task, displayId) == 6)
                            tasks.displayLayout(pkg, uid, task, displayId, new Rect(0, 0, w, h));
                    }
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
                    back();
                    break;
                case FOCUS:
                    try {
                        tasks.focusDisplayTask(pkg, uid, task, displayId);
                    } catch (Exception unavailable) {
                        android.util.Log.i("SmallScreen", "Android kept focus on its current display.");
                    }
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
