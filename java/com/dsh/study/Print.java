package com.dsh.study;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.text.TextPaint;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 全局打印接口：把内容转成 PDF，交给系统打印服务。
 *
 * 用法：
 *   Print.print(activity, Print.paper(paperJson));
 *   Print.savePdf(context, Print.paper(paperJson), file);
 *
 * 文档结构（和 App 里其它 DSL 一致，都是 JSON）：
 *   {"title":"...", "subtitle":"...", "blocks":[
 *      {"type":"h1|h2|h3|p|note|item|option|hr|space|image", ...}]}
 */
public class Print {

    // A4，单位是 PDF 的点（1/72 英寸）
    static final int PAGE_W = 595;
    static final int PAGE_H = 842;
    static final int MARGIN = 48;
    static final int FOOTER = 40;

    // ------------------------------------------------------------ 对外接口

    /** 调起系统打印 */
    public static void print(final Context ctx, final JSONObject doc) {
        try {
            PrintManager pm = (PrintManager) ctx.getSystemService(Context.PRINT_SERVICE);
            if (pm == null) {
                Ui.toast(ctx, "这台设备没有打印服务");
                return;
            }
            final List<Line> lines = flatten(ctx, doc);
            if (lines.isEmpty()) {
                Ui.toast(ctx, "没有可打印的内容");
                return;
            }
            final List<Page> pages = paginate(lines);
            String raw = doc.optString("title", "文档");
            final String name = raw.length() > 40 ? raw.substring(0, 40) : raw;

            PrintDocumentAdapter adapter = new PrintDocumentAdapter() {
                @Override
                public void onLayout(PrintAttributes oldAttrs, PrintAttributes newAttrs,
                                     CancellationSignal signal, LayoutResultCallback callback,
                                     Bundle extras) {
                    if (signal != null && signal.isCanceled()) {
                        callback.onLayoutCancelled();
                        return;
                    }
                    PrintDocumentInfo info = new PrintDocumentInfo.Builder(name + ".pdf")
                            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                            .setPageCount(pages.size())
                            .build();
                    callback.onLayoutFinished(info, true);
                }

                @Override
                public void onWrite(PageRange[] ranges, ParcelFileDescriptor dest,
                                    CancellationSignal signal, WriteResultCallback callback) {
                    PdfDocument pdf = new PdfDocument();
                    try {
                        for (int i = 0; i < pages.size(); i++) {
                            PdfDocument.PageInfo pi = new PdfDocument.PageInfo.Builder(
                                    PAGE_W, PAGE_H, i + 1).create();
                            PdfDocument.Page page = pdf.startPage(pi);
                            drawPage(ctx, page.getCanvas(), pages.get(i), i + 1, pages.size());
                            pdf.finishPage(page);
                        }
                        FileOutputStream fos = new FileOutputStream(dest.getFileDescriptor());
                        pdf.writeTo(fos);
                        fos.flush();
                        fos.close();
                        callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
                    } catch (Exception e) {
                        callback.onWriteFailed(String.valueOf(e.getMessage()));
                    } finally {
                        pdf.close();
                    }
                }
            };

            pm.print(name, adapter, new PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .build());
        } catch (Exception e) {
            Ui.toast(ctx, "打印失败：" + e.getMessage());
        }
    }

    /** 生成 PDF 文件（可分享/保存） */
    public static File savePdf(Context ctx, JSONObject doc, File out) throws Exception {
        List<Line> lines = flatten(ctx, doc);
        List<Page> pages = paginate(lines);
        PdfDocument pdf = new PdfDocument();
        try {
            for (int i = 0; i < pages.size(); i++) {
                PdfDocument.PageInfo pi = new PdfDocument.PageInfo.Builder(
                        PAGE_W, PAGE_H, i + 1).create();
                PdfDocument.Page page = pdf.startPage(pi);
                drawPage(ctx, page.getCanvas(), pages.get(i), i + 1, pages.size());
                pdf.finishPage(page);
            }
            File parent = out.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            FileOutputStream fos = new FileOutputStream(out);
            pdf.writeTo(fos);
            fos.flush();
            fos.close();
            return out;
        } finally {
            pdf.close();
        }
    }

    // ------------------------------------------------------------ 文档生成

