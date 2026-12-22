package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 教案：把一个单元变成一堂有步骤的课。
 * 结构与渲染规则见 LESSON_SPEC，模型只负责产出这种 JSON。
 */
public class Lesson {

    /** 生成提示词，也等于「数据规范」的说明 */
    static final String SPEC =
            "输出 JSON 教案：{\"goal\":\"一句话目标\",\"reading\":{\"title\":\"英文标题\","
            + "\"text\":\"120-170 词的英文短文\",\"imagePrompt\":\"一句英文描述配图\","
            + "\"newWords\":[{\"w\":\"词\",\"zh\":\"释义\"}],"
            + "\"questions\":[{\"q\":\"题目\",\"options\":[\"A\",\"B\",\"C\"],\"answer\":\"A\"}]},"
            + "\"steps\":[{\"phase\":\"warmup|teach|read|quiz|speak|summary\","
            + "\"say\":\"TTS 要念的英文\",\"show\":[块...],\"wait\":\"tap|answer|speak|none\"}]}\n"
            + "reading 要求：短文用本单元生词写，难度适合该年级，配 3 道理解题。\n"
            + "有 reading 时，steps 里必须安排一步 {\"phase\":\"read\",\"say\":\"Let's read a story.\","
            + "\"show\":[{\"type\":\"article\"}],\"wait\":\"tap\"}，放在教完词之后、总结之前。\n"
            + "可用的块类型：\n"
            + "{\"type\":\"title\",\"text\":\"...\"}\n"
            + "{\"type\":\"text\",\"text\":\"...\",\"tone\":\"hint\"}\n"
            + "{\"type\":\"word\",\"w\":\"cap\",\"zh\":\"帽子\",\"emoji\":\"🧢\",\"image\":\"auto\"}\n"
            + "{\"type\":\"sentence\",\"en\":\"I have a cap.\",\"zh\":\"我有一顶帽子。\"}"
            + "（块里的 en 必须是英文原句，zh 才是中文翻译，两个都要有）\n"
            + "{\"type\":\"choice\",\"q\":\"「画画」的英文是？\",\"options\":[{\"text\":\"draw\",\"correct\":true},"
            + "{\"text\":\"read\"}]}\n"
            + "（choice 出题规则：题目用中文问词义、选项用英文单词；或者题目用英文问、选项用中文释义。"
            + "绝对不要把题目里出现的单词原样放进选项当答案，那是送分题。每题 2-3 个选项。）\n"
            + "{\"type\":\"target\",\"text\":\"I have a cap.\"}\n"
            + "规则（很重要）：\n"
            + "1. 8-12 步；每个生词单独一步 teach。\n"
            + "2. 每步的 show 最多 3 个块，一屏只放一个重点。\n"
            + "3. 一个 teach 步 = 一个 word 块 + 一个 target 块，wait 用 speak。"
            + "target 必须是完整句子（4-8 个词），不能只放一个单词。\n"
            + "word 块必须给一个 emoji 字段（最能代表该词的一个表情符号，没有合适的就用相近的）。\n"
            + "4. 一个 quiz 步只放一个 choice 块（一道题），wait 用 answer。\n"
            + "5. 每 3-4 个词插一次 quiz。\n"
            + "6. 每个 teach 步必须用一个「还没教过的」词，不要重复用同一个词。\n"
            + "7. 第一段 phase=warmup 打招呼（只有 title/text，wait 用 none），"
            + "最后一段 phase=summary 回顾鼓励（只能用 text 块，wait 用 none）。\n"
            + "8. 只有含 target 块的步骤才能用 wait=speak；没有 target 的一律用 tap 或 none。\n"
            + "9. wait 只能是 tap、answer、speak、none 之一，不许自创；"
            + "块的 type 只能用上面列出的那几种。\n"
            + "10. 所有英文句子不超过 8 个词，只用该年级会的词。\n"
            + "11. say 用英文，一两句短的；不要念 options 里的内容。";

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "lessons");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 提示词大改时递增，旧教案自动失效 */
    static final String VER = "v27";

    public static File file(Context c, String slug, int unit) {
        return new File(dir(c), slug + "-u" + unit + "-" + VER + ".json");
    }

    public static JSONObject load(Context c, String slug, int unit) {
        try {
            File f = file(c, slug, unit);
            if (!f.exists()) return null;
            JSONObject o = new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            JSONArray steps = o.optJSONArray("steps");
            if (steps == null || steps.length() == 0) return null;
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    public interface Progress {
        void onStep(int cur, int total, String label);

        /** 备课过程的明细日志（可在设置里关掉） */
        void onLog(String line);

        /** 这一批词已经出来了，可以立刻去生成配图 */
        void onWords(Words words);
    }

    public static JSONObject ensure(Context c, Textbook.Book book, Textbook.Unit unit)
            throws Exception {
        return ensure(c, book, unit, null, null);
    }

    /** 生成教案（有缓存直接返回）。分多次调用，每次只产出一小段，避免长输出被截断。 */
    public static JSONObject ensure(Context c, Textbook.Book book, Textbook.Unit unit,
                                    Progress cb)
            throws Exception {
        return ensure(c, book, unit, cb, null);
    }

    public static JSONObject ensure(Context c, Textbook.Book book, Textbook.Unit unit,
                                    Progress cb, String runId)
            throws Exception {
        JSONObject cached = load(c, book.slug, unit.no);
        if (cached != null) return cached;

        List<Textbook.Word> words = unit.words;
        if (words.isEmpty()) throw new Exception("这个单元没有生词");

        // 优先让 Agent 自己编排
        try {
            if (cb != null) cb.onStep(0, 1, "老师正在备课");
            JSONObject byAgent = runAgent(c, book, unit, cb, runId);
            if (byAgent != null && byAgent.optJSONArray("steps") != null
                    && byAgent.optJSONArray("steps").length() >= 3) {
                // 不整份丢弃：缺的词补上，其余保留 Agent 的编排
                int added = fillMissingSteps(byAgent, unit);
                Dbg.log("LESSON", "Agent 编排完成，步数 "
                        + byAgent.optJSONArray("steps").length() + "（补 " + added + " 步）");
                FileOutputStream fos = new FileOutputStream(file(c, book.slug, unit.no));
                fos.write(byAgent.toString().getBytes("UTF-8"));
                fos.flush();
                fos.close();
                return byAgent;
            }
            Dbg.log("LESSON", "Agent 没产出步骤，回退分批模式");
        } catch (Exception e) {
            Dbg.log("LESSON", "Agent 失败，回退分批模式：" + e.getMessage());
        }

        JSONObject out = new JSONObject();
        JSONArray steps = new JSONArray();

        // 每批 2 个词
        int batch = 2;
        List<List<Textbook.Word>> groups = new ArrayList<>();
        for (int i = 0; i < words.size(); i += batch) {
            groups.add(words.subList(i, Math.min(i + batch, words.size())));
        }

        // 各批之间互不依赖：并行生成，总耗时约等于最慢的一批
        final int total = groups.size() + 1;
        final java.util.concurrent.atomic.AtomicInteger doneCount =
                new java.util.concurrent.atomic.AtomicInteger(0);
        final JSONArray[] parts = new JSONArray[groups.size()];
        final JSONObject[] readingHolder = new JSONObject[1];

        int workers = Math.min(3, groups.size() + 1);
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(workers);

        for (int g = 0; g < groups.size(); g++) {
            final int gi = g;
            final boolean isLast = g == groups.size() - 1;
            final List<Textbook.Word> grp = groups.get(g);
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    String task = gi == 0 ? "start" : (isLast ? "middle_last" : "middle");
                    JSONArray got = null;
                    for (int attempt = 0; attempt < 3 && got == null; attempt++) {
                        try {
                            JSONArray r = genPart(c, book, unit, task, grp, null);
                            if (r != null && r.length() > 0) got = r;
                        } catch (Exception e) {
                            Dbg.log("LESSON", "第 " + (gi + 1) + " 批第 " + (attempt + 1)
                                    + " 次失败：" + e.getMessage());
                            try {
                                Thread.sleep(1200);
                            } catch (InterruptedException ignored) {
                            }
                        }
                    }
                    parts[gi] = got == null ? new JSONArray() : got;
                    int d = doneCount.incrementAndGet();
                    if (cb != null) {
                        cb.onStep(d, total, "第 " + (gi + 1) + " 批生词");
                        cb.onWords(wordsWithZh(parts[gi]));
                    }
                }
            });
        }

        // 阅读也是独立任务
        pool.execute(new Runnable() {
            @Override
            public void run() {
                readingHolder[0] = genReading(c, book, unit);
                int d = doneCount.incrementAndGet();
                if (cb != null) cb.onStep(d, total, "阅读短文");
            }
        });

        pool.shutdown();
        try {
            pool.awaitTermination(6, java.util.concurrent.TimeUnit.MINUTES);
        } catch (InterruptedException ignored) {
        }

        // 按原顺序拼接
        for (JSONArray p : parts) append(steps, p);

        // 阅读步骤
        JSONObject reading = readingHolder[0];
        if (reading != null) {
            out.put("reading", reading);
            JSONObject readStep = new JSONObject();
            readStep.put("phase", "read");
            readStep.put("say", "Let's read a story.");
            JSONArray rs = new JSONArray();
            rs.put(new JSONObject().put("type", "article"));
            readStep.put("show", rs);
            readStep.put("wait", "tap");
            steps.put(readStep);
        }

        // 总结
        JSONObject sum = new JSONObject();
        sum.put("phase", "summary");
        sum.put("say", "Great job! You learned " + words.size() + " words.");
        JSONArray ss = new JSONArray();
        ss.put(new JSONObject().put("type", "text")
                .put("text", "这一课学完了，真棒！").put("tone", "hint"));
        sum.put("show", ss);
        sum.put("wait", "none");
        steps.put(sum);

        out.put("goal", "认读本单元 " + words.size() + " 个单词");
        out.put("steps", steps);

        // 校验一遍，不合格就用兜底
        if (!valid(out, unit)) {
            Dbg.log("LESSON", "分批结果不合格，用兜底");
            out = fallback(unit);
        }

        FileOutputStream fos = new FileOutputStream(file(c, book.slug, unit.no));
        fos.write(out.toString().getBytes("UTF-8"));
        fos.flush();
        fos.close();
        return out;
    }

    /** 把一段步骤追加到总数组，并做字段兼容（模型可能用 type/blocks） */
    private static void append(JSONArray dst, JSONArray src) {
        if (src == null) return;
        for (int i = 0; i < src.length(); i++) {
            JSONObject step = src.optJSONObject(i);
            if (step == null) continue;
            dst.put(normalize(step));
        }
    }

    /** 常见的动作类词，配 "I can …"；其余配 "This is …" */
    private static final java.util.Set<String> VERBS = new java.util.HashSet<>(java.util.Arrays.asList(
            "dance", "read", "sing", "draw", "watch", "play", "run", "swim", "jump",
            "eat", "drink", "sleep", "go", "come", "look", "listen", "write", "speak",
            "walk", "ride", "fly", "sit", "stand", "open", "close", "clean", "help",
            "cook", "wash", "count", "color", "colour", "paint", "learn", "study"));

    /** 形容词：配 "It is …" */
    private static final java.util.Set<String> ADJS = new java.util.HashSet<>(java.util.Arrays.asList(
            "hard", "soft", "smooth", "rough", "sweet", "sour", "salty", "hot", "cold",
            "warm", "cool", "big", "small", "long", "short", "tall", "thin", "fat",
            "happy", "sad", "angry", "tired", "hungry", "thirsty", "dirty", "clean",
            "new", "old", "nice", "good", "bad", "funny", "lovely", "beautiful",
            "cute", "clever", "quiet", "noisy", "heavy", "light", "fast", "slow",
            "white", "black", "red", "blue", "green", "yellow", "pink", "brown",
            "orange", "purple", "grey", "gray", "golden", "silver"));

    /** 兜底给一个词造句子，返回 {英文句, 中文} */
    static String[] sentenceAndZh(String w, String zh) {
        String lower = w.toLowerCase().trim();
        String meaning = zh == null ? "" : zh;
        int cut = meaning.indexOf("；");
        if (cut > 0) meaning = meaning.substring(0, cut);
        cut = meaning.indexOf(";");
        if (cut > 0) meaning = meaning.substring(0, cut);
        meaning = meaning.trim();

        if (VERBS.contains(lower)) {
            return new String[]{"I can " + w + ".", "我能" + meaning + "。"};
        }
        if (ADJS.contains(lower)) {
            return new String[]{"It is " + w + ".", "它是" + meaning + "的。"};
        }
        if (lower.endsWith("s") && !lower.endsWith("ss")) {
            return new String[]{"These are my " + w + ".", "这些是我的" + meaning + "。"};
        }
        return new String[]{"This is my " + w + ".", "这是我的" + meaning + "。"};
    }

    static String sentenceFor(String w) {
        return sentenceAndZh(w, "")[0];
    }

    /** 从一段步骤里收集 word 块用到的词 */
    static java.util.List<String> wordsOf(JSONArray steps) {
        return wordsWithZh(steps).first;
    }

    /** 词 + 对应的中文释义，配图时用来消歧 */
    static class Words {
        java.util.List<String> first = new java.util.ArrayList<>();
        java.util.Map<String, String> zh = new java.util.HashMap<>();
        /** 词 → 同一步里的跟读句，配图要按句子画 */
        java.util.Map<String, String> sentence = new java.util.HashMap<>();
    }

    static Words wordsWithZh(JSONArray steps) {
        Words out = new Words();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; steps != null && i < steps.length(); i++) {
            JSONObject step = steps.optJSONObject(i);
            if (step == null) continue;
            JSONArray show = step.optJSONArray("show");
            if (show == null) continue;

            // 第一遍：先把这一步的跟读句找出来（word 块常常排在 target 前面）
            StringBuilder targetText = new StringBuilder();
            for (int k = 0; k < show.length(); k++) {
                JSONObject b = show.optJSONObject(k);
                if (b == null) continue;
                if ("target".equals(b.optString("type"))) {
                    String t = b.optString("text", "").trim();
                    if (!t.isEmpty()) targetText.append(t).append(" ");
                }
            }
            String sentence = targetText.toString().trim();

            // 第二遍：再收词，并把句子绑到词上
            for (int k = 0; k < show.length(); k++) {
                JSONObject b = show.optJSONObject(k);
                if (b == null) continue;
                if (!"word".equals(b.optString("type"))) continue;
                String w = b.optString("w", "").trim();
                if (w.isEmpty()) continue;
                String key = w.toLowerCase();
                if (seen.add(key)) out.first.add(w);
                String zh = b.optString("zh", "").trim();
                if (!zh.isEmpty()) out.zh.put(key, zh);
                if (!sentence.isEmpty()) out.sentence.put(key, sentence);
            }
        }
        return out;
    }

    /** 把模型可能的写法统一成 step/show/phase 结构 */
    static JSONObject normalize(JSONObject step) {
        try {
            JSONObject o = new JSONObject(step.toString());
            // blocks -> show
            if (o.optJSONArray("show") == null && o.optJSONArray("blocks") != null) {
                o.put("show", o.optJSONArray("blocks"));
            }
            // 外层 type 当 phase、step 里的 type 当 wait 等
            if (o.optString("phase", "").isEmpty() && !o.optString("type", "").isEmpty()) {
                o.put("phase", o.optString("type"));
            }
            // phase 必须是白名单，模型常写成 word/question 之类
            String ph = o.optString("phase", "");
            if (!ph.matches("warmup|teach|quiz|speak|read|summary")) {
                String guess = "teach";
                JSONArray sh0 = o.optJSONArray("show");
                if (sh0 == null) sh0 = o.optJSONArray("blocks");
                for (int k = 0; sh0 != null && k < sh0.length(); k++) {
                    JSONObject b0 = sh0.optJSONObject(k);
                    if (b0 == null) continue;
                    String t0 = b0.optString("type", "");
                    if ("choice".equals(t0)) {
                        guess = "quiz";
                        break;
                    }
                    if ("target".equals(t0)) {
                        guess = "speak";
                        break;
                    }
                    if ("word".equals(t0)) {
                        guess = "teach";
                        break;
                    }
                }
                o.put("phase", guess);
            }
            if (o.optString("wait", "").isEmpty()) {
                String w = o.optString("wait_type", "");
                if (w.isEmpty()) w = o.optString("waitFor", "");
                if (w.isEmpty()) {
                    // 模型给了 null：按这一屏的内容推断
                    boolean hasTarget = false, hasChoice = false;
                    JSONArray sh = o.optJSONArray("show");
                    if (sh == null) sh = o.optJSONArray("blocks");
                    for (int k = 0; sh != null && k < sh.length(); k++) {
                        JSONObject b = sh.optJSONObject(k);
                        if (b == null) continue;
                        String t = b.optString("type", "");
                        if ("target".equals(t)) hasTarget = true;
                        if ("choice".equals(t)) hasChoice = true;
                    }
                    w = hasTarget ? "speak" : (hasChoice ? "answer" : "tap");
                }
                o.put("wait", w);
            }
            // 块里 position/kind 之类
            JSONArray show = o.optJSONArray("show");
            for (int k = 0; show != null && k < show.length(); k++) {
                JSONObject b = show.optJSONObject(k);
                if (b == null) continue;
                if (b.optString("type", "").isEmpty()) {
                    String t = b.optString("kind", b.optString("block_type", ""));
                    if (!t.isEmpty()) b.put("type", t);
                }
                // word 块：word -> w, meaning -> zh
                if (b.optString("w", "").isEmpty() && !b.optString("word", "").isEmpty()) {
                    b.put("w", b.optString("word"));
                }
                if (b.optString("zh", "").isEmpty() && !b.optString("meaning", "").isEmpty()) {
                    b.put("zh", b.optString("meaning"));
                }
                if (b.optString("text", "").isEmpty() && !b.optString("en", "").isEmpty()
                        && "target".equals(b.optString("type"))) {
                    b.put("text", b.optString("en"));
                }
                // target 只有一个词 → 补成句子（不整份作废，只修这一句）
                if ("target".equals(b.optString("type"))) {
                    String tt = b.optString("text", "").trim();
                    if (!tt.isEmpty() && tt.split("\\s+").length < 2) {
                        String[] pair = sentenceAndZh(tt, b.optString("zh", ""));
                        b.put("text", pair[0]);
                        if (b.optString("zh", "").trim().isEmpty()) b.put("zh", pair[1]);
                    }
                }
            }
            return o;
        } catch (Exception e) {
            return step;
        }
    }

    /**
     * 检查 Agent 产出的教案里哪些词没教，就地补 teach 步（不整份作废）。
     * 返回补了几步。
     */
    static int fillMissingSteps(JSONObject lesson, Textbook.Unit unit) {
        int added = 0;
        try {
            JSONArray steps = lesson.optJSONArray("steps");
            if (steps == null) return 0;

            java.util.Set<String> covered = new java.util.HashSet<>();
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                if (step == null) continue;
                JSONArray show = step.optJSONArray("show");
                for (int k = 0; show != null && k < show.length(); k++) {
                    JSONObject b = show.optJSONObject(k);
                    if (b == null) continue;
                    if ("word".equals(b.optString("type"))) {
                        covered.add(b.optString("w", "").toLowerCase());
                    }
                }
            }

            // 插在 summary 之前
            int insertAt = steps.length();
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                if (step != null && "summary".equals(step.optString("phase"))) {
                    insertAt = i;
                    break;
                }
            }

            JSONArray extra = new JSONArray();
            for (Textbook.Word w : unit.words) {
                if (covered.contains(w.w.toLowerCase())) continue;
                String[] pair = sentenceAndZh(w.w, w.zh);
                JSONObject step = new JSONObject();
                step.put("phase", "teach");
                step.put("say", w.w + ". " + pair[0]);
                JSONArray show = new JSONArray();
                show.put(new JSONObject().put("type", "word")
                        .put("w", w.w).put("zh", w.zh).put("image", "auto"));
                show.put(new JSONObject().put("type", "target")
                        .put("text", pair[0]).put("zh", pair[1]));
                step.put("show", show);
                step.put("wait", "speak");
                extra.put(step);
                added++;
            }
            if (added == 0) return 0;

            JSONArray out = new JSONArray();
            for (int i = 0; i < steps.length(); i++) {
                if (i == insertAt) {
                    for (int k = 0; k < extra.length(); k++) out.put(extra.opt(k));
                }
                out.put(steps.opt(i));
            }
            if (insertAt >= steps.length()) {
                for (int k = 0; k < extra.length(); k++) out.put(extra.opt(k));
            }
            lesson.put("steps", out);
        } catch (Exception ignored) {
        }
        return added;
    }

    /** 让 Agent 编排整堂课 */
    private static JSONObject runAgent(Context c, Textbook.Book book, Textbook.Unit unit,
                                       final Progress cb, String runId) throws Exception {
        LessonAgent agent = new LessonAgent(c, book, unit);
        agent.setRunId(runId);
        return agent.run(new LessonAgent.Progress() {
            @Override
            public void onLog(String line) {
                if (cb != null) cb.onLog(line);
            }

            public void onTurn(int turn, int stepCount, int covered, int totalWords, String doing) {
                if (cb != null) {
                    // 模型常常先攒材料、最后一次性 add_step，
                    // 所以进度取「轮数」和「步数」里较大的那个，避免长时间不动
                    double byTurn = turn / (double) LessonAgent.MAX_TURNS;
                    double byStep = stepCount / (double) Math.max(14, totalWords * 2);
                    double p = Math.min(0.92, Math.max(byTurn, byStep));
                    cb.onStep((int) (p * 100), 100,
                            doing + "　已覆盖 " + covered + "/" + totalWords + " 词");
                }
            }
        });
    }

    /** 生成一小段步骤 */
    private static JSONArray genPart(Context c, Textbook.Book book, Textbook.Unit unit,
                                     String task, List<Textbook.Word> words,
                                     Object unused) throws Exception {
        StringBuilder wl = new StringBuilder();
        for (Textbook.Word w : words) {
            if (wl.length() > 0) wl.append(", ");
            wl.append(w.w).append("(").append(w.zh).append(")");
        }
        String sys = "你是小学英语老师，只为指定的一小段写教案片段。只输出 JSON。";
        String body;
        if ("start".equals(task)) {
            body = "先写 1 步开场（phase=warmup，只有 title/text，wait=none），"
                    + "再为下面每个词各写 1 步 teach（word 块 + target 块，wait=speak）：\n" + wl;
        } else if ("middle_last".equals(task)) {
            body = "为下面每个词各写 1 步 teach（word 块 + target 块，wait=speak），"
                    + "最后再加 1 步 quiz（只放一个 choice 块，wait=answer）：\n" + wl;
        } else {
            body = "为下面每个词各写 1 步 teach（word 块 + target 块，wait=speak），"
                    + "再加 1 步 quiz（只放一个 choice 块，wait=answer）：\n" + wl;
        }
        String user = "教材：" + book.publisher + " " + book.label
                + "\n单元：Unit " + unit.no + " " + unit.title + "\n\n" + body + "\n\n"
                + "块类型只能用：title / text / word / sentence / choice / target。"
                + "wait 只能是 tap / answer / speak / none。"
                + "word 块写成 {\"type\":\"word\",\"w\":\"dance\",\"zh\":\"跳舞\",\"emoji\":\"💃\",\"image\":\"auto\"}；"
                + "target 块写成 {\"type\":\"target\",\"text\":\"I can dance.\"}；"
                + "choice 的选项不能把题目里的词原样放进去。"
                + "\n只输出：{\"steps\":[...]}";

        JSONObject res = Api.chatJson(sys, user, 0.4, 5000);
        JSONArray a = res.optJSONArray("steps");
        return a == null ? new JSONArray() : a;
    }

    /** 单独生成阅读短文 */
    private static JSONObject genReading(Context c, Textbook.Book book, Textbook.Unit unit) {
        try {
            StringBuilder wl = new StringBuilder();
            for (Textbook.Word w : unit.words) {
                if (wl.length() > 0) wl.append(", ");
                wl.append(w.w);
            }
            String sys = "你是小学英语老师。只输出 JSON。";
            String user = "教材：" + book.publisher + " " + book.label
                    + "\n单元：Unit " + unit.no + " " + unit.title
                    + "\n生词：" + wl + "\n\n"
                    + "写一篇 100-140 词的英文短文，用上这些词，难度适合该年级。"
                    + "再出 3 道理解题（每题 3 个选项）。"
                    + "只输出：{\"title\":\"英文标题\",\"text\":\"短文\","
                    + "\"imagePrompt\":\"一句英文配图描述\","
                    + "\"newWords\":[{\"w\":\"词\",\"zh\":\"释义\"}],"
                    + "\"questions\":[{\"q\":\"题\",\"options\":[\"A\",\"B\",\"C\"],\"answer\":\"A\"}]}";
            JSONObject r = Api.chatJson(sys, user, 0.7, 5000);
            if (r.optString("text", "").trim().isEmpty()) return null;
            return r;
        } catch (Exception e) {
            Dbg.log("LESSON", "阅读生成失败：" + e.getMessage());
            return null;
        }
    }

    /** 教案是否可用：必须有步骤、每个 teach 带 word、每个 speak 带 target */
    static boolean valid(JSONObject o, Textbook.Unit unit) {
        if (o == null) return false;
        JSONArray steps = o.optJSONArray("steps");
        if (steps == null || steps.length() < 3) return false;
        int words = 0, targets = 0;
        for (int i = 0; i < steps.length(); i++) {
            JSONObject step = steps.optJSONObject(i);
            if (step == null) continue;
            String phase = step.optString("phase", "");
            String wait = step.optString("wait", "");
            JSONArray show = step.optJSONArray("show");
            boolean hasWord = false, hasTarget = false;
            for (int k = 0; show != null && k < show.length(); k++) {
                JSONObject b = show.optJSONObject(k);
                if (b == null) continue;
                String t = b.optString("type", "");
                if ("word".equals(t) && !b.optString("w", "").trim().isEmpty()) hasWord = true;
                if ("target".equals(t) && !b.optString("text", "").trim().isEmpty()) hasTarget = true;
            }
            if (!phase.matches("warmup|teach|quiz|speak|read|summary")) return false;

            if ("speak".equals(wait) && !hasTarget) return false;
            // wait 只能是这四个值，模型爱自己造 choose/show/repeat
            if (!wait.isEmpty() && !wait.matches("tap|answer|speak|none")) return false;
            // 块类型白名单
            for (int k = 0; show != null && k < show.length(); k++) {
                JSONObject b = show.optJSONObject(k);
                if (b == null) continue;
                String t = b.optString("type", "");
                if (!t.matches("title|text|word|sentence|choice|target|article|progress|fill|audio|image")) return false;
            }
            if (hasWord) words++;
            if (hasTarget) targets++;
        }
        // 至少要覆盖多数生词，且跟读步骤不能为 0
        // 只要有跟读句、且覆盖了多数生词就算合格
        int need = Math.max(1, unit.words.size() / 2);
        return targets > 0 && words >= Math.min(need, Math.max(2, unit.words.size()));
    }

    static String problemOf(JSONObject o) {
        if (o == null) return "没有返回 JSON";
        JSONArray steps = o.optJSONArray("steps");
        if (steps == null || steps.length() < 3) return "steps 太少";
        int w = 0, t = 0;
        for (int i = 0; i < steps.length(); i++) {
            JSONObject step = steps.optJSONObject(i);
            if (step == null) continue;
            JSONArray show = step.optJSONArray("show");
            for (int k = 0; show != null && k < show.length(); k++) {
                JSONObject b = show.optJSONObject(k);
                if (b == null) continue;
                if ("word".equals(b.optString("type"))) w++;
                if ("target".equals(b.optString("type"))) t++;
            }
        }
        return "word 块 " + w + " 个、target 块 " + t
                + " 个（数量不足），或 wait / 块类型不在允许范围内";
    }

    /** 本地兜底：每个词一张卡 + 跟读单词，最后总结 */
    static JSONObject fallback(Textbook.Unit unit) {
        try {
            JSONObject o = new JSONObject();
            o.put("goal", "认读本单元 " + unit.words.size() + " 个单词");
            JSONArray steps = new JSONArray();

            JSONObject warm = new JSONObject();
            warm.put("phase", "warmup");
            warm.put("say", "Hello! Let's learn these words.");
            JSONArray ws = new JSONArray();
            ws.put(new JSONObject().put("type", "title").put("text",
                    unit.title.isEmpty() ? "Unit " + unit.no : unit.title));
            ws.put(new JSONObject().put("type", "text").put("text", "今天学 " + unit.words.size() + " 个词")
                    .put("tone", "hint"));
            warm.put("show", ws);
            warm.put("wait", "tap");
            steps.put(warm);

            for (int i = 0; i < unit.words.size(); i++) {
                Textbook.Word word = unit.words.get(i);
                JSONObject step = new JSONObject();
                step.put("phase", "teach");
                step.put("say", word.w + ". " + word.w + ".");
                JSONArray show = new JSONArray();
                show.put(new JSONObject().put("type", "word")
                        .put("w", word.w).put("zh", word.zh).put("image", "auto"));
                String[] pair = sentenceAndZh(word.w, word.zh);
                show.put(new JSONObject().put("type", "target")
                        .put("text", pair[0]).put("zh", pair[1]));
                step.put("show", show);
                step.put("wait", "speak");
                steps.put(step);
            }

            // 兜底阅读：用词表拼一段短文
            JSONObject reading = new JSONObject();
            reading.put("title", unit.title.isEmpty() ? "My Lesson" : unit.title);
            StringBuilder sb = new StringBuilder();
            sb.append("This is my lesson. ");
            for (int i = 0; i < unit.words.size(); i++) {
                sb.append("I like ").append(unit.words.get(i).w).append(". ");
            }
            reading.put("text", sb.toString().trim());
            JSONArray rw = new JSONArray();
            for (int i = 0; i < Math.min(unit.words.size(), 6); i++) {
                rw.put(new JSONObject().put("w", unit.words.get(i).w)
                        .put("zh", unit.words.get(i).zh));
            }
            reading.put("newWords", rw);
            reading.put("questions", new JSONArray());
            o.put("reading", reading);

            JSONObject readStep = new JSONObject();
            readStep.put("phase", "read");
            readStep.put("say", "Let's read it together.");
            JSONArray rs = new JSONArray();
            rs.put(new JSONObject().put("type", "article"));
            readStep.put("show", rs);
            readStep.put("wait", "tap");
            steps.put(readStep);

            JSONObject sum = new JSONObject();
            sum.put("phase", "summary");
            sum.put("say", "Great job! You learned " + unit.words.size() + " words.");
            JSONArray ss = new JSONArray();
            ss.put(new JSONObject().put("type", "text").put("text", "这一课学完了，真棒！")
                    .put("tone", "hint"));
            sum.put("show", ss);
            sum.put("wait", "none");
            steps.put(sum);

            o.put("steps", steps);
            return o;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** 删掉某个单元的教案缓存，下次重新生成 */
    public static void clearOne(Context c, String slug, int unit) {
        try {
            File[] fs = dir(c).listFiles();
            if (fs == null) return;
            String prefix = slug + "-u" + unit + "-";
            for (File f : fs) {
                if (f.getName().startsWith(prefix)) f.delete();
            }
        } catch (Exception ignored) {
        }
    }

    /** 清掉某册所有教案（导入教材后重建时用） */
    public static void clearBook(Context c, String slug) {
        File[] fs = dir(c).listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.getName().startsWith(slug + "-u")) f.delete();
        }
    }
}
