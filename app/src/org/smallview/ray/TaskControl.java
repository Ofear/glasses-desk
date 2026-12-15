package org.smallview.ray;

import android.app.ActivityManager.RunningTaskInfo;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Android task operations for apps opened by the current Small Screen session. */
public final class TaskControl {
    private final Class<?> info = Class.forName("android.app.TaskInfo");
    private final Class<?> token = Class.forName("android.window.WindowContainerToken");
    private final Class<?> changes = Class.forName("android.window.WindowContainerTransaction");
    private final Class<?> organizer = Class.forName("android.window.WindowOrganizer");
    private final Class<?> manager = Class.forName("android.app.ActivityTaskManager");
    private final Object tasks = manager.getMethod("getInstance").invoke(null);

    TaskControl() throws ReflectiveOperationException {}

    @SuppressWarnings("unchecked")
    private List<RunningTaskInfo> list() throws Exception {
        return (List<RunningTaskInfo>)manager.getMethod("getTasks", int.class).invoke(tasks, 100);
    }

    private boolean phone(RunningTaskInfo t) throws Exception {
        return info.getField("displayId").getInt(t) == 0;
    }

    private boolean owned(RunningTaskInfo t, String pkg, int uid) throws Exception {
        ActivityInfo top = (ActivityInfo)info.getField("topActivityInfo").get(t);
        return top != null && top.applicationInfo.uid == uid && pkg.equals(top.packageName);
    }

    private Rect bounds(RunningTaskInfo t) throws Exception {
        Configuration config = (Configuration)info.getField("configuration").get(t);
        Object wc = Configuration.class.getField("windowConfiguration").get(config);
        return (Rect)wc.getClass().getMethod("getBounds").invoke(wc);
    }

    private void change(RunningTaskInfo t, String op, Rect box) throws Exception {
        Object handle = info.getField("token").get(t);
        Object edit = changes.getConstructor().newInstance();
        if (box != null) {
            if ((int)info.getMethod("getWindowingMode").invoke(t) != 6)
                changes.getMethod("setWindowingMode", token, int.class).invoke(edit, handle, 6);
            changes.getMethod("setBounds", token, Rect.class).invoke(edit, handle, box);
        } else {
            changes.getMethod("reorder", token, boolean.class).invoke(edit, handle, "raise".equals(op));
        }
        organizer.getMethod("applyTransaction", changes).invoke(organizer.getConstructor().newInstance(), edit);
    }

    private RunningTaskInfo targetFor(String op, String pkg, int uid, int id, int picker) throws Exception {
        boolean session = false;
        RunningTaskInfo target = null;
        for (RunningTaskInfo t : list()) {
            if (!phone(t) || t.topActivity == null) continue;
            if (t.taskId == picker) {
                session = "org.smallview.ray".equals(t.topActivity.getPackageName())
                        && MovieWindow.class.getName().equals(t.topActivity.getClassName());
                continue;
            }
            boolean focused = info.getField("isFocused").getBoolean(t);
            if ("focus".equals(op) && focused) target = t;
            else if ((id <= 0 ? focused : t.taskId == id) && owned(t, pkg, uid)
                    && ("raise".equals(op) || "exists".equals(op) || focused)) target = t;
        }
        return session ? target : null;
    }

