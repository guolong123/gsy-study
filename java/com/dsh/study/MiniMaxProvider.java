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
 * MiniMax 服务商：文本 / 图片 / TTS / ASR 全能力。
 */
public class MiniMaxProvider extends Provider {

    public static final String BASE = "https://api.minimax.cn/v1";
    public static final String MODEL_TEXT = "MiniMax-M3.1-Flash";
    public static final String MODEL_FAST = "MiniMax-M2.7";
    public static final String MODEL_IMAGE = "image-01";
    public static final String MODEL_TTS = "speech-2.8-hd";
    public static final String MODEL_ASR = "asr-1.0";

    @Override
    public String id() {
        return Providers.MINIMAX;
    }

    @Override
    public String label() {
        return "MiniMax";
    }

    @Override
    public String defaultTextModel() {
        return pick("text", MODEL_TEXT);
    }

    @Override
    public String[] textModels() {
        return new String[]{MODEL_TEXT, MODEL_FAST};
    }

    @Override
    public String visionModel() {
        return MODEL_TEXT;
    }

    @Override
    public String imageModel() {
        return MODEL_IMAGE;
    }

    @Override
    public String ttsModel() {
        return MODEL_TTS;
    }

    @Override
    public String asrModel() {
        return MODEL_ASR;
    }

    @Override
    public JSONObject chatJson(String system, String user, double temperature,
                               int maxTokens, String model) throws Exception {
        String m = model == null || model.isEmpty() ? defaultTextModel() : model;
        JSONObject body = chatBody(m, system, user, temperature, maxTokens);
        // 推理模型默认档位是 max，结构化任务不需要那么深
        if (MODEL_TEXT.equals(m)) body.put("reasoning_effort", "low");

        String content = "";
        for (int i = 0; i < 2; i++) {
            JSONObject root = rawChat(body);
            content = contentOf(root);
            if (!content.isEmpty()) break;
            Thread.sleep(700);
        }
        if (content.isEmpty()) throw new Exception("模型返回空内容");
        return parseJson(content);
    }

    @Override
    public JSONObject rawChat(JSONObject body) throws Exception {
        String raw = doPost(BASE + "/chat/completions", body.toString(), 180000);
        JSONObject root = new JSONObject(raw);
        checkError(root);
        return root;
    }

