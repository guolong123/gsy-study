package com.dsh.study;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 教材页：选册次 / 单元，看进度 */
public class BooksPage extends LinearLayout {

    final MainActivity act;
    LinearLayout editionRow, bookRow, listBox;
    TextView progressText;
    ScrollView listScroll;
    String curSlug = "";
    List<Textbook.Book> books = new ArrayList<>();

    public BooksPage(MainActivity act) {
        super(act);
        this.act = act;
        setOrientation(VERTICAL);
        setBackgroundColor(Ui.BG);
        int p = Ui.dp(act, 16);
        setPadding(p, p, p, 0);

        TextView vlab = Ui.sectionLabel(act, "教材版本");
        addView(vlab);
        Ui.margin(vlab, 2, 0, 0, 8, act);

        HorizontalScrollView vhs = new HorizontalScrollView(act);
        vhs.setHorizontalScrollBarEnabled(false);
        editionRow = Ui.row(act);
        vhs.addView(editionRow, Ui.matchWrap());
        addView(vhs, Ui.matchWrap());

        TextView addBook = Ui.text(act, "＋ 添加教材", 13, Ui.PRIMARY);
        addBook.setGravity(android.view.Gravity.CENTER);
        addBook.setBackground(Ui.ripple(
                Ui.bgStroke(0xFFF5F8FF, 0xFFC9D6FF, 16, act), 0x22000000, act));
        addBook.setPadding(Ui.dp(act, 12), Ui.dp(act, 9), Ui.dp(act, 12), Ui.dp(act, 9));
        addBook.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.startActivity(new android.content.Intent(act, ImportActivity.class));
            }
        });
        addView(addBook, Ui.matchWrap());
        Ui.margin(addBook, 0, 8, 0, 0, act);

        TextView lab = Ui.sectionLabel(act, "册次");
        addView(lab);
        Ui.margin(lab, 2, 12, 0, 8, act);

        HorizontalScrollView hs = new HorizontalScrollView(act);
        hs.setHorizontalScrollBarEnabled(false);
        bookRow = Ui.row(act);
        hs.addView(bookRow, Ui.matchWrap());
        addView(hs, Ui.matchWrap());

        progressText = Ui.text(act, "", 12, Ui.INK_FAINT);
        addView(progressText);
        Ui.margin(progressText, 2, 12, 0, 10, act);

        listBox = Ui.column(act);
        listScroll = new ScrollView(act);
        listScroll.addView(listBox, Ui.matchWrap());
        addView(listScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
    }

    public void reload() {
        buildEditionChips();
        books = Textbook.books(act);
        bookRow.removeAllViews();
        if (books.isEmpty()) {
            listBox.removeAllViews();
            TextView t = Ui.body(act, "没有内置教材数据");
            listBox.addView(t);
            return;
        }
        curSlug = Textbook.currentSlug(act);
        if (curSlug.isEmpty()) curSlug = books.get(0).slug;
        for (final Textbook.Book b : books) {
            TextView chip = Ui.text(act, b.label.isEmpty() ? b.title : b.label, 13,
                    b.slug.equals(curSlug) ? 0xFFFFFFFF : Ui.INK_SUB);
            chip.setBackground(b.slug.equals(curSlug)
                    ? Ui.ripple(Ui.bg(Ui.PRIMARY, 18, act), 0x33FFFFFF, act)
                    : Ui.ripple(Ui.bg(Ui.CARD, 18, act), 0x12000000, act));
            chip.setPadding(Ui.dp(act, 14), Ui.dp(act, 8), Ui.dp(act, 14), Ui.dp(act, 8));
            chip.setTypeface(Typeface.create("sans-serif-medium",
                    b.slug.equals(curSlug) ? Typeface.BOLD : Typeface.NORMAL));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (b.slug.equals(curSlug)) return;
                    Textbook.setCurrent(act, b.slug);
                    act.refreshHeader();
                    curSlug = b.slug;
                    reload();
                }
            });
            if (!Edition.BUILTIN_ID.equals(Textbook.currentEditionId(act))) {
                chip.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        bookMenu(b);
                        return true;
                    }
                });
            }
            bookRow.addView(chip);
            Ui.margin(chip, 0, 0, 8, 0, act);
        }
        // 自己添加的教材：可以在这一册后面继续拍照加单元
        if (!Edition.BUILTIN_ID.equals(Textbook.currentEditionId(act))) {
            TextView addUnit = Ui.chip(act, "＋ 加单元", Ui.GREEN_SOFT, Ui.GREEN);
            addUnit.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Textbook.Book cur = null;
                    for (Textbook.Book b : books) {
                        if (b.slug.equals(curSlug)) {
                            cur = b;
                            break;
                        }
                    }
                    if (cur == null) return;
                    android.content.Intent i = new android.content.Intent(act, ImportActivity.class);
                    i.putExtra("append", true);
                    i.putExtra("editionId", Textbook.currentEditionId(act));
                    i.putExtra("bookSlug", cur.slug);
                    i.putExtra("bookLabel", cur.label);
                    Edition e = Edition.byId(act, Textbook.currentEditionId(act));
                    i.putExtra("editionName", e == null ? "" : e.name);
                    act.startActivity(i);
                }
            });
            bookRow.addView(addUnit);
            Ui.margin(addUnit, 0, 0, 8, 0, act);
        }

        for (Textbook.Book b : books) {
            if (b.slug.equals(curSlug)) {
                showUnits(b);
                break;
            }
        }
    }

    /** 顶部版本切换 + 添加教材 */
    private void buildEditionChips() {
        editionRow.removeAllViews();
        final java.util.List<Edition> eds = Edition.all(act);
        String cur = Textbook.currentEditionId(act);
        for (final Edition e : eds) {
            boolean on = e.id.equals(cur);
            TextView chip = Ui.text(act, e.name, 13, on ? 0xFFFFFFFF : Ui.INK_SUB);
            chip.setBackground(on
                    ? Ui.ripple(Ui.bg(Ui.PRIMARY, 18, act), 0x33FFFFFF, act)
                    : Ui.ripple(Ui.bg(Ui.CARD, 18, act), 0x12000000, act));
            chip.setPadding(Ui.dp(act, 14), Ui.dp(act, 8), Ui.dp(act, 14), Ui.dp(act, 8));
            chip.setTypeface(Typeface.create("sans-serif-medium",
                    on ? Typeface.BOLD : Typeface.NORMAL));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (e.id.equals(cur)) return;
                    Textbook.setEdition(act, e.id);
                    act.refreshHeader();
                    reload();
                }
            });
            editionRow.addView(chip);
            Ui.margin(chip, 0, 0, 8, 0, act);
        }

    }

    private void showUnits(final Textbook.Book book) {
        listBox.removeAllViews();
        final Textbook.Book full = Textbook.load(act, book.slug);

        // 进度文字先按实际数据刷新，避免删空后还留着旧数字
        if (full != null) {
            int total = 0, done = 0;
            for (Textbook.Unit u : full.units) {
                total += u.words.size();
                if (Pref.getInt(Keys.done(book.slug, u.no), 0) > 0) done++;
            }
            String cur = Textbook.currentUnit(act) > 0
                    ? " · 正在学 Unit " + Textbook.currentUnit(act) : "";
            progressText.setText(full.units.size() + " 个单元 · " + total + " 个生词 · 已完成 "
                    + done + " 个" + cur);
        } else {
            progressText.setText("读取失败");
        }

        if (full == null || full.units.isEmpty()) {
            String why = "这一册还没有单元数据";
            if (book.file == null || book.file.isEmpty()) {
                why = "索引里缺文件路径，重新导入一次试试";
            } else if (book.file.startsWith("/") && !new java.io.File(book.file).exists()) {
                why = "教材文件不见了（" + book.file + "）";
            }
            listBox.addView(Ui.body(act, why));
            return;
        }
        final int curUnit = Textbook.currentUnit(act);
        for (final Textbook.Unit u : full.units) {
            boolean current = u.no == curUnit;
            int done = Pref.getInt(Keys.done(book.slug, u.no), 0);

            LinearLayout card = Ui.card(act);
            card.setPadding(Ui.dp(act, 14), Ui.dp(act, 13), Ui.dp(act, 12), Ui.dp(act, 13));
            card.setBackground(current
                    ? Ui.bgStroke(0xFFFFFFFF, Ui.PRIMARY, 18, act)
                    : Ui.bg(Ui.CARD, 18, act));

            LinearLayout top = Ui.row(act);
            TextView no = Ui.badge(act, String.valueOf(u.no),
                    current ? Ui.PRIMARY : Ui.PRIMARY_SOFT,
                    current ? 0xFFFFFFFF : Ui.PRIMARY, 32);
            top.addView(no);

            LinearLayout col = Ui.column(act);
            TextView t1 = Ui.text(act, u.title.isEmpty() ? "Unit " + u.no : u.title, 15, Ui.INK);
            t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            t1.setMaxLines(2);
            col.addView(t1);
            TextView t2 = Ui.text(act, u.words.size() + " 个生词", 11.5f, Ui.INK_FAINT);
            col.addView(t2);
            Ui.margin(t2, 0, 2, 0, 0, act);
            top.addView(col, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            Ui.margin(col, 10, 0, 6, 0, act);

            if (done > 0) {
                TextView badge = Ui.chip(act, "已读 " + done, Ui.GREEN_SOFT, Ui.GREEN);
                top.addView(badge);
            }
            top.addView(Ui.icon(act, R.drawable.ic_chevron, Ui.INK_FAINT, 18));
            card.addView(top, Ui.matchWrap());

            LinearLayout actions = Ui.row(act);
            TextView words = Ui.chip(act, "生词表", Ui.PRIMARY_SOFT, Ui.PRIMARY);
            words.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showWords(full, u);
                }
            });
            actions.addView(words);
            TextView study = Ui.chip(act, "背单词", Ui.CORAL_SOFT, Ui.CORAL);
            study.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    act.startActivity(new android.content.Intent(act, WordCardActivity.class)
                            .putExtra("slug", full.slug).putExtra("unit", u.no));
                }
            });
            actions.addView(study);
            Ui.margin(study, 8, 0, 0, 0, act);

            // 自己添加的教材可以删单元（内置教材不给删）
            if (!Edition.BUILTIN_ID.equals(Textbook.currentEditionId(act))) {
                TextView del = Ui.chip(act, "删除", Ui.DANGER_SOFT, Ui.DANGER);
                del.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmDeleteUnit(full, u);
                    }
                });
                actions.addView(del);
                Ui.margin(del, 8, 0, 0, 0, act);
            }
            card.addView(actions, Ui.matchWrap());
            Ui.margin(actions, 42, 10, 0, 0, act);

            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    // 进单元详情，所有操作和进度都在那儿
                    act.startActivity(new android.content.Intent(act, UnitActivity.class)
                            .putExtra("slug", full.slug).putExtra("unit", u.no));
                }
            });
            listBox.addView(card, Ui.matchWrap());
            Ui.margin(card, 0, 0, 0, 10, act);
        }
    }

    /** 长按册次：重命名 / 删除整册 */
    private void bookMenu(final Textbook.Book b) {
        new AlertDialog.Builder(act)
                .setTitle(b.label)
                .setItems(new String[]{"重命名册次", "删除这一册"},
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int which) {
                                if (which == 0) {
                                    renameBook(b);
                                } else {
                                    confirmDeleteBook(b);
                                }
                            }
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmDeleteBook(final Textbook.Book b) {
        new AlertDialog.Builder(act)
                .setTitle("删除整册？")
                .setMessage(b.label + "（" + b.unitCount + " 个单元·" + b.wordCount
                        + " 个词）删除后不可恢复。")
                .setPositiveButton("删除", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        if (Edition.deleteBook(act, Textbook.currentEditionId(act), b.slug)) {
                            Ui.toast(act, "已删除这一册");
                            Textbook.setCurrent(act, "");
                            reload();
                            act.refreshHeader();
                        } else {
                            Ui.toast(act, "删除失败");
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 长按册次改名 */
    private void renameBook(final Textbook.Book b) {
        final android.widget.EditText input = new android.widget.EditText(act);
        input.setText(b.label);
        input.setSelection(input.getText().length());
        input.setPadding(Ui.dp(act, 16), Ui.dp(act, 12), Ui.dp(act, 16), Ui.dp(act, 12));
        new AlertDialog.Builder(act)
                .setTitle("重命名册次")
                .setView(input)
                .setPositiveButton("保存", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        if (name.isEmpty()) return;
                        if (Edition.renameBook(act, Textbook.currentEditionId(act), b.slug, name)) {
                            Ui.toast(act, "已改名为「" + name + "」");
                            reload();
                            act.refreshHeader();
                        } else {
                            Ui.toast(act, "改名失败");
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 删除自己添加的单元 */
    private void confirmDeleteUnit(final Textbook.Book book, final Textbook.Unit u) {
        new AlertDialog.Builder(act)
                .setTitle("删除这个单元？")
                .setMessage(u.title + "（" + u.words.size() + " 个词）删除后不可恢复。")
                .setPositiveButton("删除", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        int left = Edition.deleteUnit(act, book, u.no);
                        if (left < 0) {
                            Ui.toast(act, "删除失败，内置教材不能删");
                            return;
                        }
                        if (left == 0) {
                            Ui.toast(act, "这一册已经空了");
                        } else {
                            Ui.toast(act, "已删除，还剩 " + left + " 个单元");
                        }
                        if (Textbook.currentUnit(act) == u.no) Textbook.setCurrentUnit(act, 1);
                        reload();
                        act.refreshHeader();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 这一单元的生词表弹窗 */
    private void showWords(Textbook.Book book, final Textbook.Unit u) {
        LinearLayout box = Ui.column(act);
        box.setPadding(Ui.dp(act, 18), Ui.dp(act, 14), Ui.dp(act, 18), Ui.dp(act, 14));
        if (u.words.isEmpty()) {
            box.addView(Ui.body(act, "这个单元还没有生词数据"));
        } else {
            for (Textbook.Word w : u.words) {
                LinearLayout r = Ui.row(act);
                r.setBackground(Ui.bg(0xFFF7F9FD, 12, act));
                r.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));
                TextView en = Ui.text(act, w.w, 14, Ui.INK);
                en.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                r.addView(en, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                TextView zh = Ui.text(act, w.zh, 12.5f, Ui.INK_SUB);
                zh.setGravity(Gravity.END);
                r.addView(zh);
                r.addView(Ui.icon(act, R.drawable.ic_speaker, Ui.PRIMARY, 16));
                Ui.margin(r.getChildAt(r.getChildCount() - 1), 8, 0, 0, 0, act);
                final String word = w.w;
                r.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Say.word(act, word);
                    }
                });
                box.addView(r, Ui.matchWrap());
                Ui.margin(r, 0, 0, 0, 6, act);
            }
        }
        ScrollView sv = new ScrollView(act);
        sv.addView(box, Ui.matchWrap());
        new AlertDialog.Builder(act)
                .setTitle("Unit " + u.no + " 生词表（" + u.words.size() + "）")
                .setView(sv)
                .setPositiveButton("背单词", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        act.startActivity(new android.content.Intent(act, WordCardActivity.class)
                                .putExtra("slug", book.slug).putExtra("unit", u.no));
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }
}
