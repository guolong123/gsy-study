package com.dsh.study;

import android.content.Context;
import android.content.SharedPreferences;

/** 轻量偏好存储 */
public class Pref {
    private static SharedPreferences sp;

    public static void init(Context c) {
        if (sp == null) sp = c.getSharedPreferences("study", Context.MODE_PRIVATE);
    }

    public static String get(String k, String d) {
        return sp == null ? d : sp.getString(k, d);
    }

    public static void set(String k, String v) {
        if (sp != null) sp.edit().putString(k, v).apply();
    }

    public static int getInt(String k, int d) {
        return sp == null ? d : sp.getInt(k, d);
    }

    public static void setInt(String k, int v) {
        if (sp != null) sp.edit().putInt(k, v).apply();
    }

    public static long getLong(String k, long d) {
        return sp == null ? d : sp.getLong(k, d);
    }

    public static void setLong(String k, long v) {
        if (sp != null) sp.edit().putLong(k, v).apply();
    }

    public static boolean getBool(String k, boolean d) {
        return sp == null ? d : sp.getBoolean(k, d);
    }

    public static void setBool(String k, boolean v) {
        if (sp != null) sp.edit().putBoolean(k, v).apply();
    }

    public static float getFloat(String k, float d) {
        return sp == null ? d : sp.getFloat(k, d);
    }

    /** 清掉以某前缀开头的所有键（用于按科目清空进度） */
    public static void clearPrefix(String prefix) {
        if (sp == null) return;
        android.content.SharedPreferences.Editor e = sp.edit();
        for (String k : sp.getAll().keySet()) {
            if (k.startsWith(prefix)) e.remove(k);
        }
        e.apply();
    }

    public static void setFloat(String k, float v) {
        if (sp != null) sp.edit().putFloat(k, v).apply();
    }
}
