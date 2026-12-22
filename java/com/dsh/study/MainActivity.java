package com.dsh.study;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 主界面。
 * 窄屏：顶部渐变横幅 + 底部图标页签（今日 / 教材 / 我的）
 * 宽屏：左侧教材栏 + 右侧内容
 */
public class MainActivity extends Activity {

    // 兼容旧引用
    public static final int C_BG = Ui.BG;
    public static final int C_MAIN = Ui.INK;
    public static final int C_SUB = Ui.INK_SUB;
    public static final int C_ACCENT = Ui.PRIMARY;
    public static final int C_CARD = Ui.CARD;
    public static final int C_DANGER = Ui.DANGER;

    FrameLayout content;
    LinearLayout tabBar;
    TextView headerTitle, headerBook, headerUnit;
    LinearLayout[] tabItems = new LinearLayout[3];
    TodayPage todayPage;
    BooksPage booksPage;
    SubjectSettingsPage settingsPage;
    int tab = 0;
    boolean wide;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Pref.init(this);
        Keys.useSubject("english");
        Ui.theme(this);
        wide = Ui.isWide(this);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        todayPage = new TodayPage(this);
        booksPage = new BooksPage(this);
        settingsPage = new SubjectSettingsPage(this);

        if (wide) buildWide(root);
        else buildNarrow(root);

        setContentView(root);
        if (wide) booksPage.reload();
        selectTab(0);

