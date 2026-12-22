package com.dsh.study;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 备课记录：把每次教案生成的过程（每轮工具调用、图片生成、错误）落盘，
 * 一个 run 一个 jsonl 文件，方便出问题时回看。
 */
public class LessonLog {

    static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss");

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "lesson_runs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 开始一次备课，返回 run id */
    public static synchronized String begin(Context c, String slug, String unitTitle) {
        String id = String.valueOf(System.currentTimeMillis());
        try {
            JSONObject head = new JSONObject();
            head.put("kind", "begin");
            head.put("t", System.currentTimeMillis());
            head.put("book", slug);
            head.put("unit", unitTitle);
            append(c, id, head);
        } catch (Exception ignored) {
        }
        return id;
    }

    /** 记一条事件 */
    public static synchronized void event(Context c, String id, JSONObject e) {
        if (id == null) return;
        try {
            if (!e.has("t")) e.put("t", System.currentTimeMillis());
            append(c, id, e);
        } catch (Exception ignored) {
        }
    }

    /** 工具调用 */
    public static void tool(Context c, String id, String name, String arg, boolean ok,
                            long ms, String err) {
        try {
            JSONObject e = new JSONObject();
            e.put("kind", "tool");
            e.put("name", name);
            e.put("arg", arg == null ? "" : arg);
            e.put("ok", ok);
            e.put("ms", ms);
            if (err != null && !err.isEmpty()) e.put("err", err);
            event(c, id, e);
        } catch (Exception ignored) {
        }
    }

    /** 图片生成 */
    public static void image(Context c, String id, String word, String sentence,
                             boolean ok, long ms, String err) {
        try {
            JSONObject e = new JSONObject();
            e.put("kind", "image");
            e.put("word", word);
            e.put("sentence", sentence == null ? "" : sentence);
            e.put("ok", ok);
            e.put("ms", ms);
            if (err != null && !err.isEmpty()) e.put("err", err);
            event(c, id, e);
        } catch (Exception ignored) {
        }
    }

    /** 结束 */
    public static void finish(Context c, String id, boolean ok, int steps, String err) {
        try {
            JSONObject e = new JSONObject();
            e.put("kind", "end");
            e.put("ok", ok);
            e.put("steps", steps);
            if (err != null && !err.isEmpty()) e.put("err", err);
            event(c, id, e);
        } catch (Exception ignored) {
        }
    }

    private static void append(Context c, String id, JSONObject e) {
        try {
            FileOutputStream fos = new FileOutputStream(new File(dir(c), id + ".jsonl"), true);
            fos.write((e.toString() + "\n").getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {
        }
    }

    /** 一次备课的全部事件 */
    public static List<JSONObject> events(Context c, String id) {
        List<JSONObject> out = new ArrayList<>();
        File f = new File(dir(c), id + ".jsonl");
        if (!f.exists()) return out;
        try {
            BufferedReader r = new BufferedReader(new FileReader(f));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                try {
                    out.add(new JSONObject(line));
                } catch (Exception ignored) {
                }
            }
            r.close();
        } catch (Exception ignored) {
        }
        return out;
    }

    /** 所有 run id，新的在前 */
    public static List<String> runs(Context c) {
        List<String> out = new ArrayList<>();
        File[] fs = dir(c).listFiles();
        if (fs == null) return out;
        Arrays.sort(fs, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return b.getName().compareTo(a.getName());
            }
        });
        for (File f : fs) {
            String n = f.getName();
            if (n.endsWith(".jsonl")) out.add(n.substring(0, n.length() - 6));
        }
        return out;
    }

    public static String fmt(long t) {
        try {
            return LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(t),
                    java.time.ZoneId.systemDefault()).format(TS);
        } catch (Exception e) {
            return "";
        }
    }

    public static void clear(Context c) {
        File[] fs = dir(c).listFiles();
        if (fs == null) return;
        for (File f : fs) f.delete();
    }
}
