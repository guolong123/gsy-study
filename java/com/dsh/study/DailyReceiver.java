package com.dsh.study;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 闹钟响 / 开机 / 升级后：排好下一次，并叫起生成服务。
 */
public class DailyReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        Pref.init(c);
        Keys.useSubject("english");
        // 先排下一次，免得这次失败把链条断了
        DailyAlarm.schedule(c);

        String action = i.getAction() == null ? "" : i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        if (!DailyAuto.alarmOn(c) || !Api.hasKey()) return;

        try {
            Intent svc = new Intent(c, DailyService.class);
            if (android.os.Build.VERSION.SDK_INT >= 26) c.startForegroundService(svc);
            else c.startService(svc);
        } catch (Exception e) {
            // 安卓不让从后台起服务（部分机型的限制）：退成一条通知，点一下也能生成
            Notif.post(c, "今日阅读还没准备", "点一下打开「学一学」，进去就自己写");
        }
    }
}
