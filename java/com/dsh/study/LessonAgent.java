package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 教案 Agent：模型通过工具调用来「编排」一堂课，而不是填空。
 *
 * 工具负责产出可用的教学内容（词卡、例句、题、阅读），
 * Agent 决定顺序、详略、以及每个单元该侧重什么教法。
 */
public class LessonAgent {

    static final int MAX_TURNS = 30;

    private final Context ctx;
    private final Textbook.Book book;
    private final Textbook.Unit unit;
    private final List<JSONObject> steps =
            java.util.Collections.synchronizedList(new ArrayList<JSONObject>());
    private final Set<String> covered =
            java.util.Collections.synchronizedSet(new HashSet<String>());
    private final Set<String> usedImages = new HashSet<>();
    private String goal = "";
    private boolean finished = false;

    /** 进度回调：当前轮次、已编排步数、已覆盖词数、总词数、当前动作 */
    public interface Progress {
        void onTurn(int turn, int stepCount, int covered, int totalWords, String doing);

        /** 备课时的一行日志 */
        void onLog(String line);
    }

    private Progress cb0;
    private String runId;

    private void log(String s) {
        if (cb0 != null) cb0.onLog(s);
    }

    public void setRunId(String id) {
        this.runId = id;
    }

    public LessonAgent(Context c, Textbook.Book book, Textbook.Unit unit) {
        this.ctx = c;
        this.book = book;
        this.unit = unit;
    }

    public List<JSONObject> steps() {
        return steps;
    }

    public String goal() {
        return goal;
    }

    // ------------------------------------------------------------ 主循环

