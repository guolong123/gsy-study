package com.dsh.study;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 生词卡：离线翻卡 + 联网发音 / 跟读评分。
 * - 点卡片翻面（英→中）
 * - 「听发音」：MiniMax TTS，按单词缓存，第二次不再请求
 * - 「跟读」：录音 → ASR → 逐词评分 + 模型点评
 */
public class WordCardActivity extends Activity {

    static final int REQ_RECORD = 201;

    List<Textbook.Word> words = new ArrayList<>();
    int idx = 0, known = 0, unknown = 0;
    boolean flipped = false;
    String slug = "";
    int unitNo = 1;

    TextView progress, wordView, meaningView, hintView, counter, imageHint;
    TextView sentEn, sentZh;
    JSONObject sentences;
    Textbook.Book bookRef;
    FrameLayout card;
    LinearLayout content, progressBox;
    android.widget.ImageView cardImg;
    View cardScrim;
    GestureDetector gesture;
    android.graphics.Bitmap cardBitmap;
    Button btnSpeak, btnFollow, btnSent;

    MediaPlayer player;
    MediaRecorder recorder;
    File recFile;
    Handler h = new Handler(Looper.getMainLooper());
    boolean ttsBusy = false;
    android.app.Dialog asrDlg;
    long recStart = 0;
    Runnable recTicker;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Pref.init(this);
        slug = getIntent().getStringExtra("slug");
        unitNo = getIntent().getIntExtra("unit", 1);
        if (slug == null || slug.isEmpty()) slug = Textbook.currentSlug(this);

