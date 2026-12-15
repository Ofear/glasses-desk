package org.smallview.ray;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import io.github.muntashirakon.adb.AdbConnection;
import io.github.muntashirakon.adb.AdbStream;
import io.github.muntashirakon.adb.PairingConnectionCtx;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

final class Bridge {
    interface Result { void done(boolean ok); }
    private interface Job { boolean run() throws Exception; }

    private static final String HOST = "127.0.0.1";
    private static final String MARK = "SMALL_SCREEN_COMMAND_DONE";
    private static final AtomicInteger selection = new AtomicInteger();
    private static final String SNAPSHOT = "dumpsys -t 1 window visible-apps | grep -E "
            + "'Display: mDisplayId=|mCurrentFocus=|mFocusedApp=|Window #[0-9]+ Window"
            + "|ty=BASE_APPLICATION|mOwnerUid=|mActivityRecord=|Frames:|mFrame='";
    private static final ExecutorService inputReads = Executors.newSingleThreadExecutor();
    private static final ExecutorService homeReads = Executors.newSingleThreadExecutor();
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static volatile AdbConnection active;
    private static final java.util.Map<Integer, AdbStream> scales = new java.util.HashMap<>();
    private static final java.util.Map<Integer, Integer> percentages = new java.util.HashMap<>();
    private static final java.util.Map<Integer, AppWindow> launchedTasks = new java.util.HashMap<>();
    private static MovieWindow scaleOwner;

    private static AdbStream keyboardStream;
    private static MovieWindow keyboardOwner;
    private static AppWindow selectedWindow;

    private static String inputMethod(MovieWindow owner) {
        return android.provider.Settings.Secure.getString(owner.getContentResolver(),
                android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);
    }

    static void resumeKeyboard(MovieWindow owner) {
        worker.execute(() -> {
            AppWindow app = selectedWindow;
            if (app == null || app.owner != owner || !app.active() || !owner.stageVisible) return;
            try {
                TaskWindow current = app.snapshot();
                if (current.fits(app.bounds.left, app.bounds.top, app.bounds.right, app.bounds.bottom)) {
                    app.ensureKeyboard();
                    app.watch();
                }
            } catch (Exception unavailable) {
                if (keyboardOwner == owner) stopKeyboard();
            }
        });
    }

    static void endKeyboard(MovieWindow owner) {
        CompactKeyboard.end(owner);
        worker.execute(() -> {
            if (keyboardOwner == owner) {
                if (selectedWindow != null && selectedWindow.owner == owner
                        && !CompactKeyboard.ID.equals(inputMethod(owner))) selectedWindow.keyboardRefused = true;
                stopKeyboard();
            }
        });
    }

    private static void stopKeyboard() {
        AdbStream stream = keyboardStream;
        keyboardStream = null;
        if (keyboardOwner != null) CompactKeyboard.end(keyboardOwner);
        keyboardOwner = null;
        releaseStream(stream);
    }

    private static boolean startKeyboard(MovieWindow owner, String pkg, Rect box) {
        stopKeyboard();
        if (!owner.sessionActive() || !Session.prefs(owner).getBoolean("useCompactKeyboard", false)
                || !GlassesOptions.keyboardEnabled(owner)) return false;
        String ours = CompactKeyboard.ID;
        // Keep the previous choice in this shell until exit, including a lost ADB connection.
        String script = "trap '' HUP; u=$(am get-current-user) || exit 1; "
                + "current() { settings --user \"$u\" get secure default_input_method; }; "
                + "old=$(current); case \"$old\" in */*) ;; *) exit 1;; esac; "
                + "restore() { if [ \"$(current)\" = '" + ours + "' ] && [ \"$old\" != '" + ours
                + "' ]; then ime set --user \"$u\" \"$old\" >/dev/null; fi; }; "
                + "trap restore EXIT; ime set --user \"$u\" '" + ours + "' >/dev/null && "
                + "[ \"$(current)\" = '" + ours + "' ] || exit 1; echo KEYBOARD_READY; read -r done";
        CompactKeyboard.begin(owner, pkg, box);
        keyboardOwner = owner;
        try {
            keyboardStream = active.open("shell:" + script);
            if (awaitSignal(keyboardStream, "KEYBOARD_READY")) return true;
        } catch (Exception unavailable) {
            // The previous input method remains usable if Android refuses the switch.
        }
        stopKeyboard();
        ui.post(() -> android.widget.Toast.makeText(owner, "Android kept your phone keyboard.",
                android.widget.Toast.LENGTH_SHORT).show());
        return false;
    }

    static void endScale(MovieWindow owner) {
        worker.execute(() -> {
            if (selectedWindow != null && selectedWindow.owner == owner) selectedWindow = null;
            launchedTasks.values().removeIf(app -> app.owner == owner);
            if (scaleOwner == owner) stopScale();
        });
    }

