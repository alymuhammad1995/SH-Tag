package com.aly.audiotagger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** One low-importance channel, one notification, never repeated for the same version. */
final class UpdateNotify {

    private static final String CHANNEL = "updates";
    private static final int ID = 4201;

    private UpdateNotify() {}

    static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, c.getString(R.string.update_channel),
                NotificationManager.IMPORTANCE_LOW);
        ch.setDescription(c.getString(R.string.update_channel_desc));
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    /** Posts once per version: the same tag never produces a second notification. */
    static void show(Context c, String tag) {
        if (!Prefs.updatesOn(c)) return;
        if (tag == null || tag.length() == 0) return;
        if (tag.equals(Prefs.notifiedTag(c))) return;
        ensureChannel(c);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("update_tag", tag);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, flags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CHANNEL)
                : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_info)
                .setContentTitle(c.getString(R.string.update_notification_title))
                .setContentText(c.getString(R.string.update_notification_body, tag))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true);
        try {
            nm.notify(ID, b.build());
            Prefs.setNotifiedTag(c, tag);
        } catch (Throwable ignored) {
        }
    }

    static void cancel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(ID);
    }
}
