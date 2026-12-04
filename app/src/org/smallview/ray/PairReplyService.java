package org.smallview.ray;

import android.app.KeyguardManager;
import android.app.RemoteInput;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

public final class PairReplyService extends Service {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::timedOut;
    private String token;
    private LocalAdbPorts search;
    private boolean paired;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        int type = Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
                : ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE;
        startForeground(PairNotice.SERVICE_NOTICE_ID,
                PairNotice.working(this, "Looking for this phone. Keep the code screen open."), type);
        if (PairNotice.current(this, token)) return START_NOT_STICKY;
        clearAttempt();
        if (intent == null || !PairNotice.ACTION.equals(intent.getAction()) || intent.getData() == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        token = intent.getData().getSchemeSpecificPart();
        if (!PairNotice.current(this, token)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (getSystemService(KeyguardManager.class).isDeviceLocked()) {
            retry("Unlock your phone, then enter the six digits.");
            return START_NOT_STICKY;
        }
        Bundle remote = RemoteInput.getResultsFromIntent(intent);
        CharSequence value = remote == null ? null : remote.getCharSequence(PairNotice.CODE);
        String code = value == null ? "" : value.toString().trim();
        if (!code.matches("[0-9]{6}")) {
            retry("Enter all six digits from Wireless debugging.");
            return START_NOT_STICKY;
        }
        PairNotice.begin(this);
        ui.postDelayed(timeout, 22_000);
        pair(token, code);
        return START_NOT_STICKY;
    }

    private void pair(String request, String code) {
        search = new LocalAdbPorts(this, LocalAdbPorts.PAIR, port -> {
            if (!current(request)) return;
            if (port == 0) {
                finish("Pairing port not found", "Tap here and enter the code and pairing port by hand.");
                return;
            }
            Bridge.pair(this, port, code, success -> {
                if (!current(request)) return;
                if (!success) {
                    finish("Pairing failed", "Tap here to try a new code or enter the ports by hand.");
                    return;
                }
                paired = true;
                connect(request);
            });
        });
        search.start();
    }

    private void connect(String request) {
        PairNotice.progress(this, request, "Phone paired. Connecting now.");
        search = new LocalAdbPorts(this, LocalAdbPorts.CONNECT, port -> {
            if (!current(request)) return;
            if (port == 0) {
                manualConnect();
                return;
            }
            Session.prefs(this).edit().putInt("wirelessPort", port).apply();
            finish("Phone connected", "Tap here to return to Small Screen.");
        });
        search.start();
    }

    private boolean current(String request) {
        return request.equals(token) && PairNotice.current(this, request);
    }

    private void manualConnect() {
        finish("Phone paired", "Tap here and enter the connection port from Wireless debugging.");
    }

    private void timedOut() {
        if (paired) manualConnect();
        else finish("Pairing timed out", "Tap here to try again or enter the ports by hand.");
    }

    private void retry(String detail) {
        PairNotice.prompt(this, token, detail);
        stop();
    }

    private void finish(String title, String detail) {
        PairNotice.result(this, token, title, detail);
        stop();
    }

    private void stop() {
        clearAttempt();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void clearAttempt() {
        token = null;
        paired = false;
        ui.removeCallbacks(timeout);
        if (search != null) {
            search.close();
            search = null;
        }
    }

    @Override public void onTimeout(int startId) { timedOut(); }

    @Override public void onDestroy() {
        clearAttempt();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
