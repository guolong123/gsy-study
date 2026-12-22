package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 出卷 Agent：模型通过工具一道一道组卷，而不是一次吐出整份试卷。
 *
 * 每个 add_* 工具负责「生成一个题型分块」，按题型自动归入
 * 听力 / 笔试 / 阅读理解三个 section。
 */
public class PaperAgent {

    static final int MAX_TURNS = 16;

    private final Context ctx;
    private final Textbook.Book book;
    private final List<Textbook.Unit> units;
    private final String scope;

    /** section name -> parts */
    private final JSONObject sections = new JSONObject();
    private final List<String> sectionOrder = new ArrayList<>();
    private String title = "";

    public interface Progress {
        void onTurn(int turn, int parts, int items, String doing);

        void onLog(String line);
    }

    private Progress cb;
    private String runId;

    public PaperAgent(Context c, Textbook.Book book, List<Textbook.Unit> units, String scope) {
        this.ctx = c;
        this.book = book;
        this.units = units;
        this.scope = scope;
    }

    public void setRunId(String id) {
        this.runId = id;
    }

    private void log(String s) {
        if (cb != null) cb.onLog(s);
    }

    // ------------------------------------------------------------ 词表

    private List<Textbook.Word> allWords() {
        List<Textbook.Word> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Textbook.Unit u : units) {
            for (Textbook.Word w : u.words) {
                if (seen.add(w.w.toLowerCase())) out.add(w);
            }
        }
        return out;
    }

    private String wordList() {
        StringBuilder sb = new StringBuilder();
        for (Textbook.Word w : allWords()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(w.w);
            if (!w.zh.isEmpty()) sb.append("(").append(w.zh).append(")");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ 主循环

    public JSONObject run(Progress p) throws Exception {
        this.cb = p;
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt()));
        messages.put(new JSONObject().put("role", "user").put("content",
                "教材：" + book.publisher + " " + book.label + "\n"
                        + "范围：" + scopeNames() + "\n"
                        + "生词：" + wordList() + "\n\n"
                        + "请开始组卷。"));

        JSONArray tools = toolSchema();

        for (int turn = 0; turn < MAX_TURNS; turn++) {
            if (cb != null) {
                cb.onTurn(turn + 1, partCount(), itemCount(),
                        partCount() == 0 ? "开始出卷" : "已出 " + itemCount() + " 题");
            }
            JSONObject body = new JSONObject();
            body.put("model", Providers.current().defaultTextModel());
            body.put("messages", messages);
            body.put("tools", tools);
            body.put("tool_choice", "auto");
            body.put("temperature", 0.6);
            body.put("max_tokens", 5000);
            body.put("reasoning_effort", "low");

            JSONObject resp = Api.rawChat(body);
            JSONObject msg = resp.getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message");
            JSONArray calls = LessonAgent.cleanCalls(msg.optJSONArray("tool_calls"));
            if (calls.length() == 0) {
                messages.put(new JSONObject().put("role", "assistant")
                        .put("content", msg.optString("content", "")));
                messages.put(new JSONObject().put("role", "user").put("content",
                        partCount() == 0 ? "继续组卷，先用工具出题。"
                                : "如果试卷已经够卷了，调用 finish_paper；否则继续 add_* 补题。"));
                continue;
            }
            messages.put(new JSONObject().put("role", "assistant").put("tool_calls", calls));

            for (int i = 0; i < calls.length(); i++) {
                JSONObject call = calls.getJSONObject(i);
                JSONObject fn = call.optJSONObject("function");
                String name = fn == null ? "" : fn.optString("name");
                JSONObject args = new JSONObject(
                        safeJson(fn == null ? "" : fn.optString("arguments")));
                long t0 = System.currentTimeMillis();
                String out = "{}";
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
                LessonLog.tool(ctx, runId, name, briefArg(name, args),
                        err.isEmpty(), System.currentTimeMillis() - t0, err);
                messages.put(new JSONObject().put("role", "tool")
                        .put("tool_call_id", call.optString("id"))
                        .put("content", out));
            }
        }

        JSONObject paper = new JSONObject();
        paper.put("title", title.isEmpty() ? (book.label + " " + scopeNames() + " 测验") : title);
        JSONArray arr = new JSONArray();
        for (String name : sectionOrder) {
            JSONObject sec = sections.optJSONObject(name);
            if (sec == null) continue;
            JSONArray parts = sec.optJSONArray("parts");
            if (parts == null || parts.length() == 0) continue;
            sec.put("name", name);
            arr.put(sec);
        }
        paper.put("sections", arr);
        return paper;
    }

    private String safeJson(String s) {
        String t = s == null ? "" : s.trim();
        return t.startsWith("{") ? t : "{}";
    }

    private String scopeNames() {
        StringBuilder sb = new StringBuilder();
        for (Textbook.Unit u : units) {
            if (sb.length() > 0) sb.append("、");
            sb.append(u.title.isEmpty() ? ("Unit " + u.no) : u.title);
        }
        return sb.toString();
    }

    private int itemCount() {
        int n = 0;
        for (String name : sectionOrder) {
            JSONObject sec = sections.optJSONObject(name);
            if (sec == null) continue;
            JSONArray parts = sec.optJSONArray("parts");
            for (int i = 0; parts != null && i < parts.length(); i++) {
                JSONArray items = parts.optJSONObject(i).optJSONArray("items");
                if (items != null) n += items.length();
            }
        }
        return n;
    }

    private int partCount() {
        int n = 0;
        for (String name : sectionOrder) {
            JSONObject sec = sections.optJSONObject(name);
            if (sec == null) continue;
            JSONArray parts = sec.optJSONArray("parts");
            if (parts != null) n += parts.length();
        }
        return n;
    }

    // ------------------------------------------------------------ 工具

    private String dispatch(String name, JSONObject a) throws Exception {
        switch (name) {
            case "list_words":
                return listWords();
            case "add_listen_word":
                return addPart("听力部分", "listen_word", a);
            case "add_listen_sentence":
                return addPart("听力部分", "listen_sentence", a);
            case "add_listen_passage":
                return addPart("听力部分", "listen_passage", a);
            case "add_fill":
                return addPart("笔试部分", "fill", a);
            case "add_choose":
                return addPart("笔试部分", "choose", a);
            case "add_reading":
                return addPart("阅读理解", "reading", a);
            case "finish_paper":
                title = a.optString("title", title);
                log("✓ 组卷完成：" + itemCount() + " 题");
                return "{\"ok\":true,\"items\":" + itemCount() + "}";
            default:
                return "{\"error\":\"unknown tool\"}";
        }
    }

    private String listWords() throws Exception {
        JSONArray arr = new JSONArray();
        for (Textbook.Word w : allWords()) {
            arr.put(new JSONObject().put("word", w.w).put("zh", w.zh));
        }
        return new JSONObject().put("words", arr).toString();
    }

    /** 生成一个题型分块并归入对应 section */
    private String addPart(String section, String kind, JSONObject a) throws Exception {
        int count = Math.max(1, Math.min(8, a.optInt("count", 3)));
        log("出题 · " + labelOf(kind) + " × " + count);

        String prompt = partPrompt(kind, count);
        JSONObject r = Api.chatJson("你是小学英语命题老师。只输出 JSON。", prompt, 0.7, 4000);
        JSONArray items = r.optJSONArray("items");
        if (items == null || items.length() == 0) {
            return "{\"error\":\"没生成出题目\"}";
        }

        JSONObject part = new JSONObject();
        String name = a.optString("name", "");
        part.put("name", name.isEmpty() ? autoName(section, kind) : name);
        part.put("kind", kind);
        String passage = r.optString("passage", "");
        if (!passage.isEmpty()) part.put("passage", passage);
        part.put("items", items);

        JSONObject sec = sections.optJSONObject(section);
        if (sec == null) {
            sec = new JSONObject();
            sec.put("parts", new JSONArray());
            sections.put(section, sec);
            sectionOrder.add(section);
        }
        sec.optJSONArray("parts").put(part);

        return "{\"ok\":true,\"kind\":\"" + kind + "\",\"items\":" + items.length()
                + ",\"total\":" + itemCount() + "}";
    }

    /** 每个题型的出题提示词 */
    private String partPrompt(String kind, int count) {
        String base = "本单元生词：" + wordList() + "\n数量：" + count + " 题。\n"
                + "只输出 JSON：{\"passage\":\"可选\",\"items\":[...]}\n";
        switch (kind) {
            case "listen_word":
                return base + "题型：听单词，选出你听到的词。每题："
                        + "{\"audio\":\"要朗读的单词\",\"q\":\"选出你听到的词\",\"options\":[\"词1\",\"词2\",\"词3\"],"
                        + "\"answer\":正确选项下标,\"score\":2}。"
                        + "干扰项要是发音相近的真实单词。";
            case "listen_sentence":
                return base + "题型：听句子，选出正确的回答。每题："
                        + "{\"audio\":\"要朗读的英文句子\",\"q\":\"听句子，选出正确的回答\","
                        + "\"options\":[\"回答1\",\"回答2\",\"回答3\"],\"answer\":正确选项下标,\"score\":4}。";
            case "listen_passage":
                return base + "题型：听短文选答案。先在 passage 字段写一段 30-50 词短文，"
                        + "再出题目。每题：{\"audio\":\"\",\"q\":\"关于短文的问题\","
                        + "\"options\":[\"选项1\",\"选项2\",\"选项3\"],\"answer\":正确选项下标,\"score\":6}。";
            case "fill":
                return base + "题型：根据中文提示填英文单词。每题："
                        + "{\"q\":\"（中文意思）___ 例如：我有一顶____（帽子）\",\"answer\":\"正确单词\",\"score\":5}。"
                        + "题干里用 ___ 表示要填的位置。";
            case "choose":
                return base + "题型：选择填空。每题："
                        + "{\"q\":\"含 ___ 的英文句子\",\"options\":[\"词1\",\"词2\",\"词3\"],"
                        + "\"answer\":正确选项下标,\"score\":5}。";
            case "reading":
                return base + "题型：阅读理解。先在 passage 字段写一篇 50-80 词短文（用本单元生词），"
                        + "再出题目。每题：{\"q\":\"关于短文的问题\","
                        + "\"options\":[\"选项1\",\"选项2\",\"选项3\"],\"answer\":正确选项下标,\"score\":5}。";
            default:
                return base;
        }
    }

    static String labelOf(String kind) {
        switch (kind) {
            case "listen_word":     return "听单词选词";
            case "listen_sentence": return "听句子选答案";
            case "listen_passage":  return "听短文选答案";
            case "fill":            return "填词";
            case "choose":          return "选择填空";
            case "reading":         return "阅读理解";
            default:                return kind;
        }
    }

    private String autoName(String section, String kind) {
        return labelOf(kind);
    }

    static String briefArg(String name, JSONObject a) {
        return a.has("count") ? (a.optInt("count") + " 题") : "";
    }

    // ------------------------------------------------------------ 提示词与 schema

    private String systemPrompt() {
        return "你是资深小学英语命题老师，正在用工具一道道组一份单元测验卷。\n\n"
                + "可用工具：\n"
                + "- list_words：查看本单元生词\n"
                + "- add_listen_word(count)：听力第一块，听单词选词（易）\n"
                + "- add_listen_sentence(count)：听力第二块，听句子选答案（中）\n"
                + "- add_listen_passage(count)：听力第三块，听短文选答案（难）\n"
                + "- add_fill(count)：笔试，根据中文填英文单词\n"
                + "- add_choose(count)：笔试，选择填空\n"
                + "- add_reading(count)：阅读理解（自动带短文）\n"
                + "- finish_paper(title)：组卷完成\n\n"
                + "组卷要求：\n"
                + "1. 先 list_words 看词表。\n"
                + "2. 一份完整卷子：听力共 40 分左右（听词 5 题 2 分、听句 3 题 4 分、听短文 2 题 6 分），"
                + "笔试 40 分左右（填词 4 题 5 分、选择 4 题 5 分），阅读 20 分（4 题 5 分）。\n"
                + "3. 按由易到难出题，全部围绕本单元生词和句型。\n"
                + "4. 出完所有部分后调用 finish_paper 给卷子起个名字。\n"
                + "5. 不要自己编题目内容，一律用 add_* 工具生成。";
    }

    private JSONArray toolSchema() throws Exception {
        JSONArray tools = new JSONArray();
        tools.put(fn("list_words", "查看本单元全部生词和释义", new JSONObject()));
        tools.put(fn("add_listen_word", "生成一块「听单词选词」听力题",
                params("count", "题数，建议 5")));
        tools.put(fn("add_listen_sentence", "生成一块「听句子选答案」听力题",
                params("count", "题数，建议 3")));
        tools.put(fn("add_listen_passage", "生成一块「听短文选答案」听力题",
                params("count", "题数，建议 2")));
        tools.put(fn("add_fill", "生成一块填词题（中文提示，填英文）",
                params("count", "题数，建议 4")));
        tools.put(fn("add_choose", "生成一块选择填空题",
                params("count", "题数，建议 4")));
        tools.put(fn("add_reading", "生成一块阅读理解（自带短文）",
                params("count", "题数，建议 4")));
        tools.put(fn("finish_paper", "组卷完成", params("title", "卷子名称")));
        return tools;
    }

    private JSONObject fn(String name, String desc, JSONObject props) throws Exception {
        JSONObject p = new JSONObject();
        p.put("type", "object");
        p.put("properties", props);
        JSONObject f = new JSONObject();
        f.put("name", name);
        f.put("description", desc);
        f.put("parameters", p);
        return new JSONObject().put("type", "function").put("function", f);
    }

    private JSONObject params(String key, String desc) throws Exception {
        JSONObject props = new JSONObject();
        props.put(key, new JSONObject().put("type", "integer").put("description", desc));
        return props;
    }
}
