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

/** 数学主入口：口算训练（配置 + 开始） */
public class MathActivity extends Activity {

    String level = MathGen.NORMAL;
    int count = 10;

    LinearLayout levelRow, countRow, startBtnWrap;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Keys.useSubject("math");
        Ui.theme(this);

        level = Pref.get("math_level", MathGen.NORMAL);
        count = Pref.getInt("math_count", 10);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(0xFFF9F7FA);

        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.gradient(new int[]{0xFF8E6BC7, 0xFF5B3F8C}, 24, false, this));
        head.setPadding(Ui.dp(this, 8), Ui.dp(this, 24), Ui.dp(this, 18), Ui.dp(this, 22));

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
        TextView t = Ui.text(this, "数学", 20, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(t);
        col.addView(Ui.text(this, "口算 · 拍照识题 · 错题本", 11, 0xB3FFFFFF));
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(head, Ui.matchWrap());

        ScrollView sv = new ScrollView(this);
        LinearLayout body = Ui.column(this);
        int p = Ui.dp(this, 16);
        body.setPadding(p, p, p, Ui.dp(this, 28));
        sv.addView(body, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // 统计
        int drills = 0, best = 0;
        for (org.json.JSONObject r : Rec.list(this, 999)) {
            if (!"drill".equals(r.optString("type"))) continue;
            drills++;
            int tot = r.optInt("total", 10);
            int ok = r.optInt("right", 0);
            int acc = tot == 0 ? 0 : Math.round(ok * 100f / tot);
            if (acc > best) best = acc;
        }
        LinearLayout stat = Ui.card(this);
        LinearLayout sr = Ui.row(this);
        sr.addView(metric(String.valueOf(drills), "练过"), weight1(this));
        sr.addView(metric(best == 0 ? "—" : best + " 分", "最好成绩"), weight1(this));
        sr.addView(metric(Points.total(this) + "", "总积分"), weight1(this));
        stat.addView(sr, Ui.matchWrap());
        body.addView(stat, Ui.matchWrap());
        Ui.margin(stat, 0, 0, 0, Ui.dp(this, 14), this);

        // 难度
        TextView lvLabel = Ui.text(this, "难度", 12, Ui.INK_FAINT);
        lvLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        body.addView(lvLabel, Ui.matchWrap());
        Ui.margin(lvLabel, Ui.dp(this, 4), 0, 0, Ui.dp(this, 8), this);

        levelRow = Ui.row(this);
        body.addView(levelRow, Ui.matchWrap());

        // 题量
        TextView ctLabel = Ui.text(this, "题量", 12, Ui.INK_FAINT);
        ctLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        body.addView(ctLabel, Ui.matchWrap());
        Ui.margin(ctLabel, Ui.dp(this, 4), Ui.dp(this, 16), 0, Ui.dp(this, 8), this);

        countRow = Ui.row(this);
        body.addView(countRow, Ui.matchWrap());

        // 开始
        startBtnWrap = Ui.column(this);
        body.addView(startBtnWrap, Ui.matchWrap());
        Ui.margin(startBtnWrap, 0, Ui.dp(this, 24), 0, 0, this);

        // 拍照识题
        LinearLayout photoCard = Ui.row(this);
        photoCard.setBackground(Ui.gradient(new int[]{0xFF9B7BD4, 0xFF6B4FA0}, 18, false, this));
        photoCard.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18));

        TextView pic = Ui.text(this, "📷", 26, 0xFFFFFFFF);
        pic.setGravity(Gravity.CENTER);
        photoCard.addView(pic, new LinearLayout.LayoutParams(Ui.dp(this, 44),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout pcol = Ui.column(this);
        TextView pt = Ui.text(this, "拍照识题", 16, 0xFFFFFFFF);
        pt.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        pcol.addView(pt);
        pcol.addView(Ui.text(this, "拍一道不会的题，出 5 道同类型的", 11, 0xCCFFFFFF));
        photoCard.addView(pcol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(pcol, 12, 0, 0, 0, this);

        photoCard.addView(Ui.text(this, "›", 20, 0xCCFFFFFF));
        photoCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MathActivity.this, MathPhotoActivity.class));
            }
        });
        body.addView(photoCard, Ui.matchWrap());
        Ui.margin(photoCard, 0, Ui.dp(this, 20), 0, Ui.dp(this, 12), this);

        // 我的练习
        LinearLayout hist = Ui.row(this);
        hist.setBackground(Ui.bg(0xFFFFFFFF, 18, this));
        hist.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        TextView hIcon = Ui.text(this, "📚", 20, Ui.INK);
        hIcon.setGravity(Gravity.CENTER);
        hist.addView(hIcon, new LinearLayout.LayoutParams(Ui.dp(this, 36),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout hCol = Ui.column(this);
        TextView hTitle = Ui.text(this, "我的练习", 14.5f, Ui.INK);
        hTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        hCol.addView(hTitle);
        int saved = com.dsh.study.MathStore.list(this).size();
        hCol.addView(Ui.text(this, saved == 0 ? "还没有保存的练习" : saved + " 份已保存",
                11, Ui.INK_FAINT));
        hist.addView(hCol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(hCol, 12, 0, 0, 0, this);
        hist.addView(Ui.text(this, "›", 18, 0xFFC8CCD6));
        hist.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MathActivity.this, MathHistoryActivity.class));
            }
        });
        body.addView(hist, Ui.matchWrap());
        Ui.margin(hist, 0, 0, 0, Ui.dp(this, 12), this);

        // 占位模块
        LinearLayout soon1 = soonCard("📖", "应用题");
        body.addView(soon1, Ui.matchWrap());
        Ui.margin(soon1, 0, Ui.dp(this, 20), 0, 0, this);
        LinearLayout soon2 = soonCard("📕", "错题本");
        body.addView(soon2, Ui.matchWrap());
        Ui.margin(soon2, 0, 0, 0, Ui.dp(this, 10), this);

        setContentView(root);
        renderLevel();
        renderCount();
        renderStart();
    }

    private LinearLayout.LayoutParams weight1(Activity a) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    }

    private View metric(String value, String label) {
        LinearLayout c = Ui.column(this);
        c.setGravity(Gravity.CENTER);
        TextView v = Ui.text(this, value, 20, 0xFF5B3F8C);
        v.setGravity(Gravity.CENTER);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        c.addView(v, Ui.matchWrap());
        TextView l = Ui.text(this, label, 10.5f, Ui.INK_FAINT);
        l.setGravity(Gravity.CENTER);
        c.addView(l, Ui.matchWrap());
        return c;
    }

    private void renderLevel() {
        levelRow.removeAllViews();
        String[][] lv = {
                {MathGen.EASY, "10 以内"},
                {MathGen.NORMAL, "20 以内"},
                {MathGen.HARD, "100 以内 + 乘除"}};
        for (int i = 0; i < lv.length; i++) {
            final String id = lv[i][0];
            boolean on = id.equals(level);
            TextView c = Ui.text(this, lv[i][1], 13, on ? 0xFFFFFFFF : Ui.INK_SUB);
            c.setGravity(Gravity.CENTER);
            c.setBackground(Ui.ripple(Ui.bg(on ? 0xFF5B3F8C : 0xFFFFFFFF, 14, this),
                    0x22000000, this));
            c.setPadding(Ui.dp(this, 12), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = Ui.dp(this, 8);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    level = id;
                    Pref.set("math_level", id);
                    renderLevel();
                    renderStart();
                }
            });
            levelRow.addView(c, lp);
        }
    }

    private void renderCount() {
        countRow.removeAllViews();
        int[] cs = {5, 10, 20};
        for (int i = 0; i < cs.length; i++) {
            final int n = cs[i];
            boolean on = n == count;
            TextView c = Ui.text(this, n + " 题", 13, on ? 0xFFFFFFFF : Ui.INK_SUB);
            c.setGravity(Gravity.CENTER);
            c.setBackground(Ui.ripple(Ui.bg(on ? 0xFF5B3F8C : 0xFFFFFFFF, 14, this),
                    0x22000000, this));
            c.setPadding(Ui.dp(this, 12), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = Ui.dp(this, 8);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    count = n;
                    Pref.setInt("math_count", n);
                    renderCount();
                    renderStart();
                }
            });
            countRow.addView(c, lp);
        }
    }

    private void renderStart() {
        startBtnWrap.removeAllViews();
        TextView start = Ui.button(this, "开始 · " + MathGen.levelName(level) + " · "
                + count + " 题", 0xFF5B3F8C);
        start.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent it = new Intent(MathActivity.this, DrillActivity.class);
                it.putExtra("level", level);
                it.putExtra("count", count);
                startActivity(it);
            }
        });
        startBtnWrap.addView(start, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)));
    }

    private LinearLayout soonCard(String emoji, String title) {
        LinearLayout card = Ui.row(this);
        card.setBackground(Ui.bg(0xFFF0EEF4, 18, this));
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        TextView ic = Ui.text(this, emoji, 20, Ui.INK_FAINT);
        ic.setGravity(Gravity.CENTER);
        card.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 36),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout col = Ui.column(this);
        TextView t = Ui.text(this, title, 14.5f, Ui.INK_SUB);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(t);
        col.addView(Ui.text(this, "正在准备", 11, Ui.INK_FAINT));
        card.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(col, 12, 0, 0, 0, this);
        return card;
    }
}
