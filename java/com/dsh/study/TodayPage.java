package com.dsh.study;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.List;

/** 今日阅读页 */
public class TodayPage extends ScrollView {

    final MainActivity act;
    final LinearLayout box;
    Handler h = new Handler(Looper.getMainLooper());
    JSONObject article;

    public TodayPage(MainActivity act) {
        super(act);
        this.act = act;
        setBackgroundColor(Ui.BG);
        setFillViewport(true);
        box = Ui.column(act);
        int p = Ui.dp(act, 16);
        box.setPadding(p, p, p, Ui.dp(act, 28));
        addView(box, Ui.matchWrap());
    }

    public void reload() {
        box.removeAllViews();
        Textbook.Book book = act.textbook();
        if (book == null) {
            box.addView(emptyCard("还没有教材数据", "去「教材」页选一册，再从单元开始",
                    "选择教材", new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            act.selectTab(1);
                        }
                    }));
            return;
        }
        Textbook.Unit unit = book.unit(Textbook.currentUnit(act));
        if (unit == null) unit = book.units.isEmpty() ? null : book.units.get(0);

        box.addView(dailyTaskCard(book, unit));
        Ui.margin(box.getChildAt(box.getChildCount() - 1), 0, 0, 0, 14, act);

        box.addView(unitCard(book, unit));
        Ui.margin(box.getChildAt(box.getChildCount() - 1), 0, 0, 0, 10, act);

        if (unit != null) {
            LinearLayout actions = Ui.row(act);
            actions.addView(lessonEntry(book, unit),
                    new LinearLayout.LayoutParams(0, Ui.dp(act, 84), 1));
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, Ui.dp(act, 84), 1);
            qlp.leftMargin = Ui.dp(act, 10);
            actions.addView(quizEntry(book, unit), qlp);
            box.addView(actions, Ui.matchWrap());
            Ui.margin(actions, 0, 0, 0, 14, act);
        }

        article = Daily.load(act, book.slug, unit == null ? 1 : unit.no);
        final String jobKey = Job.key(book.slug, unit == null ? 1 : unit.no);

        // 自动生成：今天还没有就自己开始写，不用点按钮；已经有了就顺手备明天的
        DailyAuto.kick(act);

        // 有后台任务在跑：显示进度，切走也不会断
        if (Job.running(act, jobKey)) {
            box.addView(runningCard(jobKey));
            Ui.margin(box.getChildAt(box.getChildCount() - 1), 0, 0, 0, 14, act);
            pollJob(jobKey);
            box.addView(progressCard(book));
            return;
        }
        // 刚跑完的错误提示
        String lastError = Job.error(jobKey);
        if (!lastError.isEmpty()) Job.clearError(jobKey);

        if (!Api.hasKey()) {
            box.addView(article != null ? articleCard(article) : noKeyCard());
            Ui.margin(box.getChildAt(box.getChildCount() - 1), 0, 0, 0, 14, act);
        } else if (article == null) {
            box.addView(generateCard(book, unit, lastError));
            Ui.margin(box.getChildAt(box.getChildCount() - 1), 0, 0, 0, 14, act);
        } else {
            box.addView(articleCard(article));
            Ui.margin(box.getChildAt(box.getChildCount() - 1), 0, 0, 0, 14, act);
        }
        // 提前备稿的提示：明天那篇已经写好了
        if (article != null && unit != null
                && DailyAuto.aheadOn(act) && DailyAuto.tomorrowReady(act, book, unit)) {
            TextView aheadTip = Ui.text(act, "明天的阅读已提前备好，明早打开直接读 ✓",
                    11.5f, Ui.INK_FAINT);
            aheadTip.setPadding(Ui.dp(act, 4), 0, 0, 0);
            box.addView(aheadTip, Ui.matchWrap());
            Ui.margin(aheadTip, 0, 0, 0, 14, act);
        }
        box.addView(progressCard(book));
    }

    /** 本册进度：已学单元 / 已掌握生词 */
    private View progressCard(final Textbook.Book book) {
        LinearLayout c = Ui.card(act);
        LinearLayout top = Ui.row(act);
        TextView t = Ui.h3(act, "本册进度");
        top.addView(t, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        int doneUnits = 0, knownWords = 0, totalWords = 0;
        for (Textbook.Unit u : book.units) {
            totalWords += u.words.size();
            if (Pref.getInt(Keys.done(book.slug, u.no), 0) > 0) doneUnits++;
            for (Textbook.Word w : u.words) {
                if (Pref.getBool(Keys.kw(book.slug, u.no, w.w), false)) {
                    knownWords++;
                }
            }
        }
        int curNo = Textbook.currentUnit(act);
        TextView pct = Ui.chip(act,
                doneUnits + " / " + book.units.size() + " 单元"
                        + (curNo > 0 ? "（在学 " + curNo + "）" : ""),
                Ui.PRIMARY_SOFT, Ui.PRIMARY);
        top.addView(pct);
        c.addView(top, Ui.matchWrap());

        float f = book.units.isEmpty() ? 0 : doneUnits / (float) book.units.size();
        LinearLayout bar = Ui.progress(act, f, Ui.PRIMARY, 8);
        c.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 8)));
        Ui.margin(bar, 0, 12, 0, 0, act);

        TextView sub = Ui.text(act, "共 " + totalWords + " 个生词，生词卡已记住 " + knownWords + " 个",
                12, Ui.INK_FAINT);
        c.addView(sub, Ui.matchWrap());
        Ui.margin(sub, 0, 10, 0, 0, act);
        return c;
    }

    // ------------------------------------------------------------ 单元卡

    private View unitCard(final Textbook.Book book, final Textbook.Unit unit) {
        LinearLayout c = Ui.card(act);
        c.setBackground(Ui.gradient(new int[]{0xFFFFFFFF, 0xFFF6F8FF}, 20, false, act));

        LinearLayout top = Ui.row(act);
        TextView lab = Ui.sectionLabel(act, "正在学");
        top.addView(lab, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (unit != null) {
            TextView cards = Ui.chip(act, "生词卡 ›", Ui.PRIMARY_SOFT, Ui.PRIMARY);
            final int uno = unit.no;
            final String sl = book.slug;
            cards.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    act.startActivity(new Intent(act, WordCardActivity.class)
                            .putExtra("slug", sl).putExtra("unit", uno));
                }
            });
            top.addView(cards);
        }
        c.addView(top, Ui.matchWrap());

        LinearLayout line = Ui.row(act);
        TextView no = Ui.badge(act, unit == null ? "1" : String.valueOf(unit.no),
                Ui.PRIMARY, 0xFFFFFFFF, 34);
        line.addView(no);
        LinearLayout txt = Ui.column(act);
        TextView title = Ui.text(act, unit == null || unit.title.isEmpty()
                ? "Unit " + (unit == null ? 1 : unit.no) : unit.title, 17, Ui.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setMaxLines(2);
        txt.addView(title);
        if (unit != null) {
            TextView sub = Ui.text(act, unit.words.size() + " 个生词",
                    12, Ui.INK_FAINT);
            txt.addView(sub);
            Ui.margin(sub, 0, 3, 0, 0, act);
        }
        line.addView(txt, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(txt, 12, 0, 0, 0, act);
        c.addView(line, Ui.matchWrap());
        Ui.margin(line, 0, 12, 0, 0, act);

        c.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent it = new Intent(act, UnitActivity.class);
                it.putExtra("slug", book.slug);
                it.putExtra("unit", unit == null ? 1 : unit.no);
                act.startActivity(it);
            }
        });
        return c;
    }

    // ------------------------------------------------------------ 未配 Key

    private View noKeyCard() {
        LinearLayout c = Ui.card(act);
        LinearLayout top = Ui.row(act);
        ImageView ic = Ui.icon(act, R.drawable.ic_sparkle, Ui.PRIMARY, 22);
        top.addView(ic);
        TextView t = Ui.h3(act, "还差一步：配置 API Key");
        top.addView(t);
        Ui.margin(t, 8, 0, 0, 0, act);
        c.addView(top, Ui.matchWrap());

        TextView d = Ui.body(act, "课文、插图、朗读都用 MiniMax 生成。填入 Key 后就能开始，"
                + "Key 只存在这台手机上。");
        c.addView(d, Ui.matchWrap());
        Ui.margin(d, 0, 10, 0, 0, act);

        Button b = Ui.button(act, "去设置", Ui.PRIMARY);
        c.addView(b, Ui.matchWrap());
        Ui.margin(b, 0, 14, 0, 0, act);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.selectTab(2);
            }
        });

        TextView demo = Ui.text(act, "还没有 Key？先看一篇示例 ›", 13, Ui.PRIMARY);
        demo.setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 4));
        demo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new Intent(act, ReadingActivity.class).putExtra("sample", true));
            }
        });
        c.addView(demo, Ui.matchWrap());
        return c;
    }

    // ------------------------------------------------------------ 生成卡

    private View generateCard(final Textbook.Book book, final Textbook.Unit unit, String lastError) {
        LinearLayout c = Ui.card(act);

        LinearLayout top = Ui.row(act);
        ImageView ic = Ui.icon(act, R.drawable.ic_sparkle, Ui.CORAL, 20);
        top.addView(ic);
        TextView t = Ui.h3(act, "今天的阅读还没生成");
        top.addView(t);
        Ui.margin(t, 7, 0, 0, 0, act);
        c.addView(top, Ui.matchWrap());

        TextView d = Ui.body(act, "围绕本单元生词，按当前设置生成：" + Daily.describe(act)
                + "，配一张插图，再出 3 道理解题。");
        c.addView(d, Ui.matchWrap());
        Ui.margin(d, 0, 10, 0, 0, act);

        TextView auto = Ui.text(act, DailyAuto.on(act)
                ? "自动生成已开：回到这一页会自动开始，不用点下面的按钮"
                : "自动生成已关，可点下面的按钮生成；想让它自己写，去设置里打开",
                11.5f, Ui.INK_FAINT);
        c.addView(auto, Ui.matchWrap());
        Ui.margin(auto, 0, 8, 0, 0, act);

        TextView tune = Ui.text(act, "难度 / 篇幅可在「设置」里调 ›", 11.5f, Ui.PRIMARY);
        tune.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.selectTab(2);
            }
        });
        c.addView(tune, Ui.matchWrap());
        Ui.margin(tune, 0, 10, 0, 0, act);

        final ProgressBar pb = new ProgressBar(act);
        pb.setVisibility(View.GONE);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        c.addView(pb, new LinearLayout.LayoutParams(Ui.dp(act, 26), Ui.dp(act, 26)));
        Ui.margin(pb, 0, 12, 0, 0, act);

        final TextView st = Ui.text(act, lastError == null || lastError.isEmpty()
                ? "" : "上次失败：" + lastError, 12,
                lastError == null || lastError.isEmpty() ? Ui.PRIMARY : Ui.DANGER);
        c.addView(st);
        Ui.margin(st, 0, 8, 0, 0, act);

        final Button go = Ui.button(act, "生成今日阅读", Ui.PRIMARY);
        c.addView(go, Ui.matchWrap());
        Ui.margin(go, 0, 14, 0, 0, act);

        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (unit == null) {
                    Ui.toast(act, "这一册还没有单元数据");
                    return;
                }
                // 交给后台任务：切页、切科目都不会打断
                DailyAuto.force(act, book, unit);
                reload();
            }
        });
        return c;
    }

    // ------------------------------------------------------------ 文章卡

    private View articleCard(final JSONObject a) {
        LinearLayout c = Ui.card(act);
        c.setPadding(0, 0, 0, Ui.dp(act, 16));

        String img = a.optString("image", "");
        if (!img.isEmpty()) {
            final ImageView iv = new ImageView(act);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.clipRound(iv, act, 20);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 190));
            c.addView(iv, p);
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final Bitmap bm = Img.load(img, Ui.dp(act, 900));
                    if (bm != null) h.post(new Runnable() {
                        @Override
                        public void run() {
                            iv.setImageBitmap(bm);
                        }
                    });
                }
            }).start();
        }

        LinearLayout pad = Ui.column(act);
        pad.setPadding(Ui.dp(act, 16), Ui.dp(act, 14), Ui.dp(act, 16), 0);
        c.addView(pad, Ui.matchWrap());

        LinearLayout meta = Ui.row(act);
        TextView date = Ui.chip(act, a.optString("date", ""), Ui.PRIMARY_SOFT, Ui.PRIMARY);
        meta.addView(date);
        TextView unit = Ui.chip(act, "第 " + a.optInt("unit", 1) + " 单元",
                Ui.CORAL_SOFT, Ui.CORAL);
        meta.addView(unit);
        Ui.margin(unit, 6, 0, 0, 0, act);
        pad.addView(meta, Ui.matchWrap());

        TextView title = Ui.text(act, a.optString("title", ""), 20, Ui.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setLineSpacing(Ui.dp(act, 2), 1.1f);
        pad.addView(title, Ui.matchWrap());
        Ui.margin(title, 0, 12, 0, 0, act);

        String text = a.optString("text", "");
        int words = text.isEmpty() ? 0 : text.trim().split("\\s+").length;
        int nw = a.optJSONArray("newWords") == null ? 0 : a.optJSONArray("newWords").length();
        TextView m = Ui.text(act, words + " 词 · " + nw + " 个生词 · 3 道题", 12, Ui.INK_FAINT);
        pad.addView(m);
        Ui.margin(m, 0, 6, 0, 0, act);

        Button read = Ui.button(act, "开始阅读", Ui.PRIMARY);
        pad.addView(read, Ui.matchWrap());
        Ui.margin(read, 0, 16, 0, 0, act);
        read.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new Intent(act, ReadingActivity.class)
                        .putExtra("file", Daily.fileOf(act, a).getAbsolutePath()));
            }
        });
        c.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new Intent(act, ReadingActivity.class)
                        .putExtra("file", Daily.fileOf(act, a).getAbsolutePath()));
            }
        });
        return c;
    }

    // ------------------------------------------------------------ 历史



    /** 后台生成中的进度卡 */
    private View runningCard(String jobKey) {
        LinearLayout c = Ui.card(act);
        LinearLayout top = Ui.row(act);
        ProgressBar pb = new ProgressBar(act);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        top.addView(pb, new LinearLayout.LayoutParams(Ui.dp(act, 22), Ui.dp(act, 22)));
        TextView t = Ui.h3(act, "正在生成今日阅读");
        top.addView(t);
        Ui.margin(t, 10, 0, 0, 0, act);
        c.addView(top, Ui.matchWrap());

        final TextView msg = Ui.text(act, Job.message(jobKey), 12, Ui.INK_FAINT);
        c.addView(msg, Ui.matchWrap());
        Ui.margin(msg, 0, 8, 0, 0, act);

        TextView tip = Ui.text(act, "已经自己开始了，不用点；切到别的页面也不停，回来就能看到",
                11.5f, Ui.INK_FAINT);
        c.addView(tip, Ui.matchWrap());
        Ui.margin(tip, 0, 4, 0, 0, act);
        return c;
    }

    /** 轮询后台任务状态 */
    private void pollJob(final String jobKey) {
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isAttachedToWindow()) return;
                if (Job.running(act, jobKey)) {
                    pollJob(jobKey);
                } else {
                    reload();
                }
            }
        }, 900);
    }

    /** 课堂入口：按教案一步步学这个单元 */
    private View lessonEntry(final Textbook.Book book, final Textbook.Unit unit) {
        boolean ready = Lesson.load(act, book.slug, unit.no) != null;
        LinearLayout card = Ui.column(act);
        card.setGravity(android.view.Gravity.CENTER);
        card.setBackground(Ui.gradient(new int[]{0xFF4C6FFF, 0xFF7B61FF}, 18, false, act));

        TextView icon = Ui.text(act, "📖", 22, 0xFFFFFFFF);
        icon.setGravity(android.view.Gravity.CENTER);
        card.addView(icon, Ui.matchWrap());

        TextView t = Ui.text(act, "开始上课", 14, 0xFFFFFFFF);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.BOLD));
        t.setGravity(android.view.Gravity.CENTER);
        card.addView(t, Ui.matchWrap());
        Ui.margin(t, 0, Ui.dp(act, 4), 0, 0, act);

        TextView sub = Ui.text(act, ready ? "教案已就绪" : "需先生成", 10.5f, 0xCCFFFFFF);
        sub.setGravity(android.view.Gravity.CENTER);
        card.addView(sub, Ui.matchWrap());

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new Intent(act, LessonActivity.class));
            }
        });
        return card;
    }

    /** 每日任务：紧凑的一条状态 + 两个可点的小胶囊 */
    private View dailyTaskCard(final Textbook.Book book, final Textbook.Unit unit) {
        LinearLayout card = Ui.card(act);
        card.setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12));

        boolean lesson = DailyTask.lessonDone(act);
        boolean read = DailyTask.readingDone(act);
        boolean all = lesson && read;

        LinearLayout top = Ui.row(act);
        LinearLayout head = Ui.column(act);
        head.addView(Ui.text(act, "每日任务", 14, Ui.INK));
        String stat = "今日 +" + Points.todayPoints(act) + " 分 · "
                + DailyTask.doneCount(act) + "/" + DailyTask.taskCount();
        head.addView(Ui.text(act, stat, 11, all ? Ui.GREEN : Ui.INK_FAINT));
        top.addView(head, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        int streak = Points.streak(act);
        if (streak > 0) {
            top.addView(Ui.chip(act, "🔥 " + streak, 0xFFFFF1E8, 0xFFFF7043));
            Ui.margin(top.getChildAt(top.getChildCount() - 1), 0, 0, 6, 0, act);
        }
        int total = Points.total(act);
        if (total > 0) {
            top.addView(Ui.chip(act, total + " 分", Ui.PRIMARY_SOFT, Ui.PRIMARY));
        }
        card.addView(top, Ui.matchWrap());
        Ui.margin(top, 0, 0, 0, Ui.dp(act, 10), act);

        LinearLayout pills = Ui.row(act);
        pills.addView(taskPill("📖 上课", lesson, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new Intent(act, LessonActivity.class));
            }
        }), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        rp.leftMargin = Ui.dp(act, 8);
        pills.addView(taskPill("📕 阅读", read, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (article == null) {
                    Ui.toast(act, "先点下面的「生成今日阅读」");
                    return;
                }
                Intent it = new Intent(act, ReadingActivity.class);
                it.putExtra("file", article.optString("file"));
                act.startActivity(it);
            }
        }), rp);
        card.addView(pills, Ui.matchWrap());
        return card;
    }

    /** 一个任务小胶囊 */
    private View taskPill(String label, boolean done, View.OnClickListener onClick) {
        LinearLayout p = Ui.cardRow(act);
        p.setGravity(Gravity.CENTER);
        p.setBackground(Ui.bg(done ? 0xFFEFF8F1 : 0xFFF4F6FB, 12, act));
        p.setPadding(Ui.dp(act, 10), Ui.dp(act, 9), Ui.dp(act, 10), Ui.dp(act, 9));
        TextView t = Ui.text(act, label + (done ? " ✓" : ""), 13,
                done ? Ui.GREEN : Ui.INK_SUB);
        t.setTypeface(Typeface.create("sans-serif-medium",
                done ? Typeface.BOLD : Typeface.NORMAL));
        p.addView(t);
        p.setOnClickListener(onClick);
        return p;
    }

    private View taskRow(String emoji, String title, String sub, boolean done,
                         View.OnClickListener onClick) {
        LinearLayout row = Ui.cardRow(act);
        row.setBackground(Ui.bg(done ? 0xFFEFF8F1 : 0xFFF7F9FD, 14, act));
        row.setPadding(Ui.dp(act, 12), Ui.dp(act, 11), Ui.dp(act, 12), Ui.dp(act, 11));

        row.addView(Ui.text(act, emoji, 17, Ui.INK),
                new LinearLayout.LayoutParams(Ui.dp(act, 28),
                        LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout col = Ui.column(act);
        TextView tt = Ui.text(act, title, 14, done ? Ui.GREEN : Ui.INK);
        tt.setTypeface(Typeface.create("sans-serif-medium",
                done ? Typeface.BOLD : Typeface.NORMAL));
        col.addView(tt);
        col.addView(Ui.text(act, sub, 11, Ui.INK_FAINT));
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(col, 8, 0, 0, 0, act);

        row.addView(Ui.text(act, done ? "✓ +1" : "›", 13, done ? Ui.GREEN : Ui.INK_FAINT));
        row.setOnClickListener(onClick);
        return row;
    }

    /** 单元测验入口 */
    private View quizEntry(final Textbook.Book book, final Textbook.Unit unit) {
        final String scope = "u" + unit.no;
        boolean ready = Paper.load(act, book.slug, scope) != null;
        LinearLayout card = Ui.column(act);
        card.setGravity(android.view.Gravity.CENTER);
        card.setBackground(Ui.gradient(new int[]{0xFFFF8A5B, 0xFFFF6B6B}, 18, false, act));

        TextView icon = Ui.text(act, "📝", 22, 0xFFFFFFFF);
        icon.setGravity(android.view.Gravity.CENTER);
        card.addView(icon, Ui.matchWrap());

        TextView t = Ui.text(act, "单元测验", 14, 0xFFFFFFFF);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.BOLD));
        t.setGravity(android.view.Gravity.CENTER);
        card.addView(t, Ui.matchWrap());
        Ui.margin(t, 0, Ui.dp(act, 4), 0, 0, act);

        TextView sub = Ui.text(act, ready ? "试卷已出好" : "需先出卷", 10.5f, 0xCCFFFFFF);
        sub.setGravity(android.view.Gravity.CENTER);
        card.addView(sub, Ui.matchWrap());

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openQuiz(book, unit, scope);
            }
        });
        return card;
    }

    /** 直接进答题页；没有试卷就在那边出卷（后台任务，切走也不断） */
    private void openQuiz(Textbook.Book book, Textbook.Unit unit, String scope) {
        if (!Api.hasKey() && Paper.load(act, book.slug, scope) == null) {
            Ui.toast(act, "先在设置里填 API Key");
            return;
        }
        Intent it = new Intent(act, QuizActivity.class);
        it.putExtra("slug", book.slug);
        it.putExtra("scope", scope);
        act.startActivity(it);
    }



    private View entryRow(String title, String sub, int icon, int tint, View.OnClickListener l) {
        LinearLayout row = Ui.row(act);
        row.setPadding(Ui.dp(act, 12), Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12));
        row.addView(Ui.icon(act, icon, tint, 18));
        LinearLayout col = Ui.column(act);
        TextView t = Ui.text(act, title, 15, Ui.INK);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.BOLD));
        col.addView(t);
        col.addView(Ui.text(act, sub, 11.5f, Ui.INK_FAINT));
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(col, 10, 0, 0, 0, act);
        row.addView(Ui.icon(act, R.drawable.ic_chevron, Ui.INK_FAINT, 18));
        row.setOnClickListener(l);
        return row;
    }



    /** 文章的生成时间（同一天多篇时靠它区分） */
    private String timeOf(JSONObject a) {
        long t = a.optLong("created", 0);
        if (t > 0) {
            return new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                    .format(new java.util.Date(t));
        }
        return a.optString("date", "");
    }

    private View emptyCard(String title, String sub, String btn, View.OnClickListener l) {
        LinearLayout c = Ui.card(act);
        c.setGravity(Gravity.CENTER);
        TextView t = Ui.h2(act, title);
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        TextView s = Ui.body(act, sub);
        s.setGravity(Gravity.CENTER);
        c.addView(s, Ui.matchWrap());
        Ui.margin(s, 0, 8, 0, 0, act);
        Button b = Ui.button(act, btn, Ui.PRIMARY);
        c.addView(b, Ui.matchWrap());
        Ui.margin(b, 0, 16, 0, 0, act);
        b.setOnClickListener(l);
        return c;
    }
}
