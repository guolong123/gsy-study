package com.dsh.study;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * 后台任务：生成今日阅读这种几十秒的活儿放在这里跑，
 * 页面切走、切科目、甚至 Activity 重建都不影响；回到页面看状态即可。
 * 任务按「册次 + 单元 + 日期」区分，所以今天这篇和提前备的明天那篇互不抢。
 */
public class Job {

    public static class Task {
        public boolean running = true;
        public boolean done = false;
        public String message = "";
        public String error = "";
        public JSONObject result;
        public long startedAt = System.currentTimeMillis();
    }

    private static final Map<String, Task> tasks = new HashMap<>();
    private static final Map<String, Task> finished = new HashMap<>();
    private static final Handler h = new Handler(Looper.getMainLooper());

    /** 今天这个单元的 key（兼容老调用） */
    public static String key(String slug, int unit) {
        return key(slug, unit, Daily.today());
    }

    public static String key(String slug, int unit, String date) {
        return slug + ":" + unit + ":" + date;
    }

    public static boolean running(Context c, String key) {
        Task t = tasks.get(key);
        return t != null && t.running;
    }

    public static String message(String key) {
        Task t = tasks.get(key);
        return t == null ? "" : t.message;
    }

    public static String error(String key) {
        Task t = finished.get(key);
        return t == null ? "" : t.error;
    }

    public static JSONObject takeResult(String key) {
        Task t = finished.remove(key);
        return t == null ? null : t.result;
    }

    public static void clearError(String key) {
        finished.remove(key);
    }

    /**
     * 启动生成。同一个 key 已在跑就直接忽略。
     */
    public static void start(final Context c, final String key,
                             final Textbook.Book book, final Textbook.Unit unit) {
        start(c, key, book, unit, Daily.today(), null);
    }

    /**
     * @param date  写到哪一天（今天 / 明天）
     * @param after 成功后回到主线程要做的事（可为 null）
     */
    public static void start(final Context c, final String key,
                             final Textbook.Book book, final Textbook.Unit unit,
                             final String date, final Runnable after) {
        if (running(c, key)) return;
        final Task t = new Task();
        t.message = "正在写课文…";
        tasks.put(key, t);

        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject article = Daily.generate(app, book, unit, true, date);
                    t.result = article;
                    t.done = true;
                    t.running = false;
                    t.message = "生成好了";
                    tasks.remove(key);
                    finished.put(key, t);
                    if (after != null) h.post(after);
                } catch (final Exception e) {
                    t.error = e.getMessage() == null ? "生成失败" : e.getMessage();
                    t.done = true;
                    t.running = false;
                    tasks.remove(key);
                    finished.put(key, t);
                }
            }
        }).start();
    }

    /** 页面轮询用：把当前状态读出来 */
    public static Task peek(String key) {
        Task t = tasks.get(key);
        if (t == null) t = finished.get(key);
        return t;
    }

    public static void post(Runnable r) {
        h.post(r);
    }
}
