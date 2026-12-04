package org.smallview.ray;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayDeque;

/** Looks up the phone's own advertised ADB port. All callbacks run on the main thread. */
final class LocalAdbPorts implements NsdManager.DiscoveryListener {
    static final String PAIR = "_adb-tls-pairing._tcp.";
    static final String CONNECT = "_adb-tls-connect._tcp.";
    interface Result { void found(int port); }

    private final NsdManager nsd;
    private final String type;
    private final Context app;
    private final java.util.HashSet<Integer> rejected = new java.util.HashSet<>();
    private boolean checking, expired;
    private Result result;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<NsdServiceInfo> waiting = new ArrayDeque<>();
    private final Runnable end = () -> finish(0);
    private final Runnable timeout = this::stopAccepting;

    private void stopAccepting() {
        if (PAIR.equals(type)) { finish(0); return; }
        expired = true;
        handler.postDelayed(end, 10000);
        resolveNext();
    }
    private boolean done;
    private boolean registered;
    private NsdManager.ResolveListener resolver;

    LocalAdbPorts(Context context, String type, Result result) {
        this(context, type, 0, result);
    }

    LocalAdbPorts(Context context, String type, int failedPort, Result result) {
        app = context.getApplicationContext();
        if (failedPort > 0) rejected.add(failedPort);
        nsd = context.getSystemService(NsdManager.class);
        this.type = type;
        this.result = result;
    }

    void start() {
        handler.postDelayed(timeout, 6500);
        try {
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, this);
            registered = true;
        } catch (RuntimeException error) {
            finish(0);
        }
    }

    void close() {
        if (done) return;
        done = true;
        handler.removeCallbacks(timeout);
        handler.removeCallbacks(end);
        waiting.clear();
        result = null;
        if (resolver != null && Build.VERSION.SDK_INT >= 34) {
            try {
                nsd.stopServiceResolution(resolver);
            } catch (RuntimeException ignored) {
                // The answer may already be on its way to the main thread.
            }
        }
        resolver = null;
        if (registered) {
            try {
                nsd.stopServiceDiscovery(this);
            } catch (RuntimeException ignored) {
                // Android may already have removed the listener after a start failure.
            }
        }
    }

    private void finish(int port) {
        if (done) return;
        Result callback = result;
        close();
        callback.found(port);
    }

    @Override public void onServiceFound(NsdServiceInfo service) {
        handler.post(() -> {
            if (done || expired) return;
            waiting.add(service);
            resolveNext();
        });
    }

    private void resolveNext() {
        if (done || checking || resolver != null) return;
        if (waiting.isEmpty()) {
            if (expired) finish(0);
            return;
        }
        NsdServiceInfo service = waiting.remove();
        resolver = new NsdManager.ResolveListener() {
            @Override public void onResolveFailed(NsdServiceInfo ignored, int reason) {
                handler.post(() -> onResolved(service, null));
            }

            @Override public void onServiceResolved(NsdServiceInfo resolved) {
                handler.post(() -> onResolved(service, resolved));
            }
        };
        try {
            nsd.resolveService(service, resolver);
        } catch (RuntimeException error) {
            handler.post(() -> onResolved(service, null));
        }
    }

    private void onResolved(NsdServiceInfo announced, NsdServiceInfo service) {
        if (done) return;
        resolver = null;
        if (service == null || service.getPort() < 1 || service.getPort() > 65535 || !belongsToPhone(service)) {
            resolveNext();
            return;
        }
        int port = service.getPort();
        if (PAIR.equals(type)) { finish(port); return; }
        if (rejected.contains(port)) {
            retryAnnouncement(announced);
            return;
        }
        // Cached local records can name an old port. Only a successful saved-key connection wins.
        checking = true;
        Bridge.connect(app, port, connected -> {
            checking = false;
            if (done) return;
            if (connected) finish(port);
            else {
                rejected.add(port);
                retryAnnouncement(announced);
            }
        });
    }

    private void retryAnnouncement(NsdServiceInfo announced) {
        handler.postDelayed(() -> {
            if (!done && !expired && !waiting.contains(announced)) {
                waiting.add(announced);
                resolveNext();
            }
        }, 450);
        resolveNext();
    }

    private static boolean belongsToPhone(NsdServiceInfo service) {
        if (Build.VERSION.SDK_INT >= 34) {
            for (InetAddress address : service.getHostAddresses()) {
                if (isLocal(address)) return true;
            }
        }
        return isLocal(service.getHost());
    }

    private static boolean isLocal(InetAddress address) {
        if (address == null || address.isAnyLocalAddress() || address.isMulticastAddress()) return false;
        try {
            return address.isLoopbackAddress() || NetworkInterface.getByInetAddress(address) != null;
        } catch (SocketException | SecurityException unavailable) {
            return false;
        }
    }

    @Override public void onServiceLost(NsdServiceInfo service) {
        handler.post(() -> waiting.removeIf(item -> service.getServiceName().equals(item.getServiceName())));
    }
    @Override public void onStartDiscoveryFailed(String type, int error) {
        handler.post(() -> finish(0));
    }
    @Override public void onDiscoveryStarted(String type) {}
    @Override public void onDiscoveryStopped(String type) {}
    @Override public void onStopDiscoveryFailed(String type, int error) {}
}
