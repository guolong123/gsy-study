package com.dsh.study;

import android.content.Context;

import org.json.JSONObject;

import java.util.List;

/**
 * 出卷后台任务：切后台 / 转屏都不中断，页面只观察状态。
 */
public class PaperJob {

    public static class State {
        public String key = "";
        public volatile boolean running;
        public volatile String phase = "";
        public volatile JSONObject paper;
        public volatile String error = "";
        public volatile int parts, items;
        public final java.util.List<String> logs =
                java.util.Collections.synchronizedList(new java.util.ArrayList<String>());
        public String slug, scope;
    }

    private static State state;

    public static State get() {
        return state;
    }

    public static String keyOf(String slug, String scope) {
        return slug + ":" + scope;
    }

    public interface Listener {
        void onProgress(String phase, int parts, int items);
    }

    private static Listener listener;

    public static void setListener(Listener l) {
        listener = l;
    }

    public static void start(final Context c, final Textbook.Book book,
                             final List<Textbook.Unit> units, final String scope) {
        final String key = keyOf(book.slug, scope);
        if (state != null && state.running && key.equals(state.key)) return;

        final State st = new State();
        st.key = key;
        st.slug = book.slug;
        st.scope = scope;
        st.running = true;
        st.phase = "正在出卷";
        state = st;

        final Context app = c.getApplicationContext();
        Pref.init(app);

        new Thread(new Runnable() {
            @Override
            public void run() {
                final String runId = LessonLog.begin(app, book.slug,
                        scope + " 测验");
                try {
                    JSONObject p = Paper.ensure(app, book, units, scope,
                            new PaperAgent.Progress() {
                                @Override
                                public void onTurn(int turn, int parts, int items, String doing) {
                                    st.phase = doing;
                                    st.parts = parts;
                                    st.items = items;
                                    if (listener != null) listener.onProgress(doing, parts, items);
                                }

                                @Override
                                public void onLog(String line) {
                                    addLog(st, line);
                                }
                            }, runId);
                    st.paper = p;
                    st.phase = "准备好了";
                    st.running = false;
                    LessonLog.finish(app, runId, true, Paper.itemCount(p), "");
                } catch (Exception e) {
                    st.error = e.getMessage() == null ? "出卷失败" : e.getMessage();
                    st.running = false;
                    LessonLog.finish(app, runId, false, 0, st.error);
                }
            }
        }).start();
    }

    static void addLog(State st, String line) {
        if (st == null || line == null) return;
        String t = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.CHINA)
                .format(new java.util.Date());
        st.logs.add(t + "  " + line);
        while (st.logs.size() > 200) {
            try {
                st.logs.remove(0);
            } catch (Exception ignored) {
                break;
            }
        }
    }

    public static void clear() {
        state = null;
    }
}
