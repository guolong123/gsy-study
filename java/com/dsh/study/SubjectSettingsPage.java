package com.dsh.study;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.CompoundButton;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/**
 * 英语科目的设置：朗读音色、语速、当前教材、学习统计。
 * 只影响英语，切换科目互不干扰。
 */
public class SubjectSettingsPage extends LinearLayout {

    final MainActivity act;
    Spinner voice;
    LinearLayout diffRow, lenRow;
    SeekBar speed;
    TextView speedChip, statsText, bookText;
    LinearLayout metrics;

    private View toolRow(String title, String sub, View.OnClickListener onClick) {
        LinearLayout row = Ui.row(act);
        row.setPadding(Ui.dp(act, 2), Ui.dp(act, 13), Ui.dp(act, 2), Ui.dp(act, 13));
        LinearLayout col = Ui.column(act);
        col.addView(Ui.text(act, title, 14, Ui.INK));
        TextView s2 = Ui.text(act, sub, 11, Ui.INK_FAINT);
        col.addView(s2);
        Ui.margin(s2, 0, Ui.dp(act, 2), 0, 0, act);
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(Ui.text(act, "›", 17, Ui.INK_FAINT));
        row.setOnClickListener(onClick);
        return row;
    }

    /** 整张卡里的列表项之间加一条细线 */
    /** 安卓 13+ 要单独给通知权限，否则生成完了看不到提醒 */
    private void askNotify() {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        if (act.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        try {
            act.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 4371);
        } catch (Exception ignored) {
        }
    }

