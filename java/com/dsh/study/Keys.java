package com.dsh.study;

/**
 * 本地存储的键名。按科目加前缀，将来加数学/语文时互不干扰。
 * 全局设置（API Key、音色、语速、跟读统计）不加前缀。
 */
public class Keys {

    /** 当前科目的前缀，如 "en." */
    public static String prefix = "en.";

    public static void useSubject(String id) {
        if ("english".equals(id)) prefix = "en.";
        else if ("math".equals(id)) prefix = "ma.";
        else if ("chinese".equals(id)) prefix = "zh.";
        else prefix = id + ".";
    }

    /** 当前教材版本 */
    public static String edition() {
        return prefix + "edition";
    }

    public static String book() {
        return prefix + "book_slug";
    }

    public static String unit() {
        return prefix + "unit";
    }

    public static String done(String slug, int no) {
        return prefix + "done_" + slug + "_" + no;
    }

    public static String kw(String slug, int no, String word) {
        return prefix + "kw_" + slug + "_" + no + "_" + word.toLowerCase();
    }

    public static String kdone(String slug, int no) {
        return prefix + "kdone_" + slug + "_" + no;
    }

    public static String lastRead() {
        return prefix + "last_read_at";
    }

    /** 朗读音色：科目设置 */
    public static String voice() {
        return prefix + "voice";
    }

    /** 文章难度：0 入门 / 1 适中 / 2 进阶 */
    public static String difficulty() {
        return prefix + "difficulty";
    }

    /** 文章篇幅：0 短 / 1 中 / 2 长 */
    public static String articleLength() {
        return prefix + "article_len";
    }

    /** 每日阅读自动生成（默认开）：打开 App 就自己开始写，不用再点按钮 */
    public static String dailyAuto() {
        return prefix + "daily_auto";
    }

    /** 提前备好明天那篇（默认开）：今天有了以后顺手写明天的，第二天开局零等待 */
    public static String dailyAhead() {
        return prefix + "daily_ahead";
    }

    /** 今天最后一次自动尝试的日期与时间（失败后冷却 10 分钟再自动重试） */
    public static String dailyTryDay() {
        return prefix + "daily_try_day";
    }

    public static String dailyTryAt() {
        return prefix + "daily_try_at";
    }

    /** 明天那篇最后一次尝试的时间，以及是哪个单元（换单元时不该被上一条的冷却挡住） */
    public static String dailyAheadAt() {
        return prefix + "daily_ahead_at";
    }

    public static String dailyAheadFor() {
        return prefix + "daily_ahead_for";
    }

    /** 定时后台生成：每天固定时间自己醒过来写（默认开，06:30） */
    public static String dailyAlarm() {
        return prefix + "daily_alarm";
    }

    public static String dailyHour() {
        return prefix + "daily_hour";
    }

    public static String dailyMin() {
        return prefix + "daily_min";
    }

    /** 备课日志开关（默认开） */
    public static String lessonLog() {
        return prefix + "lesson_log";
    }

    /** 口语对话开关：科目设置，默认关闭 */

    public static String talk() {
        return prefix + "talk_on";
    }

    /** 生词卡自动配图：科目设置 */
    public static String cardImage() {
        return prefix + "card_image";
    }

    /** 朗读语速：科目设置 */
    public static String speed() {
        return prefix + "speed";
    }
}
