package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数学 Agent：识别拍照来的题目，再生成同类型的练习题。
 *
 * 关键设计：**不让模型画图**，让它输出图形 JSON，由 FigureView 本地渲染。
 * 这样图形永远规整、可交互、可打印，也不会出现「AI 画的图看不懂」。
 *
 * 工具：
 *   set_kind    —— 确定题型（数方块 / 数砖块 / 数面积 / 图形计数…）
 *   add_practice—— 出一道同类型练习题（一题一屏，带图形）
 *   finish      —— 出够了
 */
public class MathAgent {

    static final int MAX_TURNS = 14;

    private final Context ctx;
    private final String photoAnalysis;
    private final int want;

    private String kind = "", kindName = "";
    private final JSONArray practices = new JSONArray();
    private boolean finished = false;

    public interface Progress {
        void onTurn(int turn, int count, String doing);

        void onLog(String line);
    }

    private Progress cb;
    private String runId;

    public MathAgent(Context c, String analysis, int want) {
        this.ctx = c;
        this.photoAnalysis = analysis;
        this.want = want;
    }

    public void setRunId(String id) {
        runId = id;
    }

    private void log(String s) {
        if (cb != null) cb.onLog(s);
    }

    // ------------------------------------------------------------ 主循环

    public JSONObject run(Progress p) throws Exception {
        this.cb = p;

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt()));
        messages.put(new JSONObject().put("role", "user").put("content",
                "这道题是：\n" + photoAnalysis + "\n\n请出 " + want + " 道同类型的题。"));

        JSONArray tools = toolSchema();
        Map<String, Integer> failStreak = new LinkedHashMap<>();
        int emptyRounds = 0;

        for (int turn = 0; turn < MAX_TURNS && !finished; turn++) {
            if (cb != null) {
                cb.onTurn(turn + 1, practices.length(),
                        practices.length() == 0 ? "正在想题" : "已出 " + practices.length() + " 道");
            }
            JSONObject body = new JSONObject();
            body.put("model", Providers.current().defaultTextModel());
            body.put("messages", messages);
            body.put("tools", tools);
            body.put("tool_choice", "auto");
            body.put("temperature", 0.7);
            body.put("max_tokens", 4000);
            body.put("reasoning_effort", "low");

            JSONObject resp = Api.rawChat(body);
            JSONObject msg = resp.getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message");
            JSONArray calls = LessonAgent.cleanCalls(msg.optJSONArray("tool_calls"));
            if (calls.length() == 0) {
                messages.put(new JSONObject().put("role", "user")
                        .put("content", "继续出题。够了就调用 finish。"));
                if (++emptyRounds > 3) break;
                continue;
            }
            emptyRounds = 0;
            messages.put(new JSONObject().put("role", "assistant").put("tool_calls", calls));

            boolean anyOk = false;
            for (int i = 0; i < calls.length(); i++) {
                JSONObject call = calls.getJSONObject(i);
                JSONObject fn = call.optJSONObject("function");
                String name = fn == null ? "" : fn.optString("name");
                JSONObject args;
                try {
                    args = new JSONObject(fn == null ? "{}" : fn.optString("arguments", "{}"));
                } catch (Exception e) {
                    args = new JSONObject();
                }
                long t0 = System.currentTimeMillis();
                String out;
                String err = "";
                try {
                    out = dispatch(name, args);
                    if (out.contains("\"error\"")) {
                        err = new JSONObject(out).optString("error", "");
                    }
                } catch (Exception e) {
                    err = String.valueOf(e.getMessage());
                    out = "{\"error\":\"" + LessonAgent.esc(err) + "\"}";
                }
                int streak = failStreak.containsKey(name) ? failStreak.get(name) : 0;
                if (err.isEmpty()) {
                    failStreak.put(name, 0);
                    anyOk = true;
                } else {
                    failStreak.put(name, ++streak);
                    if (streak >= 3) {
                        messages.put(new JSONObject().put("role", "user")
                                .put("content", "「" + name + "」连续失败，换个思路或直接 finish。"));
                    }
                }
                LessonLog.tool(ctx, runId, name, briefArg(args), err.isEmpty(),
                        System.currentTimeMillis() - t0, err);
                messages.put(new JSONObject().put("role", "tool")
                        .put("tool_call_id", call.optString("id"))
                        .put("content", out));
            }
            if (!anyOk) {
                if (++emptyRounds > 3) break;
            }
        }

        JSONObject out = new JSONObject();
        out.put("kind", kind);
        out.put("kindName", kindName.isEmpty() ? "同类题" : kindName);
        out.put("practices", practices);
        return out;
    }

    // ------------------------------------------------------------ 工具

    private String dispatch(String name, JSONObject a) throws Exception {
        switch (name) {
            case "set_kind":
                kind = a.optString("kind", "");
                kindName = a.optString("name", "");
                log("题型：" + kindName);
                return ok();

            case "add_practice":
                return addPractice(a);

            case "finish":
                finished = true;
                return ok();

            default:
                return err("未知工具 " + name);
        }
    }

    private String addPractice(JSONObject a) throws Exception {
        String stem = a.optString("stem", "").trim();
        if (stem.isEmpty()) return err("stem 不能为空");

        String answer = a.optString("answer", "").trim();
        if (answer.isEmpty()) return err("answer 不能为空");

        JSONObject figure = a.optJSONObject("figure");
        if (figure != null && !figureValid(figure)) {
            return err("figure 结构不对。网格用 {type:grid,cols,rows,fills:[[列,行]]}，"
                    + "砖墙用 {type:bricks,levels:[3,2,2]}，多边形用 "
                    + "{type:polygon,points:[[0,0],[3,0],[3,1]]}。行列从 0 开始。");
        }


        JSONObject item = new JSONObject();
        item.put("stem", stem);
        item.put("answer", answer);
        item.put("solution", a.optString("solution", ""));
        if (figure != null) item.put("figure", figure);
        practices.put(item);

        int left = want - practices.length();
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("index", practices.length());
        out.put("remaining", Math.max(0, left));
        if (left <= 0) out.put("note", "题量够了，调用 finish");
        log("第 " + practices.length() + " 题");
        return out.toString();
    }

    /** 图形结构校验：不认识就让模型重写，而不是画个空白 */
    static boolean figureValid(JSONObject f) {
        String t = f.optString("type", "");
        switch (t) {
            case "grid":
                return f.optInt("cols", 0) > 0 && f.optInt("rows", 0) > 0;
            case "bricks":
                JSONArray lv = f.optJSONArray("levels");
                return lv != null && lv.length() > 0;
            case "polygon":
                JSONArray pts = f.optJSONArray("points");
                return pts != null && pts.length() >= 3;
            case "steps":
                JSONArray st = f.optJSONArray("steps");
                return st != null && st.length() > 0;
            case "cube":
            case "isometric":
                return f.optInt("n", 0) >= 2;
            case "shapes": {
                JSONArray rows = f.optJSONArray("rows");
                if (rows == null || rows.length() == 0) return false;
                JSONArray first = rows.optJSONArray(0);
                return first != null && first.length() > 0;
            }
            case "canvas":
                JSONArray items = f.optJSONArray("items");
                return items != null && items.length() > 0;
            case "path":
                JSONArray mv = f.optJSONArray("moves");
                return mv != null && mv.length() >= 3;
            case "group":
                JSONArray kids = f.optJSONArray("children");
                if (kids == null || kids.length() < 2) return false;
                for (int i = 0; i < kids.length(); i++) {
                    JSONObject child = kids.optJSONObject(i);
                    if (child == null || !figureValid(child)) return false;
                }
                return true;
            default:
                return false;
        }
    }

    private String ok() throws Exception {
        return "{\"ok\":true}";
    }

    private String err(String s) throws Exception {
        return "{\"error\":\"" + LessonAgent.esc(s) + "\"}";
    }

    private String briefArg(JSONObject a) throws Exception {
        String stem = a.optString("stem", "");
        if (stem.length() > 24) stem = stem.substring(0, 24) + "…";
        return stem;
    }

    // ------------------------------------------------------------ 提示词与工具定义

    private String systemPrompt() {
        return "你是小学数学老师，专门根据学生拍来的题目出同类型练习题。\n\n"
                + "【最重要】图形不要画，只给结构化的 figure JSON，App 会自己画：\n"
                + "  方格图（数方块、数面积、涂色计数）：\n"
                + "    {\"type\":\"grid\",\"cols\":6,\"rows\":4,\n"
                + "     \"fills\":[[0,1],[1,1],[2,2]],\n"
                + "     \"labels\":{\"1,1\":\"3\"}}\n"
                + "    cols 列数、rows 行数、fills 是填色格子 [列,行]（从 0 开始，左上角为 0,0）\n"
                + "    labels 可选，在格子里写数字（比如按顺序数出来的编号）\n\n"
                + "  砖墙（数砖块补墙）：\n"
                + "    {\"type\":\"bricks\",\"levels\":[3,2,2,1,1,1]}\n"
                + "    levels 从下往上每层的砖数\n\n"
                + "  ★★ 图形排列/找规律首选：自动排版（位置由代码算，你只填格子）\n"
                + "    {\"type\":\"shapes\",\n"
                + "     \"rows\":[\n"
                + "       [\"sq\",\"ci_d\",\"tri\",\"sq_d\",\"ci\",\"tri_d\"],\n"
                + "       [\"ci_d\",\"tri\",\"sq_d\",\"ci\",\"tri_d\",\"sq\"],\n"
                + "       [\"tri\",\"sq_d\",\"ci\",\"tri_d\",\"?\"]],\n"
                + "     \"labels\":[\"第1组\",\"第2组\",\"第3组\"]}\n"
                + "    代号：sq 正方形 / ci 圆 / tri 三角形；加 _d 表示黑色（填充），不加是白色（空心）\n"
                + "    \"?\" 画问号，空字符串 \"\" 留空。行列对齐全自动，不要自己写坐标。\n\n"
                + "  ★ 万能兜底：通用画布（什么都能画）\n"
                + "    {\"type\":\"canvas\",\"w\":11,\"h\":3,\"items\":[\n"
                + "      {\"s\":\"square\",\"x\":0.2,\"y\":1,\"size\":0.8},\n"
                + "      {\"s\":\"circle\",\"x\":1.5,\"y\":1.4,\"r\":0.4,\"fill\":true},\n"
                + "      {\"s\":\"triangle\",\"x\":2.2,\"y\":1,\"w\":0.8,\"h\":0.8},\n"
                + "      {\"s\":\"text\",\"x\":3.5,\"y\":1.4,\"text\":\"?\",\"size\":0.6},\n"
                + "      {\"s\":\"line\",\"x1\":0,\"y1\":2.2,\"x2\":10,\"y2\":2.2},\n"
                + "      {\"s\":\"arrow\",\"x1\":4,\"y1\":1.4,\"x2\":5.5,\"y2\":1.4}]}\n"
                + "    w/h 是画布宽高（相对单位，比如 11 行 × 3 行）；\n"
                + "    图元：square/rect(x,y,size|w,h) circle(x,y,r) triangle(x,y,w,h)\n"
                + "          line/arrow(x1,y1,x2,y2) poly(points) text(x,y,text,size)\n"
                + "    fill:true 填充（黑色图形），不写或 false 只描边（白色图形）\n"
                + "    color 可以是 red/blue/… 或 #RRGGBB，默认深灰\n\n"
                + "  ★ 轮廓题首选：沿着格子走一圈\n"
                + "    {\"type\":\"path\",\"start\":[1,1],\n"
                + "     \"moves\":[[\"R\",3],[\"D\",1],[\"DR\",1],[\"D\",1],[\"L\",4],[\"U\",3]]}\n"
                + "    start 是起点格点；moves 是每一步「方向 + 走几格」。\n"
                + "    方向：R 右 / L 左 / D 下 / U 上 / DR 右下 / DL 左下 / UR 右上 / UL 左上\n"
                + "    **斜线就写成 DR/DL/UR/UL**，比如 [\"DR\",1] 就是往右下走一格的对角线。\n"
                + "    默认闭合、画网格、画顶点小圆点。\n\n"
                + "  ⚠️ 用 path 时特别注意：走直角要拆成两步（[\"R\",1],[\"D\",1]），\n"
                + "     走斜线必须一步（[\"DR\",1]）。写错了画出来就没有斜线。\n\n"
                + "  多边形（需要小数坐标时才用）：\n"
                + "    {\"type\":\"polygon\",\"points\":[[0,0],[3,0],[3,1],[1,1],[1,3],[0,3]],"
                + "\"closed\":true,\"fill\":false}\n"
                + "    points 是格点坐标，单位是 1 格，从 0 开始，按顺序连起来\n"
                + "    closed=false 表示不闭合的折线\n"
                + "    fill=false 只描边不填充——**周长题必须 fill:false**\n"
                + "    dots=true 会在每个顶点画小圆点，方便数线段\n\n"
                + "  并排对比两个图形：\n"
                + "    {\"type\":\"group\",\"labels\":[\"小狗\",\"小猫\"],\n"
                + "     \"children\":[{\"type\":\"polygon\",...},{\"type\":\"polygon\",...}]}\n\n"
                + "  方块堆：\n"
                + "    {\"type\":\"steps\",\"steps\":[[0,2],[1,2],[1,1],[2,1]]}\n\n"
                + "  立体正方体（涂色问题、数小方块）：\n"
                + "    {\"type\":\"cube\",\"n\":3}\n"
                + "    n 是每条棱切成几份。会自动画成等轴测的立体图（前面+上面+右面）\n"
                + "    可以在某个小方块上标数字（用三维坐标 [i,j,k]）：\n"
                + "    \"labels\":[{\"cell\":[1,2,0],\"text\":\"3\"}]\n"
                + "    i 是左右、j 是上下、k 是前后，都从 0 开始\n\n"
                + "  【重要】凡是「表面涂色、切开」的题，一定要加 paint 字段，"
                + "学生点开答案时图形会按这个颜色上色：\n"
                + "    {\"type\":\"cube\",\"n\":4,\"paint\":\"red\"}\n"
                + "    paint 取 red / blue / green / yellow / orange / purple，"
                + "题目说涂什么颜色就写什么\n"
                + "    如果答案要指出某几个小方块，用 marks 高亮它们（同样用三维坐标）：\n"
                + "    \"marks\":[{\"cell\":[0,3,0],\"color\":\"#E67E22\"}]\n\n"
                + "【规则】\n"
                + "1. 先调 set_kind 说明题型，再一道道调 add_practice\n"
                + "2. 每题必须给 stem（题干）、answer（答案，写数字或短句）、"
                + "solution（一句话解法）\n"
                + "3. 题目难度、图形复杂度要和原题相当，不要突然变难\n"
                + "3.0 【自检：答案和图形必须一致】\n"
                + "    答案里写了「√2」「对角线 N 条」「斜线」的，\n"
                + "    图形里就必须真的有 N 条斜边（path 里 N 个 DR/DL/UR/UL）。\n"
                + "    写完先数一遍：横线几条、竖线几条、斜线几条，和答案对得上再提交。\n"
                + "3.1 【图形必须像原题】不要偷懒简化成一个小方块或 L 形。\n"
                + "    - 原题是轮廓（小狗、小猫、不规则封闭图形）：用 **path**，\n"
                + "      从某个角出发，照着照片一格一格走，斜的地方用 DR/DL/UR/UL\n"
                + "    - 原题是两个图形比大小：用 group，两个 polygon 并排\n"
                + "    - 原题是图形排列/找规律（一排方、圆、三角，黑白相间）：用 **shapes**，\n"
                + "      一行一组，按顺序填代号，问号位置写 \"?\"。不要用 canvas 自己算坐标\n"
                + "    - 原题是方格涂色：用 grid 的 fills\n"
                + "    - 原题是立体方块：用 cube\n"
                + "3.2 图形复杂度不够会被退回重写。宁可点多一点，也不要画成正方形。\n"
                + "4. 数字要真实算过，答案必须正确——你可以先在 solution 里写出过程\n"
                + "5. 题干用小学生看得懂的话，不要出现「如图所示」却又不给图\n"
                + "5.1 【题干不要复述图形】图会画出来，题干里不要再写\n"
                + "    「第1组是空白圆形、实心三角形……」这种逐个报图案的话。\n"
                + "    示例——\n"
                + "    ❌ 太长：观察第1组和第2组的图形排列，猜第3组\"？\"处填什么。\n"
                + "       第1组：空白圆形、实心三角形、空白三角形……第3组：……\n"
                + "    ✅ 正好：观察下面三组图形的排列规律，猜一猜第3组\"？\"\n"
                + "       处应该填什么图形。\n"
                + "    题干只说「看规律、问什么」，图形细节交给 figure。\n"
                + "5.2 有图形时题干控制在 50 字内；纯文字应用题不受限。\n"
                + "6. 出够题就调用 finish\n";
    }

    private JSONArray toolSchema() throws Exception {
        JSONArray tools = new JSONArray();

        JSONObject kind = new JSONObject();
        kind.put("kind", str("英文标识，如 count_blocks"));
        kind.put("name", str("中文题型名，如 数方块"));
        tools.put(fn("set_kind", "确定这是什么题型", required(kind, "kind", "name")));

        JSONObject pr = new JSONObject();
        pr.put("stem", str("题干"));
        pr.put("answer", str("答案"));
        pr.put("solution", str("一句话解法"));
        pr.put("figure", obj("图形 JSON，见系统提示"));
        tools.put(fn("add_practice", "【一题】添加一道同类型练习题",
                required(pr, "stem", "answer")));

        tools.put(fn("finish", "出够了", new JSONObject()));
        return tools;
    }

    static JSONObject str(String desc) throws Exception {
        return new JSONObject().put("type", "string").put("description", desc);
    }

    static JSONObject obj(String desc) throws Exception {
        return new JSONObject().put("type", "object").put("description", desc);
    }

    static JSONObject required(JSONObject props, String... keys) throws Exception {
        JSONArray arr = new JSONArray();
        for (String k : keys) arr.put(k);
        return new JSONObject().put("type", "object").put("properties", props)
                .put("required", arr);
    }

    static JSONObject fn(String name, String desc, JSONObject params) throws Exception {
        JSONObject f = new JSONObject();
        f.put("name", name);
        f.put("description", desc);
        f.put("parameters", params);
        return new JSONObject().put("type", "function").put("function", f);
    }
}
