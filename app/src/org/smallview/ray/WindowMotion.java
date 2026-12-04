package org.smallview.ray;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import io.github.muntashirakon.adb.AdbStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ScheduledFuture;

/** One paired connection for a gesture. A slow frame is replaced by the newest finger position. */
final class WindowMotion implements Runnable {
    interface Listener { void stopped(WindowMotion motion, boolean ok); }
    interface Frame { void applied(WindowMotion motion, Rect request, Rect actual); }
    private final Frame frame;
    private final MovieWindow owner;
    private final ViewingWindow item;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Rect pending;
    private Rect confirmed;
    private boolean closing, local;
    private boolean changed;
    private boolean resetRequested;
    private boolean completed;
    private final java.util.List<Runnable> after = new java.util.ArrayList<>();

    // Called on the main thread. Actions such as Hide wait for the last native frame.
    void whenFinished(Runnable action) {
        if (completed) action.run();
        else after.add(action);
    }

    WindowMotion(MovieWindow owner, ViewingWindow item, Frame frame, Listener listener) {
        this.owner = owner;
        this.item = item;
        this.listener = listener;
        this.frame = frame;
        confirmed = new Rect(item.bounds);
    }

    void start() {
        Rect initial = confirmed;
        confirmed = new Rect(item.bounds);
        if (!initial.equals(confirmed)) frame.applied(this, initial, confirmed);
        if (item.pane != null) local = true;
        else new Thread(this, "Window gestures").start();
    }

    int taskId() { return item.id; }

    synchronized void update(Rect box) {
        if (closing) return;
        resetRequested = false;
        if (item.pane != null) {
            changed |= !item.bounds.equals(box);
            item.bounds.set(box);
            item.pane.place(box);
            frame.applied(this,box,box);
            return;
        }
        pending = new Rect(box);
        notifyAll();
    }

    synchronized void reset() {
        update(owner.defaultWindow());
        resetRequested = true;
    }

    synchronized void finish() {
        if (closing) return;
        closing = true;
        if (local) { complete(true,new Rect(item.bounds)); return; }
        notifyAll();
    }

    private synchronized Rect next() throws InterruptedException {
        while (pending == null && !closing) wait();
        Rect value = pending;
        pending = null;
        return value;
    }

    private Rect send(AdbStream stream, Rect box) throws IOException, InterruptedException {
        String line = box.left + " " + box.top + " " + box.right + " " + box.bottom + "\n";
        byte[] data = line.getBytes(StandardCharsets.US_ASCII);
        ScheduledFuture<?> deadline = Bridge.gestureTimeout(stream);
        try {
            stream.write(data, 0, data.length);
            byte[] buffer = new byte[128];
            StringBuilder response = new StringBuilder();
            while (response.length() < 256) {
                int count = stream.read(buffer, 0, buffer.length);
                if (count <= 0) break;
                response.append(new String(buffer, 0, count, StandardCharsets.US_ASCII));
                int end = response.indexOf("\n");
                if (end < 0) continue;
                String reply = response.substring(0, end).trim();
                if (!reply.matches("BOX( [0-9]{1,5}){4}")) break;
                String[] xy = reply.split(" ");
                return new Rect(Integer.parseInt(xy[1]), Integer.parseInt(xy[2]),
                        Integer.parseInt(xy[3]), Integer.parseInt(xy[4]));
            }
            throw new IOException("Window no longer accepts movement");
        } finally {
            deadline.cancel(false);
        }
    }

    @Override public void run() {
        boolean ok = true;
        try (AdbStream stream = Bridge.gestureStream(owner, item)) {
            for (Rect box; (box = next()) != null;) {
                if (confirmed.equals(box)) continue;
                Rect actual = send(stream, box);
                changed |= !actual.equals(confirmed);
                confirmed = actual;
                Rect request = box;
                ui.post(() -> {
                    item.bounds.set(actual);
                    frame.applied(this, request, actual);
                });
            }
        } catch (Exception unavailable) {
            ok = false;
        }
        boolean success = ok;
        ui.post(() -> complete(success,item.pane == null ? new Rect(confirmed) : new Rect(item.bounds)));
    }

    private void complete(boolean success, Rect last) {
        Bridge.finishGesture(owner, this, item, last, () -> {
            if (success && resetRequested) WindowLayout.clear(owner, item.pkg);
            else if (changed) WindowLayout.save(owner, item.pkg, last, owner.canvasWidth(), owner.canvasHeight());
            completed = true;
            listener.stopped(this, success);
            for (Runnable action : after) action.run();
            after.clear();
        });
    }
}
