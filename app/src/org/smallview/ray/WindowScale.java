package org.smallview.ray;

import android.app.ActivityManager.RunningTaskInfo;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.Looper;
import android.graphics.Rect;
import java.io.IOException;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Runs under the phone's paired Android shell. Only changes the selected app task. */
public final class WindowScale {
    private final Class<?> info = Class.forName("android.app.TaskInfo");
    private final Class<?> transaction = Class.forName("android.window.WindowContainerTransaction");
    private final Class<?> tokenType = Class.forName("android.window.WindowContainerToken");
    private final Class<?> organizer = Class.forName("android.window.WindowOrganizer");
    private final Class<?> manager = Class.forName("android.app.ActivityTaskManager");
    private final Object tasks = manager.getMethod("getInstance").invoke(null);
    private final Method getTasks = manager.getMethod("getTasks", int.class);

    private WindowScale() throws ReflectiveOperationException {}

    public static void main(String[] args) {
        try {
            if (args.length != 5 || android.os.Process.myUid() != 2000) return;
            Looper.prepareMainLooper();
            new WindowScale().run(args[0], Integer.parseInt(args[1]), Integer.parseInt(args[2]),
                    Integer.parseInt(args[3]), Integer.parseInt(args[4]));
        } catch (Exception | LinkageError unavailable) {
            android.util.Log.w("SmallScreen", "Android could not change the selected task density.");
        }
    }

    @SuppressWarnings("unchecked")
    private List<RunningTaskInfo> recent() throws ReflectiveOperationException {
        return (List<RunningTaskInfo>) getTasks.invoke(tasks, 40);
    }

    private static RunningTaskInfo find(List<RunningTaskInfo> list, int id) {
        for (RunningTaskInfo task : list) if (task.taskId == id) return task;
        return null;
    }

    private boolean visible(RunningTaskInfo task) throws ReflectiveOperationException {
        return task != null && info.getField("displayId").getInt(task) == 0
                && info.getField("isVisible").getBoolean(task);
    }

    private boolean samePicker(RunningTaskInfo task) throws ReflectiveOperationException {
        return task != null && info.getField("displayId").getInt(task) == 0
                && task.topActivity != null && MovieWindow.class.getName().equals(task.topActivity.getClassName())
                && "org.smallview.ray".equals(task.topActivity.getPackageName());
    }

    private boolean sameFocusedTask(RunningTaskInfo task, String pkg, Object token) throws ReflectiveOperationException {
        return visible(task) && task.topActivity != null && pkg.equals(task.topActivity.getPackageName())
                && info.getField("isFocused").getBoolean(task) && token.equals(info.getField("token").get(task))
                && (int) info.getMethod("getWindowingMode").invoke(task) == 6;
    }

    private int density(RunningTaskInfo task) throws ReflectiveOperationException {
        return ((Configuration) info.getField("configuration").get(task)).densityDpi;
    }

    private Rect bounds(RunningTaskInfo task) throws ReflectiveOperationException {
        Configuration config = (Configuration)info.getField("configuration").get(task);
        Object window = Configuration.class.getField("windowConfiguration").get(config);
        return (Rect)window.getClass().getMethod("getBounds").invoke(window);
    }

