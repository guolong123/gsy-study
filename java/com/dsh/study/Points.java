package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 全局积分：不分科目，英语、数学、语文都往这里加。
 * 每条记录：日期 / 科目 / 类型 / 分值 / 说明。
 */
public class Points {

    static File file(Context c) {
        return new File(c.getFilesDir(), "points.json");
    }

    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date());
    }

    static JSONObject load(Context c) {
        try {
            File f = file(c);
            if (!f.exists()) {
                JSONObject o = new JSONObject();
                o.put("total", 0);
                o.put("history", new JSONArray());
                return o;
            }
            return new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
        } catch (Exception e) {
            JSONObject o = new JSONObject();
            try {
                o.put("total", 0);
                o.put("history", new JSONArray());
            } catch (Exception ignored) {
            }
            return o;
        }
    }

    static void save(Context c, JSONObject o) {
        try {
            java.io.FileOutputStream fos = new java.io.FileOutputStream(file(c));
            fos.write(o.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {
        }
    }

    /** 总分 */
    public static int total(Context c) {
        return load(c).optInt("total", 0);
    }

    /** 今天某个任务是否已经拿过分（同一天同科目同类型只算一次） */
    public static boolean earnedToday(Context c, String subject, String kind) {
        JSONObject o = load(c);
        JSONArray h = o.optJSONArray("history");
        String d = today();
        for (int i = 0; h != null && i < h.length(); i++) {
            JSONObject r = h.optJSONObject(i);
            if (r == null) continue;
            if (d.equals(r.optString("date"))
                    && subject.equals(r.optString("subject"))
                    && kind.equals(r.optString("kind"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 加分。已经拿过就返回 -1（没加）。
     * @return 新的总分，或 -1 表示今天这项已完成过
     */
    public static int add(Context c, String subject, String kind, int points, String label) {
        if (earnedToday(c, subject, kind)) return -1;
        JSONObject o = load(c);
        try {
            JSONArray h = o.optJSONArray("history");
            if (h == null) h = new JSONArray();
            JSONObject r = new JSONObject();
            r.put("date", today());
            r.put("subject", subject);
            r.put("kind", kind);
            r.put("points", points);
            r.put("label", label);
            r.put("at", System.currentTimeMillis());
            h.put(r);

            // 只保留最近 500 条
            JSONArray trimmed = new JSONArray();
            int from = Math.max(0, h.length() - 500);
            for (int i = from; i < h.length(); i++) trimmed.put(h.opt(i));

            int total = o.optInt("total", 0) + points;
            o.put("total", total);
            o.put("history", trimmed);
            save(c, o);
            return total;
        } catch (Exception e) {
            return -1;
        }
    }

    /** 今天获得多少分（不含消费） */
    public static int todayPoints(Context c) {
        JSONObject o = load(c);
        JSONArray h = o.optJSONArray("history");
        String d = today();
        int sum = 0;
        for (int i = 0; h != null && i < h.length(); i++) {
            JSONObject r = h.optJSONObject(i);
            if (r != null && d.equals(r.optString("date"))) {
                int p = r.optInt("points", 0);
                if (p > 0) sum += p;
            }
        }
        return sum;
    }

    /** 今天消费了多少分（正数） */
    public static int todaySpent(Context c) {
        JSONObject o = load(c);
        JSONArray h = o.optJSONArray("history");
        String d = today();
        int sum = 0;
        for (int i = 0; h != null && i < h.length(); i++) {
            JSONObject r = h.optJSONObject(i);
            if (r != null && d.equals(r.optString("date"))) {
                int p = r.optInt("points", 0);
                if (p < 0) sum += -p;
            }
        }
        return sum;
    }

    /**
     * 消费积分：输入消费项目，扣掉对应分数。
     * 积分不够或参数不合法返回 -1。
     * @return 扣完后的总分，或 -1
     */
    public static int spend(Context c, String item, int points) {
        if (item == null || item.trim().isEmpty()) return -1;
        if (points <= 0) return -1;
        JSONObject o = load(c);
        int total = o.optInt("total", 0);
        if (total < points) return -1;
        try {
            JSONArray h = o.optJSONArray("history");
            if (h == null) h = new JSONArray();
            JSONObject r = new JSONObject();
            r.put("date", today());
            r.put("subject", "spend");
            r.put("kind", "spend");
            r.put("points", -points);
            r.put("label", item.trim());
            r.put("at", System.currentTimeMillis());
            h.put(r);

            JSONArray trimmed = new JSONArray();
            int from = Math.max(0, h.length() - 500);
            for (int i = from; i < h.length(); i++) trimmed.put(h.opt(i));

            int now = total - points;
            o.put("total", now);
            o.put("history", trimmed);
            save(c, o);
            return now;
        } catch (Exception e) {
            return -1;
        }
    }

    /** 全部积分记录（最新在前） */
    public static List<JSONObject> records(Context c) {
        List<JSONObject> out = new ArrayList<>();
        JSONObject o = load(c);
        JSONArray h = o.optJSONArray("history");
        for (int i = h == null ? -1 : h.length() - 1; i >= 0; i--) {
            JSONObject r = h.optJSONObject(i);
            if (r != null) out.add(r);
        }
        return out;
    }

    /** 记录是否消费 */
    public static boolean isSpend(JSONObject r) {
        return r != null && r.optInt("points", 0) < 0;
    }

    /** 今天已完成的记录 */
    public static List<JSONObject> todayList(Context c) {
        List<JSONObject> out = new ArrayList<>();
        JSONObject o = load(c);
        JSONArray h = o.optJSONArray("history");
        String d = today();
        for (int i = 0; h != null && i < h.length(); i++) {
            JSONObject r = h.optJSONObject(i);
            if (r != null && d.equals(r.optString("date"))) out.add(r);
        }
        return out;
    }

    /** 连续打卡天数（从今天往前数，只要当天有记录就算） */
    public static int streak(Context c) {
        JSONObject o = load(c);
        JSONArray h = o.optJSONArray("history");
        if (h == null || h.length() == 0) return 0;
        java.util.Set<String> days = new java.util.HashSet<>();
        for (int i = 0; i < h.length(); i++) {
            JSONObject r = h.optJSONObject(i);
            if (r != null && r.optInt("points", 0) > 0) days.add(r.optString("date"));
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int n = 0;
        for (int i = 0; i < 400; i++) {
            String d = fmt.format(cal.getTime());
            if (days.contains(d)) {
                n++;
                cal.add(java.util.Calendar.DAY_OF_MONTH, -1);
            } else {
                // 今天还没打卡不算断，从昨天开始数
                if (i == 0) {
                    cal.add(java.util.Calendar.DAY_OF_MONTH, -1);
                    continue;
                }
                break;
            }
        }
        return n;
    }

    public static void clear(Context c) {
        try {
            file(c).delete();
        } catch (Exception ignored) {
        }
    }
}
