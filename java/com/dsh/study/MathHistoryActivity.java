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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** 保存下来的数学练习 */
public class MathHistoryActivity extends Activity {

    LinearLayout body;
    TextView status;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Keys.useSubject("math");
        Ui.theme(this);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(0xFFF9F7FA);

        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.gradient(new int[]{0xFF8E6BC7, 0xFF5B3F8C}, 24, false, this));
        head.setPadding(Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 17));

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
        TextView t = Ui.text(this, "我的练习", 17, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(t);
        status = Ui.text(this, "", 11, 0xB3FFFFFF);
        col.addView(status);
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(head, Ui.matchWrap());

        ScrollView sv = new ScrollView(this);
        body = Ui.column(this);
        int p = Ui.dp(this, 14);
        body.setPadding(p, p, p, Ui.dp(this, 24));
        sv.addView(body, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        body.removeAllViews();
        List<JSONObject> all = MathStore.list(this);
        status.setText(all.isEmpty() ? "还没有保存的练习" : all.size() + " 份练习");

        if (all.isEmpty()) {
            LinearLayout card = Ui.card(this);
            card.setGravity(Gravity.CENTER);
            card.setPadding(Ui.dp(this, 18), Ui.dp(this, 30), Ui.dp(this, 18), Ui.dp(this, 30));
            TextView e = Ui.text(this, "还没有保存的练习", 14.5f, Ui.INK);
            e.setGravity(Gravity.CENTER);
            card.addView(e, Ui.matchWrap());
            TextView d = Ui.text(this, "去「拍照识题」拍一道题，\n生成后会自动存到这里",
                    12.5f, Ui.INK_FAINT);
            d.setGravity(Gravity.CENTER);
            d.setLineSpacing(Ui.dp(this, 4), 1f);
            card.addView(d, Ui.matchWrap());
            Ui.margin(d, 0, Ui.dp(this, 10), 0, 0, this);
            body.addView(card, Ui.matchWrap());
            return;
        }

        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.bg(0xFFFFFFFF, 18, this));
        card.setElevation(Ui.dp(this, 1));

        for (int i = 0; i < all.size(); i++) {
            final JSONObject o = all.get(i);
            card.addView(row(o), Ui.matchWrap());
            if (i < all.size() - 1) {
                View line = new View(this);
                line.setBackgroundColor(0xFFF0F1F5);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
                lp.leftMargin = Ui.dp(this, 16);
                card.addView(line, lp);
            }
        }
        body.addView(card, Ui.matchWrap());
    }

    private View row(final JSONObject o) {
        LinearLayout row = Ui.row(this);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));

        LinearLayout col = Ui.column(this);
        TextView title = Ui.text(this, o.optString("kindName", "数学练习"), 15, Ui.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(title, Ui.matchWrap());

        JSONArray ps = o.optJSONArray("practices");
        int n = ps == null ? 0 : ps.length();
        long t = o.optLong("savedAt", 0);
        String when = "";
        if (t > 0) {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("MM-dd HH:mm",
                    java.util.Locale.getDefault());
            when = f.format(new java.util.Date(t)) + " · ";
        }
        col.addView(Ui.text(this, when + n + " 道题", 11.5f, Ui.INK_FAINT));
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        row.addView(Ui.text(this, "›", 17, 0xFFC8CCD6));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent it = new Intent(MathHistoryActivity.this, MathPhotoActivity.class);
                it.putExtra("id", o.optString("id"));
                startActivity(it);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                confirmDelete(o);
                return true;
            }
        });
        return row;
    }

    private void confirmDelete(final JSONObject o) {
        new android.app.AlertDialog.Builder(this)
                .setTitle("删除这份练习？")
                .setMessage(o.optString("kindName", "数学练习"))
                .setPositiveButton("删除", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        MathStore.delete(MathHistoryActivity.this, o.optString("id"));
                        refresh();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }
}