    private static void stopScale() {
        for (AdbStream stream : scales.values()) releaseStream(stream);
        scales.clear();
        percentages.clear();
        scaleOwner = null;
    }

    private static void stopScale(int task) {
        percentages.remove(task);
        releaseStream(scales.remove(task));
    }

    static void parkWindow(MovieWindow owner) {
        worker.execute(() -> {
            if (selectedWindow != null && selectedWindow.owner == owner) selectedWindow = null;
        });
    }

    private static void releaseStream(AdbStream stream) {
        if (stream == null) return;
        try {
            if (!stream.isClosed()) {
                stream.write(new byte[]{10}, 0, 1);
                awaitSignal(stream, null);
            }
        } catch (IOException ignored) {
            // The helper also restores the task when its window closes.
        } finally {
            try { stream.close(); } catch (IOException ignored) {}
        }
    }

    private static boolean awaitSignal(AdbStream stream, String signal) throws IOException {
        ScheduledFuture<?> limit = timer.schedule(() -> {
            try { stream.close(); } catch (IOException ignored) {}
        }, 4, TimeUnit.SECONDS);
        try {
            byte[] buffer = new byte[256];
            StringBuilder message = new StringBuilder();
            while (message.length() < 2048) {
                int count = stream.read(buffer, 0, buffer.length);
                if (count <= 0) return signal == null;
                message.append(new String(buffer, 0, count, StandardCharsets.UTF_8));
                if (signal != null && message.indexOf(signal) >= 0) return true;
                if (message.indexOf("UNAVAILABLE") >= 0 || message.indexOf("SCALE_END") >= 0) break;
            }
            return false;
        } finally {
            limit.cancel(false);
        }
    }

    private static void run(Job job, Result reply) {
        worker.execute(() -> {
            boolean success;
            try { success = job.run(); }
            catch (Exception | LinkageError ex) { success = false; }
            final boolean answer = success;
            ui.post(() -> reply.done(answer));
        });
    }

    static void pair(Context context, int port, String code, Result reply) {
        Context app = context.getApplicationContext();
        run(() -> {
            if (!validPort(port) || code == null || !code.matches("[0-9]{6}")) return false;
            PairIdentity identity = PairIdentity.load(app);
            if (identity == null) identity = PairIdentity.create();
            try (PairingConnectionCtx pairing = new PairingConnectionCtx(HOST, port,
                    code.getBytes(StandardCharsets.US_ASCII), identity.privateKey, identity.certificate, identity.deviceName())) {
                pairing.start();
            }
            identity.save(app);
            return true;
        }, reply);
    }

    static void connect(Context context, int port, Result reply) {
        Context app = context.getApplicationContext();
        run(() -> {
            if (!validPort(port)) return false;
            if (connected()) return true;
            disconnect();
            PairIdentity key = PairIdentity.load(app);
            if (key == null) return false;
            AdbConnection client = new AdbConnection.Builder(HOST, port).setApi(Build.VERSION.SDK_INT)
                    .setDeviceName(key.deviceName()).setPrivateKey(key.privateKey).setCertificate(key.certificate).build();
            try {
                if (!client.connect(8, TimeUnit.SECONDS, true)) return false;
                active = client;
                return true;
            } finally {
                if (active != client) close(client);
            }
        }, reply);
    }

    static boolean connected() {
        AdbConnection client = active;
        return client != null && client.isConnected() && client.isConnectionEstablished();
    }

    private static String shadeCommand(Context context, int displayId, java.util.UUID session) {
        String apk = context.getApplicationInfo().sourceDir;
        if (displayId <= 0 || !apk.matches("/[A-Za-z0-9_./+=~-]+")) return null;
        int userId = android.os.Process.myUid() / 100000; // Android reserves 100,000 UIDs per user.
        return "trap '' HUP; exec env CLASSPATH='" + apk + "' /system/bin/app_process / org.smallview.ray.PhoneShade " + displayId
                + (session == null ? "" : " " + userId + " " + session);
    }

    static Thread shadePhone(Context context, int displayId, java.util.UUID session, java.util.concurrent.atomic.AtomicBoolean wanted, Result reply) {
        final AdbConnection connection = active;
        final String cmd = shadeCommand(context, displayId, session);
        Thread writer = new Thread(() -> {
            boolean prepared = false;
            try {
                if (!wanted.get() || connection == null || cmd == null) return;
                try (AdbStream stream = connection.open("shell:" + cmd)) {
                    if (!awaitSignal(stream, "SHADE_READY")) return;
                    if (session != null) {
                        prepared = true;
                        return;
                    }
                    byte[] pulse = {'.', 10};
                    while (wanted.get() && !stream.isClosed() && active == connection) {
                        stream.write(pulse, 0, pulse.length);
                        ui.post(() -> reply.done(true));
                        Thread.sleep(500);
                    }
                    if (!stream.isClosed()) stream.write(new byte[]{'q', 10}, 0, 2);
                }
            } catch (Exception unavailable) {
                // Android may refuse the layer. The phone stays usable.
            } finally {
                boolean ready = prepared;
                ui.post(() -> reply.done(ready));
            }
        }, "Phone shade");
        writer.start();
        return writer;
    }

