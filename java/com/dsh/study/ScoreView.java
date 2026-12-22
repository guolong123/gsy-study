package com.dsh.study;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

/**
 * 跟读评分卡片。阅读页刚读完、以及「我的记录」里回看，都用这一个。
 */
public class ScoreView {

    public static void show(final Activity a, Score.Result obj, JSONObject model,
                            String text, final File audio, final Runnable onRetry,
                            String subtitle) {
        int score = model != null ? model.optInt("score", obj.accuracy) : obj.accuracy;
        int tone = obj.accuracy >= 80 ? Ui.GREEN : obj.accuracy >= 50 ? Ui.AMBER : Ui.CORAL;
        int toneSoft = obj.accuracy >= 80 ? Ui.GREEN_SOFT
                : obj.accuracy >= 50 ? 0xFFFFF4E0 : Ui.CORAL_SOFT;

        LinearLayout wrap = Ui.column(a);
        wrap.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));

        LinearLayout card = Ui.column(a);
        card.setBackground(Ui.bg(Ui.CARD, 26, a));
        card.setPadding(Ui.dp(a, 20), Ui.dp(a, 18), Ui.dp(a, 20), Ui.dp(a, 16));

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = Ui.text(a, subtitle, 11, Ui.INK_FAINT);
            card.addView(sub, Ui.matchWrap());
            Ui.margin(sub, 0, 0, 0, 8, a);
        }

        // 分数
        LinearLayout scoreRow = Ui.row(a);
        TextView pct = Ui.text(a, String.valueOf(obj.accuracy), 40, tone);
        pct.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        scoreRow.addView(pct);
        LinearLayout pctCol = Ui.column(a);
        TextView unit = Ui.text(a, "%", 16, tone);
        unit.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        pctCol.addView(unit);
        pctCol.addView(Ui.text(a, "读对率", 11, Ui.INK_FAINT));
        scoreRow.addView(pctCol);
        Ui.margin(pctCol, 2, 8, 0, 0, a);

        scoreRow.addView(Ui.column(a), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (model != null) {
            scoreRow.addView(Ui.chip(a, "综合 " + score + " 分", toneSoft, tone));
        }
        card.addView(scoreRow, Ui.matchWrap());

        // 三个统计块
        LinearLayout stats = Ui.row(a);
        stats.addView(statBox(a, "读对", obj.matched, Ui.GREEN, Ui.GREEN_SOFT));
        stats.addView(statBox(a, "读错", obj.wrong, Ui.DANGER, Ui.DANGER_SOFT));
        stats.addView(statBox(a, "漏读", obj.missing, Ui.INK_SUB, 0xFFEFF2F7));
        card.addView(stats, Ui.matchWrap());
        Ui.margin(stats, 0, 16, 0, 0, a);

        LinearLayout chips = Ui.row(a);
        if (obj.wpm > 0) chips.addView(Ui.chip(a, "语速 " + obj.wpm + " 词/分", 0xFFF1F4FA, Ui.INK_SUB));
        if (model != null) {
            TextView f = Ui.chip(a, "流利 " + model.optInt("fluency", 0), 0xFFF1F4FA, Ui.INK_SUB);
            chips.addView(f);
            Ui.margin(f, 6, 0, 0, 0, a);
            TextView c = Ui.chip(a, "完整 " + model.optInt("completeness", 0), 0xFFF1F4FA, Ui.INK_SUB);
            chips.addView(c);
            Ui.margin(c, 6, 0, 0, 0, a);
        }
        card.addView(chips, Ui.matchWrap());
        Ui.margin(chips, 0, 10, 0, 0, a);

        String heard = obj.heardText == null ? "" : obj.heardText.trim();
        if (!heard.isEmpty()) {
            TextView hl = Ui.text(a, "识别到：" + heard, 11.5f, Ui.INK_FAINT);
            hl.setMaxLines(3);
            hl.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(hl, Ui.matchWrap());
            Ui.margin(hl, 0, 4, 0, 0, a);
        }

        // 逐词对照
        if (text != null && !text.isEmpty()) {
            card.addView(sectionBar(a, "逐词对照"));
            LinearLayout legend = Ui.row(a);
            legend.addView(dot(a, Ui.GREEN, "读对"));
            legend.addView(dot(a, Ui.DANGER, "读错"));
            legend.addView(dot(a, 0xFFB0B8C6, "漏读"));
            card.addView(legend, Ui.matchWrap());
            Ui.margin(legend, 0, 0, 0, 8, a);

            SpannableString ss = new SpannableString(text);
            int[][] spans = Words.spans(text);
            if (obj.ops != null) {
                for (Words.Op op : obj.ops) {
                    if (op.refIndex >= spans.length) continue;
                    int s0 = spans[op.refIndex][0], e0 = spans[op.refIndex][1];
                    if (e0 <= s0) continue;
                    int bg = op.status == Words.MATCH ? 0xFFDDF3E4
                            : op.status == Words.WRONG ? 0xFFFFE0DA : 0xFFECEEF3;
                    ss.setSpan(new BackgroundColorSpan(bg), s0, e0, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            TextView marked = Ui.text(a, "", 15, Ui.INK);
            marked.setText(ss);
            marked.setLineSpacing(Ui.dp(a, 7), 1f);
            ScrollView diffScroll = new ScrollView(a);
            diffScroll.setBackground(Ui.bg(0xFFFAFBFE, 14, a));
            diffScroll.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
            diffScroll.addView(marked, Ui.matchWrap());
            card.addView(diffScroll, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(a, 190)));
            Ui.margin(diffScroll, 0, 0, 0, 4, a);
        }

        // 点评
        String cm = model != null ? model.optString("comment", "") : "";
        JSONArray adv = model != null ? model.optJSONArray("advice") : null;
        if (!cm.isEmpty() || (adv != null && adv.length() > 0)) {
            card.addView(sectionBar(a, "老师的点评"));
            if (!cm.isEmpty()) {
                TextView c = Ui.text(a, cm, 13.5f, Ui.INK_SUB);
                c.setLineSpacing(Ui.dp(a, 4), 1f);
                card.addView(c, Ui.matchWrap());
                Ui.margin(c, 0, 0, 0, 8, a);
            }
            if (adv != null) {
                for (int i = 0; i < adv.length(); i++) {
                    LinearLayout row = Ui.row(a);
                    row.addView(Ui.text(a, "·", 14, Ui.PRIMARY));
                    TextView t = Ui.text(a, adv.optString(i, ""), 13, Ui.INK_SUB);
                    t.setLineSpacing(Ui.dp(a, 3), 1f);
                    row.addView(t, new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                    Ui.margin(t, 6, 0, 0, 0, a);
                    card.addView(row, Ui.matchWrap());
                    Ui.margin(row, 0, 0, 0, 4, a);
                }
            }
        }

        // 按钮
        LinearLayout btns = Ui.row(a);
        final android.app.Dialog[] holder = new android.app.Dialog[1];
        Button ok = Ui.button(a, "知道了", Ui.PRIMARY);
        if (onRetry != null) {
            Button again = Ui.buttonSoft(a, "再读一次", Ui.PRIMARY);
            btns.addView(again, new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1));
            btns.addView(ok, new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1));
            Ui.margin(ok, 10, 0, 0, 0, a);
            again.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (holder[0] != null) holder[0].dismiss();
                    onRetry.run();
                }
            });
        } else {
            btns.addView(ok, new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1));
        }
        card.addView(btns, Ui.matchWrap());
        Ui.margin(btns, 0, 18, 0, 0, a);

        if (audio != null && audio.exists()) {
            final Button listen = Ui.buttonSoft(a, "听我的录音", Ui.CORAL);
            listen.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_speaker, 0, 0, 0);
            listen.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(Ui.CORAL));
            listen.setCompoundDrawablePadding(Ui.dp(a, 6));
            card.addView(listen, Ui.matchWrap());
            Ui.margin(listen, 0, 10, 0, 0, a);
            listen.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Media.isPlaying()) {
                        Media.stop();
                        listen.setText("听我的录音");
                        return;
                    }
                    listen.setText("正在播放…");
                    Media.play(audio, new Media.Listener() {
                        @Override
                        public void onStart() {
                            listen.setText("■  停止播放");
                        }

                        @Override
                        public void onDone() {
                            listen.setText("听我的录音");
                        }

                        @Override
                        public void onError(String msg) {
                            listen.setText("听我的录音");
                            Ui.toast(a, "播放失败：" + msg);
                        }
                    });
                }
            });
        }

        wrap.addView(card, Ui.matchWrap());
        ScrollView outer = new ScrollView(a);
        outer.addView(wrap, Ui.matchWrap());
        holder[0] = Ui.dialogCard(a, outer);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (holder[0] != null) holder[0].dismiss();
            }
        });
    }

    private static View statBox(Activity a, String label, int value, int color, int soft) {
        LinearLayout c = Ui.column(a);
        c.setBackground(Ui.bg(soft, 14, a));
        c.setGravity(Gravity.CENTER);
        c.setPadding(Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10));
        TextView v = Ui.text(a, String.valueOf(value), 20, color);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        v.setGravity(Gravity.CENTER);
        c.addView(v);
        TextView l = Ui.text(a, label, 11, Ui.INK_SUB);
        l.setGravity(Gravity.CENTER);
        c.addView(l);
        Ui.margin(l, 0, 2, 0, 0, a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(0, 0, Ui.dp(a, 8), 0);
        c.setLayoutParams(lp);
        return c;
    }

    private static View dot(Activity a, int color, String text) {
        LinearLayout r = Ui.row(a);
        View d = new View(a);
        d.setBackground(Ui.bg(color, 4, a));
        r.addView(d, new LinearLayout.LayoutParams(Ui.dp(a, 8), Ui.dp(a, 8)));
        TextView t = Ui.text(a, text, 11, Ui.INK_FAINT);
        r.addView(t);
        Ui.margin(t, 5, 0, 0, 0, a);
        Ui.margin(r, 0, 0, 14, 0, a);
        return r;
    }

    private static View sectionBar(Activity a, String text) {
        LinearLayout r = Ui.row(a);
        View bar = new View(a);
        bar.setBackground(Ui.bg(Ui.PRIMARY, 2, a));
        r.addView(bar, new LinearLayout.LayoutParams(Ui.dp(a, 3), Ui.dp(a, 13)));
        TextView t = Ui.text(a, text, 12.5f, Ui.INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        r.addView(t);
        Ui.margin(t, 7, 0, 0, 0, a);
        Ui.margin(r, 0, 16, 0, 8, a);
        return r;
    }
}
