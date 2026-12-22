package com.dsh.study;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

/**
 * 口语对话：像视频通话一样，全屏 AI 形象 + 语音聊天。
 * 默认在设置里关闭；关闭时不显示入口。
 */
public class TalkActivity extends Activity {

    static final int REQ_MIC = 301;

    FrameLayout root;
    ImageView portrait;
    View glow;
    TextView statusDot, statusText, subtitle, hint, userLine, topicView;
    View micBtn;
    LinearLayout subtitleBox;

    volatile Realtime rt;
    String usedUrl = "";
    /** 最后一次有动静的时间，用于冷场自动引导 */
    long lastActivity = 0;
    boolean nudging = false;
    /** 连接建立时间：服务端单会话最多 120 分钟，提前重建 */
    long connectedAt = 0;
    /** 跟读模式 */
    boolean followMode = false;
    TextView modeChip;
    TextView targetLine;
    TextView scoreLine;
    /** 跟读模式下当前要跟读的目标句 */
    String targetSentence = "";
    final Handler h = new Handler(Looper.getMainLooper());
    boolean connecting = false;
    Runnable pulse;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            // 有些 ROM 开了"严格模式"，会把网络检测打到主线程上；本页需要长连接，这里放宽
            try {
                android.os.StrictMode.setThreadPolicy(
                        new android.os.StrictMode.ThreadPolicy.Builder().permitAll().build());
            } catch (Throwable ignored) {
            }
            Dbg.init(this);
            Dbg.clear();
            Dbg.log("TALK", "进入口语对话页");
            buildUi(b);
        } catch (Throwable t) {
            showCrash(t);
        }
    }

    /** 出错时把堆栈直接显示出来，方便定位（不用连电脑看 logcat） */
    private void showCrash(Throwable t) {
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            TextView tv = new TextView(this);
            tv.setText("口语对话启动失败\n\n" + sw.toString());
            tv.setTextSize(11);
            tv.setTextColor(0xFFFFFFFF);
            tv.setPadding(Ui.dp(this, 16), Ui.dp(this, 40), Ui.dp(this, 16), Ui.dp(this, 16));
            sv.addView(tv);
            sv.setBackgroundColor(0xFF12162A);
            setContentView(sv);
        } catch (Throwable ignored) {
        }
    }

    private void buildUi(Bundle b) {
        Pref.init(this);
        Keys.useSubject("english");
        Ui.theme(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF12162A);

        // 背景：AI 形象
        portrait = new ImageView(this);
        portrait.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(portrait, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 说话光晕：铺满一层柔和蓝色，AI 说话时淡入
        View glowView = new View(this);
        glowView.setBackground(Ui.gradient(new int[]{0x004C6FFF, 0x664C6FFF, 0x008B5CF6},
                0, false, this));
        glowView.setAlpha(0f);
        root.addView(glowView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        glow = glowView;

        // 暗角，保证文字可读
        View scrim = new View(this);
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                        new int[]{0xEE000000, 0x88000000, 0x33000000});
        scrim.setBackground(g);
        root.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 顶部栏：第一行状态+挂断，第二行话题（单独一行，避免被挤掉）
        LinearLayout topWrap = Ui.column(this);
        topWrap.setPadding(Ui.dp(this, 18), Ui.dp(this, 22), Ui.dp(this, 18), 0);

        LinearLayout top = Ui.row(this);

        LinearLayout st = Ui.row(this);
        st.setBackground(Ui.bg(0x33FFFFFF, 18, this));
        st.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        statusDot = Ui.text(this, "●", 10, Ui.AMBER);
        st.addView(statusDot);
        statusText = Ui.text(this, "连接中…", 12, 0xEEFFFFFF);
        st.addView(statusText);
        Ui.margin(statusText, 6, 0, 0, 0, this);
        top.addView(st, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView hang = Ui.text(this, "挂断", 12.5f, 0xFFFFFFFF);
        hang.setBackground(Ui.ripple(Ui.bg(0xEED93025, 18, this), 0x33FFFFFF, this));
        hang.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        hang.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(hang);
        topWrap.addView(top, Ui.matchWrap());

        topicView = Ui.text(this, "", 13, 0xEEFFFFFF);
        topicView.setPadding(0, Ui.dp(this, 10), 0, 0);
        topicView.setMaxLines(1);
        topicView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topWrap.addView(topicView, Ui.matchWrap());

        LinearLayout modes = Ui.row(this);
        modeChip = Ui.chip(this, "", 0x33FFFFFF, 0xFFFFFFFF);
        modeChip.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
        modes.addView(modeChip);
        Ui.margin(modeChip, 0, 10, 0, 0, this);
        topWrap.addView(modes, Ui.matchWrap());
        renderMode();

        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP;
        root.addView(topWrap, tlp);

        // 底部：字幕 + 麦克风
        LinearLayout bottom = Ui.column(this);
        bottom.setPadding(Ui.dp(this, 22), 0, Ui.dp(this, 22), Ui.dp(this, 34));

        userLine = Ui.text(this, "", 12, 0x99FFFFFF);
        userLine.setGravity(Gravity.CENTER);
        userLine.setMaxLines(2);
        bottom.addView(userLine, Ui.matchWrap());
        Ui.margin(userLine, 0, 0, 0, 10, this);

        targetLine = Ui.text(this, "", 12, 0x99FFFFFF);
        targetLine.setGravity(Gravity.CENTER);
        targetLine.setMaxLines(2);
        targetLine.setVisibility(View.GONE);
        bottom.addView(targetLine, Ui.matchWrap());
        Ui.margin(targetLine, 0, 0, 0, 8, this);

        scoreLine = Ui.text(this, "", 14, Ui.GREEN);
        scoreLine.setGravity(Gravity.CENTER);
        scoreLine.setVisibility(View.GONE);
        bottom.addView(scoreLine, Ui.matchWrap());
        Ui.margin(scoreLine, 0, 0, 0, 8, this);

        subtitleBox = Ui.column(this);
        subtitle = Ui.text(this, "", 19, 0xFFFFFFFF);
        subtitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        subtitle.setLineSpacing(Ui.dp(this, 5), 1f);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setMaxLines(5);
        subtitleBox.addView(subtitle, Ui.matchWrap());
        bottom.addView(subtitleBox, Ui.matchWrap());
        Ui.margin(subtitleBox, 0, 0, 0, 26, this);

        // 麦克风
        LinearLayout micWrap = Ui.column(this);
        micWrap.setGravity(Gravity.CENTER);
        // 圆形按钮 + 图标叠在一起（注意：一个 View 只能有一个父容器，别先加进 micWrap）
        LinearLayout.LayoutParams micLp =
                new LinearLayout.LayoutParams(Ui.dp(this, 74), Ui.dp(this, 74));
        FrameLayout micStack = new FrameLayout(this);

        micBtn = new View(this);
        micBtn.setBackground(Ui.bg(0xFFFFFFFF, 40, TalkActivity.this));
        micBtn.setElevation(Ui.dp(this, 10));
        micStack.addView(micBtn,
                new FrameLayout.LayoutParams(Ui.dp(this, 74), Ui.dp(this, 74)));

        TextView micIcon = Ui.text(this, "🎤", 28, 0xFF16203A);
        micIcon.setGravity(Gravity.CENTER);
        micStack.addView(micIcon,
                new FrameLayout.LayoutParams(Ui.dp(this, 74), Ui.dp(this, 74)));

        micWrap.addView(micStack, micLp);

        // 听不懂 / 说慢点
        LinearLayout help = Ui.row(this);
        help.setGravity(Gravity.CENTER);
        TextView explain = Ui.text(this, "没听懂？用中文说", 11.5f, 0xEEFFFFFF);
        explain.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 16, this), 0x33FFFFFF, this));
        explain.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
        help.addView(explain);
        TextView slower = Ui.text(this, "说慢一点", 11.5f, 0xEEFFFFFF);
        slower.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 16, this), 0x33FFFFFF, this));
        slower.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
        help.addView(slower);
        Ui.margin(slower, 8, 0, 0, 0, this);
        micWrap.addView(help, Ui.matchWrap());
        Ui.margin(help, 0, 10, 0, 0, this);

        explain.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (rt == null || !rt.isReady()) {
                    Ui.toast(TalkActivity.this, "还没连上");
                    return;
                }
                rt.explain();
                subtitle.setText("正在用中文解释…");
            }
        });
        slower.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (rt == null || !rt.isReady()) {
                    Ui.toast(TalkActivity.this, "还没连上");
                    return;
                }
                rt.slowRepeat();
                subtitle.setText("再说一遍，慢慢听…");
            }
        });

        hint = Ui.text(this, "AI 会先开口，你直接说就行", 12, 0xAAFFFFFF);
        hint.setGravity(Gravity.CENTER);
        micWrap.addView(hint, Ui.matchWrap());
        Ui.margin(hint, 0, 10, 0, 0, this);
        bottom.addView(micWrap, Ui.matchWrap());

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        root.addView(bottom, blp);

        setContentView(root);

        // 自动收音：麦克风按钮只用来「暂停/继续」，不用按住说话
        micStack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (rt == null || !rt.isReady()) {
                    Ui.toast(TalkActivity.this, "还没连上");
                    return;
                }
                boolean muted = !rt.isMuted();
                rt.setMuted(muted);
                micBtn.setBackground(Ui.bg(muted ? 0xFF9AA4B5 : 0xFFFFFFFF, 40, TalkActivity.this));
                micIcon.setText(muted ? "🔇" : "🎤");
                hint.setText(muted ? "已静音，点麦克风继续" : "直接说话就行");
            }
        });

        loadPortrait();
        startPulse();
        startIdleWatch();

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        } else {
            connect();
        }
    }

    private void connect() {
        if (connecting) return;
        String key = Pref.get("dashscope_key", "").trim();
        String ws = Pref.get("dashscope_workspace", "").trim();
        // 业务空间 ID 只允许字母数字和短横线，粘错东西直接提醒
        if (!ws.isEmpty() && !ws.matches("[A-Za-z0-9\\-]+")) {
            subtitle.setText("业务空间 ID 格式不对：只应该有字母、数字和短横线\n当前填的是：" + ws);
            statusText.setText("配置有误");
            statusDot.setTextColor(Ui.CORAL);
            return;
        }
        if (key.isEmpty() || ws.isEmpty()) {
            subtitle.setText("还没有配置阿里百炼的 API Key 和业务空间 ID");
            hint.setText("去设置 → 口语对话 里填一下");
            statusText.setText("未配置");
            statusDot.setTextColor(Ui.CORAL);
            return;
        }
        connecting = true;
        statusDot.setTextColor(Ui.AMBER);
        statusText.setText("连接中…");

        Textbook.Book book = Textbook.load(this, Textbook.currentSlug(this));
        Textbook.Unit unit = book == null ? null : book.unit(Textbook.currentUnit(this));
        String instr = buildInstructions(book, unit);

        // 让用户看得到这一场聊什么
        if (topicView != null) {
            if (unit != null && !unit.title.isEmpty()) {
                topicView.setText("话题 · " + unit.title + "（" + unit.words.size() + " 词）");
            } else if (unit != null) {
                topicView.setText("话题 · Unit " + unit.no + "（" + unit.words.size() + " 词）");
                if (unit.words.isEmpty()) {
                    Ui.toast(this, "这个单元没有生词，AI 会自由聊");
                }
            } else {
                topicView.setText("未绑定单元");
            }
        }
        Dbg.log("TALK", "绑定单元=" + (unit == null ? "null"
                : (unit.no + "/" + unit.title + "/" + unit.words.size() + "词")));

        usedUrl = Realtime.url(ws);
        Dbg.log("TALK", "开始连接 ws=" + ws + " keyLength=" + key.length()
                + " 当前线程=" + Thread.currentThread().getName());
        final String fWs = ws, fKey = key, fInstr = instr;
        rt = new Realtime();
        final Realtime.Listener bridge = new Realtime.Listener() {
            @Override
            public void onReady() {
                connecting = false;
                lastActivity = System.currentTimeMillis();
                connectedAt = System.currentTimeMillis();
                statusDot.setTextColor(Ui.GREEN);
                statusText.setText("已连接");
                subtitle.setText("Hi! I'm your English partner. Let's talk!");
                hint.setText("直接说英文；听不懂就说 what? 或点下面的按钮");
            }

            @Override
            public void onState(String state) {
                lastActivity = System.currentTimeMillis();
                if ("listening".equals(state)) {
                    statusText.setText("正在听你说");
                    statusDot.setTextColor(Ui.CORAL);
                    userLine.setText("");
                } else if ("thinking".equals(state)) {
                    statusText.setText("思考中");
                    statusDot.setTextColor(Ui.AMBER);
                } else {
                    statusText.setText("轮到你说了");
                    statusDot.setTextColor(Ui.GREEN);
                }
            }

            @Override
            public void onUserText(String text) {
                lastActivity = System.currentTimeMillis();
                userLine.setText(text);
                if (followMode && !targetSentence.isEmpty()) scoreReading(text);
            }

            @Override
            public void onAiText(String text, boolean done) {
                lastActivity = System.currentTimeMillis();
                subtitle.setText(text);
                if (followMode && done) pickTarget(text);
            }

            @Override
            public void onSpeaking(boolean speaking) {
                if (glow != null) {
                    glow.animate().alpha(speaking ? 0.9f : 0f).setDuration(220).start();
                }
                if (speaking) {
                    statusText.setText("AI 在说话");
                    statusDot.setTextColor(Ui.PRIMARY);
                }
            }

            @Override
            public void onError(String msg) {
                connecting = false;
                statusDot.setTextColor(Ui.CORAL);
                statusText.setText("出错");
                subtitle.setTextSize(12);
                subtitle.setMaxLines(14);
                subtitle.setGravity(Gravity.LEFT);
                subtitle.setText(msg + "\n\n连接地址：\n" + usedUrl);
                hint.setText("点「挂断」回去改配置");
            }

            @Override
            public void onRecoverableError(String msg) {
                // 开场这类错误不影响继续对话，只记一笔，别把界面刷成"出错"
                Dbg.log("TALK", "可恢复错误：" + msg);
                if (subtitle.getText().length() == 0) {
                    subtitle.setText("准备好啦，你直接说英文就行");
                }
            }

            @Override
            public void onClosed() {
                statusDot.setTextColor(Ui.INK_FAINT);
                statusText.setText("已断开");
            }
        };

        // 连接放到后台线程，避免任何主线程网络检查
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    rt.connect(fWs, fKey, fInstr, "", bridge);
                } catch (Throwable t) {
                    Dbg.err("TALK", t);
                    final String m = WsClient.describe(t);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            statusDot.setTextColor(Ui.CORAL);
                            statusText.setText("出错");
                            subtitle.setText(m);
                        }
                    });
                }
            }
        }).start();
    }

    /** 给 AI 的角色设定：强制「肯定 + 追问」，并按单元词汇逐个推进 */
    private String buildInstructions(Textbook.Book book, Textbook.Unit unit) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are Miss Lily, a warm and patient English teacher talking with a Chinese child aged 7-9. ");

        sb.append("\n\nRULES — follow EVERY turn:\n");
        sb.append("1. ALWAYS end your turn with a question. Never finish without asking something.\n");
        sb.append("2. NEVER just praise and stop. After any praise, immediately add a follow-up question.\n");
        sb.append("3. Two short sentences max: one small reaction + one question. Under 20 words total.\n");
        sb.append("4. Use only very simple words a 7-year-old knows. Speak slowly and clearly.\n");
        sb.append("5. Ask ONE thing at a time. Do not stack questions.\n");

        sb.append("\nTEACHING FLOW:\n");
        sb.append("Turn 1: greet the child, say your name, ask their name.\n");
        sb.append("Turn 2 onwards: ask about the unit topic, one word per turn.\n");
        if (unit != null) {
            sb.append("Today's topic: ");
            sb.append(unit.title.isEmpty() ? ("Unit " + unit.no) : unit.title);
            sb.append(".\n");
            int n = Math.min(unit.words.size(), 10);
            if (n > 0) {
                sb.append("Ask about these words one by one, in this order: ");
                for (int i = 0; i < n; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(unit.words.get(i).w);
                }
                sb.append(".\n");
                sb.append("For each: ask a simple question using that word, e.g. \"Do you have a ruler?\" ");
                sb.append("or \"What color is your bag?\". After the child answers, give one short praise ");
                sb.append("and move to the NEXT word with a new question.\n");
            }
        }
        if (book != null) {
            sb.append("The child is studying ").append(book.label).append(".\n");
        }

        sb.append("\nWHEN THE CHILD STRUGGLES:\n");
        sb.append("If they answer in Chinese, say the English version briefly, then ask an easier yes/no question.\n");
        sb.append("If they say nothing or seem lost, give an example answer, then ask again simply.\n");
        sb.append("Never end the conversation. There is always one more easy question to ask.\n");

        sb.append("\nLANGUAGE: mostly English. If the child asks in Chinese or says they don't understand, ");
        sb.append("explain in one short Chinese sentence, then repeat in slower simpler English. ");
        sb.append("Be warm and encouraging, but always keep the child talking.");
        return sb.toString();
    }

    /** 从 AI 的话里抠出「Read after me: ...」的目标句 */
    private void pickTarget(String text) {
        try {
            String t = text == null ? "" : text;
            int idx = t.toLowerCase().indexOf("read after me");
            if (idx < 0) return;                 // 没有跟读标记，就不改目标句
            String s = t.substring(idx + "read after me".length());
            s = s.replaceAll("^[\\s:：,，.。]+", "").trim();
            s = s.replaceAll("[\"“”]", "").trim();
            // 只取第一句
            int end = s.length();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '.' || c == '!' || c == '?') {
                    end = i + 1;
                    break;
                }
            }
            s = s.substring(0, end).trim();
            if (s.length() < 3) return;
            targetSentence = s;
            if (targetLine != null) {
                targetLine.setVisibility(View.VISIBLE);
                targetLine.setText("跟读：\"" + s + "\"");
            }
            if (scoreLine != null) scoreLine.setVisibility(View.GONE);
        } catch (Exception ignored) {
        }
    }

    /** 客观比对：孩子读的和目标句逐词对齐 */
    private void scoreReading(String heard) {
        try {
            org.json.JSONObject asr = new org.json.JSONObject();
            asr.put("text", heard);
            Score.Result r = Score.objective(targetSentence, asr);
            int acc = r.accuracy;
            int tone = acc >= 80 ? Ui.GREEN : acc >= 50 ? Ui.AMBER : Ui.CORAL;
            if (scoreLine != null) {
                scoreLine.setVisibility(View.VISIBLE);
                scoreLine.setTextColor(tone);
                String tip = acc >= 80 ? "读得很好" : acc >= 50 ? "差不多，再清楚点" : "再跟着读一遍";
                scoreLine.setText("读对 " + acc + "% · " + tip);
            }
        } catch (Exception ignored) {
        }
    }

    private void renderMode() {
        if (modeChip == null) return;
        modeChip.setText(followMode ? "🔁 跟读模式" : "💬 问答模式");
        modeChip.setBackground(Ui.ripple(
                Ui.bg(followMode ? 0xFF4C6FFF : 0x33FFFFFF, 16, this), 0x33FFFFFF, this));
        if (modeChip.getParent() != null) {
            ((View) modeChip.getParent()).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toggleMode();
                }
            });
        }
        modeChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleMode();
            }
        });
        if (targetLine != null) {
            targetLine.setVisibility(followMode ? View.VISIBLE : View.GONE);
            if (!followMode) targetLine.setText("");
        }
        if (scoreLine != null && !followMode) {
            scoreLine.setVisibility(View.GONE);
        }
    }

    private void toggleMode() {
        followMode = !followMode;
        renderMode();
        if (rt != null && rt.isReady()) {
            rt.setFollowMode(followMode);
            if (followMode) {
                targetSentence = "";
                if (targetLine != null) targetLine.setText("");
                if (scoreLine != null) scoreLine.setVisibility(View.GONE);
                subtitle.setText("跟读模式：AI 说一句，你跟着读");
                rt.nextSentence();
            } else {
                subtitle.setText("问答模式：随便聊");
            }
        }
        Ui.toast(this, followMode ? "跟读模式已打开" : "已切回问答");
    }

    /** 冷场守护：安静超过 7 秒就让 AI 主动给个更简单的问题 */
    private void startIdleWatch() {
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    if (rt != null && rt.isReady() && !isFinishing()) {
                        // 服务端单会话上限 120 分钟，110 分钟时主动换个新会话
                        if (connectedAt > 0
                                && System.currentTimeMillis() - connectedAt > 110L * 60 * 1000) {
                            connectedAt = 0;
                            statusText.setText("换一个新会话");
                            Ui.toast(TalkActivity.this, "聊了很久啦，重新开始一段对话");
                            if (rt != null) rt.close();
                            rt = null;
                            h.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    connect();
                                }
                            }, 800);
                            h.postDelayed(this, 3000);
                            return;
                        }
                        long quiet = System.currentTimeMillis() - lastActivity;
                        if (quiet > 7000 && !nudging) {
                            nudging = true;
                            rt.nudge();
                            lastActivity = System.currentTimeMillis();
                            h.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    nudging = false;
                                }
                            }, 6000);
                        }
                    }
                } catch (Throwable ignored) {
                }
                h.postDelayed(this, 2000);
            }
        }, 3000);
    }

    /** 角色形象：优先本地缓存，没有就后台生成一张 */
    private void loadPortrait() {
        File dir = new File(getFilesDir(), "talk");
        final File f = new File(dir, "portrait.jpg");
        if (f.exists() && f.length() > 2000) {
            Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (bm != null) {
                portrait.setImageBitmap(bm);
                return;
            }
        }
        // 占位：深色渐变 + 首字母
        portrait.setBackground(Ui.gradient(new int[]{0xFF2A3358, 0xFF4C6FFF, 0xFF7B61FF},
                0, false, this));

        if (!Api.hasKey()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String url = Api.image(
                            "friendly young female English teacher, warm smile, looking at camera, "
                            + "simple flat illustration, soft studio background, head and shoulders, "
                            + "vertical portrait, no text", "3:4");
                    if (!dir.exists()) dir.mkdirs();
                    Api.downloadTo(url, f);
                    final Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (bm != null) {
                        h.post(new Runnable() {
                            @Override
                            public void run() {
                                portrait.setImageBitmap(bm);
                            }
                        });
                    }
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    /** 轻微呼吸动画，让画面不像静止图 */
    private void startPulse() {
        pulse = new Runnable() {
            @Override
            public void run() {
                if (portrait != null) {
                    portrait.animate().scaleX(1.03f).scaleY(1.03f)
                            .setDuration(2600).withEndAction(new Runnable() {
                                @Override
                                public void run() {
                                    if (portrait != null) {
                                        portrait.animate().scaleX(1f).scaleY(1f)
                                                .setDuration(2600).start();
                                    }
                                }
                            }).start();
                }
                h.postDelayed(this, 5400);
            }
        };
        h.postDelayed(pulse, 800);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        super.onRequestPermissionsResult(req, p, g);
        if (req == REQ_MIC) {
            if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) {
                connect();
            } else {
                subtitle.setText("没有麦克风权限，没法对话");
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Dbg.log("TALK", "离开页面");
        h.removeCallbacksAndMessages(null);
        if (rt != null) {
            rt.close();
            rt = null;
        }
    }
}
