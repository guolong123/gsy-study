package com.dsh.study;

import android.content.Context;

/**
 * 朗读音色与语速。这两项是**科目设置**（英语和语文的音色不是一回事），
 * 所以读取时都带科目前缀；默认值由科目决定。
 */
public class Voice {

    public static final String[] EN = {
            "English_Graceful_Lady", "English_Insightful_Speaker", "English_radiant_girl",
            "English_Persuasive_Man", "English_Lucky_Robot"};

    public static final String[] EN_LABEL = {
            "Graceful Lady · 温柔女声", "Insightful Speaker · 沉稳男声",
            "Radiant Girl · 活泼女孩", "Persuasive Man · 磁性男声", "Lucky Robot · 机器人"};

    /** 语文（古诗文朗诵）用的音色 */
    public static final String[] ZH = {
            "Chinese (Mandarin)_Gentleman",
            "Chinese (Mandarin)_Warm_Girl",
            "audiobook_male_1",
            "audiobook_female_1",
            "presenter_male",
            "presenter_female"};

    public static final String[] ZH_LABEL = {
            "沉稳男声 · 适合古文", "温柔女声 · 适合童诗",
            "有声书 · 男", "有声书 · 女",
            "播音 · 男", "播音 · 女"};

    /** 当前是不是语文 */
    public static boolean isZh() {
        return "zh.".equals(Keys.prefix);
    }

    /** 当前服务商给的可选音色；为空时用内置列表 */
    private static String[][] fromProvider() {
        try {
            // MiniMax 的 provider 音色列表是英文音色，语文要用内置的中文音色
            if (isZh() && Providers.MINIMAX.equals(Providers.currentId())) return null;
            String[][] v = Providers.current().voices();
            return v.length == 0 ? null : v;
        } catch (Exception e) {
            return null;
        }
    }

    /** 当前科目的音色列表 */
    public static String[] list() {
        String[][] p = fromProvider();
        if (p != null) {
            String[] out = new String[p.length];
            for (int i = 0; i < p.length; i++) out[i] = p[i][0];
            return out;
        }
        return isZh() ? ZH : EN;
    }

    public static String[] labels() {
        String[][] p = fromProvider();
        if (p != null) {
            String[] out = new String[p.length];
            for (int i = 0; i < p.length; i++) out[i] = p[i][1];
            return out;
        }
        return isZh() ? ZH_LABEL : EN_LABEL;
    }

    /** 当前服务商是否支持语音（不支持时朗读按钮应隐藏/提示） */
    public static boolean available() {
        return Providers.hasVoice();
    }

    /** 音色键按服务商分开存：百炼的音色 id 切回 MiniMax 后无效 */
    private static String voiceKey() {
        return Keys.voice() + "_" + Providers.currentId();
    }

    public static String current(Context c) {
        String id = Pref.get(voiceKey(), "");
        // 兼容旧版本：之前只有一把 Keys.voice()
        if (id == null || id.trim().isEmpty()) {
            id = Pref.get(Keys.voice(), "");
        }
        String[] all = list();
        // 存的音色不属于当前服务商（比如从百炼切回 MiniMax）→ 用默认音色
        for (String v : all) {
            if (v.equals(id)) return id;
        }
        return all.length > 0 ? all[0] : (isZh() ? ZH[0] : EN[0]);
    }

    public static void set(Context c, String id) {
        Pref.set(voiceKey(), id);
    }

    public static int index(Context c) {
        String cur = current(c);
        String[] all = list();
        for (int i = 0; i < all.length; i++) if (all[i].equals(cur)) return i;
        return 0;
    }

    public static float speed() {
        return Pref.getFloat(Keys.speed(), 1.0f);
    }

    public static void setSpeed(float v) {
        Pref.setFloat(Keys.speed(), v);
    }
}