    static void forget(Context context) {
        Context app = context.getApplicationContext();
        worker.execute(() -> {
            disconnect();
            PairIdentity.forget(app);
        });
    }

    private static String taskHelper(MovieWindow owner, String op, String pkg, int uid, int id) {
        String apk = owner.getApplicationInfo().sourceDir;
        if (!apk.matches("/[A-Za-z0-9_./+=~-]+") || !pkg.matches("[A-Za-z0-9_.]+")) return "";
        return "CLASSPATH='" + apk + "' /system/bin/app_process / org.smallview.ray.TaskControl "
                + op + " " + owner.getTaskId() + " " + pkg + " " + uid + " " + id;
    }

    static ScheduledFuture<?> gestureTimeout(AdbStream stream) {
        return timer.schedule(() -> {
            try { stream.close(); } catch (IOException ignored) {}
        }, 3, TimeUnit.SECONDS);
    }

    static AdbStream gestureStream(MovieWindow owner, ViewingWindow item) throws Exception {
        String cmd = taskHelper(owner, "gesture", item.pkg, item.uid, item.id);
        AdbConnection connection = active;
        if (cmd.isEmpty() || connection == null || !connected()) throw new IOException("Phone disconnected");
        return connection.open("shell:" + cmd);
    }

    static void finishGesture(MovieWindow owner, WindowMotion motion, ViewingWindow item, Rect box, Runnable finished) {
        worker.execute(() -> {
            if (selectedWindow != null && selectedWindow.owner == owner
                    && selectedWindow.task == item.id) selectedWindow.bounds.set(box);
            ui.post(() -> {
                if (owner.motion == motion) owner.motion = null;
                finished.run();
            });
        });
    }

    static String taskCommand(MovieWindow owner, String op, String pkg, int uid, int id, Rect box) throws Exception {
        String cmd = taskHelper(owner, op, pkg, uid, id);
        if (cmd.isEmpty()) return "";
        if (box != null) cmd += " " + box.left + " " + box.top + " " + box.right + " " + box.bottom;
        String result = read(cmd);
        return result == null ? "" : result.trim();
    }

    static void touchingWindow(ViewingWindow window, Result result) {
        inputReads.execute(() -> {
            boolean held = false;
            try {
                held = window.pkg.matches("[A-Za-z0-9_.]+") && command(
                        "dumpsys -t 1 input | grep -F ' " + window.pkg + "/' | grep -F 'targetFlags=FOREGROUND'"
                        + " | grep -Fq 'touchingPointers=[Pointer'");
            } catch (Exception ignored) {}
            boolean answer = held;
            ui.post(() -> result.done(answer));
        });
    }

    static void focusedTask(MovieWindow owner, java.util.function.Consumer<ViewingWindow> callback) {
        inputReads.execute(() -> {
            int focused = -1;
            String focusedPackage = null;
            try {
                String dump = read("dumpsys -t 1 window displays | grep -E 'Display: mDisplayId=|mCurrentFocus=|mFocusedApp='");
                if (dump != null) {
                    TaskWindow state = TaskWindow.read(dump, "", -1);
                    if (state.window == null && owner.getTaskId() == state.task
                            && owner.getPackageName().equals(state.focusedPackage)) {
                        focused = state.task;
                        focusedPackage = state.focusedPackage;
                    } else if (state.window != null && state.focusedPackage != null) {
                        focused = state.toolbarTask(null);
                        if (focused < 0) {
                            String windows = read("dumpsys -t 1 window windows | grep -E 'Window #[0-9]+ Window|mOwnerUid='");
                            focused = state.toolbarTask(windows);
                        }
                        if (focused >= 0) focusedPackage = state.focusedPackage;
                    } else if (!dump.contains("mFocusedApp=") || !dump.contains("Display: mDisplayId=0")) {
                        String value = taskCommand(owner, "focus", "none", 0, 0, null);
                        if (value.matches("FOCUS [0-9]+")) focused = Integer.parseInt(value.substring(6));
                    }
                }
            } catch (Exception ignored) {}
            final int id = focused;
            String pkg = focusedPackage;
            ui.post(() -> {
                if (owner.getPackageName().equals(pkg) && owner.touchedPane != null && owner.touchedPane.pane != null) {
                    callback.accept(owner.touchedPane);
                    return;
                }
                ViewingWindow direct = owner.windowById(id);
                ViewingWindow prior = owner.visibleWindow(pkg);
                if (direct != null || prior == null || id <= 0) { callback.accept(direct); return; }
                inputReads.execute(() -> {
                    Rect bounds = null;
                    try {
                        String reply = taskCommand(owner, "inspect", prior.pkg, prior.uid, id, null);
                        if (reply.startsWith("BOUNDS ")) bounds = Rect.unflattenFromString(reply.substring(7));
                    } catch (Exception ignored) {}
                    Rect actual = bounds;
                    ui.post(() -> {
                        if (actual == null || actual.isEmpty() || !owner.hasViewingWindows()
                                || owner.visibleWindow(pkg) != prior) { callback.accept(null); return; }
                        ViewingWindow child = new ViewingWindow(pkg, prior.uid, id, actual);
                        owner.windowOpened(child);
                        callback.accept(child);
                    });
                });
            });
        });
    }

