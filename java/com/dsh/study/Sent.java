package com.dsh.study;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;

/**
 * 例句：按单元批量生成一次，缓存在本机。
 * 一个单元一次调用，比逐词请求省很多；生成过的单元不再请求。
 */
public class Sent {

    public static File file(Context c, String slug, int unit) {
        File d = new File(c.getFilesDir(), "sentences");
        if (!d.exists()) d.mkdirs();
        return new File(d, slug + "-u" + unit + ".json");
    }

    public static JSONObject load(Context c, String slug, int unit) {
        try {
            File f = file(c, slug, unit);
            if (!f.exists()) return null;
            return new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
        } catch (Exception e) {
            return null;
        }
    }

    /** 生成一个单元的例句；已有缓存直接返回 */
    public static JSONObject ensure(Context c, Textbook.Book book, Textbook.Unit unit) throws Exception {
        JSONObject cached = load(c, book.slug, unit.no);
        if (cached != null && cached.length() > 0) return cached;

        StringBuilder words = new StringBuilder();
        int limit = Math.min(unit.words.size(), 20);
        for (int i = 0; i < limit; i++) {
            if (i > 0) words.append(", ");
            words.append(unit.words.get(i).w);
        }
        if (words.length() == 0) return new JSONObject();

        String sys = "你是小学英语老师。只输出 JSON，不要解释。";
        String user = "教材：" + book.publisher + " " + book.label + "\n"
                + "单元：Unit " + unit.no + (unit.title.isEmpty() ? "" : " " + unit.title) + "\n"
                + "词汇：" + words + "\n\n"
                + "给每个词写一句英文例句，并给中文翻译。\n"
                + "要求：\n"
                + "1. 例句 6-12 个词，简单、贴近小学生生活，用词不超纲；\n"
                + "2. 例句里必须出现该词（可以变形，如复数、过去式）；\n"
                + "3. zh 是整句的中文翻译；\n"
                + "4. 只输出 JSON，键用原词（小写）：{\"morning\":{\"en\":\"...\",\"zh\":\"...\"}}";

        JSONObject res = Api.chatJson(sys, user, 0.6);
        FileOutputStream fos = new FileOutputStream(file(c, book.slug, unit.no));
        fos.write(res.toString().getBytes("UTF-8"));
        fos.flush();
        fos.close();
        return res;
    }

    /** 取某个词的例句（没有返回 null） */
    public static JSONObject of(JSONObject all, String word) {
        if (all == null || word == null) return null;
        JSONObject o = all.optJSONObject(word.toLowerCase());
        if (o == null) o = all.optJSONObject(word);
        return o;
    }
}
