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
 * 应用首页 = 科目路由。
 * 每个科目一张卡片，点进去是那个科目的工作区；
 * 以后加数学 / 语文，只要在 Subject 注册表里加一条并实现对应 Activity。
 */
public class SubjectPickerActivity extends Activity {

    TextView pointsChip;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Ui.theme(this);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        // 顶栏
        LinearLayout header = Ui.column(this);
        header.setBackground(Ui.hero(this, 26, true));
        header.setPadding(Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 20));

        LinearLayout top = Ui.row(this);
        LinearLayout col = Ui.column(this);
        TextView hi = Ui.text(this, "学一学", 22, 0xFFFFFFFF);
        hi.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(hi);
        TextView sub = Ui.text(this, "今天想学点什么？", 12, 0xCCFFFFFF);
        col.addView(sub);
        Ui.margin(sub, 0, 4, 0, 0, this);
        top.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        pointsChip = Ui.text(this, "积分 " + Points.total(this), 12.5f, 0xFFFFFFFF);
        pointsChip.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 20, this), 0x33FFFFFF, this));
        pointsChip.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
        pointsChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SubjectPickerActivity.this, PointsActivity.class));
            }
        });
        LinearLayout.LayoutParams pclp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        pclp.rightMargin = Ui.dp(this, 8);
        top.addView(pointsChip, pclp);

        TextView gear = Ui.text(this, "设置", 12.5f, 0xFFFFFFFF);
        gear.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 20, this), 0x33FFFFFF, this));
        gear.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
        gear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SubjectPickerActivity.this, SettingsActivity.class));
            }
        });
        top.addView(gear);
        header.addView(top, Ui.matchWrap());
        root.addView(header, Ui.matchWrap());

        // 科目列表
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout body = Ui.column(this);
        int p = Ui.dp(this, 16);
        body.setPadding(p, p, p, Ui.dp(this, 28));

        TextView lab = Ui.sectionLabel(this, "我的科目");
        body.addView(lab);
        Ui.margin(lab, 4, 0, 0, 10, this);

        for (Subject s : Subject.all()) {
            body.addView(subjectCard(s), Ui.matchWrap());
            Ui.margin(body.getChildAt(body.getChildCount() - 1), 0, 0, 0, 12, this);
        }

        TextView tip = Ui.text(this, "更多科目持续更新中", 12, Ui.INK_FAINT);
        tip.setGravity(Gravity.CENTER);
        body.addView(tip, Ui.matchWrap());
        Ui.margin(tip, 0, 12, 0, 0, this);

        sv.addView(body, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pointsChip != null) pointsChip.setText("积分 " + Points.total(this));
    }

    private View subjectCard(Subject s) {
        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16));

        LinearLayout row = Ui.row(this);
        TextView ic = Ui.badge(this, "", s.enabled ? s.color : 0xFFE3E7EF,
                s.enabled ? 0xFFFFFFFF : Ui.INK_FAINT, 46);
        ic.setBackground(Ui.bg(s.enabled ? s.color : 0xFFE3E7EF, 14, this));
        ic.setText(s.name.substring(0, 1));
        ic.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 19);
        ic.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        row.addView(ic);

        LinearLayout col = Ui.column(this);
        LinearLayout nameRow = Ui.row(this);
        TextView name = Ui.text(this, s.name, 17, s.enabled ? Ui.INK : Ui.INK_SUB);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        nameRow.addView(name);
        if (!s.enabled) {
            TextView soon = Ui.chip(this, "即将开放", 0xFFEFF2F7, Ui.INK_FAINT);
            nameRow.addView(soon);
            Ui.margin(soon, 8, 0, 0, 0, this);
        }
        col.addView(nameRow);
        TextView desc = Ui.text(this, s.desc, 12, Ui.INK_FAINT);
        desc.setMaxLines(2);
        col.addView(desc);
        Ui.margin(desc, 0, 3, 0, 0, this);
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(col, 12, 0, 6, 0, this);

        if (s.enabled) {
            row.addView(Ui.icon(this, R.drawable.ic_chevron, Ui.INK_FAINT, 18));
        }
        card.addView(row, Ui.matchWrap());

        final Subject subj = s;
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSubject(subj);
            }
        });
        return card;
    }

    private void openSubject(Subject s) {
        if (!s.enabled) {
            Ui.toast(this, s.name + "还在做，先用英语练着");
            return;
        }
        Intent i;
        if ("english".equals(s.id)) {
            Keys.useSubject("english");
            i = new Intent(this, MainActivity.class);
        } else if ("chinese".equals(s.id)) {
            Keys.useSubject("chinese");
            i = new Intent(this, ChineseActivity.class);
        } else if ("math".equals(s.id)) {
            Keys.useSubject("math");
            i = new Intent(this, MathActivity.class);
        } else {
            Ui.toast(this, "这个科目还没接上");
            return;
        }
        startActivity(i);
    }

}
