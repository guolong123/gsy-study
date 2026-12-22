package com.dsh.study;

import android.content.Context;

/**
 * 每日阅读的自动化：不用再点「生成今日阅读」，进 App 就自己开始写；
 * 今天这篇到位后，顺手把明天那篇也备好，第二天开局零等待。
 *
 * 只负责「什么时候写」，具体怎么写还是走 Daily.generate + Job（后台任务），
 * 页面照旧是观察者（Job.running / TodayPage.reload）。
 */
public class DailyAuto {

    /** 失败后多长时间内不再自动重来，免得一直烧接口 */
    private static final long RETRY_MS = 10 * 60 * 1000L;

    /** 正在后台备明天那篇（一次只跑一个） */
    private static volatile boolean aheadRunning;

    public static boolean on(Context c) {
        return Pref.getBool(Keys.dailyAuto(), true);
    }

    public static boolean aheadOn(Context c) {
        return Pref.getBool(Keys.dailyAhead(), true);
    }

    /** 定时后台生成（闹钟 + 前台服务），默认开 */
    public static boolean alarmOn(Context c) {
        return Pref.getBool(Keys.dailyAlarm(), true);
    }

    static Textbook.Book book(Context c) {
        String slug = Textbook.currentSlug(c);
        if (slug == null || slug.isEmpty()) return null;
        return Textbook.load(c, slug);
    }

    static Textbook.Unit unit(Context c, Textbook.Book b) {
        if (b == null) return null;
        Textbook.Unit u = b.unit(Textbook.currentUnit(c));
        if (u == null && !b.units.isEmpty()) u = b.units.get(0);
        return u;
    }

    /**
     * 进 App / 回到今日页时调用：今天还没有就立刻开始生成。
     * 已经有今天的文章，就看看要不要提前备明天的。
     */
    public static void kick(Context c) {
        if (!on(c) || !Api.hasKey()) return;
        final Context app = c.getApplicationContext();
        final Textbook.Book b = book(app);
        final Textbook.Unit u = unit(app, b);
        if (b == null || u == null) return;

        final String date = Daily.today();
        if (Daily.exists(app, b.slug, u.no, date)) {
            ahead(app, b, u);
            return;
        }
        final String k = Job.key(b.slug, u.no, date);
        if (Job.running(app, k)) return;
        if (!canTry(app, date)) return;
        markTry(app, date);
        Job.start(app, k, b, u, date, null);
    }

    /** 手动生成（用户点了按钮的那种），跳过自动冷却 */
    public static void force(Context c, Textbook.Book b, Textbook.Unit u) {
        if (b == null || u == null) return;
        final Context app = c.getApplicationContext();
        final String date = Daily.today();
        final String k = Job.key(b.slug, u.no, date);
        if (Job.running(app, k)) return;
        markTry(app, date);
        Job.start(app, k, b, u, date, null);
    }

    /** 明天那篇是否已经备好（今日页上用来提示「明早直接读」） */
    public static boolean tomorrowReady(Context c, Textbook.Book b, Textbook.Unit u) {
        return b != null && u != null && Daily.exists(c, b.slug, u.no, Daily.date(1));
    }

    /**
     * 提前备好明天那篇：只在今天这篇已经有了、且明天还没写的时候干一次。
     * 用独立线程，不进 Job，免得今日页的进度条被它拖着。
     */
    static void ahead(final Context c, final Textbook.Book b, final Textbook.Unit u) {
        if (!aheadOn(c) || !Api.hasKey()) return;
        if (aheadRunning) return;
        final Context app = c.getApplicationContext();
        final String tomorrow = Daily.date(1);
        if (Daily.exists(app, b.slug, u.no, tomorrow)) return;
        // 冷却按「单元 + 日期」算：换了单元应该马上给它备明天的，不被上一条挡住
        final String aheadKey = b.slug + "-u" + u.no + "@" + tomorrow;
        if (aheadKey.equals(Pref.get(Keys.dailyAheadFor(), ""))
                && System.currentTimeMillis() - Pref.getLong(Keys.dailyAheadAt(), 0) < RETRY_MS) return;

        Pref.set(Keys.dailyAheadFor(), aheadKey);
        Pref.setLong(Keys.dailyAheadAt(), System.currentTimeMillis());
        aheadRunning = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Daily.generate(app, b, u, true, tomorrow);
                } catch (Exception ignored) {
                } finally {
                    aheadRunning = false;
                }
            }
        }, "daily-ahead").start();
    }

    // ------------------------------------------------------------ 冷却

    private static boolean canTry(Context c, String date) {
        if (!date.equals(Pref.get(Keys.dailyTryDay(), ""))) return true;
        long at = Pref.getLong(Keys.dailyTryAt(), 0);
        return System.currentTimeMillis() - at > RETRY_MS;
    }

    private static void markTry(Context c, String date) {
        Pref.set(Keys.dailyTryDay(), date);
        Pref.setLong(Keys.dailyTryAt(), System.currentTimeMillis());
    }
}