    private Rect visibleSize(RunningTaskInfo task, String pkg, int uid) throws Exception {
        Process dump = new ProcessBuilder("/system/bin/dumpsys", "-t", "1", "window", "visible-apps").start();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(dump.getInputStream()))) {
            StringBuilder text = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null && text.length() < 1024 * 1024)
                text.append(line).append('\n');
            TaskWindow window = TaskWindow.read(text.toString(), pkg, uid);
            if (window.task == task.taskId && window.frame != null) {
                int[] f = window.frame;
                Rect frame = new Rect(f[0], f[1], f[2], f[3]);
                if (!frame.isEmpty()) return frame;
            }
            return null;
        } finally { dump.destroy(); }
    }

    private int wanted(Rect box, RunningTaskInfo picker, int percent) throws ReflectiveOperationException {
        Rect screen = bounds(picker);
        return WindowText.density(density(picker), percent, box.width(), box.height(), screen.width(), screen.height());
    }

    private void apply(Object token, int value) throws ReflectiveOperationException {
        Object change = transaction.getConstructor().newInstance();
        transaction.getMethod("setDensityDpi", tokenType, int.class).invoke(change, token, value);
        organizer.getMethod("applyTransaction", transaction).invoke(organizer.getConstructor().newInstance(), change);
    }

    private void run(String pkg, int uid, int id, int pickerId, int percent) throws Exception {
        if ((percent < 40 || percent > 150) || id <= 0 || id == pickerId) return;
        int restore = TaskDensityState.original(id);
        List<RunningTaskInfo> list = recent();
        RunningTaskInfo target = find(list, id);
        RunningTaskInfo picker = find(list, pickerId);
        if (!visible(target) || !samePicker(picker)
                || target.topActivity == null || !pkg.equals(target.topActivity.getPackageName())
                || !info.getField("isFocused").getBoolean(target)
                || (int) info.getMethod("getWindowingMode").invoke(target) != 6) return;
        ActivityInfo activity = (ActivityInfo) info.getField("topActivityInfo").get(target);
        if (activity == null || activity.applicationInfo.uid != uid) return;

        Object token = info.getField("token").get(target);
        Rect lastTask = bounds(target);
        Rect visible = visibleSize(target, pkg, uid);
        int requested = wanted(visible != null ? visible : lastTask, picker, percent);
        long settleAfter = 0;
        CountDownLatch stop = new CountDownLatch(1);
        AtomicInteger slider = new AtomicInteger(percent);
        Thread input = new Thread(() -> {
            try (BufferedReader commands = new BufferedReader(new InputStreamReader(System.in))) {
                String line;
                while ((line = commands.readLine()) != null && !line.isEmpty()) {
                    int value = Integer.parseInt(line);
                    if (value < 40 || value > 150) break;
                    slider.set(value);
                }
            } catch (IOException | NumberFormatException disconnected) {
                // A closed connection ends this window's size setting.
            } finally {
                stop.countDown();
            }
        });
        input.setDaemon(true);
        input.start();
        boolean applied = false;
        try {
            if (requested != density(target) && TaskPlayback.waitBeforeMenuResize(pkg, uid)) {
                requested = density(target);
                settleAfter = SystemClock.elapsedRealtime() + 1000;
            }
            if (requested != density(target)) {
                if (!sameFocusedTask(find(recent(), id), pkg, token)) return;
                apply(token, requested);
                applied = true;
            }
            RunningTaskInfo updated = find(recent(), id);
            if (updated == null || density(updated) != requested) return;
            System.out.println("SCALE_READY");
            System.out.flush();
            while (!stop.await(180, TimeUnit.MILLISECONDS)) {
                list = recent();
                target = find(list, id);
                if (target == null || !samePicker(find(list, pickerId)) || target.topActivity == null
                        || !pkg.equals(target.topActivity.getPackageName())
                        || (int) info.getMethod("getWindowingMode").invoke(target) != 6) break;
                if (!info.getField("isFocused").getBoolean(target)) continue;
                Rect taskBox = bounds(target);
                long now = SystemClock.elapsedRealtime();
                int latestPercent = slider.get();
                if (latestPercent != percent) {
                    percent = latestPercent;
                    settleAfter = now;
                }
                if (taskBox.width() != lastTask.width() || taskBox.height() != lastTask.height()) {
                    lastTask = taskBox;
                    settleAfter = now + 600;
                    continue;
                }
                if (settleAfter == 0 || now < settleAfter) continue;
                visible = visibleSize(target, pkg, uid);
                int next = wanted(visible != null ? visible : taskBox, find(list, pickerId), percent);
                if (next != requested && TaskPlayback.waitBeforeMenuResize(pkg, uid)) {
                    settleAfter = SystemClock.elapsedRealtime() + 1000;
                    continue;
                }
                settleAfter = 0;
                if (next != requested) {
                    RunningTaskInfo latest = find(recent(), id);
                    if (!sameFocusedTask(latest, pkg, token) || !taskBox.equals(bounds(latest))) {
                        settleAfter = SystemClock.elapsedRealtime() + 180;
                        continue;
                    }
                    apply(token, next);
                    applied = true;
                    requested = next;
                }
            }
        } finally {
            RunningTaskInfo current = find(recent(), id);
            if (applied && current != null && token.equals(info.getField("token").get(current))
                    && density(current) == requested) apply(token, restore);
        }
    }
}
