package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 语文内容 Agent：用工具把一首古诗/一篇古文组装出来。
 *
 * 工具级：set_meta / add_line / set_translation / add_note / set_background / finish
 * 每加一行就是一行的原文 + 拼音，由模型直接给（它比任何本地库都准）。
 */
public class ChineseAgent {

    static final int MAX_TURNS = 16;

    private final Context ctx;
    private String request;

    private String title = "", author = "", dynasty = "", type = "poem";
    private String translation = "";
    private String context = "";
    private final JSONArray lines = new JSONArray();
    private final JSONArray notes = new JSONArray();
    private String bgPrompt = "";
    private boolean finished = false;

    public interface Progress {
        void onTurn(int turn, int lineCount, String doing);

        void onLog(String line);
    }

    private Progress cb;
    private String runId;

    public ChineseAgent(Context c) {
        this.ctx = c;
    }

    public void setRunId(String id) {
        runId = id;
    }

    private void log(String s) {
        if (cb != null) cb.onLog(s);
    }

    // ------------------------------------------------------------ 主循环

    public JSONObject run(String request, Progress p) throws Exception {
        this.request = request;
        this.cb = p;

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt()));
        messages.put(new JSONObject().put("role", "user").put("content",
                "用户想添加：「" + request + "」\n\n请开始生成内容。"));

        JSONArray tools = toolSchema();
        Map<String, Integer> failStreak = new LinkedHashMap<>();
        int emptyRounds = 0;

        for (int turn = 0; turn < MAX_TURNS && !finished; turn++) {
            if (cb != null) {
                cb.onTurn(turn + 1, lines.length(),
                        lines.length() == 0 ? "正在准备" : "已写 " + lines.length() + " 行");
            }
            JSONObject body = new JSONObject();
            body.put("model", Providers.current().defaultTextModel());
            body.put("messages", messages);
            body.put("tools", tools);
            body.put("tool_choice", "auto");
            body.put("temperature", 0.6);
            body.put("max_tokens", 4000);
            body.put("reasoning_effort", "low");

            JSONObject resp = Api.rawChat(body);
            JSONObject msg = resp.getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message");
            JSONArray calls = LessonAgent.cleanCalls(msg.optJSONArray("tool_calls"));
            if (calls.length() == 0) {
                String content = msg.optString("content", "");
                if (!content.trim().isEmpty()) {
                    messages.put(new JSONObject().put("role", "assistant").put("content", content));
                }
                messages.put(new JSONObject().put("role", "user")
                        .put("content", "继续。内容齐了就调用 finish。"));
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
                }
                LessonLog.tool(ctx, runId, name, briefArg(name, args), err.isEmpty(),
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
        out.put("title", title.isEmpty() ? request : title);
        out.put("author", author);
        out.put("dynasty", dynasty);
        out.put("type", type);
        out.put("lines", lines);
        out.put("translation", translation);
        out.put("context", context);
        out.put("notes", notes);
        JSONObject bg = new JSONObject();
        bg.put("prompt", bgPrompt);
        out.put("background", bg);
        return out;
    }

    // ------------------------------------------------------------ 工具

    private String dispatch(String name, JSONObject a) throws Exception {
        switch (name) {
            case "set_meta":
                title = a.optString("title", title);
                author = a.optString("author", author);
                dynasty = a.optString("dynasty", dynasty);
                String t = a.optString("type", type);
                if (t.matches("poem|ci|prose|text")) type = t;
                log("题目：" + title + " · " + dynasty + author);
                return ok();
            case "add_line":
                return addLine(a);
            case "set_context":
                context = a.optString("text", "");
                log("写创作背景（" + context.length() + " 字）");
                return ok();
            case "set_translation":
                translation = a.optString("text", "");
                log("写译文（" + translation.length() + " 字）");
                return ok();
            case "add_note":
                return addNote(a);
            case "set_background":
                bgPrompt = a.optString("prompt", "");
                log("配图：" + bgPrompt);
                return ok();
            case "finish":
                finished = true;
                log("✓ 完成：" + title + " · " + lines.length() + " 行");
                return ok();
            default:
                return "{\"error\":\"unknown tool\"}";
        }
    }

    private String addLine(JSONObject a) throws Exception {
        String text = a.optString("text", "").trim();
        if (text.isEmpty()) return err("text 不能为空");

        // 去重：同一句不要重复加
        String plain0 = stripPunct(text);
        for (int i = 0; i < lines.length(); i++) {
            JSONObject old = lines.optJSONObject(i);
            if (old != null && stripPunct(old.optString("text", "")).equals(plain0)) {
                return "{\"ok\":true,\"skipped\":\"重复内容已忽略\",\"lines\":" + lines.length() + "}";
            }
        }

        String pinyin = a.optString("pinyin", "").trim();

        // 拼音按「去掉标点后的字数」核对
        String plain = stripPunct(text);
        String[] py = pinyin.isEmpty() ? new String[0] : pinyin.split("\\s+");
        int n = plain.length();
        if (n > 0 && py.length != n) {
            return err("拼音音节数（" + py.length + "）和字数（" + n
                    + "）对不上。请逐字注音，一个字一个音节，不要合并、不要省略。"
                    + "例如 text=\"疑是地上霜\" pinyin=\"yí shì dì shàng shuāng\"");
        }

        // 古诗每行末尾要有标点：第 1、3 句用逗号，第 2、4 句用句号
        if ("poem".equals(type) || "ci".equals(type)) {
            if (!text.matches(".*[，。！？、；：]$")) {
                boolean end = lines.length() % 2 == 1;
                text = text + (end ? "。" : "，");
            }
        }

        JSONObject line = new JSONObject();
        line.put("text", text);
        line.put("pinyin", pinyin);
        // 古文按段落组织
        if (a.optBoolean("new_para", false) || lines.length() == 0) {
            line.put("para", true);
        }
        lines.put(line);
        log("第 " + lines.length() + " 行：" + text);
        return "{\"ok\":true,\"lines\":" + lines.length() + "}";
    }

    private String addNote(JSONObject a) throws Exception {
        String word = a.optString("word", "").trim();
        String meaning = a.optString("meaning", "").trim();
        if (word.isEmpty() || meaning.isEmpty()) return err("word 和 meaning 都要给");
        JSONObject n = new JSONObject();
        n.put("word", word);
        n.put("meaning", meaning);
        notes.put(n);
        log("注释：" + word + " — " + meaning);
        return "{\"ok\":true,\"notes\":" + notes.length() + "}";
    }

    /** 去掉标点和空白，只留正文 */
    static String stripPunct(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\s，。！？、；：,.!?;:…—\"\"'（）()《》〈〉]", "").trim();
    }

    private String ok() throws Exception {
        return "{\"ok\":true,\"lines\":" + lines.length()
                + ",\"notes\":" + notes.length() + "}";
    }

    private String err(String m) throws Exception {
        return "{\"error\":\"" + LessonAgent.esc(m) + "\"}";
    }

    static String briefArg(String name, JSONObject a) {
        switch (name) {
            case "set_meta":   return a.optString("title");
            case "add_line":   return a.optString("text");
            case "add_note":   return a.optString("word");
            default:           return "";
        }
    }

    // ------------------------------------------------------------ 提示词

    private String systemPrompt() {
        return "你是一位语文老师，正在把一篇古诗文整理成 App 里的内容。\n\n"
                + "用工具一步步填写，工具调用顺序建议：\n"
                + "1. set_meta（题目、作者、朝代、类型）\n"
                + "2. add_line 逐行添加原文 + 拼音（一行一次，有几行就调几次）\n"
                + "3. set_context（创作背景：年代、诗人的处境、为什么写、当时在哪儿，60-120 字）\n"
                + "4. set_translation（整篇的白话译文）\n"
                + "5. add_note 添加重点字词注释（2-4 个）\n"
                + "6. set_background（一句画面描述，用来生成插图）\n"
                + "7. finish\n\n"
                + "要求：\n"
                + "1. 原文必须准确，不能改字、不能漏句。\n"
                + "1.1 古诗/词：每一行末尾带标点（逗号或句号），标点由你按原文加。\n"
                + "1.2 古文（type=prose）：**一句一次 add_line**，text 带原文标点，"
                + "pinyin 照常逐字标注（一个字一个音节）。用 new_para=true 标出新段落的第一句。\n"
                + "1.3 古文务必按原文分段（岳阳楼记通常 4-5 段）。\n"
                + "2. 拼音必须带声调，一个字一个音节，用空格分隔，数量要和字数完全一致：\n"
                + "   text=\"床前明月光\" pinyin=\"chuáng qián míng yuè guāng\"\n"
                + "3. 创作背景要具体：哪一年、诗人多大、为什么离家/被贬/游历，"
                + "当时看到什么景象才写下这篇。用讲故事的口吻，不要写成文学评论。\n"
                + "4. 译文用小学生能懂的白话，不要文绉绉。\n"
                + "5. 注释挑真正难懂的字词，不要注释「月」「光」这种都认识的。\n"
                + "6. 背景描述写成一句画面感的话，如：\"月夜庭院，地上如霜，水墨淡彩风\"。\n"
                + "7. 如果用户只说了一个题目，就补全它；如果说的是课文/古文，同样处理。\n"
                + "8. 不要编造不存在的诗，不确定就按用户说的原样处理。";
    }

    private JSONArray toolSchema() throws Exception {
        JSONArray tools = new JSONArray();

        JSONObject meta = new JSONObject();
        meta.put("title", str("题目，如「静夜思」"));
        meta.put("author", str("作者，如「李白」；古文的作者也要给"));
        meta.put("dynasty", str("朝代，如「唐」"));
        meta.put("type", enumStr("类型", "poem", "ci", "prose", "text"));
        tools.put(fn("set_meta", "设置标题、作者、朝代、类型", required(meta, "title")));

        JSONObject line = new JSONObject();
        line.put("text", str("这一行的原文（古诗带标点；古文给一整段）"));
        line.put("pinyin", str("拼音，带声调空格分隔；古文可以不填"));
        line.put("new_para", new JSONObject().put("type", "boolean")
                .put("description", "古文：这一段是不是新的一段开头"));
        tools.put(fn("add_line", "添加一行原文和拼音（一诗多行就调多次）", required(line, "text", "pinyin")));

        tools.put(fn("set_context",
                "设置创作背景：作者在什么时代、什么处境下写的这篇，60-120 字，用讲故事的口吻",
                required(new JSONObject().put("text", str("创作背景描述")), "text")));

        tools.put(fn("set_translation", "设置整篇的白话译文",
                required(new JSONObject().put("text", str("译文")), "text")));

        JSONObject note = new JSONObject();
        note.put("word", str("难懂的字或词"));
        note.put("meaning", str("白话解释"));
        tools.put(fn("add_note", "添加一个重点字词注释", required(note, "word", "meaning")));

        tools.put(fn("set_background", "设置插图描述（用来生成背景图）",
                required(new JSONObject().put("prompt", str("一句画面描述")), "prompt")));

        tools.put(fn("finish", "内容填完", new JSONObject()));
        return tools;
    }

    private JSONObject str(String d) throws Exception {
        return new JSONObject().put("type", "string").put("description", d);
    }

    private JSONObject enumStr(String d, String... vs) throws Exception {
        JSONArray a = new JSONArray();
        for (String v : vs) a.put(v);
        return new JSONObject().put("type", "string").put("description", d).put("enum", a);
    }

    private JSONObject required(JSONObject props, String... keys) throws Exception {
        JSONObject p = new JSONObject();
        p.put("type", "object");
        p.put("properties", props);
        JSONArray req = new JSONArray();
        for (String k : keys) req.put(k);
        p.put("required", req);
        return p;
    }

    private JSONObject fn(String name, String desc, JSONObject params) throws Exception {
        JSONObject f = new JSONObject();
        f.put("name", name);
        f.put("description", desc);
        f.put("parameters", params);
        return new JSONObject().put("type", "function").put("function", f);
    }
}