    public JSONObject run(Progress cb) throws Exception {
        this.cb0 = cb;
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt()));
        messages.put(new JSONObject().put("role", "user").put("content", taskPrompt()));

        JSONArray tools = toolSchema();
        int emptyRounds = 0;

        for (int turn = 0; turn < MAX_TURNS && !finished; turn++) {
            if (cb != null) {
                cb.onTurn(turn + 1, steps.size(), covered.size(), unit.words.size(),
                        steps.isEmpty() ? "正在读词表" : "正在编排第 " + (steps.size() + 1) + " 步");
            }

            JSONObject body = new JSONObject();
            body.put("model", Providers.current().defaultTextModel());
            body.put("messages", messages);
            body.put("tools", tools);
            body.put("tool_choice", "auto");
            body.put("temperature", 0.5);
            body.put("max_tokens", 4000);
            body.put("reasoning_effort", "low");

            JSONObject resp = Api.rawChat(body);
            JSONObject msg = resp.getJSONArray("choices").getJSONObject(0).getJSONObject("message");

            // 没有工具调用 → 它想说完了
            JSONArray calls = cleanCalls(msg.optJSONArray("tool_calls"));
            if (calls.length() == 0) {
                String content = msg.optString("content", "");
                if (!content.trim().isEmpty()) {
                    messages.put(new JSONObject().put("role", "assistant").put("content", content));
                }
                messages.put(new JSONObject().put("role", "user")
                        .put("content", "继续。如果课程已经完整，调用 finish_lesson；"
                                + "否则继续 add_step 补齐还没有覆盖的词。"));
                continue;
            }

            // 把 assistant 的 tool_calls 记进历史
            messages.put(new JSONObject().put("role", "assistant").put("tool_calls", calls));

            // 同一轮的多个工具并行跑（句子生成是网络调用，串行会拖很久）
            final String[] results = new String[calls.length()];
            final int n = calls.length();
            java.util.concurrent.ExecutorService pool =
                    java.util.concurrent.Executors.newFixedThreadPool(Math.min(4, Math.max(1, n)));
            final List<Runnable> jobs = new ArrayList<>();
            for (int i = 0; i < calls.length(); i++) {
                final int idx = i;
                final JSONObject call = calls.getJSONObject(i);
                jobs.add(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            JSONObject fn = call.optJSONObject("function");
                            if (fn == null) {
                                results[idx] = "{\"error\":\"bad call\"}";
                                return;
                            }
                            results[idx] = exec(fn.optString("name"),
                                    new JSONObject(optJson(fn.optString("arguments"))));
                        } catch (Exception e) {
                            results[idx] = "{\"error\":\"" + esc(String.valueOf(e.getMessage())) + "\"}";
                        }
                    }
                });
            }
            for (Runnable r : jobs) pool.execute(r);
            pool.shutdown();
            try {
                pool.awaitTermination(3, java.util.concurrent.TimeUnit.MINUTES);
            } catch (InterruptedException ignored) {
            }

            boolean allFailed = true;
            for (int i = 0; i < calls.length(); i++) {
                String r = results[i] == null ? "{}" : results[i];
                if (!r.contains("\"error\"") && !r.contains("\"skipped\"")) allFailed = false;
                messages.put(new JSONObject()
                        .put("role", "tool")
                        .put("tool_call_id", calls.getJSONObject(i).optString("id"))
                        .put("content", r));
            }
            // 连续几轮啥都没干成 → 收工，别一直空转
            if (allFailed) {
                emptyRounds++;
                if (emptyRounds >= 3) {
                    Dbg.log("LESSON", "连续 " + emptyRounds + " 轮无产出，提前结束");
                    break;
                }
            } else {
                emptyRounds = 0;
            }
        }

        // 收尾：词没覆盖全，补一轮
        if (!coveredAll()) {
            if (cb != null) {
                cb.onTurn(MAX_TURNS, steps.size(), covered.size(), unit.words.size(), "补齐遗漏的词");
            }
            messages.put(new JSONObject().put("role", "user")
                    .put("content", "还差这些词没教：" + missingWords()
                            + "。用 add_step 为它们各补一步 teach，然后 finish_lesson。"));
            for (int i = 0; i < 4 && !finished; i++) {
                JSONObject body = new JSONObject();
                body.put("model", Providers.current().defaultTextModel());
                body.put("messages", messages);
                body.put("tools", toolSchema());
                body.put("tool_choice", "auto");
                body.put("temperature", 0.5);
                body.put("max_tokens", 4000);
                body.put("reasoning_effort", "low");
                JSONObject resp = Api.rawChat(body);
                JSONObject msg = resp.getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message");
                JSONArray calls = msg.optJSONArray("tool_calls");
                if (calls == null || calls.length() == 0) break;
                messages.put(new JSONObject().put("role", "assistant").put("tool_calls", calls));
                for (int k = 0; k < calls.length(); k++) {
                    JSONObject call = calls.getJSONObject(k);
                    JSONObject fn = call.optJSONObject("function");
                    if (fn == null) continue;
                    String result = exec(fn.optString("name"),
                            new JSONObject(optJson(fn.optString("arguments"))));
                    messages.put(new JSONObject().put("role", "tool")
                            .put("tool_call_id", call.optString("id"))
                            .put("content", result));
                }
            }
        }

        // 组装成教案
        JSONObject out = new JSONObject();
        out.put("goal", goal.isEmpty() ? defaultGoal() : goal);
        JSONArray arr = new JSONArray();
        for (JSONObject s : steps) arr.put(s);
        out.put("steps", arr);
        if (reading != null) out.put("reading", reading);
        return out;
    }

    private JSONObject reading;

    private String optJson(String s) {
        String t = s == null ? "" : s.trim();
        if (t.isEmpty()) return "{}";
        if (!t.startsWith("{")) return "{}";
        return t;
    }

    // ------------------------------------------------------------ 工具实现

    /** 同一个工具连续失败多少次了（止损用） */
    private final java.util.Map<String, Integer> failStreak = new java.util.HashMap<>();

    private String exec(String name, JSONObject args) {
        long t0 = System.currentTimeMillis();
        String arg = briefArg(name, args);
        int s0 = failStreak.containsKey(name) ? failStreak.get(name) : 0;
        if (s0 >= 3) {
            log("跳过 " + name + "（已连续失败 " + s0 + " 次）");
            return "{\"skipped\":true,\"hint\":\"这个工具坏掉了，请换别的工具或直接 finish_lesson\"}";
        }
        String out;
        try {
            log(describeCall(name, args));
            out = dispatch(name, args);
        } catch (Exception e) {
            out = "{\"error\":\"" + esc(String.valueOf(e.getMessage())) + "\"}";
        }
        String err = "";
        boolean ok = true;
        try {
            if (out.contains("\"error\"")) {
                ok = false;
                JSONObject o = new JSONObject(out);
                err = o.optString("error", "");
            }
        } catch (Exception ignored) {
        }
        int streak = failStreak.containsKey(name) ? failStreak.get(name) : 0;
        if (ok) {
            failStreak.put(name, 0);
        } else {
            streak++;
            failStreak.put(name, streak);
            // 连续失败太多次：别让它一直重试，明确要求换做法
            if (streak >= 3) {
                out = "{\"error\":\"" + esc(err) + "\",\"give_up\":true,"
                        + "\"hint\":\"这个工具已经连续失败 " + streak
                        + " 次，请不要再调用它，改用其他工具或直接 finish_lesson\"}";
            }
        }
        LessonLog.tool(ctx, runId, name, arg, ok,
                System.currentTimeMillis() - t0, err);
        return out;
    }

    /** 记录用的简短参数 */
    static String briefArg(String name, JSONObject a) {
        switch (name) {
            case "make_word_card":
            case "make_sentence":
            case "make_quiz":
            case "add_word_step":
            case "add_quiz_step":
                return a.optString("word");
            case "make_reading":
                return a.optInt("words_count", 120) + " 词";
            case "add_step":
                return a.optString("phase");
            default:
                return "";
        }
    }

    // ------------------------------------------------------------ 一屏一调用

    private String dispatch(String name, JSONObject args) throws Exception {
        switch (name) {
            case "list_words":
                return listWords();
            case "add_text_screen":
                return addTextScreen(args);
            case "add_word_screen":
                return addWordScreen(args);
            case "add_choice_screen":
                return addChoiceScreen(args);
            case "add_fill_screen":
                return addFillScreen(args);
            case "add_reading_screen":
                return addReadingScreen(args);
            case "finish_lesson":
                goal = args.optString("goal", goal);
                finished = true;
                log("✓ 编排完成，共 " + steps.size() + " 屏");
                return "{\"ok\":true,\"screens\":" + steps.size() + "}";
            default:
                return "{\"error\":\"unknown tool\"}";
        }
    }

    /**
     * 词卡屏：一次调用产出一整屏。
     * 内部会自己补跟读句（没给的话），并把「词 + 句」绑定好，
     * 配图和音频由后续预取阶段按这个绑定生成。
     */
    private String addWordScreen(JSONObject a) throws Exception {
        String w = a.optString("w", a.optString("word", "")).trim();
        if (w.isEmpty()) return err("缺少 w");

        String zh = a.optString("zh", "").trim();
        if (zh.isEmpty()) {
            Textbook.Word found = findWord(w);
            if (found != null) zh = found.zh;
        }
        String emoji = a.optString("emoji", "").trim();
        String sentence = a.optString("sentence", "").trim();
        String sentenceZh = a.optString("sentence_zh", "").trim();

        // 没给句子 / 句子不含这个词 → 工具内部自己写一句，保证不会错位
        if (sentence.isEmpty() || !containsWord(sentence, w)) {
            String[] pair = makeSentenceFor(w, zh);
            if (pair != null && pair[0] != null && !pair[0].isEmpty()) {
                sentence = pair[0];
                if (sentenceZh.isEmpty()) sentenceZh = pair[1];
            } else {
                String[] fb = Lesson.sentenceAndZh(w, zh);
                sentence = fb[0];
                if (sentenceZh.isEmpty()) sentenceZh = fb[1];
            }
        }

        JSONObject card = new JSONObject();
        card.put("type", "word");
        card.put("w", w);
        card.put("zh", zh);
        if (!emoji.isEmpty()) card.put("emoji", emoji);
        card.put("image", "auto");

        JSONObject target = new JSONObject();
        target.put("type", "target");
        target.put("text", sentence);
        target.put("zh", sentenceZh);

        JSONArray show = new JSONArray();
        show.put(card);
        show.put(target);

        JSONObject screen = new JSONObject();
        screen.put("phase", "teach");
        screen.put("say", sentence);
        screen.put("show", show);
        screen.put("wait", "speak");
        steps.add(screen);

        covered.add(w.toLowerCase());
        log("词卡屏「" + w + "」：" + sentence);
        return ok();
    }

    /** 让模型为这个词写一句，失败返回 null */
    private String[] makeSentenceFor(String w, String zh) {
        try {
            JSONObject r = Api.chatJson("你是小学英语老师。只输出 JSON。",
                    "为单词 \"" + w + "\"（" + (zh.isEmpty() ? "英文词" : zh)
                            + "）写一句适合小学生的英文例句，4-8 个词，必须用上 \"" + w + "\"。"
                            + "只输出：{\"en\":\"...\",\"zh\":\"中文翻译\"}", 0.5, 900);
            String en = r.optString("en", "").trim();
            if (en.isEmpty()) return null;
            return new String[]{en, r.optString("zh", "")};
        } catch (Exception e) {
            return null;
        }
    }

    /** 文字屏：开场、讲解、总结 */
    private String addTextScreen(JSONObject a) throws Exception {
        String phase = a.optString("phase", "summary");
        if (!phase.matches("warmup|teach|summary")) phase = "summary";

        JSONArray show = new JSONArray();
        String title = a.optString("title", "").trim();
        String body = a.optString("text", "").trim();
        String emoji = a.optString("emoji", "").trim();
        if (!emoji.isEmpty() && title.isEmpty() && body.isEmpty()) {
            show.put(new JSONObject().put("type", "text").put("text", emoji));
        }
        if (!title.isEmpty()) {
            show.put(new JSONObject().put("type", "title").put("text", title));
        }
        if (!body.isEmpty()) {
            show.put(new JSONObject().put("type", "text").put("text", body).put("tone", "hint"));
        }
        if (show.length() == 0) return err("title / text / emoji 至少要给一个");

        JSONObject screen = new JSONObject();
        screen.put("phase", phase);
        screen.put("say", a.optString("say", ""));
        screen.put("show", show);
        screen.put("wait", "tap");
        steps.add(screen);
        log("文字屏 · " + LessonAgent.phaseName(phase));
        return ok();
    }

    /** 解析 options：数组、JSON 字符串、竖线分隔、逗号分隔都能吃 */
    static JSONArray parseOptions(JSONObject a) {
        JSONArray arr = a.optJSONArray("options");
        if (arr != null && arr.length() >= 2) return arr;
        for (String k : new String[]{"options", "choices", "items", "answers", "opts"}) {
            String s = a.optString(k, "").trim();
            if (s.isEmpty()) continue;
            if (s.startsWith("[")) {
                try {
                    JSONArray p = new JSONArray(s);
                    if (p.length() >= 2) return p;
                } catch (Exception ignored) {
                }
            }
            String[] parts = s.split("\\s*[|｜;；,，]\\s*");
            if (parts.length >= 2) {
                JSONArray p = new JSONArray();
                for (String x : parts) {
                    if (!x.trim().isEmpty()) p.put(x.trim());
                }
                if (p.length() >= 2) return p;
            }
        }
        JSONArray nested = a.optJSONArray("choices");
        if (nested != null && nested.length() >= 2) return nested;
        return null;
    }

    /** 选择题屏 */
    private String addChoiceScreen(JSONObject a) throws Exception {
        JSONArray raw = parseOptions(a);
        if (raw == null || raw.length() < 2) {
            return err("options 格式不对。请这样传：options=\"star|sun|moon\"（用竖线分隔），answer=\"star\"");
        }
        String q = LessonView.questionText(a);
        if (q.isEmpty()) return err("缺少 q");

        String answer = a.optString("answer", "").trim();
        JSONArray opts = new JSONArray();
        boolean any = false;
        for (int i = 0; i < raw.length(); i++) {
            Object o = raw.opt(i);
            String text;
            boolean correct;
            if (o instanceof String) {
                text = ((String) o).trim();
                correct = !answer.isEmpty() && answer.equalsIgnoreCase(text);
            } else {
                JSONObject jo = (JSONObject) o;
                text = LessonView.optionText(jo);
                correct = jo.optBoolean("correct", false)
                        || (!answer.isEmpty() && answer.equalsIgnoreCase(text));
            }
            if (text == null || text.trim().isEmpty()) return err("有选项内容为空");
            if (correct) any = true;
            opts.put(new JSONObject().put("text", text).put("correct", correct));
        }
        if (!any) return err("选项里没有正确答案，answer 要和某个选项一字不差");

        JSONObject block = new JSONObject();
        block.put("type", "choice");
        block.put("q", q);
        block.put("options", opts);
        JSONArray show = new JSONArray();
        show.put(block);

        JSONObject screen = new JSONObject();
        screen.put("phase", "quiz");
        screen.put("say", a.optString("say", "Choose the right answer."));
        screen.put("show", show);
        screen.put("wait", "answer");
        steps.add(screen);
        log("选择题屏：" + q);
        return ok();
    }

    /** 填空题屏 */
    private String addFillScreen(JSONObject a) throws Exception {
        String q = LessonView.questionText(a);
        String answer = a.optString("answer", "").trim();
        if (q.isEmpty() || answer.isEmpty()) return err("q 和 answer 都要给");

        JSONObject block = new JSONObject();
        block.put("type", "fill");
        block.put("q", q);
        block.put("answer", answer);
        JSONArray show = new JSONArray();
        show.put(block);

        JSONObject screen = new JSONObject();
        screen.put("phase", "quiz");
        screen.put("say", a.optString("say", "Fill in the blank."));
        screen.put("show", show);
        screen.put("wait", "answer");
        steps.add(screen);
        log("填空屏：" + q);
        return ok();
    }

    /** 阅读屏 */
    private String addReadingScreen(JSONObject a) throws Exception {
        String text = a.optString("text", "").trim();
        if (text.isEmpty()) return err("缺少 text（短文）");
        String title = a.optString("title", "Reading").trim();

        JSONObject reading = new JSONObject();
        reading.put("title", title);
        reading.put("text", text);
        reading.put("imagePrompt", a.optString("image_prompt", ""));
        JSONArray nw = a.optJSONArray("new_words");
        reading.put("newWords", nw == null ? new JSONArray() : nw);
        JSONArray qs = a.optJSONArray("questions");
        reading.put("questions", qs == null ? new JSONArray() : qs);
        this.reading = reading;

        JSONObject screen = new JSONObject();
        screen.put("phase", "read");
        screen.put("say", a.optString("say", "Let's read a story."));
        JSONArray show = new JSONArray();
        show.put(new JSONObject().put("type", "article"));
        screen.put("show", show);
        screen.put("wait", "tap");
        steps.add(screen);
        log("阅读屏：「" + title + "」");
        return ok();
    }

    private String ok() throws Exception {
        return "{\"ok\":true,\"screens\":" + steps.size()
                + ",\"remaining\":" + remainingJson() + "}";
    }

    private String err(String msg) throws Exception {
        return "{\"error\":\"" + esc(msg) + "\",\"remaining\":" + remainingJson() + "}";
    }

    /** 句子是否用上了这个词（忽略大小写、标点、简单变形） */
    static boolean containsWord(String sentence, String word) {
        String s = norm(sentence);
        String w = norm(word);
        if (w.isEmpty()) return true;
        if (s.contains(w)) return true;
        if (s.contains(w + "s") || s.contains(w + "es")) return true;
        if (w.endsWith("e") && s.contains(w.substring(0, w.length() - 1))) return true;
        return false;
    }

    static String norm(String s) {
        if (s == null) return "";
        return s.toLowerCase().replaceAll("[^a-z0-9]+", " ").trim();
    }

    private String listWords() throws Exception {
        JSONArray arr = new JSONArray();
        for (Textbook.Word w : unit.words) {
            arr.put(new JSONObject().put("word", w.w).put("zh", w.zh));
        }
        return new JSONObject().put("words", arr).toString();
    }

    /**
     * 生成一张词卡。不调接口（否则 8 个词就是 8 次调用，太慢），
     * emoji 由 agent 在 add_step 时自己填。
     */
    private String makeWordCard(String word) {
        Textbook.Word w = findWord(word);
        if (w == null) return "{\"error\":\"not in unit\"}";
        covered.add(w.w.toLowerCase());
        return "{\"type\":\"word\",\"w\":\"" + esc(w.w)
                + "\",\"zh\":\"" + esc(w.zh) + "\",\"image\":\"auto\","
                + "\"_remaining\":" + remainingJson() + "}";
    }

    /** 还没教过的词，喂回给模型，避免它漏 */
    private String remainingJson() {
        JSONArray arr = new JSONArray();
        for (Textbook.Word w : unit.words) {
            if (!covered.contains(w.w.toLowerCase())) arr.put(w.w);
        }
        try {
            return arr.toString();
        } catch (Exception e) {
            return "[]";
        }
    }

    /** 生成一个跟读句 */
    private final java.util.Map<String, String> sentenceCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    private String makeSentence(String word, String pattern) {
        Textbook.Word w = findWord(word);
        if (w == null) return "{\"error\":\"not in unit\"}";
        String ck = w.w.toLowerCase() + "|" + pattern;
        String hit = sentenceCache.get(ck);
        if (hit != null) return hit;
        try {
            String p = pattern.isEmpty() ? "" : "句式要求：" + pattern + "。";
            JSONObject r = Api.chatJson("你是小学英语老师。只输出 JSON。",
                    "用单词 \"" + w.w + "\"（" + w.zh + "）造一个适合小学生的英文句子。" + p
                            + "只输出：{\"en\":\"4-8 词的句子\",\"zh\":\"中文\"}", 0.5, 800);
            JSONObject t = new JSONObject();
            t.put("type", "target");
            t.put("text", r.optString("en", ""));
            t.put("zh", r.optString("zh", ""));
            String out = t.toString();
            sentenceCache.put(ck, out);
            return out;
        } catch (Exception e) {
            String[] pair = Lesson.sentenceAndZh(w.w, w.zh);
            return "{\"type\":\"target\",\"text\":\"" + esc(pair[0])
                    + "\",\"zh\":\"" + esc(pair[1]) + "\"}";
        }
    }

    /** 出一道选择题 */
    private String makeQuiz(String word) {
        Textbook.Word w = findWord(word);
        if (w == null) return "{\"error\":\"not in unit\"}";
        String core = coreMeaning(w.zh);
        try {
            JSONObject r = Api.chatJson("你是小学英语老师。只输出 JSON。",
                    "围绕单词 \"" + w.w + "\"（意思是：" + core + "）出一道适合小学生的选择题。"
                            + "只能考这个最常用的意思，绝对不要考其他生僻释义。"
                            + "题目用中文问、选项用英文单词（正确答案必须包含单词 \"" + w.w + "\"）；"
                            + "或者题目用英文单词、选项用中文释义（正确答案必须包含\"" + core + "\"）。"
                            + "只输出：{\"q\":\"题目\",\"options\":[{\"text\":\"A\",\"correct\":true},"
                            + "{\"text\":\"B\",\"correct\":false}]}", 0.6, 900);
            JSONObject c = new JSONObject();
            c.put("type", "choice");
            c.put("q", LessonView.questionText(r));
            // 选项统一成 {text, correct}，模型有时给字符串数组或换字段名
            JSONArray raw = r.optJSONArray("options");
            JSONArray norm = new JSONArray();
            boolean anyCorrect = false;
            for (int i = 0; raw != null && i < raw.length(); i++) {
                Object o = raw.opt(i);
                JSONObject item = new JSONObject();
                if (o instanceof JSONObject) {
                    JSONObject jo = (JSONObject) o;
                    item.put("text", LessonView.optionText(jo));
                    boolean ok = jo.optBoolean("correct", false);
                    if (ok) anyCorrect = true;
                    item.put("correct", ok);
                } else {
                    item.put("text", String.valueOf(o));
                    item.put("correct", false);
                }
                norm.put(item);
            }
            // 校验：正确答案必须存在，且要么是单词本身、要么含核心释义
            boolean answerOk = false;
            for (int i = 0; i < norm.length(); i++) {
                JSONObject o = norm.optJSONObject(i);
                if (o == null || !o.optBoolean("correct", false)) continue;
                String txt = o.optString("text", "").toLowerCase();
                if (txt.contains(w.w.toLowerCase()) || txt.contains(core.toLowerCase())) {
                    answerOk = true;
                }
            }
            if (!answerOk) {
                // 模型出的题连答案都不在选项里，直接用模板，别糊弄孩子
                Dbg.log("LESSON", "小测不合格（答案不在选项），改用模板：" + w.w);
                return templateQuiz(w, core);
            }
            c.put("options", norm);
            return c.toString();
        } catch (Exception e) {
            return "{\"error\":\"" + e.getMessage() + "\"}";
        }
    }

    /** 释义取最常用的那一段（分号前的） */
    static String coreMeaning(String zh) {
        if (zh == null) return "";
        String s = zh.replace("；", ";").split(";")[0].trim();
        int comma = s.indexOf("，");
        if (comma > 0) s = s.substring(0, comma).trim();
        return s;
    }

    /** 可靠的选择题模板：正确答案一定在里面 */
    private String templateQuiz(Textbook.Word w, String core) {
        try {
            JSONArray opts = new JSONArray();
            opts.put(new JSONObject().put("text", w.w).put("correct", true));
            int added = 0;
            for (Textbook.Word other : unit.words) {
                if (added >= 2) break;
                if (other.w.equalsIgnoreCase(w.w)) continue;
                opts.put(new JSONObject().put("text", other.w).put("correct", false));
                added++;
            }
            while (added < 2) {
                opts.put(new JSONObject().put("text", added == 0 ? "book" : "desk")
                        .put("correct", false));
                added++;
            }
            JSONObject c = new JSONObject();
            c.put("type", "choice");
            c.put("q", "「" + core + "」的英文是？");
            c.put("options", opts);
            return c.toString();
        } catch (Exception e) {
            return "{\"error\":\"quiz failed\"}";
        }
    }

    /** 生成阅读短文 */
    private String makeReading(int wordsCount) throws Exception {
            StringBuilder wl = new StringBuilder();
            for (Textbook.Word w : unit.words) {
                if (wl.length() > 0) wl.append(", ");
                wl.append(w.w);
            }
            JSONObject r = Api.chatJson("你是小学英语老师。只输出 JSON。",
                    "用这些词写一篇 " + wordsCount + " 词左右的英文短文，难度适合该年级：" + wl
                            + "。再出 3 道理解题。只输出：{\"title\":\"\",\"text\":\"\","
                            + "\"imagePrompt\":\"一句英文配图描述\","
                            + "\"newWords\":[{\"w\":\"\",\"zh\":\"\"}],"
                            + "\"questions\":[{\"q\":\"\",\"options\":[\"A\",\"B\",\"C\"],\"answer\":\"A\"}]}",
                    0.7, 4000);
            reading = r;
            JSONObject step = new JSONObject();
            step.put("phase", "read");
            step.put("say", "Let's read a story.");
            JSONArray show = new JSONArray();
            show.put(new JSONObject().put("type", "article"));
            step.put("show", show);
            step.put("wait", "tap");
            steps.add(step);
            return "{\"ok\":true,\"title\":\"" + r.optString("title", "") + "\"}";
    }

    /**
     * 直接生成一步「学新词」：词卡 + 跟读句，wait=speak。
     * 让模型走这个而不是自己拼 show —— 它拼不出工具返回的对象引用。
     */
    private String addWordStep(String word, String sentence) throws Exception {
        Textbook.Word w = findWord(word);
        if (w == null) return "{\"error\":\"not in unit\"," + "\"remaining\":" + remainingJson() + "}";

        JSONObject card = new JSONObject(makeWordCard(word));
        covered.add(w.w.toLowerCase());

        JSONObject target;
        if (sentence != null && !sentence.trim().isEmpty()) {
            JSONObject t = new JSONObject();
            t.put("type", "target");
            t.put("text", sentence.trim());
            t.put("zh", "");
            target = t;
        } else {
            target = new JSONObject(makeSentence(word, ""));
        }

        JSONArray show = new JSONArray();
        show.put(card);
        show.put(target);

        JSONObject step = new JSONObject();
        step.put("phase", "teach");
        step.put("say", target.optString("text", w.w));
        step.put("show", show);
        step.put("wait", "speak");
        steps.add(step);
        log("添加「" + w.w + "」：" + target.optString("text", ""));
        return "{\"ok\":true,\"index\":" + steps.size()
                + ",\"step\":\"teach\",\"remaining\":" + remainingJson() + "}";
    }

    /** 直接生成一步小测 */
    private String addQuizStep(String word) throws Exception {
        Textbook.Word w = findWord(word);
        if (w == null) return "{\"error\":\"not in unit\"}";
        JSONObject quiz = new JSONObject(makeQuiz(word));
        JSONArray show = new JSONArray();
        show.put(quiz);
        JSONObject step = new JSONObject();
        step.put("phase", "quiz");
        step.put("say", "Which one is it?");
        step.put("show", show);
        step.put("wait", "answer");
        steps.add(step);
        log("添加小测「" + w.w + "」");
        return "{\"ok\":true,\"index\":" + steps.size() + ",\"remaining\":" + remainingJson() + "}";
    }

    /** 追加一步 */
    private String addStep(JSONObject args) throws Exception {
        String phase = args.optString("phase", "teach");
        if (!phase.matches("warmup|teach|quiz|speak|read|summary")) phase = "teach";
        JSONArray show = args.optJSONArray("show");
        if (show == null || show.length() == 0) return "{\"error\":\"show 不能为空\"}";

        // 先过滤掉不认识的块——否则会渲染成一片空白
        JSONArray clean = new JSONArray();
        StringBuilder dropped = new StringBuilder();
        boolean hasTarget = false, hasChoice = false;
        for (int i = 0; i < show.length(); i++) {
            JSONObject b = show.optJSONObject(i);
            if (b == null) {
                Object raw = show.opt(i);
                if (raw instanceof String) {
                    try {
                        b = new JSONObject(((String) raw).trim());
                    } catch (Exception ignored) {
                        b = null;
                    }
                }
            }
            if (b == null) continue;
            String t = b.optString("type", "");
            if ("emoji".equals(t)) {          // 模型爱用 emoji 块，转成大字文本
                JSONObject tx = new JSONObject();
                tx.put("type", "text");
                tx.put("text", b.optString("emoji", b.optString("text", "")));
                clean.put(tx);
                continue;
            }
            if (!t.matches("title|text|word|sentence|choice|target|article|progress|fill|audio|image")) {
                if (dropped.length() > 0) dropped.append(",");
                dropped.append(t.isEmpty() ? "(无type)" : t);
                continue;
            }
            clean.put(b);
        }
        if (clean.length() == 0) {
            return "{\"error\":\"这一屏没有可用内容块（收到：" + dropped
                    + "）。show 里只能放 word/target/choice/title/text/sentence/article\"}";
        }
        // speak 步却只有 text 块：转成 target，否则孩子没有跟读按钮
        if ("speak".equals(phase) && !hasTarget) {
            for (int i = 0; i < clean.length(); i++) {
                JSONObject b = clean.optJSONObject(i);
                if (b != null && "text".equals(b.optString("type"))) {
                    String t = b.optString("text", "").trim();
                    if (t.length() > 3) {
                        b.put("type", "target");
                        hasTarget = true;
                        break;
                    }
                }
            }
        }
        show = clean;

        String wait = args.optString("wait", "");
        if (!wait.matches("tap|answer|speak|none")) {
            wait = hasTarget ? "speak" : (hasChoice ? "answer" : "tap");
        }
        // 兜底：wait 说的和这一屏的内容对不上，就按内容纠正
        if ("answer".equals(wait) && !hasChoice) wait = hasTarget ? "speak" : "tap";
        if ("speak".equals(wait) && !hasTarget) wait = hasChoice ? "answer" : "tap";

        // 一屏只放一个重点：模型常一步塞 6 张词卡，这里自动拆开
        int words = 0, choices = 0;
        for (int i = 0; i < show.length(); i++) {
            JSONObject b = show.optJSONObject(i);
            if (b == null) continue;
            String t = b.optString("type", "");
            if ("word".equals(t)) words++;
            if ("choice".equals(t)) choices++;
        }

        String say = args.optString("say", "");
        if (words > 1 || choices > 1) {
            int added = 0;
            for (int i = 0; i < show.length(); i++) {
                JSONObject b = show.optJSONObject(i);
                if (b == null) continue;
                String t = b.optString("type", "");
                if (("word".equals(t) || "choice".equals(t))) {
                    JSONArray one = new JSONArray();
                    one.put(b);
                    // 词卡后面跟一个跟读句，形成一小段
                    if ("word".equals(t)) {
                        String w = b.optString("w", "");
                        for (int k = 0; k < show.length(); k++) {
                            JSONObject nb = show.optJSONObject(k);
                            if (nb == null) continue;
                            if ("target".equals(nb.optString("type"))) {
                                one.put(nb);
                                break;
                            }
                        }
                    }
                    String w2 = "choice".equals(t) ? "answer" : "speak";
                    steps.add(new JSONObject()
                            .put("phase", "choice".equals(t) ? "quiz" : "teach")
                            .put("say", added == 0 ? say : "")
                            .put("show", one)
                            .put("wait", w2));
                    added++;
                }
            }
            return "{\"ok\":true,\"split\":" + added
                    + ",\"remaining\":" + remainingJson() + "}";
        }

        JSONObject step = new JSONObject();
        step.put("phase", phase);
        step.put("say", say);
        step.put("show", show);
        step.put("wait", wait);
        steps.add(step);
        return "{\"ok\":true,\"index\":" + steps.size()
                + ",\"remaining\":" + remainingJson() + "}";
    }

    // ------------------------------------------------------------ 提示词

    private String systemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一位经验丰富的小学英语老师，正在排一堂课。\n\n");
        sb.append("每个工具调用就是一整屏，调用一次屏幕上就出现完整的一屏：\n");
        sb.append("- add_word_screen：教一个单词（词卡 + 跟读句 + 配图），最常用\n");
        sb.append("- add_text_screen：纯文字屏，开场 / 讲解 / 总结用它\n");
        sb.append("- add_choice_screen：选择题屏\n");
        sb.append("- add_fill_screen：填空题屏\n");
        sb.append("- add_reading_screen：阅读屏（短文 + 生词 + 理解题）\n");
        sb.append("- list_words：先看看这单元有哪些词\n");
        sb.append("- finish_lesson：排完了\n\n");
        sb.append("重要：一屏只放一个重点。想教两个词，就调用两次 add_word_screen。\n");
        sb.append("不要试图把多个内容塞进一次调用，也不要担心顺序——每次调用自成一体。\n\n");
        sb.append("怎么排课：\n");
        sb.append("1. 先 list_words。\n");
        sb.append("2. 判断课型：\n");
        sb.append("   - 词汇课（具体名词）：一个一个 add_word_screen，节奏快\n");
        sb.append("   - 对话/功能课：句子要生活化，可以少讲词、多用 add_text_screen 给情境\n");
        sb.append("   - 概念/形容词课（hard/soft/颜色）：句子写成 It is hard. / The ice is cold.，不要 This is my hard.\n");
        sb.append("3. 每个生词都要有 add_word_screen。工具返回里的 remaining 是还没教的词，\n");
        sb.append("   不为空就继续。\n");
        sb.append("4. 8-16 屏，中间穿插 add_choice_screen 或 add_fill_screen 做检查。\n");
        sb.append("5. 跟读句必须是完整句子（4-8 词），并且真的用上那个单词。\n");
        sb.append("6. 开头 add_text_screen(warmup) 打招呼，结尾 add_text_screen(summary) 回顾鼓励。\n");
        sb.append("7. 排完调 finish_lesson。\n");
        sb.append("8. 内容（句子、选项、释义）都由你自己写好，工具负责生成配图和音频。\n");
        return sb.toString();
    }

    private String taskPrompt() {
        StringBuilder wl = new StringBuilder();
        for (Textbook.Word w : unit.words) {
            if (wl.length() > 0) wl.append(", ");
            wl.append(w.w).append("(").append(w.zh).append(")");
        }
        return "教材：" + book.publisher + " " + book.label + "\n"
                + "单元：Unit " + unit.no + " " + unit.title + "\n"
                + "本单元共 " + unit.words.size() + " 个生词：" + wl + "\n\n"
                + "请为这堂课做教学设计，用工具一步步编排。现在开始。";
    }

    // ------------------------------------------------------------ 辅助

    /**
     * 清洗工具调用：模型偶尔给出不合法的 arguments（截断、多余引号），
     * 原样塞回 messages 会被服务商拒绝
     * （<400> function.arguments must be in JSON format），
     * 所以统一校验一遍，坏的换成 {}。
     */
    static JSONArray cleanCalls(JSONArray calls) {
        JSONArray out = new JSONArray();
        if (calls == null) return out;
        for (int i = 0; i < calls.length(); i++) {
            JSONObject c = calls.optJSONObject(i);
            if (c == null) continue;
            JSONObject fn = c.optJSONObject("function");
            String args = fn == null ? "{}" : fn.optString("arguments", "{}");
            if (args.trim().isEmpty()) args = "{}";
            try {
                new JSONObject(args);
            } catch (Exception e) {
                args = "{}";
            }
            try {
                JSONObject nf = new JSONObject();
                nf.put("name", fn == null ? "" : fn.optString("name", ""));
                nf.put("arguments", args);
                JSONObject nc = new JSONObject();
                nc.put("id", c.optString("id", "call_" + i));
                nc.put("type", "function");
                nc.put("function", nf);
                out.put(nc);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", " ").replace("\r", " ");
    }

    /** 把一次工具调用描述成一行人话 */
    static String describeCall(String name, JSONObject a) {
        switch (name) {
            case "list_words":   return "读取本单元词表";
            case "make_word_card":return "生成词卡「" + a.optString("word", "") + "」";
            case "make_sentence": return "造句「" + a.optString("word", "") + "」"
                    + (a.optString("pattern", "").isEmpty() ? "" : " · " + a.optString("pattern"));
            case "make_quiz":     return "出题「" + a.optString("word", "") + "」";
            case "make_reading":  return "生成阅读短文（" + a.optInt("words_count", 120) + " 词）";
            case "add_word_step": return "教「" + a.optString("word", "") + "」";
            case "add_quiz_step": return "小测「" + a.optString("word", "") + "」";
            case "add_step":      return "添加步骤 · " + phaseName(a.optString("phase", ""));
            case "finish_lesson": return "收尾";
            default:              return name;
        }
    }

    static String phaseName(String p) {
        switch (p) {
            case "warmup":  return "开场";
            case "teach":   return "学新词";
            case "quiz":    return "小测";
            case "speak":   return "跟读";
            case "read":    return "阅读";
            case "summary": return "总结";
            default:        return p;
        }
    }

    private Textbook.Word findWord(String w) {
        if (w == null) return null;
        for (Textbook.Word x : unit.words) {
            if (x.w.equalsIgnoreCase(w.trim())) return x;
        }
        // 允许模糊：包含即可
        for (Textbook.Word x : unit.words) {
            if (x.w.toLowerCase().contains(w.trim().toLowerCase())) return x;
        }
        return null;
    }

    private boolean coveredAll() {
        for (Textbook.Word w : unit.words) {
            if (!covered.contains(w.w.toLowerCase())) return false;
        }
        return true;
    }

    private String missingWords() {
        StringBuilder sb = new StringBuilder();
        for (Textbook.Word w : unit.words) {
            if (covered.contains(w.w.toLowerCase())) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(w.w);
        }
        return sb.toString();
    }

    private String defaultGoal() {
        return "认读本单元 " + unit.words.size() + " 个单词";
    }

    // ------------------------------------------------------------ 工具 schema

    private JSONArray toolSchema() throws Exception {
        JSONArray tools = new JSONArray();
        tools.put(fn("list_words", "查看本单元全部生词和中文释义", new JSONObject()));

        JSONObject tw = new JSONObject();
        tw.put("w", str("单词，必须来自本单元"));
        tw.put("zh", str("中文释义，不填会自动查词表"));
        tw.put("emoji", str("一个代表这个词的表情，如 ⭐"));
        tw.put("sentence", str("可选：跟读句（4-8 词，要用上这个词）。不填工具会自己生成"));
        tw.put("sentence_zh", str("可选：跟读句的中文"));
        tools.put(fn("add_word_screen",
                "【一屏】教一个单词：词卡 + 跟读句 + 配图，调用一次就生成完整一屏",
                required(tw, "w")));

        JSONObject tt = new JSONObject();
        tt.put("phase", enumStr("warmup 开场 / summary 总结 / teach 讲解",
                "warmup", "summary", "teach"));
        tt.put("title", str("大字标题"));
        tt.put("text", str("说明文字"));
        tt.put("emoji", str("一个大表情"));
        tt.put("say", str("这一屏念的英文"));
        tools.put(fn("add_text_screen", "【一屏】纯文字屏：开场白、讲解、总结",
                required(tt, "phase")));

        JSONObject tc = new JSONObject();
        tc.put("q", str("题干"));
        tc.put("options", new JSONObject().put("type", "string")
                .put("description", "选项，用竖线分隔，例如 \"star|sun|moon\""));
        tc.put("answer", str("正确选项的文本，必须和某个选项一字不差"));
        tc.put("say", str("可选，这一屏念的英文"));
        tools.put(fn("add_choice_screen", "【一屏】选择题屏", required(tc, "q", "options", "answer")));

        JSONObject tf = new JSONObject();
        tf.put("q", str("填空题干，用 ___ 表示空格"));
        tf.put("answer", str("正确答案"));
        tools.put(fn("add_fill_screen", "【一屏】填空题屏", required(tf, "q", "answer")));

        JSONObject tr = new JSONObject();
        tr.put("title", str("短文标题"));
        tr.put("text", str("英文短文，100-140 词，用上本单元生词"));
        tr.put("image_prompt", str("一句英文配图描述"));
        JSONObject nw = new JSONObject();
        nw.put("type", "array");
        nw.put("description", "生词表 [{w,zh}]");
        nw.put("items", new JSONObject().put("type", "object"));
        tr.put("new_words", nw);
        JSONObject qs = new JSONObject();
        qs.put("type", "array");
        qs.put("description", "理解题 [{q,options,answer}]");
        qs.put("items", new JSONObject().put("type", "object"));
        tr.put("questions", qs);
        tools.put(fn("add_reading_screen", "【一屏】阅读屏：短文 + 生词 + 理解题",
                required(tr, "title", "text")));

        tools.put(fn("finish_lesson", "编排完成", required(
                new JSONObject().put("goal", str("一句话说明这堂课的目标")), "goal")));
        return tools;
    }

    private JSONObject str(String desc) throws Exception {
        return new JSONObject().put("type", "string").put("description", desc);
    }

    private JSONObject enumStr(String desc, String... values) throws Exception {
        JSONArray arr = new JSONArray();
        for (String v : values) arr.put(v);
        return new JSONObject().put("type", "string").put("description", desc).put("enum", arr);
    }

    private JSONObject required(JSONObject props, String... keys) throws Exception {
        return parametric(props, new JSONObject(), keys);
    }

    private JSONObject parametric(JSONObject props, JSONObject more, String... keys) throws Exception {
        JSONObject p = new JSONObject();
        p.put("type", "object");
        JSONObject all = new JSONObject();
        java.util.Iterator<String> it = props.keys();
        while (it.hasNext()) {
            String k = it.next();
            all.put(k, props.opt(k));
        }
        java.util.Iterator<String> it2 = more.keys();
        while (it2.hasNext()) {
            String k = it2.next();
            all.put(k, more.opt(k));
        }
        p.put("properties", all);
        JSONArray req = new JSONArray();
        for (String k : keys) req.put(k);
        if (req.length() > 0) p.put("required", req);
        return p;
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
        props.put(key, new JSONObject().put("type", "string").put("description", desc));
        return props;
    }

    private JSONObject params2(String k1, String d1, String k2, String d2) throws Exception {
        JSONObject props = new JSONObject();
        props.put(k1, new JSONObject().put("type", "string").put("description", d1));
        props.put(k2, new JSONObject().put("type", "string").put("description", d2));
        return props;
    }
}
