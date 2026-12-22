package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 拍照识题 → 生成同类型练习题。
 * 静态 State + 独立线程，切后台不中断。
 */
public class MathJob {

    public static class State {
        public volatile boolean running = false;
        public volatile String phase = "";
        public volatile String error = "";
        public volatile int count = 0;
        public volatile int want = 5;
        public volatile boolean reported = false;
        public final java.util.List<String> logs =
                java.util.Collections.synchronizedList(new java.util.ArrayList<String>());
        public volatile JSONObject result = null;
    }

    static volatile State state;

    public static State get() {
        return state;
    }

    public static void clear() {
        state = null;
    }

    /** 开始：先识图，再出题 */
    public static void start(final Context ctx, final byte[] jpeg, final int want) {
        final State st = new State();
        st.running = true;
        st.want = want;
        st.phase = "正在看题";
        state = st;

        final Context app = ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String runId = "math-" + System.currentTimeMillis();
                try {
                    // 1) 识图
                    addLog(st, "正在识别题目");
                    JSONObject analysis = analyze(app, jpeg, runId);
                    String kind = analysis.optString("kind", "");
                    String desc = analysis.optString("description", "");
                    addLog(st, "题型：" + analysis.optString("kindName", kind));

                    // 2) 出题
                    st.phase = "正在出题";
                    MathAgent agent = new MathAgent(app, desc, want);
                    agent.setRunId(runId);
                    JSONObject out = agent.run(new MathAgent.Progress() {
                        @Override
                        public void onTurn(int turn, int count, String doing) {
                            st.count = count;
                            st.phase = doing;
                        }

                        @Override
                        public void onLog(String line) {
                            addLog(st, line);
                        }
                    });

                    out.put("source", analysis);
                    st.result = out;

                    JSONArray ps = out.optJSONArray("practices");
                    if (ps == null || ps.length() == 0) {
                        st.error = "没出成题，再试一次";
                    } else {
                        addLog(st, "好了，" + ps.length() + " 道题");
                    }
                } catch (Exception e) {
                    String m = String.valueOf(e.getMessage());
                    if (m.contains("connection abort") || m.contains("timed out")) {
                        m = "网络不太稳，再试一次";
                    }
                    st.error = m;
                } finally {
                    st.running = false;
                }
            }
        }).start();
    }

    /**
     * 重新生成某一题。带上原题描述、当前这题、用户反馈，
     * 只返回一道改好的题。
     */
    public static JSONObject regenerateOne(Context c, JSONObject result,
                                           int index, String feedback) throws Exception {
        JSONArray ps = result.optJSONArray("practices");
        if (ps == null || index < 0 || index >= ps.length()) {
            throw new Exception("找不到这一题");
        }
        JSONObject cur = ps.getJSONObject(index);
        JSONObject src = result.optJSONObject("source");
        String desc = src == null ? "" : src.optString("description", "");
        String kindName = result.optString("kindName", "");

        String system = "你是小学数学老师。学生对你出的一道题不满意，"
                + "请根据他的要求改这一道题。\n\n"
                + "只输出 JSON，不要解释：\n"
                + "{\"stem\":\"题干\",\"answer\":\"答案\",\"solution\":\"一句话解法\","
                + "\"figure\":{图形JSON}}\n\n"
                + "图形规则（和之前一样）：\n"
                + "- 网格 {type:grid,cols,rows,fills:[[列,行]],labels:{\"列,行\":\"字\"}}\n"
                + "- 轮廓/周长（首选）{type:path,start:[x,y],moves:[[\"R\",3],[\"DR\",1],[\"D\",2]]}\n"
                + "  方向 R/L/D/U 是横竖，DR/DL/UR/UL 是斜线。\n"
                + "  走直角拆两步，走斜线一步，别把斜线画成台阶。\n"
                + "- 两个图形对比 {type:group,labels:[\"A\",\"B\"],children:[...]}\n"
                + "- 通用画布 {type:canvas,w:11,h:3,items:[{s:\"square\",x,y,size},"
                + "{s:\"circle\",x,y,r},{s:\"triangle\",x,y,w,h},{s:\"text\",x,y,text}]}\n"
                + "- 立体 {type:cube,n:3,paint:\"red\"}\n"
                + "- 砖墙 {type:bricks,levels:[3,2,2]}\n\n"
                + "要点：\n"
                + "1. 照着学生说的改。他说要斜线，就在 moves 里加 DR/DL/UR/UL\n"
                + "2. 不要改题型和难度\n"
                + "3. 答案要重新算准\n"
                + "4. 图形要具体，不要简化成正方形\n"
                + "5. 题干不要复述图形（别写「第1组是空白圆形、实心三角形…」），\n"
                + "   图形已经画出来了，题干只说规则和要求，50 字内";

        String user = "题型：" + kindName + "\n"
                + "原题描述：\n" + desc + "\n\n"
                + "现在这道题：\n"
                + "题干：" + cur.optString("stem", "") + "\n"
                + "图形：" + cur.optString("figure", "{}") + "\n"
                + "答案：" + cur.optString("answer", "") + "\n\n"
                + "学生的修改要求：" + feedback + "\n\n"
                + "请输出改好的这一道题。";

        long t0 = System.currentTimeMillis();
        JSONObject out;
        try {
            out = Api.chatJson(system, user, 0.7, 4000, null);
        } catch (Exception e) {
            LessonLog.tool(c, "math-regen", "regenerate_one",
                    cur.optString("stem", ""), false,
                    System.currentTimeMillis() - t0, String.valueOf(e.getMessage()));
            throw e;
        }
        LessonLog.tool(c, "math-regen", "regenerate_one",
                cur.optString("stem", ""), true, System.currentTimeMillis() - t0, "");

        if (out.optString("stem", "").trim().isEmpty()) {
            throw new Exception("没生成出来，换个说法再试");
        }
        // 保留题号顺序，替换原题
        return out;
    }

    /** 识图：返回 {kind, kindName, description, stem, figure, answer} */
    static JSONObject analyze(Context c, byte[] jpeg, String runId) throws Exception {
        String instruction = "这是小学数学题的照片。请识别它是什么题型，并描述图形的结构。\n\n"
                + "只输出 JSON：\n"
                + "{\n"
                + "  \"kind\":\"count_blocks\",\n"
                + "  \"kindName\":\"数方块\",\n"
                + "  \"description\":\"给模型看的详细描述\"\n"
                + "}\n\n"
                + "description 要写清楚：题目问什么、已知条件、要求的量，"
                + "以及**图形的精确结构**——让另一个模型能 1:1 复现：\n"
                + "- 图形占几行几列\n"
                + "- 如果有轮廓：从左到右、从上到下描述轮廓怎么走（向上几格、向右几格、"
                + "斜到哪），顶点大约多少个\n"
                + "- 如果是方格：哪些格子涂色\n"
                + "- 如果是立体：几阶、涂什么颜色、问几面\n"
                + "- 如果是两个图形对比：分别是什么形状、各自大概几条边\n"
                + "写得越具体，出的题越像原题。";

        long t0 = System.currentTimeMillis();
        JSONObject r;
        try {
            r = Api.visionJson(jpeg, instruction);
        } catch (Exception e) {
            LessonLog.image(c, runId, "vision", "analyze", false,
                    System.currentTimeMillis() - t0, String.valueOf(e.getMessage()));
            throw e;
        }
        LessonLog.image(c, runId, "vision", "analyze", true,
                System.currentTimeMillis() - t0, "");

        if (r.optString("description", "").trim().isEmpty()) {
            throw new Exception("没认出题目，换个角度再拍一张");
        }
        return r;
    }

    static void addLog(State st, String line) {
        if (st == null) return;
        String t = String.format(java.util.Locale.US, "%02d:%02d:%02d",
                (System.currentTimeMillis() / 1000) % 86400 / 3600,
                (System.currentTimeMillis() / 1000) % 3600 / 60,
                (System.currentTimeMillis() / 1000) % 60);
        st.logs.add(t + " " + line);
        while (st.logs.size() > 60) st.logs.remove(0);
    }
}
