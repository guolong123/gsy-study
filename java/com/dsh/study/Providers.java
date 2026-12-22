package com.dsh.study;

import android.content.Context;

/**
 * 服务商注册表与当前选择。
 *
 * 配置项：
 *   provider         当前服务商 id（minimax / openai）
 *   api_key          当前服务商的 Key
 *   openai_base      兼容接口的 Base URL
 *   openai_model     兼容接口的模型名
 *
 * 每个服务商各自保存 key，切换不会互相覆盖。
 */
public class Providers {

    public static final String MINIMAX = "minimax";
    public static final String DASHSCOPE = "dashscope";

    public static String currentId() {
        return Pref.get("provider", MINIMAX);
    }

    public static void setCurrent(String id) {
        Pref.set("provider", id);
    }

    /** 当前服务商实例 */
    public static Provider current() {
        if (DASHSCOPE.equals(currentId())) return new DashScopeProvider();
        return new MiniMaxProvider();
    }

    /** 可选的服务商列表：[id, 名称, 说明] */
    public static String[][] options() {
        return new String[][]{
                {MINIMAX, "MiniMax", "文本 · 读图 · 生图 · 语音"},
                {DASHSCOPE, "阿里百炼", "文本 · 读图 · 生图 · 语音"}};
    }

    /** 配图并发数：两家都支持并发，但别太高以免触发限流 */
    public static int imageConcurrency() {
        return 3;
    }

    /** 是否支持语音（TTS/ASR） */
    public static boolean hasVoice() {
        return true;   // 两家都支持
    }

    /** 是否支持生图 */
    public static boolean hasImage() {
        return true;   // 两家都支持
    }

    /** 该服务商的 Key 存储键（各自独立） */
    public static String keyName(String providerId) {
        return "key_" + providerId;
    }

    public static String keyOf(String providerId) {
        return Pref.get(keyName(providerId), "");
    }

    public static void setKey(String providerId, String key) {
        Pref.set(keyName(providerId), key == null ? "" : key.trim());
    }
}
