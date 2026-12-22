package com.dsh.study;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 阿里百炼（DashScope）：
 *   文本 / 读图 —— OpenAI 兼容接口
 *   生图        —— 异步任务（提交后轮询）
 *   语音合成    —— SpeechSynthesizer，返回音频 URL
 *   语音识别    —— qwen3-asr-flash，base64 直传
 */
public class DashScopeProvider extends Provider {

    static final String COMPAT = "https://dashscope.aliyuncs.com/compatible-mode/v1";
    static final String API = "https://dashscope.aliyuncs.com/api/v1";

    /** 最便宜的文本模型，0.15/1.5 元每百万 token，128K 够用 */
    static final String MODEL_TEXT = "qwen-flash";
    /** 读图要视觉能力，qwen-flash 不支持，单独指定 */
    static final String MODEL_VL = "qwen3.8-flash";
    /** 实测 3.2 秒、0.10 元/张，扁平白底，最适合词卡 */
    static final String MODEL_IMAGE = "qwen-image-2.1-turbo";
    static final String MODEL_TTS = "qwen-audio-3.1-tts-flash";
    /** 录音是 m4a，qwen3-asr-flash 不支持这个格式，改用 3.1 */
    static final String MODEL_ASR = "qwen-audio-3.1-asr-flash";

    @Override
    public String id() {
        return Providers.DASHSCOPE;
    }

    @Override
    public String label() {
        return "阿里百炼";
    }

    @Override
    public String defaultTextModel() {
        return pick("text", MODEL_TEXT);
    }

    @Override
    public String[] textModels() {
        return new String[]{"qwen-plus", "qwen-max", "qwen-turbo", "qwen-long"};
    }

    @Override
    public String visionModel() {
        return pick("vision", MODEL_VL);
    }

    @Override
    public String imageModel() {
        return pick("image", MODEL_IMAGE);
    }

    @Override
    public String ttsModel() {
        return pick("tts", MODEL_TTS);
    }

    @Override
    public String asrModel() {
        return pick("asr", MODEL_ASR);
    }

    // ------------------------------------------------------------ 文本

    @Override
    public JSONObject chatJson(String system, String user, double temperature,
                               int maxTokens, String model) throws Exception {
        String m = model == null || model.isEmpty() ? defaultTextModel() : model;
        JSONObject body = chatBody(m, system, user, temperature, maxTokens);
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
        String raw = post(COMPAT + "/chat/completions", body.toString(), 180000);
        JSONObject root = new JSONObject(raw);
        checkError(root);
        return root;
    }

    // ------------------------------------------------------------ 读图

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
        body.put("max_tokens", 8000);

