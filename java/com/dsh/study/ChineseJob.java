package com.dsh.study;

import android.content.Context;

import org.json.JSONObject;

/**
 * 语文内容生成的后台任务：调 ChineseAgent 组装内容 + 生成配图。
 * 和英语的 LessonJob 同一个套路：静态状态 + 观察者。
 */
public class ChineseJob {

    public static class State {
        public volatile boolean running;
        public volatile String phase = "";
        public volatile int lines = 0;
        public volatile int turn = 1;
        public volatile String id;
        public volatile JSONObject text;
        public volatile String error = "";
        /** 结果是否已经被页面收走 */
        public volatile boolean reported = false;
        public final java.util.List<String> logs =
                java.util.Collections.synchronizedList(new java.util.ArrayList<String>());
    }

    private static State state;

    public static State get() {
        return state;
    }

    public static void start(final Context c, final String request) {
        if (state != null && state.running) return;

        final State st = new State();
        st.running = true;
        st.phase = "正在整理内容";
        state = st;

        final Context app = c.getApplicationContext();
        Pref.init(app);

        new Thread(new Runnable() {
            @Override
            public void run() {
                final String runId = LessonLog.begin(app, "chinese", request);
                try {
                    ChineseAgent agent = new ChineseAgent(app);
                    agent.setRunId(runId);
                    JSONObject text = agent.run(request, new ChineseAgent.Progress() {
                        @Override
                        public void onTurn(int turn, int lineCount, String doing) {
                            st.turn = turn;
                            st.lines = lineCount;
                            st.phase = doing;
                        }

                        @Override
                        public void onLog(String line) {
                            addLog(st, line);
                        }
                    });

                    // 配图
                    JSONObject bg = text.optJSONObject("background");
                    String prompt = bg == null ? "" : bg.optString("prompt", "");
                    if (!prompt.isEmpty()) {
                        st.phase = "正在画插图";
                        try {
                            java.io.File dir = new java.io.File(app.getFilesDir(), "chinese/img");
                            if (!dir.exists()) dir.mkdirs();
                            java.io.File img = new java.io.File(dir,
                                    Integer.toHexString(prompt.hashCode()) + ".jpg");
                            if (!img.exists() || img.length() < 1000) {
                                String url = Api.image(prompt + ", 中国水墨淡彩风格，留白，"
                                        + "画面安静，不要文字", "3:4");
                                Api.downloadTo(url, img);
                            }
                            if (img.exists() && img.length() > 1000) {
                                bg.put("image", img.getAbsolutePath());
                                text.put("background", bg);
                            }
                            addLog(st, "插图好了");
                        } catch (Exception e) {
                            String m = String.valueOf(e.getMessage());
                            addLog(st, "插图失败：" + (m.length() > 40 ? m.substring(0, 40) : m));
                            LessonLog.image(app, runId, "background", prompt, false, 0, m);
                        }
                    }

                    st.id = Chinese.save(app, text);
                    st.text = text;
                    st.phase = "准备好了";
                    st.running = false;
                    LessonLog.finish(app, runId, true,
                            text.optJSONArray("lines") == null ? 0
                                    : text.optJSONArray("lines").length(), "");
                } catch (Exception e) {
                    st.error = e.getMessage() == null ? "生成失败" : e.getMessage();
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
