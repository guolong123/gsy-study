package com.dsh.study;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 古诗文阅读页：拼音、朗读、背诵（遮字）、译文、注释、背景图。
 */
public class PoemActivity extends Activity {

    JSONObject text;
    LinearLayout body;
    ScrollView scroll;
    TextView readBtn, reciteBtn, pinyinBtn;

    boolean showPinyin = true;
    boolean reciting = false;
    boolean recording = false;
    android.media.MediaRecorder recorder;
    java.io.File recFile;
    TextView reciteRecBtn;
    android.widget.ProgressBar recBusy;
    final java.util.Set<Integer> revealed = new java.util.HashSet<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        Keys.useSubject("chinese");
        Ui.theme(this);

        String id = getIntent().getStringExtra("id");
        text = Chinese.load(this, id);
        if (text == null) {
            Ui.toast(this, "内容不见了");
            finish();
            return;
        }

        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(0xFFF7F5F0);

        // 背景图：铺满、不随内容滚动
        Bitmap bgBm = loadBackground();
        if (bgBm != null) {
            ImageView bg = new ImageView(this);
            bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            bg.setImageBitmap(bgBm);
            root.addView(bg, new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
            // 压一层浅色蒙版，保证文字可读
            View scrim = new View(this);
            scrim.setBackgroundColor(0x0DFDFCF8);
            root.addView(scrim, new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        }

        LinearLayout content = Ui.column(this);

        // 顶栏
        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.hero(this, 22, true));
        head.setPadding(Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16));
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
        TextView t = Ui.text(this, text.optString("title", ""), 17, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("serif", Typeface.BOLD));
        col.addView(t);
        String meta = (text.optString("dynasty") + " · " + text.optString("author")).trim();
        if (!meta.equals("·")) col.addView(Ui.text(this, meta, 11, 0xB3FFFFFF));
        head.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView printBtn = Ui.text(this, "打印", 12, 0xCCFFFFFF);
        printBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        printBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Print.print(PoemActivity.this, Print.poem(text));
                } catch (Exception e) {
                    Ui.toast(PoemActivity.this, "打印失败：" + e.getMessage());
                }
            }
        });
        head.addView(printBtn);

        TextView del = Ui.text(this, "删", 12, 0xCCFFFFFF);
        del.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new android.app.AlertDialog.Builder(PoemActivity.this)
                        .setTitle("删除这篇？")
                        .setPositiveButton("删除", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                Chinese.delete(PoemActivity.this, text.optString("id"));
                                finish();
                            }
                        })
                        .setNegativeButton("取消", null)
                        .show();
            }
        });
        head.addView(del);
        content.addView(head, Ui.matchWrap());

        scroll = new ScrollView(this);
        body = Ui.column(this);
        int p = Ui.dp(this, 16);
        body.setPadding(p, p, p, Ui.dp(this, 28));
        scroll.addView(body, Ui.matchWrap());
        content.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // 底部操作
        LinearLayout bottom = Ui.row(this);
        bottom.setBackgroundColor(0xFFFFFFFF);
        bottom.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 14));
        bottom.setElevation(Ui.dp(this, 12));

        readBtn = pill("🔊 朗读", Ui.PRIMARY);
        readBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Say.word(PoemActivity.this, Chinese.plainText(text));
            }
        });
        bottom.addView(readBtn, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1));

        reciteBtn = pill("📖 背诵", 0xFF8A6D3B);
        reciteBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                reciting = !reciting;
                revealed.clear();
                render();
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1);
        rp.leftMargin = Ui.dp(this, 8);
        bottom.addView(reciteBtn, rp);

        reciteRecBtn = pill("🎤 录音背诵", 0xFF8A6D3B);
        reciteRecBtn.setVisibility(View.GONE);
        reciteRecBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (recording) stopRecite();
                else startRecite();
            }
        });
        LinearLayout.LayoutParams rrp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1);
        rrp.leftMargin = Ui.dp(this, 8);
        bottom.addView(reciteRecBtn, rrp);

        pinyinBtn = pill("拼音", 0xFF8A6D3B);
        pinyinBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPinyin = !showPinyin;
                render();
            }
        });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1);
        pp.leftMargin = Ui.dp(this, 8);
        bottom.addView(pinyinBtn, pp);

        content.addView(bottom, Ui.matchWrap());

        root.addView(content, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        render();
    }

    // ------------------------------------------------------------ 背诵录音

    private void startRecite() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 501);
            return;
        }
        try {
            Media.stop();
            recFile = Media.newRecFile(this, "recite");
            recorder = new android.media.MediaRecorder();
            recorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setOutputFile(recFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            recording = true;
            render();
        } catch (Exception e) {
            Ui.toast(this, "录音打不开");
        }
    }

    private void stopRecite() {
        try {
            if (recorder != null) {
                recorder.stop();
                recorder.release();
            }
        } catch (Exception ignored) {
        }
        recorder = null;
        recording = false;
        render();
        scoreRecite();
    }

    private void scoreRecite() {
        final String ref = Chinese.plainText(text);
        if (ref.isEmpty() || recFile == null) return;
        final android.app.Dialog dlg = Ui.loading(this, "正在听你背…", "识别和比对大概几秒");
        dlg.show();

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] audio = java.nio.file.Files.readAllBytes(recFile.toPath());
                    JSONObject asr = Api.asr(audio, "zh");
                    final Score.Result r = Score.objective(ref, asr, true);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            dlg.dismiss();
                            showReciteResult(r);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            dlg.dismiss();
                            Ui.toast(PoemActivity.this, "没听清，再试一次");
                        }
                    });
                }
            }
        }).start();
    }

    private void showReciteResult(Score.Result r) {
        int acc = r.accuracy;
        boolean pass = acc >= 60;
        String tip = pass
                ? (acc >= 90 ? "背得几乎一字不差！" : acc >= 75 ? "很熟，个别字再稳一点" : "过了，再顺两遍更牢")
                : "还差点，看着提示再背一遍";

        if (pass) {
            // 记下这一篇背过了，列表里会显示「已背」
            try {
                text.put("recited", true);
                text.put("recitedAt", System.currentTimeMillis());
                Chinese.save(this, text);
            } catch (Exception ignored) {
            }
            int gained = Points.add(this, "chinese", "recite:" + text.optString("id"),
                    1, "背诵《" + text.optString("title") + "》");
            if (gained >= 0) tip += "\n\n今日积分 +1（累计 " + gained + " 分）";
        }

        new android.app.AlertDialog.Builder(this)
                .setTitle(acc + " 分")
                .setMessage(tip + "\n\n你背的是：" + r.heardText)
                .setPositiveButton("知道了", null)
                .setNeutralButton("再背一次", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        startRecite();
                    }
                })
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        super.onRequestPermissionsResult(req, p, g);
        if (req == 501 && g.length > 0
                && g[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startRecite();
        }
    }

    /** 读背景图（没有就返回 null） */
    private Bitmap loadBackground() {
        try {
            JSONObject bg = text.optJSONObject("background");
            String path = bg == null ? "" : bg.optString("image", "");
            if (path.isEmpty()) return null;
            Bitmap bm = BitmapFactory.decodeFile(path);
            if (bm == null) return null;
            // 铺满屏幕，避免大图占内存
            int w = getResources().getDisplayMetrics().widthPixels;
            float ratio = w / (float) bm.getWidth();
            int h = (int) (bm.getHeight() * ratio);
            return Bitmap.createScaledBitmap(bm, w, Math.max(h, 1), true);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (recorder != null) {
                recorder.stop();
                recorder.release();
            }
        } catch (Exception ignored) {
        }
        recorder = null;
        Media.stop();
    }

    private TextView pill(String label, int color) {
        TextView t = Ui.text(this, label, 13, color);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.ripple(Ui.bg(0xFFF5F2EA, 20, this), 0x22000000, this));
        return t;
    }

    private void render() {
        body.removeAllViews();
        reciteBtn.setText(reciting ? "显示全文" : "📖 背诵");
        if (reciteRecBtn != null) {
            reciteRecBtn.setVisibility(reciting ? View.VISIBLE : View.GONE);
            reciteRecBtn.setText(recording ? "⏹ 停止" : "🎤 录音背诵");
            reciteRecBtn.setTextColor(recording ? Ui.CORAL : 0xFF8A6D3B);
        }
        pinyinBtn.setText(showPinyin ? "隐藏拼音" : "显示拼音");
        pinyinBtn.setTextColor(showPinyin ? 0xFF8A6D3B : Ui.INK_FAINT);

        // 正文
        LinearLayout paper = Ui.column(this);
        paper.setBackground(Ui.bg(0xD9FFFFFF, 16, this));
        paper.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));

        // 正文区也显示题目和作者，像书页一样
        TextView titleView = Ui.text(this, text.optString("title", ""), 24, 0xFF2B2118);
        titleView.setTypeface(Typeface.create("serif", Typeface.BOLD));
        titleView.setGravity(Gravity.CENTER);
        titleView.setLetterSpacing(0.08f);
        paper.addView(titleView, Ui.matchWrap());

        String meta2 = (text.optString("dynasty") + " · " + text.optString("author")).trim();
        if (!meta2.equals("·") && !meta2.isEmpty()) {
            TextView mv = Ui.text(this, meta2, 12.5f, 0xFF8A7A60);
            mv.setGravity(Gravity.CENTER);
            paper.addView(mv, Ui.matchWrap());
            Ui.margin(mv, 0, Ui.dp(this, 4), 0, 0, this);
        }

        View gap = new View(this);
        paper.addView(gap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 14)));

        JSONArray lines = text.optJSONArray("lines");
        String type = text.optString("type", "poem");
        boolean prose = "prose".equals(type) || "text".equals(type);

        if (prose) {
            // 古文：逐句注音，句间紧凑，段落之间留空
            for (int i = 0; lines != null && i < lines.length(); i++) {
                JSONObject l = lines.optJSONObject(i);
                if (l == null) continue;
                boolean newPara = l.optBoolean("para", false);
                if (newPara && i > 0) {
                    View paraGap = new View(this);
                    paper.addView(paraGap, new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 10)));
                }
                paper.addView(lineView(i, l, true), Ui.matchWrap());
                Ui.margin(paper.getChildAt(paper.getChildCount() - 1),
                        0, 0, 0, Ui.dp(this, 4), this);
            }
                } else {
            for (int i = 0; lines != null && i < lines.length(); i++) {
                JSONObject l = lines.optJSONObject(i);
                if (l == null) continue;
                paper.addView(lineView(i, l), Ui.matchWrap());
                Ui.margin(paper.getChildAt(paper.getChildCount() - 1),
                        0, 0, 0, Ui.dp(this, 6), this);
            }
        }
        body.addView(paper, Ui.matchWrap());
        Ui.margin(paper, 0, 0, 0, Ui.dp(this, 8), this);

        // 背诵提示
        if (reciting) {
            LinearLayout tip = Ui.card(this);
            tip.setBackground(Ui.bg(0xE8FFF8E8, 14, this));
            TextView tt = Ui.text(this, "点每一行可以单独显示。全部想起来了，再点「显示全文」对照。",
                    11.5f, 0xFF8A6D3B);
            tt.setLineSpacing(Ui.dp(this, 2), 1f);
            tip.addView(tt, Ui.matchWrap());
            body.addView(tip, Ui.matchWrap());
            Ui.margin(tip, 0, 0, 0, Ui.dp(this, 8), this);
        }

        // 创作背景
        String ctx = text.optString("context", "");
        if (!ctx.isEmpty()) {
            LinearLayout cc = Ui.card(this);
            cc.setBackground(Ui.bg(0xD9FBF7EE, 20, this));
            LinearLayout hd = Ui.row(this);
            TextView icon = Ui.text(this, "🕯", 13, 0xFF9A7B4F);
            hd.addView(icon);
            TextView ht = Ui.text(this, "创作背景", 12.5f, 0xFF9A7B4F);
            ht.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            hd.addView(ht);
            Ui.margin(ht, 6, 0, 0, 0, this);
            cc.addView(hd, Ui.matchWrap());
            Ui.margin(hd, 0, 0, 0, Ui.dp(this, 8), this);

            TextView cv = Ui.text(this, ctx, 13.5f, 0xFF5A4A35);
            cv.setLineSpacing(Ui.dp(this, 4), 1f);
            cc.addView(cv, Ui.matchWrap());
            body.addView(cc, Ui.matchWrap());
            Ui.margin(cc, 0, 0, 0, Ui.dp(this, 8), this);
        }

        // 译文
        String tr = text.optString("translation", "");
        if (!tr.isEmpty()) {
            body.addView(section("译文", tr), Ui.matchWrap());
            Ui.margin(body.getChildAt(body.getChildCount() - 1),
                    0, 0, 0, Ui.dp(this, 8), this);
        }

        // 注释
        JSONArray notes = text.optJSONArray("notes");
        if (notes != null && notes.length() > 0) {
            LinearLayout card = Ui.card(this);
            card.setBackground(Ui.bg(0xD9FFFFFF, 20, this));
            card.addView(Ui.text(this, "注释", 12.5f, Ui.INK_FAINT), Ui.matchWrap());
            Ui.margin(card.getChildAt(0), 0, 0, 0, Ui.dp(this, 8), this);
            for (int i = 0; i < notes.length(); i++) {
                JSONObject n = notes.optJSONObject(i);
                if (n == null) continue;
                LinearLayout row = Ui.row(this);
                TextView w = Ui.text(this, n.optString("word", ""), 14, Ui.INK);
                w.setTypeface(Typeface.create("serif", Typeface.BOLD));
                row.addView(w, new LinearLayout.LayoutParams(
                        Ui.dp(this, 64), LinearLayout.LayoutParams.WRAP_CONTENT));
                TextView m = Ui.text(this, n.optString("meaning", ""), 13, Ui.INK_SUB);
                row.addView(m, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                card.addView(row, Ui.matchWrap());
                Ui.margin(row, 0, Ui.dp(this, 6), 0, 0, this);
            }
            body.addView(card, Ui.matchWrap());
        }
    }

    /** 一行：拼音 + 汉字，背诵时遮住 */
    private View lineView(final int index, JSONObject l) {
        return lineView(index, l, false);
    }

    private View lineView(final int index, JSONObject l, boolean compact) {
        LinearLayout box = Ui.column(this);
        box.setGravity(Gravity.CENTER);

        String py = l.optString("pinyin", "");
        if (showPinyin && !py.isEmpty()) {
            TextView p = Ui.text(this, py, compact ? 9.5f : 11, 0xFF9A8C70);
            p.setGravity(Gravity.CENTER);
            p.setLetterSpacing(0.08f);
            box.addView(p, Ui.matchWrap());
        }

        boolean hidden = reciting && !revealed.contains(index);
        String tx = l.optString("text", "");
        TextView t = Ui.text(this, hidden ? mask(tx) : tx, compact ? 15.5f : 19, Ui.INK);
        t.setTypeface(Typeface.create("serif", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        t.setLetterSpacing(compact ? 0.06f : 0.12f);
        box.addView(t, Ui.matchWrap());

        if (hidden) {
            box.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    revealed.add(index);
                    render();
                }
            });
        }
        return box;
    }

    static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(s);
        return sb.toString();
    }

    /** 背诵时整句遮住，只留字数提示 */
    private String mask(String s) {
        if (s.isEmpty()) return s;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) sb.append('○');
        return sb.toString();
    }

    private View section(String title, String content) {
        LinearLayout card = Ui.card(this);
        card.setBackground(Ui.bg(0xD9FFFFFF, 20, this));
        card.addView(Ui.text(this, title, 12.5f, Ui.INK_FAINT), Ui.matchWrap());
        Ui.margin(card.getChildAt(0), 0, 0, 0, Ui.dp(this, 8), this);
        TextView c = Ui.text(this, content, 14, Ui.INK_SUB);
        c.setLineSpacing(Ui.dp(this, 4), 1f);
        card.addView(c, Ui.matchWrap());
        return card;
    }
}
