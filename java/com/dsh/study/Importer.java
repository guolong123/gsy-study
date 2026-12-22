package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 拍照识词：把课本页面交给模型识别成「单元 + 单词」，再合并成一本教材。
 */
public class Importer {

    public static final int MAX_PAGES = 10;

    static final String PROMPT =
            "这是一页中国小学/初中英语课本的照片（单词表、词汇表或单元页）。\n"
            + "请识别出单元信息，以及课本要求掌握的英文单词/短语。\n"
            + "要求：\n"
            + "1. 只提取真正要学的词条（通常每条右边或下边带中文释义）；"
            + "忽略 key question、unit objectives、目标描述、活动指令、例句、音标、页码；\n"
            + "2. 有 Unit 3 / Module 2 Unit 1 这类编号时，no 填页面上的 Unit 数字，title 填单元标题原文；\n"
            + "3. 没有单元编号时 no 填 0，title 留空；\n"
            + "4. 每个词给 2-8 个汉字的中文释义；课本上有释义就用课本的；\n"
            + "5. 如果整页没有词条（例如是课文页），返回 {\"units\":[]}；\n"
            + "6. 只输出 JSON：{\"units\":[{\"no\":1,\"title\":\"Greetings\","
            + "\"words\":[{\"w\":\"morning\",\"zh\":\"早晨\"}]}]}";

    /** 识别一张图（JPEG 字节） */
    public static JSONObject recognize(Context c, byte[] jpeg) throws Exception {
        return Api.visionJson(jpeg, PROMPT);
    }

    /**
     * 把一页的识别结果并入累计结果。
     * 归并规则：先按单元号，再按标题，都没有就进「未分类」。
     */
    public static void merge(List<Textbook.Unit> acc, JSONObject page) {
        JSONArray units = page.optJSONArray("units");
        if (units == null) return;
        for (int i = 0; i < units.length(); i++) {
            JSONObject uo = units.optJSONObject(i);
            if (uo == null) continue;
            int no = uo.optInt("no", 0);
            String title = uo.optString("title", "").trim();
            if (isGenericTitle(title)) title = "";
            Textbook.Unit target = find(acc, no, title);

            JSONArray ws = uo.optJSONArray("words");
            if (ws == null) continue;
            for (int k = 0; k < ws.length(); k++) {
                JSONObject wo = ws.optJSONObject(k);
                if (wo == null) continue;
                String w = wo.optString("w", "").trim();
                if (w.isEmpty()) continue;
                boolean dup = false;
                for (Textbook.Word x : target.words) {
                    if (x.w.equalsIgnoreCase(w)) {
                        dup = true;
                        break;
                    }
                }
                if (dup) continue;
                Textbook.Word word = new Textbook.Word();
                word.w = w;
                word.zh = wo.optString("zh", "").trim();
                target.words.add(word);
            }
        }
    }

    /** 「Unit 1」「Module 2 Unit 1」「第一单元」这类只是编号，不算真标题 */
    public static boolean isGenericTitle(String t) {
        if (t == null) return true;
        String s = t.trim().toLowerCase();
        if (s.isEmpty()) return true;
        if (s.matches("^(unit|module)\\s*\\d*$")) return true;
        if (s.matches("^(unit|module)\\s*\\d+[\\s·\\-—:]*$")) return true;
        if (s.matches("^第?[一二三四五六七八九十\\d]+(单元|课)$")) return true;
        return false;
    }

    private static Textbook.Unit find(List<Textbook.Unit> acc, int no, String title) {
        for (Textbook.Unit u : acc) {
            if (no > 0 && u.no == no) {
                if (!title.isEmpty() && u.title.isEmpty()) u.title = title;
                return u;
            }
            if (no == 0 && !title.isEmpty() && title.equalsIgnoreCase(u.title)) return u;
            // 没有编号也没有标题 → 全部并进同一个「未分类」篮子，后面再按词数切分
            if (no == 0 && title.isEmpty() && u.no == 0 && u.title.isEmpty()) return u;
        }
        Textbook.Unit u = new Textbook.Unit();
        u.no = no > 0 ? no : nextUno(acc);
        u.title = title;
        acc.add(u);
        return u;
    }

    private static int nextUno(List<Textbook.Unit> acc) {
        int max = 0;
        for (Textbook.Unit u : acc) max = Math.max(max, u.no);
        return max + 1;
    }

