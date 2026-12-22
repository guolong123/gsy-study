package com.dsh.study;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;

/**
 * 拍照识题 → 生成同类型练习题。
 */
public class MathPhotoActivity extends Activity {

    static final int REQ_CAMERA = 701;
    static final int REQ_PICK = 702;

    final Handler h = new Handler(Looper.getMainLooper());

    LinearLayout body;
    TextView status;
    ImageView preview;
    byte[] jpeg;
    boolean polling;

    /** 当前显示第几题（0 起） */
    int page = 0;
    JSONObject result;
    JSONArray practices;
    TextView printBtn;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Keys.useSubject("math");
        Ui.theme(this);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(0xFFF9F7FA);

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
        TextView t = Ui.text(this, "拍照识题", 17, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(t);
        status = Ui.text(this, "拍一道题，出同类型的练习", 11, 0xB3FFFFFF);
        col.addView(status);
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        printBtn = Ui.text(this, "打印", 12.5f, 0xFFFFFFFF);
        printBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        printBtn.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 12, this), 0x33FFFFFF, this));
        printBtn.setVisibility(View.GONE);
        printBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doPrint();
            }
        });
        head.addView(printBtn);
        root.addView(head, Ui.matchWrap());

        ScrollView sv = new ScrollView(this);
        body = Ui.column(this);
        int p = Ui.dp(this, 14);
        body.setPadding(p, p, p, Ui.dp(this, 24));
        sv.addView(body, Ui.matchWrap());
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);

        String openId = getIntent().getStringExtra("id");
        if (openId != null && !openId.isEmpty()) {
            JSONObject saved = MathStore.get(this, openId);
            if (saved != null) {
                showResult(saved);
                return;
            }
        }
        showHome();
    }

    @Override
    protected void onResume() {
        super.onResume();
        MathJob.State st = MathJob.get();
        if (st != null && st.running) {
            showWorking(st);
            poll();
        } else if (st != null && st.result != null && !st.reported) {
            st.reported = true;
            showAndSave(st.result);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
    }

    // ------------------------------------------------------------ 首页

    private void showHome() {
        body.removeAllViews();

        LinearLayout tip = Ui.card(this);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 24));

        TextView icon = Ui.text(this, "📐", 34, Ui.INK);
        icon.setGravity(Gravity.CENTER);
        tip.addView(icon, Ui.matchWrap());

        TextView h1 = Ui.text(this, "拍下不会的题", 15, Ui.INK);
        h1.setGravity(Gravity.CENTER);
        h1.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tip.addView(h1, Ui.matchWrap());
        Ui.margin(h1, 0, Ui.dp(this, 8), 0, 0, this);

        TextView d = Ui.text(this, "AI 看图和题意，出 5 道同类型的题\n图形会自动画出来",
                12.5f, Ui.INK_FAINT);
        d.setGravity(Gravity.CENTER);
        d.setLineSpacing(Ui.dp(this, 3), 1f);
        tip.addView(d, Ui.matchWrap());
        Ui.margin(d, 0, Ui.dp(this, 6), 0, 0, this);

        body.addView(tip, Ui.matchWrap());
        Ui.margin(tip, 0, 0, 0, Ui.dp(this, 14), this);

        LinearLayout btns = Ui.row(this);
        TextView cam = Ui.button(this, "拍照", 0xFF5B3F8C);
        cam.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                takePhoto();
            }
        });
        btns.addView(cam, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));

        TextView gal = Ui.buttonSoft(this, "从相册选", 0xFF5B3F8C);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1);
        glp.leftMargin = Ui.dp(this, 10);
        gal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPhoto();
            }
        });
        btns.addView(gal, glp);
        body.addView(btns, Ui.matchWrap());
        Ui.margin(btns, 0, 0, 0, Ui.dp(this, 16), this);

        // 支持的题型说明
        LinearLayout help = Ui.card(this);
        TextView ht = Ui.text(this, "擅长这些题型", 12.5f, Ui.INK_FAINT);
        ht.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        help.addView(ht, Ui.matchWrap());
        String[] types = {"数方块 / 数砖块 / 数面积", "图形计数、周长面积",
                "找规律、应用题", "口算与竖式"};
        for (String s : types) {
            TextView line = Ui.text(this, "· " + s, 12, Ui.INK_SUB);
            help.addView(line, Ui.matchWrap());
            Ui.margin(line, 0, Ui.dp(this, 5), 0, 0, this);
        }
        body.addView(help, Ui.matchWrap());
    }

    // ------------------------------------------------------------ 拍照 / 选图

    private void takePhoto() {
        try {
            File dir = FileProvider.dir(this);
            File f = new File(dir, "math-" + System.currentTimeMillis() + ".jpg");
            Uri uri = FileProvider.uriFor(this, f);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, uri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(i, REQ_CAMERA);
        } catch (Exception e) {
            Ui.toast(this, "相机打不开，用相册选图吧");
        }
    }

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        startActivityForResult(i, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        Uri uri = null;
        if (req == REQ_CAMERA) {
            File dir = FileProvider.dir(this);
            File[] fs = dir.listFiles();
            if (fs != null && fs.length > 0) {
                File newest = fs[0];
                for (File f : fs) {
                    if (f.getName().startsWith("math-") && f.lastModified() > newest.lastModified()) {
                        newest = f;
                    }
                }
                uri = FileProvider.uriFor(this, newest);
            }
        } else if (req == REQ_PICK && data != null) {
            uri = data.getData();
        }
        if (uri == null) {
            Ui.toast(this, "没拿到图片");
            return;
        }
        try {
            jpeg = toJpeg(uri);
            showConfirm();
        } catch (Exception e) {
            Ui.toast(this, "图片打不开");
        }
    }

    private byte[] toJpeg(Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream in = getContentResolver().openInputStream(uri);
        BitmapFactory.decodeStream(in, null, o);
        if (in != null) in.close();

        int sample = 1;
        int max = Math.max(o.outWidth, o.outHeight);
        while (max / sample > 1280) sample *= 2;

        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        in = getContentResolver().openInputStream(uri);
        Bitmap bm = BitmapFactory.decodeStream(in, null, o2);
        if (in != null) in.close();
        if (bm == null) throw new Exception("图片打不开");

        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        bm.compress(Bitmap.CompressFormat.JPEG, 82, bo);
        return bo.toByteArray();
    }

    // ------------------------------------------------------------ 确认 -> 开始

    private void showConfirm() {
        body.removeAllViews();

        LinearLayout card = Ui.card(this);
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setAdjustViewBounds(true);
        preview.setBackgroundColor(0xFFF2F3F7);
        Bitmap bm = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (bm != null) preview.setImageBitmap(bm);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 260));
        card.addView(preview, plp);

        TextView q = Ui.text(this, "题目拍清楚了吗？", 13, Ui.INK_SUB);
        q.setGravity(Gravity.CENTER);
        card.addView(q, Ui.matchWrap());
        Ui.margin(q, 0, Ui.dp(this, 10), 0, 0, this);
        body.addView(card, Ui.matchWrap());
        Ui.margin(card, 0, 0, 0, Ui.dp(this, 14), this);

        LinearLayout btns = Ui.row(this);
        TextView go = Ui.button(this, "识别并出题", 0xFF5B3F8C);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startJob();
            }
        });
        btns.addView(go, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1.4f));

        TextView again = Ui.buttonSoft(this, "重拍", 0xFF5B3F8C);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1);
        alp.leftMargin = Ui.dp(this, 10);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHome();
            }
        });
        btns.addView(again, alp);
        body.addView(btns, Ui.matchWrap());
    }

    private void startJob() {
        if (!Api.hasKey()) {
            Ui.toast(this, "先在设置里填 API Key");
            return;
        }
        if (jpeg == null) {
            Ui.toast(this, "先拍一张题");
            return;
        }
        MathJob.clear();
        MathJob.start(this, jpeg, 5);
        MathJob.State st = MathJob.get();
        if (st != null) {
            showWorking(st);
            poll();
        }
    }

    // ------------------------------------------------------------ 生成中

    private void showWorking(MathJob.State st) {
        body.removeAllViews();
        status.setText(st.phase);

        LinearLayout card = Ui.card(this);
        card.setGravity(Gravity.CENTER);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 26), Ui.dp(this, 20), Ui.dp(this, 24));

        android.widget.ProgressBar pb = new android.widget.ProgressBar(this);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFF5B3F8C));
        card.addView(pb, new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));

        TextView t = Ui.text(this, st.phase, 14, 0xFF5B3F8C);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        card.addView(t, Ui.matchWrap());
        Ui.margin(t, 0, Ui.dp(this, 12), 0, 0, this);

        TextView sub = Ui.text(this, st.count > 0 ? ("已出 " + st.count + " / " + st.want + " 道")
                : "AI 正在看图…", 11.5f, Ui.INK_FAINT);
        sub.setGravity(Gravity.CENTER);
        card.addView(sub, Ui.matchWrap());
        Ui.margin(sub, 0, Ui.dp(this, 4), 0, 0, this);

        java.util.List<String> logs;
        synchronized (st.logs) {
            logs = new java.util.ArrayList<>(st.logs);
        }
        if (!logs.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = Math.max(0, logs.size() - 8); i < logs.size(); i++) {
                sb.append(logs.get(i)).append('\n');
            }
            TextView lv = Ui.text(this, sb.toString().trim(), 10, 0xFF8A94A6);
            lv.setTypeface(Typeface.MONOSPACE);
            lv.setBackground(Ui.bg(0xFFF7F9FD, 10, this));
            lv.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
            card.addView(lv, Ui.matchWrap());
            Ui.margin(lv, 0, Ui.dp(this, 12), 0, 0, this);
        }
        body.addView(card, Ui.matchWrap());
    }

    private void poll() {
        if (polling) return;
        polling = true;
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) {
                    polling = false;
                    return;
                }
                MathJob.State st = MathJob.get();
                if (st == null) {
                    polling = false;
                    showHome();
                    return;
                }
                if (st.running) {
                    showWorking(st);
                    h.postDelayed(this, 700);
                    return;
                }
                polling = false;
                st.reported = true;
                if (!st.error.isEmpty()) {
                    status.setText("没成");
                    showError(st.error);
                } else if (st.result != null) {
                    showAndSave(st.result);
                } else {
                    showHome();
                }
            }
        }, 600);
    }

    private void showError(String msg) {
        body.removeAllViews();
        LinearLayout card = Ui.card(this);
        card.setGravity(Gravity.CENTER);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 26), Ui.dp(this, 20), Ui.dp(this, 24));

        TextView t = Ui.text(this, "没出成题", 15, Ui.DANGER);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        card.addView(t, Ui.matchWrap());

        TextView d = Ui.text(this, msg, 12, Ui.INK_SUB);
        d.setGravity(Gravity.CENTER);
        d.setLineSpacing(Ui.dp(this, 3), 1f);
        card.addView(d, Ui.matchWrap());
        Ui.margin(d, 0, Ui.dp(this, 10), 0, 0, this);

        TextView again = Ui.buttonSoft(this, "重新拍", 0xFF5B3F8C);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHome();
            }
        });
        card.addView(again, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 46)));
        Ui.margin(again, 0, Ui.dp(this, 16), 0, 0, this);

        body.addView(card, Ui.matchWrap());
    }

    // ------------------------------------------------------------ 结果

    /** 生成完成后自动存一份，下次能直接打开 */
    private void showAndSave(JSONObject r) {
        if (r.optString("id", "").isEmpty()) {
            try {
                MathStore.save(this, r);
            } catch (Exception ignored) {
            }
        }
        showResult(r);
    }

    private void showResult(JSONObject result) {
        this.result = result;
        this.practices = result.optJSONArray("practices");
        this.page = 0;
        status.setText(result.optString("kindName", "同类题"));
        if (printBtn != null) printBtn.setVisibility(View.VISIBLE);
        showPage(0);
    }

    /** 显示第 idx 题（一页一题） */
    private void showPage(int idx) {
        if (practices == null || practices.length() == 0) return;
        page = Math.max(0, Math.min(idx, practices.length() - 1));

        body.removeAllViews();

        // 顶部进度
        LinearLayout top = Ui.row(this);
        TextView title = Ui.text(this, result.optString("kindName", "同类题"),
                14, Ui.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        top.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView counter = Ui.text(this, (page + 1) + " / " + practices.length(),
                12, 0xFF8E6BC7);
        counter.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        counter.setBackground(Ui.bg(0xFFF0EDF9, 10, this));
        counter.setPadding(Ui.dp(this, 9), Ui.dp(this, 3), Ui.dp(this, 9), Ui.dp(this, 3));
        top.addView(counter);
        body.addView(top, Ui.matchWrap());
        Ui.margin(top, Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 12), this);

        // 题目
        JSONObject it = practices.optJSONObject(page);
        if (it != null) {
            body.addView(practiceCard(page, it), Ui.matchWrap());
        }

        // 翻页
        LinearLayout nav = Ui.row(this);
        boolean hasPrev = page > 0;
        boolean hasNext = page < practices.length() - 1;

        TextView prev = Ui.buttonSoft(this, "‹ 上一题", 0xFF5B3F8C);
        prev.setAlpha(hasPrev ? 1f : 0.35f);
        prev.setEnabled(hasPrev);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPage(page - 1);
            }
        });
        nav.addView(prev, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1));

        TextView next = Ui.button(this, hasNext ? "下一题 ›" : "做完了", 0xFF5B3F8C);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1);
        nlp.leftMargin = Ui.dp(this, 10);
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (page < practices.length() - 1) {
                    showPage(page + 1);
                } else {
                    MathJob.clear();
                    showHome();
                }
            }
        });
        nav.addView(next, nlp);
        body.addView(nav, Ui.matchWrap());
        Ui.margin(nav, 0, Ui.dp(this, 16), 0, 0, this);

        // 底部提示
        TextView tip = Ui.text(this, "共 " + practices.length()
                + " 题，左右翻着做", 10.5f, Ui.INK_FAINT);
        tip.setGravity(Gravity.CENTER);
        body.addView(tip, Ui.matchWrap());
        Ui.margin(tip, 0, Ui.dp(this, 10), 0, 0, this);
    }

    /** 弹出输入框，让用户说哪里要改 */
    private void askFeedback(final int idx) {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint("比如：小兔子要有斜线；数字改成 5；图太小了");
        input.setTextSize(14);
        input.setTextColor(Ui.INK);
        input.setHintTextColor(Ui.INK_FAINT);
        input.setBackground(Ui.bg(0xFFF4F6FB, 12, this));
        input.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout wrap = Ui.column(this);
        int p = Ui.dp(this, 18);
        wrap.setPadding(p, Ui.dp(this, 10), p, 0);
        wrap.addView(input, Ui.matchWrap());

        new android.app.AlertDialog.Builder(this)
                .setTitle("改第 " + (idx + 1) + " 题")
                .setView(wrap)
                .setPositiveButton("重新生成", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String fb = input.getText().toString().trim();
                        if (fb.isEmpty()) fb = "和原题更像一些";
                        regenerate(idx, fb);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 只重新生成这一题 */
    private void regenerate(final int idx, final String feedback) {
        if (result == null) return;
        final android.app.Dialog dlg = Ui.loading(this, "正在改这题", "按你的要求重写");
        dlg.show();
        final JSONObject snapshot = result;

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject fresh = MathJob.regenerateOne(
                            MathPhotoActivity.this, snapshot, idx, feedback);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            dlg.dismiss();
                            try {
                                JSONArray ps = result.optJSONArray("practices");
                                if (ps != null && idx >= 0 && idx < ps.length()) {
                                    // 保留原来的题号位置
                                    ps.put(idx, fresh);
                                }
                                MathStore.update(MathPhotoActivity.this, result);
                                showPage(idx);
                                Ui.toast(MathPhotoActivity.this, "改好了");
                            } catch (Exception e) {
                                Ui.toast(MathPhotoActivity.this, "保存失败");
                            }
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            dlg.dismiss();
                            String m = String.valueOf(e.getMessage());
                            if (m.length() > 60) m = m.substring(0, 60) + "…";
                            Ui.toast(MathPhotoActivity.this, "没改成：" + m);
                        }
                    });
                }
            }
        }).start();
    }

    private void doPrint() {
        if (result == null) {
            Ui.toast(this, "还没有题目");
            return;
        }
        try {
            Print.print(this, Print.mathPaper(result));
        } catch (Exception e) {
            Ui.toast(this, "打印失败：" + e.getMessage());
        }
    }

    private View practiceCard(final int idx, JSONObject it) {
        LinearLayout card = Ui.card(this);

        TextView no = Ui.text(this, "第 " + (idx + 1) + " 题", 11, 0xFF8E6BC7);
        no.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        card.addView(no, Ui.matchWrap());

        TextView stem = Ui.text(this, it.optString("stem", ""), 14.5f, Ui.INK);
        stem.setLineSpacing(Ui.dp(this, 5), 1f);
        card.addView(stem, Ui.matchWrap());
        Ui.margin(stem, 0, Ui.dp(this, 8), 0, 0, this);

        // 图形（看答案时切成涂色视图）
        final FigureView[] fvRef = new FigureView[1];
        JSONObject fig = it.optJSONObject("figure");

        if (fig != null && "group".equals(fig.optString("type", ""))) {
            // 并排对比：小狗 vs 小猫
            JSONArray kids = fig.optJSONArray("children");
            JSONArray names = fig.optJSONArray("labels");
            LinearLayout row = Ui.row(this);
            for (int k = 0; kids != null && k < kids.length(); k++) {
                JSONObject child = kids.optJSONObject(k);
                if (child == null) continue;
                LinearLayout cell = Ui.column(this);
                FigureView cv = new FigureView(this);
                cv.setFigure(child);
                cell.addView(cv, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 200)));
                if (names != null && k < names.length()) {
                    TextView nl = Ui.text(this, names.optString(k, ""), 11, Ui.INK_SUB);
                    nl.setGravity(Gravity.CENTER);
                    cell.addView(nl, Ui.matchWrap());
                }
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                if (k > 0) clp.leftMargin = Ui.dp(this, 8);
                row.addView(cell, clp);
            }
            card.addView(row, Ui.matchWrap());
            Ui.margin(row, 0, Ui.dp(this, 8), 0, 0, this);
            fvRef[0] = null;
        } else if (fig != null) {
            FigureView fv = new FigureView(this);
            fvRef[0] = fv;
            fv.setFigure(fig);
            card.addView(fv, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 240)));

            boolean isCube = "cube".equals(fig.optString("type", ""))
                    || "isometric".equals(fig.optString("type", ""));
            if (isCube) {
                // 拖动提示 + 拆开按钮
                LinearLayout tools = Ui.row(this);
                TextView hint = Ui.text(this, "👆 拖动可以转着看", 10.5f, Ui.INK_FAINT);
                tools.addView(hint, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));

                final TextView split = Ui.text(this, "拆开看", 11.5f, 0xFF5B3F8C);
                split.setPadding(Ui.dp(this, 10), Ui.dp(this, 6),
                        Ui.dp(this, 10), Ui.dp(this, 6));
                split.setBackground(Ui.ripple(Ui.bg(0xFFF0EDF9, 10, this), 0x22000000, this));
                final FigureView target = fv;
                split.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        boolean nowExploded = !target.isExploded();
                        target.setExploded(nowExploded);
                        ((TextView) v).setText(nowExploded ? "合起来" : "拆开看");
                    }
                });
                tools.addView(split);
                card.addView(tools, Ui.matchWrap());
                Ui.margin(tools, 0, Ui.dp(this, 6), 0, 0, this);
            } else {
                Ui.margin(fv, 0, Ui.dp(this, 8), 0, 0, this);
            }
        }

        // 答案解析（默认收起）
        final LinearLayout ansBox = Ui.column(this);
        ansBox.setVisibility(View.GONE);

        TextView answer = Ui.text(this, "答案：" + it.optString("answer", ""),
                13, Ui.GREEN);
        answer.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        ansBox.addView(answer, Ui.matchWrap());

        String sol = it.optString("solution", "");
        if (!sol.isEmpty()) {
            TextView sv = Ui.text(this, sol, 12, Ui.INK_SUB);
            sv.setLineSpacing(Ui.dp(this, 3), 1f);
            ansBox.addView(sv, Ui.matchWrap());
            Ui.margin(sv, 0, Ui.dp(this, 6), 0, 0, this);
        }
        ansBox.setBackground(Ui.bg(0xFFF4FBF5, 12, this));
        ansBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        card.addView(ansBox, Ui.matchWrap());
        Ui.margin(ansBox, 0, Ui.dp(this, 10), 0, 0, this);

        boolean canPaint = fig != null
                && !fig.optString("paint", "").isEmpty();
        TextView toggle = Ui.text(this, canPaint ? "看答案（图形会涂色）" : "看答案和思路",
                12, 0xFF5B3F8C);
        toggle.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        toggle.setBackground(Ui.ripple(Ui.bg(0xFFF0EDF9, 10, this), 0x22000000, this));
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean show = ansBox.getVisibility() != View.VISIBLE;
                ansBox.setVisibility(show ? View.VISIBLE : View.GONE);
                if (fvRef[0] != null) fvRef[0].setPainted(show);
                ((TextView) v).setText(show ? "收起" : "看答案和思路");
            }
        });
        // 「看答案」和「改这题」并排
        LinearLayout acts = Ui.row(this);

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        acts.addView(toggle, tlp);

        TextView edit = Ui.text(this, "✏️ 改这题", 12, 0xFF8E6BC7);
        edit.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        edit.setBackground(Ui.ripple(Ui.bg(0xFFF6F2FC, 10, this), 0x22000000, this));
        edit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askFeedback(idx);
            }
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        elp.leftMargin = Ui.dp(this, 8);
        acts.addView(edit, elp);

        card.addView(acts, Ui.matchWrap());

        return card;
    }
}
