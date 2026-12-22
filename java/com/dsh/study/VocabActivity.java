package com.dsh.study;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.List;

/** 生词本：阅读时点词加进来的单词都在这 */
public class VocabActivity extends Activity {

    LinearLayout content;
    TextView countView;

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
        LinearLayout hcol = Ui.column(this);
        TextView title = Ui.text(this, "生词本", 17, 0xFFFFFFFF);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        hcol.addView(title);
        countView = Ui.text(this, "", 11, 0xB3FFFFFF);
        hcol.addView(countView);
        header.addView(hcol);
        root.addView(header, Ui.matchWrap());

        ScrollView sv = new ScrollView(this);
        content = Ui.column(this);
        int p = Ui.dp(this, 16);
        content.setPadding(p, p, p, Ui.dp(this, 28));
        sv.addView(content, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        reload();
    }

    private void reload() {
        content.removeAllViews();
        List<JSONObject> list = Vocab.list(this);
        countView.setText("共 " + list.size() + " 个词");
        if (list.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.setGravity(Gravity.CENTER);
            TextView t = Ui.h3(this, "生词本还是空的");
            t.setGravity(Gravity.CENTER);
            c.addView(t);
            TextView s = Ui.body(this, "在阅读页点任意一个单词，查完点「加入生词本」");
            s.setGravity(Gravity.CENTER);
            c.addView(s, Ui.matchWrap());
            Ui.margin(s, 0, 8, 0, 0, this);
            content.addView(c, Ui.matchWrap());
            return;
        }
        for (final JSONObject o : list) {
            LinearLayout row = Ui.cardRow(this);
            row.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 12), Ui.dp(this, 13));

            LinearLayout col = Ui.column(this);
            TextView w = Ui.text(this, o.optString("w", ""), 17, Ui.INK);
            w.setTypeface(Typeface.create("serif", Typeface.BOLD));
            col.addView(w);
            String zh = o.optString("zh", "");
            if (!zh.isEmpty()) col.addView(Ui.text(this, zh, 13, Ui.INK_SUB));
            String src = o.optString("source", "");
            if (!src.isEmpty()) {
                TextView s = Ui.text(this, src, 10.5f, Ui.INK_FAINT);
                s.setMaxLines(1);
                s.setEllipsize(android.text.TextUtils.TruncateAt.END);
                col.addView(s);
            }
            row.addView(col, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));

            TextView spk = Ui.text(this, "🔊", 14, Ui.PRIMARY);
            spk.setBackground(Ui.bg(Ui.PRIMARY_SOFT, 18, this));
            spk.setGravity(Gravity.CENTER);
            row.addView(spk, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Say.word(VocabActivity.this, o.optString("w", ""));
                }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    confirmRemove(o.optString("w", ""));
                    return true;
                }
            });

            content.addView(row, Ui.matchWrap());
            Ui.margin(row, 0, 0, 0, 10, this);
        }
        TextView tip = Ui.text(this, "点单词听发音，长按可删除", 11, Ui.INK_FAINT);
        tip.setGravity(Gravity.CENTER);
        content.addView(tip, Ui.matchWrap());
        Ui.margin(tip, 0, 8, 0, 0, this);
    }

    private void confirmRemove(final String word) {
        new AlertDialog.Builder(this)
                .setTitle("从生词本移除？")
                .setMessage(word)
                .setPositiveButton("移除", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Vocab.remove(VocabActivity.this, word);
                        reload();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }
}
