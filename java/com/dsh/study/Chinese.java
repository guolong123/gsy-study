package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 语文内容：古诗、古文、课文。
 * 每篇一个 json，存在 filesDir/chinese/<id>.json
 *
 * 结构：
 * {"id","title","author","dynasty","type":"poem|prose|text",
 *  "lines":[{"text":"床前明月光","pinyin":"chuáng qián míng yuè guāng"}],
 *  "translation":"...","notes":[{"word":"疑","meaning":"好像"}],
 *  "background":{"prompt":"...","image":"本地路径"},
 *  "created":...}
 */
public class Chinese {

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "chinese");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static String save(Context c, JSONObject text) {
        try {
            String id = text.optString("id", "");
            if (id.isEmpty()) {
                id = String.valueOf(System.currentTimeMillis());
                text.put("id", id);
            }
            if (!text.has("created")) text.put("created", System.currentTimeMillis());
            java.io.FileOutputStream fos = new java.io.FileOutputStream(
                    new File(dir(c), id + ".json"));
            fos.write(text.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
            return id;
        } catch (Exception e) {
            return null;
        }
    }

    public static JSONObject load(Context c, String id) {
        try {
            File f = new File(dir(c), id + ".json");
            if (!f.exists()) return null;
            return new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
        } catch (Exception e) {
            return null;
        }
    }

    public static void delete(Context c, String id) {
        try {
            new File(dir(c), id + ".json").delete();
        } catch (Exception ignored) {
        }
    }

    public static List<JSONObject> list(Context c) {
        List<JSONObject> out = new ArrayList<>();
        File[] fs = dir(c).listFiles();
        if (fs == null) return out;
        Arrays.sort(fs, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        for (File f : fs) {
            if (!f.getName().endsWith(".json")) continue;
            try {
                out.add(new JSONObject(new String(
                        java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8")));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** 正文（不带拼音），朗读用 */
    public static String plainText(JSONObject t) {
        StringBuilder sb = new StringBuilder();
        JSONArray lines = t.optJSONArray("lines");
        for (int i = 0; lines != null && i < lines.length(); i++) {
            JSONObject l = lines.optJSONObject(i);
            if (l == null) continue;
            if (sb.length() > 0) sb.append("，");
            sb.append(l.optString("text", ""));
        }
        return sb.toString();
    }

    /** 类型名 */
    public static String typeName(String type) {
        switch (type) {
            case "poem": return "古诗";
            case "ci":   return "词";
            case "prose":return "古文";
            default:     return "课文";
        }
    }
}