    @Override
    public JSONObject visionJson(byte[] jpeg, String instruction) throws Exception {
        String b64 = android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP);
        JSONArray content = new JSONArray();
        content.put(new JSONObject().put("type", "text").put("text", instruction));
        content.put(new JSONObject().put("type", "image_url")
                .put("image_url", new JSONObject()
                        .put("url", "data:image/jpeg;base64," + b64)));

        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system")
                .put("content", "你是教材识别助手，严格只输出 JSON。"));
        msgs.put(new JSONObject().put("role", "user").put("content", content));

        JSONObject body = new JSONObject();
        body.put("model", visionModel());
        body.put("messages", msgs);
        body.put("response_format", new JSONObject().put("type", "json_object"));
        body.put("temperature", 0.2);
        body.put("max_tokens", 8000);

        JSONObject root = rawChat(body);
        return parseJson(contentOf(root));
    }

    @Override
    public JSONObject image(String prompt, String aspect) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", imageModel());
        body.put("prompt", prompt);
        body.put("aspect_ratio", aspect == null ? "16:9" : aspect);
        body.put("response_format", "url");
        body.put("n", 1);
        String raw = doPost(BASE + "/image_generation", body.toString(), 240000);
        JSONObject root = new JSONObject(raw);
        checkError(root);
        JSONArray urls = root.optJSONObject("data") == null ? null
                : root.getJSONObject("data").optJSONArray("image_urls");
        if (urls == null || urls.length() == 0) throw new Exception("没有返回图片");
        return new JSONObject().put("url", urls.getString(0));
    }

    @Override
    public Api.Speech tts(String text, String voiceId, float speed) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", ttsModel());
        body.put("text", text);
        body.put("stream", false);

        JSONObject vc = new JSONObject();
        vc.put("voice_id", voiceId);
        vc.put("speed", speed);
        vc.put("vol", 1.0);
        vc.put("pitch", 0);
        body.put("voice_setting", vc);

        JSONObject ac = new JSONObject();
        ac.put("format", "mp3");
        ac.put("sample_rate", 32000);
        body.put("audio_setting", ac);

        String raw = doPost(BASE + "/t2a_v2", body.toString(), 240000);
        JSONObject root = new JSONObject(raw);
        checkError(root);

        JSONObject data = root.optJSONObject("data");
        String hex = data == null ? "" : data.optString("audio", "");
        if (hex.isEmpty()) throw new Exception("没有音频");

        Api.Speech sp = new Api.Speech();
        sp.audio = hexToBytes(hex);
        JSONObject extra = root.optJSONObject("extra_info");
        if (extra != null) sp.lengthMs = extra.optLong("audio_length", 0);
        return sp;
    }

    @Override
    public JSONObject asr(byte[] audio, String lang) throws Exception {
        java.util.Map<String, String> fields = new java.util.LinkedHashMap<>();
        fields.put("model", asrModel());
        fields.put("language", lang == null || lang.isEmpty() ? "en" : lang);
        String raw = doPostMultipart(BASE + "/speech_to_text", audio, "rec.m4a",
                "audio/m4a", fields);
        JSONObject root = new JSONObject(raw);
        checkError(root);
        return root;
    }

    /** MiniMax 支持的中文音色 */
    @Override
    public String[][] modelChoices() {
        return new String[][]{
                {"text", "文本", MODEL_TEXT, MODEL_FAST},
                {"vision", "读图", MODEL_TEXT},
                {"image", "生图", MODEL_IMAGE},
                {"tts", "语音合成", MODEL_TTS},
                {"asr", "语音识别", MODEL_ASR}};
    }

    @Override
    public String[][] voices() {
        return new String[][]{
                {"English_Graceful_Lady", "Graceful Lady · 温柔女声"},
                {"English_Insightful_Speaker", "Insightful Speaker · 沉稳男声"},
                {"English_radiant_girl", "Radiant Girl · 活泼女孩"},
                {"English_Persuasive_Man", "Persuasive Man · 磁性男声"},
                {"English_Lucky_Robot", "Lucky Robot · 机器人"}};
    }

    // ------------------------------------------------------------ 网络

    private String doPost(String url, String body, int timeout) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return postOnce(url, body, timeout);
            } catch (Exception e) {
                last = e;
                String m = String.valueOf(e.getMessage());
                boolean retryable = m.contains("connection abort")
                        || m.contains("Connection reset") || m.contains("timed out")
                        || m.contains("Unable to resolve host") || m.contains("Socket closed")
                        || m.contains("EOF") || m.contains("broken pipe");
                if (!retryable || attempt == 2) break;
                Dbg.log("API", "网络抖动，第 " + (attempt + 1) + " 次重试：" + m);
                try {
                    Thread.sleep(800L * (attempt + 1));
                } catch (InterruptedException ignored) {
                }
            }
        }
        throw last == null ? new Exception("请求失败") : last;
    }

    private String postOnce(String url, String body, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(timeout);
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", "Bearer " + Api.key());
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
        if (code >= 400) throw new Exception("HTTP " + code + " " + trim(text));
        return text;
    }

    private String doPostMultipart(String url, byte[] audio, String filename,
                                   String mime, java.util.Map<String, String> fields)
            throws Exception {
        String boundary = "----DSH" + System.currentTimeMillis();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        for (java.util.Map.Entry<String, String> e : fields.entrySet()) {
            buf.write(("--" + boundary + "\r\n").getBytes("UTF-8"));
            buf.write(("Content-Disposition: form-data; name=\"" + e.getKey() + "\"\r\n\r\n")
                    .getBytes("UTF-8"));
            buf.write((e.getValue() == null ? "" : e.getValue()).getBytes("UTF-8"));
            buf.write("\r\n".getBytes("UTF-8"));
        }
        buf.write(("--" + boundary + "\r\n").getBytes("UTF-8"));
        buf.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n")
                .getBytes("UTF-8"));
        buf.write(("Content-Type: " + mime + "\r\n\r\n").getBytes("UTF-8"));
        buf.write(audio);
        buf.write("\r\n".getBytes("UTF-8"));
        buf.write(("--" + boundary + "--\r\n").getBytes("UTF-8"));

        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(240000);
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", "Bearer " + Api.key());
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        OutputStream os = c.getOutputStream();
        os.write(buf.toByteArray());
        os.flush();
        os.close();

        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = readAll(in);
        if (code >= 400) throw new Exception("HTTP " + code + " " + trim(text));
        return text;
    }

    static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return new String(bo.toByteArray(), Charset.forName("UTF-8"));
    }

    static String trim(String s) {
        if (s == null) return "";
        return s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }

    static byte[] hexToBytes(String hex) {
        int n = hex.length() / 2;
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
