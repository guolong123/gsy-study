package com.dsh.study;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Window;
import android.view.WindowManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** 设计系统 + 界面小工具（纯原生，不依赖 Material / AndroidX） */
public class Ui {

    // ---------------------------------------------------------------- 色板
    public static final int BG          = 0xFFF4F6FB;   // 页面底
    public static final int CARD        = 0xFFFFFFFF;   // 卡片
    public static final int INK         = 0xFF16203A;   // 主文字
    public static final int INK_SUB     = 0xFF6B7688;   // 次文字
    public static final int INK_FAINT   = 0xFF9AA4B5;   // 弱文字
    public static final int PRIMARY     = 0xFF4C6FFF;   // 主色（靛蓝）
    public static final int PRIMARY_DK  = 0xFF3554E0;
    public static final int PRIMARY_SOFT= 0xFFEDF1FF;   // 主色淡底
    public static final int CORAL       = 0xFFFF7A59;   // 强调（珊瑚）
    public static final int CORAL_SOFT  = 0xFFFFEDE7;
    public static final int GREEN       = 0xFF18B981;   // 成功
    public static final int GREEN_SOFT  = 0xFFE3F8F1;
    public static final int DANGER      = 0xFFF4553D;
    public static final int DANGER_SOFT = 0xFFFFE9E5;
    public static final int AMBER       = 0xFFFFB020;
    public static final int LINE        = 0xFFE8ECF4;   // 分割线
    public static final int WHITE       = 0xFFFFFFFF;

    /** 平板模式：宽度和高度都够，才用左右双栏（手机横屏高度不够，仍用单栏 + 页签） */
    public static boolean isWide(Context c) {
        android.content.res.Configuration cfg = c.getResources().getConfiguration();
        return cfg.screenWidthDp >= 660 && cfg.screenHeightDp >= 560;
    }

    /** 阅读页双栏：宽度够就左图右文（手机横屏也用，省得上下翻） */
    public static boolean isWideReader(Context c) {
        return c.getResources().getConfiguration().screenWidthDp >= 700;
    }

    /** 矮屏（手机横屏）：头部要压缩 */
    public static boolean isShort(Context c) {
        return c.getResources().getConfiguration().screenHeightDp < 520;
    }

    /** 居中加载遮罩：用于「换一篇 / 合成语音」这类要等几秒的操作 */
    public static Dialog loading(Activity a, String title, String sub) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout wrap = column(a);
        wrap.setPadding(dp(a, 32), dp(a, 24), dp(a, 32), dp(a, 24));

