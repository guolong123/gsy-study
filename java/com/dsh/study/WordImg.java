package com.dsh.study;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;

/** 单词配图：统一缓存位置，生成和读取分开 */
public class WordImg {

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "wordimg");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 版本后缀：改了提示词或尺寸时递增，旧图自动失效 */
    static final String VER = "v6";

    public static File file(Context c, String word) {
        return file(c, word, "");
    }

    /** 图和句子绑定：同一词配不同句子就是不同的图 */
    public static File file(Context c, String word, String sentence) {
        String key = word.toLowerCase() + "|" + (sentence == null ? "" : sentence.trim().toLowerCase());
        return new File(dir(c), Integer.toHexString(key.hashCode()) + "-" + VER + ".jpg");
    }

    public static boolean ready(Context c, String word) {
        return ready(c, word, "");
    }

    public static boolean ready(Context c, String word, String sentence) {
        File f = file(c, word, sentence);
        return f.exists() && f.length() > 1000;
    }

    public static Bitmap read(Context c, String word) {
        return read(c, word, "");
    }

    public static Bitmap read(Context c, String word, String sentence) {
        File f = file(c, word, sentence);
        if (!f.exists() || f.length() < 1000) return null;
        return BitmapFactory.decodeFile(f.getAbsolutePath());
    }

    /** 为教学卡片生成配图的提示词 */
    static String promptFor(String word, String zh) {
        return promptFor(word, zh, "");
    }

    static String promptFor(String word, String zh, String sentence) {
        String hint = (zh == null || zh.isEmpty()) ? ""
                : " (Chinese meaning: " + zh + ")";
        String scene = (sentence == null || sentence.trim().isEmpty()) ? ""
                : " The picture must illustrate this exact sentence: \"" + sentence.trim() + "\". "
                + "Draw the scene described by the sentence, and make \"" + word + "\" obvious in it.";
        return "Educational flashcard illustration for the English word \"" + word + "\"" + hint + "." + scene
                + " "
                + "One single clear centered subject, easy for a child to recognize. "
                + "Flat vector cartoon style, friendly bright colors, plain solid light background, "
                + "whole subject fully visible with margin, no text, no letters, no words.";
    }

    /** 生成一张并落盘；已有就直接返回 */
    public static File ensure(Context c, String word) throws Exception {
        return ensure(c, word, "", "");
    }

    public static File ensure(Context c, String word, String zh) throws Exception {
        return ensure(c, word, zh, "");
    }

    /**
     * 生成一张配图并落盘。
     * sentence 是这一步的跟读句——图和句子必须表达同一件事，
     * 否则会出现「white 的图是白色色块、句子却讲雪」这种错位。
     */
    public static File ensure(Context c, String word, String zh, String sentence) throws Exception {
        File f = file(c, word, sentence);
        if (f.exists() && f.length() > 1000) return f;
        String url = Api.image(promptFor(word, zh, sentence), "1:1");
        Api.downloadTo(url, f);
        if (!f.exists() || f.length() < 1000) throw new Exception("图片下载失败");
        return f;
    }
}
