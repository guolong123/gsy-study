package com.dsh.study;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 几何图形渲染器：把图形 DSL 画出来。
 *
 * 支持的图形：
 *   {"type":"grid","cols":6,"rows":4,"fills":[[0,1],[1,1]],"labels":{"1,1":"3"}}
 *   {"type":"bricks","levels":[3,2,2,1,1,1],"labels":true}
 *   {"type":"polygon","points":[[0,0],[3,0],[3,1],[1,1],[1,3],[0,3]],"grid":true}
 *   {"type":"steps","steps":[[2,0],[1,1],[2,1]]}
 *
 * 渲染器不认识就画一个「图形无法显示」，绝不抛异常。
 */
public class FigureView extends View {

    static final int LINE = 0xFF4A4A5A;
    static final int FILL = 0xFFDCE6FB;
    static final int INK = 0xFF2B2733;

    JSONObject fig;
    boolean painted = false;    // 是否渲染涂色（看答案时打开）
    boolean exploded = false;   // 拆开看
    float yaw = -0.6f, pitch = 0.45f;
    float lastX, lastY;
    boolean dragging = false;

    // 几何缓存：拖动时只有投影要重算，方块和面不用每次重建
    private java.util.List<Face> geoCache;
    private String geoKey;
    private final Paint facePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path facePath = new Path();
    private final java.util.List<Face> visibleBuf = new java.util.ArrayList<>();
    Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    public FigureView(Context c) {
        super(c);
        init();
    }

    public FigureView(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    void init() {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(1.6f));
        line.setColor(LINE);

        fill.setStyle(Paint.Style.FILL);
        fill.setColor(FILL);

        text.setColor(INK);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
    }

    public void setFigure(JSONObject f) {
        this.fig = f;
        requestLayout();
        invalidate();
    }

    public JSONObject getFigure() {
        return fig;
    }

    /** 看答案时把涂色显示出来 */
    public void setPainted(boolean b) {
        painted = b;
        invalidate();
    }

    /** 拆成一个个小方块 */
    public void setExploded(boolean b) {
        exploded = b;
        invalidate();
    }

    public boolean isExploded() {
        return exploded;
    }

    /** 把颜色按比例调浅，factor 越大越浅 */
    static int lighten(int color, float factor) {
        int r = (int) (Color.red(color) + (255 - Color.red(color)) * factor);
        int g = (int) (Color.green(color) + (255 - Color.green(color)) * factor);
        int b = (int) (Color.blue(color) + (255 - Color.blue(color)) * factor);
        return Color.argb(Color.alpha(color), r, g, b);
    }

