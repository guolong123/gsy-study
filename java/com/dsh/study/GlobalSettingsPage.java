package com.dsh.study;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/** 全局设置：只放跟科目无关的东西（API Key、说明、版本） */
public class GlobalSettingsPage extends LinearLayout {

    final Activity act;
    EditText keyInput;
    TextView status;
    ProgressBar pb;

    /** 保存当前服务商的 Key */
    private void saveCurrentKey() {
        if (keyInput != null) {
            Providers.setKey(Providers.currentId(), keyInput.getText().toString().trim());
        }
    }

    private void styleProvChip(TextView t, String label, boolean on) {
        t.setText(label);
        t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(Ui.dp(act, 12), Ui.dp(act, 11), Ui.dp(act, 12), Ui.dp(act, 11));
        t.setBackground(Ui.ripple(Ui.bg(on ? Ui.PRIMARY : 0xFFFFFFFF, 14, act),
                0x22000000, act));
        t.setTextColor(on ? 0xFFFFFFFF : Ui.INK_SUB);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
    }



    /** 每种能力一行：名字 + 当前模型 chip，点开切换 */
    private void buildModelBox(LinearLayout box) {
        box.removeAllViews();
        Provider p = Providers.current();
        String[][] choices = p.modelChoices();
        if (choices == null || choices.length == 0) return;

        for (final String[] row : choices) {
            final String kind = row[0];
            final String label = row[1];
            String[] candidates = java.util.Arrays.copyOfRange(row, 2, row.length);
            if (candidates.length == 0) continue;

            String saved = Pref.get("model_" + p.id() + "_" + kind, "");
            String cur = (saved == null || saved.trim().isEmpty()) ? candidates[0] : saved.trim();

            LinearLayout line = Ui.row(act);
            line.setPadding(0, Ui.dp(act, 7), 0, Ui.dp(act, 7));

            TextView name = Ui.text(act, label, 12.5f, Ui.INK_SUB);
            line.addView(name, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 0.32f));

            final TextView val = Ui.text(act, cur, 12.5f, Ui.PRIMARY);
            val.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.BOLD));
            val.setPadding(Ui.dp(act, 10), Ui.dp(act, 7), Ui.dp(act, 10), Ui.dp(act, 7));
            val.setBackground(Ui.ripple(Ui.bg(Ui.PRIMARY_SOFT, 10, act), 0x22000000, act));
            line.addView(val, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 0.68f));

            final String[] opts = candidates;
            val.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    new android.app.AlertDialog.Builder(act)
                            .setTitle(label + "模型")
                            .setItems(opts, new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface d, int i) {
                                    String pickd = opts[i];
                                    Pref.set("model_" + Providers.current().id() + "_" + kind,
                                            pickd);
                                    val.setText(pickd);
                                    if (status != null) {
                                        status.setTextColor(Ui.GREEN);
                                        status.setText(label + "已切到 " + pickd);
                                    }
                                }
                            })
                            .show();
                }
            });
            box.addView(line, Ui.matchWrap());
        }

        TextView tip = Ui.text(act, "切换后立即生效，不同服务商各记各的",
                10.5f, Ui.INK_FAINT);
        box.addView(tip, Ui.matchWrap());
        Ui.margin(tip, 0, 6, 0, 0, act);
    }

    /** 高亮当前服务商 */
    private void refreshProviderChips(java.util.List<TextView> chips, String[][] opts) {
        String cur = Providers.currentId();
        for (int i = 0; i < chips.size() && i < opts.length; i++) {
            boolean on = opts[i][0].equals(cur);
            TextView t = chips.get(i);
            t.setBackground(Ui.ripple(Ui.bg(on ? Ui.PRIMARY : 0xFFFFFFFF, 14, act),
                    0x22000000, act));
            t.setTextColor(on ? 0xFFFFFFFF : Ui.INK_SUB);
            t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
        }
    }

    public GlobalSettingsPage(Activity act) {
        super(act);
        this.act = act;
        setOrientation(VERTICAL);
        setBackgroundColor(Ui.BG);

        ScrollView sv = new ScrollView(act);
        LinearLayout body = Ui.column(act);
        int p = Ui.dp(act, 16);
        body.setPadding(p, p, p, Ui.dp(act, 28));
        sv.addView(body, Ui.matchWrap());
        addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // ---------------- 模型服务商
        LinearLayout c1 = Ui.card(act);
        LinearLayout head = Ui.row(act);
        head.addView(Ui.icon(act, R.drawable.ic_sparkle, Ui.PRIMARY, 20));
        TextView h = Ui.h3(act, "模型服务商");
        head.addView(h);
        Ui.margin(h, 8, 0, 0, 0, act);
        c1.addView(head, Ui.matchWrap());

        TextView d = Ui.body(act, "生成课文、出题、读图用这里配置的服务商。"
                + "Key 只存在这台手机上。");
        c1.addView(d, Ui.matchWrap());
        Ui.margin(d, 0, 8, 0, 0, act);

        // 服务商切换
        LinearLayout provRow = Ui.row(act);
        c1.addView(provRow, Ui.matchWrap());
        Ui.margin(provRow, 0, 12, 0, 0, act);

        // 兼容接口的 Base / 模型
        final LinearLayout compatBox = Ui.column(act);
        c1.addView(compatBox, Ui.matchWrap());

        keyInput = new EditText(act);
        keyInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        keyInput.setHint("粘贴 API Key");
        keyInput.setTextSize(13);
        keyInput.setTextColor(Ui.INK);
        keyInput.setHintTextColor(Ui.INK_FAINT);
        keyInput.setBackground(Ui.bg(0xFFF4F6FB, 14, act));
        keyInput.setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12));
        c1.addView(keyInput, Ui.matchWrap());
        Ui.margin(keyInput, 0, 12, 0, 0, act);

        LinearLayout btns = Ui.row(act);
        Button save = Ui.buttonSoft(act, "保存", Ui.PRIMARY);
        Button test = Ui.button(act, "测试连接", Ui.PRIMARY);
        btns.addView(save, new LinearLayout.LayoutParams(0, Ui.dp(act, 44), 1));
        btns.addView(test, new LinearLayout.LayoutParams(0, Ui.dp(act, 44), 1));
        Ui.margin(test, 8, 0, 0, 0, act);
        c1.addView(btns, Ui.matchWrap());
        Ui.margin(btns, 0, 12, 0, 0, act);

        pb = new ProgressBar(act);
        pb.setVisibility(View.GONE);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        c1.addView(pb, new LinearLayout.LayoutParams(Ui.dp(act, 24), Ui.dp(act, 24)));
        status = Ui.text(act, "", 12, Ui.INK_SUB);
        c1.addView(status);
        Ui.margin(status, 0, 6, 0, 0, act);

        // 服务商切换（两家，各自保存 Key）
        final java.util.List<TextView> chips = new java.util.ArrayList<>();
        final String[][] opts = Providers.options();
        for (int i = 0; i < opts.length; i++) {
            final String pid = opts[i][0];
            TextView chip = Ui.text(act, opts[i][1], 13, Ui.INK_SUB);
            chip.setGravity(android.view.Gravity.CENTER);
            chip.setPadding(Ui.dp(act, 10), Ui.dp(act, 11), Ui.dp(act, 10), Ui.dp(act, 11));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    saveCurrentKey();
                    Providers.setCurrent(pid);
                    refreshProviderChips(chips, opts);
                    keyInput.setText(Providers.keyOf(pid));
                    status.setTextColor(Ui.INK_SUB);
                    status.setText("已切到 " + Providers.current().label());
                }
            });
            chips.add(chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = Ui.dp(act, 8);
            provRow.addView(chip, lp);
        }
        refreshProviderChips(chips, opts);
        keyInput.setText(Providers.keyOf(Providers.currentId()));

        // 模型选择（按能力分组）
        final LinearLayout modelBox = Ui.column(act);
        c1.addView(modelBox, Ui.matchWrap());
        Ui.margin(modelBox, 0, 14, 0, 0, act);

        final Runnable renderModels = new Runnable() {
            @Override
            public void run() {
                buildModelBox(modelBox);
            }
        };
        for (TextView c : chips) {
            c.setOnClickListener(null);
        }
        // 重新绑定 chips：切服务商时同时刷新模型列表
        for (int i = 0; i < opts.length; i++) {
            final String pid = opts[i][0];
            final TextView chip = chips.get(i);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    saveCurrentKey();
                    Providers.setCurrent(pid);
                    refreshProviderChips(chips, opts);
                    keyInput.setText(Providers.keyOf(pid));
                    status.setTextColor(Ui.INK_SUB);
                    status.setText("已切到 " + Providers.current().label()
                            + "，下面是它的模型");
                    renderModels.run();
                }
            });
        }
        renderModels.run();

        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveCurrentKey();
                status.setTextColor(Ui.GREEN);
                status.setText("已保存，所有科目立即生效");
            }
        });
        test.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveCurrentKey();
                if (!Api.hasKey()) {
                    status.setTextColor(Ui.DANGER);
                    status.setText("Key 太短了，检查有没有复制完整");
                    return;
                }
                pb.setVisibility(View.VISIBLE);
                status.setTextColor(Ui.INK_SUB);
                status.setText("正在测试…");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            final String r = Api.chatText("只回复两个字", "回复「正常」");
                            act.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    pb.setVisibility(View.GONE);
                                    status.setTextColor(Ui.GREEN);
                                    status.setText("连接正常：" + r.trim());
                                }
                            });
                        } catch (final Exception e) {
                            act.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    pb.setVisibility(View.GONE);
                                    status.setTextColor(Ui.DANGER);
                                    status.setText("失败：" + e.getMessage());
                                }
                            });
                        }
                    }
                }).start();
            }
        });
        body.addView(c1, Ui.matchWrap());
        Ui.margin(c1, 0, 0, 0, 14, act);

        // ---------------- 口语对话（阿里百炼）
        LinearLayout c15 = Ui.card(act);
        LinearLayout h15 = Ui.row(act);
        h15.addView(Ui.icon(act, R.drawable.ic_mic, Ui.CORAL, 20));
        TextView t15 = Ui.h3(act, "口语对话 · 阿里百炼");
        h15.addView(t15);
        Ui.margin(t15, 8, 0, 0, 0, act);
        c15.addView(h15, Ui.matchWrap());

        TextView d15 = Ui.body(act, "实时语音对话用阿里云百炼的 Qwen-Omni-Realtime。"
                + "需要填 API Key 和业务空间 ID（在百炼控制台能查到）。");
        c15.addView(d15, Ui.matchWrap());
        Ui.margin(d15, 0, 8, 0, 0, act);

        c15.addView(Ui.caption(act, "DashScope API Key"));
        final EditText dsKey = new EditText(act);
        dsKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        dsKey.setHint("sk-...");
        dsKey.setText(Pref.get("dashscope_key", ""));
        dsKey.setTextSize(13);
        dsKey.setTextColor(Ui.INK);
        dsKey.setHintTextColor(Ui.INK_FAINT);
        dsKey.setBackground(Ui.bg(0xFFF4F6FB, 14, act));
        dsKey.setPadding(Ui.dp(act, 14), Ui.dp(act, 10), Ui.dp(act, 14), Ui.dp(act, 10));
        c15.addView(dsKey, Ui.matchWrap());
        Ui.margin(dsKey, 0, 6, 0, 10, act);

        c15.addView(Ui.caption(act, "业务空间 ID（WorkspaceId）"));
        final EditText dsWs = new EditText(act);
        dsWs.setHint("例如 llm-xxxxxxxx");
        dsWs.setText(Pref.get("dashscope_workspace", ""));
        dsWs.setTextSize(13);
        dsWs.setTextColor(Ui.INK);
        dsWs.setHintTextColor(Ui.INK_FAINT);
        dsWs.setBackground(Ui.bg(0xFFF4F6FB, 14, act));
        dsWs.setPadding(Ui.dp(act, 14), Ui.dp(act, 10), Ui.dp(act, 14), Ui.dp(act, 10));
        c15.addView(dsWs, Ui.matchWrap());

        Button saveDs = Ui.buttonSoft(act, "保存", Ui.PRIMARY);
        c15.addView(saveDs, Ui.matchWrap());
        Ui.margin(saveDs, 0, 12, 0, 0, act);
        saveDs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String k = dsKey.getText().toString().trim();
                String w = dsWs.getText().toString().trim();
                // 用户常把整段 URL 或带空格的串粘进来，这里做一次清洗
                if (w.startsWith("wss://")) w = w.substring(6);
                if (w.contains(".")) w = w.substring(0, w.indexOf('.'));
                Pref.set("dashscope_key", k);
                Pref.set("dashscope_workspace", w);
                if (!k.startsWith("sk-")) {
                    Ui.toast(act, "API Key 一般以 sk- 开头，确认一下有没有复制完整");
                    return;
                }
                Ui.toast(act, "已保存：" + w + "\n去科目设置里打开口语对话开关");
            }
        });
        body.addView(c15, Ui.matchWrap());
        Ui.margin(c15, 0, 0, 0, 14, act);

        // ---------------- 显示备课日志
        LinearLayout cSw = Ui.cardRow(act);
        LinearLayout cSwCol = Ui.column(act);
        cSwCol.addView(Ui.text(act, "显示备课日志", 14.5f, Ui.INK));
        cSwCol.addView(Ui.text(act, "备课界面下方滚动显示 AI 每一步在做什么", 11.5f, Ui.INK_FAINT));
        cSw.addView(cSwCol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        android.widget.Switch sw = new android.widget.Switch(act);
        sw.setChecked(Pref.getBool(Keys.lessonLog(), true));
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                Pref.setBool(Keys.lessonLog(), v);
            }
        });
        cSw.addView(sw);
        body.addView(cSw, Ui.matchWrap());
        Ui.margin(cSw, 0, 0, 0, 12, act);

        // ---------------- 备课记录
        LinearLayout cLog = Ui.cardRow(act);
        LinearLayout cLogCol = Ui.column(act);
        cLogCol.addView(Ui.text(act, "备课记录", 14.5f, Ui.INK));
        cLogCol.addView(Ui.text(act, "每次生成教案的工具调用与图片结果", 11.5f, Ui.INK_FAINT));
        cLog.addView(cLogCol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        cLog.addView(Ui.text(act, "›", 18, Ui.INK_FAINT));
        cLog.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new android.content.Intent(act, LessonLogActivity.class));
            }
        });
        body.addView(cLog, Ui.matchWrap());
        Ui.margin(cLog, 0, 0, 0, 12, act);

        // ---------------- 关于
        LinearLayout c2 = Ui.card(act);
        c2.addView(Ui.h3(act, "关于"), Ui.matchWrap());
        TextView ab = Ui.body(act, "学一学 · 英语模块（牛津上海版 1–9 年级）\n"
                + "内容由 MiniMax 生成，只用于家庭自学参考。\n"
                + "所有学习数据存在本机，卸载才会清空。");
        ab.setLineSpacing(Ui.dp(act, 4), 1f);
        c2.addView(ab, Ui.matchWrap());
        Ui.margin(ab, 0, 10, 0, 0, act);
        body.addView(c2, Ui.matchWrap());
    }

    public void reload() {
        if (keyInput != null && keyInput.getText().length() == 0) {
            keyInput.setText(Pref.get("api_key", ""));
        }
    }
}
