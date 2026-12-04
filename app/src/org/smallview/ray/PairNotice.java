package org.smallview.ray;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.SystemClock;
import java.util.UUID;

final class PairNotice {
    static final String CHANNEL_ID = "wireless_pairing";
    static final String ACTION = "org.smallview.ray.ENTER_PAIRING_CODE";
    static final String CODE = "pairing_code";
    private static final String TOKEN = "pairNoticeToken";
    private static final String DEADLINE = "pairNoticeUntil";
    private static final int NOTICE_ID = 301;
    static final int SERVICE_NOTICE_ID = 302;
    private static final long LIFETIME_MS = 120_000;

    static void show(Context context) {
        cancel(context);
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Phone pairing",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
        manager(context).createNotificationChannel(channel);
        String token = UUID.randomUUID().toString();
        Session.prefs(context).edit().putString(TOKEN, token)
                .putLong(DEADLINE, SystemClock.elapsedRealtime() + LIFETIME_MS).apply();
        prompt(context, token, "Open “Pair device with pairing code” in Wireless debugging. "
                + "Leave it open, then enter its six digits here.");
    }

    static void cancel(Context context) {
        clear(context);
        context.stopService(new Intent(context, PairReplyService.class));
        manager(context).cancel(NOTICE_ID);
    }

    private static NotificationManager manager(Context context) {
        return context.getSystemService(NotificationManager.class);
    }

    private static Notification.Builder notice(Context context, String title, String detail) {
        Intent open = new Intent(context, PairActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent activity = PendingIntent.getActivity(context, NOTICE_ID, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle(title).setContentText(detail)
                .setStyle(new Notification.BigTextStyle().bigText(detail))
                .setContentIntent(activity).setShowWhen(false).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_SECRET).setLocalOnly(true)
                .setAllowSystemGeneratedContextualActions(false);
    }

    private static void clear(Context context) {
        Session.prefs(context).edit().remove(TOKEN).remove(DEADLINE).apply();
    }

    static boolean current(Context context, String token) {
        if (token == null) return false;
        SharedPreferences prefs = Session.prefs(context);
        long left = prefs.getLong(DEADLINE, 0L) - SystemClock.elapsedRealtime();
        return token.equals(prefs.getString(TOKEN, null)) && left > 0 && left <= LIFETIME_MS;
    }

    static void prompt(Context context, String token, String detail) {
        if (!current(context, token)) return;
        Intent reply = new Intent(context, PairReplyService.class).setAction(ACTION)
                .setData(Uri.fromParts("small-screen-pair", token, null));
        PendingIntent pending = PendingIntent.getForegroundService(context, NOTICE_ID, reply,
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_CANCEL_CURRENT);
        RemoteInput input = new RemoteInput.Builder(CODE).setLabel("6-digit pairing code").build();
        Notification.Action action = new Notification.Action.Builder(android.R.drawable.ic_menu_edit,
                "Enter code", pending).setAuthenticationRequired(true).setAllowGeneratedReplies(false)
                .addRemoteInput(input).build();
        long left = Session.prefs(context).getLong(DEADLINE, 0L) - SystemClock.elapsedRealtime();
        manager(context).notify(NOTICE_ID, notice(context, "Pair this phone", detail)
                .addAction(action).setTimeoutAfter(Math.max(1L, left)).build());
    }

    static void begin(Context context) {
        manager(context).cancel(NOTICE_ID);
        // Give a code received near the end of the prompt its own short connection window.
        Session.prefs(context).edit().putLong(DEADLINE, SystemClock.elapsedRealtime() + 30_000).apply();
    }

    static Notification working(Context context, String detail) {
        return notice(context, "Pairing this phone", detail)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .setOngoing(true).setProgress(0, 0, true).build();
    }

    static void progress(Context context, String token, String detail) {
        if (current(context, token)) {
            manager(context).notify(SERVICE_NOTICE_ID, working(context, detail));
        }
    }

    static void result(Context context, String token, String title, String detail) {
        if (!current(context, token)) return;
        clear(context);
        manager(context).notify(NOTICE_ID, notice(context, title, detail)
                .setAutoCancel(true).setTimeoutAfter(120_000).build());
    }
}
