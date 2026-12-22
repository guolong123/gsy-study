package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 每日阅读：按教材单元生成短文 + 插图，并做本地缓存 */
public class Daily {

    public static String today() {
        return date(0);
    }

    /** 相对今天 offset 天的日期串，offset=1 就是明天（用于提前备稿） */
    public static String date(int offset) {
        java.util.Calendar c = java.util.Calendar.getInstance(Locale.CHINA);
        c.add(java.util.Calendar.DAY_OF_YEAR, offset);
        return new SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(c.getTime());
    }

    public static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "daily");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File imgDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "img");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 每次生成都单独存一份（带时分秒），不覆盖之前的内容 */
    private static File cacheFile(Context ctx, String slug, int unit, String date) {
        String stamp = new java.text.SimpleDateFormat("HHmmss", java.util.Locale.CHINA)
                .format(new java.util.Date());
        return new File(dir(ctx), date + "-" + slug + "-u" + unit + "-" + stamp + ".json");
    }

    /** 文章对应的缓存文件 */
    public static File fileOf(Context ctx, JSONObject a) {
        String p = a.optString("file", "");
        if (!p.isEmpty()) {
            File f = new File(p);
            if (f.exists()) return f;
        }
        return new File(dir(ctx), a.optString("date", today()) + "-"
                + a.optString("bookSlug", "") + "-u" + a.optInt("unit", 1) + ".json");
    }

    /** 读取今天最新的一篇（没有返回 null） */
    public static JSONObject load(Context ctx, String slug, int unit) {
        return loadOn(ctx, slug, unit, today());
    }

    /** 读取指定日期最新的一篇（提前备好的明天那篇也走这里） */
    public static JSONObject loadOn(Context ctx, String slug, int unit, String date) {
        String prefix = date + "-" + slug + "-u" + unit;
        File[] fs = dir(ctx).listFiles();
        if (fs == null) return null;
        File newest = null;
        for (File f : fs) {
            String n = f.getName();
            if (n.startsWith(prefix) && n.endsWith(".json")) {
                if (newest == null || n.compareTo(newest.getName()) > 0) newest = f;
            }
        }
        if (newest == null) return null;
        try {
            return new JSONObject(new String(java.nio.file.Files.readAllBytes(newest.toPath()), "UTF-8"));
        } catch (Exception e) {
            return null;
        }
    }

    /** 这一天这个单元有没有已经写好的文章 */
    public static boolean exists(Context ctx, String slug, int unit, String date) {
        return loadOn(ctx, slug, unit, date) != null;
    }

    /**
     * 把教案里的 reading 落成一篇「今日阅读」。
     * 已经有今天的文章就不动，保证课堂和今日页看到的是同一篇。
     */
    public static JSONObject fromLesson(Context ctx, Textbook.Book book, Textbook.Unit unit,
                                        JSONObject reading) {
        if (reading == null) return null;
        String text = reading.optString("text", "").trim();
        if (text.isEmpty()) return null;
        // 今天已有就不覆盖
        JSONObject exist = load(ctx, book.slug, unit.no);
        if (exist != null) return exist;
        try {
            JSONObject out = new JSONObject();
            out.put("date", today());
            out.put("created", System.currentTimeMillis());
            out.put("bookSlug", book.slug);
            out.put("bookLabel", book.label);
            out.put("unit", unit.no);
            out.put("unitTitle", unit.title);
            out.put("title", reading.optString("title", "Reading"));
            out.put("text", text);
            out.put("imagePrompt", reading.optString("imagePrompt", ""));
            out.put("newWords", reading.optJSONArray("newWords") == null
                    ? new JSONArray() : reading.optJSONArray("newWords"));
            out.put("questions", reading.optJSONArray("questions") == null
                    ? new JSONArray() : reading.optJSONArray("questions"));
            out.put("fromLesson", true);

            File target = cacheFile(ctx, book.slug, unit.no, today());
            out.put("file", target.getAbsolutePath());
            FileOutputStream fos = new FileOutputStream(target);
            fos.write(out.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** 同一单元的所有版本（新的在前），用于阅读页里前后翻篇 */
    public static java.util.List<File> versions(Context ctx, String slug, int unit) {
        java.util.List<File> out = new java.util.ArrayList<>();
        if (slug == null || slug.isEmpty()) return out;
        String marker = "-" + slug + "-u" + unit + "-";
        File[] fs = dir(ctx).listFiles();
        if (fs == null) return out;
        for (File f : fs) {
            if (f.getName().contains(marker) && f.getName().endsWith(".json")) out.add(f);
        }
        java.util.Collections.sort(out, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return b.getName().compareTo(a.getName());
            }
        });
        return out;
    }

    /** 历史文章列表（按日期倒序） */
    public static java.util.List<JSONObject> history(Context ctx) {
        java.util.List<JSONObject> out = new java.util.ArrayList<>();
        File[] fs = dir(ctx).listFiles();
        if (fs == null) return out;
        java.util.Arrays.sort(fs, (a, b) -> b.getName().compareTo(a.getName()));
        for (File f : fs) {
            try {
                out.add(new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8")));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    public static final String[] DIFF_NAME = {"入门", "适中", "进阶"};
    public static final String[] LEN_NAME = {"简短", "标准", "加长"};
    /** 篇幅对应的词数区间 */
    public static final int[][] LEN_RANGE = {{70, 100}, {110, 160}, {180, 240}};

    public static int difficulty(Context ctx) {
        int v = Pref.getInt(Keys.difficulty(), 1);
        return Math.max(0, Math.min(2, v));
    }

    public static int length(Context ctx) {
        int v = Pref.getInt(Keys.articleLength(), 1);
        return Math.max(0, Math.min(2, v));
    }

    /** 生成卡上显示用：「适中 · 110–160 词」 */
    public static String describe(Context ctx) {
        int[] r = LEN_RANGE[length(ctx)];
        return DIFF_NAME[difficulty(ctx)] + " · " + r[0] + "–" + r[1] + " 词";
    }

    /** 「换一篇」时换着用的场景角度，避免每次都写同一个故事 */
    private static final String[] ANGLES = {
            "放学后的雨天", "周末去公园", "新学期第一天", "学校运动会", "在图书馆借书",
            "帮妈妈做家务", "和宠物玩耍", "去动物园", "第一次坐地铁", "生日聚会",
            "去超市买东西", "在餐厅点餐", "参加兴趣班", "打扫教室", "春游野餐",
            "看医生", "搬到新家", "给朋友写信", "做手工", "在农场帮忙",
            "去海边度假", "参观博物馆", "学骑自行车", "准备节日礼物"};

    private static final String[] NAMES = {
            "Amy", "Tom", "Lily", "Sam", "Mike", "Anna", "Ben", "Cindy",
            "David", "Emily", "Jack", "Kitty", "Peter", "Sally"};

    /** 这一单元最近写过哪些（标题 + 开头一句），用来要求换题材 */
    private static String recentBrief(Context ctx, String slug, int unit, int limit) {
        String prefix = "-" + slug + "-u" + unit + "-";
        File[] fs = dir(ctx).listFiles();
        if (fs == null) return "";
        java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return b.getName().compareTo(a.getName());
            }
        });
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (File f : fs) {
            if (!f.getName().contains(prefix)) continue;
            if (n >= limit) break;
            try {
                JSONObject o = new JSONObject(new String(
                        java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
                String t = o.optString("title", "");
                String tx = o.optString("text", "");
                if (tx.length() > 40) tx = tx.substring(0, 40);
                if (!t.isEmpty()) {
                    sb.append("《").append(t).append("》").append(tx.replace("\n", " ")).append("\n");
                    n++;
                }
            } catch (Exception ignored) {
            }
        }
        return sb.toString();
    }

    /**
     * 生成一篇阅读材料（含插图）。调用网络，可能耗时较长。
     */
    public static JSONObject generate(Context ctx, Textbook.Book book, Textbook.Unit unit, boolean withImage)
            throws Exception {
        return generate(ctx, book, unit, withImage, today());
    }

    /**
     * 生成指定日期的一篇（date 传明天就是「提前备稿」）。
     */
    public static JSONObject generate(Context ctx, Textbook.Book book, Textbook.Unit unit,
                                      boolean withImage, String date)
            throws Exception {
        StringBuilder vocab = new StringBuilder();
        int limit = Math.min(unit.words.size(), 16);
        for (int i = 0; i < limit; i++) {
            if (i > 0) vocab.append(", ");
            vocab.append(unit.words.get(i).w);
        }

        String label = book.label != null && !book.label.isEmpty() ? book.label : book.title;

        java.util.Random rnd = new java.util.Random();
        String angle = ANGLES[rnd.nextInt(ANGLES.length)];
        String hero = NAMES[rnd.nextInt(NAMES.length)];
        String prev = recentBrief(ctx, book.slug, unit.no, 4);
        String sys = "你是资深英语阅读教师，正在为中国学生制作每日阅读材料。严格只输出 JSON，不要任何解释。";
        int diff = difficulty(ctx);
        int[] range = LEN_RANGE[length(ctx)];
        String diffRule = diff == 0
                ? "1. 难度：入门。句子 5-8 个词，只用一个简单句，不要从句、不要倒装；只用本单元词和高频基础词；"
                : diff == 1
                ? "1. 难度：适中。句子 8-12 个词，可以用一个简单从句，生词控制在本单元范围内；"
                : "1. 难度：进阶。句子可以到 15 个词，允许一个从句加一个短语，但仍不超纲；";

        String user = "教材：" + book.publisher + " " + label + "\n"
                + "单元：Unit " + unit.no + (unit.title.isEmpty() ? "" : " " + unit.title) + "\n"
                + "本单元核心词汇（尽量全部用上）：" + vocab + "\n\n"
                + "这一篇的具体要求：场景是「" + angle + "」，主人公叫 " + hero + "。\n"
                + (prev.isEmpty() ? "" : "之前已经写过下面这些，新的一篇必须在人物、场景、情节上都明显不同，"
                + "不要复用它们的句子：\n" + prev)
                + "\n"
                + "要求：\n"
                + diffRule + "\n"
                + "2. 长度：" + range[0] + "-" + range[1] + " 个英文单词，主题贴合本单元；\n"
                + "3. newWords 列 5-8 个本单元的重点词，给出中文释义；\n"
                + "4. questions 出 3 道理解题，每题给 3 个选项和正确答案字母；\n"
                + "5. imagePrompt 用一句英文描述一幅能代表课文内容的插画（扁平插画风格，简洁）；\n"
                + "6. 全文不得出现中文。\n\n"
                + "输出 JSON：{\"title\":\"英文标题\",\"text\":\"短文正文\",\"imagePrompt\":\"插画描述\","
                + "\"newWords\":[{\"w\":\"单词\",\"zh\":\"中文释义\"}],"
                + "\"questions\":[{\"q\":\"问题\",\"options\":[\"A选项\",\"B选项\",\"C选项\"],\"answer\":\"A\"}]}";

        JSONObject res = Api.chatJson(sys, user, 0.95);

        JSONObject out = new JSONObject();
        out.put("date", date);
        out.put("created", System.currentTimeMillis());
        out.put("bookSlug", book.slug);
        out.put("bookLabel", label);
        out.put("unit", unit.no);
        out.put("unitTitle", unit.title);
        out.put("title", res.optString("title", "Daily Reading"));
        out.put("text", res.optString("text", ""));
        out.put("imagePrompt", res.optString("imagePrompt", ""));
        out.put("newWords", res.optJSONArray("newWords") == null ? new JSONArray() : res.getJSONArray("newWords"));
        out.put("questions", res.optJSONArray("questions") == null ? new JSONArray() : res.getJSONArray("questions"));

        if (withImage && !out.optString("imagePrompt", "").isEmpty()) {
            try {
                String url = Api.image(out.optString("imagePrompt"), "16:9");
                File f = new File(imgDir(ctx), book.slug + "-u" + unit.no + "-"
                        + System.currentTimeMillis() + ".jpg");
                Api.downloadTo(url, f);
                out.put("image", f.getAbsolutePath());
            } catch (Exception e) {
                out.put("imageError", e.getMessage());
            }
        }

        // 落盘（每篇一个文件，历史都留着）
        try {
            File target = cacheFile(ctx, book.slug, unit.no, date);
            out.put("file", target.getAbsolutePath());
            FileOutputStream fos = new FileOutputStream(target);
            fos.write(out.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {
        }
        // 学习进度：只给「今天」这篇记账，提前备好的明天那篇等他真看的那天再说
        if (date.equals(today())) {
            Pref.setInt(Keys.done(book.slug, unit.no), Pref.getInt(Keys.done(book.slug, unit.no), 0) + 1);
            Pref.setLong(Keys.lastRead(), System.currentTimeMillis());
        }
        return out;
    }
}