    private TaskWindow focusedInput(String pkg, int uid, int id) throws Exception {
        Process dump = new ProcessBuilder("/system/bin/dumpsys", "-t", "1", "window", "visible-apps").start();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(dump.getInputStream()))) {
            StringBuilder text = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null && text.length() < 1024 * 1024) text.append(line).append('\n');
            TaskWindow focus = TaskWindow.read(text.toString(),pkg,uid);
            return focus.task == id && focus.ownsFocus ? focus : null;
        } finally { dump.destroy(); }
    }

    private static final class PhoneKeys {
        private final Object input;
        private final java.lang.reflect.Method send;
        private final java.lang.reflect.Method onDisplay;

        PhoneKeys() throws ReflectiveOperationException {
            Class<?> binder = Class.forName("android.os.ServiceManager");
            Object service = binder.getMethod("getService", String.class).invoke(null, "input");
            Class<?> iface = Class.forName("android.hardware.input.IInputManager");
            input = Class.forName(iface.getName() + "$Stub").getMethod("asInterface",
                    android.os.IBinder.class).invoke(null, service);
            send = iface.getMethod("injectInputEventToTarget",
                    android.view.InputEvent.class, int.class, int.class);
            onDisplay = android.view.InputEvent.class.getMethod("setDisplayId", int.class);
        }

        boolean press(int key, int modifiers, int uid) throws ReflectiveOperationException {
            long now = SystemClock.uptimeMillis();
            for (int action = android.view.KeyEvent.ACTION_DOWN; action <= android.view.KeyEvent.ACTION_UP; action++) {
                android.view.KeyEvent event = new android.view.KeyEvent(now, SystemClock.uptimeMillis(),
                        action, key, 0, modifiers,
                        android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_KEYBOARD);
                onDisplay.invoke(event, 0);
                if (!Boolean.TRUE.equals(send.invoke(input, event, 2, uid))) return false;
            }
            return true;
        }
    }

    boolean selected(String pkg, int uid, int id, int picker) throws Exception {
        return id > 0 && id != picker && targetFor("inspect", pkg, uid, id, picker) != null
                && focusedInput(pkg, uid, id) != null;
    }

    boolean visibleCarouselWindow(String pkg, int uid, int id, int picker) throws Exception {
        if (id <= 0 || id == picker) return false;
        RunningTaskInfo target = targetFor("exists", pkg, uid, id, picker);
        return target != null && info.getField("isVisible").getBoolean(target)
                && (int)info.getMethod("getWindowingMode").invoke(target) == 6;
    }

    void focusDisplayTask(String pkg, int uid, int id, int display) throws Exception {
        if (displayTask(pkg, uid, id, display) != null) focusTask(id);
    }

    private void focusTask(int id) throws Exception {
        Object service = manager.getMethod("getService").invoke(null);
        Class.forName("android.app.IActivityTaskManager").getMethod("setFocusedTask", int.class)
                .invoke(service, id);
    }

    private RunningTaskInfo displayTask(String pkg, int uid, int id, int display) throws Exception {
        for (RunningTaskInfo task : list())
            if (task.taskId == id && info.getField("displayId").getInt(task) == display && owned(task,pkg,uid)) return task;
        return null;
    }

    boolean onDisplay(String pkg, int uid, int id, int display) throws Exception {
        return displayTask(pkg,uid,id,display) != null;
    }

    void moveDisplay(int id, int display) throws Exception {
        Class.forName("android.app.IActivityTaskManager").getMethod("moveRootTaskToDisplay",int.class,int.class)
                .invoke(manager.getMethod("getService").invoke(null),id,display);
    }

    int visibleTaskOnDisplay(int display) throws Exception {
        for (RunningTaskInfo task : list()) {
            if (info.getField("displayId").getInt(task)==display && info.getField("isVisible").getBoolean(task))
                return task.taskId;
        }
        return -1;
    }

    void lowerGuest(String pkg,int uid,int id) throws Exception {
        RunningTaskInfo task=displayTask(pkg,uid,id,0);
        if (task!=null) change(task,"lower",null);
    }

    void displayLayout(String pkg, int uid, int id, int display, Rect box) throws Exception {
        RunningTaskInfo task = displayTask(pkg,uid,id,display);
        if (task == null) return;
        Object handle = info.getField("token").get(task);
        Object edit = changes.getConstructor().newInstance();
        changes.getMethod("setWindowingMode",token,int.class).invoke(edit,handle,box == null ? 1 : 6);
        changes.getMethod("setBounds",token,Rect.class).invoke(edit,handle,box);
        organizer.getMethod("applyTransaction",changes).invoke(organizer.getConstructor().newInstance(),edit);
        if (display == 0 && box != null) {
            // Samsung can keep a fullscreen touch area after a task returns to the phone.
            try {
                Object service = manager.getMethod("getService").invoke(null);
                int mode = manager.getField("RESIZE_MODE_USER_FORCED").getInt(null);
                Class.forName("android.app.IActivityTaskManager").getMethod("resizeTask", int.class, Rect.class, int.class)
                        .invoke(service, id, box, mode);
            } catch (ReflectiveOperationException | SecurityException unavailable) {
                android.util.Log.w("SmallScreen", "Could not refresh the returned task's touch area", unavailable);
            }
        }
    }

    void restorePhone(String pkg, int uid, int id) throws Exception {
        RunningTaskInfo task = displayTask(pkg, uid, id, 0);
        if (task == null) return;
        int mode = (int)info.getMethod("getWindowingMode").invoke(task);
        if (mode != 1 && mode != 6) return;
        Object handle = info.getField("token").get(task);
        Object edit = changes.getConstructor().newInstance();
        changes.getMethod("setWindowingMode", token, int.class).invoke(edit, handle, 1);
        changes.getMethod("setBounds", token, Rect.class).invoke(edit, handle, null);
        changes.getMethod("reorder", token, boolean.class).invoke(edit, handle, false);
        organizer.getMethod("applyTransaction", changes).invoke(organizer.getConstructor().newInstance(), edit);
    }

    int modeOnDisplay(String pkg, int uid, int id, int display) throws Exception {
        RunningTaskInfo task = displayTask(pkg, uid, id, display);
        return task == null ? -1 : (int)info.getMethod("getWindowingMode").invoke(task);
    }

    private boolean restoredOnPhone(String pkg, int uid, int id) throws Exception {
        for (RunningTaskInfo task : list()) {
            if (task.taskId == id && owned(task, pkg, uid)) {
                return phone(task) && (int)info.getMethod("getWindowingMode").invoke(task) != 6;
            }
        }
        return true;
    }

    private void reportFreeformTasks(String pkg, int uid, int picker) throws Exception {
        List<RunningTaskInfo> current = list();
        if (!current.stream().anyMatch(t -> t.taskId == picker && t.topActivity != null
                && MovieWindow.class.getName().equals(t.topActivity.getClassName())
                && "org.smallview.ray".equals(t.topActivity.getPackageName()))) return;
        StringBuilder result = new StringBuilder("TASKS");
        for (RunningTaskInfo task : current) {
            if (phone(task) && owned(task, pkg, uid) && (int)info.getMethod("getWindowingMode").invoke(task) == 6)
                result.append(' ').append(task.taskId);
        }
        System.out.println(result);
    }

    private void placeCarousel(String[] args, int picker, int focus) throws Exception {
        if ((args.length - 5) % 7 != 0) return;
        List<RunningTaskInfo> current = list();
        boolean active = false;
        for (RunningTaskInfo task : current) {
            if (task.taskId == picker && phone(task) && task.topActivity != null
                    && MovieWindow.class.getName().equals(task.topActivity.getClassName())
                    && "org.smallview.ray".equals(task.topActivity.getPackageName())
                    && info.getField("isVisible").getBoolean(task)) active = true;
        }
        if (!active) return;
        Object edit = changes.getConstructor().newInstance();
        boolean foundFocus = false;
        for (int i = 5; i < args.length; i += 7) {
            int id = Integer.parseInt(args[i]);
            String pkg = args[i+1];
            int uid = Integer.parseInt(args[i+2]);
            Rect box = new Rect(Integer.parseInt(args[i+3]), Integer.parseInt(args[i+4]),
                    Integer.parseInt(args[i+5]), Integer.parseInt(args[i+6]));
            if (box.left < 0 || box.top < 0 || box.right > 16384 || box.bottom > 16384 || id == picker) return;
            for (RunningTaskInfo task : current) {
                if (task.taskId != id || !phone(task) || !owned(task, pkg, uid)
                        || (int)info.getMethod("getWindowingMode").invoke(task) != 6) continue;
                Object handle = info.getField("token").get(task);
                if (!box.isEmpty()) changes.getMethod("setBounds", token, Rect.class).invoke(edit, handle, box);
                changes.getMethod("reorder", token, boolean.class).invoke(edit, handle, !box.isEmpty());
                foundFocus |= id == focus && !box.isEmpty();
                break;
            }
        }
        organizer.getMethod("applyTransaction", changes).invoke(organizer.getConstructor().newInstance(), edit);
        if (foundFocus) focusTask(focus);
        System.out.println("OK");
    }

    private void restoreSessionWindow(String pkg, int uid, int id, int picker) throws Exception {
        for (RunningTaskInfo task : list()) {
            if (task.taskId != picker || task.topActivity == null || !phone(task)
                    || !MovieWindow.class.getName().equals(task.topActivity.getClassName())
                    || !"org.smallview.ray".equals(task.topActivity.getPackageName())) continue;
            if (!restoredOnPhone(pkg, uid, id)) restorePhone(pkg, uid, id);
            if (restoredOnPhone(pkg, uid, id)) System.out.println("OK");
            return;
        }
    }

    private boolean atAppMinimum(RunningTaskInfo target, int picker, Rect wanted, Rect actual) throws Exception {
        if (actual.left != wanted.left || actual.top != wanted.top || actual.equals(wanted)) return false;
        try {
            RunningTaskInfo home = null;
            for (RunningTaskInfo t : list()) if (t.taskId == picker) home = t;
            if (home == null) return false;
            Configuration config = (Configuration)info.getField("configuration").get(home);
            int fallback = Math.round(info.getField("defaultMinSize").getInt(target) * config.densityDpi / 160f);
            int minWidth = info.getField("minWidth").getInt(target);
            int minHeight = info.getField("minHeight").getInt(target);
            int w = Math.max(wanted.width(), minWidth < 0 ? fallback : minWidth);
            int h = Math.max(wanted.height(), minHeight < 0 ? fallback : minHeight);
            return actual.width() >= wanted.width() && actual.height() >= wanted.height()
                    && Math.abs(actual.width() - w) <= 1 && Math.abs(actual.height() - h) <= 1;
        } catch (ReflectiveOperationException unavailable) { return false; }
    }

    private void gestures(String pkg, int uid, int id, int picker) throws Exception {
        if (id <= 0 || id == picker) return;
        java.io.BufferedReader input = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
        Object service = manager.getMethod("getService").invoke(null);
        java.lang.reflect.Method resize = Class.forName("android.app.IActivityTaskManager")
                .getMethod("resizeTask", int.class, Rect.class, int.class);
        int mode = manager.getField("RESIZE_MODE_USER").getInt(null);
        java.lang.reflect.Method actualBounds = manager.getMethod("getTaskBounds", int.class);
        long checkPlaybackAfter = 0;
        boolean playing = true;
        CompletableFuture<Boolean> playbackCheck = null;
        for (String line; (line = input.readLine()) != null;) {
            if (!line.matches("[0-9]{1,5}( [0-9]{1,5}){3}")) return;
            RunningTaskInfo task = targetFor("move", pkg, uid, id, picker);
            if (task == null || (int)info.getMethod("getWindowingMode").invoke(task) != 6) return;
            String[] xy = line.split(" ");
            Rect box = new Rect(Integer.parseInt(xy[0]), Integer.parseInt(xy[1]),
                    Integer.parseInt(xy[2]), Integer.parseInt(xy[3]));
            if (box.isEmpty() || box.right > 16384 || box.bottom > 16384) return;
            Rect before = bounds(task);
            boolean changesSize = box.width() != before.width() || box.height() != before.height();
            if (changesSize) {
                if (playbackCheck != null && playbackCheck.isDone()) {
                    playing = playbackCheck.getNow(playing);
                    playbackCheck = null;
                }
                if (playbackCheck == null && SystemClock.uptimeMillis() >= checkPlaybackAfter) {
                    playbackCheck = CompletableFuture.supplyAsync(() -> TaskPlayback.reported(pkg, uid))
                            .exceptionally(failure -> true);
                    checkPlaybackAfter = SystemClock.uptimeMillis() + 1000;
                }
            }
            resize.invoke(service, id, box, mode);
            // The system can queue a resize behind the last one. Keep newer input in WindowMotion.
            long deadline = SystemClock.uptimeMillis() + 1200;
            Rect actual = (Rect)actualBounds.invoke(tasks, id);
            while (before.equals(actual) && !box.equals(actual)) {
                if (atAppMinimum(task, picker, box, actual)) break;
                if (SystemClock.uptimeMillis() >= deadline) return;
                SystemClock.sleep(8);
                actual = (Rect)actualBounds.invoke(tasks, id);
            }
            if (actual == null || actual.isEmpty()) return;
            // Give the player time to show frames between Android size changes.
            if (changesSize && playing) SystemClock.sleep(100);
            System.out.println("BOX " + actual.left + " " + actual.top + " " + actual.right + " " + actual.bottom);
            System.out.flush();
        }
    }

    private void run(String[] a) throws Exception {
        String op = a[0], pkg = a[2];
        int picker = Integer.parseInt(a[1]), uid = Integer.parseInt(a[3]), id = Integer.parseInt(a[4]);
        if ("carousel".equals(op)) { placeCarousel(a, picker, id); return; }
        if ("freeformTasks".equals(op)) { reportFreeformTasks(pkg, uid, picker); return; }
        if ("gesture".equals(op) && a.length == 5) { gestures(pkg, uid, id, picker); return; }
        boolean fit = "fit".equals(op), move = "move".equals(op), probe = "focus".equals(op);
        boolean chromeMenu = "chromeMenu".equals(op) && "com.android.chrome".equals(pkg);
        boolean restore = "restore".equals(op) && id > 0 && id != picker;
        if (restore) {
            restoreSessionWindow(pkg, uid, id, picker);
            return;
        }
        if (!(fit || move || probe || chromeMenu || "back".equals(op) || "inspect".equals(op) || "playing".equals(op) || "raise".equals(op) || "exists".equals(op) || "lower".equals(op) || "close".equals(op))) return;
        Rect box = null;
        if (fit || move) {
            if (a.length != 9) return;
            box = new Rect(Integer.parseInt(a[5]), Integer.parseInt(a[6]), Integer.parseInt(a[7]), Integer.parseInt(a[8]));
            if (box.isEmpty() || box.left < 0 || box.top < 0 || box.right > 16384 || box.bottom > 16384) return;
        }
        long end = SystemClock.elapsedRealtime() + (fit ? 7200 : move ? 1500 : 0);
        long nextResize = 0;
        int resizedTask = -1;
        do {
            RunningTaskInfo target = targetFor(op, pkg, uid, id, picker);
            if (target != null) {
                if ("exists".equals(op)) {
                    System.out.println(info.getField("isVisible").getBoolean(target) ? "VISIBLE" : "HIDDEN");
                    return;
                }
                if (probe) {
                    System.out.println("FOCUS " + target.taskId);
                    return;
                }
                if (box == null) {
                    if ("playing".equals(op)) {
                        if (TaskPlayback.reported(pkg,uid)) System.out.println("PLAYING");
                        return;
                    }
                    if ("inspect".equals(op)) {
                        System.out.println("BOUNDS " + bounds(target).flattenToString());
                        return;
                    }
                    if (chromeMenu || "back".equals(op)) {
                        TaskWindow focus = focusedInput(pkg, uid, id);
                        if (focus == null) return;
                        int keyCode = android.view.KeyEvent.KEYCODE_BACK;
                        if (chromeMenu) keyCode = android.view.KeyEvent.KEYCODE_MENU;
                        else if (focus.keyboardHasFocus()) keyCode = android.view.KeyEvent.KEYCODE_ESCAPE;
                        if (!chromeMenu && android.os.Build.VERSION.SDK_INT >= 33) {
                            if (!new PhoneKeys().press(keyCode, 0, uid)) return;
                        } else {
                            Process key = new ProcessBuilder("/system/bin/input", "-d", "0", "keyevent",
                                    Integer.toString(keyCode)).start();
                            if (key.waitFor() != 0) return;
                        }
                    } else if ("close".equals(op)) {
                        Object service = manager.getMethod("getService").invoke(null);
                        Object removed = Class.forName("android.app.IActivityTaskManager").getMethod("removeTask", int.class)
                                .invoke(service, target.taskId);
                        if (!Boolean.TRUE.equals(removed)) return;
                    } else if ("raise".equals(op)) {
                        focusTask(target.taskId);
                    } else change(target, op, null);
                    System.out.println("OK");
                    return;
                }
                if (info.getField("isVisible").getBoolean(target) && (int)info.getMethod("getWindowingMode").invoke(target) == 6) {
                    Rect actual = bounds(target);
                    if (box.equals(actual)) {
                        System.out.println("FITS " + target.taskId);
                        return;
                    }
                    if (fit && nextResize != 0
                            && atAppMinimum(target, picker, box, actual)) {
                        System.out.println("MIN " + target.taskId + " " + actual.left + " " + actual.top
                                + " " + actual.right + " " + actual.bottom);
                        return;
                    }
                }
                if (SystemClock.elapsedRealtime() >= nextResize) {
                    if (fit) {
                        resizedTask = target.taskId;
                        id = resizedTask;
                    }
                    if ((int)info.getMethod("getWindowingMode").invoke(target) != 6)
                        change(target, op, box);
                    manager.getMethod("resizeTask", int.class, Rect.class).invoke(tasks, target.taskId, box);
                    nextResize = SystemClock.elapsedRealtime() + 700;
                }
            }
            if (target == null && ("raise".equals(op) || "exists".equals(op))) {
                boolean session = false, exists = false;
                for (RunningTaskInfo t : list()) {
                    if (!phone(t)) continue;
                    exists |= t.taskId == id;
                    session |= t.taskId == picker && t.topActivity != null
                            && MovieWindow.class.getName().equals(t.topActivity.getClassName())
                            && "org.smallview.ray".equals(t.topActivity.getPackageName());
                }
                if (session && !exists) System.out.println("GONE");
            }
            if (!fit && !move) return;
            SystemClock.sleep(120);
        } while (SystemClock.elapsedRealtime() < end);
        if (resizedTask > 0) System.out.println("TASK " + resizedTask);
    }

    public static void main(String[] args) {
        if (android.os.Process.myUid() != 2000 || args.length < 5) return;
        try {
            Looper.prepareMainLooper();
            new TaskControl().run(args);
        } catch (Exception unavailable) {
            android.util.Log.w("SmallScreen", "Android task operation unavailable", unavailable);
        }
    }
}