    /** 试卷 */
    public static JSONObject paper(JSONObject paper) throws Exception {
        JSONObject doc = new JSONObject();
        doc.put("title", paper.optString("title", "测验"));

        JSONArray blocks = new JSONArray();
        blocks.put(new JSONObject().put("type", "h1")
                .put("text", paper.optString("title", "测验")));
        blocks.put(new JSONObject().put("type", "note")
                .put("text", "姓名 __________　班级 __________　得分 __________"));
        blocks.put(new JSONObject().put("type", "space").put("h", 6));

        JSONArray secs = paper.optJSONArray("sections");
        for (int s = 0; secs != null && s < secs.length(); s++) {
            JSONObject sec = secs.optJSONObject(s);
            if (sec == null) continue;
            blocks.put(new JSONObject().put("type", "h2")
                    .put("text", sec.optString("name", "")));

            JSONArray parts = sec.optJSONArray("parts");
            for (int p = 0; parts != null && p < parts.length(); p++) {
                JSONObject part = parts.optJSONObject(p);
                if (part == null) continue;
                blocks.put(new JSONObject().put("type", "h3")
                        .put("text", part.optString("name", "")));

                String passage = part.optString("passage", "");
                if (!passage.isEmpty()) {
                    blocks.put(new JSONObject().put("type", "passage")
                            .put("text", passage));
                }

                JSONArray items = part.optJSONArray("items");
                for (int i = 0; items != null && i < items.length(); i++) {
                    JSONObject it = items.optJSONObject(i);
                    if (it == null) continue;
                    blocks.put(new JSONObject().put("type", "item")
                            .put("index", i + 1)
                            .put("text", it.optString("q", ""))
                            .put("score", it.optInt("score", 0)));

                    JSONArray opts = it.optJSONArray("options");
                    if (opts != null) {
                        for (int k = 0; k < opts.length(); k++) {
                            blocks.put(new JSONObject().put("type", "option")
                                    .put("letter", String.valueOf((char) ('A' + k)))
                                    .put("text", opts.optString(k, "")));
                        }
                    } else {
                        blocks.put(new JSONObject().put("type", "blank"));
                    }
                    blocks.put(new JSONObject().put("type", "space").put("h", 4));
                }
            }
        }

        // 答案页
        blocks.put(new JSONObject().put("type", "pagebreak"));
        blocks.put(new JSONObject().put("type", "h2").put("text", "参考答案"));
        for (int s = 0; secs != null && s < secs.length(); s++) {
            JSONObject sec = secs.optJSONObject(s);
            if (sec == null) continue;
            JSONArray parts = sec.optJSONArray("parts");
            for (int p = 0; parts != null && p < parts.length(); p++) {
                JSONObject part = parts.optJSONObject(p);
                if (part == null) continue;
                JSONArray items = part.optJSONArray("items");
                for (int i = 0; items != null && i < items.length(); i++) {
                    JSONObject it = items.optJSONObject(i);
                    if (it == null) continue;
                    String ans;
                    JSONArray opts = it.optJSONArray("options");
                    if (opts != null) {
                        int idx = it.optInt("answer", -1);
                        ans = idx >= 0 && idx < opts.length()
                                ? String.valueOf((char) ('A' + idx)) : "";
                    } else {
                        ans = it.optString("answer", "");
                    }
                    blocks.put(new JSONObject().put("type", "note")
                            .put("text", part.optString("name", "") + " " + (i + 1)
                                    + "．" + ans));
                }
            }
        }

        doc.put("blocks", blocks);
        return doc;
    }

    /** 数学同类练习：题目 + 图形 + 答案页 */
    public static JSONObject mathPaper(JSONObject result) throws Exception {
        JSONObject doc = new JSONObject();
        String kind = result.optString("kindName", "同类练习");
        String title = "数学练习 · " + kind;
        doc.put("title", title);

        JSONArray blocks = new JSONArray();
        blocks.put(new JSONObject().put("type", "h1").put("text", title));
        blocks.put(new JSONObject().put("type", "note")
                .put("text", "姓名 __________　日期 __________　得分 __________"));

        JSONArray ps = result.optJSONArray("practices");
        if (ps == null) ps = new JSONArray();
        blocks.put(new JSONObject().put("type", "space").put("h", 6));

        for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p == null) continue;
            blocks.put(new JSONObject().put("type", "item")
                    .put("index", i + 1).put("text", p.optString("stem", "")));