        LinearLayout card = card(a);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(a, 22), dp(a, 22), dp(a, 22), dp(a, 20));

        android.widget.ProgressBar pb = new android.widget.ProgressBar(a);
        pb.setIndeterminateTintList(ColorStateList.valueOf(PRIMARY));
        card.addView(pb, new LinearLayout.LayoutParams(dp(a, 34), dp(a, 34)));

        TextView t = text(a, title, 15, INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        card.addView(t, matchWrap());
        margin(t, 0, 12, 0, 0, a);

        TextView s = text(a, sub == null ? "" : sub, 11.5f, INK_FAINT);
        s.setGravity(Gravity.CENTER);
        s.setLineSpacing(dp(a, 3), 1f);
        card.addView(s, matchWrap());
        margin(s, 0, 6, 0, 0, a);

        wrap.addView(card, matchWrap());

        d.setContentView(wrap);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            w.setAttributes(lp);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.35f);
        }
        d.setCancelable(true);
        d.setCanceledOnTouchOutside(false);
        d.show();
        return d;
    }

    /** 圆角卡片式弹窗（替代系统 AlertDialog 的样式） */
    public static Dialog dialogCard(Activity a, View content) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(content);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            w.setAttributes(lp);
        }
        d.setCanceledOnTouchOutside(true);
        d.show();
        return d;
    }

    /** 统一状态栏配色（跟顶部渐变衔接） */
    public static void theme(Activity a) {
        try {
            a.getWindow().setStatusBarColor(0xFF5B7CFA);
        } catch (Exception ignored) {
        }
    }

    public static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics());
    }

    // ---------------------------------------------------------------- 背景
    public static GradientDrawable bg(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable bgStroke(int fill, int stroke, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(dp(c, 1), stroke);
        return g;
    }

    /** 渐变底；bottomOnly=true 时只圆下面两个角（做顶部横幅） */
    public static GradientDrawable gradient(int[] colors, float radiusDp, boolean bottomOnly, Context c) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        g.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        float r = dp(c, radiusDp);
        if (bottomOnly) {
            g.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        } else {
            g.setCornerRadius(r);
        }
        return g;
    }

    /** 顶部渐变横幅：靛蓝 → 紫 */
    public static GradientDrawable hero(Context c, float radiusDp, boolean bottomOnly) {
        return gradient(new int[]{0xFF5B7CFA, 0xFF7B61FF, 0xFF9B6BFF}, radiusDp, bottomOnly, c);
    }

    // ---------------------------------------------------------------- 文字
    public static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView h1(Context c, String s) {
        TextView t = text(c, s, 24, INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setLetterSpacing(-0.015f);
        return t;
    }

    public static TextView h2(Context c, String s) {
        TextView t = text(c, s, 18, INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setLetterSpacing(-0.01f);
        return t;
    }

    public static TextView h3(Context c, String s) {
        TextView t = text(c, s, 15, INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    public static TextView body(Context c, String s) {
        TextView t = text(c, s, 14, INK_SUB);
        t.setLineSpacing(dp(c, 4), 1.15f);
        return t;
    }

    public static TextView caption(Context c, String s) {
        TextView t = text(c, s, 11.5f, INK_FAINT);
        t.setLetterSpacing(0.04f);
        return t;
    }

    public static TextView sectionLabel(Context c, String s) {
        TextView t = text(c, s, 12, INK_FAINT);
        t.setLetterSpacing(0.12f);
        t.setAllCaps(false);
        return t;
    }

    // ---------------------------------------------------------------- 容器
    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** 白卡片（横向）：一行内容的容器 */
    public static LinearLayout cardRow(Context c) {
        LinearLayout l = row(c);
        l.setBackground(bg(CARD, 20, c));
        l.setElevation(dp(c, 2));
        l.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        return l;
    }

    /** 白卡片：圆角 20dp + 轻投影 */
    public static LinearLayout card(Context c) {
        LinearLayout l = column(c);
        l.setBackground(bg(CARD, 20, c));
        l.setElevation(dp(c, 2));
        l.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        return l;
    }

    // ---------------------------------------------------------------- 控件
    /** 主按钮（实心药丸） */
    public static Button button(Context c, String label, int color) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setAllCaps(false);
        b.setBackground(ripple(bg(color, 26, c), 0x33FFFFFF, c));
        b.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setStateListAnimator(null);
        b.setElevation(dp(c, 3));
        return b;
    }

    /** 次按钮（淡底 + 主色字） */
    public static Button buttonSoft(Context c, String label, int tint) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(tint);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setAllCaps(false);
        b.setBackground(ripple(bg(mix(tint, 0xFFFFFFFF, 0.90f), 26, c), 0x14000000, c));
        b.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setStateListAnimator(null);
        return b;
    }

    /** 小标签（胶囊） */
    public static TextView chip(Context c, String s, int fill, int textColor) {
        TextView t = text(c, s, 11.5f, textColor);
        t.setBackground(bg(fill, 20, c));
        t.setPadding(dp(c, 9), dp(c, 4), dp(c, 9), dp(c, 4));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    /** 圆形数字徽标 */
    public static TextView badge(Context c, String s, int fill, int textColor, int sizeDp) {
        TextView t = text(c, s, 13, textColor);
        t.setGravity(Gravity.CENTER);
        t.setBackground(bg(fill, sizeDp / 2f, c));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp));
        t.setLayoutParams(p);
        return t;
    }

    public static ImageView icon(Context c, int res, int tint, int sizeDp) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setColorFilter(tint);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return iv;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.8f))));
        return v;
    }

    /** 进度条：外层淡色，内层主色。
     *  注意：子 View 必须用固定高度，不能写 MATCH_PARENT——
     *  父容器如果是 WRAP_CONTENT，MATCH_PARENT 会被按整屏可用高度测量，撑成一大块。 */
    public static LinearLayout progress(Context c, float fraction, int color, int heightDp) {
        int h = dp(c, heightDp);
        LinearLayout outer = new LinearLayout(c);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setBackground(bg(mix(color, 0xFFFFFFFF, 0.86f), heightDp / 2f, c));
        float f = Math.max(0f, Math.min(1f, fraction));

        View fill = new View(c);
        fill.setBackground(bg(color, heightDp / 2f, c));
        outer.addView(fill, new LinearLayout.LayoutParams(0, h, Math.max(0.001f, f)));
        if (f < 1f) {
            View rest = new View(c);
            outer.addView(rest, new LinearLayout.LayoutParams(0, h, Math.max(0.001f, 1f - f)));
        }
        outer.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, h));
        return outer;
    }

    /** 更新进度条进度（只改权重，不动子 View） */
    public static void setProgress(LinearLayout bar, float fraction) {
        if (bar == null || bar.getChildCount() == 0) return;
        float f = Math.max(0f, Math.min(1f, fraction));
        LinearLayout.LayoutParams p0 = (LinearLayout.LayoutParams) bar.getChildAt(0).getLayoutParams();
        p0.weight = Math.max(0.001f, f);
        bar.getChildAt(0).setLayoutParams(p0);
        if (bar.getChildCount() > 1) {
            LinearLayout.LayoutParams p1 = (LinearLayout.LayoutParams) bar.getChildAt(1).getLayoutParams();
            p1.weight = Math.max(0.001f, 1f - f);
            bar.getChildAt(1).setLayoutParams(p1);
        }
    }

    /** 按压水波纹 */
    public static RippleDrawable ripple(android.graphics.drawable.Drawable content, int rippleColor, Context c) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    /** 颜色混合：f=0 取 a，f=1 取 b */
    public static int mix(int a, int b, float f) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg2 = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * f);
        int g = (int) (ag + (bg2 - ag) * f);
        int bl = (int) (ab + (bb - ab) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    // ---------------------------------------------------------------- 布局
    public static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams matchWeight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w);
    }

    public static int margin(View v, int l, int t, int r, int b, Context c) {
        ViewGroup.LayoutParams raw = v.getLayoutParams();
        LinearLayout.LayoutParams p;
        if (raw instanceof LinearLayout.LayoutParams) p = (LinearLayout.LayoutParams) raw;
        else p = matchWrap();
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        v.setLayoutParams(p);
        return 0;
    }

    public static void setVisible(View v, boolean vis) {
        v.setVisibility(vis ? View.VISIBLE : View.GONE);
    }

    /** 让图片按圆角裁切 */
    public static void clipRound(View v, Context c, float radiusDp) {
        v.setBackground(bg(0xFFEDF1FF, radiusDp, c));
        v.setClipToOutline(true);
    }
}
