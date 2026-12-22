package com.dsh.study;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.Charset;

/**
 * 阅读页：看图读文、朗读（逐词高亮）、跟读评分。
 */
public class ReadingActivity extends Activity {

    static final int REQ_RECORD = 101;

    JSONObject article;
    TextView body, status;
    ImageView cover;
    Button btnRead, btnFollow, btnAgain;
    ProgressBar pb;

    MediaPlayer player;
    MediaRecorder recorder;
    File recFile;
    Handler h = new Handler(Looper.getMainLooper());
    JSONArray ttsWords = new JSONArray();
    int lastHighlight = -1;
    /** 字幕时间轴 / 实际音频时长 的缩放系数（1.0 = 一致） */
    double timeScale = 1.0;
    /** 这篇课文的 TTS 结果（含逐词时间），复用避免重复合成 */
    Api.Speech cachedSpeech;
    /** 录音遮罩 + 识别遮罩 */
    android.app.Dialog asrDlg;
    LinearLayout recBar;
    TextView recBarTimer;

    /** 录音计时器 */
    long recStart = 0;
    Runnable recTicker;
    Runnable ticker;

    String articleText = "";
    /** 阅读理解的作答情况，全部答完才给每日任务的阅读打卡 */
    final java.util.Set<Integer> answeredQ = new java.util.HashSet<>();
    int totalQ = 0;
    boolean readingAwarded = false;
    boolean isSample = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Pref.init(this);

        String path = getIntent().getStringExtra("file");
        boolean sample = getIntent().getBooleanExtra("sample", false);
        String inline = getIntent().getStringExtra("article");
        try {
            byte[] b;
            if (inline != null && !inline.trim().isEmpty()) {
                article = new JSONObject(inline);
                b = null;
            } else if (sample) {
                java.io.InputStream in = getAssets().open("subjects/english/sample.json");
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                b = bo.toByteArray();
            } else {
                b = java.nio.file.Files.readAllBytes(new File(path).toPath());
            }
            if (article == null) {
                article = new JSONObject(new String(b, Charset.forName("UTF-8")));
            }
        } catch (Exception e) {
            Ui.toast(this, "打不开这篇文章");
            finish();
            return;
        }
        if (sample) isSample = true;
        articleText = article.optString("text", "");

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(MainActivity.C_BG);