    static void contentDisplay(ContentPane pane) {
        MovieWindow owner = pane.owner;
        ViewingWindow item = pane.item;
        String apk = owner.getApplicationInfo().sourceDir;
        AdbConnection client = active;
        if (client == null || !apk.matches("/[A-Za-z0-9_./+=~-]+")) { ui.post(pane::displayFinished); return; }
        String cmd = "exec env CLASSPATH='" + apk + "' /system/bin/app_process / org.smallview.ray.WindowDisplay "
                + (android.os.Process.myUid() / 100000) + " " + pane.key;
        worker.execute(() -> {
            stopScale(item.id);
            new Thread(() -> {
                try (AdbStream stream = client.open("shell:" + cmd)) {
                    if (awaitSignal(stream,"CONTENT_READY")) {
                        byte[] wait = new byte[64];
                        while (stream.read(wait,0,wait.length)>0) {}
                    }
                } catch (Exception unavailable) { android.util.Log.i("SmallScreen","App content display ended"); }
                ui.post(pane::displayFinished);
            },"App content display").start();
        });
    }

    static void changeText(MovieWindow owner, ViewingWindow item) {
        int requested = WindowLayout.text(owner, item.pkg);
        worker.execute(() -> {
            if (!owner.sessionActive()) return;
            AppWindow app = selectedWindow;
            if (app == null || app.owner != owner || app.task != item.id)
                app = new AppWindow(owner, item.pkg, item.uid, new Rect(item.bounds), selection.get());
            app.task = item.id;
            app.scaleRefused = false;
            if (WindowLayout.text(owner, item.pkg) == requested) app.scaleContents(item.id, true);
        });
    }

    static void curveScene(java.util.Map<Integer,String> packages, java.util.Map<Integer,Integer> sides,
            java.util.function.Consumer<CurveScene.Frame> reply) {
        inputReads.execute(() -> {
            CurveScene.Frame result = null;
            try {
                String dump = read("(dumpsys -t 1 window displays | grep -E 'Display: mDisplayId=|^[[:space:]]*InsetsSource .*type=(statusBars|navigationBars)'; "
                        + "dumpsys -t 1 window visible | grep -E '" + WindowProtection.WINDOW_FIELDS + "')", true);
                if (dump != null && dump.contains("Window #")) {
                    WindowProtection protection = new WindowProtection(dump, read(WindowProtection.CODECS, true));
                    result = CurveScene.read(dump,packages,sides,android.os.Process.myUid());
                    result.protection = protection;
                    if (protection.state(0, 0) != WindowProtection.State.CLEAR) {
                        result.needsNative = true;
                        result.panes.clear();
                    }
                }
            } catch (Exception unavailable) {
                result = null;
            }
            CurveScene.Frame complete = result;
            ui.post(() -> reply.accept(complete));
        });
    }

    static void windowProtection(ViewingWindow item, java.util.function.Consumer<WindowProtection.State> reply) {
        inputReads.execute(() -> {
            WindowProtection.State state = WindowProtection.State.UNKNOWN;
            try {
                String windows = read("dumpsys -t 1 window visible | grep -E '" + WindowProtection.WINDOW_FIELDS + "'", true);
                state = new WindowProtection(windows, read(WindowProtection.CODECS, true)).state(0, item.id);
            } catch (Exception unavailable) { /* Keep the task on its normal display. */ }
            WindowProtection.State result = state;
            ui.post(() -> reply.accept(result));
        });
    }

    static void visibleFrame(ViewingWindow item, java.util.function.Consumer<Rect> reply) {
        if (item.pane != null) { reply.accept(new Rect(item.bounds)); return; }
        inputReads.execute(() -> {
            Rect frame = null;
            try {
                String dump = read(SNAPSHOT);
                if (dump != null) {
                    TaskWindow current = TaskWindow.read(dump, item.pkg, item.uid);
                    if (current.task == item.id && current.frame != null) {
                        int[] f = current.frame;
                        frame = new Rect(f[0], f[1], f[2], f[3]);
                    }
                }
            } catch (Exception ignored) {}
            Rect measured = frame;
            ui.post(() -> reply.accept(measured));
        });
    }

