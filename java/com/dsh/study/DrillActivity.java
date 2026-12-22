package com.dsh.study;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 口算答题页：一题一屏、大数字键盘、即时判分。
 */
public class DrillActivity extends Activity {

    final Handler h = new Handler(Looper.getMainLooper());

    String level;
    int total;
    List<JSONObject> queue = new ArrayList<>();
    int idx = 0;
    int right = 0;
    long startAt = 0;
    final List<JSONObject> wrongs = new ArrayList<>();

    StringBuilder typed = new StringBuilder();
    String phase = "answer";        // answer / feedback / done

    TextView progress, question, feedback, timer;
    LinearLayout keypad, resultBox;
    Runnable ticker;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Keys.useSubject("math");
        Ui.theme(this);

        level = getIntent().getStringExtra("level");
        if (level == null) level = MathGen.NORMAL;
        total = getIntent().getIntExtra("count", 10);

        queue = MathGen.batch(level, total, new Random());

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(0xFFF9F7FA);

        // 顶栏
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
        progress = Ui.text(this, "", 13, 0xFFFFFFFF);
        progress.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(progress);
        timer = Ui.text(this, "", 11, 0xB3FFFFFF);
        col.addView(timer);
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(head, Ui.matchWrap());

        // 题面
        LinearLayout body = Ui.column(this);
        body.setGravity(Gravity.CENTER);
        body.setPadding(Ui.dp(this, 20), Ui.dp(this, 30), Ui.dp(this, 20), Ui.dp(this, 10));

        question = Ui.text(this, "", 40, 0xFF2B2733);
        question.setGravity(Gravity.CENTER);
        question.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        body.addView(question, Ui.matchWrap());

        feedback = Ui.text(this, "", 16, Ui.INK_SUB);
        feedback.setGravity(Gravity.CENTER);
        body.addView(feedback, Ui.matchWrap());
        Ui.margin(feedback, 0, Ui.dp(this, 14), 0, 0, this);
        root.addView(body, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        resultBox = Ui.column(this);
        resultBox.setVisibility(View.GONE);
        root.addView(resultBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // 数字键盘
        keypad = Ui.column(this);
        keypad.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 14));
        buildKeypad();
        root.addView(keypad, Ui.matchWrap());

