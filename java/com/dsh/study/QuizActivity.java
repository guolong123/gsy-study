package com.dsh.study;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * 单元测验答题页：听力 / 笔试 / 阅读，答完自动判分。
 */
public class QuizActivity extends Activity {

    JSONObject paper;
    String slug, scope;
    final Map<String, String> answers = new HashMap<>();
    final Map<String, TextView> optionViews = new HashMap<>();

    TextView progress;
    LinearLayout list;
    LinearLayout loadingView;
    ScrollView loadingScroll;
    TextView loadingPhase, loadingSub, logView;
    boolean preparing = false;
    boolean reviewMode = false;
    TextView printBtn;
    JSONObject reviewAnswers;
    final Handler h = new Handler(Looper.getMainLooper());
    int totalItems = 0;
    int answered = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            init();
        } catch (Throwable t) {
            showCrash(t);
        }
    }

    /** 崩溃时把堆栈显示出来，方便定位（不静默退出） */
    private void showCrash(Throwable t) {
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            String s = sw.toString();
            if (s.length() > 1200) s = s.substring(0, 1200) + "…";
            new AlertDialog.Builder(this)
                    .setTitle("测验页出错")
                    .setMessage(s)
                    .setPositiveButton("好", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            finish();
                        }
                    })
                    .show();
        } catch (Throwable ignored) {
            finish();
        }
    }

    private void init() {
        Pref.init(this);
        Keys.useSubject("english");
        Ui.theme(this);

        slug = getIntent().getStringExtra("slug");
        scope = getIntent().getStringExtra("scope");
        String json = getIntent().getStringExtra("paper");
        reviewMode = getIntent().getBooleanExtra("review", false);
        String ansJson = getIntent().getStringExtra("answers");
        if (ansJson != null) {
            try {
                reviewAnswers = new JSONObject(ansJson);
            } catch (Exception ignored) {
            }
        }
        try {
            paper = json != null ? new JSONObject(json)
                    : Paper.load(this, slug, scope);
        } catch (Exception ignored) {
        }
        totalItems = paper == null ? 0 : Paper.itemCount(paper);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.hero(this, 22, true));
        head.setPadding(Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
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

        LinearLayout col = Ui.column(this);
        // paper 可能还是 null（第一次进来要现场出卷）
        String headTitle = paper == null ? "单元测验" : paper.optString("title", "单元测验");
        TextView t = Ui.text(this, headTitle, 16, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        progress = Ui.text(this, "", 11, 0xB3FFFFFF);
        col.addView(progress);
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        printBtn = Ui.text(this, "打印", 12.5f, 0xFFFFFFFF);
        printBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 7), Ui.dp(this, 10), Ui.dp(this, 7));
        printBtn.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 12, this), 0x33FFFFFF, this));
        printBtn.setVisibility(View.GONE);
        printBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doPrint();
            }
        });
        head.addView(printBtn);
        root.addView(head, Ui.matchWrap());

        ScrollView sv = new ScrollView(this);
        list = Ui.column(this);
        int p = Ui.dp(this, 14);
        list.setPadding(p, p, p, p);
        sv.addView(list, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout bottom = Ui.column(this);
        bottom.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 14));
        bottom.setBackgroundColor(0xFFFFFFFF);
        TextView submit = Ui.button(this, "交卷", Ui.PRIMARY);
        submit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmSubmit();
            }
        });
        bottom.addView(submit, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)));
        if (reviewMode) bottom.setVisibility(View.GONE);
        root.addView(bottom, Ui.matchWrap());

        // 正文区：答题列表 + 居中的准备卡片
        setContentView(root);
        if (paper != null) {
            if (printBtn != null) printBtn.setVisibility(View.VISIBLE);
            if (reviewMode) buildReview();
            else {
                build();
                updateProgress();
            }
        } else {
            startPreparing();
        }
    }

    // ------------------------------------------------------------ 打印

    private void doPrint() {
        if (paper == null) {
            Ui.toast(this, "试卷还没生成好");
            return;
        }
        try {
            Print.print(this, Print.paper(paper));
        } catch (Exception e) {
            Ui.toast(this, "打印失败：" + e.getMessage());
        }
    }

    // ------------------------------------------------------------ 答卷回顾

    /** 回顾模式：每题显示你的答案和正确答案 */
    private void buildReview() {
        list.removeAllViews();
        Paper.Result r = Paper.grade(paper, reviewAnswers == null ? new JSONObject() : reviewAnswers);
        int pct = r.total == 0 ? 0 : Math.round(r.got * 100f / r.total);

        LinearLayout top = Ui.card(this);
        top.setGravity(Gravity.CENTER);
        TextView score = Ui.text(this, r.got + " / " + r.total, 30,
                pct >= 80 ? Ui.GREEN : pct >= 60 ? Ui.AMBER : Ui.DANGER);
        score.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        score.setGravity(Gravity.CENTER);
        top.addView(score, Ui.matchWrap());
        TextView sub = Ui.text(this, "得分率 " + pct + "%　错 " + r.wrong.size() + " 题",
                12, Ui.INK_FAINT);
        sub.setGravity(Gravity.CENTER);
        top.addView(sub, Ui.matchWrap());
        list.addView(top, Ui.matchWrap());
        Ui.margin(top, 0, 0, 0, Ui.dp(this, 10), this);

        try {
            JSONArray secs = paper.optJSONArray("sections");
            for (int s = 0; secs != null && s < secs.length(); s++) {
                JSONObject sec = secs.optJSONObject(s);
                if (sec == null) continue;
                TextView sh = Ui.text(this, sec.optString("name", ""), 16, Ui.INK);
                sh.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                list.addView(sh, Ui.matchWrap());
                Ui.margin(sh, 0, Ui.dp(this, 12), 0, Ui.dp(this, 8), this);

                JSONArray parts = sec.optJSONArray("parts");
                for (int p = 0; parts != null && p < parts.length(); p++) {
                    JSONObject part = parts.optJSONObject(p);
                    if (part == null) continue;
                    list.addView(reviewPart(s, p, part), Ui.matchWrap());
                    Ui.margin(list.getChildAt(list.getChildCount() - 1),
                            0, 0, 0, Ui.dp(this, 12), this);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private View reviewPart(int s, int p, JSONObject part) {
        LinearLayout card = Ui.card(this);
        TextView name = Ui.text(this, part.optString("name", ""), 13.5f, Ui.PRIMARY);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        card.addView(name, Ui.matchWrap());
        Ui.margin(name, 0, 0, 0, Ui.dp(this, 8), this);

        String passage = part.optString("passage", "");
        if (!passage.isEmpty()) {
            TextView pv = Ui.text(this, passage, 13, 0xFF26313E);
            pv.setTypeface(Typeface.create("serif", Typeface.NORMAL));
            pv.setBackground(Ui.bg(0xFFF7F9FD, 10, this));
            pv.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
            card.addView(pv, Ui.matchWrap());
            Ui.margin(pv, 0, 0, 0, Ui.dp(this, 10), this);
        }

        JSONArray items = part.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            card.addView(reviewItem(s, p, i, it), Ui.matchWrap());
            Ui.margin(card.getChildAt(card.getChildCount() - 1),
                    0, 0, 0, Ui.dp(this, 12), this);
        }
        return card;
    }

    private View reviewItem(int s, int p, int i, JSONObject it) {
        LinearLayout box = Ui.column(this);
        String key = s + ":" + p + ":" + i;
        String mine = reviewAnswers == null ? "" : reviewAnswers.optString(key, "");

        boolean ok;
        String correctText;
        if (it.has("options")) {
            int idx = it.optInt("answer", -1);
            ok = mine.equals(String.valueOf(idx));
            JSONArray opts = it.optJSONArray("options");
            correctText = (opts != null && idx >= 0 && idx < opts.length())
                    ? opts.optString(idx, "") : "";
        } else {
            correctText = it.optString("answer", "");
            ok = correctText.trim().equalsIgnoreCase(mine.trim());
        }

        TextView q = Ui.text(this, (i + 1) + ". " + it.optString("q", ""), 14, Ui.INK);
        q.setLineSpacing(Ui.dp(this, 3), 1f);
        box.addView(q, Ui.matchWrap());

        TextView badge = Ui.text(this, ok ? "✓ 答对" : (mine.isEmpty() ? "未作答" : "✗ 答错"),
                11.5f, ok ? Ui.GREEN : (mine.isEmpty() ? Ui.INK_FAINT : Ui.DANGER));
        box.addView(badge, Ui.matchWrap());
        Ui.margin(badge, 0, Ui.dp(this, 4), 0, Ui.dp(this, 6), this);

        JSONArray opts = it.optJSONArray("options");
        if (opts != null) {
            int correctIdx = it.optInt("answer", -1);
            for (int k = 0; k < opts.length(); k++) {
                String text = ((char) ('A' + k)) + ". " + opts.optString(k, "");
                boolean isCorrect = k == correctIdx;
                boolean isMine = mine.equals(String.valueOf(k));
                String suffix = isCorrect ? "　✓ 正确答案" : (isMine ? "　← 你的选择" : "");
                TextView o = Ui.text(this, text + suffix, 13,
                        isCorrect ? Ui.GREEN : (isMine ? Ui.DANGER : Ui.INK_SUB));
                o.setBackground(Ui.bg(isCorrect ? 0xFFE8F6EC
                        : (isMine ? Ui.DANGER_SOFT : 0xFFF5F7FC), 10, this));
                o.setPadding(Ui.dp(this, 10), Ui.dp(this, 7), Ui.dp(this, 10), Ui.dp(this, 7));
                box.addView(o, Ui.matchWrap());
                Ui.margin(o, 0, Ui.dp(this, 4), 0, 0, this);
            }
        } else {
            TextView mineT = Ui.text(this, "你的答案：" + (mine.isEmpty() ? "（空）" : mine),
                    12.5f, ok ? Ui.GREEN : Ui.DANGER);
            box.addView(mineT, Ui.matchWrap());
            TextView rightT = Ui.text(this, "正确答案：" + correctText, 12.5f, Ui.GREEN);
            box.addView(rightT, Ui.matchWrap());
            Ui.margin(rightT, 0, Ui.dp(this, 3), 0, 0, this);
        }
        return box;
    }

    // ------------------------------------------------------------ 出卷中

    /** 没有试卷时：后台出卷，页面只观察 */
    private void startPreparing() {
        preparing = true;
        progress.setText("正在出卷");

        LinearLayout wrap = Ui.column(this);
        wrap.setGravity(Gravity.CENTER);
        wrap.setPadding(Ui.dp(this, 30), 0, Ui.dp(this, 30), 0);

        TextView icon = Ui.text(this, "📝", 44, Ui.PRIMARY);
        icon.setGravity(Gravity.CENTER);
        wrap.addView(icon, Ui.matchWrap());
        Ui.margin(icon, 0, 0, 0, Ui.dp(this, 16), this);

        TextView t = Ui.text(this, "正在出卷", 17, Ui.INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        wrap.addView(t, Ui.matchWrap());

        TextView sub0 = Ui.text(this, paperTitle(), 12.5f, Ui.PRIMARY);
        sub0.setGravity(Gravity.CENTER);
        wrap.addView(sub0, Ui.matchWrap());
        Ui.margin(sub0, 0, 6, 0, 0, this);

        TextView desc = Ui.text(this, "听力 + 笔试 + 阅读，约 15–25 秒", 11.5f, Ui.INK_FAINT);
        desc.setGravity(Gravity.CENTER);
        wrap.addView(desc, Ui.matchWrap());
        Ui.margin(desc, 0, 12, 0, 0, this);

        loadingPhase = Ui.text(this, "正在准备", 12.5f, Ui.PRIMARY);
        loadingPhase.setGravity(Gravity.CENTER);
        loadingPhase.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        wrap.addView(loadingPhase, Ui.matchWrap());
        Ui.margin(loadingPhase, 0, 14, 0, 0, this);

        loadingSub = Ui.text(this, "", 11, Ui.INK_FAINT);
        loadingSub.setGravity(Gravity.CENTER);
        wrap.addView(loadingSub, Ui.matchWrap());
        Ui.margin(loadingSub, 0, 4, 0, 0, this);

        logView = Ui.text(this, "", 10, 0xFF8A94A6);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setLineSpacing(Ui.dp(this, 2), 1f);
        loadingScroll = new ScrollView(this);
        loadingScroll.setBackground(Ui.bg(0xFFF7F9FD, 10, this));
        int lp = Ui.dp(this, 10);
        loadingScroll.setPadding(lp, lp, lp, lp);
        loadingScroll.addView(logView, Ui.matchWrap());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 110));
        slp.topMargin = Ui.dp(this, 14);
        wrap.addView(loadingScroll, slp);

        list.removeAllViews();
        list.addView(wrap, Ui.matchWrap());
        list.setGravity(Gravity.CENTER);

        if (!Api.hasKey()) {
            loadingPhase.setText("需要先在设置里填 API Key");
            return;
        }

        Textbook.Book book = Textbook.load(this, slug);
        if (book == null) {
            loadingPhase.setText("找不到这本教材");
            return;
        }
        Textbook.Unit unit = book.unit(unitNo());
        if (unit == null) {
            loadingPhase.setText("找不到这个单元");
            return;
        }
        java.util.List<Textbook.Unit> us = new java.util.ArrayList<>();
        us.add(unit);

        PaperJob.State st = PaperJob.get();
        if (st == null || !scope.equals(st.scope)
                || (!st.running && st.paper == null)) {
            PaperJob.start(this, book, us, scope);
        }
        pollPaper();
    }

    private String paperTitle() {
        Textbook.Book b = Textbook.load(this, slug);
        Textbook.Unit u = b == null ? null : b.unit(unitNo());
        if (b == null || u == null) return scope;
        return b.label + " · " + (u.title.isEmpty() ? "Unit " + u.no : u.title);
    }

    private int unitNo() {
        try {
            return Integer.parseInt(scope.replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return 1;
        }
    }

    private void pollPaper() {
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!preparing || isFinishing()) return;
                PaperJob.State st = PaperJob.get();
                if (st == null || !scope.equals(st.scope)) {
                    loadingPhase.setText("任务已取消");
                    return;
                }
                if (loadingPhase != null) loadingPhase.setText(st.phase);
                if (loadingSub != null) {
                    loadingSub.setText(st.items > 0 ? ("已出 " + st.items + " 题") : "");
                }
                if (logView != null && !st.logs.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    for (String l : st.logs) sb.append(l).append('\n');
                    logView.setText(sb.toString().trim());
                    final ScrollView fs = loadingScroll;
                    loadingScroll.post(new Runnable() {
                        @Override
                        public void run() {
                            fs.fullScroll(View.FOCUS_DOWN);
                        }
                    });
                }
                if (st.running) {
                    h.postDelayed(this, 600);
                    return;
                }
                if (!st.error.isEmpty()) {
                    loadingPhase.setText("出卷失败：" + st.error);
                    loadingPhase.setTextColor(Ui.DANGER);
                    return;
                }
                if (st.paper == null) {
                    loadingPhase.setText("试卷为空");
                    return;
                }
                paper = st.paper;
                totalItems = Paper.itemCount(paper);
                preparing = false;
                list.setGravity(Gravity.TOP);
                build();
                updateProgress();
            }
        }, 500);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从后台回来：任务可能已经跑完
        if (preparing && !isFinishing()) {
            PaperJob.State st = PaperJob.get();
            if (st != null && scope.equals(st.scope) && !st.running && st.paper != null) {
                paper = st.paper;
                totalItems = Paper.itemCount(paper);
                preparing = false;
                list.setGravity(Gravity.TOP);
                build();
                updateProgress();
            }
        }
    }

    private void updateProgress() {
        progress.setText("已答 " + answered + " / " + totalItems + " 题");
    }

    // ------------------------------------------------------------ 渲染

    private void build() {
        list.removeAllViews();
        try {
            JSONArray secs = paper.optJSONArray("sections");
            for (int s = 0; secs != null && s < secs.length(); s++) {
                JSONObject sec = secs.optJSONObject(s);
                if (sec == null) continue;

                TextView sh = Ui.text(this, sec.optString("name", ""), 17, Ui.INK);
                sh.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                list.addView(sh, Ui.matchWrap());
                Ui.margin(sh, 0, Ui.dp(this, 8), 0, Ui.dp(this, 10), this);

                JSONArray parts = sec.optJSONArray("parts");
                for (int p = 0; parts != null && p < parts.length(); p++) {
                    JSONObject part = parts.optJSONObject(p);
                    if (part == null) continue;
                    list.addView(partBlock(s, p, part), Ui.matchWrap());
                    Ui.margin(list.getChildAt(list.getChildCount() - 1),
                            0, 0, 0, Ui.dp(this, 12), this);
                }
            }
        } catch (Exception e) {
            Ui.toast(this, "试卷格式有问题");
        }
    }

    private View partBlock(int s, int p, JSONObject part) {
        LinearLayout card = Ui.card(this);
        String kind = part.optString("kind", "choose");

        TextView name = Ui.text(this, part.optString("name", ""), 14.5f, Ui.PRIMARY);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        card.addView(name, Ui.matchWrap());
        Ui.margin(name, 0, 0, 0, Ui.dp(this, 8), this);

        // 阅读/听短文：先给文本
        String passage = part.optString("passage", "");
        if (!passage.isEmpty()) {
            TextView pv = Ui.text(this, passage, 14, 0xFF26313E);
            pv.setTypeface(Typeface.create("serif", Typeface.NORMAL));
            pv.setLineSpacing(Ui.dp(this, 5), 1f);
            pv.setBackground(Ui.bg(0xFFF7F9FD, 12, this));
            pv.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
            card.addView(pv, Ui.matchWrap());
            Ui.margin(pv, 0, 0, 0, Ui.dp(this, 12), this);
        }

        JSONArray items = part.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            card.addView(itemView(s, p, i, kind, it), Ui.matchWrap());
            Ui.margin(card.getChildAt(card.getChildCount() - 1),
                    0, 0, 0, Ui.dp(this, 14), this);
        }
        return card;
    }

    private View itemView(final int s, final int p, final int i,
                          String kind, JSONObject it) {
        final String key = s + ":" + p + ":" + i;
        LinearLayout box = Ui.column(this);

        LinearLayout head = Ui.row(this);
        TextView no = Ui.text(this, (i + 1) + ".", 14, Ui.INK_FAINT);
        head.addView(no);
        Ui.margin(no, 0, 0, Ui.dp(this, 6), 0, this);

        // 听力：播放按钮
        if (kind.startsWith("listen")) {
            final String audio = it.optString("audio", "");
            TextView play = Ui.text(this, "🔊", 15, Ui.PRIMARY);
            play.setGravity(Gravity.CENTER);
            play.setBackground(Ui.bg(Ui.PRIMARY_SOFT, 18, this));
            play.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
            play.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    playAudio(audio);
                }
            });
            head.addView(play);
            Ui.margin(play, 0, 0, Ui.dp(this, 8), 0, this);
        }

        TextView q = Ui.text(this, it.optString("q", ""), 14.5f, Ui.INK);
        q.setLineSpacing(Ui.dp(this, 3), 1f);
        head.addView(q, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        box.addView(head, Ui.matchWrap());

        JSONArray opts = it.optJSONArray("options");
        if (opts != null && opts.length() > 0) {
            final TextView[] chips = new TextView[opts.length()];
            for (int k = 0; k < opts.length(); k++) {
                final int idx = k;
                String text = opts.optString(k, "");
                TextView o = Ui.text(this, ((char) ('A' + k)) + ". " + text, 14, Ui.INK);
                o.setBackground(Ui.bg(0xFFF3F6FC, 12, this));
                o.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
                o.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        boolean had = answers.containsKey(key);
                        answers.put(key, String.valueOf(idx));
                        for (int m = 0; m < chips.length; m++) {
                            if (chips[m] != null) {
                                chips[m].setBackground(Ui.bg(
                                        m == idx ? Ui.PRIMARY_SOFT : 0xFFF3F6FC, 12, QuizActivity.this));
                                chips[m].setTextColor(m == idx ? Ui.PRIMARY : Ui.INK);
                            }
                        }
                        if (!had) {
                            answered++;
                            updateProgress();
                        }
                    }
                });
                chips[k] = o;
                box.addView(o, Ui.matchWrap());
                Ui.margin(o, 0, Ui.dp(this, 6), 0, 0, this);
            }
        } else {
            // 填空题
            final EditText et = new EditText(this);
            et.setHint("在这里填英文");
            et.setTextSize(15);
            et.setInputType(InputType.TYPE_CLASS_TEXT);
            et.setTextColor(Ui.INK);
            et.setBackground(Ui.bg(0xFFF3F6FC, 12, this));
            et.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            et.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s2, int a, int b2, int c) {
                }

                @Override
                public void onTextChanged(CharSequence s2, int a, int b2, int c) {
                }

                @Override
                public void afterTextChanged(android.text.Editable s2) {
                    String v = s2.toString().trim();
                    boolean had = answers.containsKey(key);
                    if (v.isEmpty()) answers.remove(key);
                    else answers.put(key, v);
                    boolean now = answers.containsKey(key);
                    if (had != now) {
                        answered += now ? 1 : -1;
                        updateProgress();
                    }
                }
            });
            box.addView(et, Ui.matchWrap());
            Ui.margin(et, 0, Ui.dp(this, 8), 0, 0, this);
        }
        return box;
    }

    // ------------------------------------------------------------ 听力

    private void playAudio(final String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (!Api.hasKey()) {
            Ui.toast(this, "需要先在设置里填 API Key");
            return;
        }
        final String voice = Voice.current(this);
        final float speed = Voice.speed();
        final File f = Media.ttsFile(this, text, voice, speed);
        if (Media.ready(f)) {
            Media.play(f);
            return;
        }
        Ui.toast(this, "正在生成音频…");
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
                            Media.play(f);
                        }
                    });
                } catch (final Exception e) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            Ui.toast(QuizActivity.this, "音频生成失败");
                        }
                    });
                }
            }
        }).start();
    }

    // ------------------------------------------------------------ 交卷

    private void confirmSubmit() {
        int left = totalItems - answered;
        String msg = left > 0 ? ("还有 " + left + " 题没答，确定交卷吗？") : "确定交卷？";
        new AlertDialog.Builder(this)
                .setTitle("交卷")
                .setMessage(msg)
                .setPositiveButton("交卷", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        submit();
                    }
                })
                .setNegativeButton("再检查一下", null)
                .show();
    }

    private void submit() {
        JSONObject ans = new JSONObject();
        try {
            for (Map.Entry<String, String> e : answers.entrySet()) {
                ans.put(e.getKey(), e.getValue());
            }
        } catch (Exception ignored) {
        }
        Paper.Result r = Paper.grade(paper, ans);
        saveRecord(r, ans);
        showResult(r);
    }

    /** 交卷后存一条记录，之后能在「我的记录 → 测验」里翻到 */
    private void saveRecord(Paper.Result r, JSONObject answers) {
        try {
            Textbook.Book b = Textbook.load(this, slug);
            Textbook.Unit u = b == null ? null : b.unit(unitNo());
            JSONObject rec = new JSONObject();
            rec.put("type", "quiz");
            rec.put("time", System.currentTimeMillis());
            rec.put("slug", slug);
            rec.put("scope", scope);
            rec.put("title", paper.optString("title", "单元测验"));
            rec.put("unitTitle", u == null ? scope : (u.title.isEmpty() ? "Unit " + u.no : u.title));
            rec.put("bookLabel", b == null ? "" : b.label);
            rec.put("got", r.got);
            rec.put("total", r.total);
            JSONArray wa = new JSONArray();
            for (String w : r.wrong) wa.put(w);
            rec.put("wrong", wa);
            rec.put("answered", answers);
            rec.put("paper", paper.toString());   // 存卷子，便于回看错题
            Rec.save(this, rec);
        } catch (Exception ignored) {
        }
    }

    private void showResult(Paper.Result r) {
        list.removeAllViews();
        LinearLayout card = Ui.card(this);
        card.setGravity(Gravity.CENTER);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 28), Ui.dp(this, 20), Ui.dp(this, 24));

        int pct = r.total == 0 ? 0 : Math.round(r.got * 100f / r.total);
        TextView score = Ui.text(this, r.got + " 分", 40, pct >= 80 ? Ui.GREEN
                : pct >= 60 ? Ui.AMBER : Ui.DANGER);
        score.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        score.setGravity(Gravity.CENTER);
        card.addView(score, Ui.matchWrap());

        TextView sub = Ui.text(this, "满分 " + r.total + " · 得分率 " + pct + "%", 12, Ui.INK_FAINT);
        sub.setGravity(Gravity.CENTER);
        card.addView(sub, Ui.matchWrap());
        Ui.margin(sub, 0, 6, 0, 0, this);

        String tip = pct >= 90 ? "太棒了，这一单元掌握得很好！"
                : pct >= 75 ? "不错，个别地方再巩固一下"
                : pct >= 60 ? "及格了，错题值得再看一遍"
                : "基础还不太牢，建议回到课堂再学一遍";
        TextView t = Ui.text(this, tip, 13.5f, Ui.INK_SUB);
        t.setGravity(Gravity.CENTER);
        card.addView(t, Ui.matchWrap());
        Ui.margin(t, 0, 14, 0, 0, this);
        list.addView(card, Ui.matchWrap());

        if (!r.wrong.isEmpty()) {
            LinearLayout wc = Ui.card(this);
            wc.addView(Ui.h3(this, "错题"));
            Ui.margin(wc.getChildAt(0), 0, 0, 0, Ui.dp(this, 10), this);
            StringBuilder sb = new StringBuilder();
            for (String s : r.wrong) {
                sb.append("· ").append(s).append("\n");
            }
            TextView wt = Ui.text(this, sb.toString().trim(), 12.5f, Ui.DANGER);
            wt.setLineSpacing(Ui.dp(this, 3), 1f);
            wc.addView(wt, Ui.matchWrap());
            list.addView(wc, Ui.matchWrap());
            Ui.margin(list.getChildAt(list.getChildCount() - 1), 0, Ui.dp(this, 10), 0, 0, this);
        }

        progress.setText("已交卷");
    }
}
