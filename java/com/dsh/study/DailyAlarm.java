package com.dsh.study;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;
import java.util.Locale;

/**
 * 每天固定时间把「生成今日阅读」这件事叫醒。
 * 用 setAndAllowWhileIdle：不需要精确闹钟权限，打盹时也能醒（可能晚十几分钟，够用）。
 */
public class DailyAlarm {

    static final String ACTION = "com.dsh.study.DAILY_GEN";
    private static final int REQ = 43710;

    public static int hour(Context c) {
        return Math.max(0, Math.min(23, Pref.getInt(Keys.dailyHour(), 6)));
    }

    public static int minute(Context c) {
        return Math.max(0, Math.min(59, Pref.getInt(Keys.dailyMin(), 30)));
    }

    public static String timeText(Context c) {
        return String.format(Locale.CHINA, "%02d:%02d", hour(c), minute(c));
    }

    public static void setTime(Context c, int h, int m) {
        Pref.setInt(Keys.dailyHour(), h);
        Pref.setInt(Keys.dailyMin(), m);
        schedule(c);
    }

    private static PendingIntent pi(Context c) {
        Intent i = new Intent(c, DailyReceiver.class).setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, REQ, i, flags);
    }

    /** 下一次该响的时刻（毫秒）。已经过点了就排到明天。 */
    public static long nextAt(Context c) {
        Calendar cal = Calendar.getInstance(Locale.CHINA);
        cal.set(Calendar.HOUR_OF_DAY, hour(c));
        cal.set(Calendar.MINUTE, minute(c));
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return cal.getTimeInMillis();
    }

    /** 重排（每次打开 App 都重排一次，被系统清掉也能补回来） */
    public static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent p = pi(c);
        am.cancel(p);
        if (!DailyAuto.alarmOn(c) || !Api.hasKey()) return;
        long at = nextAt(c);
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        } catch (Exception e) {
            try {
                am.set(AlarmManager.RTC_WAKEUP, at, p);
            } catch (Exception ignored) {
            }
        }
    }

    public static void cancel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pi(c));
    }
}