            String png = p.optString("figurePng", "");
            if (!png.isEmpty() && new File(png).exists()) {
                blocks.put(new JSONObject().put("type", "image").put("path", png));
            } else if (p.optJSONObject("figure") != null) {
                blocks.put(new JSONObject().put("type", "note")
                        .put("text", "（图形见手机）"));
            }
            blocks.put(new JSONObject().put("type", "blank"));
            blocks.put(new JSONObject().put("type", "space").put("h", 8));
        }

        // 答案页
        blocks.put(new JSONObject().put("type", "pagebreak"));
        blocks.put(new JSONObject().put("type", "h2").put("text", "参考答案"));
        for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p == null) continue;
            blocks.put(new JSONObject().put("type", "item")
                    .put("index", i + 1).put("text", p.optString("answer", "")));
            String sol = p.optString("solution", "");
            if (!sol.isEmpty()) {
                blocks.put(new JSONObject().put("type", "note").put("text", sol));
            }
        }

        doc.put("blocks", blocks);
        return doc;
    }

    /** 古诗文 */
    public static JSONObject poem(JSONObject text) throws Exception {
        JSONObject doc = new JSONObject();
        doc.put("title", text.optString("title", "古诗文"));

        JSONArray blocks = new JSONArray();
        blocks.put(new JSONObject().put("type", "h1").put("text",
                text.optString("title", "")));
        String meta = (text.optString("dynasty") + " · " + text.optString("author")).trim();
        if (!meta.equals("·")) {
            blocks.put(new JSONObject().put("type", "center").put("text", meta));
        }
        blocks.put(new JSONObject().put("type", "space").put("h", 10));

        JSONArray lines = text.optJSONArray("lines");
        boolean prose = "prose".equals(text.optString("type", "poem"));
        for (int i = 0; lines != null && i < lines.length(); i++) {
            JSONObject l = lines.optJSONObject(i);
            if (l == null) continue;
            if (prose) {
                blocks.put(new JSONObject().put("type", "p")
                        .put("text", l.optString("text", "")));
            } else {
                blocks.put(new JSONObject().put("type", "verse")
                        .put("text", l.optString("text", ""))
                        .put("pinyin", l.optString("pinyin", "")));
            }
        }

        String ctx = text.optString("context", "");
        if (!ctx.isEmpty()) {
            blocks.put(new JSONObject().put("type", "space").put("h", 8));
            blocks.put(new JSONObject().put("type", "h3").put("text", "创作背景"));
            blocks.put(new JSONObject().put("type", "p").put("text", ctx));
        }

        String tr = text.optString("translation", "");
        if (!tr.isEmpty()) {
            blocks.put(new JSONObject().put("type", "h3").put("text", "译文"));
            blocks.put(new JSONObject().put("type", "p").put("text", tr));
        }

        JSONArray notes = text.optJSONArray("notes");
        if (notes != null && notes.length() > 0) {
            blocks.put(new JSONObject().put("type", "h3").put("text", "注释"));
            for (int i = 0; i < notes.length(); i++) {
                JSONObject n = notes.optJSONObject(i);
                if (n == null) continue;
                blocks.put(new JSONObject().put("type", "kv")
                        .put("k", n.optString("word", ""))
                        .put("v", n.optString("meaning", "")));
            }
        }

        doc.put("blocks", blocks);
        return doc;
    }

    /** 教案（按屏输出） */
    public static JSONObject lesson(JSONObject lesson, String unitTitle) throws Exception {
        JSONObject doc = new JSONObject();
        String title = "教案 · " + (unitTitle == null || unitTitle.isEmpty() ? "课堂" : unitTitle);
        doc.put("title", title);

        JSONArray blocks = new JSONArray();
        blocks.put(new JSONObject().put("type", "h1").put("text", title));
        String goal = lesson.optString("goal", "");
        if (!goal.isEmpty()) {
            blocks.put(new JSONObject().put("type", "note").put("text", "目标：" + goal));
        }
        blocks.put(new JSONObject().put("type", "space").put("h", 8));

        JSONArray steps = lesson.optJSONArray("steps");
        for (int i = 0; steps != null && i < steps.length(); i++) {
            JSONObject step = steps.optJSONObject(i);
            if (step == null) continue;
            blocks.put(new JSONObject().put("type", "h3")
                    .put("text", "第 " + (i + 1) + " 屏 · "
                            + phaseName(step.optString("phase", ""))));

            String say = step.optString("say", "");
            if (!say.isEmpty()) {
                blocks.put(new JSONObject().put("type", "p").put("text", "教师：" + say));
            }

            JSONArray show = step.optJSONArray("show");
            for (int k = 0; show != null && k < show.length(); k++) {
                JSONObject b = show.optJSONObject(k);
                if (b == null) continue;
                blocks.put(blockOf(b));
            }
            blocks.put(new JSONObject().put("type", "space").put("h", 6));
        }

        doc.put("blocks", blocks);
        return doc;
    }

    static JSONObject blockOf(JSONObject b) throws Exception {
        String type = b.optString("type", "");
        JSONObject o = new JSONObject();
        switch (type) {
            case "title":
                o.put("type", "h2").put("text", b.optString("text", ""));
                break;
            case "word":
                o.put("type", "kv").put("k", b.optString("w", ""))
                        .put("v", b.optString("zh", ""));
                break;
            case "sentence":
                o.put("type", "p").put("text", b.optString("en", "")
                        + (b.optString("zh", "").isEmpty() ? "" : "　（" + b.optString("zh") + "）"));
                break;
            case "target":
                o.put("type", "p").put("text", "跟读：" + b.optString("text", ""));
                break;
            case "choice":
                o.put("type", "p").put("text", b.optString("q", ""));
                JSONArray opts = b.optJSONArray("options");
                StringBuilder sb = new StringBuilder();
                for (int i = 0; opts != null && i < opts.length(); i++) {
                    JSONObject op = opts.optJSONObject(i);
                    if (op == null) continue;
                    if (sb.length() > 0) sb.append("　");
                    sb.append((char) ('A' + i)).append(". ").append(op.optString("text", ""));
                }
                if (sb.length() > 0) o.put("type", "option").put("letter", "")
                        .put("text", sb.toString().trim().isEmpty() ? "" : sb.toString());
                break;
            case "fill":
                o.put("type", "p").put("text", b.optString("q", "")
                        + "　答案：" + b.optString("answer", ""));
                break;
            case "text":
                o.put("type", "note").put("text", b.optString("text", ""));
                break;
            default:
                o.put("type", "note").put("text", "[" + type + "]");
        }
        return o;
    }

    static String phaseName(String p) {
        switch (p) {
            case "warmup":  return "开场";
            case "teach":   return "学新词";
            case "quiz":    return "小测";
            case "speak":   return "跟读";
            case "read":    return "阅读";
            case "summary": return "总结";
            default:        return p;
        }
    }

    // ------------------------------------------------------------ 排版

    static class Line {
        String text;
        int size;
        boolean bold;
        boolean center;
        int indent;
        int spaceAfter;
        int kind;        // 0 普通 / 1 分割线 / 2 图片 / 3 换页
        String image;
        int gap;         // 段前距
    }

    static class Page {
        List<Line> lines = new ArrayList<>();
    }

    static List<Line> flatten(Context ctx, JSONObject doc) {
        List<Line> out = new ArrayList<>();
        JSONArray blocks = doc.optJSONArray("blocks");
        for (int i = 0; blocks != null && i < blocks.length(); i++) {
            JSONObject b = blocks.optJSONObject(i);
            if (b == null) continue;
            String type = b.optString("type", "p");
            String text = b.optString("text", "");

            switch (type) {
                case "h1":
                    out.add(mk(text, 20, true, true, 0, 10, 14));
                    break;
                case "h2":
                    out.add(mk(text, 15, true, false, 0, 8, 10));
                    break;
                case "h3":
                    out.add(mk(text, 13, true, false, 0, 6, 8));
                    break;
                case "p":
                    out.add(mk(text, 11, false, false, 0, 4, 8));
                    break;
                case "note":
                    out.add(mk(text, 10, false, false, 0, 3, 6));
                    break;
                case "center":
                    out.add(mk(text, 10, false, true, 0, 4, 8));
                    break;
                case "verse": {
                    String py = b.optString("pinyin", "");
                    if (!py.isEmpty()) out.add(mk(py, 9, false, true, 0, 1, 0));
                    out.add(mk(text, 13, false, true, 0, 2, 8));
                    break;
                }
                case "passage":
                    out.add(mk(text, 10, false, false, 12, 6, 10));
                    break;
                case "item": {
                    String t = b.optInt("index", 0) + "．" + text;
                    int score = b.optInt("score", 0);
                    if (score > 0) t += "（" + score + " 分）";
                    out.add(mk(t, 11, false, false, 0, 3, 4));
                    break;
                }
                case "option":
                    out.add(mk("　" + b.optString("letter", "") + "．"
                            + b.optString("text", ""), 11, false, false, 20, 2, 3));
                    break;
                case "blank":
                    out.add(mk("　答：______________________________",
                            11, false, false, 12, 2, 6));
                    break;
                case "kv":
                    out.add(mk(b.optString("k", "") + "　" + b.optString("v", ""),
                            11, false, false, 0, 3, 5));
                    break;
                case "hr": {
                    Line l = mk("", 1, false, false, 0, 10, 10);
                    l.kind = 1;
                    out.add(l);
                    break;
                }
                case "space": {
                    Line l = mk("", 1, false, false, 0, 0, 0);
                    l.kind = 4;
                    l.gap = b.optInt("h", 8);
                    out.add(l);
                    break;
                }
                case "pagebreak": {
                    Line l = mk("", 1, false, false, 0, 0, 0);
                    l.kind = 3;
                    out.add(l);
                    break;
                }
                case "image": {
                    Line l = mk("", 1, false, false, 0, 6, 6);
                    l.kind = 2;
                    l.image = b.optString("path", "");
                    out.add(l);
                    break;
                }
                default:
                    if (!text.isEmpty()) out.add(mk(text, 11, false, false, 0, 4, 8));
            }
        }
        return out;
    }

    static Line mk(String text, float size, boolean bold, boolean center,
                   int indent, int spaceAfter, int gap) {
        Line l = new Line();
        l.text = text;
        l.size = Math.round(size);
        l.bold = bold;
        l.center = center;
        l.indent = indent;
        l.spaceAfter = spaceAfter;
        l.kind = 0;
        l.gap = gap;
        return l;
    }

    /** 把行切成页：按真实折行后的行数算高度，避免串页 */
    static List<Page> paginate(List<Line> lines) {
        List<Page> pages = new ArrayList<>();
        Page cur = new Page();
        int y = MARGIN;
        int limit = PAGE_H - MARGIN - FOOTER;
        float contentW = PAGE_W - 2f * MARGIN;
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        for (Line l : lines) {
            if (l.kind == 3) {
                pages.add(cur);
                cur = new Page();
                y = MARGIN;
                continue;
            }
            if (l.kind == 4) {
                y += l.gap;
                continue;
            }

            int h;
            if (l.kind == 1) {
                h = 12;
            } else if (l.kind == 2) {
                h = 140;
            } else {
                p.setTextSize(l.size);
                int n = wrap(l.text, p, contentW - l.indent).size();
                h = n * (l.size + 4) + l.spaceAfter;
            }

            if (y + l.gap + h > limit && !cur.lines.isEmpty()) {
                pages.add(cur);
                cur = new Page();
                y = MARGIN;
            }
            y += l.gap;
            cur.lines.add(l);
            y += h;
        }
        if (!cur.lines.isEmpty()) pages.add(cur);
        return pages;
    }

    // ------------------------------------------------------------ 绘制

    static void drawPage(Context ctx, Canvas canvas, Page page, int pageNo, int total) {
        canvas.drawColor(Color.WHITE);

        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);

        float y = MARGIN;
        int limit = PAGE_H - MARGIN - FOOTER;
        float contentW = PAGE_W - 2f * MARGIN;

        for (Line l : page.lines) {
            if (l.kind == 1) {
                p.setStrokeWidth(0.8f);
                canvas.drawLine(MARGIN, y + 4, PAGE_W - MARGIN, y + 4, p);
                y += 12;
                continue;
            }
            if (l.kind == 4) {
                y += l.gap;
                continue;
            }
            if (l.kind == 2) {
                Bitmap bm = null;
                try {
                    bm = BitmapFactory.decodeFile(l.image);
                } catch (Exception ignored) {
                }
                if (bm != null) {
                    float w = contentW;
                    float h = bm.getHeight() * w / bm.getWidth();
                    if (h > 140) {
                        h = 140;
                        w = bm.getWidth() * h / bm.getHeight();
                    }
                    canvas.drawBitmap(bm, null,
                            new RectF(MARGIN + (contentW - w) / 2, y + 4,
                                    MARGIN + (contentW - w) / 2 + w, y + 4 + h), p);
                }
                y += 140;
                continue;
            }

            y += l.gap;
            p.setTextSize(l.size);
            p.setTypeface(l.bold
                    ? Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    : Typeface.DEFAULT);

            List<String> wrapped = wrap(l.text, p, contentW - l.indent);
            for (int i = 0; i < wrapped.size(); i++) {
                if (y + l.size > limit) break;
                String s = wrapped.get(i);
                float x = MARGIN + l.indent;
                if (l.center) {
                    x = MARGIN + (contentW - p.measureText(s)) / 2f;
                }
                canvas.drawText(s, x, y + l.size, p);
                y += l.size + 4;
            }
            y += l.spaceAfter;
        }

        // 页脚
        p.setTextSize(8.5f);
        p.setColor(Color.GRAY);
        String foot = pageNo + " / " + total;
        canvas.drawText(foot, PAGE_W - MARGIN - p.measureText(foot), PAGE_H - 26, p);
    }

    /** 按宽度折行，中文按字、英文按词 */
    static List<String> wrap(String text, Paint p, float maxW) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            out.add("");
            return out;
        }
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            cur.append(c);
            if (p.measureText(cur.toString()) > maxW) {
                if (cur.length() > 1) {
                    cur.setLength(cur.length() - 1);
                    out.add(cur.toString());
                    cur.setLength(0);
                    cur.append(c);
                } else {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }
}
