package com.dsh.study;

import android.content.Context;

/**
 * 每日任务：按科目定义今天要做的几件事，做完就打卡加分。
 * 目前英语两项：按教材上课、完成今日阅读（要读完并做完题）。
 */
public class DailyTask {

    public static final String SUBJECT_ENGLISH = "english";

    /** 课的类型 */
    public static final String KIND_LESSON = "lesson";     // 按教材上课
    public static final String KIND_READING = "reading";   // 今日阅读

    public static boolean lessonDone(Context c) {
        return Points.earnedToday(c, SUBJECT_ENGLISH, KIND_LESSON);
    }

    public static boolean readingDone(Context c) {
        return Points.earnedToday(c, SUBJECT_ENGLISH, KIND_READING);
    }

    /**
     * 上完一堂课（课堂走到最后一屏）。
     * @return 新总分；-1 表示今天已经打过卡
     */
    public static int completeLesson(Context c) {
        return Points.add(c, SUBJECT_ENGLISH, KIND_LESSON, 1, "按教材上课");
    }

    /**
     * 读完今日阅读并做完题。
     * @return 新总分；-1 表示今天已经打过卡
     */
    public static int completeReading(Context c) {
        return Points.add(c, SUBJECT_ENGLISH, KIND_READING, 1, "完成今日阅读");
    }

    /** 今天英语的两项都完成了吗 */
    public static boolean allDone(Context c) {
        return lessonDone(c) && readingDone(c);
    }

    /** 今日完成了几项 */
    public static int doneCount(Context c) {
        int n = 0;
        if (lessonDone(c)) n++;
        if (readingDone(c)) n++;
        return n;
    }

    public static int taskCount() {
        return 2;
    }
}