    static void raiseNativeNeighbor(MovieWindow owner, ViewingWindow target) {
        run(() -> owner.stageVisible && owner.sessionActive()
                && "OK".equals(taskCommand(owner, "raise", target.pkg, target.uid, target.id, null)), ok -> {});
    }

    static void placeCarousel(MovieWindow owner, java.util.Map<ViewingWindow, Rect> frames,
            int focus, int revision, Result reply) {
        run(() -> {
            if (!owner.canPlaceCarousel(revision)) return false;
            if (frames.isEmpty()) return true;
            String helper = taskHelper(owner, "carousel", "none", 0, focus);
            if (helper.isEmpty()) return false;
            StringBuilder command = new StringBuilder(helper);
            for (java.util.Map.Entry<ViewingWindow, Rect> entry : frames.entrySet()) {
                ViewingWindow item = entry.getKey();
                Rect box = entry.getValue();
                if (!item.pkg.matches("[A-Za-z0-9_.]+")) return false;
                command.append(' ').append(item.id).append(' ').append(item.pkg).append(' ').append(item.uid)
                        .append(' ').append(box.left).append(' ').append(box.top)
                        .append(' ').append(box.right).append(' ').append(box.bottom);
            }
            String result = read(command.toString());
            return result != null && "OK".equals(result.trim());
        }, reply);
    }

    static void windowAction(MovieWindow owner, String op, ViewingWindow target, Rect box, Result reply) {
        if (target.pane != null) {
            if ("back".equals(op)) target.pane.back();
            else if ("close".equals(op)) {
                target.pane.returnThen(() -> windowAction(owner,op,target,box,reply));
                return;
            }
            else if (!"lower".equals(op) && !"raise".equals(op)) { reply.done(false); return; }
            reply.done(true);
            return;
        }
        run(() -> {
            String result = taskCommand(owner, op, target.pkg, target.uid, target.id, box);
            boolean applied = result.equals("OK") || result.equals("FITS " + target.id)
                    || ("inspect".equals(op) && result.startsWith("BOUNDS "));
            if (applied && ("lower".equals(op) || "close".equals(op))) stopScale(target.id);
            if (applied && box != null && selectedWindow != null && selectedWindow.task == target.id)
                selectedWindow.bounds.set(box);
            return applied;
        }, reply);
    }

    static void checkGuest(MovieWindow owner, ViewingWindow guest, java.util.function.Consumer<String> reply) {
        worker.execute(() -> {
            try {
                String state = taskCommand(owner, "exists", guest.pkg, guest.uid, guest.id, null);
                ui.post(() -> reply.accept(state));
            } catch (Exception unavailable) {
                // Keep the current screen if Android cannot confirm the guest's state.
            }
        });
    }

    static void checkPhoneHome(MovieWindow owner, Result reply) {
        ResolveInfo home = owner.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        if (home == null) { reply.done(false); return; }
        String pkg = home.activityInfo.packageName;
        String cls = home.activityInfo.targetActivity == null
                ? home.activityInfo.name : home.activityInfo.targetActivity;
        homeReads.execute(() -> {
            boolean atHome = false;
            try {
                String dump = read(SNAPSHOT, true);
                atHome = dump != null && TaskWindow.read(dump, "", -1).isFocusedActivity(pkg, cls, dump);
            } catch (Exception unavailable) {
                // Wait for a new focus check when the phone connection returns.
            }
            boolean result = atHome;
            ui.post(() -> reply.done(result));
        });
    }

    static void restorePhone(MovieWindow owner, java.util.List<ViewingWindow> windows, Result finished) {
        worker.execute(() -> {
            boolean restored = connected();
            java.util.Set<Integer> visited = new java.util.HashSet<>();
            for (ViewingWindow window : windows) {
                if (visited.add(window.id)) restored &= restorePhoneTask(owner, window.pkg, window.uid, window.id);
            }
            for (java.util.Map.Entry<Integer, AppWindow> launch : launchedTasks.entrySet()) {
                AppWindow app = launch.getValue();
                int task = launch.getKey();
                if (app.owner == owner && visited.add(task)) restored &= restorePhoneTask(owner, app.pkg, app.uid, task);
            }
            AppWindow opening = selectedWindow;
            if (opening != null && opening.owner == owner && opening.task > 0 && visited.add(opening.task))
                restored &= restorePhoneTask(owner, opening.pkg, opening.uid, opening.task);
            boolean result = restored;
            ui.post(() -> finished.done(result));
        });
    }

    private static boolean restorePhoneTask(MovieWindow owner, String pkg, int uid, int id) {
        try {
            return "OK".equals(taskCommand(owner, "restore", pkg, uid, id, null));
        } catch (Exception unavailable) {
            android.util.Log.w("SmallScreen", "Could not restore the phone window", unavailable);
            return false;
        }
    }

