package com.dsh.study;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;

/**
 * 阿里百炼 Qwen-Omni-Realtime 客户端。
 * 协议是 OpenAI Realtime 风格的事件流：session.update → append → commit → response.create → audio.delta
 */
public class Realtime {

    static final String MODEL = "qwen3.8-omni-flash-realtime";

    public interface Listener {
        void onReady();

        void onState(String state);

        void onUserText(String text);

        void onAiText(String text, boolean done);

        void onSpeaking(boolean speaking);

        void onError(String msg);

        /** 不致命的错误：连接还在，可以继续说 */
        void onRecoverableError(String msg);

        void onClosed();
    }

    private WsClient ws;
    private final AudioIO audio = new AudioIO();
    private final Handler h = new Handler(Looper.getMainLooper());
    private Listener listener;

    private boolean ready = false;
    private boolean recording = false;
    /** 跟读模式 */
    private boolean followMode = false;
    private String baseInstructions = "";
    private String voiceId = "";
    /** AI 最近一句完整的话，跟读时作为目标句 */
    private String lastAiSentence = "";
    private StringBuilder aiBuf = new StringBuilder();
    private StringBuilder userBuf = new StringBuilder();
    private int audioBytes = 0;

    public AudioIO audio() {
        return audio;
    }

    public boolean isReady() {
        return ready;
    }

    public boolean isRecording() {
        return recording;
    }

    public static String url(String workspaceId) {
        return "wss://" + workspaceId + ".cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime?model=" + MODEL;
    }

    public void connect(String workspaceId, String apiKey, final String instructions,
                        final String voice, Listener l) {
        this.listener = l;
        this.baseInstructions = instructions == null ? "" : instructions;
        this.voiceId = voice == null ? "" : voice;
        this.ready = false;
        Map<String, String> hd = WsClient.headers("Authorization", "Bearer " + apiKey);
        ws = new WsClient();
        ws.connect(url(workspaceId), hd, new WsClient.Listener() {
            @Override
            public void onOpen() {
                // 等服务端 session.created 后再发配置
            }

            @Override
            public void onMessage(String text) {
                handle(text, instructions, voice);
            }

            @Override
            public void onClosed(String reason) {
                ready = false;
                if (listener != null) listener.onClosed();
            }

            @Override
            public void onError(Exception e) {
                ready = false;
                if (listener != null) listener.onError(WsClient.describe(e));
            }
        });
    }

    private void handle(String text, String instructions, String voice) {
        try {
            JSONObject ev = new JSONObject(text);
            String type = ev.optString("type", "");
            Dbg.log("RT", "事件 " + type);
            switch (type) {
                case "session.created":
                    Dbg.log("RT", "会话已建，发送配置");
                    sendSessionUpdate(instructions, voice);
                    break;
                case "session.updated":
                    Dbg.log("RT", "配置已生效，开始持续采集");
                    ready = true;
                    startListening();
                    // 让 AI 先开口。注意：此时还没有任何输入历史，
                    // 必须在本次 response.create 里直接带指令，否则服务端报
                    // "Cannot create response without input, history, or instructions"
                    openUp();
                    if (listener != null) listener.onReady();
                    break;
                case "input_audio_buffer.speech_started":
                    // 用户在说话：立刻停掉 AI 的声音，实现打断
                    audio.flush();
                    if (listener != null) {
                        listener.onSpeaking(false);
                        listener.onState("listening");
                    }
                    break;
                case "input_audio_buffer.speech_stopped":
                    if (listener != null) listener.onState("thinking");
                    break;
                case "input_audio_buffer.committed":
                    // VAD 模式：服务端提交后会自动生成回复，这里只更新状态
                    if (listener != null) listener.onState("thinking");
                    break;
                case "response.audio.delta": {
                    byte[] pcm = WsClient.unb64(ev.optString("delta", ""));
                    if (pcm != null && pcm.length > 0) {
                        if (!audio.isPlaying()) audio.startPlay();
                        audio.enqueue(pcm);
                        if (listener != null) listener.onSpeaking(true);
                    }
                    break;
                }
                case "response.audio_transcript.delta":
                case "response.text.delta": {
                    String d = ev.optString("delta", "");
                    aiBuf.append(d);
                    if (listener != null) listener.onAiText(aiBuf.toString(), false);
                    break;
                }
                case "response.audio_transcript.done":
                case "response.text.done": {
                    String t = ev.optString("transcript", "");
                    if (t.isEmpty()) t = ev.optString("text", "");
                    if (!t.isEmpty()) aiBuf = new StringBuilder(t);
                    if (t != null && !t.trim().isEmpty()) lastAiSentence = t.trim();
                    if (listener != null) listener.onAiText(aiBuf.toString(), true);
                    break;
                }
                case "conversation.item.input_audio_transcription.completed":
                case "conversation.item.input_audio_transcription.delta": {
                    String t = ev.optString("transcript", "");
                    if (t.isEmpty()) t = ev.optString("delta", "");
                    if (!t.isEmpty() && listener != null) listener.onUserText(t);
                    break;
                }
                case "response.done": {
                    if (listener != null) {
                        listener.onSpeaking(false);
                        listener.onState("idle");
                        if (aiBuf.length() > 0) listener.onAiText(aiBuf.toString(), true);
                    }
                    break;
                }
                case "error": {
                    String msg = ev.optString("error", text);
                    JSONObject eo = ev.optJSONObject("error");
                    if (eo != null) msg = eo.optString("message", msg);
                    Dbg.log("RT", "服务端错误 " + msg);
                    // 开场阶段的错误不致命：连接仍然可用，用户开口照样能对话
                    if (listener != null) listener.onRecoverableError(msg);
                    break;
                }
                default:
                    break;
            }
        } catch (Exception ignored) {
        }
    }

