package com.dsh.study;

import org.json.JSONObject;

import java.util.Random;

/**
 * 口算出题器。口算题用本地算法生成——比让模型出题快几个数量级，
 * 而且不会出错、不花钱、可以无限出。
 */
public class MathGen {

    public static final String EASY = "easy";     // 10 以内加减
    public static final String NORMAL = "normal"; // 20 以内加减
    public static final String HARD = "hard";     // 100 以内加减 + 表内乘除

    public static String levelName(String lv) {
        switch (lv) {
            case EASY:   return "10 以内";
            case NORMAL: return "20 以内";
            case HARD:   return "100 以内 + 乘除";
            default:     return lv;
        }
    }

    /** 出一道题：{a, b, op, answer, text} */
    public static JSONObject make(String level, Random r) throws Exception {
        JSONObject o = new JSONObject();
        int a, b, ans;
        String op;

        if (EASY.equals(level)) {
            if (r.nextBoolean()) {
                a = 1 + r.nextInt(9);
                b = 1 + r.nextInt(Math.max(1, 10 - a));
                op = "+";
                ans = a + b;
            } else {
                a = 2 + r.nextInt(9);
                b = 1 + r.nextInt(a - 1);
                op = "-";
                ans = a - b;
            }
        } else if (NORMAL.equals(level)) {
            int kind = r.nextInt(3);
            if (kind == 0) {
                a = 2 + r.nextInt(18);
                b = 1 + r.nextInt(20 - a);
                op = "+";
                ans = a + b;
            } else if (kind == 1) {
                a = 3 + r.nextInt(18);
                b = 1 + r.nextInt(a - 1);
                op = "-";
                ans = a - b;
            } else {
                // 三个数连加，如 3 + 5 + 2
                a = 1 + r.nextInt(8);
                b = 1 + r.nextInt(8);
                int c = 1 + r.nextInt(8);
                o.put("a", a);
                o.put("b", b);
                o.put("c", c);
                o.put("op", "+");
                o.put("answer", a + b + c);
                o.put("text", a + " + " + b + " + " + c + " = ?");
                return o;
            }
        } else {
            int kind = r.nextInt(4);
            if (kind == 0) {
                a = 10 + r.nextInt(80);
                b = 1 + r.nextInt(100 - a);
                op = "+";
                ans = a + b;
            } else if (kind == 1) {
                a = 20 + r.nextInt(80);
                b = 1 + r.nextInt(a - 1);
                op = "-";
                ans = a - b;
            } else if (kind == 2) {
                a = 2 + r.nextInt(8);
                b = 2 + r.nextInt(8);
                op = "×";
                ans = a * b;
            } else {
                b = 2 + r.nextInt(8);
                ans = 2 + r.nextInt(8);
                a = b * ans;
                op = "÷";
            }
        }

        o.put("a", a);
        o.put("b", b);
        o.put("op", op);
        o.put("answer", ans);
        o.put("text", a + " " + op + " " + b + " = ?");
        return o;
    }

    /** 一批题（不重复） */
    public static java.util.List<JSONObject> batch(String level, int count, Random r) {
        java.util.List<JSONObject> out = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        int guard = 0;
        while (out.size() < count && guard++ < count * 30) {
            try {
                JSONObject q = make(level, r);
                if (seen.add(q.optString("text"))) out.add(q);
            } catch (Exception ignored) {
            }
        }
        return out;
    }
}