    static void openApp(MovieWindow owner, ComponentName component, Rect rect, ViewingWindow existing, Result reply) {
        java.util.List<ViewingWindow> otherWindows = owner.windowsToRaise(component.getPackageName());
        boolean keepLayout = existing != null && (existing.minimized || existing.pickerWidth == owner.defaultWindow().width());
        Rect saved = keepLayout ? new Rect(existing.bounds) : null;
        int request = selection.incrementAndGet();
        Rect bounds = rect == null ? null : new Rect(rect);
        Result currentReply = ok -> {
            if (selection.get() == request && owner.sessionActive()) reply.done(ok);
        };
        run(() -> {
            if (component == null || bounds == null || bounds.isEmpty() || bounds.left < 0
                    || bounds.top < 0 || bounds.right > 16384 || bounds.bottom > 16384) return false;
            String name = component.flattenToString();
            if (!name.matches("[A-Za-z0-9_.$]+/[A-Za-z0-9_.$]+")) return false;
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setPackage(component.getPackageName());
            for (ResolveInfo info : owner.getPackageManager().queryIntentActivities(launcher, 0)) {
                if (info.activityInfo == null || !info.activityInfo.exported
                        || !component.getPackageName().equals(info.activityInfo.packageName)
                        || !component.getClassName().equals(info.activityInfo.name)
                        || component.getPackageName().equals(owner.getPackageName())) continue;
                AppWindow app = new AppWindow(owner, component.getPackageName(),
                        info.activityInfo.applicationInfo.uid, bounds, request);
                if (!owner.stageVisible || !owner.sessionActive() || selection.get() != request || !connected()) return false;
                stopKeyboard();
                selectedWindow = app;
                if (scaleOwner != null && scaleOwner != owner) stopScale();
                for (ViewingWindow other : otherWindows)
                    if (other.pane == null) taskCommand(owner, "raise", other.pkg, other.uid, other.id, null);
                if (existing != null && existing.uid == app.uid) {
                    if (saved != null) app.bounds.set(saved);
                    String raised = taskCommand(owner, "raise", app.pkg, app.uid, existing.id, null);
                    if ("OK".equals(raised)) {
                        app.task = existing.id;
                        worker.execute(() -> app.verify(currentReply));
                        return true;
                    }
                    if (!"GONE".equals(raised)) return false;
                }
                String start = "/system/bin/am start --user current --display 0 --windowingMode 6"
                        + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER"
                        + " -f 0x10000000 -n '" + name + "'";
                java.util.Set<Integer> before = app.freeformTasks();
                if (!app.active() || !owner.stageVisible) return false;
                boolean startedApp;
                try { startedApp = command(start); }
                finally { app.recordLaunch(before); }
                if (!startedApp) return false;
                worker.execute(() -> app.verify(currentReply));
                return true;
            }
            return false;
        }, dispatched -> {
            if (!dispatched) currentReply.done(false);
        });
    }

    private enum Size { FITS, REFUSED, PERMISSION }

    private static final class AppWindow {
        final MovieWindow owner;
        final String pkg;
        final int uid, request;
        final Rect bounds;
        int scaleTask = -1, task = -1;
        boolean keyboardRefused;
        boolean watchScheduled;
        String previousKeyboard;

        void ensureKeyboard() {
            if (!CompactKeyboard.AVAILABLE || keyboardRefused || !owner.stageVisible || !owner.sessionActive()) return;
            if (!Session.prefs(owner).getBoolean("useCompactKeyboard", false)) return;
            String current = inputMethod(owner);
            if (keyboardOwner == owner && keyboardStream != null && !keyboardStream.isClosed()) {
                if (!CompactKeyboard.ID.equals(current)) { keyboardRefused = true; stopKeyboard(); }
                return;
            }
            if (previousKeyboard != null && !previousKeyboard.equals(current)) {
                keyboardRefused = true;
                return;
            }
            previousKeyboard = current;
            keyboardRefused = !startKeyboard(owner, pkg, bounds);
        }
        boolean scaleRefused;

        AppWindow(MovieWindow owner, String pkg, int uid, Rect bounds, int request) {
            this.owner = owner;
            this.pkg = pkg;
            this.uid = uid;
            this.bounds = bounds;
            this.request = request;
        }

        boolean active() {
            return selectedWindow == this && selection.get() == request && owner.sessionActive() && connected();
        }

        TaskWindow snapshot() throws Exception {
            String output = read(SNAPSHOT);
            if (output == null) throw new IOException("Window information unavailable");
            return TaskWindow.read(output, pkg, uid);
        }

        java.util.Set<Integer> freeformTasks() {
            try {
                String result = taskCommand(owner, "freeformTasks", pkg, uid, 0, null);
                return TaskWindow.freeformTaskIds(result);
            } catch (Exception unavailable) {
                return null;
            }
        }