    private void sendSessionUpdate(String instructions, String voice) {
        try {
            JSONObject fmtIn = new JSONObject()
                    .put("type", "pcm").put("sample_rate", AudioIO.IN_RATE)
                    .put("sample_format", "s16le").put("channels", 1)
                    .put("packing", "interleaved").put("channel_layout", "mono");
            JSONObject fmtOut = new JSONObject()
                    .put("type", "pcm").put("sample_rate", AudioIO.OUT_RATE)
                    .put("sample_format", "s16le").put("channels", 1)
                    .put("packing", "interleaved").put("channel_layout", "mono");

            JSONObject audioCfg = new JSONObject()
                    .put("input", new JSONObject().put("format", fmtIn))
                    .put("output", new JSONObject().put("format", fmtOut));
            if (voice != null && !voice.isEmpty()) {
                audioCfg.getJSONObject("output").put("voice", voice);
            }

            JSONArray mods = new JSONArray();
            mods.put("text");
            mods.put("audio");

            // semantic_vad_ec：更容易检测到孩子说话，也能打断 AI，同时过滤背景音
            JSONObject vad = new JSONObject()
                    .put("type", "semantic_vad_ec")
                    .put("threshold", 0.5)
                    .put("silence_duration_ms", 800);

            JSONObject session = new JSONObject()
                    .put("modalities", mods)
                    .put("turn_detection", vad)
                    .put("audio", audioCfg);
            String inst = (instructions == null || instructions.trim().isEmpty())
                    ? "You are a friendly English conversation partner for a Chinese child. Speak only English."
                    : instructions;
            session.put("instructions", inst);
            Dbg.log("RT", "instructions 长度=" + inst.length());
            session.put("input_audio_transcription", new JSONObject());

            send(new JSONObject().put("type", "session.update").put("session", session));
        } catch (Exception e) {
            if (listener != null) listener.onError("配置失败：" + e.getMessage());
        }
    }

    /** 跟读模式：重新下发会话配置 */
    public void setFollowMode(boolean follow) {
        this.followMode = follow;
        if (!ready) return;
        // 注意：跟读模式必须用独立指令，不能和「每轮必须提问」的对话规则拼在一起，
        // 否则模型会优先遵守提问规则，变成一问一答。
        String inst = follow ? followInstructions() : baseInstructions;
        sendSessionUpdate(inst, voiceId);
        Dbg.log("RT", "切换模式 follow=" + follow);
    }

    /** 跟读模式专用指令：只示范、不提问 */
    private String followInstructions() {
        StringBuilder sb = new StringBuilder();
        sb.append("You are Miss Lily, a pronunciation coach for a Chinese child aged 7-9. ");
        sb.append("\n\nMODE: READ-AFTER-ME ONLY. This overrides any other way of talking.\n");
        sb.append("Every single turn you produce ONLY one line, in this form:\n");
        sb.append("  Read after me: <one short English sentence>\n");
        sb.append("Hard rules:\n");
        sb.append("1. NEVER ask a question. NEVER chat. NEVER explain grammar.\n");
        sb.append("2. The sentence must be 6-10 words and use a word from the topic.\n");
        sb.append("3. Each turn must use a DIFFERENT sentence. Never repeat the previous one.\n");
        sb.append("4. When the child reads it back, you may add only one short praise word ");
        sb.append("(\"Good!\" / \"Nice!\") before \"Read after me:\" of the next sentence.\n");
        sb.append("5. If the child is clearly wrong, repeat ONLY the current sentence once, ");
        sb.append("then continue to a new one next turn.\n");
        if (!baseInstructions.isEmpty()) {
            // 只借用话题信息，不借用对话规则
            int i = baseInstructions.indexOf("Today's topic:");
            if (i >= 0) {
                int j = baseInstructions.indexOf(".\n", i);
                sb.append("\n").append(j > i
                        ? baseInstructions.substring(i, j + 2) : baseInstructions.substring(i));
            }
            int k = baseInstructions.indexOf("Ask about these words one by one");
            if (k >= 0) {
                int m = baseInstructions.indexOf(".\n", k);
                if (m > k) {
                    String seg = baseInstructions.substring(i >= 0 ? i : 0, m + 2);
                    sb.append("\nVocabulary to use:\n").append(seg);
                }
            }
        }
        return sb.toString();
    }

