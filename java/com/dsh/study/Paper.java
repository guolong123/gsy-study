package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 单元测验试卷：听力 + 笔试 + 阅读。
 * 结构固定，模型只负责填内容，渲染和判分都在客户端。
 */
public class Paper {

    static final String SPEC =
            "输出 JSON 试卷：{\"title\":\"卷名\",\"sections\":[{\"name\":\"听力部分\",\"parts\":["
            + "{\"name\":\"一、听单词，选出你听到的词\",\"kind\":\"listen_word\",\"items\":["
            + "{\"audio\":\"cap\",\"q\":\"选出你听到的词\",\"options\":[\"cap\",\"cup\"],\"answer\":0,\"score\":2}]}]}]}\n"
            + "要求：\n"
            + "1. 三部分：听力 40 分、笔试 40 分、阅读 20 分，总分 100。\n"
            + "2. 听力分三个 part（由易到难）：\n"
            + "   - kind=listen_word：听单词选词，5 题，每题 2 分\n"
            + "   - kind=listen_sentence：听句子选答案，3 题，每题 4 分\n"
            + "   - kind=listen_passage：听短文选答案，需要 passage 字段（30-50 词），2 题，每题 6 分\n"
            + "3. 笔试分两个 part：\n"
            + "   - kind=fill：根据中文或图片填英文单词，4 题，每题 5 分\n"
            + "   - kind=choose：选择填空，4 题，每题 5 分\n"
            + "4. 阅读一个 part：kind=reading，passage 50-80 词，4 题，每题 5 分。\n"
            + "5. 每题都要有 q（题干）、options（选择题才有）、answer（选择题是正确选项下标，"
            + "填空题是正确单词）、score。\n"
            + "6. 听力题的 audio 是要朗读的英文（单词或句子或短文）。\n"
            + "7. 全部围绕本单元生词和句型，难度适合该年级。";

    // ------------------------------------------------------------ 缓存

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "papers");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File file(Context c, String slug, String scope) {
        String key = slug + "-" + scope.replaceAll("[^a-zA-Z0-9]", "_");
        return new File(dir(c), key + "-v1.json");
    }

    public static JSONObject load(Context c, String slug, String scope) {
        try {
            File f = file(c, slug, scope);
            if (!f.exists()) return null;
            JSONObject o = new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            return o.optJSONArray("sections") == null ? null : o;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------ 生成

    /** scope 可以是 "u3"（单元）或 "u1-u3"（多单元复习） */
    public static JSONObject ensure(Context c, Textbook.Book book, List<Textbook.Unit> units,
                                    String scope) throws Exception {
        return ensure(c, book, units, scope, null, null);
    }

    public static JSONObject ensure(Context c, Textbook.Book book, List<Textbook.Unit> units,
                                    String scope, PaperAgent.Progress cb, String runId)
            throws Exception {
        JSONObject cached = load(c, book.slug, scope);
        if (cached != null) return cached;

        // 优先让 Agent 用工具组卷
        try {
            PaperAgent agent = new PaperAgent(c, book, units, scope);
            agent.setRunId(runId);
            JSONObject byAgent = agent.run(cb);
            if (byAgent.optJSONArray("sections") != null
                    && byAgent.optJSONArray("sections").length() > 0
                    && itemCount(byAgent) >= 5) {
                save(c, book, scope, byAgent);
                return byAgent;
            }
            Dbg.log("PAPER", "Agent 出的题太少，改用一次性生成");
        } catch (Exception e) {
            Dbg.log("PAPER", "Agent 失败，改用一次性生成：" + e.getMessage());
        }

        return generateOnce(c, book, units, scope);
    }

    static void save(Context c, Textbook.Book book, String scope, JSONObject paper) throws Exception {
        java.io.FileOutputStream fos = new java.io.FileOutputStream(file(c, book.slug, scope));
        fos.write(paper.toString().getBytes("UTF-8"));
        fos.flush();
        fos.close();
    }

    /** 兜底：一次让模型吐出整份卷子 */
    private static JSONObject generateOnce(Context c, Textbook.Book book,
                                           List<Textbook.Unit> units, String scope)
            throws Exception {

        StringBuilder words = new StringBuilder();
        StringBuilder titles = new StringBuilder();
        for (Textbook.Unit u : units) {
            if (titles.length() > 0) titles.append("、");
            titles.append(u.title.isEmpty() ? ("Unit " + u.no) : u.title);
            for (Textbook.Word w : u.words) {
                if (words.length() > 0) words.append(", ");
                words.append(w.w);
                if (!w.zh.isEmpty()) words.append("(").append(w.zh).append(")");
            }
        }

        String sys = "你是小学英语命题老师，出一份单元测验卷。只输出 JSON。";
        String user = "教材：" + book.publisher + " " + book.label + "\n"
                + "范围：" + titles + "\n"
                + "涉及生词：" + words + "\n\n" + SPEC;

        JSONObject res = Api.chatJson(sys, user, 0.6, 12000);
        if (res.optJSONArray("sections") == null || res.optJSONArray("sections").length() == 0) {
            throw new Exception("试卷为空");
        }

        save(c, book, scope, res);
        return res;
    }

    // ------------------------------------------------------------ 判分

    public static class Result {
        public int total, got;
        public List<String> wrong = new ArrayList<>();
    }

    /**
     * 判分。answers 是 "sec:part:idx" -> 用户答案（选择题是选项下标，填空是文本）
     */
    public static Result grade(JSONObject paper, JSONObject answers) {
        Result r = new Result();
        try {
            JSONArray secs = paper.optJSONArray("sections");
            for (int s = 0; secs != null && s < secs.length(); s++) {
                JSONObject sec = secs.optJSONObject(s);
                if (sec == null) continue;
                JSONArray parts = sec.optJSONArray("parts");
                for (int p = 0; parts != null && p < parts.length(); p++) {
                    JSONObject part = parts.optJSONObject(p);
                    if (part == null) continue;
                    JSONArray items = part.optJSONArray("items");
                    for (int i = 0; items != null && i < items.length(); i++) {
                        JSONObject it = items.optJSONObject(i);
                        if (it == null) continue;
                        int score = it.optInt("score", 2);
                        r.total += score;
                        String key = s + ":" + p + ":" + i;
                        String ans = answers.optString(key, "");
                        if (ans.isEmpty()) continue;
                        boolean ok;
                        if (it.has("options")) {
                            ok = ans.equals(String.valueOf(it.optInt("answer", -1)));
                        } else {
                            String correct = it.optString("answer", "").trim().toLowerCase();
                            ok = correct.equals(ans.trim().toLowerCase());
                        }
                        if (ok) r.got += score;
                        else r.wrong.add(part.optString("name") + " 第 " + (i + 1) + " 题");
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return r;
    }

    /** 试卷总题数 */
    public static int itemCount(JSONObject paper) {
        int n = 0;
        try {
            JSONArray secs = paper.optJSONArray("sections");
            for (int s = 0; secs != null && s < secs.length(); s++) {
                JSONArray parts = secs.optJSONObject(s).optJSONArray("parts");
                for (int p = 0; parts != null && p < parts.length(); p++) {
                    JSONArray items = parts.optJSONObject(p).optJSONArray("items");
                    if (items != null) n += items.length();
                }
            }
        } catch (Exception ignored) {
        }
        return n;
    }
}
