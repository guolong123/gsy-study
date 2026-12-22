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

/**
 * 备课记录页：看每次教案生成都调了什么工具、图片成没成、错在哪。
 */
public class LessonLogActivity extends Activity {

    LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Ui.theme(this);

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
        TextView t = Ui.text(this, "备课记录", 16, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(t);
        col.addView(Ui.text(this, "每次生成教案的工具调用与图片结果", 11, 0xB3FFFFFF));
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView clear = Ui.text(this, "清空", 12, 0xFFFFFFFF);
        clear.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 16, this), 0x33FFFFFF, this));
        clear.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(LessonLogActivity.this)
                        .setTitle("清空全部备课记录？")
                        .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                LessonLog.clear(LessonLogActivity.this);
                                render();
                            }
                        })
                        .setNegativeButton("取消", null)
                        .show();
            }
        });
        head.addView(clear);
        root.addView(head, Ui.matchWrap());

        ScrollView scroll = new ScrollView(this);
        list = Ui.column(this);
        int p = Ui.dp(this, 14);
        list.setPadding(p, p, p, p);
        scroll.addView(list, Ui.matchWrap());
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        render();
    }

    private void render() {
        list.removeAllViews();
        List<String> runs = LessonLog.runs(this);
        if (runs.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.body(this, "还没有记录。\n\n去上一节课，或者点「重做」重新生成教案，这里就会记下来。"));
            list.addView(c, Ui.matchWrap());
            return;
        }
        for (String id : runs) {
            list.addView(runCard(id), Ui.matchWrap());
            Ui.margin(list.getChildAt(list.getChildCount() - 1), 0, 0, 0, 12, this);
        }
    }

    private View runCard(String id) {
        List<JSONObject> evs = LessonLog.events(this, id);
        LinearLayout card = Ui.card(this);

        String book = "", unit = "";
        long start = 0, end = 0;
        boolean ok = false;
        int steps = 0, toolN = 0, imgN = 0, imgOk = 0;
        String err = "";
        for (JSONObject e : evs) {
            String kind = e.optString("kind");
            if ("begin".equals(kind)) {
                book = e.optString("book");
                unit = e.optString("unit");
                start = e.optLong("t");
            } else if ("end".equals(kind)) {
                end = e.optLong("t");
                ok = e.optBoolean("ok");
                steps = e.optInt("steps");
                err = e.optString("err", "");
            } else if ("tool".equals(kind)) {
                toolN++;
            } else if ("image".equals(kind)) {
                imgN++;
                if (e.optBoolean("ok")) imgOk++;
            }
        }

        LinearLayout top = Ui.row(this);
        TextView title = Ui.text(this, book + " · " + unit, 14, Ui.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setMaxLines(2);
        top.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        String tag = err.isEmpty() ? (ok ? "成功" : "未完成") : "失败";
        TextView badge = Ui.chip(this, tag,
                err.isEmpty() ? (ok ? 0xFFE8F6EC : 0xFFEFF3FB) : Ui.DANGER_SOFT,
                err.isEmpty() ? (ok ? Ui.GREEN : Ui.INK_SUB) : Ui.DANGER);
        top.addView(badge);
        card.addView(top, Ui.matchWrap());

        String meta = LessonLog.fmt(start) + " · 工具 " + toolN + " 次 · 图 "
                + imgOk + "/" + imgN + (end > 0 ? " · " + ((end - start) / 1000) + "s" : "")
                + (steps > 0 ? " · " + steps + " 步" : "");
        TextView m = Ui.text(this, meta, 11, Ui.INK_FAINT);
        card.addView(m, Ui.matchWrap());
        Ui.margin(m, 0, 4, 0, 0, this);

        if (!err.isEmpty()) {
            TextView e1 = Ui.text(this, "错误：" + err, 11.5f, Ui.DANGER);
            e1.setLineSpacing(Ui.dp(this, 2), 1f);
            card.addView(e1, Ui.matchWrap());
            Ui.margin(e1, 0, 6, 0, 0, this);
        }

        // 事件明细
        StringBuilder sb = new StringBuilder();
        long t0 = start;
        for (JSONObject e : evs) {
            String kind = e.optString("kind");
            if ("begin".equals(kind) || "end".equals(kind)) continue;
            long dt = e.optLong("t") - t0;
            sb.append("+").append(String.format(java.util.Locale.US, "%.1fs", dt / 1000.0));
            if ("tool".equals(kind)) {
                sb.append("  ").append(e.optBoolean("ok") ? "✓" : "✗")
                        .append(" ").append(e.optString("name"));
                String arg = e.optString("arg");
                if (!arg.isEmpty()) sb.append("(").append(arg).append(")");
                String er = e.optString("err");
                if (!er.isEmpty()) sb.append(" → ").append(er);
            } else if ("image".equals(kind)) {
                sb.append("  ").append(e.optBoolean("ok") ? "🖼" : "✗🖼")
                        .append(" ").append(e.optString("word"));
                String sent = e.optString("sentence");
                if (!sent.isEmpty()) sb.append(" ← ").append(sent);
                String er = e.optString("err");
                if (!er.isEmpty()) sb.append(" → ").append(er);
            }
            sb.append("\n");
        }
        if (sb.length() > 0) {
            TextView detail = Ui.text(this, sb.toString().trim(), 10.5f, 0xFF5A6678);
            detail.setTypeface(Typeface.MONOSPACE);
            detail.setLineSpacing(Ui.dp(this, 2), 1f);
            card.addView(detail, Ui.matchWrap());
            Ui.margin(detail, 0, 10, 0, 0, this);
        }
        return card;
    }
}