        String raw = post(COMPAT + "/chat/completions", body.toString(), 240000);
        JSONObject root = new JSONObject(raw);
        checkError(root);
        String txt = contentOf(root);
        return parseJson(txt);
    }

    // ------------------------------------------------------------ 生图

    @Override
    public JSONObject image(String prompt, String aspect) throws Exception {
        // 百炼生图限流严格，整条链路做退避重试
        Exception last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                return imageOnce(prompt, aspect);
            } catch (Exception e) {
                last = e;
                String m = String.valueOf(e.getMessage());
                boolean throttled = m.contains("429") || m.contains("Throttling")
                        || m.contains("rate limit");
                if (!throttled) throw e;
                long wait = 3000L * (attempt + 1);      // 3s / 6s / 9s
                Dbg.log("DASHSCOPE", "生图限流，等 " + wait + "ms 重试");
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException ignored) {
                }
            }
        }
        throw last == null ? new Exception("生图失败") : last;
    }

    private JSONObject imageOnce(String prompt, String aspect) throws Exception {
        // 千问图像：同步接口，一次请求直接拿图
        JSONObject textPart = new JSONObject();
        textPart.put("text", prompt);
        JSONArray content = new JSONArray();
        content.put(textPart);

        JSONObject msg = new JSONObject();
        msg.put("role", "user");
        msg.put("content", content);
        JSONArray messages = new JSONArray();
        messages.put(msg);

        JSONObject input = new JSONObject();
        input.put("messages", messages);

        JSONObject params = new JSONObject();
        params.put("size", sizeOf(aspect));
        params.put("n", 1);
        params.put("watermark", false);
        params.put("prompt_extend", false);   // 关掉改写，省 3-4 秒

        JSONObject body = new JSONObject();
        body.put("model", imageModel());
        body.put("input", input);
        body.put("parameters", params);

        String raw = post(API + "/services/aigc/multimodal-generation/generation",
                body.toString(), 180000);
        JSONObject root = new JSONObject(raw);
        checkError(root);

        String url = imageUrlOf(root.optJSONObject("output"));
        if (url.isEmpty()) throw new Exception("没有返回图片地址");
        return new JSONObject().put("url", url);
    }


    /** 新协议的图片在 output.choices[].message.content[].image */
    static String imageUrlOf(JSONObject output) {
        JSONArray choices = output.optJSONArray("choices");
        for (int i = 0; choices != null && i < choices.length(); i++) {
            JSONObject c = choices.optJSONObject(i);
            if (c == null) continue;
            JSONObject message = c.optJSONObject("message");
            if (message == null) continue;
            JSONArray content = message.optJSONArray("content");
            for (int k = 0; content != null && k < content.length(); k++) {
                JSONObject part = content.optJSONObject(k);
                if (part == null) continue;
                String url = part.optString("image", "");
                if (!url.isEmpty()) return url;
                url = part.optString("url", "");
                if (!url.isEmpty()) return url;
            }
        }
        // 老协议的 results[].url
        JSONArray results = output.optJSONArray("results");
        for (int i = 0; results != null && i < results.length(); i++) {
            String url = results.optJSONObject(i) == null ? ""
                    : results.optJSONObject(i).optString("url", "");
            if (!url.isEmpty()) return url;
        }
        return "";
    }

    /** 宽高比转百炼的尺寸参数 */
    static String sizeOf(String aspect) {
        // 教学卡片用不到大图，小尺寸出图更快
        if (aspect == null) return "1024*1024";
        switch (aspect) {
            case "16:9": return "1280*720";
            case "9:16": return "720*1280";
            case "3:4":  return "768*1024";
            case "4:3":  return "1024*768";
            case "1:1":  return "1024*1024";
            default:     return "1024*1024";
        }
    }

    // ------------------------------------------------------------ 语音合成

    @Override
    public Api.Speech tts(String text, String voiceId, float speed) throws Exception {
        JSONObject input = new JSONObject();
        input.put("text", text);
        input.put("voice", mapVoice(voiceId));
        input.put("format", "mp3");
        input.put("sample_rate", 24000);

        JSONObject body = new JSONObject();
        body.put("model", ttsModel());
        body.put("input", input);

        String raw = post(API + "/services/audio/tts/SpeechSynthesizer",
                body.toString(), 240000);
        JSONObject root = new JSONObject(raw);
        checkError(root);

        JSONObject output = root.optJSONObject("output");
        String url = "";
        if (output != null) {
            JSONObject audio = output.optJSONObject("audio");
            if (audio != null) url = audio.optString("url", "");
            if (url.isEmpty()) url = output.optString("audio_url", "");
        }
        if (url.isEmpty()) throw new Exception("没有返回音频");

        Api.Speech sp = new Api.Speech();
        sp.audio = download(url);
        return sp;
    }

    /** 把通用音色 id 映射到百炼音色 */
    static String mapVoice(String id) {
        if (id == null || id.isEmpty()) return "longanhuan_v3.1";
        if (id.startsWith("longan") || id.startsWith("cosyvoice")) return id;
        // 英语/语文的旧 id 统一换成百炼的中性音色
        return "longanhuan_v3.1";
    }

    // ------------------------------------------------------------ 语音识别

    @Override
    public JSONObject asr(byte[] audio, String lang) throws Exception {
        if (audio == null || audio.length == 0) throw new Exception("录音是空的");
        if (audio.length > 8 * 1024 * 1024) throw new Exception("录音太长，说短一点");

        String b64 = android.util.Base64.encodeToString(audio, android.util.Base64.NO_WRAP);
        String dataUrl = "data:audio/mp4;base64," + b64;

        // 官方结构：content[].input_audio.data + parameters.format/sample_rate
        JSONObject inputAudio = new JSONObject();
        inputAudio.put("data", dataUrl);

        JSONObject part = new JSONObject();
        part.put("type", "input_audio");
        part.put("input_audio", inputAudio);

        JSONArray content = new JSONArray();
        content.put(part);

        JSONObject msg = new JSONObject();
        msg.put("role", "user");
        msg.put("content", content);
        JSONArray messages = new JSONArray();
        messages.put(msg);

        JSONObject input = new JSONObject();
        input.put("messages", messages);

        // 录音是 MediaRecorder 的 MPEG_4/AAC，即 m4a
        JSONObject params = new JSONObject();
        params.put("format", "m4a");
        params.put("sample_rate", "44100");   // MediaRecorder 录的采样率

        JSONObject body = new JSONObject();
        body.put("model", asrModel());
        body.put("input", input);
        body.put("parameters", params);

        String raw = post(API + "/services/aigc/multimodal-generation/generation",
                body.toString(), 240000);
        JSONObject root = new JSONObject(raw);
        checkError(root);
        return new JSONObject().put("text", textOf(root));
    }

    /** 从各种可能的响应结构里抠出识别文本 */
    static String textOf(JSONObject root) {
        JSONObject output = root.optJSONObject("output");
        if (output == null) return "";
        JSONArray choices = output.optJSONArray("choices");
        if (choices != null && choices.length() > 0) {
            JSONObject message = choices.optJSONObject(0) == null ? null
                    : choices.optJSONObject(0).optJSONObject("message");
            if (message != null) {
                Object c = message.opt("content");
                if (c instanceof String) return (String) c;
                if (c instanceof JSONArray) {
                    JSONArray arr = (JSONArray) c;
                    for (int i = 0; i < arr.length(); i++) {
                        Object o = arr.opt(i);
                        if (o instanceof String) return (String) o;
                        if (o instanceof JSONObject) {
                            String t = ((JSONObject) o).optString("text", "");
                            if (!t.isEmpty()) return t;
                        }
                    }
                }
            }
        }
        return output.optString("text", "");
    }

    // ------------------------------------------------------------ 音色

    @Override
    public String[][] modelChoices() {
        return new String[][]{
                {"text", "文本", "qwen-flash", "qwen3.7-flash", "qwen3.8-flash"},
                {"vision", "读图", "qwen3.8-flash", "qwen3.7-plus"},
                {"image", "生图", "qwen-image-2.1-turbo"},
                {"tts", "语音合成", "qwen-audio-3.1-tts-flash", "qwen-audio-3.0-tts-flash"},
                {"asr", "语音识别", "qwen-audio-3.1-asr-flash", "qwen3-asr-flash"}};
    }

    @Override
    public String[][] voices() {
        return new String[][]{
                {"longanhuan_v3.1", "龙安欢 · 温柔女声"},
                {"longxiaochun_v3.1", "龙小春 · 活泼女声"},
                {"longxiaoxia_v3.1", "龙小夏 · 知性女声"},
                {"longlaotie_v3.1", "龙老铁 · 沉稳男声"},
                {"longshu_v3.1", "龙书 · 播音男声"}};
    }

    // ------------------------------------------------------------ 网络

    private String post(String url, String body, int timeout) throws Exception {
        return request(url, "POST", body, timeout, false);
    }

    private String postAsync(String url, String body) throws Exception {
        return request(url, "POST", body, 60000, true);
    }

    private String get(String url) throws Exception {
        return request(url, "GET", null, 60000, false);
    }

    private String request(String url, String method, String body, int timeout,
                           boolean async) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return once(url, method, body, timeout, async);
            } catch (Exception e) {
                last = e;
                String m = String.valueOf(e.getMessage());
                boolean retryable = m.contains("connection abort")
                        || m.contains("Connection reset") || m.contains("timed out")
                        || m.contains("Unable to resolve host") || m.contains("EOF");
                if (!retryable || attempt == 2) break;
                try {
                    Thread.sleep(800L * (attempt + 1));
                } catch (InterruptedException ignored) {
                }
            }
        }
        throw last == null ? new Exception("请求失败") : last;
    }

    private String once(String url, String method, String body, int timeout,
                        boolean async) throws Exception {
        java.net.HttpURLConnection c =
                (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(timeout);
        c.setRequestProperty("Authorization", "Bearer " + Api.key());
        c.setRequestProperty("Content-Type", "application/json");
        if (async) c.setRequestProperty("X-DashScope-Async", "enable");

        if (body != null) {
            c.setDoOutput(true);
            byte[] b = body.getBytes("UTF-8");
            c.setFixedLengthStreamingMode(b.length);
            java.io.OutputStream os = c.getOutputStream();
            os.write(b);
            os.flush();
            os.close();
        }

        int code = c.getResponseCode();
        java.io.InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = MiniMaxProvider.readAll(in);
        if (code >= 400) {
            throw new Exception("HTTP " + code + " " + MiniMaxProvider.trim(text));
        }
        return text;
    }

    /** 百炼有时返回 http 地址，Android 限制明文，尽量升到 https */
    static String https(String url) {
        if (url == null) return "";
        if (url.startsWith("http://")) return "https://" + url.substring(7);
        return url;
    }

    private byte[] download(String rawUrl) throws Exception {
        try {
            return downloadOnce(rawUrl);
        } catch (Exception e) {
            // 换一种协议再试（清单已允许明文）
            String alt = rawUrl.startsWith("https://")
                    ? "http://" + rawUrl.substring(8)
                    : (rawUrl.startsWith("http://") ? "https://" + rawUrl.substring(7) : rawUrl);
            if (alt.equals(rawUrl)) throw e;
            Dbg.log("DASHSCOPE", "下载失败换协议重试：" + alt);
            return downloadOnce(alt);
        }
    }

    private byte[] downloadOnce(String url) throws Exception {
        java.net.HttpURLConnection c =
                (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(120000);
        java.io.InputStream in = c.getInputStream();
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }
}
