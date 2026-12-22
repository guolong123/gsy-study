package com.dsh.study;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.List;

/** 我的记录：阅读历史 + 跟读记录（从今日页的入口进，避免首页堆太多东西） */
public class RecordsActivity extends Activity {

    LinearLayout content;
    TextView tabRead, tabRec, tabQuiz;
    int tab = 0;

    /** 当前正在播放的那一行，用来显示「播放中」 */
    TextView playingLabel;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Ui.theme(this);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout header = Ui.row(this);
        header.setBackground(Ui.hero(this, 22, true));
        header.setPadding(Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 14));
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
        TextView title = Ui.text(this, "我的记录", 17, 0xFFFFFFFF);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        header.addView(title);
        root.addView(header, Ui.matchWrap());

        // 两个页签
        LinearLayout tabs = Ui.row(this);
        tabs.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), 0);
        tabRead = tabChip("阅读 " + Daily.history(this).size(), 0);
        tabRec = tabChip("跟读 " + Rec.list(this, 999).size(), 1);
        tabQuiz = tabChip("测验 " + quizRecords().size(), 2);
        tabs.addView(tabRead);
        tabs.addView(tabRec);
        tabs.addView(tabQuiz);
        Ui.margin(tabRec, 8, 0, 0, 0, this);
        Ui.margin(tabQuiz, 8, 0, 0, 0, this);
        root.addView(tabs, Ui.matchWrap());

        ScrollView sv = new ScrollView(this);
        content = Ui.column(this);
        int p = Ui.dp(this, 16);
        content.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 28));
        sv.addView(content, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        select(0);
    }

    private TextView tabChip(String label, final int idx) {
        TextView t = Ui.text(this, label, 13, Ui.INK_SUB);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 7), Ui.dp(this, 16), Ui.dp(this, 7));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                select(idx);
            }
        });
        return t;
    }

    private void select(int idx) {
        tab = idx;
        Media.stop();
        playingLabel = null;
        styleTab(tabRead, idx == 0);
        styleTab(tabRec, idx == 1);
        styleTab(tabQuiz, idx == 2);
        content.removeAllViews();
        if (idx == 0) buildReadList();
        else if (idx == 1) buildRecList();
        else buildQuizList();
    }

    private void styleTab(TextView t, boolean on) {
        t.setBackground(on ? Ui.bg(Ui.PRIMARY, 18, this) : Ui.bg(0xFFEDF0F6, 18, this));
        t.setTextColor(on ? 0xFFFFFFFF : Ui.INK_SUB);
        t.setTypeface(Typeface.create("sans-serif-medium", on ? Typeface.BOLD : Typeface.NORMAL));
    }

    // ------------------------------------------------------- 阅读历史

    private void buildReadList() {
        List<JSONObject> list = Daily.history(this);
        if (list.isEmpty()) {
            content.addView(empty("还没有生成过文章", "回到今日页，选一个单元生成第一篇"));
            return;
        }
        for (final JSONObject a : list) {
            LinearLayout row = Ui.card(this);
            row.setPadding(Ui.dp(this, 14), Ui.dp(this, 13), Ui.dp(this, 14), Ui.dp(this, 13));

            LinearLayout top = Ui.row(this);
            TextView unit = Ui.chip(this, "Unit " + a.optInt("unit", 1), Ui.PRIMARY_SOFT, Ui.PRIMARY);
            top.addView(unit);
            TextView time = Ui.text(this, when(a.optLong("created", 0), a.optString("date", "")),
                    11, Ui.INK_FAINT);
            top.addView(time);
            Ui.margin(time, 8, 0, 0, 0, this);
            row.addView(top, Ui.matchWrap());

            TextView t = Ui.text(this, a.optString("title", ""), 15.5f, Ui.INK);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            t.setMaxLines(2);
            row.addView(t, Ui.matchWrap());
            Ui.margin(t, 0, 8, 0, 0, this);

            String text = a.optString("text", "");
            int words = text.isEmpty() ? 0 : text.trim().split("\\s+").length;
            row.addView(Ui.text(this, words + " 词 · " + a.optString("unitTitle", ""), 11.5f,
                    Ui.INK_FAINT), Ui.matchWrap());

            LinearLayout foot = Ui.row(this);
            TextView open = Ui.text(this, "打开阅读", 12, Ui.PRIMARY);
            foot.addView(open, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            foot.addView(Ui.icon(this, R.drawable.ic_chevron, Ui.INK_FAINT, 16));
            row.addView(foot, Ui.matchWrap());
            Ui.margin(foot, 0, 10, 0, 0, this);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new android.content.Intent(RecordsActivity.this, ReadingActivity.class)
                            .putExtra("file", Daily.fileOf(RecordsActivity.this, a).getAbsolutePath()));
                }
            });
            content.addView(row, Ui.matchWrap());
            Ui.margin(row, 0, 0, 0, 10, this);
        }
    }

    // ------------------------------------------------------- 测验记录

    private List<JSONObject> quizRecords() {
        List<JSONObject> out = new java.util.ArrayList<>();
        for (JSONObject r : Rec.list(this, 999)) {
            if ("quiz".equals(r.optString("type"))) out.add(r);
        }
        return out;
    }

    private void buildQuizList() {
        List<JSONObject> list = quizRecords();
        if (list.isEmpty()) {
            content.addView(empty("还没有测验记录", "在今日页点「单元测验」，交卷后就会记在这里"));
            return;
        }
        for (JSONObject r : list) {
            content.addView(quizRow(r), Ui.matchWrap());
            Ui.margin(content.getChildAt(content.getChildCount() - 1),
                    0, 0, 0, 10, this);
        }
    }

    private View quizRow(final JSONObject r) {
        LinearLayout card = Ui.card(this);
        int got = r.optInt("got"), total = r.optInt("total", 100);
        int pct = total == 0 ? 0 : Math.round(got * 100f / total);
        int tone = pct >= 80 ? Ui.GREEN : pct >= 60 ? Ui.AMBER : Ui.DANGER;

        LinearLayout top = Ui.row(this);
        LinearLayout col = Ui.column(this);
        TextView t = Ui.text(this, r.optString("unitTitle", "测验"), 14.5f, Ui.INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        col.addView(Ui.text(this, r.optString("title", "") + " · "
                + fmtTime(r.optLong("time")), 11, Ui.INK_FAINT));
        top.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView score = Ui.text(this, got + "", 22, tone);
        score.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        top.addView(score);
        TextView slash = Ui.text(this, "/" + total, 11, Ui.INK_FAINT);
        top.addView(slash);
        card.addView(top, Ui.matchWrap());

        TextView hint = Ui.text(this, "点开看答案对照 ›", 11, Ui.PRIMARY);
        card.addView(hint, Ui.matchWrap());
        Ui.margin(hint, 0, Ui.dp(this, 6), 0, 0, this);

        JSONArray wrong = r.optJSONArray("wrong");
        if (wrong != null && wrong.length() > 0) {
            StringBuilder sb = new StringBuilder("错题：");
            for (int i = 0; i < wrong.length() && i < 5; i++) {
                if (i > 0) sb.append("、");
                sb.append(wrong.optString(i));
            }
            if (wrong.length() > 5) sb.append(" 等 " + wrong.length() + " 处");
            TextView w = Ui.text(this, sb.toString(), 11.5f, Ui.DANGER);
            w.setLineSpacing(Ui.dp(this, 2), 1f);
            card.addView(w, Ui.matchWrap());
            Ui.margin(w, 0, 6, 0, 0, this);
        } else {
            TextView w = Ui.text(this, "全部答对 🎉", 11.5f, Ui.GREEN);
            card.addView(w, Ui.matchWrap());
            Ui.margin(w, 0, 6, 0, 0, this);
        }

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String paperJson = r.optString("paper", "");
                android.content.Intent it = new android.content.Intent(
                        RecordsActivity.this, QuizActivity.class);
                if (!paperJson.isEmpty()) {
                    // 有卷子：进回顾模式，看对错和正确答案
                    it.putExtra("review", true);
                    it.putExtra("paper", paperJson);
                    it.putExtra("answers", r.optString("answered", "{}"));
                } else {
                    // 老记录没存卷子：重新考一次
                    it.putExtra("slug", r.optString("slug"));
                    it.putExtra("scope", r.optString("scope"));
                }
                startActivity(it);
            }
        });
        return card;
    }

    private String fmtTime(long t) {
        return new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                .format(new java.util.Date(t));
    }

    // ------------------------------------------------------- 跟读记录

    private void buildRecList() {
        List<JSONObject> list = Rec.list(this, 100);
        if (list.isEmpty()) {
            content.addView(empty("还没有跟读记录", "在阅读页点「跟读」，读完就能看到评分"));
            return;
        }
        for (JSONObject r : list) {
            content.addView(recRow(r), Ui.matchWrap());
            Ui.margin(content.getChildAt(content.getChildCount() - 1), 0, 0, 0, 10, this);
        }
    }

    private View recRow(final JSONObject r) {
        LinearLayout row = Ui.cardRow(this);
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));

        int acc = r.optInt("accuracy", 0);
        int tone = acc >= 80 ? Ui.GREEN : acc >= 50 ? Ui.AMBER : Ui.DANGER;
        int soft = acc >= 80 ? Ui.GREEN_SOFT : acc >= 50 ? 0xFFFFF4E0 : Ui.DANGER_SOFT;
        row.addView(Ui.chip(this, acc + "%", soft, tone));

        final boolean isWord = "word".equals(r.optString("type", "read"));
        LinearLayout col = Ui.column(this);
        String title = isWord ? "生词 · " + r.optString("word", "") : r.optString("title", "朗读");
        TextView t = Ui.text(this, title, 14, Ui.INK);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);

        final TextView sub = Ui.text(this, Rec.dateOf(r)
                + (isWord ? "" : " · Unit " + r.optInt("unit", 1)), 11, Ui.INK_FAINT);
        col.addView(sub);
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(col, 10, 0, 0, 0, this);

        final String audio = r.optString("audio", "");
        final boolean has = !audio.isEmpty() && new File(audio).exists();
        final String text = r.optString("text", "");
        final boolean canReview = !isWord && !text.isEmpty();
        final TextView play = Ui.text(this, has ? "▶" : "—", 13,
                has ? Ui.PRIMARY : 0xFFC8CFDA);
        play.setGravity(Gravity.CENTER);
        play.setBackground(Ui.bg(has ? Ui.PRIMARY_SOFT : 0xFFEDF0F6, 20, this));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                Ui.dp(this, 34), Ui.dp(this, 34));
        row.addView(play, plp);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (canReview) {
                    openReview(r, text, has ? new File(audio) : null);
                    return;
                }
                if (!has) {
                    Ui.toast(RecordsActivity.this, "这条没有保存录音");
                    return;
                }
                if (Media.isPlaying()) {
                    Media.stop();
                    play.setText("▶");
                    sub.setText(Rec.dateOf(r));
                    playingLabel = null;
                    return;
                }
                boolean ok = Media.play(new File(audio), new Media.Listener() {
                    @Override
                    public void onStart() {
                        play.setText("■");
                        sub.setText("播放中…  " + Rec.dateOf(r));
                    }

                    @Override
                    public void onDone() {
                        play.setText("▶");
                        sub.setText(Rec.dateOf(r));
                    }

                    @Override
                    public void onError(String msg) {
                        play.setText("▶");
                        sub.setText(Rec.dateOf(r));
                        Ui.toast(RecordsActivity.this, "播放失败：" + msg);
                    }
                });
                if (!ok) Ui.toast(RecordsActivity.this, "无法播放这条录音");
            }
        });
        return row;
    }

    /** 点记录：还原成评分卡（读对率、逐词对照、点评、录音） */
    private void openReview(JSONObject r, String text, File audio) {
        try {
            JSONObject asr = new JSONObject();
            asr.put("text", r.optString("heard", ""));
            Score.Result obj = Score.objective(text, asr);
            obj.wpm = r.optInt("wpm", obj.wpm);
            if (r.has("matched")) {
                obj.matched = r.optInt("matched", obj.matched);
                obj.wrong = r.optInt("wrong", obj.wrong);
                obj.missing = r.optInt("missing", obj.missing);
                obj.accuracy = r.optInt("accuracy", obj.accuracy);
            }
            JSONObject model = new JSONObject();
            model.put("score", r.optInt("score", obj.accuracy));
            model.put("fluency", r.optInt("fluency", 0));
            model.put("completeness", r.optInt("completeness", 0));
            model.put("comment", r.optString("comment", ""));
            if (r.optJSONArray("advice") != null) model.put("advice", r.optJSONArray("advice"));

            String sub2 = r.optString("title", "") + " · " + Rec.dateOf(r);
            ScoreView.show(this, obj, model, text, audio, null, sub2);
        } catch (Exception e) {
            Ui.toast(this, "打开失败：" + e.getMessage());
        }
    }

    private String when(long created, String fallback) {
        if (created <= 0) return fallback;
        return new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                .format(new java.util.Date(created));
    }

    private View empty(String title, String sub) {
        LinearLayout c = Ui.card(this);
        c.setGravity(Gravity.CENTER);
        c.setPadding(Ui.dp(this, 18), Ui.dp(this, 28), Ui.dp(this, 18), Ui.dp(this, 28));
        TextView t = Ui.h3(this, title);
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        TextView s = Ui.body(this, sub);
        s.setGravity(Gravity.CENTER);
        c.addView(s, Ui.matchWrap());
        Ui.margin(s, 0, 8, 0, 0, this);
        return c;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Media.stop();
    }
}
