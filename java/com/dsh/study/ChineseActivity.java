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

/**
 * 语文主入口：模块列表。目前只有「古诗文朗诵」，后面可以加字词听写、作文等。
 */
public class ChineseActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Keys.useSubject("chinese");
        Ui.theme(this);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(0xFFF7F6F2);

        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.gradient(new int[]{0xFF6B8E6B, 0xFF4E7A5E}, 24, false, this));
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
        TextView t = Ui.text(this, "语文", 20, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("serif", Typeface.BOLD));
        col.addView(t);
        col.addView(Ui.text(this, "古诗文 · 听写 · 作文", 11, 0xB3FFFFFF));
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView voiceBtn = Ui.text(this, "🔊", 18, 0xCCFFFFFF);
        voiceBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        voiceBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showVoiceDialog();
            }
        });
        head.addView(voiceBtn);
        root.addView(head, Ui.matchWrap());

        ScrollView sv = new ScrollView(this);
        LinearLayout body = Ui.column(this);
        int p = Ui.dp(this, 16);
        body.setPadding(p, p, p, Ui.dp(this, 28));
        sv.addView(body, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // 古诗文朗诵
        int total = Chinese.list(this).size();
        int done = 0;
        for (org.json.JSONObject o : Chinese.list(this)) {
            if (o.optBoolean("recited")) done++;
        }
        body.addView(moduleCard("🏮", "古诗文朗诵",
                total == 0 ? "还没有内容，进去添加第一篇"
                        : (total + " 篇 · 已背 " + done + " 篇"),
                0xFF6B8E6B, 0xFF3F6B4E, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(ChineseActivity.this, PoetryListActivity.class));
                    }
                }), Ui.matchWrap());
        Ui.margin(body.getChildAt(body.getChildCount() - 1), 0, 0, 0, Ui.dp(this, 12), this);

        // 占位：后续模块
        body.addView(soonCard("✍️", "字词听写"));
        Ui.margin(body.getChildAt(body.getChildCount() - 1), 0, 0, 0, Ui.dp(this, 10), this);
        body.addView(soonCard("📝", "作文指导"));

        setContentView(root);
    }

    /** 音色选择：点一下试听，选中即保存 */
    private void showVoiceDialog() {
        final String[] labels = Voice.labels();
        final String[] ids = Voice.list();
        int cur = Voice.index(this);

        new android.app.AlertDialog.Builder(this)
                .setTitle("朗诵音色")
                .setSingleChoiceItems(labels, cur,
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int i) {
                                Voice.set(ChineseActivity.this, ids[i]);
                                Say.word(ChineseActivity.this, "床前明月光，疑是地上霜。");
                                d.dismiss();
                            }
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private View moduleCard(String emoji, String title, String sub, int c1, int c2,
                            View.OnClickListener onClick) {
        LinearLayout card = Ui.row(this);
        card.setBackground(Ui.gradient(new int[]{c1, c2}, 20, false, this));
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20));

        TextView ic = Ui.text(this, emoji, 30, 0xFFFFFFFF);
        ic.setGravity(Gravity.CENTER);
        card.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 48),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout col = Ui.column(this);
        TextView t = Ui.text(this, title, 17, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("serif", Typeface.BOLD));
        col.addView(t);
        col.addView(Ui.text(this, sub, 11.5f, 0xCCFFFFFF));
        card.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(col, 14, 0, 0, 0, this);

        card.addView(Ui.text(this, "›", 22, 0xCCFFFFFF));
        card.setOnClickListener(onClick);
        return card;
    }

    private View soonCard(String emoji, String title) {
        LinearLayout card = Ui.row(this);
        card.setBackground(Ui.bg(0xFFF0F0EC, 18, this));
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));

        TextView ic = Ui.text(this, emoji, 22, Ui.INK_FAINT);
        ic.setGravity(Gravity.CENTER);
        card.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 40),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout col = Ui.column(this);
        TextView t = Ui.text(this, title, 15, Ui.INK_SUB);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(t);
        col.addView(Ui.text(this, "正在准备", 11, Ui.INK_FAINT));
        card.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(col, 12, 0, 0, 0, this);
        return card;
    }
}