        void recordLaunch(java.util.Set<Integer> before) {
            try {
                TaskWindow started = snapshot();
                if (started.ownsFocus) launchedTasks.put(started.task, this);
            } catch (Exception unavailable) {
                // The size check can read the focused task again.
            }
            java.util.Set<Integer> after = freeformTasks();
            if (before == null || after == null) return;
            after.removeAll(before);
            for (int id : after) launchedTasks.put(id, this);
        }

        Size sizeAndCheck() throws Exception {
            long deadline = SystemClock.elapsedRealtime() + 5500;
            long lastSystemWait = deadline + 30_000;
            String resizedActivity = null;
            boolean sawApp = false;
            int stableTask = -1;
            long stableStart = 0;
            while (active() && SystemClock.elapsedRealtime() < deadline) {
                TaskWindow current = snapshot();
                if (current.waitingForPermission()) return Size.PERMISSION;
                if (current.temporaryFocus(pkg)) {
                    stableTask = -1;
                    deadline = Math.min(lastSystemWait, Math.max(deadline, SystemClock.elapsedRealtime() + 2000));
                    Thread.sleep(400);
                    continue;
                }
                if (pkg.equals(current.focusedPackage)) sawApp = true;
                else if (sawApp || !owner.getPackageName().equals(current.focusedPackage)) return Size.REFUSED;
                if (current.frame != null && current.fits(bounds.left, bounds.top, bounds.right, bounds.bottom)) {
                    if (stableTask != current.task) {
                        stableTask = current.task;
                        stableStart = SystemClock.elapsedRealtime();
                    } else if (SystemClock.elapsedRealtime() - stableStart >= 650) {
                        return Size.FITS;
                    }
                } else {
                    stableTask = -1;
                    if (current.frame != null && current.task > 0 && !current.activity.equals(resizedActivity)) {
                        if (!active()) return Size.REFUSED;
                        String sameFocus = "dumpsys window displays | grep -Fq 'mCurrentFocus=Window{"
                                + current.window + " '";
                        String resize = sameFocus + " && /system/bin/am task resize " + current.task + " " + bounds.left + " "
                                + bounds.top + " " + bounds.right + " " + bounds.bottom;
                        if (!command(resize)) return Size.REFUSED;
                        resizedActivity = current.activity;
                    }
                }
                Thread.sleep(160);
            }
            return Size.REFUSED;
        }

        boolean scaleContents(int currentTask) { return scaleContents(currentTask, false); }

        boolean scaleContents(int currentTask, boolean touchedWindow) {
            if (ChromeZoom.usesWindowSize(pkg,android.os.Build.VERSION.SDK_INT)) return false;
            int percent = WindowLayout.text(owner, pkg);
            if (currentTask <= 0) return false;
            AdbStream old = scales.get(currentTask);
            if (old != null && !old.isClosed() && scaleOwner == owner) {
                if (Integer.valueOf(percent).equals(percentages.get(currentTask))) return false;
                byte[] setting = (percent + "\n").getBytes(StandardCharsets.US_ASCII);
                try {
                    old.write(setting, 0, setting.length);
                    percentages.put(currentTask, percent);
                    return true;
                } catch (IOException lostStream) {
                    // Reconnect below if Android closed the previous task.
                }
            }
            if (scaleTask == currentTask && scaleRefused) return false;
            stopScale(currentTask);
            scaleTask = currentTask;
            scaleRefused = false;
            String apk = owner.getApplicationInfo().sourceDir;
            if (!apk.matches("/[A-Za-z0-9_./+=~-]+") || !pkg.matches("[A-Za-z0-9_.]+")) return false;
            boolean applied = false;
            try {
                String cmd = "trap '' HUP; export CLASSPATH='" + apk + "'; exec /system/bin/app_process / org.smallview.ray.WindowScale "
                        + pkg + " " + uid + " " + currentTask + " " + owner.getTaskId() + " " + percent;
                boolean live = touchedWindow ? owner.sessionActive() && connected() : active();
                AdbStream scaleStream = live ? Bridge.active.open("shell:" + cmd) : null;
                scaleOwner = owner;
                if (scaleStream != null) {
                    scales.put(currentTask, scaleStream);
                    percentages.put(currentTask, percent);
                    applied = awaitSignal(scaleStream, "SCALE_READY");
                }
            } catch (Exception unavailable) {
                // A phone can refuse a task-specific size override.
            }
            if (!applied) {
                scaleRefused = true;
                stopScale(currentTask);
                ui.post(() -> {
                    if (owner.sessionActive()) android.widget.Toast.makeText(owner,
                            "This phone kept the normal text size for this app.", android.widget.Toast.LENGTH_LONG).show();
                });
            }
            return applied;
        }