    public boolean isFollowMode() {
        return followMode;
    }

    public String lastAiSentence() {
        return lastAiSentence;
    }

    /** 跟读模式：直接要下一句示范 */
    public void nextSentence() {
        try {
            JSONObject resp = new JSONObject();
            resp.put("instructions",
                    "Give the next sentence for the child to read. Start with \"Read after me: \". "
                    + "6-10 words, using one word from today's topic. Nothing else.");
            JSONObject ev = new JSONObject();
            ev.put("type", "response.create");
            ev.put("response", resp);
            send(ev);
        } catch (Exception e) {
            Dbg.err("RT", e);
        }
    }

    /** 孩子没听懂：让 AI 用中文解释刚才那句，再用更慢的英文重说 */
    public void explain() {
        try {
            audio.flush();
            JSONObject resp = new JSONObject();
            resp.put("instructions",
                    "The child did not understand you. In ONE short Chinese sentence, "
                    + "explain in plain words what you just said. Then repeat it in very slow, "
                    + "very simple English (5 words or fewer). Speak Chinese first, then English.");
            JSONObject ev = new JSONObject();
            ev.put("type", "response.create");
            ev.put("response", resp);
            send(ev);
            Dbg.log("RT", "请求中文解释");
            if (listener != null) listener.onState("thinking");
        } catch (Exception e) {
            Dbg.err("RT", e);
        }
    }

    /** 让孩子跟着说一遍（慢速示范） */
    public void slowRepeat() {
        try {
            audio.flush();
            JSONObject resp = new JSONObject();
            resp.put("instructions",
                    "Repeat your last sentence very slowly, word by word, as if teaching a beginner. "
                    + "Only that sentence, nothing else.");
            JSONObject ev = new JSONObject();
            ev.put("type", "response.create");
            ev.put("response", resp);
            send(ev);
            if (listener != null) listener.onState("thinking");
        } catch (Exception e) {
            Dbg.err("RT", e);
        }
    }

    /** 冷场：孩子没说话、AI 也停了，主动给个更简单的问题把对话拉回来 */
    public void nudge() {
        try {
            JSONObject resp = new JSONObject();
            resp.put("instructions",
                    "The child has been quiet for a while. Say one short encouraging sentence, "
                    + "then ask a very easy yes/no question using one of the unit words. "
                    + "Under 15 words. Do not comment on their silence in a negative way.");
            JSONObject ev = new JSONObject();
            ev.put("type", "response.create");
            ev.put("response", resp);
            send(ev);
            Dbg.log("RT", "冷场，主动引导");
        } catch (Exception e) {
            Dbg.err("RT", e);
        }
    }

    /** 主动开场：让 AI 先说话，不依赖 session 里的 instructions */
    private void openUp() {
        try {
            JSONObject resp = new JSONObject();
            resp.put("instructions",
                    "Greet the child warmly in English. Say who you are in one short sentence, "
                    + "then ask one simple question to start the conversation. "
                    + "Keep it under 25 words. Speak only English.");
            JSONObject ev = new JSONObject();
            ev.put("type", "response.create");
            ev.put("response", resp);
            send(ev);
            Dbg.log("RT", "已请求 AI 开场");
        } catch (Exception e) {
            Dbg.err("RT", e);
        }
    }

    private void send(JSONObject o) {
        if (ws != null && ws.isOpen()) ws.send(o.toString());
    }

    // ------------------------------------------------------------ 说话

    /**
     * 持续采集并上传。VAD 由服务端判断「说完了」，客户端不需要 commit。
     * 用户随时开口都能被识别，AI 说话时也能被打断。
     */
    public void startListening() {
        if (!ready || recording) return;
        aiBuf = new StringBuilder();
        userBuf = new StringBuilder();
        audioBytes = 0;
        audio.startPlay();

        boolean ok = audio.startRecord(new AudioIO.OnChunk() {
            @Override
            public void onChunk(byte[] pcm) {
                if (ws == null || !ws.isOpen()) return;
                try {
                    send(new JSONObject()
                            .put("type", "input_audio_buffer.append")
                            .put("audio", WsClient.b64(pcm)));
                    audioBytes += pcm.length;
                } catch (Exception ignored) {
                }
            }
        });
        if (!ok) {
            if (listener != null) listener.onError("麦克风打不开");
            return;
        }
        recording = true;
        if (listener != null) listener.onState("listening");
    }

    /** 暂停/恢复麦克风（不影响 AI 继续说话） */
    public void setMuted(boolean muted) {
        if (muted) {
            recording = false;
            audio.stopRecord();
        } else {
            startListening();
        }
    }

    public boolean isMuted() {
        return !recording;
    }

    /** 打断：立刻停播 */
    public void interrupt() {
        audio.flush();
        try {
            send(new JSONObject().put("type", "response.cancel"));
        } catch (Exception ignored) {
        }
    }

    public void close() {
        ready = false;
        recording = false;
        audio.release();
        if (ws != null) {
            ws.close();
            ws = null;
        }
    }
}
