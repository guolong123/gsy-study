package com.dsh.study;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** 通知：后台生成时挂在通知栏上的那种 */
public class Notif {

    static final String CHANNEL = "daily";
    /** 生成中（前台服务必须挂一个） */
    static final int ID_RUN = 43711;
    /** 生成完 / 失败的结果 */
    static final int ID_DONE = 43712;

    static void ensureChannel(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "每日阅读",
                NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("后台准备今日阅读时的进度与结果");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    static Notification build(Context c, String title, String text, boolean ongoing) {
        Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CHANNEL)
                : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_sparkle)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing);
        try {
            Intent i = new Intent(c, MainActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (android.os.Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            b.setContentIntent(PendingIntent.getActivity(c, 43713, i, flags));
        } catch (Exception ignored) {
        }
        return b.build();
    }

    static void update(Context c, int id, String title, String text, boolean ongoing) {
        ensureChannel(c);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(id, build(c, title, text, ongoing));
    }

    static void post(Context c, String title, String text) {
        update(c, ID_DONE, title, text, false);
    }

    static void clearRun(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(ID_RUN);
    }
}
