package com.dsh.study;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/**
 * 后台把今日阅读写好：闹钟叫起来 → 前台服务（通知栏能看到进度）→ 写完发通知 → 退出。
 * 逻辑和 App 里的一样：缺今天的写今天的，顺手把明天的也备好。
 */
public class DailyService extends Service {

    private volatile boolean busy;

    @Override
    public void onCreate() {
        super.onCreate();
        Pref.init(this);
        Keys.useSubject("english");
        Notif.ensureChannel(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (busy) return START_NOT_STICKY;
        busy = true;
        try {
            startForeground(Notif.ID_RUN,
                    Notif.build(this, "正在准备今日阅读", "写课文 + 配插图，通常 40 秒左右", true));
        } catch (Exception e) {
            // 有些机型不让起前台服务：直接退成普通通知
            Notif.post(this, "今日阅读还没准备", "点一下打开「学一学」，进去就自己写");
            busy = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                work();
            }
        }, "daily-gen").start();
        return START_NOT_STICKY;
    }

    private void work() {
        final Context c = this;
        boolean wrote = false;
        try {
            if (!Api.hasKey()) {
                finish("还没填 API Key", "在「学一学 → 全局设置」里填一下", false, false);
                return;
            }
            Textbook.Book b = DailyAuto.book(c);
            Textbook.Unit u = DailyAuto.unit(c, b);
            if (b == null || u == null) {
                finish("还没有选教材", "打开「学一学」选一册，之后就能自动生成", false, false);
                return;
            }
            String today = Daily.today();
            if (!Daily.exists(c, b.slug, u.no, today)) {
                Notif.update(c, Notif.ID_RUN, "正在准备今日阅读",
                        "Unit " + u.no + " · 写课文 + 配插图", true);
                Daily.generate(c, b, u, true, today);
                wrote = true;
            }
            if (DailyAuto.aheadOn(c) && !Daily.exists(c, b.slug, u.no, Daily.date(1))) {
                Notif.update(c, Notif.ID_RUN, "正在准备今日阅读", "顺手把明天的也备好…", true);
                try {
                    Daily.generate(c, b, u, true, Daily.date(1));
                } catch (Exception ignored) {
                }
            }
            if (wrote) {
                finish("今日阅读已备好", "Unit " + u.no + " · " + b.label + " · 打开就能读", true, true);
            } else {
                // 已经有了：悄悄收工，不打扰
                Notif.clearRun(c);
                stopSelf();
            }
        } catch (Exception e) {
            String msg = e.getMessage() == null ? "网络或接口出错" : e.getMessage();
            finish("今日阅读没生成成功", msg, true, false);
        } finally {
            busy = false;
        }
    }

    private void finish(String title, String text, boolean post, boolean ok) {
        Notif.clearRun(this);
        if (post) Notif.post(this, title, text);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        Notif.clearRun(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