        setContentView(root);
        startAt = System.currentTimeMillis();
        showQuestion();
        startTicker();
    }

    // ------------------------------------------------------------ 键盘

    private void buildKeypad() {
        keypad.removeAllViews();
        String[][] rows = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"⌫", "0", "✓"}};
        for (String[] row : rows) {
            LinearLayout line = Ui.row(this);
            for (String k : row) {
                final String key = k;
                TextView btn = Ui.text(this, k, 24, "✓".equals(k) ? 0xFFFFFFFF : 0xFF2B2733);
                btn.setGravity(Gravity.CENTER);
                btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                int bg = "✓".equals(k) ? 0xFF5B3F8C : ("⌫".equals(k) ? 0xFFEDE8F5 : 0xFFFFFFFF);
                btn.setBackground(Ui.ripple(Ui.bg(bg, 16, this), 0x22000000, this));
                btn.setElevation(Ui.dp(this, 1));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, Ui.dp(this, 62), 1);
                lp.leftMargin = Ui.dp(this, 4);
                lp.rightMargin = Ui.dp(this, 4);
                lp.bottomMargin = Ui.dp(this, 8);
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        onKey(key);
                    }
                });
                line.addView(btn, lp);
            }
            keypad.addView(line, Ui.matchWrap());
        }
    }

    private void onKey(String k) {
        if ("done".equals(phase)) return;
        if ("⌫".equals(k)) {
            if (typed.length() > 0) typed.setLength(typed.length() - 1);
            question.setText(curQ() + typed);
            return;
        }
        if ("✓".equals(k)) {
            submit();
            return;
        }
        if (typed.length() >= 3) return;
        typed.append(k);
        question.setText(curQ() + typed);
    }

    private String curQ() {
        if (idx >= queue.size()) return "";
        return queue.get(idx).optString("text").replace("= ?", "= ");
    }

    // ------------------------------------------------------------ 答题

    private void showQuestion() {
        if (idx >= queue.size()) {
            finishDrill();
            return;
        }
        phase = "answer";
        typed.setLength(0);
        progress.setText((idx + 1) + " / " + queue.size());
        question.setText(curQ());
        question.setTextColor(0xFF2B2733);
        feedback.setText("");
    }

    private void submit() {
        if (idx >= queue.size()) return;
        if (typed.length() == 0) {
            Ui.toast(this, "先输入答案");
            return;
        }
        JSONObject q = queue.get(idx);
        int want = q.optInt("answer");
        int got;
        try {
            got = Integer.parseInt(typed.toString());
        } catch (Exception e) {
            return;
        }

        if (got == want) {
            right++;
            phase = "feedback";
            question.setTextColor(Ui.GREEN);
            question.setText(curQ() + got);
            feedback.setTextColor(Ui.GREEN);
            feedback.setText("答对了");
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    idx++;
                    showQuestion();
                }
            }, 480);
        } else {
            phase = "feedback";
            question.setTextColor(Ui.DANGER);
            question.setText(curQ() + got);
            feedback.setTextColor(Ui.DANGER);
            feedback.setText("正确答案是 " + want);
            try {
                JSONObject w = new JSONObject(q.toString());
                w.put("your", got);
                wrongs.add(w);
            } catch (Exception ignored) {
            }
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    idx++;
                    showQuestion();
                }
            }, 1100);
        }
    }

    // ------------------------------------------------------------ 计时

    private void startTicker() {
        ticker = new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) return;
                long sec = (System.currentTimeMillis() - startAt) / 1000;
                timer.setText(String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60));
                h.postDelayed(this, 500);
            }
        };
        h.post(ticker);
    }

    // ------------------------------------------------------------ 结果

    private void finishDrill() {
        phase = "done";
        h.removeCallbacksAndMessages(null);
        keypad.setVisibility(View.GONE);

        long ms = System.currentTimeMillis() - startAt;
        int acc = queue.isEmpty() ? 0 : Math.round(right * 100f / queue.size());
        int avgSec = queue.isEmpty() ? 0 : (int) (ms / 1000 / queue.size());

        // 记一条
        try {
            JSONObject rec = new JSONObject();
            rec.put("type", "drill");
            rec.put("time", System.currentTimeMillis());
            rec.put("level", level);
            rec.put("total", queue.size());
            rec.put("right", right);
            rec.put("seconds", ms / 1000);
            JSONArray wa = new JSONArray();
            for (JSONObject w : wrongs) wa.put(w);
            rec.put("wrongs", wa);
            Rec.save(this, rec);
        } catch (Exception ignored) {
        }

        // 积分：全对 +1
        String tip2 = "";
        if (acc >= 90) {
            int gained = Points.add(this, "math", "drill", 1, "口算全对");
            if (gained >= 0) tip2 = "\n\n今日积分 +1（累计 " + gained + " 分）";
        }

        LinearLayout wrap = Ui.column(this);
        wrap.setGravity(Gravity.CENTER);
        wrap.setPadding(Ui.dp(this, 24), Ui.dp(this, 10), Ui.dp(this, 24), Ui.dp(this, 10));

        TextView sc = Ui.text(this, acc + " 分", 44,
                acc >= 90 ? Ui.GREEN : acc >= 70 ? Ui.AMBER : Ui.DANGER);
        sc.setGravity(Gravity.CENTER);
        sc.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        wrap.addView(sc, Ui.matchWrap());

        TextView sub = Ui.text(this, right + " / " + queue.size() + " 题　"
                + (ms / 1000) + " 秒　平均 " + avgSec + " 秒/题" + tip2,
                13, Ui.INK_SUB);
        sub.setGravity(Gravity.CENTER);
        sub.setLineSpacing(Ui.dp(this, 3), 1f);
        wrap.addView(sub, Ui.matchWrap());
        Ui.margin(sub, 0, Ui.dp(this, 10), 0, 0, this);

        if (!wrongs.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (JSONObject w : wrongs) {
                sb.append(w.optString("text").replace("= ?", ""))
                        .append(" 你填 ").append(w.optInt("your"))
                        .append("，正确 ").append(w.optInt("answer")).append("\n");
            }
            TextView wl = Ui.text(this, sb.toString().trim(), 12.5f, Ui.DANGER);
            wl.setGravity(Gravity.CENTER);
            wl.setLineSpacing(Ui.dp(this, 3), 1f);
            wrap.addView(wl, Ui.matchWrap());
            Ui.margin(wl, 0, Ui.dp(this, 14), 0, 0, this);
        }

        LinearLayout btns = Ui.row(this);
        TextView again = Ui.button(this, "再来一组", Ui.PRIMARY);
        btns.addView(again, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1));
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                recreate();
            }
        });
        TextView back = Ui.buttonSoft(this, "返回", Ui.INK_SUB);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 0.6f);
        blp.leftMargin = Ui.dp(this, 8);
        btns.addView(back, blp);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        wrap.addView(btns, Ui.matchWrap());
        Ui.margin(btns, 0, Ui.dp(this, 18), 0, 0, this);

        resultBox.removeAllViews();
        resultBox.addView(wrap, Ui.matchWrap());
        resultBox.setVisibility(View.VISIBLE);
        timer.setText("");
    }
}
