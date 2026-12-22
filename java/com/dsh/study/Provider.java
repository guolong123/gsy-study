package com.dsh.study;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 模型服务商抽象。
 *
 * 上层只调 Api.xxx()，Api 内部按 Provider 分发；
 * 换服务商只改配置，不用动 38 处调用点。
 */
public abstract class Provider {

    /** 配置里的 id */
    public abstract String id();

    /** 显示名 */
    public abstract String label();

    /** 是否需要用户填 API Key（本地/自建可能不需要） */
    public boolean needsKey() {
        return true;
    }

    // ------------------------------------------------------------ 能力

    public abstract JSONObject chatJson(String system, String user,
                                        double temperature, int maxTokens,
                                        String model) throws Exception;

    public abstract JSONObject rawChat(JSONObject body) throws Exception;

    /** 读图：把一张 JPEG 交给模型 */
    public JSONObject visionJson(byte[] jpeg, String instruction) throws Exception {
        throw new Exception("当前服务商不支持读图");
    }

    public JSONObject image(String prompt, String aspect) throws Exception {
        throw new Exception("当前服务商不支持生成图片");
    }

    public Api.Speech tts(String text, String voiceId, float speed) throws Exception {
        throw new Exception("当前服务商不支持语音合成");
    }

    public JSONObject asr(byte[] audio, String lang) throws Exception {
        throw new Exception("当前服务商不支持语音识别");
    }

    /** 默认文本模型 */
    public String defaultTextModel() {
        return "";
    }

    /** 可选的文本模型（第一个是默认） */
    public String[] textModels() {
        return new String[]{defaultTextModel()};
    }

    /** 读图模型 */
    public String visionModel() {
        return defaultTextModel();
    }

    /** 生图模型 */
    public String imageModel() {
        return "";
    }

    /** 语音合成模型 */
    public String ttsModel() {
        return "";
    }

    /** 语音识别模型 */
    public String asrModel() {
        return "";
    }

    /** 各类能力的可选模型：[kind, 显示名, 候选...] */
    public String[][] modelChoices() {
        return new String[][]{
                {"text", "文本", idle(textModels())},
                {"vision", "读图", visionModel()},
                {"image", "生图", imageModel()},
                {"tts", "语音合成", ttsModel()},
                {"asr", "语音识别", asrModel()}};
    }

    private static String idle(String[] a) {
        return a.length == 0 ? "" : a[0];
    }

    /** 配置里保存的模型名（为空则用默认） */
    public String pick(String kind, String fallback) {
        String v = Pref.get("model_" + id() + "_" + kind, "");
        return v == null || v.trim().isEmpty() ? fallback : v.trim();
    }

    /** 支持的音色：[id, 显示名, ...] */
    public String[][] voices() {
        return new String[0][];
    }

    // ------------------------------------------------------------ 工具

    /** 把服务商的错误响应转成可读异常 */
    static void checkError(JSONObject root) throws Exception {
        JSONObject err = root.optJSONObject("error");
        if (err != null) {
            throw new Exception(err.optString("message", "接口错误"));
        }
        JSONObject base = root.optJSONObject("base_resp");
        if (base != null && base.optInt("status_code", 0) != 0) {
            throw new Exception(base.optString("status_msg", "接口错误"));
        }
    }

    static String stripThink(String s) {
        if (s == null) return "";
        String out = s.replaceAll("(?s)<think>.*?</think>", "");
        int i = out.indexOf("<think>");
        if (i >= 0) out = out.substring(0, i);
        return out.trim();
    }

    static JSONObject parseJson(String content) throws Exception {
        String c = stripThink(content);
        if (c.startsWith("```")) {
            c = c.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("```$", "").trim();
        }
        try {
            return new JSONObject(c);
        } catch (Exception e) {
            JSONObject fixed = Api.repairJson(c);
            if (fixed != null) return fixed;
            throw e;
        }
    }

    /** 拼一个标准 chat 请求体 */
    static JSONObject chatBody(String model, String system, String user,
                               double temperature, int maxTokens) throws Exception {
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", system));
        msgs.put(new JSONObject().put("role", "user").put("content", user));
        JSONObject body = new JSONObject();
        body.put("model", model);
        body.put("messages", msgs);
        body.put("response_format", new JSONObject().put("type", "json_object"));
        body.put("temperature", temperature);
        body.put("max_tokens", maxTokens);
        return body;
    }

    /** 从 chat 响应里取内容 */
    static String contentOf(JSONObject root) throws Exception {
        checkError(root);
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) throw new Exception("没有返回内容");
        JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
        return msg == null ? "" : msg.optString("content", "").trim();
    }
}