        // 定时后台生成要通知权限（安卓 13+），只问一次，拒了就不再烦
        if (android.os.Build.VERSION.SDK_INT >= 33 && DailyAuto.alarmOn(this)
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED
                && !Pref.getBool("notify_asked", false)) {
            Pref.setBool("notify_asked", true);
            try {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 4372);
            } catch (Exception ignored) {
            }
        }
    }

    // ------------------------------------------------------------ 窄屏

    private void buildNarrow(LinearLayout root) {
        root.addView(buildHeader(), Ui.matchWrap());

        content = new FrameLayout(this);
        content.addView(todayPage, frameParams());
        content.addView(booksPage, frameParams());
        content.addView(settingsPage, frameParams());
        root.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        tabBar = buildTabBar();
        root.addView(tabBar, Ui.matchWrap());
    }

    private FrameLayout.LayoutParams frameParams() {
        return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
    }

    // ------------------------------------------------------------ 宽屏

    private void buildWide(LinearLayout root) {
        root.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout left = Ui.column(this);
        left.setBackgroundColor(0xFFFBFCFE);
        LinearLayout leftHead = Ui.row(this);
        leftHead.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 8));
        TextView lt = Ui.h2(this, "我的教材");
        leftHead.addView(lt);
        left.addView(leftHead, Ui.matchWrap());
        left.addView(booksPage, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        View sep = new View(this);
        sep.setBackgroundColor(Ui.LINE);
        sep.setLayoutParams(new LinearLayout.LayoutParams(
                Math.max(1, Ui.dp(this, 0.8f)), LinearLayout.LayoutParams.MATCH_PARENT));
        LinearLayout leftWrap = Ui.row(this);
        leftWrap.setOrientation(LinearLayout.HORIZONTAL);
        leftWrap.addView(left, new LinearLayout.LayoutParams(Ui.dp(this, 340),
                LinearLayout.LayoutParams.MATCH_PARENT));
        leftWrap.addView(sep);
        root.addView(leftWrap, new LinearLayout.LayoutParams(Ui.dp(this, 341),
                LinearLayout.LayoutParams.MATCH_PARENT));

        LinearLayout right = Ui.column(this);
        right.addView(buildHeader(), Ui.matchWrap());
        content = new FrameLayout(this);
        content.addView(todayPage, frameParams());
        content.addView(settingsPage, frameParams());
        right.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // 平板上内容别铺满整屏，限宽居中更好读
        int availDp = getResources().getConfiguration().screenWidthDp - 341;
        int contentDp = Math.min(Math.max(availDp, 320), 760);
        FrameLayout rightWrap = new FrameLayout(this);
        rightWrap.setBackgroundColor(Ui.BG);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                Ui.dp(this, contentDp), FrameLayout.LayoutParams.MATCH_PARENT);
        rlp.gravity = Gravity.CENTER_HORIZONTAL;
        rightWrap.addView(right, rlp);
        root.addView(rightWrap, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
    }

    // ------------------------------------------------------------ 头部

    private View buildHeader() {
        final boolean compact = Ui.isShort(this) || wide;
        LinearLayout header = Ui.column(this);
        header.setBackground(Ui.hero(this, compact ? 18 : 26, true));
        header.setPadding(Ui.dp(this, 20), Ui.dp(this, compact ? 10 : 20),
                Ui.dp(this, 20), Ui.dp(this, compact ? 12 : 18));

        LinearLayout top = Ui.row(this);
        TextView back = Ui.text(this, "‹", 30, 0xFFFFFFFF);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back);
        LinearLayout col = Ui.column(this);
        if (!compact) {
            TextView hi = Ui.text(this, greeting(), 12, 0xCCFFFFFF);
            hi.setLetterSpacing(0.06f);
            col.addView(hi);
        }
        headerTitle = Ui.text(this, "今天读一点英语", compact ? 17 : 22, 0xFFFFFFFF);
        headerTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.BOLD));
        col.addView(headerTitle);
        if (!compact) Ui.margin(headerTitle, 0, 4, 0, 0, this);
        top.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        if (compact) {
            headerBook = headerChip();
            top.addView(headerBook);
            headerUnit = headerChip();
            top.addView(headerUnit);
            Ui.margin(headerUnit, 6, 0, 0, 0, this);
            if (wide) {
                top.addView(roundButton("今日", 0));
                Ui.margin(top.getChildAt(top.getChildCount() - 1), 10, 0, 0, 0, this);
                top.addView(roundButton("我的", 2));
                Ui.margin(top.getChildAt(top.getChildCount() - 1), 8, 0, 0, 0, this);
            }
            header.addView(top, Ui.matchWrap());
            return header;
        }

        if (wide) {
            top.addView(roundButton("今日", 0));
            Ui.margin(top.getChildAt(top.getChildCount() - 1), 8, 0, 0, 0, this);
            top.addView(roundButton("我的", 2));
            Ui.margin(top.getChildAt(top.getChildCount() - 1), 8, 0, 0, 0, this);
        }
        header.addView(top, Ui.matchWrap());

        LinearLayout chips = Ui.row(this);
        headerBook = headerChip();
        chips.addView(headerBook);
        headerUnit = headerChip();
        chips.addView(headerUnit);
        Ui.margin(headerUnit, 8, 0, 0, 0, this);
        Ui.margin(chips, 0, 12, 0, 0, this);
        header.addView(chips, Ui.matchWrap());
        return header;
    }

    private TextView headerChip() {
        TextView t = Ui.text(this, "", 11.5f, 0xFFFFFFFF);
        t.setBackground(Ui.bg(0x2E000000, 20, this));
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        t.setSingleLine(true);
        return t;
    }

    private String greeting() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        if (h < 6) return "夜深了，读两句就睡";
        if (h < 11) return "早上好";
        if (h < 14) return "中午好";
        if (h < 18) return "下午好";
        return "晚上好";
    }

    private TextView roundButton(String label, final int idx) {
        TextView t = Ui.text(this, label, 12.5f, 0xFFFFFFFF);
        t.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 20, this), 0x33FFFFFF, this));
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectTab(idx);
            }
        });
        return t;
    }

    // ------------------------------------------------------------ 页签

    private LinearLayout buildTabBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(0xFFFFFFFF);
        bar.setElevation(Ui.dp(this, 12));
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 10));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        bar.addView(tabItem("今日", R.drawable.ic_home, 0), new LinearLayout.LayoutParams(
                0, Ui.dp(this, 52), 1));
        bar.addView(tabItem("教材", R.drawable.ic_book, 1), new LinearLayout.LayoutParams(
                0, Ui.dp(this, 52), 1));
        bar.addView(tabItem("我的", R.drawable.ic_settings, 2), new LinearLayout.LayoutParams(
                0, Ui.dp(this, 52), 1));
        return bar;
    }

    private View tabItem(String label, int iconRes, final int idx) {
        // 外层透明占位，内层小胶囊
        LinearLayout slot = Ui.column(this);
        slot.setGravity(Gravity.CENTER);

        LinearLayout pill = Ui.row(this);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));

        android.widget.ImageView ic = Ui.icon(this, iconRes, Ui.INK_FAINT, 21);
        ic.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 21), Ui.dp(this, 21)));
        pill.addView(ic);
        TextView tv = Ui.text(this, label, 10.5f, Ui.INK_FAINT);
        tv.setLetterSpacing(0.02f);
        pill.addView(tv);
        Ui.margin(tv, 0, 2, 0, 0, this);

        slot.addView(pill, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        slot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectTab(idx);
            }
        });
        pill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectTab(idx);
            }
        });
        tabItems[idx] = pill;
        return slot;
    }

    // ------------------------------------------------------------ 状态

    public void selectTab(int idx) {
        tab = idx;
        if (wide) {
            Ui.setVisible(todayPage, idx != 2);
            Ui.setVisible(settingsPage, idx == 2);
        } else {
            Ui.setVisible(todayPage, idx == 0);
            Ui.setVisible(booksPage, idx == 1);
            Ui.setVisible(settingsPage, idx == 2);
            for (int i = 0; i < 3; i++) {
                LinearLayout it = tabItems[i];
                if (it == null) continue;
                boolean on = i == idx;
                android.widget.ImageView ic = (android.widget.ImageView) it.getChildAt(0);
                ic.setColorFilter(on ? Ui.PRIMARY : Ui.INK_FAINT);
                ((TextView) it.getChildAt(1)).setTextColor(on ? Ui.PRIMARY : Ui.INK_FAINT);
                it.setBackground(on ? Ui.bg(Ui.PRIMARY_SOFT, 16, this)
                        : Ui.ripple(Ui.bg(0x00000000, 16, this), 0x12000000, this));
            }
        }
        // 页面自己出问题也不要把整屏刷白
        try {
            if (idx == 0) todayPage.reload();
            if (idx == 1) booksPage.reload();
            if (idx == 2) settingsPage.reload();
        } catch (Exception e) {
            Ui.toast(this, "页面加载出错：" + e.getMessage());
        }
        refreshHeader();
    }

    public void refreshHeader() {
        Textbook.Book b = textbook();
        if (b == null) {
            headerBook.setText("还没有教材数据");
            headerUnit.setVisibility(View.GONE);
            return;
        }
        headerBook.setText(b.label);
        headerUnit.setVisibility(View.VISIBLE);
        headerUnit.setText("Unit " + Textbook.currentUnit(this));
    }

    public Textbook.Book textbook() {
        String slug = Textbook.currentSlug(this);
        if (slug.isEmpty()) return null;
        return Textbook.load(this, slug);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshHeader();
        // 每日阅读自动生成：不管停在哪个页签，回到 App 就把未完成的活儿派下去
        DailyAuto.kick(this);
        // 顺手把明天的闹钟重排一次：被系统或清后台清掉了也能补回来
        DailyAlarm.schedule(this);
        if (tab == 0 && todayPage != null) todayPage.reload();
        if (tab == 1 && booksPage != null) booksPage.reload();
    }
}