    float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (w == 0) w = (int) dp(280);
        int h = (int) dp(height());
        setMeasuredDimension(w, h);
    }

    /** 粗略估计需要的高度 */
    float height() {
        if (fig == null) return 60;
        String t = fig.optString("type", "");
        switch (t) {
            case "grid": {
                int rows = Math.max(1, fig.optInt("rows", 1));
                return Math.min(320, rows * 34 + 20);
            }
            case "bricks": {
                JSONArray lv = fig.optJSONArray("levels");
                int n = lv == null ? 3 : Math.max(1, lv.length());
                return Math.min(320, n * 30 + 24);
            }
            case "polygon":
            case "steps":
                return 260;
            case "cube":
                return Math.min(300, 90 + fig.optInt("n", 3) * 34);
            case "shapes": {
                JSONArray rows = fig.optJSONArray("rows");
                int n = rows == null ? 1 : Math.max(1, rows.length());
                return Math.min(300, 50 + n * 52);
            }
            case "canvas":
            case "path": {
                JSONArray mv = fig.optJSONArray("moves");
                return Math.min(300, 60 + (mv == null ? 8 : mv.length()) * 6);
            }
            default:
                return 70;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (fig == null) {
            drawTip(c, "（没有图形）");
            return;
        }
        try {
            switch (fig.optString("type", "")) {
                case "grid":
                    drawGrid(c);
                    break;
                case "bricks":
                    drawBricks(c);
                    break;
                case "polygon":
                    drawPolygon(c);
                    break;
                case "steps":
                    drawSteps(c);
                    break;
                case "cube":
                case "isometric":
                    drawCube(c);
                    break;
                case "path":
                    drawPathFigure(c);
                    break;
                case "canvas":
                    drawCanvas(c);
                    break;
                case "shapes":
                    drawShapes(c);
                    break;
                default:
                    drawTip(c, "（不支持的图形：" + fig.optString("type") + "）");
            }
        } catch (Exception e) {
            drawTip(c, "（图形数据有误）");
        }
    }

    /** "red" / "#C0392B" / "#80FF0000" → 颜色 */
    static int colorOf(String name, int fallback) {
        if (name == null || name.trim().isEmpty()) return fallback;
        String n = name.trim().toLowerCase();
        switch (n) {
            case "red":    return 0xFFE74C3C;
            case "blue":   return 0xFF3B82F6;
            case "green":  return 0xFF27AE60;
            case "yellow": return 0xFFF1C40F;
            case "orange": return 0xFFF39C12;
            case "purple": return 0xFF8E6BC7;
            case "pink":   return 0xFFE84393;
            case "gray":
            case "grey":   return 0xFF95A5A6;
            case "black":  return 0xFF34495E;
            default:
                try {
                    if (n.startsWith("#")) {
                        String hex = n.substring(1);
                        if (hex.length() == 8) {
                            long v = Long.parseLong(hex, 16);
                            return (int) v;
                        }
                        if (hex.length() == 6) {
                            return 0xFF000000 | (int) Long.parseLong(hex, 16);
                        }
                    }
                } catch (Exception ignored) {
                }
                return fallback;
        }
    }

    void drawTip(Canvas c, String s) {
        text.setTextSize(dp(12));
        text.setColor(0xFF9AA0AE);
        c.drawText(s, getWidth() / 2f, getHeight() / 2f, text);
        text.setColor(INK);
    }

    // ------------------------------------------------------------ 方格

    void drawGrid(Canvas c) {
        int cols = Math.max(1, fig.optInt("cols", 4));
        int rows = Math.max(1, fig.optInt("rows", 4));
        float cell = Math.min(Math.min((getWidth() - dp(24)) / cols,
                (getHeight() - dp(16)) / rows), dp(38));
        float w = cell * cols;
        float h = cell * rows;
        float ox = (getWidth() - w) / 2f;
        float oy = (getHeight() - h) / 2f;

        // 填充格
        JSONArray fills = fig.optJSONArray("fills");
        for (int i = 0; fills != null && i < fills.length(); i++) {
            JSONArray cell2 = fills.optJSONArray(i);
            if (cell2 == null || cell2.length() < 2) continue;
            int cx = cell2.optInt(0);
            int cy = cell2.optInt(1);
            c.drawRect(ox + cx * cell, oy + cy * cell,
                    ox + (cx + 1) * cell, oy + (cy + 1) * cell, fill);
        }

        // 网格线
        for (int i = 0; i <= cols; i++) {
            c.drawLine(ox + i * cell, oy, ox + i * cell, oy + h, line);
        }
        for (int j = 0; j <= rows; j++) {
            c.drawLine(ox, oy + j * cell, ox + w, oy + j * cell, line);
        }

        // 格子里的文字
        JSONObject labels = fig.optJSONObject("labels");
        if (labels != null) {
            text.setTextSize(cell * 0.42f);
            text.setColor(INK);
            for (java.util.Iterator<String> it = labels.keys(); it.hasNext(); ) {
                String key = it.next();
                String[] xy = key.split("[,\\s]+");
                if (xy.length < 2) continue;
                int cx, cy;
                try {
                    cx = Integer.parseInt(xy[0]);
                    cy = Integer.parseInt(xy[1]);
                } catch (Exception e) {
                    continue;
                }
                float tx = ox + (cx + 0.5f) * cell;
                float ty = oy + (cy + 0.5f) * cell + cell * 0.15f;
                c.drawText(labels.optString(key, ""), tx, ty, text);
            }
        }
    }

    // ------------------------------------------------------------ 砖墙

    void drawBricks(Canvas c) {
        JSONArray lv = fig.optJSONArray("levels");
        if (lv == null || lv.length() == 0) {
            drawTip(c, "（砖墙没有层数）");
            return;
        }
        int n = lv.length();
        int maxBricks = 1;
        for (int i = 0; i < n; i++) maxBricks = Math.max(maxBricks, lv.optInt(i, 1));

        float bw = Math.min(dp(58), (getWidth() - dp(48)) / Math.max(1, maxBricks + 1));
        float bh = Math.min(dp(28), (getHeight() - dp(16)) / Math.max(1, n));
        float totalW = bw * (maxBricks + 1);
        float ox = (getWidth() - totalW) / 2f;
        float oy = getHeight() - dp(10) - bh * n;

        // 从下往上画
        for (int i = 0; i < n; i++) {
            int count = lv.optInt(i, 1);
            float y = oy + (n - 1 - i) * bh;
            // 交错：奇数层整体右移半块
            float shift = (i % 2 == 1) ? bw / 2f : 0;

            for (int k = 0; k < count; k++) {
                float x = ox + shift + k * bw;
                if (x + bw > getWidth() - dp(6)) break;
                RectF r = new RectF(x, y, x + bw, y + bh);
                c.drawRect(r, line);
            }
        }

        // 层号标注
        if (fig.optBoolean("labels", true)) {
            text.setTextSize(Math.min(dp(10), bh * 0.6f));
            text.setColor(0xFF7A8194);
            text.setTextAlign(Paint.Align.RIGHT);
            for (int i = 0; i < n; i++) {
                float y = oy + (n - 1 - i) * bh + bh * 0.7f;
                c.drawText("第" + (i + 1) + "层", ox - dp(4), y, text);
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(INK);
        }
    }

    // ------------------------------------------------------------ 多边形（带网格）

    void drawPolygon(Canvas c) {
        JSONArray pts = fig.optJSONArray("points");
        if (pts == null || pts.length() < 3) {
            drawTip(c, "（多边形顶点不足）");
            return;
        }
        // 求包围盒
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < pts.length(); i++) {
            JSONArray p = pts.optJSONArray(i);
            if (p == null || p.length() < 2) continue;
            float x = (float) p.optDouble(0);
            float y = (float) p.optDouble(1);
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
        }
        if (minX > maxX) {
            drawTip(c, "（多边形数据无效）");
            return;
        }

        int gw = Math.max(1, Math.round(maxX - minX));
        int gh = Math.max(1, Math.round(maxY - minY));
        float cell = Math.min((getWidth() - dp(40)) / (gw + 1),
                (getHeight() - dp(30)) / (gh + 1));
        float w = cell * gw;
        float h = cell * gh;
        float ox = (getWidth() - w) / 2f;
        float oy = (getHeight() - h) / 2f;

        // 网格
        if (fig.optBoolean("grid", true)) {
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setStyle(Paint.Style.STROKE);
            g.setStrokeWidth(dp(0.7f));
            g.setColor(0xFFD5DAE4);
            for (int i = 0; i <= gw; i++) {
                c.drawLine(ox + i * cell, oy, ox + i * cell, oy + h, g);
            }
            for (int j = 0; j <= gh; j++) {
                c.drawLine(ox, oy + j * cell, ox + w, oy + j * cell, g);
            }
        }

        // 多边形
        boolean closed = fig.optBoolean("closed", true);
        boolean doFill = fig.optBoolean("fill", !closed ? false : true);
        boolean doOutline = fig.optBoolean("outline", true);

        Path path = new Path();
        for (int i = 0; i < pts.length(); i++) {
            JSONArray p = pts.optJSONArray(i);
            float x = ox + (float) p.optDouble(0) * cell;
            float y = oy + (float) p.optDouble(1) * cell;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        if (closed) path.close();

        // 周长题只描边，不填充
        if (doFill) {
            Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
            soft.setStyle(Paint.Style.FILL);
            soft.setColor(closed ? 0x334E7AC8 : 0x1A4E7AC8);
            c.drawPath(path, soft);
        }

        if (doOutline) {
            Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(dp(closed ? 2.4f : 2.8f));
            edge.setStrokeCap(Paint.Cap.ROUND);
            edge.setStrokeJoin(Paint.Join.ROUND);
            edge.setColor(0xFF2F5FA8);
            c.drawPath(path, edge);

            // 顶点小圆点，方便数「几条线段」
            if (fig.optBoolean("dots", false)) {
                Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
                dot.setStyle(Paint.Style.FILL);
                dot.setColor(0xFF2F5FA8);
                for (int i = 0; i < pts.length(); i++) {
                    JSONArray p = pts.optJSONArray(i);
                    c.drawCircle(ox + (float) p.optDouble(0) * cell,
                            oy + (float) p.optDouble(1) * cell, dp(2.6f), dot);
                }
            }
        }
    }

    // ------------------------------------------------------------ 图形排列（自动排版）

    /**
     * 找规律那种「一行一串图形」，位置由代码算，模型只管填格子。
     *
     * {"type":"shapes","rows":[
     *    ["sq","ci_d","tri","sq_d","ci","tri_d"],
     *    ["ci_d","tri","sq_d","ci","tri_d","sq"]],
     *  "labels":["第1组","第2组"]}
     *
     * 图形代号：sq 正方形 / ci 圆 / tri 三角形 / 空字符串表示留空
     * 加 _d 表示深色（填充满），如 sq_d；不加是空心
     * "?" 会画一个问号
     */
    void drawShapes(Canvas c) {
        JSONArray rows = fig.optJSONArray("rows");
        if (rows == null || rows.length() == 0) {
            drawTip(c, "（没有图形）");
            return;
        }
        int rowCount = rows.length();
        int colCount = 1;
        for (int r = 0; r < rowCount; r++) {
            JSONArray row = rows.optJSONArray(r);
            colCount = Math.max(colCount, row == null ? 0 : row.length());
        }

        JSONArray labels = fig.optJSONArray("labels");
        boolean hasLabel = labels != null && labels.length() > 0;
        float labelW = hasLabel ? 1.9f : 0f;

        float pad = dp(10);
        float cell = Math.min((getWidth() - pad * 2) / (colCount + labelW),
                (getHeight() - pad * 2) / rowCount);
        float totalW = (colCount + labelW) * cell;
        float totalH = rowCount * cell;
        float ox = (getWidth() - totalW) / 2f;
        float oy = (getHeight() - totalH) / 2f;

        Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
        mp.setStrokeJoin(Paint.Join.ROUND);
        mp.setStrokeCap(Paint.Cap.ROUND);
        mp.setStrokeWidth(Math.max(dp(1.6f), cell * 0.055f));

        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(INK);
        tp.setTextAlign(Paint.Align.CENTER);

        for (int r = 0; r < rowCount; r++) {
            float cy = oy + (r + 0.5f) * cell;

            if (hasLabel) {
                tp.setTextSize(cell * 0.30f);
                c.drawText(labels.optString(r, ""), ox + labelW * cell * 0.5f,
                        cy + tp.getTextSize() * 0.35f, tp);
            }

            JSONArray row = rows.optJSONArray(r);
            for (int k = 0; row != null && k < row.length(); k++) {
                String token = row.optString(k, "");
                if (token.isEmpty()) continue;
                float cx = ox + labelW * cell + (k + 0.5f) * cell;

                if ("?".equals(token)) {
                    tp.setTextSize(cell * 0.46f);
                    c.drawText("?", cx, cy + tp.getTextSize() * 0.35f, tp);
                    continue;
                }

                boolean dark = token.endsWith("_d");
                String shape = dark ? token.substring(0, token.length() - 2) : token;
                shape = shape.toLowerCase();

                mp.setStyle(dark ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                mp.setColor(0xFF2F3A52);

                float half = cell * 0.30f;
                switch (shape) {
                    case "sq":
                    case "square":
                    case "rect":
                        c.drawRect(cx - half, cy - half, cx + half, cy + half, mp);
                        break;
                    case "ci":
                    case "circle":
                        c.drawCircle(cx, cy, half, mp);
                        break;
                    case "tri":
                    case "triangle": {
                        Path p = new Path();
                        p.moveTo(cx, cy - half * 1.15f);
                        p.lineTo(cx + half * 1.15f, cy + half * 0.95f);
                        p.lineTo(cx - half * 1.15f, cy + half * 0.95f);
                        p.close();
                        c.drawPath(p, mp);
                        break;
                    }
                    default:
                        break;
                }
            }
        }
    }

    // ------------------------------------------------------------ 通用画布

    /**
     * 任意图形：用基础图元自由组合。
     *
     * {"type":"canvas","w":10,"h":3,"items":[
     *   {"s":"square","x":0.2,"y":1,"size":1,"fill":false},
     *   {"s":"circle","x":2,"y":1.5,"r":0.5,"fill":true},
     *   {"s":"triangle","x":3,"y":1,"w":1,"h":1,"fill":true},
     *   {"s":"text","x":6,"y":1.5,"text":"?"}]}
     *
     * 图元：square / rect / circle / triangle / line / poly / text / arrow
     * 通用属性：fill（是否填充）、color（#RRGGBB 或颜色名）、lw（线宽）
     */
    void drawCanvas(Canvas c) {
        float cw = (float) fig.optDouble("w", 10);
        float ch = (float) fig.optDouble("h", 3);
        if (cw <= 0) cw = 10;
        if (ch <= 0) ch = 3;

        float pad = dp(12);
        float scale = Math.min((getWidth() - pad * 2) / cw,
                (getHeight() - pad * 2) / ch);
        float ox = (getWidth() - cw * scale) / 2f;
        float oy = (getHeight() - ch * scale) / 2f;

        Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
        mp.setStrokeCap(Paint.Cap.ROUND);
        mp.setStrokeJoin(Paint.Join.ROUND);

        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(INK);
        tp.setTextAlign(Paint.Align.CENTER);

        JSONArray items = fig.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            String s = it.optString("s", it.optString("shape", ""));
            boolean filled = it.optBoolean("fill", false);
            int col = colorOf(it.optString("color", ""), 0xFF2F3A52);
            float lw = (float) it.optDouble("lw", 0.06);

            mp.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
            mp.setColor(col);
            mp.setStrokeWidth(Math.max(dp(1.2f), lw * scale));

            switch (s) {
                case "square":
                case "rect": {
                    float x = (float) it.optDouble("x", 0);
                    float y = (float) it.optDouble("y", 0);
                    float w = (float) it.optDouble("w", it.optDouble("size", 1));
                    float hh = (float) it.optDouble("h", it.optDouble("size", 1));
                    float l = ox + x * scale;
                    float t = oy + y * scale;
                    if (filled) {
                        c.drawRect(l, t, l + w * scale, t + hh * scale, mp);
                    } else {
                        c.drawRect(l, t, l + w * scale, t + hh * scale, mp);
                    }
                    break;
                }
                case "circle": {
                    float x = (float) it.optDouble("x", 0);
                    float y = (float) it.optDouble("y", 0);
                    float r = (float) it.optDouble("r", 0.5);
                    c.drawCircle(ox + x * scale, oy + y * scale, r * scale, mp);
                    break;
                }
                case "triangle": {
                    float x = (float) it.optDouble("x", 0);
                    float y = (float) it.optDouble("y", 0);
                    float w = (float) it.optDouble("w", 1);
                    float hh = (float) it.optDouble("h", 1);
                    Path p = new Path();
                    p.moveTo(ox + (x + w / 2f) * scale, oy + y * scale);
                    p.lineTo(ox + (x + w) * scale, oy + (y + hh) * scale);
                    p.lineTo(ox + x * scale, oy + (y + hh) * scale);
                    p.close();
                    c.drawPath(p, mp);
                    break;
                }
                case "line":
                case "arrow": {
                    float x1 = ox + (float) it.optDouble("x1", 0) * scale;
                    float y1 = oy + (float) it.optDouble("y1", 0) * scale;
                    float x2 = ox + (float) it.optDouble("x2", 1) * scale;
                    float y2 = oy + (float) it.optDouble("y2", 0) * scale;
                    c.drawLine(x1, y1, x2, y2, mp);
                    if ("arrow".equals(s)) {
                        Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
                        head.setStyle(Paint.Style.FILL);
                        head.setColor(col);
                        double ang = Math.atan2(y2 - y1, x2 - x1);
                        float a = (float) (dp(6) + 2);
                        Path hp = new Path();
                        hp.moveTo(x2, y2);
                        hp.lineTo(x2 - a * (float) Math.cos(ang - 0.4),
                                y2 - a * (float) Math.sin(ang - 0.4));
                        hp.lineTo(x2 - a * (float) Math.cos(ang + 0.4),
                                y2 - a * (float) Math.sin(ang + 0.4));
                        hp.close();
                        c.drawPath(hp, head);
                    }
                    break;
                }
                case "poly": {
                    JSONArray pts = it.optJSONArray("points");
                    if (pts == null || pts.length() < 2) break;
                    Path p = new Path();
                    for (int k = 0; k < pts.length(); k++) {
                        JSONArray q = pts.optJSONArray(k);
                        if (q == null || q.length() < 2) continue;
                        float px = ox + (float) q.optDouble(0) * scale;
                        float py = oy + (float) q.optDouble(1) * scale;
                        if (k == 0) p.moveTo(px, py);
                        else p.lineTo(px, py);
                    }
                    if (it.optBoolean("closed", false)) p.close();
                    c.drawPath(p, mp);
                    break;
                }
                case "text": {
                    tp.setTextSize((float) it.optDouble("size", 0.7) * scale);
                    tp.setColor(col);
                    tp.setFakeBoldText(it.optBoolean("bold", false));
                    float x = ox + (float) it.optDouble("x", 0) * scale;
                    float y = oy + (float) it.optDouble("y", 0) * scale;
                    c.drawText(it.optString("text", ""), x,
                            y + tp.getTextSize() * 0.35f, tp);
                    break;
                }
                default:
                    break;
            }
        }
    }

    // ------------------------------------------------------------ 按方向描轮廓

    /**
     * 沿着格子走一圈：起点 + 一串「方向 + 格数」。
     *
     * {"type":"path","start":[1,1],
     *  "moves":[["R",3],["D",1],["DR",1],["D",1],["L",2]],
     *  "closed":true,"dots":true}
     *
     * 方向：R 右 / L 左 / D 下 / U 上
     *       DR 右下 / DL 左下 / UR 右上 / UL 左上（斜走 len 格对角线）
     */
    void drawPathFigure(Canvas c) {
        java.util.List<float[]> pts = pathPoints(fig);
        if (pts.size() < 2) {
            drawTip(c, "（轮廓点不够）");
            return;
        }

        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (float[] p : pts) {
            minX = Math.min(minX, p[0]);
            maxX = Math.max(maxX, p[0]);
            minY = Math.min(minY, p[1]);
            maxY = Math.max(maxY, p[1]);
        }
        int gw = Math.max(1, Math.round(maxX - minX));
        int gh = Math.max(1, Math.round(maxY - minY));
        float cell = Math.min((getWidth() - dp(40)) / (gw + 1),
                (getHeight() - dp(30)) / (gh + 1));
        float ox = (getWidth() - cell * gw) / 2f - minX * cell;
        float oy = (getHeight() - cell * gh) / 2f - minY * cell;

        // 背景网格
        if (fig.optBoolean("grid", true)) {
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setStyle(Paint.Style.STROKE);
            g.setStrokeWidth(dp(0.7f));
            g.setColor(0xFFD5DAE4);
            for (int i = 0; i <= gw; i++) {
                c.drawLine(ox + (minX + i) * cell, oy + minY * cell,
                        ox + (minX + i) * cell, oy + (minY + gh) * cell, g);
            }
            for (int j = 0; j <= gh; j++) {
                c.drawLine(ox + minX * cell, oy + (minY + j) * cell,
                        ox + (minX + gw) * cell, oy + (minY + j) * cell, g);
            }
        }

        boolean closed = fig.optBoolean("closed", true);
        Path path = new Path();
        path.moveTo(ox + pts.get(0)[0] * cell, oy + pts.get(0)[1] * cell);
        for (int i = 1; i < pts.size(); i++) {
            path.lineTo(ox + pts.get(i)[0] * cell, oy + pts.get(i)[1] * cell);
        }
        if (closed) path.close();

        if (fig.optBoolean("fill", false)) {
            Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
            soft.setStyle(Paint.Style.FILL);
            soft.setColor(0x334E7AC8);
            c.drawPath(path, soft);
        }

        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(dp(2.8f));
        edge.setStrokeCap(Paint.Cap.ROUND);
        edge.setStrokeJoin(Paint.Join.ROUND);
        edge.setColor(0xFF2F5FA8);
        c.drawPath(path, edge);

        if (fig.optBoolean("dots", true)) {
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setStyle(Paint.Style.FILL);
            dot.setColor(0xFF2F5FA8);
            for (float[] p : pts) {
                c.drawCircle(ox + p[0] * cell, oy + p[1] * cell, dp(2.8f), dot);
            }
        }
    }

    /** 把 start + moves 展开成折线点 */
    static java.util.List<float[]> pathPoints(JSONObject f) {
        java.util.List<float[]> out = new java.util.ArrayList<>();
        JSONArray start = f.optJSONArray("start");
        float x = start == null || start.length() < 2 ? 0 : (float) start.optDouble(0);
        float y = start == null || start.length() < 2 ? 0 : (float) start.optDouble(1);
        out.add(new float[]{x, y});

        JSONArray moves = f.optJSONArray("moves");
        for (int i = 0; moves != null && i < moves.length(); i++) {
            JSONArray mv = moves.optJSONArray(i);
            if (mv == null || mv.length() < 2) continue;
            String dir = mv.optString(0, "").toUpperCase();
            float len = (float) mv.optDouble(1, 1);
            float dx = 0, dy = 0;
            switch (dir) {
                case "R":  dx = 1;  break;
                case "L":  dx = -1; break;
                case "D":  dy = 1;  break;
                case "U":  dy = -1; break;
                case "DR": dx = 1;  dy = 1;  break;
                case "DL": dx = -1; dy = 1;  break;
                case "UR": dx = 1;  dy = -1; break;
                case "UL": dx = -1; dy = -1; break;
                default:   continue;
            }
            x += dx * len;
            y += dy * len;
            out.add(new float[]{x, y});
        }
        return out;
    }

    // ------------------------------------------------------------ 立方体（等轴测）

    /**
     * n×n×n 的小正方体堆成的大正方体，等轴测投影。
     * 可见三个面：前面、上面、右面。
     *
     * {"type":"cube","n":3}
     * 可选标注：{"labels":[{"face":"top","i":1,"j":1,"text":"2"}]}
     *   face: front / top / right
     *   front: i=列 j=行（从左下数）；top: i=列 j=深度；right: i=深度 j=行
     */
    /**
     * 3D 小正方体堆：真旋转（拖动）+ 面剔除（不画背面，没有透视穿线）+ 可拆开。
     *
     * {"type":"cube","n":3,"paint":"red",
     *  "marks":[{"cell":[i,j,k],"color":"#E67E22"}],
     *  "labels":[{"cell":[i,j,k],"text":"3"}]}
     */
    void drawCube(Canvas c) {
        int n = fig.optInt("n", 3);
        if (n < 2) n = 2;
        if (n > 6) n = 6;

        int paintColor = colorOf(fig.optString("paint", ""), 0);
        // 底色永远是未涂色的本色；只有外表面会被 paintColor 覆盖
        final int base = 0xFFDCE6FB;
        java.util.List<Face> all = geometry(n, paintColor, base);

        java.util.List<Face> faces = all;

        // 投影所有面
        float[] m = rotation();
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (Face f : faces) {
            f.project(m);
            for (int v = 0; v < 4; v++) {
                minX = Math.min(minX, f.px[v]);
                maxX = Math.max(maxX, f.px[v]);
                minY = Math.min(minY, f.py[v]);
                maxY = Math.max(maxY, f.py[v]);
            }
        }
        if (minX > maxX) return;

        float pad = dp(10);
        float scale = Math.min((getWidth() - pad * 2) / Math.max(1, maxX - minX),
                (getHeight() - pad * 2) / Math.max(1, maxY - minY));
        float ox = (getWidth() - (maxX - minX) * scale) / 2f - minX * scale;
        float oy = (getHeight() - (maxY - minY) * scale) / 2f - minY * scale;

        // 只画朝向观察者的面，按远近排序（远的先画）
        visibleBuf.clear();
        for (Face f : faces) {
            if (f.nz > 0.001f) visibleBuf.add(f);
        }
        java.util.Collections.sort(visibleBuf, DEPTH_ORDER);

        facePaint.setStyle(Paint.Style.FILL);
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(dp(0.9f));
        edgePaint.setColor(0xFF4A5568);

        Paint fp = facePaint;
        Paint edge = edgePaint;
        Path path = facePath;
        for (Face f : visibleBuf) {
            // 简单光照：正对观察者亮，侧过去暗
            float lum = 0.55f + 0.45f * Math.max(0f, f.nz);
            fp.setColor(shade(f.color, lum));
            path.reset();
            path.moveTo(ox + f.px[0] * scale, oy + f.py[0] * scale);
            for (int v = 1; v < 4; v++) {
                path.lineTo(ox + f.px[v] * scale, oy + f.py[v] * scale);
            }
            path.close();
            c.drawPath(path, fp);
            c.drawPath(path, edge);
        }

        // 数字标注（画在最上层）
        float halfN = n / 2f;
        float spread = exploded ? 1.5f : 1.0f;
        JSONArray labels = fig.optJSONArray("labels");
        text.setTextSize(Math.max(dp(10), scale * 0.32f));
        text.setColor(INK);
        text.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; labels != null && i < labels.length(); i++) {
            JSONObject l = labels.optJSONObject(i);
            if (l == null) continue;
            JSONArray cell = l.optJSONArray("cell");
            if (cell == null || cell.length() < 3) continue;
            float cx = (cell.optInt(0) + 0.5f - halfN) * spread;
            float cy = (cell.optInt(1) + 0.5f - halfN) * spread;
            float cz = (cell.optInt(2) + 0.5f - halfN) * spread;
            float[] p = project(m, cx, cy, cz);
            c.drawText(l.optString("text", ""),
                    ox + p[0] * scale, oy + p[1] * scale + text.getTextSize() * 0.35f, text);
        }
    }

    static final java.util.Comparator<Face> DEPTH_ORDER =
            new java.util.Comparator<Face>() {
                @Override
                public int compare(Face a, Face b) {
                    return Float.compare(a.depth, b.depth);
                }
            };

    /** 构建（并缓存）所有小方块的面 */
    java.util.List<Face> geometry(int n, int paintColor, int base) {
        String key = n + "|" + exploded + "|" + painted + "|" + paintColor
                + "|" + (fig == null ? "" : fig.optString("marks", ""));
        if (geoCache != null && key.equals(geoKey)) return geoCache;

        java.util.List<Face> faces = new java.util.ArrayList<>();
        float spread = exploded ? 1.5f : 1.0f;
        float half = (exploded ? 0.78f : 1.0f) * 0.5f;
        float halfN = n / 2f;

        // 先把 marks 解成三维布尔表，避免每块都查字符串
        boolean[][][] marked = new boolean[n][n][n];
        int[][][] markCol = new int[n][n][n];
        JSONArray marks = fig == null ? null : fig.optJSONArray("marks");
        for (int i = 0; marks != null && i < marks.length(); i++) {
            JSONObject mk = marks.optJSONObject(i);
            if (mk == null) continue;
            JSONArray cell = mk.optJSONArray("cell");
            if (cell == null || cell.length() < 3) continue;
            int ci = cell.optInt(0), cj = cell.optInt(1), ck = cell.optInt(2);
            if (ci < 0 || cj < 0 || ck < 0 || ci >= n || cj >= n || ck >= n) continue;
            marked[ci][cj][ck] = true;
            markCol[ci][cj][ck] = colorOf(mk.optString("color", ""), 0xFFE67E22);
        }

        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                for (int k = 0; k < n; k++) {
                    float cx = (i + 0.5f - halfN) * spread;
                    float cy = (j + 0.5f - halfN) * spread;
                    float cz = (k + 0.5f - halfN) * spread;
                    int mark = (marked[i][j][k] && painted) ? markCol[i][j][k] : 0;
                    addCubeFaces(faces, cx, cy, cz, half, i, j, k, n,
                            painted ? paintColor : 0, base, mark);
                }
            }
        }
        geoCache = faces;
        geoKey = key;
        return faces;
    }

    static String cellKey(JSONArray cell) {
        if (cell == null || cell.length() < 3) return "-";
        return cell.optInt(0) + ":" + cell.optInt(1) + ":" + cell.optInt(2);
    }

    /** 一个可投影的面 */
    static class Face {
        float[] x = new float[4], y = new float[4], z = new float[4];
        float[] px = new float[4], py = new float[4];
        float onx, ony, onz;   // 原始法线（不能被投影覆盖）
        float nz;              // 投影后的 z，用来做面剔除
        float depth;
        int color;

        void project(float[] m) {
            float sx = 0, sy = 0, sz = 0;
            for (int i = 0; i < 4; i++) {
                float rx = m[0] * x[i] + m[1] * y[i] + m[2] * z[i];
                float ry = m[3] * x[i] + m[4] * y[i] + m[5] * z[i];
                float rz = m[6] * x[i] + m[7] * y[i] + m[8] * z[i];
                px[i] = rx;
                py[i] = -ry;
                sx += rx;
                sy += ry;
                sz += rz;
            }
            depth = sz / 4f;
            // 用原始法线算朝向，注意别写回 onx/ony/onz
            this.nz = m[6] * onx + m[7] * ony + m[8] * onz;
        }
    }

    /** 旋转矩阵：先绕 Y（yaw），再绕 X（pitch） */
    float[] rotation() {
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        // R = Rx(pitch) * Ry(yaw)
        return new float[]{
                cy, 0, sy,
                sp * sy, cp, -sp * cy,
                -cp * sy, sp, cp * cy
        };
    }

    static float[] project(float[] m, float x, float y, float z) {
        float rx = m[0] * x + m[1] * y + m[2] * z;
        float ry = m[3] * x + m[4] * y + m[5] * z;
        return new float[]{rx, -ry};
    }

    /**
     * 加一个小方块的 6 个面。
     *
     * 关键：只有落在大正方体**外表面**上的面才涂色。
     * 内部小方块的 6 个面全是接缝，切开来是白的——
     * 这样学生才能数出「有 3 面涂色的只有 8 个角」。
     */
    static void addCubeFaces(java.util.List<Face> out, float cx, float cy, float cz,
                             float h, int i, int j, int k, int n,
                             int paintColor, int baseColor, int markColor) {
        float x0 = cx - h, x1 = cx + h;
        float y0 = cy - h, y1 = cy + h;
        float z0 = cz - h, z1 = cz + h;

        int cFront = colorAt(paintColor, baseColor, markColor, k == n - 1);
        int cBack  = colorAt(paintColor, baseColor, markColor, k == 0);
        int cRight = colorAt(paintColor, baseColor, markColor, i == n - 1);
        int cLeft  = colorAt(paintColor, baseColor, markColor, i == 0);
        int cTop   = colorAt(paintColor, baseColor, markColor, j == n - 1);
        int cBottom= colorAt(paintColor, baseColor, markColor, j == 0);

        out.add(face(cFront, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1));
        out.add(face(cBack, 0, 0, -1, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0));
        out.add(face(cRight, 1, 0, 0, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1));
        out.add(face(cLeft, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0));
        out.add(face(cTop, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0));
        out.add(face(cBottom, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1));
    }

    /**
     * 外表面：高亮色 > 涂色 > 本色
     * 内部面：永远是本色（不然角上的方块会整个变成橙色，看不出「几面涂色」）
     */
    static int colorAt(int paintColor, int baseColor, int markColor, boolean outer) {
        if (!outer) return baseColor;
        if (markColor != 0) return markColor;
        if (paintColor != 0) return paintColor;
        return baseColor;
    }

    static Face face(int color, float nx, float ny, float nz,
                     float a1, float b1, float c1, float a2, float b2, float c2,
                     float a3, float b3, float c3, float a4, float b4, float c4) {
        Face f = new Face();
        f.x[0] = a1; f.y[0] = b1; f.z[0] = c1;
        f.x[1] = a2; f.y[1] = b2; f.z[1] = c2;
        f.x[2] = a3; f.y[2] = b3; f.z[2] = c3;
        f.x[3] = a4; f.y[3] = b4; f.z[3] = c4;
        f.onx = nx; f.ony = ny; f.onz = nz;
        f.color = color;
        return f;
    }

    /** 按亮度调色 */
    static int shade(int color, float lum) {
        int r = Math.min(255, Math.round(Color.red(color) * lum + 40 * (1 - lum)));
        int g = Math.min(255, Math.round(Color.green(color) * lum + 40 * (1 - lum)));
        int b = Math.min(255, Math.round(Color.blue(color) * lum + 40 * (1 - lum)));
        return Color.argb(Color.alpha(color), r, g, b);
    }

    // ------------------------------------------------------------ 触摸旋转

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        if (fig == null || !is3D()) return super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                lastX = e.getX();
                lastY = e.getY();
                dragging = false;
                // 禁止外层 ScrollView 抢走手势，否则拖两下就滚屏了
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            case android.view.MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - lastX;
                float dy = e.getY() - lastY;
                if (Math.abs(dx) + Math.abs(dy) > 2) dragging = true;
                yaw += dx * 0.014f;
                pitch += dy * 0.014f;
                pitch = Math.max(-1.45f, Math.min(1.45f, pitch));
                lastX = e.getX();
                lastY = e.getY();
                invalidate();
                return true;
            }
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                dragging = false;
                return true;
        }
        return super.onTouchEvent(e);
    }


    boolean is3D() {
        String t = fig == null ? "" : fig.optString("type", "");
        return "cube".equals(t) || "isometric".equals(t);
    }


    // ------------------------------------------------------------ 阶梯 / 方块堆

    void drawSteps(Canvas c) {
        JSONArray steps = fig.optJSONArray("steps");
        if (steps == null || steps.length() == 0) {
            drawTip(c, "（没有方块）");
            return;
        }
        int maxX = 1, maxY = 1;
        for (int i = 0; i < steps.length(); i++) {
            JSONArray s = steps.optJSONArray(i);
            if (s == null || s.length() < 2) continue;
            maxX = Math.max(maxX, s.optInt(0) + 1);
            maxY = Math.max(maxY, s.optInt(1) + 1);
        }
        float cell = Math.min((getWidth() - dp(24)) / maxX,
                (getHeight() - dp(16)) / maxY);
        float w = cell * maxX;
        float h = cell * maxY;
        float ox = (getWidth() - w) / 2f;
        float oy = (getHeight() - h) / 2f;

        for (int i = 0; i < steps.length(); i++) {
            JSONArray s = steps.optJSONArray(i);
            if (s == null || s.length() < 2) continue;
            float x = ox + s.optInt(0) * cell;
            float y = oy + s.optInt(1) * cell;
            c.drawRect(x, y, x + cell, y + cell, fill);
            c.drawRect(x, y, x + cell, y + cell, line);
        }
    }
}
