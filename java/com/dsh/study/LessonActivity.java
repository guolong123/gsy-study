package com.dsh.study;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

/**
 * 课堂模式：按教案一步步走。
 * 每步 TTS 念 say，屏幕渲染 show，按 wait 决定怎么推进。
 */
public class LessonActivity extends Activity {

    static final int REQ_MIC = 401;

    Textbook.Book book;
    Textbook.Unit unit;
    JSONObject lesson;
    JSONArray steps;
    int idx = 0;

    LinearLayout content, actionBox;
    TextView progressText, statusText;
    ProgressBar busy;
    ScrollView scroll;
    LinearLayout loadingView;
    TextView loadingPhase, loadingSub, logView;
    ScrollView logScroll;
    LinearLayout loadingBar;

    volatile int token = 0;
    MediaRecorder recorder;
    File recFile;
    final Handler h = new Handler(Looper.getMainLooper());
    boolean recording = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Keys.useSubject("english");
        Ui.theme(this);

        book = Textbook.load(this, Textbook.currentSlug(this));
        unit = book == null ? null : book.unit(Textbook.currentUnit(this));
        if (book == null || unit == null) {
            Ui.toast(this, "还没有选单元");
            finish();
            return;
        }

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        // 顶栏
        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.hero(this, 22, true));
        head.setPadding(Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        TextView back = Ui.text(this, "‹", 30, 0xFFFFFFFF);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);

        LinearLayout hcol = Ui.column(this);
        TextView title = Ui.text(this, "课堂 · " + (unit.title.isEmpty()
                ? "Unit " + unit.no : unit.title), 16, 0xFFFFFFFF);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hcol.addView(title);
        progressText = Ui.text(this, "", 11, 0xB3FFFFFF);
        hcol.addView(progressText);
        head.addView(hcol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView redo = Ui.text(this, "重做", 12, 0xFFFFFFFF);
        redo.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 16, this), 0x33FFFFFF, this));
        redo.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        redo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmRedo();
            }
        });
        head.addView(redo);
        root.addView(head, Ui.matchWrap());

        // 正文：内容滚动 + 居中的准备中视图
        FrameLayout bodyWrap = new FrameLayout(this);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = Ui.column(this);
        content.setGravity(Gravity.CENTER);
        int p = Ui.dp(this, 18);
        content.setPadding(p, p, p, Ui.dp(this, 20));
        scroll.addView(content, Ui.matchWrap());
        bodyWrap.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        loadingView = buildLoading();
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        llp.gravity = Gravity.CENTER;
        bodyWrap.addView(loadingView, llp);

        root.addView(bodyWrap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // 底部
        LinearLayout bottom = Ui.column(this);
        bottom.setBackgroundColor(0xFFFFFFFF);
        bottom.setElevation(Ui.dp(this, 12));
        bottom.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 14));

        statusText = Ui.text(this, "", 12, Ui.INK_FAINT);
        statusText.setGravity(Gravity.CENTER);
        bottom.addView(statusText, Ui.matchWrap());
        Ui.margin(statusText, 0, 0, 0, 8, this);

        busy = new ProgressBar(this);
        busy.setVisibility(View.GONE);
        busy.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        bottom.addView(busy, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        Ui.margin(busy, 0, 0, 0, 6, this);

        actionBox = Ui.row(this);
        bottom.addView(actionBox, Ui.matchWrap());
        root.addView(bottom, Ui.matchWrap());

        setContentView(root);

        Media.stop();      // 从别的页面过来时，先把残留的声音停掉
        loadLesson();
    }

    /** 居中的「准备中」视图 */
    private LinearLayout buildLoading() {
        LinearLayout v = Ui.column(this);
        v.setGravity(Gravity.CENTER);
        v.setPadding(Ui.dp(this, 32), 0, Ui.dp(this, 32), 0);
        v.setVisibility(View.GONE);

        TextView icon = Ui.text(this, "📖", 44, Ui.PRIMARY);
        icon.setGravity(Gravity.CENTER);
        v.addView(icon, Ui.matchWrap());
        Ui.margin(icon, 0, 0, 0, 18, this);

        TextView t = Ui.text(this, "正在为这一课做准备", 17, Ui.INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        v.addView(t, Ui.matchWrap());

        String unitName = unit == null ? "" : (unit.title.isEmpty()
                ? "Unit " + unit.no : unit.title);
        TextView sub = Ui.text(this, unitName, 13, Ui.PRIMARY);
        sub.setGravity(Gravity.CENTER);
        v.addView(sub, Ui.matchWrap());
        Ui.margin(sub, 0, 6, 0, 0, this);

        TextView desc = Ui.text(this,
                "老师正在按单元内容编排这堂课\n通常 30–60 秒",
                12, Ui.INK_FAINT);
        desc.setGravity(Gravity.CENTER);
        desc.setLineSpacing(Ui.dp(this, 4), 1f);
        v.addView(desc, Ui.matchWrap());
        Ui.margin(desc, 0, 16, 0, 0, this);

        loadingPhase = Ui.text(this, "正在备课", 13, Ui.PRIMARY);
        loadingPhase.setGravity(Gravity.CENTER);
        loadingPhase.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        v.addView(loadingPhase, Ui.matchWrap());
        Ui.margin(loadingPhase, 0, 16, 0, 0, this);

        loadingSub = Ui.text(this, "", 11.5f, Ui.INK_FAINT);
        loadingSub.setGravity(Gravity.CENTER);
        v.addView(loadingSub, Ui.matchWrap());
        Ui.margin(loadingSub, 0, 5, 0, 0, this);

        loadingBar = Ui.progress(this, 0f, Ui.PRIMARY, 6);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                Ui.dp(this, 160), Ui.dp(this, 6));
        blp.topMargin = Ui.dp(this, 10);
        blp.gravity = Gravity.CENTER;
        loadingBar.setVisibility(View.GONE);
        v.addView(loadingBar, blp);

        // 备课日志（每行一次工具调用）
        logView = Ui.text(this, "", 10, 0xFF8A94A6);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        logView.setLineSpacing(Ui.dp(this, 2), 1f);
        logView.setGravity(Gravity.START);

        logScroll = new ScrollView(this);
        logScroll.setVisibility(View.GONE);
        logScroll.setBackground(Ui.bg(0xFFF7F9FD, 10, this));
        int lp = Ui.dp(this, 10);
        logScroll.setPadding(lp, lp, lp, lp);
        logScroll.addView(logView, Ui.matchWrap());
        LinearLayout.LayoutParams lgp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 120));
        lgp.topMargin = Ui.dp(this, 16);
        v.addView(logScroll, lgp);

        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                Ui.dp(this, 30), Ui.dp(this, 30));
        plp.topMargin = Ui.dp(this, 18);
        plp.gravity = Gravity.CENTER;
        v.addView(pb, plp);

        return v;
    }

    private void showLoading(boolean show) {
        if (loadingView != null) loadingView.setVisibility(show ? View.VISIBLE : View.GONE);
        if (scroll != null) scroll.setVisibility(show ? View.INVISIBLE : View.VISIBLE);
    }

    /** 重做教案：清掉缓存重新生成 */
    private void confirmRedo() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("重新生成这一课的教案？")
                .setMessage("会清掉当前教案，重新设计步骤（约 10–30 秒），配图会复用。")
                .setPositiveButton("重做", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        Lesson.clearOne(LessonActivity.this, book.slug, unit.no);
                        LessonJob.clear();
                        steps = null;
                        lesson = null;
                        idx = 0;
                        if (progressText != null) progressText.setText("");
                        content.removeAllViews();
                        loadLesson();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ------------------------------------------------------------ 加载教案

    private void loadLesson() {
        content.removeAllViews();
        busy.setVisibility(View.GONE);
        statusText.setTextColor(Ui.INK_FAINT);
        statusText.setText("");

        String key = LessonJob.keyOf(book.slug, unit.no);

        // 已有教案缓存：直接上课
        JSONObject cached = Lesson.load(this, book.slug, unit.no);
        if (cached != null) {
            lesson = cached;
            steps = cached.optJSONArray("steps");
            showLoading(false);
            idx = 0;
            renderStep();
            return;
        }

        if (!Api.hasKey()) {
            showLoading(false);
            statusText.setText("先在设置里填 API Key 才能生成教案");
            return;
        }

        // 后台任务：切后台 / 转屏都不会断
        LessonJob.State st = LessonJob.get();
        if (st == null || !key.equals(st.key)) {
            LessonJob.start(this, book, unit);
            st = LessonJob.get();
        }
        showLoading(true);
        pollJob(key);
    }

    /** 轮询后台准备进度 */
    private void pollJob(final String key) {
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) return;
                LessonJob.State st = LessonJob.get();
                if (st == null || !key.equals(st.key)) {
                    showLoading(false);
                    statusText.setTextColor(Ui.DANGER);
                    statusText.setText("任务已取消");
                    return;
                }
                updateLoading(st);
                if (st.running) {
                    h.postDelayed(this, 600);
                    return;
                }
                if (!st.error.isEmpty()) {
                    showLoading(false);
                    statusText.setTextColor(Ui.DANGER);
                    String msg = st.error == null ? "" : st.error;
                    if (msg.length() > 80) msg = msg.substring(0, 80) + "…";
                    statusText.setText("教案生成失败：" + msg + "\n再点一次「开始上课」重试");
                    return;
                }
                if (st.lesson == null) {
                    showLoading(false);
                    statusText.setText("教案是空的");
                    return;
                }
                lesson = st.lesson;
                steps = st.lesson.optJSONArray("steps");
                showLoading(false);
                idx = 0;
                renderStep();
            }
        }, 400);
    }

    /** 更新等待卡上的进度 */
    private void updateLoading(LessonJob.State st) {
        if (loadingPhase == null) return;
        String p = st.phase;
        if (st.total == 100) {
            p = p + "　" + st.done + "%";
        } else if (st.total > 1) {
            p = p + "　" + st.done + "/" + st.total;
        }
        loadingPhase.setText(p);

        // 日志
        boolean showLog = Pref.getBool(Keys.lessonLog(), true);
        if (logScroll != null) {
            boolean vis = showLog && !st.logs.isEmpty();
            logScroll.setVisibility(vis ? View.VISIBLE : View.GONE);
            if (vis) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < st.logs.size(); i++) {
                    sb.append(st.logs.get(i)).append('\n');
                }
                logView.setText(sb.toString().trim());
                final ScrollView fs = logScroll;
                logScroll.post(new Runnable() {
                    @Override
                    public void run() {
                        fs.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }
        }
        // 副标题：已经产出多少内容
        if (loadingSub != null) {
            int steps = 0;
            try {
                steps = st.lesson == null ? 0
                        : st.lesson.optJSONArray("steps") == null ? 0
                        : st.lesson.optJSONArray("steps").length();
            } catch (Exception ignored) {
            }
            loadingSub.setText(st.phase.startsWith("正在准备配图")
                    ? "教案已完成，正在画配图"
                    : (steps > 0 ? "已编排 " + steps + " 步" : ""));
        }
        if (loadingBar != null) {
            loadingBar.setVisibility(st.total > 1 ? View.VISIBLE : View.GONE);
            Ui.setProgress(loadingBar, st.progress());
        }
    }

    // ------------------------------------------------------------ 渲染一步

    private void renderStep() {
        if (steps == null || steps.length() == 0) {
            statusText.setText("教案是空的");
            return;
        }
        if (idx >= steps.length()) {
            done();
            return;
        }
        final JSONObject step = steps.optJSONObject(idx);
        if (step == null) {
            idx++;
            renderStep();
            return;
        }

        progressText.setText((idx + 1) + " / " + steps.length());
        content.removeAllViews();
        content.addView(stepBadge(step.optString("phase", "")), Ui.matchWrap());
        Ui.margin(content.getChildAt(content.getChildCount() - 1), 0, 0, 0, 14, this);

        JSONArray showArr = step.optJSONArray("show");
        if (showArr == null || showArr.length() == 0) {
            LinearLayout tip = Ui.card(this);
            tip.addView(Ui.body(this, "这一步没有内容，可能是生成时中断了。\n点右上角「重做」重新生成这一课。"));
            content.addView(tip, Ui.matchWrap());
            buildActions("tap");
            return;
        }

        LessonView.render(this, content, step.optJSONArray("show"), lesson, new LessonView.OnAnswer() {
            @Override
            public void onAnswered(boolean correct) {
                statusText.setText(correct ? "✓ 答对了" : "再看看，正确答案已标绿");
                statusText.setTextColor(correct ? Ui.GREEN : Ui.DANGER);
                if (correct) h.postDelayed(nextRunnable, 900);
            }
        });

        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_UP);
            }
        });

        // 有跟读目标就念目标句：听到的和屏幕上要跟读的必须是同一句
        String target = currentTarget();
        speak(target.isEmpty() ? step.optString("say", "") : target);
        buildActions(step.optString("wait", "tap"));
    }

    private View stepBadge(String phase) {
        String name;
        switch (phase) {
            case "warmup": name = "准备"; break;
            case "teach":  name = "学新词"; break;
            case "quiz":   name = "小测"; break;
            case "speak":  name = "跟读"; break;
            case "summary": name = "总结"; break;
            default: name = phase.isEmpty() ? "课堂" : phase;
        }
        TextView t = Ui.chip(this, name, Ui.PRIMARY_SOFT, Ui.PRIMARY);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        return t;
    }

    /** 按 wait 类型放按钮 */
    private void buildActions(String wait) {
        actionBox.removeAllViews();
        statusText.setTextColor(Ui.INK_FAINT);
        if (idx >= steps.length() - 1) statusText.setText("最后一步了");
        else statusText.setText("");

        boolean hasTarget = !currentTarget().isEmpty();
        if ("speak".equals(wait) && hasTarget) {
            Button mic = Ui.button(this, "🎤 跟读这句", Ui.CORAL);
            mic.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startFollow();
                }
            });
            actionBox.addView(mic, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));
            Button skip = Ui.buttonSoft(this, "跳过", Ui.INK_SUB);
            skip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    next();
                }
            });
            actionBox.addView(skip, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 0.5f));
            Ui.margin(skip, 8, 0, 0, 0, this);
            return;
        }

        if ("answer".equals(wait)) {
            // 提示放在 statusText，actionBox 里只放按钮（水平布局里不能混 wrap 和 MATCH_PARENT）
            statusText.setText("点上面的选项作答");
            Button skip = Ui.buttonSoft(this, "跳过这题", Ui.INK_SUB);
            skip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    next();
                }
            });
            actionBox.addView(skip, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 44)));
            return;
        }

        if ("none".equals(wait)) {
            h.postDelayed(nextRunnable, 1500);
            return;
        }

        Button next = Ui.button(this, "继续 ›", Ui.PRIMARY);
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                next();
            }
        });
        actionBox.addView(next, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)));
    }

    private final Runnable nextRunnable = new Runnable() {
        @Override
        public void run() {
            next();
        }
    };

    private void next() {
        h.removeCallbacks(nextRunnable);
        stopPlayback();
        idx++;
        renderStep();
    }

    private void done() {
        // 走完整堂课，打卡 +1 分（同一天只加一次）
        try {
            org.json.JSONObject r = new org.json.JSONObject();
            r.put("type", "lesson");
            r.put("time", System.currentTimeMillis());
            r.put("slug", book.slug);
            r.put("unit", unit.no);
            r.put("unitTitle", unit.title);
            r.put("steps", steps == null ? 0 : steps.length());
            Rec.save(this, r);
        } catch (Exception ignored) {
        }
        final int gained = DailyTask.completeLesson(this);
        if (gained >= 0) {
            Ui.toast(this, "今日任务 +1 分（累计 " + gained + " 分）");
        }
        content.removeAllViews();
        progressText.setText(steps.length() + " / " + steps.length());
        LinearLayout c = Ui.card(this);
        c.setGravity(Gravity.CENTER);
        c.setPadding(Ui.dp(this, 20), Ui.dp(this, 30), Ui.dp(this, 20), Ui.dp(this, 30));
        TextView t = Ui.h2(this, "这一课学完了 🎉");
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        TextView s = Ui.body(this, lesson.optString("goal", ""));
        s.setGravity(Gravity.CENTER);
        c.addView(s, Ui.matchWrap());
        Ui.margin(s, 0, 10, 0, 0, this);
        content.addView(c, Ui.matchWrap());

        actionBox.removeAllViews();
        Button again = Ui.button(this, "再上一遍", Ui.PRIMARY);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                idx = 0;
                renderStep();
            }
        });
        actionBox.addView(again, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));
        Button talk = Ui.buttonSoft(this, "去自由对话", Ui.CORAL);
        talk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new android.content.Intent(LessonActivity.this, TalkActivity.class));
            }
        });
        actionBox.addView(talk, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));
        Ui.margin(again, 0, 0, 4, 0, this);
        Ui.margin(talk, 4, 0, 0, 0, this);
        statusText.setText("可以再练一遍，或者和 AI 自由聊");
    }

    // ------------------------------------------------------------ 语音

    private void speak(String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (!Api.hasKey()) return;
        final int myToken = ++token;
        stopPlayback();
        final String voice = Voice.current(this);
        final float speed = Voice.speed();
        final File f = Media.ttsFile(this, text, voice, speed);
        if (Media.ready(f)) {
            Media.play(f);
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Api.Speech sp = Api.tts(text, voice, speed);
                    java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
                    fos.write(sp.audio);
                    fos.flush();
                    fos.close();
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            if (myToken != token) return;   // 已经翻到下一步了
                            play(f);
                        }
                    });
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    /** 统一用全局单例播放，任何新播放都会停掉上一段，避免两个声音叠在一起 */
    private void play(File f) {
        Media.play(f);
    }

    private void stopPlayback() {
        Media.stop();
    }

    // ------------------------------------------------------------ 跟读

    private void startFollow() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (recording) {
            stopFollow();
            return;
        }
        stopPlayback();
        try {
            recFile = Media.newRecFile(this, "lesson");
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setOutputFile(recFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            recording = true;
            statusText.setTextColor(Ui.CORAL);
            statusText.setText("● 录音中…读完再点一次");
            ((Button) actionBox.getChildAt(0)).setText("⏹ 停止并评分");
        } catch (Exception e) {
            statusText.setText("录音失败：" + e.getMessage());
        }
    }

    private void stopFollow() {
        try {
            recorder.stop();
            recorder.release();
        } catch (Exception ignored) {
        }
        recorder = null;
        recording = false;
        statusText.setTextColor(Ui.INK_FAINT);
        statusText.setText("正在评分…");

        final String target = currentTarget();
        if (target.isEmpty()) {
            statusText.setTextColor(Ui.INK_FAINT);
            statusText.setText("这一步没有跟读句，继续下一步");
            h.postDelayed(nextRunnable, 600);
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] audio = java.nio.file.Files.readAllBytes(recFile.toPath());
                    JSONObject asr = Api.asr(audio, "en");
                    final Score.Result r = Score.objective(target, asr);
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            int tone = r.accuracy >= 80 ? Ui.GREEN
                                    : r.accuracy >= 50 ? Ui.AMBER : Ui.DANGER;
                            statusText.setTextColor(tone);
                            statusText.setText("读对 " + r.accuracy + "%"
                                    + (r.accuracy >= 70 ? "　很好，继续" : "　再读一次会更棒"));
                            if (r.accuracy >= 70) {
                                h.postDelayed(nextRunnable, 1200);
                            } else {
                                restoreMic();
                            }
                        }
                    });
                } catch (final Exception e) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            statusText.setText("识别失败：" + e.getMessage());
                            restoreMic();
                        }
                    });
                }
            }
        }).start();
    }

    private void restoreMic() {
        if (actionBox.getChildCount() > 0 && actionBox.getChildAt(0) instanceof Button) {
            ((Button) actionBox.getChildAt(0)).setText("🎤 跟读这句");
        }
    }

    /**
     * 当前步骤的跟读目标句：只认 target 块。
     * 不要回退到 say —— say 是给 AI 念的话，和屏幕上的目标句经常不是一回事，
     * 拿它比对会莫名其妙判 0 分。
     */
    private String currentTarget() {
        try {
            JSONObject step = steps.optJSONObject(idx);
            if (step == null) return "";
            JSONArray show = step.optJSONArray("show");
            for (int i = 0; show != null && i < show.length(); i++) {
                JSONObject b = show.optJSONObject(i);
                if (b != null && "target".equals(b.optString("type"))) {
                    return b.optString("text", "").trim();
                }
            }
            return "";
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        super.onRequestPermissionsResult(req, p, g);
        if (req == REQ_MIC && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) {
            startFollow();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从后台回来：任务可能已经跑完或还在跑，重新接上
        if (steps == null || steps.length() == 0) {
            String key = LessonJob.keyOf(book.slug, unit.no);
            LessonJob.State st = LessonJob.get();
            if (st != null && key.equals(st.key)) {
                if (st.running) {
                    showLoading(true);
                    pollJob(key);
                } else if (st.lesson != null) {
                    lesson = st.lesson;
                    steps = st.lesson.optJSONArray("steps");
                    showLoading(false);
                    idx = 0;
                    renderStep();
                }
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        token++;                       // 让还在生成的 TTS 回调失效
        h.removeCallbacksAndMessages(null);
        stopPlayback();
        try {
            if (recorder != null) {
                recorder.stop();
                recorder.release();
            }
        } catch (Exception ignored) {
        }
        recorder = null;
        Media.stop();
    }
}
