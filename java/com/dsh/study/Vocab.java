package com.dsh.study;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 生词本 + 查词缓存。
 * 都存本机 JSON，不联网也能看到已经查过的释义。
 */
public class Vocab {

    // ------------------------------------------------------------ 生词本

    private static File vocabFile(Context c) {
        return new File(c.getFilesDir(), "vocab.json");
    }

    public static JSONObject loadAll(Context c) {
        try {
            File f = vocabFile(c);
            if (!f.exists()) return new JSONObject();
            return new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void saveAll(Context c, JSONObject all) {
        try {
            FileOutputStream fos = new FileOutputStream(vocabFile(c));
            fos.write(all.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {
        }
    }

    public static boolean has(Context c, String word) {
        return loadAll(c).has(key(word));
    }

    /** 加入生词本；已存在则更新释义 */
    public static void add(Context c, String word, String zh, String source) {
        try {
            JSONObject all = loadAll(c);
            JSONObject item = new JSONObject();
            item.put("w", word);
            item.put("zh", zh == null ? "" : zh);
            item.put("source", source == null ? "" : source);
            item.put("time", System.currentTimeMillis());
            all.put(key(word), item);
            saveAll(c, all);
        } catch (Exception ignored) {
        }
    }

    public static void remove(Context c, String word) {
        JSONObject all = loadAll(c);
        all.remove(key(word));
        saveAll(c, all);
    }

    /** 全部生词，新的在前 */
    public static List<JSONObject> list(Context c) {
        List<JSONObject> out = new ArrayList<>();
        JSONObject all = loadAll(c);
        Iterator<String> it = all.keys();
        while (it.hasNext()) {
            JSONObject o = all.optJSONObject(it.next());
            if (o != null) out.add(o);
        }
        java.util.Collections.sort(out, new java.util.Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                return Long.compare(b.optLong("time"), a.optLong("time"));
            }
        });
        return out;
    }

    private static String key(String word) {
        return word == null ? "" : word.trim().toLowerCase();
    }

    // ------------------------------------------------------------ 查词缓存

    private static File dictFile(Context c) {
        return new File(c.getFilesDir(), "dict.json");
    }

    private static JSONObject loadDict(Context c) {
        try {
            File f = dictFile(c);
            if (!f.exists()) return new JSONObject();
            return new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public static String cached(Context c, String word) {
        return loadDict(c).optString(key(word), "");
    }

    public static void cache(Context c, String word, String zh) {
        try {
            JSONObject d = loadDict(c);
            d.put(key(word), zh);
            FileOutputStream fos = new FileOutputStream(dictFile(c));
            fos.write(d.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {
        }
    }

    /** 整句翻译（缓存，同一句只翻一次） */
    public static String translateSentence(Context c, String en) throws Exception {
        String key = md5(en);
        JSONObject d = loadSentenceCache(c);
        String hit = d.optString(key, "");
        if (!hit.isEmpty()) return hit;

        String sys = "你是英语翻译。只输出 JSON，不要解释。";
        String user = "把下面这句英文翻译成自然、适合小学生理解的汉语，只输出 {\"zh\":\"译文\"}：\n" + en;
        JSONObject res = Api.chatJson(sys, user, 0.3);
        String zh = res.optString("zh", "").trim();
        if (zh.isEmpty()) throw new Exception("翻译失败");
        d.put(key, zh);
        FileOutputStream fos = new FileOutputStream(new File(c.getFilesDir(), "sent_zh.json"));
        fos.write(d.toString().getBytes("UTF-8"));
        fos.flush();
        fos.close();
        return zh;
    }

    private static JSONObject loadSentenceCache(Context c) {
        try {
            File f = new File(c.getFilesDir(), "sent_zh.json");
            if (!f.exists()) return new JSONObject();
            return new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static String md5(String s) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
            byte[] b = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    /**
     * 查一个词在句中的中文释义：先看生词本、再看本地缓存，最后才问模型。
     * 查到的结果会缓存下来，同一个词只查一次。
     */
    public static String translate(Context c, String word, String context) throws Exception {
        JSONObject all = loadAll(c);
        JSONObject item = all.optJSONObject(key(word));
        if (item != null && !item.optString("zh").isEmpty()) return item.optString("zh");

        String hit = cached(c, word);
        if (!hit.isEmpty()) return hit;

        String sys = "你是英语词典。只输出 JSON，不要解释。";
        String user = "单词：" + word + "\n"
                + (context == null || context.isEmpty() ? "" : "所在句子：" + context + "\n")
                + "请给出这个词在这个句子里的中文意思。\n"
                + "要求：1) zh 用 2-8 个汉字，必要时可用「；」分隔两个义项；"
                + "2) pos 用 n./v./adj./adv./prep./pron./num./conj. 之一；"
                + "3) 只输出 JSON：{\"zh\":\"中文\",\"pos\":\"词性\"}";
        JSONObject res = Api.chatJson(sys, user, 0.3);
        String zh = res.optString("zh", "").trim();
        String pos = res.optString("pos", "").trim();
        if (zh.isEmpty()) throw new Exception("查不到这个词");
        String val = pos.isEmpty() ? zh : pos + " " + zh;
        cache(c, word, val);
        return val;
    }
}