        private boolean fitTask() throws Exception {
            String result = taskCommand(owner, "fit", pkg, uid, task, bounds);
            if (result.matches("FITS [0-9]+")) {
                task = Integer.parseInt(result.substring(5));
                return true;
            }
            if (result.matches("MIN [0-9]+( [0-9]{1,5}){4}")) {
                String[] values = result.split(" ");
                task = Integer.parseInt(values[1]);
                bounds.set(Integer.parseInt(values[2]), Integer.parseInt(values[3]),
                        Integer.parseInt(values[4]), Integer.parseInt(values[5]));
                return true;
            }
            if (result.matches("TASK [0-9]+")) task = Integer.parseInt(result.substring(5));
            return false;
        }

        private Size verifyBounds() throws Exception {
            if (fitTask()) return Size.FITS;
            if (!active()) return Size.REFUSED;
            Size fallback = sizeAndCheck();
            if (fallback != Size.FITS) return fallback;
            TaskWindow current = snapshot();
            if (!current.ownsFocus || !current.fits(bounds.left, bounds.top, bounds.right, bounds.bottom))
                return current.waitingForPermission() ? Size.PERMISSION : Size.REFUSED;
            task = current.task;
            return Size.FITS;
        }

        void verify(Result initialReply) {
            if (!active()) return;
            boolean fits = false;
            try {
                Rect wanted = new Rect(bounds);
                Size size = verifyBounds();
                if (size == Size.FITS && scaleContents(task)) {
                    bounds.set(wanted);
                    size = verifyBounds();
                }
                if (size == Size.PERMISSION) {
                    timer.schedule(() -> worker.execute(() -> verify(initialReply)), 1200, TimeUnit.MILLISECONDS);
                    return;
                }
                fits = size == Size.FITS;
                if (fits && active()) {
                    final ViewingWindow item = new ViewingWindow(pkg, uid, task, bounds);
                    ui.post(() -> { if (active()) owner.windowOpened(item); });
                    ensureKeyboard();
                    watch();
                }
            } catch (Exception unavailable) {
                android.util.Log.w("SmallScreen", "Could not check the selected app's task size", unavailable);
            }
            if (!active()) return;
            if (!fits && keyboardOwner == owner) stopKeyboard();
            final boolean success = fits;
            if (initialReply != null) ui.post(() -> initialReply.done(success));
        }

        void watch() {
            if (watchScheduled) return;
            watchScheduled = true;
            timer.schedule(() -> worker.execute(() -> {
                watchScheduled = false;
                if (!active()) return;
                WindowMotion editing = owner.motion;
                if (editing != null && editing.taskId() == task) { watch(); return; }
                try {
                    TaskWindow current = snapshot();
                    if (!pkg.equals(current.focusedPackage) && !current.temporaryFocus(pkg)) {
                        if (keyboardOwner == owner) stopKeyboard();
                        return;
                    }
                    if (current.ownsFocus && current.task > 0 && current.task != task) {
                        // Some players open a second task for playback. Fit it once at the switch.
                        task = current.task;
                        verify(null);
                        return;
                    }
                    if (current.ownsFocus) ensureKeyboard();
                    watch();
                } catch (Exception ignored) {
                    if (keyboardOwner == owner) stopKeyboard();
                    // Losing the debugging connection ends this viewing check.
                }
            }), 2500, TimeUnit.MILLISECONDS);
        }

    }

    private static boolean validPort(int port) {
        return port > 0 && port <= 65535;
    }

    private static void disconnect() {
        AdbConnection client = active;
        active = null;
        close(client);
    }

    private static void close(AdbConnection client) {
        if (client == null) return;
        try { client.close(); } catch (IOException ignored) {}
    }

    private static boolean command(String command) throws Exception {
        return read(command) != null;
    }

    private static String read(String command) throws Exception {
        return read(command, false);
    }

    private static String read(String command, boolean streamTimeoutOnly) throws Exception {
        AdbConnection client = active;
        if (!connected()) return null;
        ScheduledFuture<?> limit = timer.schedule(() -> close(client), 10, TimeUnit.SECONDS);
        try (AdbStream stream = client.open("shell:" + command + " 2>&1 && echo " + MARK)) {
            if (streamTimeoutOnly) {
                limit.cancel(false);
                limit = timer.schedule(() -> {
                    try { stream.close(); } catch (IOException ignored) {}
                }, 5, TimeUnit.SECONDS);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[512];
            while (output.size() < 64 * 1024) {
                int size = stream.read(buffer, 0, buffer.length);
                if (size <= 0) break;
                output.write(buffer, 0, size);
                String message = output.toString("UTF-8");
                if (message.contains("Error:") || message.contains("Exception:")) return null;
                int end = message.indexOf(MARK);
                if (end >= 0) return message.substring(0, end);
            }
            return null;
        } finally {
            limit.cancel(false);
        }
    }
}
