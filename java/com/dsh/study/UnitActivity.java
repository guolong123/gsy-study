package com.dsh.study;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 单元详情页：一个单元的全部入口和进度都收在这里。
 * 从今日页「正在学」、教材页单元列表、单元列表操作，都进这里。
 */
public class UnitActivity extends Activity {

    String slug;
    int unitNo;
    Textbook.Book book;
    Textbook.Unit unit;

    LinearLayout content;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Keys.useSubject("english");
        Ui.theme(this);

        slug = getIntent().getStringExtra("slug");
        unitNo = getIntent().getIntExtra("unit", 1);
        book = Textbook.load(this, slug);
        unit = book == null ? null : book.unit(unitNo);
        if (book == null || unit == null) {
            Ui.toast(this, "找不到这个单元");
            finish();
            return;
        }

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        // 顶栏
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
        TextView t = Ui.text(this, unit.title.isEmpty() ? ("Unit " + unit.no) : unit.title,
                17, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        TextView sub = Ui.text(this, book.label + " · " + unit.words.size() + " 个生词"
                + (isCurrent() ? " · 正在学" : ""), 11, 0xB3FFFFFF);
        col.addView(sub);
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(head, Ui.matchWrap());

        ScrollView sv = new ScrollView(this);
        content = Ui.column(this);
        int p = Ui.dp(this, 14);
        content.setPadding(p, p, p, Ui.dp(this, 28));
        sv.addView(content, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        render();
    }

    private boolean isCurrent() {
        return Textbook.currentUnit(this) == unitNo
                && slug.equals(Textbook.currentSlug(this));
    }

    private void render() {
        content.removeAllViews();

        // 主操作
        content.addView(actionsCard(), Ui.matchWrap());
        Ui.margin(content.getChildAt(content.getChildCount() - 1), 0, 0, 0, 12, this);

        // 进度
        content.addView(progressCard(), Ui.matchWrap());
        Ui.margin(content.getChildAt(content.getChildCount() - 1), 0, 0, 0, 12, this);

        // 设为当前单元
        if (!isCurrent()) {
            TextView set = Ui.button(this, "设为当前单元", Ui.PRIMARY);
            set.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Textbook.setCurrent(UnitActivity.this, slug);
                    Textbook.setCurrentUnit(UnitActivity.this, unitNo);
                    Ui.toast(UnitActivity.this, "已设为当前单元");
                    render();
                }
            });
            content.addView(set, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)));
            Ui.margin(set, 0, 0, 0, 12, this);
        }

        // 最近记录
        View rec = recentCard();
        if (rec != null) {
            content.addView(rec, Ui.matchWrap());
        }
    }

    private View actionsCard() {
        LinearLayout card = Ui.card(this);

        LinearLayout row1 = Ui.row(this);
        row1.addView(bigAction("📖", "开始上课", "按教案一步步学", 0xFF4C6FFF, 0xFF7B61FF,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ensureCurrent();
                        startActivity(new Intent(UnitActivity.this, LessonActivity.class));
                    }
                }), new LinearLayout.LayoutParams(0, Ui.dp(this, 86), 1));

        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(0, Ui.dp(this, 86), 1);
        m1.leftMargin = Ui.dp(this, 10);
        row1.addView(bigAction("📝", "单元测验", "听力 + 笔试 + 阅读", 0xFFFF8A5B, 0xFFFF6B6B,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent it = new Intent(UnitActivity.this, QuizActivity.class);
                        it.putExtra("slug", slug);
                        it.putExtra("scope", "u" + unitNo);
                        startActivity(it);
                    }
                }), m1);
        card.addView(row1, Ui.matchWrap());
        Ui.margin(row1, 0, 0, 0, Ui.dp(this, 10), this);

        LinearLayout row2 = Ui.row(this);
        row2.addView(smallAction("生词表", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showWords();
            }
        }), new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1));

        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1);
        m2.leftMargin = Ui.dp(this, 8);
        row2.addView(smallAction("背单词", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent it = new Intent(UnitActivity.this, WordCardActivity.class);
                it.putExtra("slug", slug);
                it.putExtra("unit", unitNo);
                startActivity(it);
            }
        }), m2);

        LinearLayout.LayoutParams m3 = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1);
        m3.leftMargin = Ui.dp(this, 8);
        TextView talk = smallAction("口语对话", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!Pref.getBool(Keys.talk(), false)) {
                    Ui.toast(UnitActivity.this, "先在设置里打开「口语对话」");
                    return;
                }
                ensureCurrent();
                startActivity(new Intent(UnitActivity.this, TalkActivity.class));
            }
        });
        row2.addView(talk, m3);
        card.addView(row2, Ui.matchWrap());

        return card;
    }

    private View bigAction(String emoji, String title, String sub, int c1, int c2,
                           View.OnClickListener onClick) {
        LinearLayout box = Ui.column(this);
        box.setGravity(Gravity.CENTER);
        box.setBackground(Ui.gradient(new int[]{c1, c2}, 16, false, this));
        TextView e = Ui.text(this, emoji, 20, 0xFFFFFFFF);
        e.setGravity(Gravity.CENTER);
        box.addView(e, Ui.matchWrap());
        TextView t = Ui.text(this, title, 13.5f, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        box.addView(t, Ui.matchWrap());
        Ui.margin(t, 0, Ui.dp(this, 3), 0, 0, this);
        TextView s = Ui.text(this, sub, 9.5f, 0xCCFFFFFF);
        s.setGravity(Gravity.CENTER);
        box.addView(s, Ui.matchWrap());
        box.setOnClickListener(onClick);
        return box;
    }

    private TextView smallAction(String label, View.OnClickListener onClick) {
        TextView t = Ui.text(this, label, 12.5f, Ui.INK_SUB);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.ripple(Ui.bg(0xFFF4F6FB, 14, this), 0x22000000, this));
        t.setOnClickListener(onClick);
        return t;
    }

    private View progressCard() {
        LinearLayout card = Ui.card(this);
        TextView h = Ui.h3(this, "学习进度");
        card.addView(h, Ui.matchWrap());
        Ui.margin(h, 0, 0, 0, Ui.dp(this, 10), this);

        int known = 0;
        for (Textbook.Word w : unit.words) {
            if (Pref.getBool(Keys.kw(slug, unitNo, w.w), false)) known++;
        }
        int lessonTimes = 0, bestQuiz = -1;
        for (JSONObject r : Rec.list(this, 999)) {
            String type = r.optString("type");
            if ("lesson".equals(type) && slug.equals(r.optString("slug"))
                    && r.optInt("unit") == unitNo) {
                lessonTimes++;
            } else if ("quiz".equals(type) && slug.equals(r.optString("slug"))
                    && ("u" + unitNo).equals(r.optString("scope"))) {
                int got = r.optInt("got");
                int tot = r.optInt("total", 100);
                int pct = tot == 0 ? 0 : Math.round(got * 100f / tot);
                if (pct > bestQuiz) bestQuiz = pct;
            }
        }

        card.addView(statRow("生词掌握", known + " / " + unit.words.size()));
        card.addView(statRow("上过课", lessonTimes + " 次"));
        card.addView(statRow("测验最好", bestQuiz < 0 ? "还没测过" : bestQuiz + " 分"));
        return card;
    }

    private View statRow(String label, String value) {
        LinearLayout r = Ui.row(this);
        TextView l = Ui.text(this, label, 12.5f, Ui.INK_FAINT);
        r.addView(l, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView v = Ui.text(this, value, 13, Ui.INK);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        r.addView(v);
        LinearLayout wrap = Ui.column(this);
        wrap.addView(r, Ui.matchWrap());
        Ui.margin(r, 0, Ui.dp(this, 6), 0, 0, this);
        return wrap;
    }

    private View recentCard() {
        List<JSONObject> mine = new ArrayList<>();
        for (JSONObject r : Rec.list(this, 999)) {
            if (slug.equals(r.optString("slug"))) {
                String type = r.optString("type");
                if ("quiz".equals(type)) {
                    if (("u" + unitNo).equals(r.optString("scope"))) mine.add(r);
                } else if ("lesson".equals(type) && r.optInt("unit") == unitNo) {
                    mine.add(r);
                }
            }
            if (mine.size() >= 5) break;
        }
        if (mine.isEmpty()) return null;

        LinearLayout card = Ui.card(this);
        card.addView(Ui.h3(this, "最近记录"));
        Ui.margin(card.getChildAt(0), 0, 0, 0, Ui.dp(this, 10), this);

        for (JSONObject r : mine) {
            String type = r.optString("type");
            String text;
            if ("quiz".equals(type)) {
                int got = r.optInt("got"), tot = r.optInt("total", 100);
                text = "测验 " + got + "/" + tot;
            } else {
                text = "课堂 " + r.optInt("steps") + " 屏";
            }
            String when = new java.text.SimpleDateFormat("MM-dd HH:mm",
                    java.util.Locale.CHINA).format(new java.util.Date(r.optLong("time")));

            LinearLayout row = Ui.row(this);
            row.addView(Ui.text(this, text, 12.5f, Ui.INK), new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            row.addView(Ui.text(this, when, 11, Ui.INK_FAINT));
            card.addView(row, Ui.matchWrap());
            Ui.margin(row, 0, Ui.dp(this, 6), 0, 0, this);
        }
        return card;
    }

    private void ensureCurrent() {
        if (!isCurrent()) {
            Textbook.setCurrent(this, slug);
            Textbook.setCurrentUnit(this, unitNo);
        }
    }

    private void showWords() {
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
        StringBuilder sb = new StringBuilder();
        for (Textbook.Word w : unit.words) {
            sb.append(w.w).append("　").append(w.zh).append("\n");
        }
        b.setTitle(unit.title.isEmpty() ? "Unit " + unit.no : unit.title);
        b.setMessage(sb.toString().trim());
        b.setPositiveButton("知道了", null);
        b.show();
    }
}
