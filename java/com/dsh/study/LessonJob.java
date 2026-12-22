package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 课堂准备的后台任务：生成教案 + 预生成所有配图。
 * 放在静态状态里，切后台、转屏、Activity 重建都不中断；页面只是观察者。
 */
public class LessonJob {

    public static class State {
        public String key = "";
        public volatile boolean running;
        public volatile String phase = "";
        public volatile int done = 0;
        public volatile int total = 0;
        public volatile JSONObject lesson;
        public volatile String error = "";
        /** 备课过程日志（时间 + 一行说明） */
        public final java.util.List<String> logs =
                java.util.Collections.synchronizedList(new java.util.ArrayList<String>());
        public long startedAt = System.currentTimeMillis();

        public float progress() {
            if (total <= 0) return 0;
            return Math.min(1f, done / (float) total);
        }
    }

    private static State state;

    public static State get() {
        return state;
    }

    public static String keyOf(String slug, int unit) {
        return slug + ":" + unit;
    }

    /** 开始准备：已有缓存就直接完成 */
    public static void start(final Context c, final Textbook.Book book, final Textbook.Unit unit) {
        final String key = keyOf(book.slug, unit.no);
        if (state != null && state.running && key.equals(state.key)) return;

        final State st = new State();
        st.key = key;
        st.running = true;
        st.phase = "正在设计教案";
        st.total = 1;
        state = st;

        final Context app = c.getApplicationContext();
        Pref.init(app);
        final String runId = LessonLog.begin(app, book.slug, unit.title);

        new Thread(new Runnable() {
            @Override
            public void run() {
                // 配图池：教案每批一完成就派活，两个阶段流水线并行
                final java.util.concurrent.ExecutorService imgPool =
                        java.util.concurrent.Executors.newFixedThreadPool(
                                Math.max(1, Providers.imageConcurrency()));
                final java.util.concurrent.atomic.AtomicInteger imgTotal =
                        new java.util.concurrent.atomic.AtomicInteger(0);
                final java.util.concurrent.atomic.AtomicInteger imgDone =
                        new java.util.concurrent.atomic.AtomicInteger(0);
                final java.util.Set<String> queued =
                        java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

                try {
                    // 1) 教案（有缓存秒过）
                    JSONObject lesson = Lesson.ensure(app, book, unit,
                            new Lesson.Progress() {
                                @Override
                                public void onLog(String line) {
                                    addLog(st, line);
                                }

                                public void onStep(int cur, int total, String label) {
                                    st.total = Math.max(1, total);
                                    st.done = Math.min(cur, st.total);
                                    st.phase = label;
                                }

                                @Override
                                public void onWords(Lesson.Words words) {
                                    java.util.List<String> extra = new java.util.ArrayList<>();
                                    for (String w : words.first) {
                                        if (!queued.add(w.toLowerCase())) continue;
                                        if (WordImg.ready(app, w,
                                                words.sentence.get(w.toLowerCase()))) continue;
                                        extra.add(w);
                                    }
                                    if (extra.isEmpty()) return;
                                    imgTotal.addAndGet(extra.size());
                                    st.phase = "正在准备配图";
                                    for (final String w : extra) {
                                        final String zh = words.zh.get(w.toLowerCase());
                                        final String sent = words.sentence.get(w.toLowerCase());
                                        imgPool.execute(new Runnable() {
                                            @Override
                                            public void run() {
                                                long t0 = System.currentTimeMillis();
                                                try {
                                                    WordImg.ensure(app, w, zh, sent);
                                                    LessonLog.image(app, runId, w, sent, true,
                                                            System.currentTimeMillis() - t0, "");
                                                } catch (Exception e) {
                                                    LessonLog.image(app, runId, w, sent, false,
                                                            System.currentTimeMillis() - t0,
                                                            String.valueOf(e.getMessage()));
                                                }
                                                imgDone.incrementAndGet();
                                                st.done = imgDone.get();
                                                st.total = Math.max(1, imgTotal.get());
                                            }
                                        });
                                    }
                                }
                            }, runId);
                    st.lesson = lesson;

                    // 2) 收集所有需要配图的词
                    List<String> words = collectWords(lesson);
                    st.total = Math.max(1, words.size());
                    st.done = 0;
                    st.phase = "正在准备配图";

                    // 1.5) 阅读：生成配图并落成「今日阅读」，和课堂共用同一篇
                    JSONObject reading = lesson.optJSONObject("reading");
                    if (reading != null && !reading.optString("text", "").trim().isEmpty()) {
                        st.phase = "正在准备阅读配图";
                        String prompt = reading.optString("imagePrompt", "");
                        if (!prompt.isEmpty() && reading.optString("image", "").isEmpty()) {
                            try {
                                File dir = Daily.imgDir(app);
                                File img = new File(dir, book.slug + "-u" + unit.no + "-"
                                        + System.currentTimeMillis() + ".jpg");
                                String url = Api.image(prompt, "16:9");
                                Api.downloadTo(url, img);
                                reading.put("image", img.getAbsolutePath());
                            } catch (Exception e) {
                                Dbg.log("LESSON", "阅读配图失败：" + e.getMessage());
                            }
                        }
                        try {
                            Daily.fromLesson(app, book, unit, reading);
                        } catch (Exception ignored) {
                        }
                        // 把配图路径写回教案，课堂里「开始阅读」才能带上图
                        try {
                            java.io.FileOutputStream fos =
                                    new java.io.FileOutputStream(Lesson.file(app, book.slug, unit.no));
                            fos.write(lesson.toString().getBytes("UTF-8"));
                            fos.flush();
                            fos.close();
                        } catch (Exception ignored) {
                        }
                    }

                    // 2) 补漏：教案里还有没派过的词（比如缓存教案）
                    Lesson.Words wInfo = Lesson.wordsWithZh(lesson.optJSONArray("steps"));
                    java.util.Map<String, String> wordsMap = wInfo.sentence;
                    for (final String w : words) {
                        if (!queued.add(w.toLowerCase())) continue;
                        String wsent = wordsMap.get(w.toLowerCase());
                        if (WordImg.ready(app, w, wsent)) continue;
                        imgTotal.incrementAndGet();
                        imgPool.execute(new Runnable() {
                            @Override
                            public void run() {
                                long t0 = System.currentTimeMillis();
                                try {
                                    WordImg.ensure(app, w, "", wsent);
                                    LessonLog.image(app, runId, w, wsent, true,
                                            System.currentTimeMillis() - t0, "");
                                } catch (Exception e) {
                                    LessonLog.image(app, runId, w, wsent, false,
                                            System.currentTimeMillis() - t0,
                                            String.valueOf(e.getMessage()));
                                }
                                imgDone.incrementAndGet();
                                st.done = imgDone.get();
                                st.total = Math.max(1, imgTotal.get());
                            }
                        });
                    }

                    imgPool.shutdown();
                    try {
                        imgPool.awaitTermination(6, java.util.concurrent.TimeUnit.MINUTES);
                    } catch (InterruptedException ignored) {
                    }

                    st.phase = "准备好了";
                    st.running = false;
                    LessonLog.finish(app, runId, true,
                            st.lesson == null ? 0
                                    : st.lesson.optJSONArray("steps") == null ? 0
                                    : st.lesson.optJSONArray("steps").length(), "");
                } catch (final Exception e) {
                    st.error = e.getMessage() == null ? "准备失败" : e.getMessage();
                    st.running = false;
                    LessonLog.finish(app, runId, false, 0, st.error);
                }
            }
        }).start();
    }

    /** 追加一行日志（限制条数，避免长跑占内存） */
    static void addLog(State st, String line) {
        if (st == null || line == null) return;
        String t = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.CHINA)
                .format(new java.util.Date());
        st.logs.add(t + "  " + line);
        while (st.logs.size() > 300) {
            try {
                st.logs.remove(0);
            } catch (Exception ignored) {
                break;
            }
        }
    }

    /** 教案里所有 word 块的词，去重保序 */
    private static List<String> collectWords(JSONObject lesson) {
        Set<String> set = new LinkedHashSet<>();
        try {
            JSONArray steps = lesson.optJSONArray("steps");
            for (int i = 0; steps != null && i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                if (step == null) continue;
                JSONArray show = step.optJSONArray("show");
                for (int k = 0; show != null && k < show.length(); k++) {
                    JSONObject b = show.optJSONObject(k);
                    if (b == null) continue;
                    if ("word".equals(b.optString("type"))) {
                        String w = b.optString("w", "").trim();
                        if (!w.isEmpty()) set.add(w);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return new ArrayList<>(set);
    }

    public static void clear() {
        state = null;
    }
}
