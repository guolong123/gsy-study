package com.dsh.study;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 积分中心：查看总分、输入消费项目扣分、查看获得/消费记录。
 */
public class PointsActivity extends Activity {

    TextView totalView;
    TextView subView;
    LinearLayout recordBox;
    TextView filterAll, filterEarn, filterSpend;
    String filter = "all";     // all / earn / spend
    EditText itemInput;
    EditText pointInput;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Ui.theme(this);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        // 顶栏
        LinearLayout header = Ui.row(this);
        header.setBackground(Ui.hero(this, 22, true));
        header.setPadding(Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 18));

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

        LinearLayout col = Ui.column(this);
        TextView t = Ui.text(this, "积分", 17, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(t);
        subView = Ui.text(this, "获得与消费都在这里", 11, 0xB3FFFFFF);
        col.addView(subView);
        header.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(header, Ui.matchWrap());

        ScrollView sv = new ScrollView(this);
        LinearLayout body = Ui.column(this);
        int p = Ui.dp(this, 14);
        body.setPadding(p, p, p, Ui.dp(this, 28));
        sv.addView(body, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // ---------------- 总分卡片
        LinearLayout pts = Ui.card(this);
        LinearLayout topRow = Ui.row(this);
        LinearLayout left = Ui.column(this);
        left.addView(Ui.text(this, "当前积分", 12.5f, Ui.INK_FAINT));
        totalView = Ui.text(this, "", 34, Ui.PRIMARY);
        totalView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        left.addView(totalView);
        topRow.addView(left, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout right = Ui.column(this);
        right.setGravity(Gravity.END);
        TextView tEarn = Ui.text(this, "", 12, Ui.GREEN);
        tEarn.setId(android.R.id.title);
        right.addView(tEarn);
        TextView tSpend = Ui.text(this, "", 12, Ui.DANGER);
        tSpend.setId(android.R.id.text1);
        right.addView(tSpend);
        topRow.addView(right);
        pts.addView(topRow, Ui.matchWrap());

        LinearLayout foot = Ui.row(this);
        TextView streak = Ui.text(this, "", 11.5f, Ui.INK_FAINT);
        streak.setId(android.R.id.text2);
        foot.addView(streak);
        pts.addView(foot, Ui.matchWrap());
        Ui.margin(foot, 0, Ui.dp(this, 8), 0, 0, this);
        body.addView(pts, Ui.matchWrap());
        Ui.margin(pts, 0, 0, 0, Ui.dp(this, 12), this);

        // ---------------- 消费卡片
        LinearLayout spendCard = Ui.card(this);
        TextView sh = Ui.text(this, "消费积分", 14, Ui.INK);
        sh.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        spendCard.addView(sh, Ui.matchWrap());
        TextView sd = Ui.text(this, "输入消费项目，扣除对应积分", 11.5f, Ui.INK_FAINT);
        spendCard.addView(sd, Ui.matchWrap());
        Ui.margin(sd, 0, Ui.dp(this, 3), 0, Ui.dp(this, 10), this);

        itemInput = input("消费项目，比如：换贴纸", InputType.TYPE_CLASS_TEXT);
        spendCard.addView(itemInput, Ui.matchWrap());
        Ui.margin(itemInput, 0, 0, 0, Ui.dp(this, 8), this);

        pointInput = input("扣多少分", InputType.TYPE_CLASS_NUMBER);
        spendCard.addView(pointInput, Ui.matchWrap());
        Ui.margin(pointInput, 0, 0, 0, Ui.dp(this, 10), this);

        TextView spendBtn = Ui.button(this, "扣除积分", Ui.PRIMARY);
        spendBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doSpend();
            }
        });
        spendCard.addView(spendBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 46)));
        body.addView(spendCard, Ui.matchWrap());
        Ui.margin(spendCard, 0, 0, 0, Ui.dp(this, 12), this);

        // ---------------- 记录卡片
        LinearLayout recCard = Ui.card(this);
        LinearLayout recHead = Ui.row(this);
        TextView rh = Ui.text(this, "积分记录", 14, Ui.INK);
        rh.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        recHead.addView(rh, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        filterAll = filterChip("全部", "all");
        filterEarn = filterChip("获得", "earn");
        filterSpend = filterChip("消费", "spend");
        recHead.addView(filterAll);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        l1.leftMargin = Ui.dp(this, 6);
        recHead.addView(filterEarn, l1);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        l2.leftMargin = Ui.dp(this, 6);
        recHead.addView(filterSpend, l2);
        recCard.addView(recHead, Ui.matchWrap());
        Ui.margin(recHead, 0, 0, 0, Ui.dp(this, 8), this);

        recordBox = Ui.column(this);
        recCard.addView(recordBox, Ui.matchWrap());
        body.addView(recCard, Ui.matchWrap());

        setContentView(root);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private EditText input(String hint, int type) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(type);
        et.setSingleLine(true);
        et.setTextSize(13.5f);
        et.setTextColor(Ui.INK);
        et.setHintTextColor(Ui.INK_FAINT);
        et.setBackground(Ui.bg(0xFFF4F6FB, 12, this));
        et.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        return et;
    }

    private TextView filterChip(String label, final String key) {
        TextView t = Ui.text(this, label, 11.5f, Ui.INK_SUB);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                filter = key;
                refresh();
            }
        });
        return t;
    }

    private void styleChips() {
        TextView[] all = {filterAll, filterEarn, filterSpend};
        String[] keys = {"all", "earn", "spend"};
        for (int i = 0; i < all.length; i++) {
            boolean on = keys[i].equals(filter);
            TextView t = all[i];
            t.setTextColor(on ? 0xFFFFFFFF : Ui.INK_SUB);
            t.setBackground(Ui.ripple(Ui.bg(on ? Ui.PRIMARY : 0xFFF1F4FA, 10, this),
                    0x22000000, this));
        }
    }

    private void refresh() {
        totalView.setText(String.valueOf(Points.total(this)));
        subView.setText("获得 " + Points.todayPoints(this) + " · 消费 "
                + Points.todaySpent(this) + "（今日）");
        styleChips();

        // 顶部今日明细（用 id 复用）
        TextView tEarn = (TextView) findViewById(android.R.id.title);
        TextView tSpend = (TextView) findViewById(android.R.id.text1);
        TextView streak = (TextView) findViewById(android.R.id.text2);
        if (tEarn != null) tEarn.setText("今日 +" + Points.todayPoints(this));
        if (tSpend != null) tSpend.setText("今日 -" + Points.todaySpent(this));
        int st = Points.streak(this);
        if (streak != null) {
            streak.setText(st > 0 ? "🔥 连续 " + st + " 天" : "还没开始打卡");
        }

        recordBox.removeAllViews();
        List<JSONObject> all = Points.records(this);
        int shown = 0;
        for (JSONObject r : all) {
            boolean spend = Points.isSpend(r);
            if ("earn".equals(filter) && spend) continue;
            if ("spend".equals(filter) && !spend) continue;
            recordBox.addView(row(r, spend), Ui.matchWrap());
            shown++;
        }
        if (shown == 0) {
            TextView empty = Ui.text(this, "还没有记录", 12.5f, Ui.INK_FAINT);
            empty.setGravity(Gravity.CENTER);
            recordBox.addView(empty, Ui.matchWrap());
            Ui.margin(empty, 0, Ui.dp(this, 18), 0, Ui.dp(this, 18), this);
        }
    }

    private View row(JSONObject r, boolean spend) {
        LinearLayout row = Ui.row(this);
        row.setPadding(Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10));

        LinearLayout col = Ui.column(this);
        TextView label = Ui.text(this, r.optString("label", spend ? "消费" : "积分"), 13.5f, Ui.INK);
        col.addView(label, Ui.matchWrap());

        String who = subjectName(r.optString("subject", ""));
        long at = r.optLong("at", 0);
        String when = r.optString("date", "");
        if (at > 0) {
            when += " " + new SimpleDateFormat("HH:mm", Locale.getDefault())
                    .format(new Date(at));
        }
        String sub = when + (who.isEmpty() ? "" : " · " + who);
        TextView st = Ui.text(this, sub, 10.5f, Ui.INK_FAINT);
        col.addView(st, Ui.matchWrap());
        Ui.margin(st, 0, Ui.dp(this, 2), 0, 0, this);
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        int pts = r.optInt("points", 0);
        TextView val = Ui.text(this, (pts > 0 ? "+" : "") + pts, 15,
                pts > 0 ? Ui.GREEN : Ui.DANGER);
        val.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        row.addView(val);

        return row;
    }

    private String subjectName(String s) {
        switch (s) {
            case "english": return "英语";
            case "math": return "数学";
            case "chinese": return "语文";
            case "spend": return "消费";
            default: return "";
        }
    }

    private void doSpend() {
        String item = itemInput.getText().toString().trim();
        String ps = pointInput.getText().toString().trim();
        if (item.isEmpty()) {
            Ui.toast(this, "填一下消费项目");
            return;
        }
        int pts;
        try {
            pts = Integer.parseInt(ps);
        } catch (Exception e) {
            pts = 0;
        }
        if (pts <= 0) {
            Ui.toast(this, "积分要填正整数");
            return;
        }
        int total = Points.total(this);
        if (total < pts) {
            Ui.toast(this, "积分不够，还差 " + (pts - total) + " 分");
            return;
        }
        int now = Points.spend(this, item, pts);
        if (now < 0) {
            Ui.toast(this, "扣分失败，再试一次");
            return;
        }
        itemInput.setText("");
        pointInput.setText("");
        Ui.toast(this, "已扣除 " + pts + " 分，剩余 " + now + " 分");
        refresh();
    }
}
