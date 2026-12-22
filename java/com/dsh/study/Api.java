package com.dsh.study;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;

/**
 * MiniMax 开放平台客户端（OpenAI 兼容 + 图像 / 语音合成 / 语音识别）。
 * 纯 HttpURLConnection，无第三方依赖。
 */
public class Api {
    public static final String BASE = "https://api.minimax.cn/v1";
    public static final String MODEL_TEXT = "MiniMax-M3.1-Flash";
    /** 结构化/短任务用：比推理模型快 3 倍，输出更完整 */
    public static final String MODEL_FAST = "MiniMax-M2.7";
    public static final String MODEL_IMAGE = "image-01";
    public static final String MODEL_TTS = "speech-2.8-hd";
    public static final String MODEL_ASR = "asr-1.0";

    /** 朗读结果：音频 + 词级时间戳 */
    public static class Speech {
        public byte[] audio;
        public long lengthMs;
        public JSONArray words = new JSONArray(); // {w, b, e}
    }

    /** 当前服务商的 Key（每个服务商各自保存） */
    public static String key() {
        String per = Providers.keyOf(Providers.currentId());
        if (per != null && per.trim().length() > 10) return per.trim();
        // 兼容旧版本：之前只有一把 api_key
        return Pref.get("api_key", "");
    }

    public static boolean hasKey() {
        String k = key();
        return k != null && k.trim().length() > 10;
    }

    // ---------------------------------------------------------------- 基础

    private static String doPost(String url, String body, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(timeout);
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", "Bearer " + key());
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        byte[] b = body.getBytes("UTF-8");
        c.setFixedLengthStreamingMode(b.length);
        OutputStream os = c.getOutputStream();
        os.write(b);
        os.flush();
        os.close();
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = readAll(in);
        c.disconnect();
        if (code >= 400) throw new Exception("HTTP " + code + ": " + trim(text, 200));
        return text;
    }

