package com.dsh.study;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 添加教材：填信息 → 拍照/选图 → 识别（后台）→ 校对 → 保存。
 * 识别跑在 ImportJob 里，转屏 / 页面重建都不中断。
 */
public class ImportActivity extends Activity {

    static final int REQ_PICK = 11;
    static final int REQ_CAMERA = 12;

    LinearLayout body;
    ScrollView scroll;

    String editionId = "", editionName = "", bookLabel = "", publisher = "上海教育出版社";
    boolean append = false;
    String appendSlug = "";
    int maxWords = Importer.DEFAULT_MAX_WORDS;

    /** 追加模式下已存在的单元 */
    final List<Textbook.Unit> existing = new ArrayList<>();

    EditText editionInput, bookInput, maxInput;
    TextView progress;
    Button recognizeBtn;
    LinearLayout jobBar;
    final List<TextView> statusViews = new ArrayList<>();
    boolean polling = false;
    int pollGen = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Ui.theme(this);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout header = Ui.row(this);
        header.setBackground(Ui.hero(this, 22, true));
        header.setPadding(Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 14));
        TextView back = Ui.text(this, "‹", 30, 0xFFFFFFFF);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        header.addView(back);
        TextView t = Ui.text(this, "添加教材", 17, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        header.addView(t);
        root.addView(header, Ui.matchWrap());

        scroll = new ScrollView(this);
        body = Ui.column(this);
        int p = Ui.dp(this, 16);
        body.setPadding(p, p, p, Ui.dp(this, 28));
        scroll.addView(body, Ui.matchWrap());
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);

        append = getIntent().getBooleanExtra("append", false);

        // 之前填过的教材信息（转屏/重建后恢复）
        ImportJob.State saved = ImportJob.get();
        if (saved != null && !saved.editionName.isEmpty()) {
            editionId = saved.editionId;
            editionName = saved.editionName;
            bookLabel = saved.bookLabel;
            if (append) loadExisting();
            route();
            return;
        }

        if (append) {
            editionId = getIntent().getStringExtra("editionId");
            editionName = getIntent().getStringExtra("editionName");
            appendSlug = getIntent().getStringExtra("bookSlug");
            bookLabel = getIntent().getStringExtra("bookLabel");
            loadExisting();
            if (ImportJob.get() != null) {
                ImportJob.State st = ImportJob.get();
                st.editionId = editionId;
                st.editionName = editionName;
                st.bookLabel = bookLabel;
                st.append = true;
                st.appendSlug = appendSlug;
            }
        }
        route();
    }

    /** 已有册次时：追加到某一册，还是新建一册 */
    private void askAppendOrNew(final Edition ed) {
        final List<String> labels = new ArrayList<>();
        for (Textbook.Book b : ed.books) labels.add(b.label + "（" + b.unitCount + " 单元）");
        labels.add("新建一册：" + bookLabel);

        new android.app.AlertDialog.Builder(this)
                .setTitle(editionName + " 下已有 " + ed.books.size() + " 册")
                .setItems(labels.toArray(new String[0]),
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int which) {
                                if (which < ed.books.size()) {
                                    Textbook.Book b = ed.books.get(which);
                                    append = true;
                                    appendSlug = b.slug;
                                    bookLabel = b.label;
                                    loadExisting();
                                    ImportJob.State st = ImportJob.get();
                                    if (st != null) {
                                        st.append = true;
                                        st.appendSlug = appendSlug;
                                        st.bookLabel = bookLabel;
                                    }
                                }
                                showImages();
                            }
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private void loadExisting() {
        existing.clear();
        if (appendSlug == null || appendSlug.isEmpty()) return;
        Textbook.Book b = Textbook.load(this, appendSlug);
        if (b != null) existing.addAll(b.units);
    }

    /** 有后台任务就接着看状态，否则从头开始 */
    private void route() {
        ImportJob.State st = ImportJob.get();
        if (st != null && st.running) {
            showImages();
            startPolling();
            return;
        }
        if (st != null && !st.units.isEmpty()) {
            showReview();
            return;
        }
        if (append) showImages();
        else showInfo();
    }

    // ------------------------------------------------------------ 第一步

    private void showInfo() {
        body.removeAllViews();
        body.addView(stepBar(1), Ui.matchWrap());
        Ui.margin(body.getChildAt(0), 0, 0, 0, 14, this);

        LinearLayout c = Ui.card(this);
        c.addView(Ui.h3(this, "这是什么教材？"), Ui.matchWrap());
        TextView d = Ui.body(this, "识别出来的单元和单词会归到这里，之后可以随时加单元。");
        c.addView(d, Ui.matchWrap());
        Ui.margin(d, 0, 6, 0, 12, this);

        c.addView(Ui.caption(this, "版本名"));
        editionInput = input("沪教版（2024）");
        c.addView(editionInput, Ui.matchWrap());
        Ui.margin(editionInput, 0, 6, 0, 12, this);

        c.addView(Ui.caption(this, "册名"));
        bookInput = input("一年级上册");
        c.addView(bookInput, Ui.matchWrap());
        Ui.margin(bookInput, 0, 6, 0, 12, this);

        c.addView(Ui.caption(this, "每个单元最多几个词"));
        maxInput = input(String.valueOf(Importer.DEFAULT_MAX_WORDS));
        maxInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        c.addView(maxInput, Ui.matchWrap());
        TextView mh = Ui.text(this, "识别后模型会按语义分组，并控制在这个数量内", 11, Ui.INK_FAINT);
        c.addView(mh, Ui.matchWrap());
        Ui.margin(mh, 0, 6, 0, 0, this);

        Button next = Ui.button(this, "下一步：添加照片", Ui.PRIMARY);
        c.addView(next, Ui.matchWrap());
        Ui.margin(next, 0, 18, 0, 0, this);
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editionName = editionInput.getText().toString().trim();
                bookLabel = bookInput.getText().toString().trim();
                if (editionName.isEmpty() || bookLabel.isEmpty()) {
                    Ui.toast(ImportActivity.this, "版本名和册名都要填");
                    return;
                }
                try {
                    maxWords = Integer.parseInt(maxInput.getText().toString().trim());
                } catch (Exception ignored) {
                    maxWords = Importer.DEFAULT_MAX_WORDS;
                }
                if (maxWords < 3) maxWords = 3;
                editionId = findOrCreateEdition(editionName);
                ImportJob.State st = ImportJob.get();
                if (st != null) {
                    st.editionId = editionId;
                    st.editionName = editionName;
                    st.bookLabel = bookLabel;
                }
                // 这个版本已经有册次了：问一下是追加还是新建，避免出现两个同名册
                Edition ed = Edition.byId(ImportActivity.this, editionId);
                if (ed != null && !ed.books.isEmpty()) {
                    askAppendOrNew(ed);
                } else {
                    showImages();
                }
            }
        });
        body.addView(c, Ui.matchWrap());
    }

    private EditText input(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(hint);
        e.setTextSize(15);
        e.setTextColor(Ui.INK);
        e.setHintTextColor(Ui.INK_FAINT);
        e.setBackground(Ui.bg(0xFFF4F6FB, 14, this));
        e.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        return e;
    }

    private String findOrCreateEdition(String name) {
        for (Edition e : Edition.all(this)) {
            if (e.name.equals(name)) return e.id;
        }
        return Edition.newId();
    }

    // ------------------------------------------------------------ 第二步

    private void showImages() {
        body.removeAllViews();
        body.addView(stepBar(2), Ui.matchWrap());
        Ui.margin(body.getChildAt(0), 0, 0, 0, 14, this);

        ImportJob.State st = ImportJob.get();
        final List<Uri> uris = st == null ? new ArrayList<Uri>() : st.uris;

        LinearLayout shot = Ui.cardRow(this);
        shot.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        TextView iconBox = Ui.text(this, "📷", 20, Ui.PRIMARY);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(Ui.bg(Ui.PRIMARY_SOFT, 14, this));
        shot.addView(iconBox, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));

        LinearLayout stCol = Ui.column(this);
        TextView stx = Ui.text(this, "拍一页课本", 15, Ui.INK);
        stx.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        stCol.addView(stx);
        TextView sd = Ui.text(this, "对准单词表，拍正、别反光", 11.5f, Ui.INK_FAINT);
        stCol.addView(sd);
        Ui.margin(sd, 0, 2, 0, 0, this);
        shot.addView(stCol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(stCol, 12, 0, 0, 0, this);
        shot.addView(Ui.icon(this, R.drawable.ic_chevron, Ui.INK_FAINT, 18));
        shot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ImportJob.running()) {
                    Ui.toast(ImportActivity.this, "正在识别，等会儿再加");
                    return;
                }
                if (uris.size() >= Importer.MAX_PAGES) {
                    Ui.toast(ImportActivity.this, "最多 " + Importer.MAX_PAGES + " 张");
                    return;
                }
                takePhoto();
            }
        });
        body.addView(shot, Ui.matchWrap());
        Ui.margin(shot, 0, 0, 0, 12, this);

        Button pick = Ui.buttonSoft(this, "从相册选（可多选）", Ui.PRIMARY);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ImportJob.running()) {
                    Ui.toast(ImportActivity.this, "正在识别，等会儿再加");
                    return;
                }
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(i, REQ_PICK);
            }
        });
        body.addView(pick, Ui.matchWrap());
        Ui.margin(pick, 0, 0, 0, 16, this);

        if (!uris.isEmpty()) {
            TextView lab = Ui.sectionLabel(this, "已加 " + uris.size() + " 张");
            body.addView(lab);
            Ui.margin(lab, 2, 0, 0, 8, this);

            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout thumbs = Ui.row(this);
            for (int i = 0; i < uris.size(); i++) {
                final int idx = i;
                android.widget.FrameLayout cell = new android.widget.FrameLayout(this);
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(Ui.bg(0xFFEDF0F6, 12, this));
                iv.setClipToOutline(true);
                iv.setImageBitmap(thumb(uris.get(i)));
                cell.addView(iv, new android.widget.FrameLayout.LayoutParams(
                        Ui.dp(this, 76), Ui.dp(this, 100)));
                TextView x = Ui.text(this, "×", 11, 0xFFFFFFFF);
                x.setGravity(Gravity.CENTER);
                x.setBackground(Ui.bg(0xCC000000, 10, this));
                android.widget.FrameLayout.LayoutParams xlp =
                        new android.widget.FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20));
                xlp.gravity = Gravity.TOP | Gravity.END;
                cell.addView(x, xlp);
                x.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (ImportJob.running()) {
                            Ui.toast(ImportActivity.this, "识别中不能删");
                            return;
                        }
                        ImportJob.removePage(idx);
                        showImages();
                    }
                });
                thumbs.addView(cell);
                Ui.margin(cell, 0, 0, 8, 0, this);
            }
            hs.addView(thumbs, Ui.matchWrap());
            body.addView(hs, Ui.matchWrap());
            Ui.margin(hs, 0, 0, 0, 8, this);
        }

        progress = Ui.text(this, st != null && st.running ? st.phase : "", 12, Ui.PRIMARY);
        body.addView(progress, Ui.matchWrap());
        Ui.margin(progress, 0, 4, 0, 0, this);

        // 状态卡：进度条 + 每张一行
        statusViews.clear();
        jobBar = null;
        if (st != null && !st.pageStatus.isEmpty()) {
            LinearLayout box = Ui.card(this);
            box.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));

            LinearLayout top = Ui.row(this);
            TextView lab = Ui.text(this, st.running ? "识别进度" : "识别结果", 12, Ui.INK_SUB);
            top.addView(lab, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            TextView cnt = Ui.text(this, st.done + "/" + st.total + " 张", 11, Ui.INK_FAINT);
            top.addView(cnt);
            box.addView(top, Ui.matchWrap());

            jobBar = Ui.progress(this, st.total == 0 ? 0 : st.done / (float) st.total,
                    Ui.PRIMARY, 6);
            box.addView(jobBar, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 6)));
            Ui.margin(jobBar, 0, 8, 0, 10, this);

            for (int i = 0; i < st.pageStatus.size(); i++) {
                LinearLayout row = Ui.row(this);
                TextView name = Ui.text(this, "第 " + (i + 1) + " 张", 12, Ui.INK_SUB);
                row.addView(name, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                TextView sv = Ui.text(this, st.pageStatus.get(i), 12,
                        i < st.pageColor.size() ? st.pageColor.get(i) : Ui.INK_FAINT);
                row.addView(sv);
                statusViews.add(sv);
                box.addView(row, Ui.matchWrap());
                Ui.margin(row, 0, 2, 0, 2, this);
            }
            body.addView(box, Ui.matchWrap());
            Ui.margin(box, 0, 8, 0, 12, this);
        }

        boolean running = ImportJob.running();
        recognizeBtn = Ui.button(this, running ? "识别中…"
                : uris.isEmpty() ? "先加一张照片" : "开始识别 " + uris.size() + " 张", Ui.PRIMARY);
        recognizeBtn.setEnabled(!running && !uris.isEmpty());
        body.addView(recognizeBtn, Ui.matchWrap());
        Ui.margin(recognizeBtn, 0, 12, 0, 0, this);
        recognizeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startRecognize();
            }
        });

        TextView tip = Ui.text(this, running
                ? "识别在后台跑，转屏或返回都不会中断"
                : "3 张以内一般 15–30 秒；识别期间可以返回", 11, Ui.INK_FAINT);
        body.addView(tip, Ui.matchWrap());
        Ui.margin(tip, 0, 10, 0, 0, this);

        if (running) startPolling();
    }

    private View stepBar(int active) {
        LinearLayout row = Ui.row(this);
        String[] names = {"1 信息", "2 照片", "3 校对"};
        for (int i = 0; i < names.length; i++) {
            boolean on = (i + 1) == active;
            boolean done = (i + 1) < active;
            TextView chip = Ui.chip(this, names[i],
                    on ? Ui.PRIMARY : done ? Ui.GREEN_SOFT : 0xFFF1F4FA,
                    on ? 0xFFFFFFFF : done ? Ui.GREEN : Ui.INK_FAINT);
            row.addView(chip);
            if (i < names.length - 1) {
                TextView arrow = Ui.text(this, "›", 14, Ui.INK_FAINT);
                row.addView(arrow);
                Ui.margin(arrow, 4, 0, 4, 0, this);
            }
        }
        return row;
    }

    // ------------------------------------------------------------ 拍照 / 选图

    private void takePhoto() {
        try {
            File dir = FileProvider.dir(this);
            File f = new File(dir, "shot-" + System.currentTimeMillis() + ".jpg");
            Uri uri = FileProvider.uriFor(this, f);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, uri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(i, REQ_CAMERA);
        } catch (Exception e) {
            Ui.toast(this, "相机打不开，用相册选图吧");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        if (req == REQ_CAMERA) {
            File dir = FileProvider.dir(this);
            File[] fs = dir.listFiles();
            if (fs != null && fs.length > 0) {
                File newest = fs[0];
                for (File f : fs) if (f.lastModified() > newest.lastModified()) newest = f;
                ImportJob.addUri(FileProvider.uriFor(this, newest));
            }
            showImages();
        } else if (req == REQ_PICK && data != null) {
            if (data.getClipData() != null) {
                int n = data.getClipData().getItemCount();
                for (int i = 0; i < n; i++) {
                    if (ImportJob.get() != null && ImportJob.get().uris.size() >= Importer.MAX_PAGES) break;
                    ImportJob.addUri(data.getClipData().getItemAt(i).getUri());
                }
            } else if (data.getData() != null) {
                ImportJob.addUri(data.getData());
            }
            showImages();
        }
    }

    private Bitmap thumb(Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(in, null, o);
            if (in != null) in.close();
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > 240) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            in = getContentResolver().openInputStream(uri);
            Bitmap bm = BitmapFactory.decodeStream(in, null, o2);
            if (in != null) in.close();
            return bm;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------ 识别（后台）

    private void startRecognize() {
        if (ImportJob.running()) return;
        if (ImportJob.get() == null || ImportJob.get().uris.isEmpty()) {
            Ui.toast(this, "先加一张照片");
            return;
        }
        if (!Api.hasKey()) {
            Ui.toast(this, "先在设置里填 API Key");
            return;
        }
        ImportJob.start(this, maxWords);
        showImages();
    }

    private void startPolling() {
        // 每次重新渲染都换一代，旧的轮询自动失效，避免多个循环同时刷界面
        final int gen = ++pollGen;
        polling = true;
        body.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (gen != pollGen) return;
                if (isFinishing() || isDestroyed()) {
                    polling = false;
                    return;
                }
                if (!isVisible()) {
                    polling = false;
                    return;
                }
                ImportJob.State st = ImportJob.get();
                if (st == null) {
                    polling = false;
                    return;
                }
                if (st.running) {
                    long sec = Math.max(1, (System.currentTimeMillis() - st.startedAt) / 1000);
                    if (progress != null) {
                        progress.setText(st.phase + "　" + st.done + "/" + st.total + " 张　已用 "
                                + sec + " 秒");
                    }
                    if (recognizeBtn != null) {
                        recognizeBtn.setText(st.phase.startsWith("按语义") ? "正在拆分单元…"
                                : "识别中…（" + st.done + "/" + st.total + "）");
                    }
                    if (jobBar != null) {
                        Ui.setProgress(jobBar, st.total == 0 ? 0 : st.done / (float) st.total);
                    }
                    for (int i = 0; i < statusViews.size() && i < st.pageStatus.size(); i++) {
                        statusViews.get(i).setText(st.pageStatus.get(i));
                        statusViews.get(i).setTextColor(st.pageColor.get(i));
                    }
                    body.postDelayed(this, 600);
                    return;
                }
                polling = false;
                if (st.units.isEmpty()) {
                    if (st.error != null && !st.error.isEmpty()) {
                        Ui.toast(ImportActivity.this, st.error);
                    }
                    showImages();
                } else {
                    showReview();
                }
            }
        }, 600);
    }

    private boolean isVisible() {
        return getWindow() != null && getWindow().getDecorView().isShown();
    }

    // ------------------------------------------------------------ 第三步：校对

    private void showReview() {
        body.removeAllViews();
        body.addView(stepBar(3), Ui.matchWrap());
        Ui.margin(body.getChildAt(0), 0, 0, 0, 14, this);

        final ImportJob.State st = ImportJob.get();
        final List<Textbook.Unit> units = st == null ? new ArrayList<Textbook.Unit>() : st.units;

        LinearLayout head = Ui.card(this);
        head.addView(Ui.h3(this, "校对识别结果"), Ui.matchWrap());
        TextView d = Ui.body(this, editionName + " · " + bookLabel + "　识别到 "
                + units.size() + " 个单元、" + Importer.countWords(units) + " 个词"
                + (st != null && st.costMs > 0 ? "，用时 " + (st.costMs / 1000) + " 秒" : ""));
        head.addView(d, Ui.matchWrap());
        Ui.margin(d, 0, 6, 0, 6, this);
        head.addView(Ui.text(this, "单元名和词条都能直接改；也可以对半拆分、并入上一个",
                11, Ui.INK_FAINT), Ui.matchWrap());
        body.addView(head, Ui.matchWrap());
        Ui.margin(head, 0, 0, 0, 12, this);

        for (final Textbook.Unit u : units) {
            LinearLayout c = Ui.card(this);

            final EditText title = input(u.title.isEmpty() ? "未分类单元" : u.title);
            title.setText(u.title);
            title.setTextSize(15);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            c.addView(title, Ui.matchWrap());
            Ui.margin(title, 0, 0, 0, 8, this);

            TextView meta = Ui.text(this, "Unit " + u.no + " · " + u.words.size() + " 个词",
                    11, Ui.INK_FAINT);
            c.addView(meta);
            Ui.margin(meta, 0, 0, 0, 8, this);

            for (int i = 0; i < u.words.size(); i++) {
                final Textbook.Word w = u.words.get(i);
                LinearLayout row = Ui.row(this);
                EditText ew = input("");
                ew.setText(w.w);
                ew.setTextSize(13.5f);
                ew.setBackground(Ui.bg(0xFFF7F9FD, 10, this));
                EditText ez = input("");
                ez.setText(w.zh);
                ez.setTextSize(13);
                ez.setBackground(Ui.bg(0xFFF7F9FD, 10, this));
                row.addView(ew, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f));
                row.addView(ez, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                Ui.margin(ez, 6, 0, 0, 0, this);
                TextView del = Ui.text(this, "×", 16, Ui.DANGER);
                del.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 2), 0);
                row.addView(del);

                final Runnable commit = new Runnable() {
                    @Override
                    public void run() {
                        w.w = ew.getText().toString().trim();
                        w.zh = ez.getText().toString().trim();
                    }
                };
                ew.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override
                    public void onFocusChange(View v, boolean has) {
                        if (!has) commit.run();
                    }
                });
                ez.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override
                    public void onFocusChange(View v, boolean has) {
                        if (!has) commit.run();
                    }
                });

                final int idx = i;
                del.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        u.words.remove(idx);
                        showReview();
                    }
                });
                c.addView(row, Ui.matchWrap());
                Ui.margin(row, 0, 0, 0, 6, this);
            }

            LinearLayout tools = Ui.row(this);
            TextView half = Ui.chip(this, "对半拆分", 0xFFF1F4FA, Ui.INK_SUB);
            half.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Importer.splitHalf(units, u);
                    showReview();
                }
            });
            tools.addView(half);
            final int pos = units.indexOf(u);
            if (pos > 0) {
                TextView merge = Ui.chip(this, "并入上一个", 0xFFF1F4FA, Ui.INK_SUB);
                merge.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Textbook.Unit prev = units.get(pos - 1);
                        prev.words.addAll(u.words);
                        units.remove(u);
                        for (int i = 0; i < units.size(); i++) units.get(i).no = i + 1;
                        showReview();
                    }
                });
                tools.addView(merge);
                Ui.margin(merge, 8, 0, 0, 0, this);
            }
            c.addView(tools, Ui.matchWrap());
            Ui.margin(tools, 0, 4, 0, 8, this);

            TextView addWord = Ui.text(this, "+ 添加一个词", 12, Ui.PRIMARY);
            addWord.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
            addWord.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Textbook.Word w = new Textbook.Word();
                    w.w = "";
                    w.zh = "";
                    u.words.add(w);
                    showReview();
                }
            });
            c.addView(addWord, Ui.matchWrap());

            body.addView(c, Ui.matchWrap());
            Ui.margin(c, 0, 0, 0, 12, this);
        }

        Button save = Ui.button(this, append ? "追加到这一册" : "保存到教材", Ui.PRIMARY);
        body.addView(save, Ui.matchWrap());
        Ui.margin(save, 0, 4, 0, 0, this);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save(units);
            }
        });
    }

    // ------------------------------------------------------------ 保存

    private void save(List<Textbook.Unit> units) {
        try {
            List<Textbook.Unit> all = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            if (append) {
                for (Textbook.Unit u : existing) {
                    Textbook.Unit copy = new Textbook.Unit();
                    copy.title = u.title;
                    for (Textbook.Word w : u.words) {
                        if (w.w.trim().isEmpty()) continue;
                        String k = w.w.toLowerCase();
                        if (seen.contains(k)) continue;
                        seen.add(k);
                        copy.words.add(w);
                    }
                    if (!copy.words.isEmpty()) all.add(copy);
                }
            }
            for (Textbook.Unit u : units) {
                Textbook.Unit copy = new Textbook.Unit();
                copy.title = u.title;
                for (Textbook.Word w : u.words) {
                    if (w.w.trim().isEmpty()) continue;
                    String k = w.w.toLowerCase();
                    if (seen.contains(k)) continue;
                    seen.add(k);
                    copy.words.add(w);
                }
                if (!copy.words.isEmpty()) all.add(copy);
            }
            if (all.isEmpty()) {
                Ui.toast(this, "没有可保存的单词");
                return;
            }
            for (int i = 0; i < all.size(); i++) {
                all.get(i).no = i + 1;
                if (all.get(i).title.isEmpty()) all.get(i).title = "Unit " + (i + 1);
            }

            String slug = append && !appendSlug.isEmpty()
                    ? appendSlug : editionId + "-" + System.currentTimeMillis() % 100000;
            File dir = new File(getFilesDir(), "editions/" + editionId);
            if (!dir.exists()) dir.mkdirs();
            File target = new File(dir, slug + ".json");

            JSONObject json = Importer.toBookJson(editionName + " " + bookLabel, bookLabel,
                    publisher, all);
            FileOutputStream fos = new FileOutputStream(target);
            fos.write(json.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();

            Textbook.Book meta = new Textbook.Book();
            meta.editionId = editionId;
            meta.slug = slug;
            meta.label = bookLabel;
            meta.title = editionName + " " + bookLabel;
            meta.file = target.getAbsolutePath();
            meta.unitCount = all.size();
            meta.wordCount = Importer.countWords(all);
            Edition.saveBook(this, editionId, editionName, meta);

            Textbook.setEdition(this, editionId);
            Textbook.setCurrent(this, slug);
            ImportJob.clear();
            Ui.toast(this, "已保存：" + all.size() + " 个单元、" + meta.wordCount + " 个词");
            finish();
        } catch (Exception e) {
            Ui.toast(this, "保存失败：" + e.getMessage());
        }
    }
}