    /** 累计结果 → 一册教材 JSON */
    public static JSONObject toBookJson(String title, String label, String publisher,
                                        List<Textbook.Unit> units) {
        try {
            JSONObject o = new JSONObject();
            o.put("bookId", "import-" + System.currentTimeMillis());
            o.put("title", title);
            o.put("label", label);
            o.put("publisher", publisher);
            JSONArray arr = new JSONArray();
            List<Textbook.Unit> sorted = new ArrayList<>(units);
            java.util.Collections.sort(sorted, new java.util.Comparator<Textbook.Unit>() {
                @Override
                public int compare(Textbook.Unit a, Textbook.Unit b) {
                    return Integer.compare(a.no, b.no);
                }
            });
            for (Textbook.Unit u : sorted) {
                if (u.words.isEmpty()) continue;
                JSONObject uo = new JSONObject();
                uo.put("no", u.no);
                uo.put("title", u.title);
                JSONArray ws = new JSONArray();
                for (Textbook.Word w : u.words) {
                    ws.put(new JSONObject().put("w", w.w).put("zh", w.zh));
                }
                uo.put("words", ws);
                arr.put(uo);
            }
            o.put("units", arr);
            return o;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** 每单元默认最多几个词 */
    public static final int DEFAULT_MAX_WORDS = 12;

    /**
     * 按「每单元不超过 maxWords」重新切分单元。
     * 保留原来的单元名；一个单元被切开时，标题加「（1/2）」后缀，编号重排。
     */
    public static List<Textbook.Unit> split(List<Textbook.Unit> in, int maxWords) {
        List<Textbook.Unit> out = new ArrayList<>();
        if (maxWords < 3) maxWords = 3;
        for (Textbook.Unit u : in) {
            if (u.words.isEmpty()) continue;
            int n = u.words.size();
            if (n <= maxWords) {
                out.add(copy(u, u.title, u.words));
                continue;
            }
            int parts = (n + maxWords - 1) / maxWords;
            int per = (n + parts - 1) / parts;
            for (int i = 0; i < parts; i++) {
                int from = i * per;
                int to = Math.min((i + 1) * per, n);
                if (from >= to) break;
                String title = u.title;
                if (!title.isEmpty() && parts > 1) title = title + "（" + (i + 1) + "/" + parts + "）";
                out.add(copy(u, title, new ArrayList<>(u.words.subList(from, to))));
            }
        }
        // 重排版号；没标题的补上 Unit N
        for (int i = 0; i < out.size(); i++) {
            out.get(i).no = i + 1;
            if (out.get(i).title.isEmpty()) out.get(i).title = "Unit " + (i + 1);
        }
        return out;
    }

    private static Textbook.Unit copy(Textbook.Unit src, String title, List<Textbook.Word> words) {
        Textbook.Unit u = new Textbook.Unit();
        u.no = src.no;
        u.title = title;
        u.words = words;
        return u;
    }

    /** 把一个单元从中间拆成两个（校对页手动用） */
    public static void splitHalf(List<Textbook.Unit> list, Textbook.Unit u) {
        int idx = list.indexOf(u);
        if (idx < 0 || u.words.size() < 2) return;
        int mid = u.words.size() / 2;
        Textbook.Unit second = new Textbook.Unit();
        second.title = u.title.isEmpty() ? "" : u.title + "（2/2）";
        second.words = new ArrayList<>(u.words.subList(mid, u.words.size()));
        if (!u.title.isEmpty()) u.title = u.title + "（1/2）";
        u.words = new ArrayList<>(u.words.subList(0, mid));
        list.add(idx + 1, second);
        for (int i = 0; i < list.size(); i++) {
            list.get(i).no = i + 1;
            if (list.get(i).title.isEmpty()) list.get(i).title = "Unit " + (i + 1);
        }
    }

    /**
     * 让模型来拆分单元：把识别出的全部单词交给它，按语义/主题分组，每单元不超过 maxWords。
     * 拿不到合法结果时退回本地规则切分。
     */
    public static List<Textbook.Unit> planWithModel(List<Textbook.Unit> merged, int maxWords) {
        List<Textbook.Unit> fallback = split(merged, maxWords);
        ensureTitles(fallback);
        try {
            // 词表 + 释义索引
            List<Textbook.Word> all = new ArrayList<>();
            java.util.Map<String, String> zhOf = new java.util.HashMap<>();
            for (Textbook.Unit u : merged) {
                for (Textbook.Word w : u.words) {
                    String key = w.w.toLowerCase();
                    if (zhOf.containsKey(key)) continue;
                    zhOf.put(key, w.zh);
                    all.add(w);
                }
            }
            if (all.size() < 3) return fallback;
            if (!Api.hasKey()) return fallback;

            JSONArray words = new JSONArray();
            for (Textbook.Word w : all) words.put(w.w);

            JSONArray hints = new JSONArray();
            for (Textbook.Unit u : merged) {
                if (u.title.isEmpty()) continue;
                JSONArray ws = new JSONArray();
                for (Textbook.Word w : u.words) ws.put(w.w);
                hints.put(new JSONObject().put("title", u.title).put("words", ws));
            }

            String sys = "你是英语教材编辑，只输出 JSON。";
            String user = "下面是一套英语课本单词表识别出来的全部单词（按出现顺序）：\n"
                    + words.toString() + "\n\n"
                    + (hints.length() > 0 ? "页面上的单元线索（可能不完整）：\n" + hints.toString() + "\n\n" : "")
                    + "请把这些词划分成学习单元。要求：\n"
                    + "1. 每个单元不超过 " + maxWords + " 个词；\n"
                    + "2. 按语义/主题分组（同一课、同一场景的词放一起），保持原来的先后顺序；\n"
                    + "3. 有单元线索时优先沿用它的分组和名称；\n"
                    + "4. 每个单元必须有标题：用 2-4 个英文词概括这一组词的主题，"
                    + "例如 Greetings / School things / Food and drinks / Animals we like；"
                    + "禁止用 Unit 1、Module 2、第一单元 这类编号当标题；线索里如果是真正的单元名才沿用；\n"
                    + "5. 只能使用上面列表里的词，不能新增、不能改写拼写；\n"
                    + "6. 只输出 JSON：{\"units\":[{\"title\":\"Greetings\",\"words\":[\"morning\",\"afternoon\"]}]}";

            JSONObject res = Api.chatJson(sys, user, 0.3);
            JSONArray units = res.optJSONArray("units");
            if (units == null || units.length() == 0) return fallback;

            List<Textbook.Unit> out = new ArrayList<>();
            int used = 0;
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int i = 0; i < units.length(); i++) {
                JSONObject uo = units.optJSONObject(i);
                if (uo == null) continue;
                Textbook.Unit u = new Textbook.Unit();
                u.title = uo.optString("title", "").trim();
                JSONArray ws = uo.optJSONArray("words");
                if (ws == null) continue;
                for (int k = 0; k < ws.length(); k++) {
                    String w = ws.optString(k, "").trim();
                    if (w.isEmpty()) continue;
                    String key = w.toLowerCase();
                    if (!zhOf.containsKey(key) || seen.contains(key)) continue;
                    seen.add(key);
                    Textbook.Word word = new Textbook.Word();
                    word.w = w;
                    word.zh = zhOf.get(key);
                    u.words.add(word);
                    used++;
                }
                if (!u.words.isEmpty()) out.add(u);
            }
            // 覆盖太少说明模型乱来了，用规则结果
            if (out.isEmpty() || used < all.size() * 0.8) return fallback;

            for (int i = 0; i < out.size(); i++) out.get(i).no = i + 1;
            ensureTitles(out);
            return out;
        } catch (Exception e) {
            return fallback;
        }
    }

    /**
     * 保证每个单元都有「主题名」。发现 Unit 1 / 空 / 带（1/2）后缀这类，
     * 就用一次模型调用按每个单元的词重新起名；模型也不行就用前两个词凑。
     */
    public static void ensureTitles(List<Textbook.Unit> units) {
        if (units.isEmpty()) return;
        boolean need = false;
        for (Textbook.Unit u : units) {
            if (isGenericTitle(u.title) || u.title.contains("（")) {
                need = true;
                break;
            }
        }
        if (!need) return;

        try {
            if (Api.hasKey()) {
                JSONArray groups = new JSONArray();
                for (Textbook.Unit u : units) {
                    JSONArray ws = new JSONArray();
                    for (int i = 0; i < u.words.size() && i < 30; i++) ws.put(u.words.get(i).w);
                    groups.put(new JSONObject().put("words", ws));
                }
                String sys = "你是英语教材编辑，只输出 JSON。";
                String user = "下面是几个英语学习单元的单词，请给每个单元起一个英文主题名。\n"
                        + groups.toString() + "\n\n"
                        + "要求：\n"
                        + "1. 每个名字 2-4 个英文单词，概括这组词的共同主题；\n"
                        + "2. 例如 Greetings / School things / Food and drinks / Animals we like / My family；\n"
                        + "3. 不能出现 Unit、Module、Lesson 这类编号字样；\n"
                        + "4. 顺序与输入一致，只输出 JSON：{\"titles\":[\"Greetings\",\"School things\"]}";
                JSONObject res = Api.chatJson(sys, user, 0.5);
                JSONArray titles = res.optJSONArray("titles");
                if (titles != null && titles.length() == units.size()) {
                    for (int i = 0; i < units.size(); i++) {
                        String t = titles.optString(i, "").trim();
                        if (!t.isEmpty() && !isGenericTitle(t)) units.get(i).title = t;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        // 还是不行就本地兜底
        for (Textbook.Unit u : units) {
            if (isGenericTitle(u.title) || u.title.contains("（")) u.title = guessTitle(u);
        }
    }

    /** 标题缺失时，用前两个词凑一个（如「apple · pear」），至少能区分 */
    private static String guessTitle(Textbook.Unit u) {
        if (u.words.isEmpty()) return "Unit " + u.no;
        String a = u.words.get(0).w;
        if (u.words.size() == 1) return a;
        return a + " · " + u.words.get(1).w;
    }

    public static int countWords(List<Textbook.Unit> units) {
        int n = 0;
        for (Textbook.Unit u : units) n += u.words.size();
        return n;
    }
}
