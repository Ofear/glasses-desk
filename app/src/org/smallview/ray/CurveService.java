package org.smallview.ray;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Display;
import android.view.Surface;
import android.widget.Toast;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CurveService extends Service {
    private static MovieWindow owner;
    private static String requestId;
    private static boolean consentVisible;
    private static int requestedTask;
    private static CurveService live;
    private static final String STOP = "org.smallview.ray.STOP_CURVES";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaProjection projection;
    private VirtualDisplay capture;
    private CurveScreen glasses;
    private Display target;
    private MovieWindow session;
    private final Point size = new Point();
    private boolean closed, preparingShade, waitingNotice;
    private long waitingSince, backgroundSince;
    private final Point captureSize = new Point();
    private final MediaProjection.Callback callback = new MediaProjection.Callback() {
        @Override public void onStop() { end(); }
        @Override public void onCapturedContentResize(int w,int h) {
            if (closed || capture == null || w <= 0 || h <= 0) return;
            Point phone = new Point();
            getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(phone);
            if (Math.abs((double)w * phone.y / (h * (double)phone.x) - 1) > .04) {
                message(CurveService.this, "Choose the whole screen to show curves on the glasses.");
                end();
                return;
            }
            if (size.equals(phone) && captureSize.equals(w,h)) return;
            hide();
            size.set(phone.x,phone.y);
            captureSize.set(w,h);
            capture.resize(w,h,session.getResources().getDisplayMetrics().densityDpi);
        }
    };

    static boolean waitingForConsent() { return consentVisible; }

    static void showConsent(boolean visible) {
        consentVisible = visible;
        DarkPhoneService.curveRequestChanged();
    }

    private static void setRequest(String token) {
        requestId = token;
        if (token == null) {
            requestedTask = 0;
            if (consentVisible) showConsent(false);
        }
    }

    static void enter(MovieWindow movie) {
        if (owner != movie) {
            if (live != null) live.end();
            setRequest(null);
            owner = movie;
        }
    }
    static void leave(MovieWindow movie) {
        if (owner != movie) return;
        if (live != null) live.end();
        setRequest(null);
        owner = null;
    }

    static void pauseForCarousel(MovieWindow movie) {
        if (owner != movie) return;
        if (live != null) live.hide();
        setRequest(null);
    }
    static boolean supported() {
        return Build.VERSION.SDK_INT >= 33 && owner != null
                && owner.getIntent().getIntExtra(Session.DISPLAY,-1) > 0;
    }
    static int setting(Context c,String pkg) { return Session.prefs(c).getInt("curve:" + pkg,0); }
    static void save(Context c,String pkg,int side) {
        Session.prefs(c).edit().putInt("curve:" + pkg,side).apply();
    }
    static void choose(Context from,MovieWindow stage,ViewingWindow item,int side) {
        choose(from,stage,item,side,true);
    }
    private static void choose(Context from,MovieWindow stage,ViewingWindow item,int side,boolean tryHosted) {
        if (owner != stage || stage.windowById(item.id) != item) return;
        if (side != 0 && !supported()) return;
        if (requestId != null && requestedTask == item.id && (item.pane != null || !consentVisible)) setRequest(null);
        if (item.pane != null) {
            item.pane.curve(side);
            return;
        }
        if (side == 0) {
            save(from,item.pkg,side);
            if (live != null && !stage.hasSavedCurves()) live.end();
            return;
        }
        if (!supported() || requestId != null) return;
        String token = UUID.randomUUID().toString();
        setRequest(token);
        requestedTask = item.id;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (token.equals(requestId) && !consentVisible) {
                setRequest(null);
                message(from, "Screen sharing did not open. Tap the curve to try again.");
            }
        }, 8000);
        Map<Integer,String> packages = new HashMap<>();
        Map<Integer,Integer> sides = new HashMap<>();
        stage.curveWindows(packages,sides);
        Bridge.curveScene(packages,sides,frame -> {
            if (!token.equals(requestId)) return;
            if (!stage.sessionActive() || stage.windowById(item.id) != item || item.minimized || frame == null) {
                setRequest(null);
                message(from,"Tap the app and choose the curve again.");
                return;
            }
            WindowProtection.State protection = frame.protection.state(0,item.id);
            if (protection != WindowProtection.State.CLEAR) {
                setRequest(null);
                message(from, protection == WindowProtection.State.PROTECTED
                        ? "Protected content uses the flat view." : "Android could not check this window. It stays flat.");
                return;
            }
            if (!frame.needsNative && live != null && !live.closed) {
                setRequest(null);
                save(from,item.pkg,side);
                return;
            }
            if (tryHosted && (frame.needsNative || packages.size() > 1 || stage.hasContentPane())) {
                setRequest(null);
                if (live != null) live.end();
                ContentPane pane = stage.contentSize(item,WindowLayout.text(stage,item.pkg));
                if (!frame.needsNative)
                    pane.onHostRefused(direction -> choose(from,stage,item,direction,false));
                pane.curve(side);
                return;
            }
            if (frame.needsNative) {
                setRequest(null);
                message(from, "Android could not curve this window. The app stays flat.");
                return;
            }
            try {
                from.startActivity(new Intent(from,CurveConsent.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                        .putExtra("request",token).putExtra("task",item.id).putExtra("side",side));
            } catch (RuntimeException unavailable) {
                setRequest(null);
                message(from, "Android could not open screen sharing.");
            }
        });
    }
    static void restore(MovieWindow stage,ViewingWindow item) {
        int side = setting(stage,item.pkg);
        if (owner == stage && side != 0 && live == null && supported())
            choose(stage,stage,item,side);
    }
    static boolean validRequest(Intent intent) {
        return intent != null && owner != null && requestId != null && requestId.equals(intent.getStringExtra("request"))
                && owner.windowById(intent.getIntExtra("task",-1)) != null;
    }
    static void cancelRequest(Intent intent) {
        if (intent != null && requestId != null && requestId.equals(intent.getStringExtra("request"))) {
            setRequest(null);
            if (owner != null) message(owner, "Curves are off. The glasses use the normal view.");
        }
    }
    private static void message(Context c,String msg) { Toast.makeText(c,msg,Toast.LENGTH_SHORT).show(); }
    @Override public IBinder onBind(Intent intent) { return null; }

    private void notifySharing() {
        String channel = "window-curves";
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(channel,"Window curves",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this,0,new Intent(this,CurveService.class).setAction(STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notice = new Notification.Builder(this,channel)
                .setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("Window curves are on")
                .setContentText("Your phone sends its picture to your glasses.").setOngoing(true)
                .addAction(new Notification.Action.Builder(null,"Stop curves",stop).build()).build();
        startForeground(84,notice,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
    }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if (intent == null || STOP.equals(intent.getAction())) { end(); return START_NOT_STICKY; }
        try {
            notifySharing();
            if (!validRequest(intent) || live != null) {
                cancelRequest(intent);
                if (live != this) end();
                return START_NOT_STICKY;
            }
            session = owner;
            target = getSystemService(DisplayManager.class).getDisplay(session.getIntent().getIntExtra(Session.DISPLAY,-1));
            if (target == null || target.getDisplayId() == Display.DEFAULT_DISPLAY) throw new IllegalStateException();
            Display phone = getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            phone.getRealSize(size);
            captureSize.set(size.x,size.y);
            projection = getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,
                    intent.getParcelableExtra("grant"));
            projection.registerCallback(callback,handler);
            capture = projection.createVirtualDisplay("Small Screen curved view",size.x,size.y,
                    session.getResources().getDisplayMetrics().densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,null,null,handler);
            if (capture == null) throw new IllegalStateException();
            save(this,session.windowById(intent.getIntExtra("task",-1)).pkg,intent.getIntExtra("side",0));
            live = this;
            setRequest(null);
            handler.postDelayed(this::refresh,350);
        } catch (RuntimeException error) {
            android.util.Log.w("SmallScreenCurve","Could not start the glasses view",error);
            cancelRequest(intent);
            end();
        }
        return START_NOT_STICKY;
    }

    private void refresh() {
        if (closed) return;
        if (owner != session || session.isFinishing() || session.isDestroyed() || !target.isValid() || !Bridge.connected()
                || (!session.carouselActive() && !session.hasSavedCurves())) { end(); return; }
        if (!session.stageVisible) {
            hide();
            if (backgroundSince == 0) backgroundSince = android.os.SystemClock.uptimeMillis();
            if (android.os.SystemClock.uptimeMillis() - backgroundSince > 5000) {
                message(this,"Open glasses home again to use curves.");
                end();
            } else handler.postDelayed(this::refresh,250);
            return;
        }
        backgroundSince = 0;
        if (preparingShade || !session.hasViewingWindows() || session.curveEditor || session.carouselActive()) {
            hide();
            handler.postDelayed(this::refresh,180);
            return;
        }
        Map<Integer,String> packages = new HashMap<>();
        Map<Integer,Integer> sides = new HashMap<>();
        session.curveWindows(packages,sides);
        Bridge.curveScene(packages,sides,frame -> {
            if (closed) return;
            if (session.carouselActive()) {
                hide();
                handler.postDelayed(this::refresh,180);
                return;
            }
            if (frame == null) { message(this,"Could not read the window. Check the phone connection."); end(); return; }
            if (frame.needsNative) { protectedPlayback(); return; }
            List<CurveScene.Pane> panes = frame.panes;
            try {
                if (preparingShade || !session.hasViewingWindows() || session.curveEditor) hide();
                else if (panes.isEmpty()) {
                    hide();
                    long now = android.os.SystemClock.uptimeMillis();
                    if (waitingSince == 0) waitingSince = now;
                    if (!waitingNotice && now - waitingSince > 4500) {
                        waitingNotice = true;
                        message(this,"The curve is waiting. Move the window clear of other windows or menus.");
                    }
                } else {
                    waitingSince = 0;
                    waitingNotice = false;
                    show(frame);
                }
            } catch (RuntimeException error) {
                android.util.Log.w("SmallScreenCurve","Glasses output closed",error);
                message(this,"The glasses returned to the normal view.");
                end();
                return;
            }
            handler.postDelayed(this::refresh,250);
        });
    }
    static void preparingShade(boolean waiting) {
        if (live == null) return;
        live.preparingShade = waiting;
        if (waiting) live.hide();
    }
    static void controlsChanged(MovieWindow stage,CurveScene.Pane controls) {
        stage.curveControls = controls;
        if (live != null && live.session == stage && live.glasses != null)
            live.glasses.setOverlays(controls,stage.curveBattery);
    }
    static void batteryChanged(MovieWindow stage,CurveScene.Pane battery) {
        stage.curveBattery = battery;
        if (live != null && live.session == stage && live.glasses != null)
            live.glasses.setOverlays(stage.curveControls,battery);
    }
    static boolean showingCurve(MovieWindow stage) {
        return live != null && live.session == stage && live.glasses != null;
    }

    static void updateCrosshair(MovieWindow stage, boolean show) {
        if (live != null && live.glasses != null)
            live.glasses.updateCrosshair(show && live.session == stage);
    }

    private void protectedPlayback() {
        message(this,"The glasses returned to the flat view to keep video on the phone display.");
        end();
    }
    private void show(CurveScene.Frame frame) {
        if (glasses == null) {
            glasses = new CurveScreen(this,target,size.x,size.y,captureSize.x,captureSize.y,this::attach);
            glasses.show();
            DarkPhoneService.curveRequestChanged();
        }
        if (session.curveBattery != null && frame.battery != null) session.curveBattery = frame.battery;
        glasses.setScene(frame.panes,session.curveControls,session.curveBattery);
    }
    private void attach(Surface surface) {
        if (!closed && capture != null) capture.setSurface(surface);
    }
    private void hide() {
        if (glasses == null) return;
        glasses.dismiss();
        glasses = null;
        DarkPhoneService.curveRequestChanged();
    }
    private void end() {
        if (closed) return;
        closed = true;
        handler.removeCallbacksAndMessages(null);
        hide();
        if (capture != null) { capture.release(); capture = null; }
        if (projection != null) { projection.unregisterCallback(callback); projection.stop(); projection = null; }
        if (live == this) live = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    @Override public void onDestroy() { end(); super.onDestroy(); }
}
