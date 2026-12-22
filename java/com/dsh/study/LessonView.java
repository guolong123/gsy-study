package com.dsh.study;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

/** 教案渲染器：把 JSON 里的 show 块画成原生界面 */
public class LessonView {

    public interface OnAnswer {
        void onAnswered(boolean correct);
    }

    static final Handler h = new Handler(Looper.getMainLooper());
    /** 这一屏有没有跟读句（有的话例句降级显示） */
    static boolean hasTargetInLesson = false;

    /** 渲染一组块 */
    public static void render(final Activity a, LinearLayout box, JSONArray blocks,
                              final JSONObject lesson, final OnAnswer cb) {
        if (blocks == null) return;
        blocks = layout(blocks);
        hasTargetInLesson = false;
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject b0 = blocks.optJSONObject(i);
            if (b0 != null && "target".equals(b0.optString("type"))) {
                hasTargetInLesson = true;
                break;
            }
        }

        // 同一屏里的跟读句：词卡按它去找对应的配图
        String sentence = "";
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject b = blocks.optJSONObject(i);
            if (b == null) continue;
            if ("target".equals(b.optString("type"))) {
                sentence = b.optString("text", "");
                break;
            }
        }
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject b = blocks.optJSONObject(i);
            if (b == null) continue;
            View v = block(a, b, lesson, sentence, cb);
            if (v != null) {
                box.addView(v, Ui.matchWrap());
                Ui.margin(v, 0, 0, 0, 12, a);
            }
        }
        if (box.getChildCount() == 0) {
            TextView t = Ui.text(a, "这一屏没有可显示的内容（" + blocks.length() + " 个控件）",
                    12, Ui.DANGER);
            t.setGravity(Gravity.CENTER);
            box.addView(t, Ui.matchWrap());
        }
    }

    private static View block(final Activity a, final JSONObject b,
                              final JSONObject lesson, final String sentence,
                              final OnAnswer cb) {
        String type = b.optString("type", "");
        if ("article".equals(type)) return article(a, lesson);
        switch (type) {
            case "title": {
                TextView t = Ui.text(a, b.optString("text", ""), 22, Ui.INK);
                t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                t.setGravity(Gravity.CENTER);
                return t;
            }
            case "text": {
                boolean hint = "hint".equals(b.optString("tone", ""));
                TextView t = Ui.text(a, b.optString("text", ""),
                        hint ? 12.5f : 15, hint ? Ui.INK_FAINT : Ui.INK_SUB);
                t.setGravity(Gravity.CENTER);
                t.setLineSpacing(Ui.dp(a, 4), 1f);
                return t;
            }
            case "word":
                return wordCard(a, b, sentence);
            case "sentence": {
                // 英文原文兼容 en / text 两种写法；没有英文就整块不显示，避免只剩中文
                String enText = b.optString("en", "").trim();
                if (enText.isEmpty()) enText = b.optString("text", "").trim();
                if (enText.isEmpty()) return null;
                LinearLayout c = Ui.column(a);
                c.setGravity(Gravity.CENTER);
                boolean hasTarget = hasTargetInLesson;
                TextView en = Ui.text(a, enText, hasTarget ? 14.5f : 19, hasTarget ? Ui.INK_SUB : Ui.INK);
                en.setTypeface(Typeface.create("serif", Typeface.NORMAL));
                en.setGravity(Gravity.CENTER);
                c.addView(en, Ui.matchWrap());
                String zh = b.optString("zh", "");
                if (!zh.isEmpty()) {
                    TextView z = Ui.text(a, zh, hasTarget ? 11.5f : 13, Ui.INK_FAINT);
                    z.setGravity(Gravity.CENTER);
                    c.addView(z, Ui.matchWrap());
                    Ui.margin(z, 0, 6, 0, 0, a);
                }
                return c;
            }
            case "target": {
                final LinearLayout c = Ui.column(a);
                c.setGravity(Gravity.CENTER);
                c.setBackground(Ui.bg(Ui.PRIMARY_SOFT, 16, a));
                c.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 14));

                TextView lab = Ui.text(a, "跟着读", 11, Ui.PRIMARY);
                lab.setGravity(Gravity.CENTER);
                c.addView(lab, Ui.matchWrap());

                final String en = b.optString("text", "");
                TextView t = Ui.text(a, "\"" + en + "\"", 20, Ui.PRIMARY);
                t.setTypeface(Typeface.create("serif", Typeface.BOLD));
                t.setGravity(Gravity.CENTER);
                c.addView(t, Ui.matchWrap());
                Ui.margin(t, 0, 8, 0, 0, a);

                // 中文翻译：默认隐藏，点句子才出来
                final TextView zhView = Ui.text(a, "", 12.5f, Ui.INK_SUB);
                zhView.setGravity(Gravity.CENTER);
                zhView.setVisibility(View.GONE);
                c.addView(zhView, Ui.matchWrap());
                Ui.margin(zhView, 0, 6, 0, 0, a);

                final TextView hint = Ui.text(a, "点一下看中文", 10.5f, Ui.INK_FAINT);
                hint.setGravity(Gravity.CENTER);
                c.addView(hint, Ui.matchWrap());
                Ui.margin(hint, 0, 6, 0, 0, a);

                // 先用教案里给的翻译，没有就异步翻译一次
                String zh = b.optString("zh", "").trim();
                if (!zh.isEmpty()) {
                    zhView.setText(zh);
                } else {
                    translateAsync(a, en, zhView);
                }
                c.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        boolean show = zhView.getVisibility() != View.VISIBLE;
                        zhView.setVisibility(show ? View.VISIBLE : View.GONE);
                        hint.setText(show ? "点一下收起" : "点一下看中文");
                    }
                });
                return c;
            }
            case "choice":
                return choiceCard(a, b, cb);
            case "fill":
                return fillBlock(a, b);
            case "audio":
                return audioBlock(a, b);
            case "image":
                return imageBlock(a, b);
            default: {
                // 不认识的控件：给个可见提示，别让整屏空白
                TextView t = Ui.text(a, "[未支持的控件：" + type + "]", 12, Ui.DANGER);
                t.setGravity(Gravity.CENTER);
                t.setBackground(Ui.bg(Ui.DANGER_SOFT, 12, a));
                t.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
                return t;
            }
        }
    }

    /** 没有现成翻译时，异步翻一句填进去 */
    private static void translateAsync(final Activity a, final String en, final TextView target) {
        if (en.trim().isEmpty()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final String zh = Vocab.translateSentence(a, en);
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            target.setText(zh);
                        }
                    });
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    /** 阅读块：配图 + 标题 + 正文 + 生词 + 理解题 */
    private static View article(final Activity a, JSONObject lesson) {
        final LinearLayout card = Ui.card(a);
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));
        JSONObject r = lesson == null ? null : lesson.optJSONObject("reading");
        if (r == null) {
            card.addView(Ui.body(a, "这一课没有配阅读"));
            return card;
        }

        String title = r.optString("title", "");
        String text = r.optString("text", "");

        // 配图
        String imgPath = r.optString("image", "");
        if (!imgPath.isEmpty()) {
            Bitmap bm = BitmapFactory.decodeFile(imgPath);
            if (bm != null) {
                ImageView iv = new ImageView(a);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImageBitmap(bm);
                iv.setClipToOutline(true);
                iv.setBackground(Ui.bg(0xFFEDF1FF, 14, a));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(a, 170));
                ilp.bottomMargin = Ui.dp(a, 14);
                card.addView(iv, ilp);
            }
        }

        if (!title.isEmpty()) {
            TextView t = Ui.text(a, title, 19, Ui.INK);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            card.addView(t, Ui.matchWrap());
            Ui.margin(t, 0, 0, 0, 8, a);
        }
        // 正文只放预览，全文去阅读页看
        String preview = text.length() > 110 ? text.substring(0, 110).trim() + "…" : text;
        TextView body = Ui.text(a, preview, 14.5f, 0xFF26313E);
        body.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        body.setLineSpacing(Ui.dp(a, 5), 1f);
        card.addView(body, Ui.matchWrap());

        // 去阅读页：高亮跟读、点词查词、长按翻译都在那边
        TextView open = Ui.text(a, "开始阅读 ›", 13.5f, 0xFFFFFFFF);
        open.setGravity(Gravity.CENTER);
        open.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        open.setBackground(Ui.ripple(Ui.bg(Ui.PRIMARY, 14, a), 0x33FFFFFF, a));
        open.setPadding(Ui.dp(a, 14), Ui.dp(a, 11), Ui.dp(a, 14), Ui.dp(a, 11));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        olp.topMargin = Ui.dp(a, 12);
        card.addView(open, olp);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (lesson == null) return;
                JSONObject r = lesson.optJSONObject("reading");
                if (r == null) return;
                Media.stop();          // 课堂这边的语音先停，免得和阅读页撞
                android.content.Intent it = new android.content.Intent(a, ReadingActivity.class);
                it.putExtra("article", r.toString());
                a.startActivity(it);
            }
        });

        // 生词
        JSONArray nw = r.optJSONArray("newWords");
        if (nw != null && nw.length() > 0) {
            TextView lab = Ui.sectionLabel(a, "生词");
            card.addView(lab, Ui.matchWrap());
            Ui.margin(lab, 0, 14, 0, 8, a);
            int shown = 0;
            for (int i = 0; i < nw.length() && shown < 4; i++) {
                JSONObject w = nw.optJSONObject(i);
                if (w == null) continue;
                shown++;
                LinearLayout row = Ui.row(a);
                row.setBackground(Ui.bg(0xFFF7F9FD, 12, a));
                row.setPadding(Ui.dp(a, 12), Ui.dp(a, 9), Ui.dp(a, 12), Ui.dp(a, 9));
                TextView en = Ui.text(a, w.optString("w", ""), 14, Ui.INK);
                en.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                row.addView(en, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                row.addView(Ui.text(a, w.optString("zh", ""), 12.5f, Ui.INK_SUB));
                card.addView(row, Ui.matchWrap());
                Ui.margin(row, 0, 0, 0, 6, a);
            }
        }

        // 理解题（只展示，不判分，课堂上口头问）
        JSONArray qs = r.optJSONArray("questions");
        if (qs != null && qs.length() > 0) {
            TextView lab = Ui.sectionLabel(a, "读完想一想");
            card.addView(lab, Ui.matchWrap());
            Ui.margin(lab, 0, 14, 0, 8, a);
            for (int i = 0; i < qs.length(); i++) {
                JSONObject q = qs.optJSONObject(i);
                if (q == null) continue;
                TextView qt = Ui.text(a, (i + 1) + ". " + q.optString("q", ""), 14, Ui.INK);
                qt.setLineSpacing(Ui.dp(a, 3), 1f);
                card.addView(qt, Ui.matchWrap());
                Ui.margin(qt, 0, 0, 0, 4, a);
                Ui.margin(qt, 0, 0, 0, 8, a);
            }
        }
        return card;
    }

    /** 单词卡：词 + 释义 + 发音 + 自动配图 */
    private static View wordCard(final Activity a, JSONObject b, String sentence) {
        LinearLayout card = Ui.card(a);
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));

        String w = b.optString("w", "");
        String zh = b.optString("zh", "");

        LinearLayout row = Ui.row(a);

        // emoji 作为视觉锚点：即使配图不好认，也能一眼看懂
        String emoji = b.optString("emoji", "");
        if (!emoji.isEmpty() && emoji.length() <= 6) {
            TextView em = Ui.text(a, emoji, 30, Ui.INK);
            em.setGravity(Gravity.CENTER);
            row.addView(em, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(a, 46)));
            Ui.margin(em, 0, 0, 10, 0, a);
        }

        LinearLayout col = Ui.column(a);
        TextView word = Ui.text(a, w, 26, Ui.INK);
        word.setTypeface(Typeface.create("serif", Typeface.BOLD));
        col.addView(word);
        if (!zh.isEmpty()) col.addView(Ui.text(a, zh, 14, Ui.PRIMARY));
        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView spk = Ui.text(a, "🔊", 18, Ui.PRIMARY);
        spk.setGravity(Gravity.CENTER);
        spk.setBackground(Ui.bg(Ui.PRIMARY_SOFT, 20, a));
        row.addView(spk, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
        spk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Say.word(a, w);
            }
        });
        card.addView(row, Ui.matchWrap());

        // 配图（异步生成，缓存复用）
        final ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setBackground(Ui.bg(0xFFFFFDF6, 14, a));
        img.setClipToOutline(true);
        // 1:1 图配 1:1 区域，不裁切
        int side = (int) (a.getResources().getDisplayMetrics().widthPixels * 0.62f);
        side = Math.min(side, Ui.dp(a, 240));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(side, side);
        ilp.topMargin = Ui.dp(a, 12);
        ilp.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(img, ilp);
        loadWordImage(a, img, w, sentence);
        return card;
    }

    /** 配图已由 LessonJob 预生成好，这里只读缓存，不再触发生成 */
    static void loadWordImage(final Activity a, final ImageView img, final String w,
                              final String sentence) {
        Bitmap bm = WordImg.read(a, w, sentence);
        if (bm != null) {
            img.setImageBitmap(bm);
            return;
        }
        // 兜底：万一没预取到，给个浅色底，不阻塞
        img.setBackground(Ui.bg(0xFFF0F3FA, 14, a));
    }

    /**
     * 一屏里的控件是 Agent 一个个调出来的，顺序和重复都不受控。
     * 这里统一布局顺序，并去掉「例句」和「跟读句」重复显示的问题。
     */
    static JSONArray layout(JSONArray in) {
        JSONArray out = new JSONArray();
        try {
            String targetText = "";
            for (int i = 0; i < in.length(); i++) {
                JSONObject b = in.optJSONObject(i);
                if (b != null && "target".equals(b.optString("type"))) {
                    targetText = norm(b.optString("text"));
                    break;
                }
            }
            // 按权重排：标题/图 → 词卡 → 例句/文字 → 跟读 → 题目/音频/文章
            java.util.List<JSONObject> items = new java.util.ArrayList<>();
            for (int i = 0; i < in.length(); i++) {
                JSONObject b = in.optJSONObject(i);
                if (b == null) continue;
                // 例句和跟读句内容一样：只留跟读（有麦克风那个）
                if ("sentence".equals(b.optString("type")) && !targetText.isEmpty()
                        && norm(b.optString("en", b.optString("text"))).equals(targetText)) {
                    continue;
                }
                items.add(b);
            }
            java.util.Collections.sort(items, new java.util.Comparator<JSONObject>() {
                @Override
                public int compare(JSONObject x, JSONObject y) {
                    int a1 = rank(x.optString("type")), b1 = rank(y.optString("type"));
                    if (a1 != b1) return a1 - b1;
                    return 0;
                }
            });
            for (JSONObject o : items) out.put(o);
        } catch (Exception e) {
            return in;
        }
        return out;
    }

    static String norm(String s) {
        if (s == null) return "";
        return s.toLowerCase().replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** 布局权重：小的排前面 */
    static int rank(String type) {
        switch (type) {
            case "title":    return 0;
            case "image":    return 1;
            case "word":     return 2;
            case "sentence": return 3;
            case "text":     return 4;
            case "target":   return 5;
            case "audio":    return 6;
            case "article":  return 7;
            case "choice":   return 8;
            case "fill":     return 9;
            default:         return 10;
        }
    }

    /** 填空题卡片 */
    private static View fillBlock(Activity a, JSONObject b) {
        LinearLayout card = Ui.card(a);
        TextView q = Ui.text(a, questionText(b), 15, Ui.INK);
        q.setLineSpacing(Ui.dp(a, 4), 1f);
        card.addView(q, Ui.matchWrap());
        String ans = b.optString("answer", "");
        if (!ans.isEmpty()) {
            TextView t = Ui.text(a, "答案：" + ans, 12.5f, Ui.GREEN);
            card.addView(t, Ui.matchWrap());
            Ui.margin(t, 0, 8, 0, 0, a);
        }
        return card;
    }

    /** 播放按钮 */
    private static View audioBlock(Activity a, JSONObject b) {
        final String text = b.optString("text", "");
        LinearLayout row = Ui.cardRow(a);
        row.setBackground(Ui.bg(Ui.PRIMARY_SOFT, 14, a));
        row.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        TextView icon = Ui.text(a, "🔊", 17, Ui.PRIMARY);
        icon.setGravity(Gravity.CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(a, 30), Ui.dp(a, 30)));
        TextView t = Ui.text(a, text.isEmpty() ? "点我听一遍" : text, 14, Ui.PRIMARY);
        t.setMaxLines(2);
        row.addView(t, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.margin(t, 10, 0, 0, 0, a);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!text.isEmpty()) Say.word(a, text);
            }
        });
        return row;
    }

    /** 配图（按描述现场生成，缓存复用） */
    private static View imageBlock(final Activity a, JSONObject b) {
        final String prompt = b.optString("prompt", "");
        LinearLayout wrap = Ui.column(a);
        final ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setClipToOutline(true);
        iv.setBackground(Ui.bg(0xFFEDF1FF, 14, a));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(a, 170));
        wrap.addView(iv, lp);
        if (prompt.isEmpty()) return wrap;

        final File dir = new File(a.getFilesDir(), "screenimg");
        final File f = new File(dir, Integer.toHexString(prompt.toLowerCase().hashCode()) + ".jpg");
        if (f.exists() && f.length() > 1000) {
            Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (bm != null) {
                iv.setImageBitmap(bm);
                return wrap;
            }
        }
        if (!Api.hasKey()) return wrap;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String url = Api.image(prompt, "16:9");
                    if (!dir.exists()) dir.mkdirs();
                    Api.downloadTo(url, f);
                    final Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (bm != null) {
                        h.post(new Runnable() {
                            @Override
                            public void run() {
                                iv.setImageBitmap(bm);
                            }
                        });
                    }
                } catch (Exception ignored) {
                }
            }
        }).start();
        return wrap;
    }

    /** 选项文字：模型可能用 text / label / option / content 任意一个 */
    static String optionText(JSONObject o) {
        String[] keys = {"text", "label", "option", "content", "value", "answer"};
        for (String k : keys) {
            String v = o.optString(k, "").trim();
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    /** 题目文字：q / question / prompt */
    static String questionText(JSONObject b) {
        String[] keys = {"q", "question", "prompt", "title"};
        for (String k : keys) {
            String v = b.optString(k, "").trim();
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    /** 选择题：点了才判对错 */
    private static View choiceCard(Activity a, final JSONObject b, final OnAnswer cb) {
        final LinearLayout card = Ui.card(a);
        TextView q = Ui.text(a, questionText(b), 16, Ui.INK);
        q.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        card.addView(q, Ui.matchWrap());
        Ui.margin(q, 0, 0, 0, 12, a);

        JSONArray raw = b.optJSONArray("options");
        if (raw == null) return card;

        // 打乱选项顺序，避免正确答案永远在第一个
        java.util.List<JSONObject> shuffled = new java.util.ArrayList<>();
        for (int i = 0; i < raw.length(); i++) {
            JSONObject o = raw.optJSONObject(i);
            if (o != null) shuffled.add(o);
        }
        java.util.Collections.shuffle(shuffled);
        final JSONArray opts = new JSONArray();
        for (JSONObject o : shuffled) opts.put(o);

        final LinearLayout[] labels = new LinearLayout[opts.length()];
        for (int i = 0; i < opts.length(); i++) {
            final JSONObject o = opts.optJSONObject(i);
            if (o == null) continue;
            final int idx = i;
            LinearLayout row = Ui.row(a);
            row.setBackground(Ui.bg(0xFFF5F7FC, 14, a));
            row.setPadding(Ui.dp(a, 12), Ui.dp(a, 13), Ui.dp(a, 12), Ui.dp(a, 13));
            String label = optionText(o);
            if (label.isEmpty()) label = "(空选项)";
            TextView txt = Ui.text(a, label, 15, Ui.INK);
            row.addView(txt);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean correct = o.optBoolean("correct", false);
                    for (int k = 0; k < labels.length; k++) {
                        JSONObject ok = opts.optJSONObject(k);
                        if (ok == null || labels[k] == null) continue;
                        if (ok.optBoolean("correct", false)) {
                            labels[k].setBackground(Ui.bg(Ui.GREEN_SOFT, 14, a));
                        } else if (k == idx) {
                            labels[k].setBackground(Ui.bg(Ui.DANGER_SOFT, 14, a));
                        }
                    }
                    card.setTag(Boolean.TRUE);
                    if (cb != null) cb.onAnswered(correct);
                }
            });
            labels[i] = row;
            card.addView(row, Ui.matchWrap());
            Ui.margin(row, 0, 0, 0, 8, a);
        }
        return card;
    }
}
