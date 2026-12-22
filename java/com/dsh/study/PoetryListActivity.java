package com.dsh.study;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 古诗文列表：筛选（类型 / 进度）+ 分组 + 添加。
 */
public class PoetryListActivity extends Activity {

    final Handler h = new Handler(Looper.getMainLooper());

    String filterType = "all";     // all / poem / ci / prose
    String filterState = "all";    // all / todo / done

    LinearLayout listBox;
    LinearLayout chipsRow;
    TextView status;
    EditText input;
    TextView addBtn;
    boolean busy = false;
    boolean polling = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Keys.useSubject("chinese");
        Ui.theme(this);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(0xFFF7F6F2);

        // 顶栏
        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.gradient(new int[]{0xFF6B8E6B, 0xFF4E7A5E}, 24, false, this));
        head.setPadding(Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 18));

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
        TextView t = Ui.text(this, "古诗文朗诵", 17, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("serif", Typeface.BOLD));
        col.addView(t);
        status = Ui.text(this, "", 11, 0xB3FFFFFF);
        col.addView(status);
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(head, Ui.matchWrap());

        // 筛选
        chipsRow = Ui.column(this);
        chipsRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 4));
        root.addView(chipsRow, Ui.matchWrap());

        // 列表
        ScrollView sv = new ScrollView(this);
        listBox = Ui.column(this);
        int p = Ui.dp(this, 14);
        listBox.setPadding(p, Ui.dp(this, 6), p, Ui.dp(this, 16));
        sv.addView(listBox, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // 添加栏
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(0xFFFFFFFF);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 14));
        bar.setElevation(Ui.dp(this, 12));

        input = new EditText(this);
        input.setHint("添加：静夜思 / 苏轼的《水调歌头》");
        input.setTextSize(14);
        input.setSingleLine(true);
        input.setTextColor(Ui.INK);
        input.setHintTextColor(Ui.INK_FAINT);
        input.setBackground(Ui.bg(0xFFF2F5F2, 20, this));
        input.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        bar.addView(input, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1));

        addBtn = Ui.text(this, "添加", 13.5f, 0xFFFFFFFF);
        addBtn.setGravity(Gravity.CENTER);
        addBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        addBtn.setBackground(Ui.ripple(Ui.bg(0xFF4E7A5E, 20, this), 0x33FFFFFF, this));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                Ui.dp(this, 72), Ui.dp(this, 46));
        alp.leftMargin = Ui.dp(this, 8);
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doAdd();
            }
        });
        bar.addView(addBtn, alp);
        root.addView(bar, Ui.matchWrap());

        setContentView(root);
        renderChips();
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ChineseJob.State st = ChineseJob.get();
        if (st != null && st.running) {
            // 从后台回来：任务还在跑，接上进度
            busy = true;
            addBtn.setText("生成中");
            addBtn.setAlpha(0.6f);
            status.setText(st.phase);
            showLoading(st.phase, st.lines, st.logs);
            poll();
        } else if (st != null && st.text != null && !st.running && st.error.isEmpty()
                && !st.reported) {
            // 任务在后台跑完了，但当时页面不在，这里补收结果
            st.reported = true;
            endBusy("「" + st.text.optString("title") + "」加好了");
        } else {
            busy = false;
            addBtn.setText("添加");
            addBtn.setAlpha(1f);
            refresh();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
    }

    // ------------------------------------------------------------ 筛选条

    private void renderChips() {
        chipsRow.removeAllViews();

        LinearLayout row1 = Ui.row(this);
        row1.addView(chip("全部", "all".equals(filterType), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                filterType = "all";
                renderChips();
                refresh();
            }
        }));
        String[][] types = {{"poem", "诗"}, {"ci", "词"}, {"prose", "古文"}, {"text", "课文"}};
        for (final String[] tp : types) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(this, 8);
            TextView c = chip(tp[1], filterType.equals(tp[0]), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    filterType = tp[0];
                    renderChips();
                    refresh();
                }
            });
            row1.addView(c, lp);
        }
        chipsRow.addView(row1, Ui.matchWrap());

        LinearLayout row2 = Ui.row(this);
        row2.setPadding(0, Ui.dp(this, 8), 0, 0);
        String[][] states = {{"all", "全部状态"}, {"todo", "没背过"}, {"done", "已背过"}};
        for (int i = 0; i < states.length; i++) {
            final String[] st = states[i];
            TextView c = chip(st[1], filterState.equals(st[0]), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    filterState = st[0];
                    renderChips();
                    refresh();
                }
            });
            if (i == 0) row2.addView(c);
            else {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.leftMargin = Ui.dp(this, 8);
                row2.addView(c, lp);
            }
        }
        chipsRow.addView(row2, Ui.matchWrap());
    }

    private TextView chip(String label, boolean on, View.OnClickListener onClick) {
        TextView t = Ui.text(this, label, 12.5f, on ? 0xFFFFFFFF : Ui.INK_SUB);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
        t.setBackground(Ui.ripple(Ui.bg(on ? 0xFF4E7A5E : 0xFFFFFFFF, 16, this),
                0x22000000, this));
        t.setOnClickListener(onClick);
        return t;
    }

    // ------------------------------------------------------------ 列表

    private void refresh() {
        if (busy) return;
        listBox.removeAllViews();

        List<JSONObject> all = Chinese.list(this);
        List<JSONObject> shown = new ArrayList<>();
        int done = 0;
        for (JSONObject t : all) {
            if (t.optBoolean("recited")) done++;
            if (!"all".equals(filterType) && !filterType.equals(t.optString("type", "poem"))) {
                continue;
            }
            boolean rc = t.optBoolean("recited");
            if ("todo".equals(filterState) && rc) continue;
            if ("done".equals(filterState) && !rc) continue;
            shown.add(t);
        }

        status.setText(all.size() + " 篇 · 已背 " + done + " 篇"
                + (shown.size() != all.size() ? " · 筛出 " + shown.size() : ""));

        if (shown.isEmpty()) {
            LinearLayout empty = Ui.card(this);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(Ui.dp(this, 18), Ui.dp(this, 28), Ui.dp(this, 18), Ui.dp(this, 28));
            TextView e = Ui.text(this, all.isEmpty() ? "还没有内容" : "没有符合筛选的", 14.5f, Ui.INK);
            e.setGravity(Gravity.CENTER);
            empty.addView(e, Ui.matchWrap());
            if (all.isEmpty()) {
                TextView d = Ui.text(this, "在下面输入，比如：静夜思\\n或：苏轼的《水调歌头》",
                        12.5f, Ui.INK_FAINT);
                d.setGravity(Gravity.CENTER);
                d.setLineSpacing(Ui.dp(this, 4), 1f);
                empty.addView(d, Ui.matchWrap());
                Ui.margin(d, 0, Ui.dp(this, 10), 0, 0, this);
            }
            listBox.addView(empty, Ui.matchWrap());
            return;
        }

        // 按类型分组
        Map<String, List<JSONObject>> groups = new LinkedHashMap<>();
        String[] order = {"poem", "ci", "prose", "text"};
        for (String k : order) groups.put(k, new ArrayList<JSONObject>());
        for (JSONObject t : seen(shown)) {
            String type = t.optString("type", "poem");
            if (!groups.containsKey(type)) type = "text";
            groups.get(type).add(t);
        }

        for (String type : order) {
            List<JSONObject> g = groups.get(type);
            if (g == null || g.isEmpty()) continue;

            TextView gh = Ui.text(this, Chinese.typeName(type) + " · " + g.size(), 12, Ui.INK_FAINT);
            gh.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            listBox.addView(gh, Ui.matchWrap());
            Ui.margin(gh, Ui.dp(this, 4), listBox.getChildCount() == 0 ? 0 : Ui.dp(this, 14),
                    0, Ui.dp(this, 8), this);

            LinearLayout card = Ui.column(this);
            card.setBackground(Ui.bg(0xFFFFFFFF, 18, this));
            card.setElevation(Ui.dp(this, 1));
            for (int i = 0; i < g.size(); i++) {
                card.addView(row(g.get(i)), Ui.matchWrap());
                if (i < g.size() - 1) {
                    View line = new View(this);
                    line.setBackgroundColor(0xFFF0F1F5);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
                    lp.leftMargin = Ui.dp(this, 16);
                    card.addView(line, lp);
                }
            }
            listBox.addView(card, Ui.matchWrap());
        }
    }

    private List<JSONObject> seen(List<JSONObject> in) {
        return in;
    }

    private View row(final JSONObject t) {
        LinearLayout row = Ui.row(this);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 14), Ui.dp(this, 13));

        LinearLayout col = Ui.column(this);
        LinearLayout titleRow = Ui.row(this);
        TextView title = Ui.text(this, t.optString("title", ""), 16, 0xFF2B2118);
        title.setTypeface(Typeface.create("serif", Typeface.BOLD));
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (t.optBoolean("recited")) {
            TextView ok = Ui.text(this, "已背", 9.5f, Ui.GREEN);
            ok.setBackground(Ui.bg(0xFFEAF4EC, 6, this));
            ok.setPadding(Ui.dp(this, 5), Ui.dp(this, 2), Ui.dp(this, 5), Ui.dp(this, 2));
            titleRow.addView(ok);
            Ui.margin(ok, 6, 0, 0, 0, this);
        }
        col.addView(titleRow, Ui.matchWrap());

        String meta = (t.optString("dynasty") + " · " + t.optString("author")).trim();
        if (meta.equals("·")) meta = "佚名";
        int n = t.optJSONArray("lines") == null ? 0 : t.optJSONArray("lines").length();
        col.addView(Ui.text(this, meta + " · " + n + " 句", 11.5f, Ui.INK_FAINT));
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        row.addView(Ui.text(this, "›", 17, 0xFFC8CCD6));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent it = new Intent(PoetryListActivity.this, PoemActivity.class);
                it.putExtra("id", t.optString("id"));
                startActivity(it);
            }
        });
        return row;
    }

    // ------------------------------------------------------------ 添加

    private void doAdd() {
        if (busy) return;
        final String req = input.getText().toString().trim();
        if (req.isEmpty()) {
            Ui.toast(this, "说说要添加什么");
            return;
        }
        if (!Api.hasKey()) {
            Ui.toast(this, "先在设置里填 API Key");
            return;
        }
        busy = true;
        addBtn.setText("生成中");
        addBtn.setAlpha(0.6f);
        input.setText("");
        status.setText("正在整理「" + req + "」…");

        ChineseJob.clear();
        ChineseJob.start(this, req);
        showLoading("正在准备", 0, null);
        poll();
    }

    private void showLoading(String phase, int lines, List<String> logs) {
        listBox.removeAllViews();
        LinearLayout card = Ui.card(this);
        card.setGravity(Gravity.CENTER);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 26), Ui.dp(this, 20), Ui.dp(this, 24));

        android.widget.ProgressBar pb = new android.widget.ProgressBar(this);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFF4E7A5E));
        card.addView(pb, new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));

        TextView t = Ui.text(this, phase, 14, 0xFF4E7A5E);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        card.addView(t, Ui.matchWrap());
        Ui.margin(t, 0, Ui.dp(this, 12), 0, 0, this);

        TextView sub = Ui.text(this, lines > 0 ? ("已写 " + lines + " 行") : "正在准备内容…",
                11.5f, Ui.INK_FAINT);
        sub.setGravity(Gravity.CENTER);
        card.addView(sub, Ui.matchWrap());
        Ui.margin(sub, 0, Ui.dp(this, 4), 0, 0, this);

        if (logs != null && !logs.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = Math.max(0, logs.size() - 8); i < logs.size(); i++) {
                sb.append(logs.get(i)).append('\n');
            }
            TextView lv = Ui.text(this, sb.toString().trim(), 10, 0xFF8A94A6);
            lv.setTypeface(android.graphics.Typeface.MONOSPACE);
            lv.setBackground(Ui.bg(0xFFF7F9FD, 10, this));
            lv.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
            card.addView(lv, Ui.matchWrap());
            Ui.margin(lv, 0, Ui.dp(this, 12), 0, 0, this);
        }
        listBox.addView(card, Ui.matchWrap());
    }

    private void poll() {
        if (polling) return;
        polling = true;
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) {
                    polling = false;
                    return;
                }
                ChineseJob.State st = ChineseJob.get();
                if (st == null) {
                    polling = false;
                    endBusy("任务没了");
                    return;
                }
                status.setText(st.phase);
                if (st.running) {
                    showLoading(st.phase, st.lines, st.logs);
                    h.postDelayed(this, 600);
                    return;
                }
                if (!st.error.isEmpty()) {
                    String msg = st.error;
                    if (msg.contains("connection abort") || msg.contains("timed out")) {
                        msg = "网络不太稳，再试一次";
                    } else if (msg.length() > 50) {
                        msg = msg.substring(0, 50) + "…";
                    }
                    polling = false;
                    endBusy("没生成出来：" + msg);
                    return;
                }
                polling = false;
                endBusy("「" + (st.text == null ? "" : st.text.optString("title")) + "」加好了");
                if (st.id != null) {
                    Intent it = new Intent(PoetryListActivity.this, PoemActivity.class);
                    it.putExtra("id", st.id);
                    startActivity(it);
                }
            }
        }, 500);
    }

    private void endBusy(String msg) {
        busy = false;
        addBtn.setText("添加");
        addBtn.setAlpha(1f);
        status.setText(msg);
        refresh();
    }
}