        // 顶栏（渐变，圆角下沿）
        LinearLayout header = Ui.row(this);
        header.setBackground(Ui.hero(this, 22, true));
        header.setPadding(Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14));
        TextView back = Ui.text(this, "‹", 30, 0xFFFFFFFF);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        header.addView(back);

        LinearLayout hcol = Ui.column(this);
        TextView ht = Ui.text(this, article.optString("title", "阅读"), 16, 0xFFFFFFFF);
        ht.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.BOLD));
        ht.setSingleLine(true);
        ht.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hcol.addView(ht);
        // unitTitle 本身常已含 "Unit 3"，别重复拼
        String ut = article.optString("unitTitle", "").trim();
        String sub = ut.isEmpty() ? ("Unit " + article.optInt("unit", 1))
                : (ut.toLowerCase().startsWith("unit") ? ut
                : "Unit " + article.optInt("unit", 1) + " · " + ut);
        TextView hs = Ui.text(this, sub, 11, 0xB3FFFFFF);
        hs.setSingleLine(true);
        hs.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hcol.addView(hs);
        header.addView(hcol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        // 同一单元可能有很多篇：直接在这里翻
        final java.util.List<File> versions = Daily.versions(this,
                article.optString("bookSlug", ""), article.optInt("unit", 1));
        if (versions.size() > 1) {
            int cur = 0;
            for (int i = 0; i < versions.size(); i++) {
                if (versions.get(i).getAbsolutePath().equals(path)) {
                    cur = i;
                    break;
                }
            }
            LinearLayout nav = Ui.row(this);
            nav.setBackground(Ui.bg(0x33FFFFFF, 18, this));
            nav.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2));

            final int curIdx = cur;
            TextView prev = Ui.text(this, "‹", 20, 0xFFFFFFFF);
            prev.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
            TextView idx = Ui.text(this, (cur + 1) + "/" + versions.size(), 11, 0xFFFFFFFF);
            TextView next = Ui.text(this, "›", 20, 0xFFFFFFFF);
            next.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);

            prev.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (curIdx + 1 < versions.size()) openVersion(versions.get(curIdx + 1));
                }
            });
            next.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (curIdx - 1 >= 0) openVersion(versions.get(curIdx - 1));
                }
            });
            nav.addView(prev);
            nav.addView(idx);
            nav.addView(next);
            header.addView(nav);
        }
        root.addView(header, Ui.matchWrap());

        // 内容：宽屏（平板/横屏）左图右文双栏，窄屏单栏竖排
        final boolean wide = Ui.isWideReader(this);
        final LinearLayout articleCol = Ui.column(this);
        final LinearLayout sideCol = Ui.column(this);
        final LinearLayout tailCol = Ui.column(this);

        if (wide) {
            LinearLayout cols = Ui.row(this);
            cols.setOrientation(LinearLayout.HORIZONTAL);
            ScrollView lsv = new ScrollView(this);
            lsv.addView(sideCol);
            ScrollView rsv = new ScrollView(this);
            rsv.addView(articleCol);
            cols.addView(lsv, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.MATCH_PARENT, 0.9f));
            cols.addView(rsv, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.MATCH_PARENT, 1.2f));
            root.addView(cols, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        } else {
            LinearLayout content = Ui.column(this);
            content.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 20));
            content.addView(sideCol);
            content.addView(articleCol);
            content.addView(tailCol);
            ScrollView sv = new ScrollView(this);
            sv.addView(content);
            root.addView(sv, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        }
        sideCol.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        articleCol.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        tailCol.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 24));

        String img = article.optString("image", "");
        if (!img.isEmpty()) {
            cover = new ImageView(this);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.clipRound(cover, this, 18);
            sideCol.addView(cover, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, wide ? 230 : 190)));
            Ui.margin(cover, 0, 0, 0, 14, this);
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final Bitmap bm = Img.load(img, Ui.dp(ReadingActivity.this, 900));
                    if (bm != null) h.post(new Runnable() {
                        @Override
                        public void run() {
                            cover.setImageBitmap(bm);
                        }
                    });
                }
            }).start();
        }

        TextView meta = Ui.chip(this, article.optString("date", "") + "  ·  Unit "
                + article.optInt("unit", 1), Ui.PRIMARY_SOFT, Ui.PRIMARY);
        articleCol.addView(meta);
        Ui.margin(meta, 0, 0, 0, 10, this);

        body = Ui.text(this, "", 18, 0xFF1B2438);
        body.setTypeface(android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL));
        body.setLineSpacing(Ui.dp(this, 10), 1f);

        TextView tip = Ui.text(this, "点单词查词　·　长按整句翻译", 11, Ui.INK_FAINT);
        articleCol.addView(tip, Ui.matchWrap());
        Ui.margin(tip, 0, 0, 0, 10, this);

        applyBody(-1);
        articleCol.addView(body);
        setupSentenceLongPress();
        Ui.margin(body, 0, 0, 0, 14, this);

        status = Ui.text(this, "", 12.5f, Ui.PRIMARY);
        articleCol.addView(status);
        Ui.margin(status, 0, 0, 0, 12, this);

        pb = new ProgressBar(this);
        pb.setVisibility(View.GONE);
        articleCol.addView(pb);

        // 生词：宽屏放左栏，窄屏放正文后面
        LinearLayout wordsTarget = wide ? sideCol : tailCol;
        JSONArray nw = article.optJSONArray("newWords");
        if (nw != null && nw.length() > 0) {
            wordsTarget.addView(sectionTitle("生词 " + nw.length() + " 个"));
            for (int i = 0; i < nw.length(); i++) {
                JSONObject w = nw.optJSONObject(i);
                if (w == null) continue;
                LinearLayout r = Ui.row(this);
                r.setBackground(Ui.bg(0xFFF7F9FD, 14, this));
                r.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
                TextView en = Ui.text(this, w.optString("w", ""), 15, Ui.INK);
                en.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                        android.graphics.Typeface.BOLD));
                r.addView(en, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                TextView zh = Ui.text(this, w.optString("zh", ""), 12.5f, Ui.INK_SUB);
                zh.setGravity(Gravity.END);
                r.addView(zh);
                r.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Say.word(ReadingActivity.this, w.optString("w", ""));
                    }
                });
                wordsTarget.addView(r, Ui.matchWrap());
                Ui.margin(r, 0, 0, 0, 7, this);
            }
        }

        // 理解题：宽屏跟正文一起，窄屏放最后
        LinearLayout qTarget = wide ? articleCol : tailCol;
        JSONArray qs = article.optJSONArray("questions");
        if (qs != null && qs.length() > 0) {
            totalQ = qs.length();
            qTarget.addView(sectionTitle("读后思考"));
            for (int i = 0; i < qs.length(); i++) {
                JSONObject q = qs.optJSONObject(i);
                if (q == null) continue;
                final String correct = q.optString("answer", "").trim().toUpperCase();

                LinearLayout c = Ui.card(this);
                c.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
                TextView qt = Ui.text(this, (i + 1) + ". " + q.optString("q", ""), 15, Ui.INK);
                qt.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                        android.graphics.Typeface.NORMAL));
                qt.setLineSpacing(Ui.dp(this, 3), 1f);
                c.addView(qt, Ui.matchWrap());
                Ui.margin(qt, 0, 0, 0, 12, this);

                JSONArray opts = q.optJSONArray("options");
                final int count = opts == null ? 0 : opts.length();
                final LinearLayout[] rows = new LinearLayout[count];
                for (int k = 0; k < count; k++) {
                    final int idx = k;
                    LinearLayout orow = Ui.row(this);
                    orow.setBackground(Ui.bg(0xFFF5F7FC, 14, this));
                    orow.setPadding(Ui.dp(this, 10), Ui.dp(this, 11), Ui.dp(this, 10), Ui.dp(this, 11));

                    final TextView letter = Ui.badge(this, String.valueOf((char) ('A' + k)),
                            Ui.WHITE, Ui.PRIMARY, 24);
                    orow.addView(letter);

                    String text = opts.optString(k, "");
                    text = text.replaceFirst("^\\s*[A-Ca-c][.．、)）]\\s*", "");
                    TextView o = Ui.text(this, text, 13.5f, Ui.INK);
                    orow.addView(o, new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                    Ui.margin(o, 10, 0, 0, 0, this);
                    rows[k] = orow;

                    final int qIndex = i;
                    orow.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            gradeQuestion(rows, count, correct, idx);
                            onAnswered(qIndex);
                        }
                    });
                    c.addView(orow, Ui.matchWrap());
                    Ui.margin(orow, 0, 0, 0, 8, this);
                }

                TextView hint = Ui.text(this, "点一个选项作答", 11.5f, Ui.INK_FAINT);
                final TextView answerLine = hint;
                c.addView(answerLine, Ui.matchWrap());
                Ui.margin(answerLine, 0, 4, 0, 0, this);

                qTarget.addView(c, Ui.matchWrap());
                Ui.margin(c, 0, 0, 0, 10, this);
            }
        }

        // 录音条（录音时才显示，不会挡住文章）
        recBar = Ui.row(this);
        recBar.setBackground(Ui.bg(0xFFFFF3F0, 18, this));
        recBar.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        recBar.setVisibility(View.GONE);
        View recDot = new View(this);
        recDot.setBackground(Ui.bg(Ui.DANGER, 5, this));
        recBar.addView(recDot, new LinearLayout.LayoutParams(Ui.dp(this, 9), Ui.dp(this, 9)));
        TextView recLabel = Ui.text(this, "录音中", 12.5f, Ui.DANGER);
        recLabel.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.BOLD));
        recBar.addView(recLabel);
        Ui.margin(recLabel, 8, 0, 0, 0, this);
        recBarTimer = Ui.text(this, "0s", 12.5f, Ui.DANGER);
        recBar.addView(recBarTimer);
        Ui.margin(recBarTimer, 6, 0, 0, 0, this);
        recBar.addView(Ui.column(this), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView recStop = Ui.text(this, "停止并评分", 12.5f, 0xFFFFFFFF);
        recStop.setBackground(Ui.ripple(Ui.bg(Ui.DANGER, 18, this), 0x33FFFFFF, this));
        recStop.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
        recStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (recorder != null) stopRecordingAndScore();
            }
        });
        recBar.addView(recStop);
        root.addView(recBar, Ui.matchWrap());
        Ui.margin(recBar, 10, 0, 10, 8, this);

        // 底部操作栏
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(0xFFFFFFFF);
        bar.setElevation(Ui.dp(this, 12));
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 12));
        btnRead = Ui.button(this, "朗读", Ui.PRIMARY);
        btnFollow = Ui.buttonSoft(this, "跟读", Ui.CORAL);
        btnAgain = Ui.buttonSoft(this, "换一篇", Ui.INK_SUB);
        bar.addView(btnRead, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1.1f));
        bar.addView(btnFollow, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f));
        bar.addView(btnAgain, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f));
        Ui.margin(btnFollow, 8, 0, 0, 0, this);
        Ui.margin(btnAgain, 8, 0, 0, 0, this);
        root.addView(bar, Ui.matchWrap());

        setContentView(root);

        btnRead.setOnClickListener(v -> playOrStop());
        btnFollow.setOnClickListener(v -> {
            if (recorder != null) stopRecordingAndScore();
            else startFollow();
        });
        btnAgain.setOnClickListener(v -> regenerate());
        if (isSample) btnAgain.setVisibility(View.GONE);
    }

    /** 切到同一单元的另一个版本 */
    private void openVersion(File f) {
        try {
            if (player != null) {
                player.stop();
                player.release();
                player = null;
            }
        } catch (Exception ignored) {
        }
        startActivity(new android.content.Intent(this, ReadingActivity.class)
                .putExtra("file", f.getAbsolutePath()));
        finish();
    }

    private View sectionTitle(String s) {
        LinearLayout row = Ui.row(this);
        View bar = new View(this);
        bar.setBackground(Ui.bg(Ui.PRIMARY, 2, this));
        row.addView(bar, new LinearLayout.LayoutParams(Ui.dp(this, 4), Ui.dp(this, 14)));
        TextView t = Ui.text(this, s, 13, Ui.INK);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.BOLD));
        row.addView(t);
        Ui.margin(t, 8, 0, 0, 0, this);
        Ui.margin(row, 0, 12, 0, 10, this);
        return row;
    }

    // ------------------------------------------------------------ 朗读

    private void playOrStop() {
        if (player != null && player.isPlaying()) {
            player.stop();
            btnRead.setText("朗读");
            return;
        }
        final String voice = Voice.current(this);
        final float speed = Voice.speed();
        final File cacheFile = Media.ttsFile(this, articleText, voice, speed);

        // 念过就复用：音频 + 字幕都在本机，不再请求接口
        if (Media.ready(cacheFile)) {
            Api.Speech sp = cachedSpeech;
            if (sp == null) sp = loadSpeech(cacheFile, voice, speed);
            if (sp != null) {
                cachedSpeech = sp;
                startPlayback(cacheFile, sp);
                return;
            }
        }

        btnRead.setEnabled(false);
        status.setText("正在合成语音…");
        final android.app.Dialog ttsLoading = Ui.loading(this, "正在合成朗读",
                "第一次要合成，之后直接用本地缓存");
        new Thread(() -> {
            try {
                Api.Speech sp = Api.tts(articleText, voice, speed);
                java.io.FileOutputStream fos = new java.io.FileOutputStream(cacheFile);
                fos.write(sp.audio);
                fos.flush();
                fos.close();
                saveSpeech(sp, voice, speed);
                h.post(() -> {
                    if (ttsLoading.isShowing()) ttsLoading.dismiss();
                    cachedSpeech = sp;
                    startPlayback(cacheFile, sp);
                });
            } catch (Exception e) {
                h.post(() -> {
                    if (ttsLoading.isShowing()) ttsLoading.dismiss();
                    btnRead.setEnabled(true);
                    status.setTextColor(MainActivity.C_DANGER);
                    status.setText("合成失败：" + e.getMessage());
                });
            }
        }).start();
    }

    /** 字幕时间轴落盘，下次打开 App 也能直接复用 */
    private void saveSpeech(Api.Speech sp, String voice, float speed) {
        try {
            JSONObject o = new JSONObject();
            o.put("lengthMs", sp.lengthMs);
            o.put("words", sp.words);
            java.io.FileOutputStream fos = new java.io.FileOutputStream(
                    Media.ttsWordsFile(this, articleText, voice, speed));
            fos.write(o.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {
        }
    }

    private Api.Speech loadSpeech(File audio, String voice, float speed) {
        try {
            File f = Media.ttsWordsFile(this, articleText, voice, speed);
            if (!f.exists()) return null;
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            JSONObject o = new JSONObject(new String(b, "UTF-8"));
            Api.Speech sp = new Api.Speech();
            sp.lengthMs = o.optLong("lengthMs", 0);
            JSONArray arr = o.optJSONArray("words");
            if (arr != null) sp.words = arr;
            return sp;
        } catch (Exception e) {
            return null;
        }
    }

    private void startPlayback(File f, Api.Speech sp) {
        try {
            if (player != null) player.release();
            player = new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.prepare();
            // 字幕时间轴的终点 vs 音频真实时长：两者常常差一点，会随着播放越走越偏，
            // 用比例把字幕时间换算到播放器时间，长句也不会飘。
            long subEnd = 0;
            JSONArray ws = sp.words;
            for (int i = 0; i < ws.length(); i++) {
                JSONObject w = ws.optJSONObject(i);
                if (w != null) subEnd = Math.max(subEnd, w.optLong("e"));
            }
            if (subEnd <= 0) subEnd = sp.lengthMs;
            int dur = player.getDuration();
            if (dur > 1000 && subEnd > 1000) {
                timeScale = dur / (double) subEnd;
            } else {
                timeScale = 1.0;
            }
            player.setOnCompletionListener(pl -> {
                btnRead.setText("朗读");
                clearHighlight();
            });
            player.start();
            btnRead.setEnabled(true);
            btnRead.setText("停止");
            status.setTextColor(MainActivity.C_ACCENT);
            status.setText("朗读中（点「跟读」可自己读一遍）");

            ttsWords = sp.words;
            lastHighlight = -1;
            ticker = new Runnable() {
                @Override
                public void run() {
                    if (player == null) return;
                    try {
                        int pos = player.getCurrentPosition();
                        highlightAt((int) Math.round(pos / timeScale));
                        if (player.isPlaying()) h.postDelayed(this, 60);
                    } catch (Exception ignored) {
                    }
                }
            };
            h.post(ticker);
        } catch (Exception e) {
            btnRead.setEnabled(true);
            status.setTextColor(MainActivity.C_DANGER);
            status.setText("播放失败：" + e.getMessage());
        }
    }

    private void highlightAt(int pos) {
        int idx = -1;
        for (int i = 0; i < ttsWords.length(); i++) {
            JSONObject w = ttsWords.optJSONObject(i);
            if (w == null) continue;
            long b = w.optLong("b"), e = w.optLong("e");
            if (pos >= b && pos < e) {
                idx = i;
                break;
            }
        }
        if (idx == lastHighlight) return;
        lastHighlight = idx;
        applyBody(idx);
    }

    /** 每答一题记一次；全部答完就给今天的阅读打卡 */
    private void onAnswered(int qIndex) {
        answeredQ.add(qIndex);
        if (readingAwarded) return;
        if (totalQ > 0 && answeredQ.size() >= totalQ) {
            readingAwarded = true;
            int gained = DailyTask.completeReading(this);
            if (gained >= 0) {
                Ui.toast(this, "今日阅读完成，+1 分（累计 " + gained + " 分）");
            } else {
                Ui.toast(this, "今天的阅读任务已经完成了");
            }
        }
    }

    /** 渲染正文：每个单词可点（查词/加生词本），同时支持朗读高亮 */
    private void applyBody(int hlIndex) {
        SpannableString ss = new SpannableString(articleText);
        final int[][] spans = Words.spans(articleText);
        for (int i = 0; i < spans.length; i++) {
            final int s0 = spans[i][0], e0 = spans[i][1];
            if (e0 <= s0) continue;
            final String word = articleText.substring(s0, e0);
            final String sentence = sentenceAt(s0);
            ss.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    // 刚长按弹过整句卡，就不再弹单词卡
                    if (System.currentTimeMillis() - sentenceAt < 700) return;
                    showWordCard(word, sentence);
                }

                @Override
                public void updateDrawState(TextPaint ds) {
                    ds.setColor(0xFF1B2438);
                    ds.setUnderlineText(false);
                }
            }, s0, e0, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (hlIndex >= 0 && hlIndex < ttsWords.length()) {
            JSONObject w = ttsWords.optJSONObject(hlIndex);
            if (w != null) {
                int s0 = w.optInt("s", -1), e0 = w.optInt("en", -1);
                if (s0 >= 0 && e0 > s0 && e0 <= ss.length()) {
                    // 只加背景色，不加粗——加粗会改变字宽，整段会重排、词会跳
                    ss.setSpan(new BackgroundColorSpan(0xFFBFD3FF), s0, e0,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        body.setText(ss);
        body.setMovementMethod(LinkMovementMethod.getInstance());
    }

    /**
     * 长按正文：翻译整句。
     * 点击仍然交给 ClickableSpan 查单词，两者不冲突（这里 return false 不拦截点击）。
     */
    private void setupSentenceLongPress() {
        body.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            boolean fired;

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int act = ev.getActionMasked();
                // 长按已经触发：把剩下的 MOVE/UP 吃掉，ClickableSpan 就不会再当成点击
                if (sentenceFired) {
                    if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                        sentenceFired = false;
                    }
                    return true;
                }
                switch (act) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getX();
                        downY = ev.getY();
                        lastTouchX = ev.getX();
                        lastTouchY = ev.getY();
                        fired = false;
                        h.postDelayed(longPress, 450);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(ev.getX() - downX) > Ui.dp(ReadingActivity.this, 16)
                                || Math.abs(ev.getY() - downY) > Ui.dp(ReadingActivity.this, 16)) {
                            h.removeCallbacks(longPress);
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        h.removeCallbacks(longPress);
                        break;
                }
                return false;
            }
        });
    }

    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            android.text.Layout layout = body.getLayout();
            if (layout == null) return;
            int x = (int) lastTouchX, y = (int) lastTouchY;
            int line = layout.getLineForVertical(y);
            int off = layout.getOffsetForHorizontal(line, x);
            if (off < 0 || off >= articleText.length()) return;
            String sentence = sentenceAt(off);
            if (sentence.isEmpty()) return;
            sentenceFired = true;
            sentenceAt = System.currentTimeMillis();
            h.removeCallbacks(longPress);
            showSentenceCard(sentence);
        }
    };

    private float lastTouchX, lastTouchY;
    /** 长按已弹整句卡：吞掉这次手势的后续事件，避免再触发单词卡 */
    private boolean sentenceFired = false;
    private long sentenceAt = 0;

    /** 整句翻译卡片 */
    private void showSentenceCard(final String sentence) {
        final LinearLayout wrap = Ui.column(this);
        wrap.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));

        LinearLayout card = Ui.card(this);
        card.setBackground(Ui.bg(Ui.CARD, 26, this));
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 16));

        TextView en = Ui.text(this, sentence, 16, Ui.INK);
        en.setTypeface(android.graphics.Typeface.create("serif", android.graphics.Typeface.ITALIC));
        en.setLineSpacing(Ui.dp(this, 4), 1f);
        card.addView(en, Ui.matchWrap());

        final TextView zh = Ui.text(this, "翻译中…", 14, Ui.INK_SUB);
        zh.setLineSpacing(Ui.dp(this, 4), 1f);
        card.addView(zh, Ui.matchWrap());
        Ui.margin(zh, 0, 10, 0, 0, this);

        LinearLayout btns = Ui.row(this);
        Button speak = Ui.buttonSoft(this, "朗读", Ui.PRIMARY);
        Button close = Ui.buttonSoft(this, "关闭", Ui.INK_SUB);
        btns.addView(close, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1));
        btns.addView(speak, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1));
        Ui.margin(speak, 10, 0, 0, 0, this);
        card.addView(btns, Ui.matchWrap());
        Ui.margin(btns, 0, 16, 0, 0, this);

        wrap.addView(card, Ui.matchWrap());
        final android.app.Dialog dlg = Ui.dialogCard(this, wrap);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        speak.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Say.word(ReadingActivity.this, sentence);
            }
        });

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final String t = Vocab.translateSentence(ReadingActivity.this, sentence);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            zh.setText(t);
                            zh.setTextColor(Ui.INK);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            zh.setTextColor(Ui.DANGER);
                            zh.setText("翻译失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    /** 取某个位置所在的句子，给查词提供上下文 */
    private String sentenceAt(int pos) {
        int start = pos;
        while (start > 0 && ".!?".indexOf(articleText.charAt(start - 1)) < 0) start--;
        int end = pos;
        while (end < articleText.length() && ".!?".indexOf(articleText.charAt(end)) < 0) end++;
        if (end < articleText.length()) end++;
        if (start < 0) start = 0;
        String s = articleText.substring(start, Math.min(end, articleText.length())).trim();
        return s.length() > 160 ? s.substring(0, 160) : s;
    }

    private void clearHighlight() {
        lastHighlight = -1;
        body.setText(articleText);
    }

    // ------------------------------------------------------------ 跟读评分

    private void startFollow() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD);
            return;
        }
        beginRecording();
    }

    private void beginRecording() {
        try {
            recFile = Media.newRecFile(ReadingActivity.this, "read");
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setOutputFile(recFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            btnFollow.setText("停止");
            btnFollow.setBackground(Ui.bg(Ui.DANGER, 26, this));
            btnFollow.setTextColor(0xFFFFFFFF);
            status.setTextColor(MainActivity.C_DANGER);
            recStart = System.currentTimeMillis();
            if (recBar != null) {
                recBar.setVisibility(View.VISIBLE);
                recBarTimer.setText("0s");
            }
            recTicker = new Runnable() {
                @Override
                public void run() {
                    if (recorder == null) return;
                    int sec = (int) ((System.currentTimeMillis() - recStart) / 1000);
                    status.setText("● 录音中 " + sec + "s · 读完点「停止并评分」");
                    if (recBarTimer != null) recBarTimer.setText(sec + "s");
                    if (sec >= 120) {
                        stopRecordingAndScore();
                        return;
                    }
                    h.postDelayed(this, 500);
                }
            };
            h.post(recTicker);
        } catch (Exception e) {
            status.setTextColor(MainActivity.C_DANGER);
            status.setText("录音启动失败：" + e.getMessage());
        }
    }

    private void stopRecordingAndScore() {
        try {
            recorder.stop();
            recorder.release();
            recorder = null;
        } catch (Exception e) {
            recorder = null;
        }
        if (recTicker != null) h.removeCallbacks(recTicker);
        recTicker = null;
        if (recBar != null) recBar.setVisibility(View.GONE);
        asrDlg = Ui.loading(this, "正在评分", "识别 + 逐词比对，约 5–10 秒");
        btnFollow.setText("跟读");
        btnFollow.setBackground(Ui.bg(Ui.CORAL_SOFT, 26, this));
        btnFollow.setTextColor(Ui.CORAL);
        pb.setVisibility(View.VISIBLE);
        status.setTextColor(MainActivity.C_SUB);
        status.setText("正在识别…（约 5-10 秒）");
        new Thread(() -> {
            try {
                byte[] audio = java.nio.file.Files.readAllBytes(recFile.toPath());
                JSONObject asr = Api.asr(audio, "en");
                Score.Result obj = Score.objective(articleText, asr);
                JSONObject sub = null;
                try {
                    sub = Score.subjective(articleText, obj);
                } catch (Exception ignored) {
                }
                final JSONObject model = sub;
                h.post(() -> showScore(obj, model));
            } catch (Exception e) {
                h.post(() -> {
                    if (asrDlg != null && asrDlg.isShowing()) asrDlg.dismiss();
                    asrDlg = null;
                    pb.setVisibility(View.GONE);
                    status.setTextColor(MainActivity.C_DANGER);
                    status.setText("识别失败：" + e.getMessage());
                });
            }
        }).start();
    }

    /** 存一条跟读记录（含原文与录音路径，记录页可以回看评分） */
    private void saveRecord(Score.Result obj, JSONObject model, int score) {
        try {
            JSONObject r = new JSONObject();
            r.put("type", "read");
            r.put("book", article.optString("bookSlug", ""));
            r.put("unit", article.optInt("unit", 1));
            r.put("unitTitle", article.optString("unitTitle", ""));
            r.put("title", article.optString("title", ""));
            r.put("accuracy", obj.accuracy);
            r.put("matched", obj.matched);
            r.put("wrong", obj.wrong);
            r.put("missing", obj.missing);
            r.put("wpm", obj.wpm);
            r.put("score", score);
            if (model != null) {
                r.put("fluency", model.optInt("fluency", 0));
                r.put("completeness", model.optInt("completeness", 0));
                r.put("comment", model.optString("comment", ""));
                r.put("advice", model.optJSONArray("advice"));
            }
            r.put("heard", obj.heardText);
            r.put("text", articleText);
            if (recFile != null && recFile.exists()) r.put("audio", recFile.getAbsolutePath());
            Rec.save(this, r);
        } catch (Exception ignored) {
        }
    }

    private void showScore(final Score.Result obj, JSONObject model) {
        if (asrDlg != null && asrDlg.isShowing()) asrDlg.dismiss();
        asrDlg = null;
        pb.setVisibility(View.GONE);
        Pref.setInt("follow_count", Pref.getInt("follow_count", 0) + 1);
        if (model != null) {
            float old = Pref.getFloat("follow_avg", 0);
            int n = Pref.getInt("follow_count", 1);
            Pref.setFloat("follow_avg", (old * (n - 1) + model.optInt("score", obj.accuracy)) / n);
        }
        saveRecord(obj, model, model != null ? model.optInt("score", obj.accuracy) : obj.accuracy);
        ScoreView.show(this, obj, model, articleText, recFile, new Runnable() {
            @Override
            public void run() {
                startFollow();
            }
        }, article.optString("title", ""));
    }

    /** 选择题作答：点击后才对答案 */
    private void gradeQuestion(LinearLayout[] rows, int count, String correct, int chosen) {
        if (rows == null || count == 0) return;
        if (rows[0] == null) return;
        // 已经答过就不再变（用 tag 标记）
        if (rows[0].getTag() != null && (Boolean) rows[0].getTag()) return;
        rows[0].setTag(Boolean.TRUE);

        String picked = String.valueOf((char) ('A' + chosen));
        boolean ok = picked.equalsIgnoreCase(correct);
        for (int k = 0; k < count; k++) {
            LinearLayout r = rows[k];
            if (r == null) continue;
            String letter = String.valueOf((char) ('A' + k));
            if (letter.equalsIgnoreCase(correct)) {
                r.setBackground(Ui.bg(Ui.GREEN_SOFT, 14, this));
                ((TextView) r.getChildAt(0)).setBackground(Ui.bg(Ui.GREEN, 12, this));
            } else if (k == chosen) {
                r.setBackground(Ui.bg(Ui.DANGER_SOFT, 14, this));
                ((TextView) r.getChildAt(0)).setBackground(Ui.bg(Ui.DANGER, 12, this));
            }
        }
        // 找到问题下方那行提示并替换文字
        android.view.ViewParent parent = rows[0].getParent();
        if (parent instanceof LinearLayout) {
            LinearLayout card = (LinearLayout) parent;
            TextView line = (TextView) card.getChildAt(card.getChildCount() - 1);
            line.setTextColor(ok ? Ui.GREEN : Ui.DANGER);
            line.setText(ok ? "✓ 回答正确" : "答错了，正确答案是 " + correct);
        }
    }

    /** 点单词弹出来的卡片：释义 + 发音 + 加入生词本 */
    private void showWordCard(final String word, final String sentence) {
        final LinearLayout wrap = Ui.column(this);
        wrap.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));

        final LinearLayout card = Ui.card(this);
        card.setBackground(Ui.bg(Ui.CARD, 26, this));
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 16));

        LinearLayout head = Ui.row(this);
        TextView w = Ui.text(this, word, 24, Ui.INK);
        w.setTypeface(android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD));
        head.addView(w, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView spk = Ui.text(this, "🔊", 16, Ui.PRIMARY);
        spk.setBackground(Ui.bg(Ui.PRIMARY_SOFT, 18, this));
        spk.setPadding(Ui.dp(this, 9), Ui.dp(this, 5), Ui.dp(this, 9), Ui.dp(this, 5));
        head.addView(spk);
        card.addView(head, Ui.matchWrap());

        final TextView meaning = Ui.text(this, "查询中…", 15, Ui.INK_SUB);
        meaning.setLineSpacing(Ui.dp(this, 4), 1f);
        card.addView(meaning, Ui.matchWrap());
        Ui.margin(meaning, 0, 10, 0, 0, this);

        final Button addBtn = Ui.button(this, "加入生词本", Ui.PRIMARY);
        Button close = Ui.buttonSoft(this, "关闭", Ui.INK_SUB);
        LinearLayout btns = Ui.row(this);
        btns.addView(close, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1));
        btns.addView(addBtn, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1.4f));
        Ui.margin(addBtn, 10, 0, 0, 0, this);
        card.addView(btns, Ui.matchWrap());
        Ui.margin(btns, 0, 16, 0, 0, this);

        wrap.addView(card, Ui.matchWrap());
        final android.app.Dialog dlg = Ui.dialogCard(this, wrap);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        spk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Say.word(ReadingActivity.this, word);
            }
        });

        // 已在生词本 / 已有缓存：直接显示
        final String known = Vocab.cached(this, word);
        boolean inBook = Vocab.has(this, word);
        if (inBook) {
            JSONObject item = Vocab.loadAll(this).optJSONObject(word.toLowerCase());
            String zh = item == null ? "" : item.optString("zh", "");
            if (!zh.isEmpty()) meaning.setText(zh);
            addBtn.setText("已在生词本");
            addBtn.setEnabled(false);
        }

        final String[] value = new String[]{known};
        if (!known.isEmpty() && !inBook) meaning.setText(known);

        if (value[0].isEmpty() && !inBook) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        final String zh = Vocab.translate(ReadingActivity.this, word, sentence);
                        value[0] = zh;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                meaning.setText(zh);
                            }
                        });
                    } catch (final Exception e) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                meaning.setTextColor(Ui.DANGER);
                                meaning.setText("查不到：" + e.getMessage());
                            }
                        });
                    }
                }
            }).start();
        }

        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String zh = value[0] == null ? "" : value[0];
                if (zh.isEmpty()) zh = meaning.getText().toString();
                if (zh.isEmpty() || zh.startsWith("查询中")) {
                    Ui.toast(ReadingActivity.this, "还没查到释义，稍等一下");
                    return;
                }
                String src = "《" + article.optString("title", "阅读") + "》 Unit "
                        + article.optInt("unit", 1);
                Vocab.add(ReadingActivity.this, word, zh, src);
                addBtn.setText("已加入");
                addBtn.setEnabled(false);
                Ui.toast(ReadingActivity.this, word + " 已加入生词本");
            }
        });
    }

    /** 小圆点 + 文字图例 */
    private View dot(int color, String text) {
        LinearLayout r = Ui.row(this);
        View d = new View(this);
        d.setBackground(Ui.bg(color, 4, this));
        r.addView(d, new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8)));
        TextView t = Ui.text(this, text, 11, Ui.INK_FAINT);
        r.addView(t);
        Ui.margin(t, 5, 0, 0, 0, this);
        Ui.margin(r, 0, 0, 14, 0, this);
        return r;
    }

    /** 小节标题条 */
    private View sectionBar(String text) {
        LinearLayout r = Ui.row(this);
        View bar = new View(this);
        bar.setBackground(Ui.bg(Ui.PRIMARY, 2, this));
        r.addView(bar, new LinearLayout.LayoutParams(Ui.dp(this, 3), Ui.dp(this, 13)));
        TextView t = Ui.text(this, text, 12.5f, Ui.INK);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        r.addView(t);
        Ui.margin(t, 7, 0, 0, 0, this);
        Ui.margin(r, 0, 16, 0, 8, this);
        return r;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                beginRecording();
            } else {
                Ui.toast(this, "没有录音权限，评分功能用不了");
            }
        }
    }

    // ------------------------------------------------------------ 换一篇

    private void regenerate() {
        Textbook.Book book = Textbook.load(this, article.optString("bookSlug", ""));
        if (book == null) {
            Ui.toast(this, "找不到教材数据");
            return;
        }
        Textbook.Unit unit = book.unit(article.optInt("unit", 1));
        if (unit == null) {
            Ui.toast(this, "找不到单元数据");
            return;
        }
        btnAgain.setEnabled(false);
        status.setText("正在换一篇…");

        final String key = Job.key(book.slug, unit.no);
        Job.start(this, key, book, unit);
        final android.app.Dialog loading = Ui.loading(this, "正在换一篇",
                "写课文 + 生成插图，通常 20–40 秒\n可以切到别的页面，回来就好了");
        pollRegenerate(key, loading);
    }

    /** 等后台任务结束；离开页面也不影响，下次进来还会看到新文章 */
    private void pollRegenerate(final String key, final android.app.Dialog loading) {
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) {
                    if (loading != null && loading.isShowing()) loading.dismiss();
                    return;
                }
                if (Job.running(ReadingActivity.this, key)) {
                    pollRegenerate(key, loading);
                    return;
                }
                if (loading != null && loading.isShowing()) loading.dismiss();
                btnAgain.setEnabled(true);
                String err = Job.error(key);
                if (err != null && !err.isEmpty()) {
                    Job.clearError(key);
                    status.setTextColor(MainActivity.C_DANGER);
                    status.setText("失败：" + err);
                    return;
                }
                JSONObject fresh = Daily.load(ReadingActivity.this,
                        article.optString("bookSlug", ""), article.optInt("unit", 1));
                if (fresh == null) {
                    status.setText("生成好了，回今日页看看");
                    return;
                }
                startActivity(new android.content.Intent(ReadingActivity.this, ReadingActivity.class)
                        .putExtra("file", Daily.fileOf(ReadingActivity.this, fresh).getAbsolutePath()));
                finish();
            }
        }, 900);
    }


    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (player != null) player.release();
            if (recorder != null) recorder.release();
        } catch (Exception ignored) {
        }
    }
}
