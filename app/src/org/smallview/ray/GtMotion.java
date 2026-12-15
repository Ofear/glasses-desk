package org.smallview.ray;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbRequest;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.nio.ByteBuffer;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

final class GtMotion {
    private static final String USB_PERMISSION = "org.smallview.ray.GT_MOTION";
    private static final java.util.concurrent.Executor worker =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Context context;
    private final UsbManager usb;
    private final Consumer<String> finished;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver permission = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            unregisterPermission();
            if (stopped) return;
            if (usb.hasPermission(device)) readMotion();
            else finished.accept("USB access is needed. Tap Pin to try again.");
        }
    };
    private UsbDevice device;
    private boolean waiting;
    private volatile boolean stopped;
    private volatile Pose pose;
    private volatile int recenterGeneration;

    static final class Pose {
        final float yaw;
        final float[] gravity, displayGravity;
        final int generation;

        Pose(float yaw, float[] gravity, float[] displayGravity, int generation) {
            this.yaw = yaw;
            this.gravity = gravity;
            this.displayGravity = displayGravity;
            this.generation = generation;
        }
    }
    private volatile long lastReading;
    private int reportSize = 63;

    GtMotion(Context context, Consumer<String> finished) {
        this.context = context.getApplicationContext();
        usb = this.context.getSystemService(UsbManager.class);
        this.finished = finished;
    }

    static boolean connected(Context context) {
        return findDevice(context.getSystemService(UsbManager.class)) != null;
    }

    private static UsbDevice findDevice(UsbManager usb) {
        if (usb == null) return null;
        for (UsbDevice connected : usb.getDeviceList().values()) {
            if (connected.getVendorId() == 0x3941 && connected.getProductId() == 0xaf50)
                return connected;
        }
        return null;
    }

    boolean start() {
        device = findDevice(usb);
        if (device == null) return false;
        if (usb.hasPermission(device)) readMotion();
        else {
            if (android.os.Build.VERSION.SDK_INT >= 33)
                context.registerReceiver(permission, new IntentFilter(USB_PERMISSION), Context.RECEIVER_NOT_EXPORTED);
            else context.registerReceiver(permission, new IntentFilter(USB_PERMISSION));
            waiting = true;
            Intent reply = new Intent(USB_PERMISSION).setPackage(context.getPackageName());
            usb.requestPermission(device, PendingIntent.getBroadcast(context, 0, reply,
                    PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_MUTABLE));
        }
        return true;
    }

    private void unregisterPermission() {
        if (waiting) context.unregisterReceiver(permission);
        waiting = false;
    }

    void stop() {
        stopped = true;
        unregisterPermission();
    }

    Pose pose() {
        Pose latest = pose;
        return latest != null && latest.generation == recenterGeneration ? latest : null;
    }

    void recenter() { recenterGeneration++; }

    private void readMotion() {
        worker.execute(() -> {
            if (stopped) return;
            try { receive(); }
            catch (Exception error) {
                android.util.Log.w("GlassesDeskMotion", "Could not read the motion sensor", error);
            }
            main.post(() -> {
                if (!stopped) {
                    android.util.Log.i("GlassesDeskMotion", "No fresh motion reports");
                    finished.accept("Motion signal lost. Tap Pin to try again.");
                }
            });
        });
    }

    private void receive() throws Exception {
        UsbInterface port = motionPort(device);
        if (port == null) return;
        UsbEndpoint in = endpoint(port, UsbConstants.USB_DIR_IN);
        UsbEndpoint out = endpoint(port, UsbConstants.USB_DIR_OUT);
        if (in == null || out == null) return;
        UsbDeviceConnection connection = usb.openDevice(device);
        if (connection == null) return;
        try {
            if (stopped) return;
            if (!connection.claimInterface(port, true)) {
                android.util.Log.w("GlassesDeskMotion", "Glasses motion channel is busy");
                return;
            }
            try {
                if (stopped) return;
                receiveReports(connection, in, out);
            } finally {
                try { send(connection, out, reportSize, 2); }
                finally { connection.releaseInterface(port); }
            }
        } finally {
            connection.close();
        }
    }

    private void receiveReports(UsbDeviceConnection connection, UsbEndpoint in, UsbEndpoint out)
            throws Exception {
        HeadTurn tracking = new HeadTurn();
        byte[] bytes = new byte[in.getMaxPacketSize()];
        ByteBuffer buffer = ByteBuffer.allocateDirect(bytes.length);
        long deadline = 0;
        int attempts = 0;
        int received = 0;
        long nextPose = 0;
        int generation = recenterGeneration;
        while (!stopped) {
            long now = SystemClock.elapsedRealtime();
            if (now >= deadline) {
                if (lastReading != 0 || attempts == 3) break;
                reportSize = ++attempts == 3 ? 64 : 63;
                boolean sent = send(connection, out, reportSize, 1);
                android.util.Log.i("GlassesDeskMotion", "Motion stream request " + attempts + ": " + sent);
                deadline = SystemClock.elapsedRealtime() + 1000;
            }
            buffer.clear();
            if (!transfer(connection, in, buffer, 200)) continue;
            int count = buffer.position();
            buffer.flip();
            buffer.get(bytes, 0, count);
            received++;
            int requested = recenterGeneration;
            if (requested != generation) {
                generation = requested;
                tracking.recenter();
                nextPose = 0;
            }
            float next = tracking.add(bytes, count);
            if (!Float.isFinite(next)) continue;
            if (lastReading == 0) android.util.Log.i("GlassesDeskMotion", "First motion sample read");
            lastReading = SystemClock.elapsedRealtime();
            if (tracking.ready() && lastReading >= nextPose) {
                pose = new Pose(next, tracking.gravity(), tracking.gravityAtDisplay(), generation);
                nextPose = lastReading + 6;
            }
            deadline = lastReading + 1500;
        }
        android.util.Log.i("GlassesDeskMotion", "Motion stream finished after " + received + " reports");
    }

    private static UsbInterface motionPort(UsbDevice device) {
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface port = device.getInterface(i);
            if (port.getInterfaceClass() == UsbConstants.USB_CLASS_HID
                    && endpoint(port, UsbConstants.USB_DIR_IN) != null
                    && endpoint(port, UsbConstants.USB_DIR_OUT) != null) return port;
        }
        return null;
    }

    private static UsbEndpoint endpoint(UsbInterface port, int direction) {
        for (int i = 0; i < port.getEndpointCount(); i++) {
            UsbEndpoint endpoint = port.getEndpoint(i);
            if (endpoint.getDirection() == direction && endpoint.getType() == UsbConstants.USB_ENDPOINT_XFER_INT
                    && endpoint.getMaxPacketSize() >= 64)
                return endpoint;
        }
        return null;
    }

    private static boolean send(UsbDeviceConnection link, UsbEndpoint out, int size, int command) throws Exception {
        ByteBuffer data = ByteBuffer.allocateDirect(size);
        data.put(0, (byte) 0x66);
        data.put(1, (byte) command);
        return transfer(link, out, data, 500);
    }

    private static boolean transfer(UsbDeviceConnection link, UsbEndpoint endpoint, ByteBuffer data, int timeoutMs)
            throws Exception {
        UsbRequest request = new UsbRequest();
        try {
            if (!request.initialize(link, endpoint) || !request.queue(data)) return false;
            try { return link.requestWait(timeoutMs) == request; }
            catch (TimeoutException timeout) {
                request.cancel();
                try { link.requestWait(70); } catch (TimeoutException ignored) {}
                return false;
            }
        } finally { request.close(); }
    }
}