    private View thinLine() {
        View v = new View(act);
        v.setBackgroundColor(0xFFEEF1F7);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 1));
        lp.leftMargin = Ui.dp(act, 2);
        v.setLayoutParams(lp);
        return v;
    }

    public SubjectSettingsPage(MainActivity act) {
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

        // ---------------- 我的积分
        LinearLayout pts = Ui.card(act);
        LinearLayout ptsTop = Ui.row(act);
        LinearLayout ptsCol = Ui.column(act);
        ptsCol.addView(Ui.text(act, "我的积分", 14, Ui.INK));
        ptsCol.addView(Ui.text(act, "今日 +" + Points.todayPoints(act) + " · 各科目通用",
                11, Ui.INK_FAINT));
        ptsTop.addView(ptsCol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView num = Ui.text(act, Points.total(act) + "", 26, Ui.PRIMARY);
        num.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        ptsTop.addView(num);
        pts.addView(ptsTop, Ui.matchWrap());

        LinearLayout ptsFoot = Ui.row(act);
        int st = Points.streak(act);
        if (st > 0) ptsFoot.addView(Ui.chip(act, "🔥 连续 " + st + " 天",
                0xFFFFF1E8, 0xFFFF7043));
        if (st > 0) {
        }
        if (st == 0) {
            ptsFoot.addView(Ui.chip(act, "还没开始打卡", 0xFFF1F3F8, Ui.INK_FAINT));
        }
        TextView detail = Ui.text(act, "明细 ›", 12, Ui.PRIMARY);
        Ui.margin(detail, 8, 0, 0, 0, act);
        ptsFoot.addView(detail);
        pts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new android.content.Intent(act, PointsActivity.class));
            }
        });
        pts.addView(ptsFoot, Ui.matchWrap());
        Ui.margin(ptsFoot, 0, Ui.dp(act, 10), 0, 0, act);
        body.addView(pts, Ui.matchWrap());
        Ui.margin(pts, 0, 0, 0, 12, act);

        // ---------------- 我的工具
        LinearLayout tools = Ui.card(act);
        tools.addView(toolRow("生词本", Vocab.list(act).size() + " 个词", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new android.content.Intent(act, VocabActivity.class));
            }
        }), Ui.matchWrap());
        tools.addView(thinLine(), Ui.matchWrap());
        tools.addView(toolRow("我的记录", "阅读 · 跟读 · 测验", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new android.content.Intent(act, RecordsActivity.class));
            }
        }), Ui.matchWrap());
        tools.addView(thinLine(), Ui.matchWrap());
        tools.addView(toolRow("积分记录", "获得与消费明细", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new android.content.Intent(act, PointsActivity.class));
            }
        }), Ui.matchWrap());
        tools.addView(thinLine(), Ui.matchWrap());
        tools.addView(toolRow("备课记录", "每次生成教案的过程", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new android.content.Intent(act, LessonLogActivity.class));
            }
        }), Ui.matchWrap());
        body.addView(tools, Ui.matchWrap());
        Ui.margin(tools, 0, 0, 0, 12, act);

        TextView lab = Ui.sectionLabel(act, "英语 · 科目设置");
        body.addView(lab);
        Ui.margin(lab, 4, 0, 0, 10, act);

        // ---------------- 朗读
        LinearLayout c1 = Ui.card(act);
        LinearLayout head = Ui.row(act);
        head.addView(Ui.icon(act, R.drawable.ic_speaker, Ui.CORAL, 20));
        TextView h = Ui.h3(act, "朗读");
        head.addView(h);
        Ui.margin(h, 8, 0, 0, 0, act);
        c1.addView(head, Ui.matchWrap());
        Ui.margin(head, 0, 0, 0, 12, act);

        c1.addView(Ui.caption(act, "音色"));
        voice = new Spinner(act);
        voice.setBackground(Ui.bg(0xFFF4F6FB, 14, act));
        ArrayAdapter<String> ad = new ArrayAdapter<>(act,
                android.R.layout.simple_spinner_item, Voice.labels());
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        voice.setAdapter(ad);
        voice.setSelection(Voice.index(act), false);
        voice.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
                Voice.set(act, Voice.list()[pos]);
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> p) {
            }
        });
        c1.addView(voice, Ui.matchWrap());
        Ui.margin(voice, 0, 6, 0, 14, act);

        LinearLayout srow = Ui.row(act);
        srow.addView(Ui.caption(act, "语速"), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        speedChip = Ui.chip(act, String.format(Locale.CHINA, "%.1f×", Voice.speed()),
                Ui.PRIMARY_SOFT, Ui.PRIMARY);
        srow.addView(speedChip);
        c1.addView(srow, Ui.matchWrap());

        speed = new SeekBar(act);
        speed.setMax(10);
        speed.setProgress(Math.round((Voice.speed() - 0.5f) * 10));
        speed.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        speed.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                float v = 0.5f + progress / 10f;
                speedChip.setText(String.format(Locale.CHINA, "%.1f×", v));
                Voice.setSpeed(v);
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        c1.addView(speed, Ui.matchWrap());
        body.addView(c1, Ui.matchWrap());
        Ui.margin(c1, 0, 0, 0, 14, act);

        // ---------------- 阅读难度 / 篇幅
        LinearLayout c0 = Ui.card(act);
        LinearLayout h0 = Ui.row(act);
        h0.addView(Ui.icon(act, R.drawable.ic_book, Ui.PRIMARY, 20));
        TextView t0 = Ui.h3(act, "今日阅读");
        h0.addView(t0);
        Ui.margin(t0, 8, 0, 0, 0, act);
        c0.addView(h0, Ui.matchWrap());
        Ui.margin(h0, 0, 0, 0, 12, act);

        c0.addView(Ui.caption(act, "难度"));
        diffRow = Ui.row(act);
        c0.addView(diffRow, Ui.matchWrap());
        Ui.margin(diffRow, 0, 6, 0, 14, act);

        c0.addView(Ui.caption(act, "篇幅"));
        lenRow = Ui.row(act);
        c0.addView(lenRow, Ui.matchWrap());
        Ui.margin(lenRow, 0, 6, 0, 0, act);

        body.addView(c0, Ui.matchWrap());
        Ui.margin(c0, 0, 0, 0, 14, act);

        // ---------------- 自动生成
        LinearLayout cAuto = Ui.card(act);
        LinearLayout hAuto = Ui.row(act);
        hAuto.addView(Ui.icon(act, R.drawable.ic_sparkle, Ui.CORAL, 20));
        TextView tAuto = Ui.h3(act, "自动生成");
        hAuto.addView(tAuto);
        Ui.margin(tAuto, 8, 0, 0, 0, act);
        cAuto.addView(hAuto, Ui.matchWrap());
        Ui.margin(hAuto, 0, 0, 0, 12, act);

        LinearLayout rowAuto = Ui.row(act);
        LinearLayout colAuto = Ui.column(act);
        TextView ttAuto = Ui.text(act, "打开就自己写", 14, Ui.INK);
        ttAuto.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        colAuto.addView(ttAuto);
        colAuto.addView(Ui.text(act, "进 App 直接开始生成今日阅读，不用再点按钮",
                11.5f, Ui.INK_FAINT));
        rowAuto.addView(colAuto, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        final Switch swAuto = new Switch(act);
        swAuto.setChecked(DailyAuto.on(act));
        swAuto.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        rowAuto.addView(swAuto);
        cAuto.addView(rowAuto, Ui.matchWrap());

        cAuto.addView(thinLine(), Ui.matchWrap());

        LinearLayout rowAhead = Ui.row(act);
        LinearLayout colAhead = Ui.column(act);
        TextView ttAhead = Ui.text(act, "提前备好明天", 14, Ui.INK);
        ttAhead.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        colAhead.addView(ttAhead);
        TextView dAhead = Ui.text(act,
                "今天这篇好了以后顺手写明天的，第二天打开零等待（每天多生成一份）",
                11.5f, Ui.INK_FAINT);
        colAhead.addView(dAhead);
        rowAhead.addView(colAhead, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        final Switch swAhead = new Switch(act);
        swAhead.setChecked(DailyAuto.aheadOn(act));
        swAhead.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        swAhead.setEnabled(DailyAuto.on(act));
        swAhead.setAlpha(DailyAuto.on(act) ? 1f : 0.45f);
        dAhead.setAlpha(DailyAuto.on(act) ? 1f : 0.45f);
        rowAhead.addView(swAhead);
        cAuto.addView(rowAhead, Ui.matchWrap());

        cAuto.addView(thinLine(), Ui.matchWrap());

        LinearLayout rowAlarm = Ui.row(act);
        LinearLayout colAlarm = Ui.column(act);
        TextView ttAlarm = Ui.text(act, "定时后台生成", 14, Ui.INK);
        ttAlarm.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        colAlarm.addView(ttAlarm);
        colAlarm.addView(Ui.text(act, "每天到点自己醒过来写，手机不用打开（会挂一条通知）",
                11.5f, Ui.INK_FAINT));
        rowAlarm.addView(colAlarm, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        final Switch swAlarm = new Switch(act);
        swAlarm.setChecked(DailyAuto.alarmOn(act));
        swAlarm.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        rowAlarm.addView(swAlarm);
        cAuto.addView(rowAlarm, Ui.matchWrap());

        cAuto.addView(thinLine(), Ui.matchWrap());

        LinearLayout rowTime = Ui.row(act);
        rowTime.setPadding(Ui.dp(act, 2), Ui.dp(act, 12), Ui.dp(act, 2), Ui.dp(act, 12));
        rowTime.addView(Ui.text(act, "生成时间", 14, Ui.INK), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        final TextView timeText = Ui.chip(act, DailyAlarm.timeText(act) + " ›",
                Ui.PRIMARY_SOFT, Ui.PRIMARY);
        rowTime.addView(timeText);
        cAuto.addView(rowTime, Ui.matchWrap());

        rowTime.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new android.app.TimePickerDialog(act,
                        new android.app.TimePickerDialog.OnTimeSetListener() {
                            @Override
                            public void onTimeSet(android.widget.TimePicker picker, int h, int m) {
                                DailyAlarm.setTime(act, h, m);
                                timeText.setText(DailyAlarm.timeText(act) + " ›");
                            }
                        }, DailyAlarm.hour(act), DailyAlarm.minute(act), true).show();
            }
        });

        swAlarm.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                Pref.setBool(Keys.dailyAlarm(), on);
                if (on) {
                    DailyAlarm.schedule(act);
                    askNotify();
                    Ui.toast(act, "每天 " + DailyAlarm.timeText(act) + " 自动准备今日阅读");
                } else {
                    DailyAlarm.cancel(act);
                }
            }
        });

        swAhead.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                Pref.setBool(Keys.dailyAhead(), on);
            }
        });
        swAuto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                Pref.setBool(Keys.dailyAuto(), on);
                swAhead.setEnabled(on);
                swAhead.setAlpha(on ? 1f : 0.45f);
                if (on) {
                    DailyAuto.kick(act);
                }
            }
        });
        body.addView(cAuto, Ui.matchWrap());
        Ui.margin(cAuto, 0, 0, 0, 14, act);

        // ---------------- 生词卡配图
        LinearLayout c15 = Ui.card(act);
        LinearLayout row15 = Ui.row(act);
        LinearLayout col15 = Ui.column(act);
        TextView tt = Ui.text(act, "生词卡自动配图", 15, Ui.INK);
        tt.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col15.addView(tt);
        col15.addView(Ui.text(act, "每个单词生成一张背景图（首次要等几秒，之后复用）",
                11.5f, Ui.INK_FAINT));
        row15.addView(col15, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        final Switch sw = new Switch(act);
        sw.setChecked(Pref.getBool(Keys.cardImage(), false));
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                Pref.setBool(Keys.cardImage(), on);
            }
        });
        row15.addView(sw);
        c15.addView(row15, Ui.matchWrap());
        body.addView(c15, Ui.matchWrap());
        Ui.margin(c15, 0, 0, 0, 14, act);

        // ---------------- 口语对话
        LinearLayout cTalk = Ui.card(act);
        LinearLayout rowTalk = Ui.row(act);
        LinearLayout colTalk = Ui.column(act);
        TextView tTalk = Ui.text(act, "口语对话", 15, Ui.INK);
        tTalk.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        colTalk.addView(tTalk);
        TextView dTalk = Ui.text(act, "接通 AI 实时语音聊天，像视频通话一样（默认关闭）",
                11.5f, Ui.INK_FAINT);
        colTalk.addView(dTalk);
        Ui.margin(dTalk, 0, 3, 0, 0, act);
        rowTalk.addView(colTalk, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        final Switch swTalk = new Switch(act);
        swTalk.setChecked(Pref.getBool(Keys.talk(), false));
        swTalk.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        swTalk.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                Pref.setBool(Keys.talk(), on);
                if (on) {
                    String k = Pref.get("dashscope_key", "");
                    String w = Pref.get("dashscope_workspace", "");
                    if (k.isEmpty() || w.isEmpty()) {
                        Ui.toast(act, "还需要在「全局设置 → 口语对话」填 API Key 和业务空间 ID");
                    }
                }
                act.refreshHeader();
            }
        });
        rowTalk.addView(swTalk);
        cTalk.addView(rowTalk, Ui.matchWrap());

        // 课堂模式不需要开关，随时能上
        TextView lesson = Ui.buttonSoft(act, "按教案上课", Ui.PRIMARY);
        cTalk.addView(lesson, Ui.matchWrap());
        Ui.margin(lesson, 0, 12, 0, 0, act);
        lesson.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new android.content.Intent(act, LessonActivity.class));
            }
        });

        if (Pref.getBool(Keys.talk(), false)) {
            TextView go = Ui.buttonSoft(act, "现在开始对话", Ui.CORAL);
            cTalk.addView(go, Ui.matchWrap());
            Ui.margin(go, 0, 8, 0, 0, act);
            go.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    act.startActivity(new android.content.Intent(act, TalkActivity.class));
                }
            });
        }
        body.addView(cTalk, Ui.matchWrap());
        Ui.margin(cTalk, 0, 0, 0, 14, act);

        // ---------------- 当前教材
        LinearLayout c2 = Ui.card(act);
        c2.addView(Ui.h3(act, "当前教材"), Ui.matchWrap());
        bookText = Ui.body(act, "");
        c2.addView(bookText, Ui.matchWrap());
        Ui.margin(bookText, 0, 6, 0, 0, act);
        Button change = Ui.buttonSoft(act, "去教材页切换", Ui.PRIMARY);
        c2.addView(change, Ui.matchWrap());
        Ui.margin(change, 0, 12, 0, 0, act);
        change.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.selectTab(1);
            }
        });
        body.addView(c2, Ui.matchWrap());
        Ui.margin(c2, 0, 0, 0, 14, act);

        // ---------------- 统计
        LinearLayout c3 = Ui.card(act);
        c3.addView(Ui.h3(act, "学习统计"), Ui.matchWrap());
        Ui.margin(c3.getChildAt(0), 0, 0, 0, 12, act);
        metrics = Ui.row(act);
        metrics.addView(metric("已生成", Ui.PRIMARY), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        metrics.addView(metric("跟读", Ui.CORAL), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        metrics.addView(metric("平均分", Ui.GREEN), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        c3.addView(metrics, Ui.matchWrap());
        statsText = Ui.text(act, "", 12, Ui.INK_FAINT);
        c3.addView(statsText, Ui.matchWrap());
        Ui.margin(statsText, 0, 14, 0, 0, act);

        Button clear = Ui.buttonSoft(act, "清空英语学习进度", Ui.DANGER);
        c3.addView(clear, Ui.matchWrap());
        Ui.margin(clear, 0, 14, 0, 0, act);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmClear();
            }
        });
        body.addView(c3, Ui.matchWrap());
        Ui.margin(c3, 0, 0, 0, 14, act);

        // ---------------- 跳转全局设置
        LinearLayout c4 = Ui.card(act);
        LinearLayout row = Ui.row(act);
        row.addView(Ui.icon(act, R.drawable.ic_settings, Ui.INK_SUB, 18));
        LinearLayout col = Ui.column(act);
        TextView t1 = Ui.text(act, "全局设置", 15, Ui.INK);
        t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(t1);
        col.addView(Ui.text(act, "API Key · 关于", 11.5f, Ui.INK_FAINT));
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(col, 10, 0, 0, 0, act);
        row.addView(Ui.icon(act, R.drawable.ic_chevron, Ui.INK_FAINT, 18));
        c4.addView(row, Ui.matchWrap());
        c4.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new android.content.Intent(act, SettingsActivity.class));
            }
        });
        body.addView(c4, Ui.matchWrap());

        refresh();
    }

    private LinearLayout metric(String label, int color) {
        LinearLayout c = Ui.column(act);
        TextView v = Ui.text(act, "0", 22, color);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        c.addView(v);
        c.addView(Ui.caption(act, label));
        return c;
    }

    private void refresh() {
        Textbook.Book b = act.textbook();
        if (bookText != null) {
            bookText.setText(b == null ? "还没选教材"
                    : b.label + " · Unit " + Textbook.currentUnit(act));
        }
        List<org.json.JSONObject> hist = Daily.history(act);
        int follows = Pref.getInt("follow_count", 0);
        int avg = (int) Pref.getFloat("follow_avg", 0);
        if (metrics != null && metrics.getChildCount() >= 3) {
            ((TextView) ((LinearLayout) metrics.getChildAt(0)).getChildAt(0))
                    .setText(String.valueOf(hist.size()));
            ((TextView) ((LinearLayout) metrics.getChildAt(1)).getChildAt(0))
                    .setText(String.valueOf(follows));
            ((TextView) ((LinearLayout) metrics.getChildAt(2)).getChildAt(0))
                    .setText(follows > 0 ? String.valueOf(avg) : "—");
        }
        if (statsText != null) statsText.setText("只统计英语；数据存在本机，卸载才会清空。");
    }

    private void confirmClear() {
        new android.app.AlertDialog.Builder(act)
                .setTitle("清空英语学习进度？")
                .setMessage("会清掉英语的单元进度、生词卡记录和跟读统计，教材本身不受影响。")
                .setPositiveButton("清空", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        Keys.useSubject("english");
                        Pref.clearPrefix("en.");
                        Pref.setInt("follow_count", 0);
                        Pref.setFloat("follow_avg", 0);
                        Ui.toast(act, "已清空");
                        refresh();
                        act.refreshHeader();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    public void reload() {
        refresh();
        renderChips();
    }

    /** 难度 / 篇幅 chip 的选中态原地刷新 */
    private void renderChips() {
        if (diffRow == null || lenRow == null) return;
        diffRow.removeAllViews();
        int d = Daily.difficulty(act);
        for (int i = 0; i < Daily.DIFF_NAME.length; i++) {
            final int idx = i;
            TextView chip = Ui.chip(act, Daily.DIFF_NAME[i],
                    d == i ? Ui.PRIMARY : 0xFFF1F4FA,
                    d == i ? 0xFFFFFFFF : Ui.INK_SUB);
            chip.setPadding(Ui.dp(act, 16), Ui.dp(act, 8), Ui.dp(act, 16), Ui.dp(act, 8));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Pref.setInt(Keys.difficulty(), idx);
                    renderChips();
                }
            });
            diffRow.addView(chip);
            Ui.margin(chip, 0, 0, 8, 0, act);
        }

        lenRow.removeAllViews();
        int l = Daily.length(act);
        for (int i = 0; i < Daily.LEN_NAME.length; i++) {
            final int idx = i;
            String label = Daily.LEN_NAME[i] + " " + Daily.LEN_RANGE[i][0] + "–" + Daily.LEN_RANGE[i][1];
            TextView chip = Ui.chip(act, label,
                    l == i ? Ui.PRIMARY : 0xFFF1F4FA,
                    l == i ? 0xFFFFFFFF : Ui.INK_SUB);
            chip.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 8));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Pref.setInt(Keys.articleLength(), idx);
                    renderChips();
                }
            });
            lenRow.addView(chip);
            Ui.margin(chip, 0, 0, 8, 0, act);
        }
    }
}