        Textbook.Book book = Textbook.load(this, slug);
        Textbook.Unit unit = book == null ? null : book.unit(unitNo);
        if (unit != null) words = new ArrayList<>(unit.words);

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        // 顶栏
        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.hero(this, 22, true));
        head.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        LinearLayout hcol = Ui.column(this);
        TextView t1 = Ui.text(this, "生词卡", 18, 0xFFFFFFFF);
        t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        hcol.addView(t1);
        hcol.addView(Ui.text(this, (book == null ? "" : book.label) + " · Unit " + unitNo,
                11, 0xB3FFFFFF));
        head.addView(hcol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView close = Ui.text(this, "关闭", 13, 0xFFFFFFFF);
        close.setBackground(Ui.ripple(Ui.bg(0x33FFFFFF, 18, this), 0x33FFFFFF, this));
        close.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(close);
        root.addView(head, Ui.matchWrap());

        if (words.isEmpty()) {
            LinearLayout e = Ui.card(this);
            e.addView(Ui.body(this, "这个单元还没有生词数据"));
            root.addView(e, Ui.matchWrap());
            Ui.margin(e, 16, 16, 16, 0, this);
            setContentView(root);
            return;
        }
        Collections.shuffle(words);
        sentences = Sent.load(this, slug, unitNo);

        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18), 0);
        counter = Ui.text(this, "", 12, Ui.INK_FAINT);
        top.addView(counter, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        progress = Ui.text(this, "", 12, Ui.INK_FAINT);
        top.addView(progress);
        root.addView(top, Ui.matchWrap());

        progressBox = Ui.progress(this, 0f, Ui.PRIMARY, 6);
        root.addView(progressBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 6)));
        Ui.margin(progressBox, 18, 10, 18, 0, this);

        // 卡片：图片背景 + 内容
        card = new FrameLayout(this);
        card.setBackground(Ui.gradient(new int[]{0xFFFFFFFF, 0xFFF5F7FF}, 26, false, this));
        card.setElevation(Ui.dp(this, 6));
        card.setClipToOutline(true);

        cardImg = new android.widget.ImageView(this);
        cardImg.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        cardImg.setAlpha(1f);
        card.addView(cardImg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        cardScrim = new View(this);
        cardScrim.setBackgroundColor(0x8CFFFFFF);
        cardScrim.setVisibility(View.GONE);
        card.addView(cardScrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        content = Ui.column(this);
        content.setGravity(Gravity.CENTER);
        content.setPadding(Ui.dp(this, 24), Ui.dp(this, 28), Ui.dp(this, 24), Ui.dp(this, 28));
        card.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setupGesture();
        buildCardContent();

        root.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        Ui.margin(card, 16, 16, 16, 12, this);

        // 底部按钮
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(0xFFFFFFFF);
        bar.setElevation(Ui.dp(this, 12));
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 12));
        Button bad = Ui.buttonSoft(this, "不认识", Ui.CORAL);
        Button good = Ui.button(this, "认识", Ui.PRIMARY);
        bar.addView(bad, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));
        bar.addView(good, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));
        Ui.margin(good, 10, 0, 0, 0, this);
        root.addView(bar, Ui.matchWrap());

        bad.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mark(false);
            }
        });
        good.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mark(true);
            }
        });

        setContentView(root);
        render();
        ensureSentences();
    }

    /** 后台准备这个单元的例句（第一次要等几秒） */
    private void ensureSentences() {
        if (sentences != null && sentences.length() > 0) return;
        if (!Api.hasKey()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Textbook.Book b = Textbook.load(WordCardActivity.this, slug);
                    Textbook.Unit u = b == null ? null : b.unit(unitNo);
                    if (u == null) return;
                    final JSONObject all = Sent.ensure(WordCardActivity.this, b, u);
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            sentences = all;
                            if (idx < words.size()) showSentence(words.get(idx).w);
                        }
                    });
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    /** 显示当前词的例句；点一下切换中文 */
    private void showSentence(final String word) {
        if (sentEn == null || sentZh == null) return;
        JSONObject o = Sent.of(sentences, word);
        if (o == null || o.optString("en", "").isEmpty()) {
            sentEn.setVisibility(View.GONE);
            sentZh.setVisibility(View.GONE);
            if (btnSent != null) btnSent.setVisibility(View.GONE);
            return;
        }
        sentEn.setVisibility(View.VISIBLE);
        if (btnSent != null) btnSent.setVisibility(View.VISIBLE);
        sentEn.setText("“" + o.optString("en", "") + "”");
        sentZh.setText(o.optString("zh", ""));
        sentZh.setVisibility(View.GONE);
        sentEn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean show = sentZh.getVisibility() != View.VISIBLE;
                sentZh.setVisibility(show ? View.VISIBLE : View.GONE);
                if (show) {
                    sentZh.setAlpha(0f);
                    sentZh.animate().alpha(1f).setDuration(150).start();
                }
            }
        });
    }

    /** 卡片内部结构（复习时也会重建） */
    private void buildCardContent() {
        content.setGravity(Gravity.CENTER);
        wordView = Ui.text(this, "", 32, Ui.INK);
        wordView.setTypeface(Typeface.create("serif", Typeface.BOLD));
        wordView.setGravity(Gravity.CENTER);
        wordView.setShadowLayer(8f, 0f, 2f, 0x66FFFFFF);
        content.addView(wordView);

        meaningView = Ui.text(this, "", 18, Ui.PRIMARY);
        meaningView.setGravity(Gravity.CENTER);
        content.addView(meaningView);
        Ui.margin(meaningView, 0, 16, 0, 0, this);

        hintView = Ui.text(this, "轻点卡片看中文", 12, Ui.INK_FAINT);
        hintView.setGravity(Gravity.CENTER);
        content.addView(hintView);
        Ui.margin(hintView, 0, 18, 0, 0, this);

        // 例句：默认只显示英文，点一下看中文
        sentEn = Ui.text(this, "", 14.5f, Ui.INK_SUB);
        sentEn.setTypeface(Typeface.create("serif", Typeface.ITALIC));
        sentEn.setGravity(Gravity.CENTER);
        sentEn.setLineSpacing(Ui.dp(this, 3), 1f);
        sentEn.setVisibility(View.GONE);
        content.addView(sentEn, Ui.matchWrap());
        Ui.margin(sentEn, 0, 14, 0, 0, this);

        sentZh = Ui.text(this, "", 12.5f, Ui.INK_FAINT);
        sentZh.setGravity(Gravity.CENTER);
        sentZh.setVisibility(View.GONE);
        content.addView(sentZh, Ui.matchWrap());
        Ui.margin(sentZh, 0, 6, 0, 0, this);

        imageHint = Ui.text(this, "", 10.5f, Ui.INK_FAINT);
        imageHint.setGravity(Gravity.CENTER);
        imageHint.setVisibility(View.GONE);
        content.addView(imageHint);

        // 听发音 / 跟读
        LinearLayout actions = Ui.row(this);
        actions.setGravity(Gravity.CENTER);
        btnSpeak = Ui.buttonSoft(this, "单词", Ui.PRIMARY);
        btnSent = Ui.buttonSoft(this, "例句", Ui.INK_SUB);
        btnFollow = Ui.buttonSoft(this, "跟读", Ui.CORAL);
        setIcon(btnSpeak, R.drawable.ic_speaker, Ui.PRIMARY);
        setIcon(btnSent, R.drawable.ic_speaker, Ui.INK_SUB);
        setIcon(btnFollow, R.drawable.ic_mic, Ui.CORAL);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 42));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 42));
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 42));
        lp2.setMargins(Ui.dp(this, 8), 0, 0, 0);
        lp3.setMargins(Ui.dp(this, 8), 0, 0, 0);
        actions.addView(btnSpeak, lp1);
        actions.addView(btnSent, lp2);
        actions.addView(btnFollow, lp3);
        content.addView(actions, Ui.matchWrap());
        Ui.margin(actions, 0, 6, 0, 0, this);

        btnSpeak.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ttsBusy) return;
                if (player != null && player.isPlaying()) {
                    stopPlayback();
                    return;
                }
                speakCurrent();
            }
        });
        btnFollow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (recorder != null) stopRecordingAndScore();
                else startFollow();
            }
        });
        btnSent.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (idx >= words.size()) return;
                JSONObject o = Sent.of(sentences, words.get(idx).w);
                String en = o == null ? "" : o.optString("en", "");
                if (en.isEmpty()) {
                    Ui.toast(WordCardActivity.this, "例句还没准备好");
                    return;
                }
                Say.word(WordCardActivity.this, en);
            }
        });

    }

    /** 左右滑动切卡；轻点翻面 */
    private void setupGesture() {
        gesture = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                flip();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > 60 && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    if (dx < 0) moveCard(1);
                    else moveCard(-1);
                    return true;
                }
                return false;
            }
        });
        card.setClickable(true);
        card.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return gesture.onTouchEvent(event);
            }
        });
    }

    /** 不带标记地前后翻卡 */
    private void moveCard(int delta) {
        final int target = idx + delta;
        if (target < 0) {
            Ui.toast(this, "已经是第一个");
            return;
        }
        if (target >= words.size()) {
            Ui.toast(this, "已经是最后一个");
            return;
        }
        slideTo(delta, new Runnable() {
            @Override
            public void run() {
                idx = target;
                render();
            }
        });
    }

    /** 卡片横向滑出再滑入，direction: 1=向后（左滑），-1=向前 */
    private void slideTo(final int direction, final Runnable change) {
        final int w = card.getWidth();
        content.animate().cancel();
        cardImg.animate().cancel();
        if (w <= 0) {
            change.run();
            return;
        }
        float out = -direction * w * 0.35f;
        content.animate().translationX(out).alpha(0f).setDuration(130)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        change.run();
                        content.setTranslationX(direction * w * 0.35f);
                        content.animate().translationX(0f).alpha(1f).setDuration(180).start();
                        cardImg.setAlpha(0f);
                        cardImg.animate().alpha(1f).setDuration(220).start();
                    }
                }).start();
    }

    private void setIcon(Button b, int res, int tint) {
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(res, 0, 0, 0);
        b.setCompoundDrawableTintList(ColorStateList.valueOf(tint));
        b.setCompoundDrawablePadding(Ui.dp(this, 6));
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
    }

    // ------------------------------------------------------------ 卡片状态

    private void render() {
        if (idx >= words.size()) {
            finishRound();
            return;
        }
        Textbook.Word w = words.get(idx);
        flipped = false;
        wordView.setText(w.w);
        meaningView.setText("");
        meaningView.setVisibility(View.INVISIBLE);
        hintView.setVisibility(View.VISIBLE);
        hintView.setText("轻点卡片看中文");
        counter.setText((idx + 1) + " / " + words.size());
        progress.setText("认识 " + known + " · 不认识 " + unknown);
        // 显示第 idx+1 张 → 进度按「已看过几张」算，最后一张应该是满的
        Ui.setProgress(progressBox, words.isEmpty() ? 0 : (idx + 1) / (float) words.size());
        showSentence(w.w);
        loadCardImage(w.w);
        btnSpeak.setText("听发音");
        btnSpeak.setEnabled(true);
        btnFollow.setText("跟读");
        btnFollow.setEnabled(true);
    }

    /** 生词卡背景图：开开关才生成，按单词缓存，生成过的直接读本地 */
    private void loadCardImage(final String word) {
        boolean on = Pref.getBool(Keys.cardImage(), false);
        if (!on) {
            cardImg.setImageDrawable(null);
            cardScrim.setVisibility(View.GONE);
            if (imageHint != null) imageHint.setVisibility(View.GONE);
            return;
        }
        final File dir = new File(getFilesDir(), "cardimg");
        final File f = new File(dir, Integer.toHexString(word.toLowerCase().hashCode()) + ".jpg");
        if (f.exists() && f.length() > 1000) {
            android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
            if (bm != null) {
                cardImg.setImageBitmap(bm);
                cardScrim.setVisibility(View.VISIBLE);
                if (imageHint != null) imageHint.setVisibility(View.GONE);
                return;
            }
        }
        cardImg.setImageDrawable(null);
        cardScrim.setVisibility(View.GONE);
        if (imageHint != null) {
            imageHint.setText("正在生成配图…");
            imageHint.setVisibility(View.VISIBLE);
        }
        final String w = word;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String url = Api.image("children book flat illustration of \"" + w
                            + "\", simple shapes, soft colors, no text, no letters", "1:1");
                    if (!dir.exists()) dir.mkdirs();
                    Api.downloadTo(url, f);
                    final android.graphics.Bitmap bm =
                            android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (bm == null) return;
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            if (idx < words.size() && words.get(idx).w.equals(w)) {
                                cardImg.setImageBitmap(bm);
                                cardScrim.setVisibility(View.VISIBLE);
                                if (imageHint != null) imageHint.setVisibility(View.GONE);
                            }
                            prefetchNext();
                        }
                    });
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    /** 后台悄悄把下一张的图也生成好，翻过去就不用等 */
    private void prefetchNext() {
        if (!Pref.getBool(Keys.cardImage(), false)) return;
        final int next = idx + 1;
        if (next >= words.size()) return;
        final String w2 = words.get(next).w;
        final File dir = new File(getFilesDir(), "cardimg");
        final File f = new File(dir, Integer.toHexString(w2.toLowerCase().hashCode()) + ".jpg");
        if (f.exists() && f.length() > 1000) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String url = Api.image("children book flat illustration of \"" + w2
                            + "\", simple shapes, soft colors, no text, no letters", "1:1");
                    if (!dir.exists()) dir.mkdirs();
                    Api.downloadTo(url, f);
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    private void flip() {
        if (idx >= words.size()) return;
        flipped = !flipped;
        Textbook.Word w = words.get(idx);
        if (flipped) {
            meaningView.setText(w.zh);
            meaningView.setVisibility(View.VISIBLE);
            meaningView.setAlpha(0f);
            meaningView.setScaleY(0.8f);
            meaningView.animate().alpha(1f).scaleY(1f).setDuration(170).start();
            hintView.setText("轻点收起");
        } else {
            meaningView.animate().alpha(0f).setDuration(120)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            meaningView.setVisibility(View.INVISIBLE);
                        }
                    }).start();
            hintView.setText("轻点卡片看中文");
        }
        content.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        content.animate().scaleX(1f).scaleY(1f).setDuration(110).start();
                    }
                }).start();
    }

    private void mark(final boolean ok) {
        if (idx >= words.size()) return;
        final Textbook.Word w = words.get(idx);
        Pref.setBool(Keys.kw(slug, unitNo, w.w), ok);
        stopPlayback();
        slideTo(ok ? 1 : -1, new Runnable() {
            @Override
            public void run() {
                if (ok) known++;
                else unknown++;
                idx++;
                render();
            }
        });
    }

    // ------------------------------------------------------------ 发音

    private void speakCurrent() {
        if (idx >= words.size()) return;
        if (!Api.hasKey()) {
            Ui.toast(this, "先在设置里填 API Key，发音要用到 TTS");
            return;
        }
        final String word = words.get(idx).w;
        final String voice = Voice.current(this);
        final float speed = Voice.speed();
        final File cache = ttsCacheFile(word, voice, speed);

        if (cache.exists() && cache.length() > 800) {
            play(cache);
            return;
        }
        ttsBusy = true;
        btnSpeak.setEnabled(false);
        btnSpeak.setText("合成中");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Api.Speech sp = Api.tts(word, voice, speed);
                    File dir = cache.getParentFile();
                    if (dir != null && !dir.exists()) dir.mkdirs();
                    FileOutputStream fos = new FileOutputStream(cache);
                    fos.write(sp.audio);
                    fos.flush();
                    fos.close();
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            ttsBusy = false;
                            btnSpeak.setEnabled(true);
                            play(cache);
                        }
                    });
                } catch (final Exception e) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            ttsBusy = false;
                            btnSpeak.setEnabled(true);
                            btnSpeak.setText("听发音");
                            Ui.toast(WordCardActivity.this, "合成失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private File ttsCacheFile(String word, String voice, float speed) {
        File dir = new File(getFilesDir(), "wordtts");
        String key = (word + "|" + voice + "|" + speed);
        return new File(dir, Integer.toHexString(key.hashCode()) + ".mp3");
    }

    private void play(final File f) {
        try {
            stopPlayback();
            player = new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.prepare();
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    btnSpeak.setText("听发音");
                }
            });
            player.start();
            btnSpeak.setText("停止");
        } catch (Exception e) {
            Ui.toast(this, "播放失败：" + e.getMessage());
            btnSpeak.setText("听发音");
        }
    }

    private void stopPlayback() {
        try {
            if (player != null) {
                player.stop();
                player.release();
            }
        } catch (Exception ignored) {
        }
        player = null;
        if (btnSpeak != null) btnSpeak.setText("听发音");
    }

    // ------------------------------------------------------------ 跟读

    private void startFollow() {
        if (idx >= words.size()) return;
        if (!Api.hasKey()) {
            Ui.toast(this, "先在设置里填 API Key，跟读评分要用到语音识别");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD);
            return;
        }
        stopPlayback();
        try {
            recFile = Media.newRecFile(WordCardActivity.this, "word");
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setOutputFile(recFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            btnFollow.setText("停止");
            btnFollow.setBackground(Ui.bg(Ui.DANGER, 26, this));
            btnFollow.setTextColor(0xFFFFFFFF);
            recStart = System.currentTimeMillis();
            recTicker = new Runnable() {
                @Override
                public void run() {
                    if (recorder == null) return;
                    int sec = (int) ((System.currentTimeMillis() - recStart) / 1000);
                    hintView.setText("● 录音中 " + sec + "s · 说一遍这个单词");
                    h.postDelayed(this, 500);
                }
            };
            h.post(recTicker);
        } catch (Exception e) {
            recorder = null;
            hintView.setText("录音启动失败：" + e.getMessage());
        }
    }

    private void stopRecordingAndScore() {
        try {
            recorder.stop();
            recorder.release();
        } catch (Exception ignored) {
        }
        recorder = null;
        if (recTicker != null) h.removeCallbacks(recTicker);
        recTicker = null;
        btnFollow.setBackground(Ui.bg(Ui.CORAL_SOFT, 26, this));
        btnFollow.setTextColor(Ui.CORAL);
        btnFollow.setEnabled(false);
        btnFollow.setText("识别中");
        hintView.setText("正在识别…");
        asrDlg = Ui.loading(this, "正在评分", "识别这个单词，约 3–6 秒");
        final String word = words.get(idx).w;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] audio = java.nio.file.Files.readAllBytes(recFile.toPath());
                    JSONObject asr = Api.asr(audio, "en");
                    final Score.Result obj = Score.objective(word, asr);
                    JSONObject sub = null;
                    try {
                        sub = Score.subjective(word, obj);
                    } catch (Exception ignored) {
                    }
                    final JSONObject model = sub;
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            btnFollow.setEnabled(true);
                            showScore(word, obj, model);
                        }
                    });
                } catch (final Exception e) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            if (asrDlg != null && asrDlg.isShowing()) asrDlg.dismiss();
                            asrDlg = null;
                            btnFollow.setEnabled(true);
                            btnFollow.setText("跟读");
                            hintView.setText("识别失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private void showScore(final String word, Score.Result obj, JSONObject model) {
        if (asrDlg != null && asrDlg.isShowing()) asrDlg.dismiss();
        asrDlg = null;
        btnFollow.setText("跟读");
        hintView.setText("轻点卡片看中文");
        boolean ok = obj.accuracy >= 70;
        Pref.setBool(Keys.kw(slug, unitNo, word), ok);
        Pref.setInt("follow_count", Pref.getInt("follow_count", 0) + 1);
        int score = model != null ? model.optInt("score", obj.accuracy) : obj.accuracy;
        float old = Pref.getFloat("follow_avg", 0);
        int n = Pref.getInt("follow_count", 1);
        Pref.setFloat("follow_avg", (old * (n - 1) + score) / n);

        int tone = obj.accuracy >= 80 ? Ui.GREEN : obj.accuracy >= 50 ? Ui.AMBER : Ui.CORAL;
        int toneSoft = obj.accuracy >= 80 ? Ui.GREEN_SOFT
                : obj.accuracy >= 50 ? 0xFFFFF4E0 : Ui.CORAL_SOFT;

        try {
            JSONObject r = new JSONObject();
            r.put("type", "word");
            r.put("word", word);
            r.put("accuracy", obj.accuracy);
            r.put("heard", obj.heardText);
            r.put("score", score);
            if (model != null) r.put("comment", model.optString("comment", ""));
            if (recFile != null && recFile.exists()) r.put("audio", recFile.getAbsolutePath());
            Rec.save(this, r);
        } catch (Exception ignored) {
        }

        LinearLayout wrap = Ui.column(this);
        wrap.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));

        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.bg(Ui.CARD, 26, this));
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 16));

        TextView w = Ui.text(this, word, 26, Ui.INK);
        w.setTypeface(Typeface.create("serif", Typeface.BOLD));
        card.addView(w);

        LinearLayout row = Ui.row(this);
        TextView pct = Ui.text(this, obj.accuracy + "%", 34, tone);
        pct.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        row.addView(pct);
        LinearLayout col = Ui.column(this);
        col.addView(Ui.text(this, "准确率", 11, Ui.INK_FAINT));
        if (model != null) col.addView(Ui.chip(this, "综合 " + score, toneSoft, tone));
        row.addView(col);
        Ui.margin(col, 8, 0, 0, 0, this);
        card.addView(row, Ui.matchWrap());
        Ui.margin(row, 0, 8, 0, 0, this);

        String heard = obj.heardText.isEmpty() ? "（没听清）" : obj.heardText;
        TextView h = Ui.text(this, "听到：" + heard, 13, Ui.INK_SUB);
        card.addView(h, Ui.matchWrap());
        Ui.margin(h, 0, 6, 0, 0, this);

        String cm = model != null ? model.optString("comment", "") : "";
        if (!cm.isEmpty()) {
            TextView c = Ui.text(this, cm, 13, Ui.INK_SUB);
            c.setLineSpacing(Ui.dp(this, 4), 1f);
            card.addView(c, Ui.matchWrap());
            Ui.margin(c, 0, 8, 0, 0, this);
        }

        SpannableString ss = new SpannableString(word);
        int[][] spans = Words.spans(word);
        if (obj.ops != null) {
            for (Words.Op op : obj.ops) {
                if (op.refIndex >= spans.length) continue;
                int s0 = spans[op.refIndex][0], e0 = spans[op.refIndex][1];
                if (e0 <= s0) continue;
                int bg = op.status == Words.MATCH ? 0xFFDDF3E4
                        : op.status == Words.WRONG ? 0xFFFFE0DA : 0xFFECEEF3;
                ss.setSpan(new BackgroundColorSpan(bg), s0, e0, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        TextView marked = Ui.text(this, "", 18, Ui.INK);
        marked.setText(ss);
        card.addView(marked, Ui.matchWrap());
        Ui.margin(marked, 0, 10, 0, 0, this);

        LinearLayout btns = Ui.row(this);
        Button next = Ui.buttonSoft(this, "下一个", Ui.PRIMARY);
        Button okBtn = Ui.button(this, "知道了", Ui.PRIMARY);
        btns.addView(next, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1));
        btns.addView(okBtn, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1));
        Ui.margin(okBtn, 10, 0, 0, 0, this);
        card.addView(btns, Ui.matchWrap());
        Ui.margin(btns, 0, 16, 0, 0, this);

        if (recFile != null && recFile.exists()) {
            final Button listen = Ui.buttonSoft(this, "听我的录音", Ui.CORAL);
            listen.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_speaker, 0, 0, 0);
            listen.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(Ui.CORAL));
            listen.setCompoundDrawablePadding(Ui.dp(this, 6));
            card.addView(listen, Ui.matchWrap());
            Ui.margin(listen, 0, 10, 0, 0, this);
            listen.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Media.isPlaying()) {
                        Media.stop();
                        listen.setText("听我的录音");
                        return;
                    }
                    listen.setText("正在播放…");
                    Media.play(recFile, new Media.Listener() {
                        @Override
                        public void onStart() {
                            listen.setText("■  停止播放");
                        }

                        @Override
                        public void onDone() {
                            listen.setText("听我的录音");
                        }

                        @Override
                        public void onError(String msg) {
                            listen.setText("听我的录音");
                            Ui.toast(WordCardActivity.this, "播放失败：" + msg);
                        }
                    });
                }
            });
        }

        wrap.addView(card, Ui.matchWrap());
        final android.app.Dialog dlg = Ui.dialogCard(this, wrap);
        okBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                mark(true);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startFollow();
            } else {
                Ui.toast(this, "没有录音权限，跟读评分用不了");
            }
        }
    }

    private void finishRound() {
        Pref.setInt(Keys.kdone(slug, unitNo),
                Pref.getInt(Keys.kdone(slug, unitNo), 0) + 1);
        content.removeAllViews();

        TextView t = Ui.text(this, "这一轮过完了", 22, Ui.INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        content.addView(t);

        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER);
        TextView k = Ui.chip(this, "认识 " + known, Ui.GREEN_SOFT, Ui.GREEN);
        TextView u = Ui.chip(this, "不认识 " + unknown, Ui.CORAL_SOFT, Ui.CORAL);
        row.addView(k);
        row.addView(u);
        Ui.margin(u, 8, 0, 0, 0, this);
        content.addView(row, Ui.matchWrap());
        Ui.margin(row, 0, 12, 0, 0, this);

        if (unknown > 0) {
            Button again = Ui.button(this, "只复习不认识的 " + unknown + " 个", Ui.PRIMARY);
            content.addView(again, Ui.matchWrap());
            Ui.margin(again, 0, 20, 0, 0, this);
            again.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    List<Textbook.Word> bad = new ArrayList<>();
                    for (Textbook.Word w : words) {
                        if (!Pref.getBool(Keys.kw(slug, unitNo, w.w), true)) {
                            bad.add(w);
                        }
                    }
                    if (bad.isEmpty()) {
                        Ui.toast(WordCardActivity.this, "没有要复习的");
                        return;
                    }
                    words = bad;
                    idx = 0;
                    known = 0;
                    unknown = 0;
                    content.removeAllViews();
                    buildCardContent();
                    render();
                }
            });
        }
        counter.setText("完成");
        progress.setText("共 " + words.size() + " 个");
        Ui.setProgress(progressBox, 1f);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPlayback();
        try {
            if (recorder != null) {
                recorder.stop();
                recorder.release();
            }
        } catch (Exception ignored) {
        }
        recorder = null;
    }
}