    private static String doPostMultipart(String url, byte[] file, String filename,
                                          String fields, String extraHeader, int timeout) throws Exception {
        String boundary = "----DSHBoundary" + System.currentTimeMillis();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        StringBuilder sb = new StringBuilder();
        if (fields != null) {
            JSONObject o = new JSONObject(fields);
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                sb.append("--").append(boundary).append("\r\n");
                sb.append("Content-Disposition: form-data; name=\"").append(k).append("\"\r\n\r\n");
                sb.append(o.getString(k)).append("\r\n");
            }
        }
        bo.write(sb.toString().getBytes("UTF-8"));
        bo.write(("--" + boundary + "\r\n").getBytes("UTF-8"));
        bo.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n").getBytes("UTF-8"));
        bo.write("Content-Type: audio/mp4\r\n\r\n".getBytes("UTF-8"));
        bo.write(file);
        bo.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));

        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(timeout);
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", "Bearer " + key());
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        if (extraHeader != null) c.setRequestProperty("language", extraHeader);
        byte[] b = bo.toByteArray();
        c.setFixedLengthStreamingMode(b.length);
        OutputStream os = c.getOutputStream();
        os.write(b);
        os.flush();
        os.close();
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = readAll(in);
        c.disconnect();
        if (code >= 400) throw new Exception("HTTP " + code + ": " + trim(text, 200));
        return text;
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), Charset.forName("UTF-8"));
    }

    private static String trim(String s, int n) {
        if (s == null) return "";
        s = s.replace("\n", " ");
        return s.length() > n ? s.substring(0, n) + "…" : s;
    }

    private static void checkBaseResp(JSONObject root) throws Exception {
        if (root.has("base_resp")) {
            JSONObject br = root.getJSONObject("base_resp");
            int code = br.optInt("status_code", 0);
            if (code != 0) throw new Exception("MiniMax 错误 " + code + ": " + br.optString("status_msg"));
        }
    }

    // ---------------------------------------------------------------- 文本

    /**
     * 文本生成，要求模型输出 JSON。
     * @return 解析好的 JSON
     */
    public static JSONObject chatJson(String system, String user) throws Exception {
        return chatJson(system, user, 0.8);
    }

    public static JSONObject chatJson(String system, String user, double temperature) throws Exception {
        return chatJson(system, user, temperature, 4000);
    }

    public static JSONObject chatJson(String system, String user, double temperature,
                                      int maxTokens) throws Exception {
        return chatJson(system, user, temperature, maxTokens,
                Providers.current().defaultTextModel());
    }

    public static JSONObject chatJson(String system, String user, double temperature,
                                      int maxTokens, String model) throws Exception {
        return Providers.current().chatJson(system, user, temperature, maxTokens, model);
    }

    /** 原样发一个请求体，返回完整响应（给工具调用用） */
    public static JSONObject rawChat(JSONObject body) throws Exception {
        return Providers.current().rawChat(body);
    }

    /** 剥掉 <think>…</think>（含未闭合的情况） */
    public static String stripThink(String s) {
        if (s == null) return "";
        String out = s.replaceAll("(?s)<think>.*?</think>", "");
        int i = out.indexOf("<think>");
        if (i >= 0) out = out.substring(0, i);          // 只有开头没有结尾
        return out.trim();
    }

    /**
     * 模型输出被 max_tokens 截断时末尾会缺 ] 或 }。
     * 按括号栈补齐再试一次；补不好返回 null。
     */
    public static JSONObject repairJson(String src) {
        if (src == null || src.isEmpty()) return null;
        StringBuilder sb = new StringBuilder(src.trim());
        int cut = sb.lastIndexOf(",");
        if (cut > 0 && sb.length() - cut < 80) sb.setLength(cut);
        java.util.ArrayDeque<Character> stack = new java.util.ArrayDeque<>();
        boolean inStr = false, esc = false;
        for (int i = 0; i < sb.length(); i++) {
            char ch = sb.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (ch == '\\') esc = true;
                else if (ch == '"') inStr = false;
                continue;
            }
            if (ch == '"') inStr = true;
            else if (ch == '{' || ch == '[') stack.push(ch);
            else if ((ch == '}' || ch == ']') && !stack.isEmpty()) stack.pop();
        }
        if (inStr) sb.append('"');
        while (!stack.isEmpty()) {
            sb.append(stack.pop() == '{' ? '}' : ']');
        }
        try {
            return new JSONObject(sb.toString());
        } catch (Exception e) {
            return null;
        }
    }

    /** 普通文本（不限格式） */
    /** 读图：把一张 JPEG 丢给模型，要求返回 JSON */
    public static JSONObject visionJson(byte[] jpeg, String instruction) throws Exception {
        return Providers.current().visionJson(jpeg, instruction);
    }

    /** 普通文本（不限格式） */
    public static String chatText(String system, String user) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", Providers.current().defaultTextModel());
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", system));
        msgs.put(new JSONObject().put("role", "user").put("content", user));
        body.put("messages", msgs);
        body.put("max_tokens", 2000);
        JSONObject root = Providers.current().rawChat(body);
        JSONArray ch = root.optJSONArray("choices");
        if (ch == null || ch.length() == 0) return "";
        return ch.getJSONObject(0).getJSONObject("message").optString("content", "");
    }

    // ---------------------------------------------------------------- 图像

    /** 文生图，返回图片 URL */
    public static String image(String prompt, String aspect) throws Exception {
        JSONObject o = Providers.current().image(prompt, aspect);
        return o.optString("url", "");
    }

    // ---------------------------------------------------------------- 语音合成

    /** 文本转语音：返回音频字节 + 词级时间戳 */
    public static Speech tts(String text, String voiceId, float speed) throws Exception {
        return Providers.current().tts(text, voiceId, speed);
    }

    // ---------------------------------------------------------------- 语音识别

    /**
     * 语音识别，返回 {text, duration, segments:[{start,end,text}]}
     */
    public static JSONObject asr(byte[] audio, String lang) throws Exception {
        return Providers.current().asr(audio, lang);
    }

    // ---------------------------------------------------------------- 下载

    public static byte[] downloadBytes(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(120000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0");
        c.setRequestProperty("Referer", "https://basic.smartedu.cn/");
        int code = c.getResponseCode();
        if (code >= 400) {
            c.disconnect();
            throw new Exception("下载失败 HTTP " + code);
        }
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        c.disconnect();
        return bo.toByteArray();
    }

    public static String downloadString(String url) throws Exception {
        return new String(downloadBytes(url), Charset.forName("UTF-8"));
    }

    public static File downloadTo(String url, File out) throws Exception {
        byte[] b = downloadBytes(url);
        File parent = out.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        FileOutputStream fos = new FileOutputStream(out);
        fos.write(b);
        fos.flush();
        fos.close();
        return out;
    }

    // ---------------------------------------------------------------- 工具

    public static byte[] hexToBytes(String hex) {
        int len = hex.length() / 2;
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    /**
     * 把「归一化文本」的字符下标映射回原文下标。
     * 归一化文本是原文的子序列（去掉了换行、引号之类），逐字符对齐即可。
     */
    private static int[] buildCharMap(String orig, String norm) {
        int[] map = new int[norm.length() + 1];
        int j = 0;
        for (int i = 0; i < norm.length(); i++) {
            char c = norm.charAt(i);
            while (j < orig.length() && orig.charAt(j) != c) j++;
            map[i] = Math.min(j, Math.max(0, orig.length() - 1));
            if (j < orig.length()) j++;
        }
        map[norm.length()] = orig.length();
        return map;
    }

    private static int normToOrig(int[] map, int idx) {
        if (map.length == 0) return 0;
        if (idx < 0) return 0;
        if (idx >= map.length) return map[map.length - 1];
        return map[idx];
    }

    /** 只留字母和数字并转小写，用于字幕 token 与原文单词的比对 */
    private static String lettersOnly(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c) || Character.isDigit(c)) b.append(Character.toLowerCase(c));
        }
        return b.toString();
    }
}
