package com.dsh.study;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 拍照识题的保存：一次生成的题目存成一个 json，
 * 每个图形也同时渲染成 png，方便打印。
 */
public class MathStore {

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "math");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File file(Context c, String id) {
        return new File(dir(c), id + ".json");
    }

    /** 保存一次结果，返回 id */
    public static String save(Context c, JSONObject result) throws Exception {
        String id = "m" + System.currentTimeMillis();
        result.put("id", id);
        result.put("savedAt", System.currentTimeMillis());

        // 图形预先渲染成 png（打印要用）
        File imgDir = new File(dir(c), "img-" + id);
        if (!imgDir.exists()) imgDir.mkdirs();
        JSONArray ps = result.optJSONArray("practices");
        for (int i = 0; ps != null && i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p == null) continue;
            JSONObject fig = p.optJSONObject("figure");
            if (fig == null) continue;
            String path = renderFigure(c, fig, new File(imgDir, "f" + i + ".png"));
            if (!path.isEmpty()) p.put("figurePng", path);
        }

        FileOutputStream fos = new FileOutputStream(file(c, id));
        fos.write(result.toString().getBytes("UTF-8"));
        fos.flush();
        fos.close();
        return id;
    }

    /** 覆盖保存（改完某题后回写） */
    public static void update(Context c, JSONObject result) throws Exception {
        String id = result.optString("id", "");
        if (id.isEmpty()) {
            save(c, result);
            return;
        }
        result.put("savedAt", System.currentTimeMillis());

        File imgDir = new File(dir(c), "img-" + id);
        if (!imgDir.exists()) imgDir.mkdirs();
        JSONArray ps = result.optJSONArray("practices");
        for (int i = 0; ps != null && i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p == null) continue;
            JSONObject fig = p.optJSONObject("figure");
            if (fig == null) continue;
            String path = renderFigure(c, fig, new File(imgDir, "f" + i + ".png"));
            if (!path.isEmpty()) p.put("figurePng", path);
        }

        FileOutputStream fos = new FileOutputStream(file(c, id));
        fos.write(result.toString().getBytes("UTF-8"));
        fos.flush();
        fos.close();
    }

    public static JSONObject get(Context c, String id) {
        try {
            File f = file(c, id);
            if (!f.exists()) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return new JSONObject(new String(bo.toByteArray(), "UTF-8"));
        } catch (Exception e) {
            return null;
        }
    }

    /** 列表，最新的在前 */
    public static List<JSONObject> list(Context c) {
        List<JSONObject> out = new ArrayList<>();
        File[] fs = dir(c).listFiles();
        if (fs == null) return out;
        java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        for (File f : fs) {
            if (!f.getName().endsWith(".json")) continue;
            String id = f.getName().substring(0, f.getName().length() - 5);
            JSONObject o = get(c, id);
            if (o != null) out.add(o);
        }
        return out;
    }

    public static void delete(Context c, String id) {
        File f = file(c, id);
        if (f.exists()) f.delete();
        File imgDir = new File(dir(c), "img-" + id);
        File[] fs = imgDir.listFiles();
        if (fs != null) {
            for (File x : fs) x.delete();
        }
        imgDir.delete();
    }

    /** 并排对比图打成一张 */
    static String renderGroup(Context c, JSONObject fig, File out) {
        try {
            JSONArray kids = fig.optJSONArray("children");
            int count = kids == null ? 0 : kids.length();
            if (count == 0) return "";

            int totalW = (int) (c.getResources().getDisplayMetrics().widthPixels * 0.86f);
            int cellW = totalW / count;
            int cellH = (int) (cellW * 0.85f);

            Bitmap bm = Bitmap.createBitmap(totalW, cellH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bm);
            canvas.drawColor(Color.WHITE);

            for (int i = 0; i < count; i++) {
                JSONObject child = kids.optJSONObject(i);
                if (child == null) continue;
                FigureView v = new FigureView(c);
                v.setFigure(child);
                v.measure(View.MeasureSpec.makeMeasureSpec(cellW, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(cellH, View.MeasureSpec.EXACTLY));
                v.layout(0, 0, cellW, cellH);
                canvas.save();
                canvas.translate(i * cellW, 0);
                v.draw(canvas);
                canvas.restore();
            }

            File parent = out.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            FileOutputStream fos = new FileOutputStream(out);
            bm.compress(Bitmap.CompressFormat.PNG, 92, fos);
            fos.flush();
            fos.close();
            bm.recycle();
            return out.getAbsolutePath();
        } catch (Exception e) {
            return "";
        }
    }

    /** 把 FigureView 画成 png，供打印用。必须在主线程调用。 */
    public static String renderFigure(Context c, JSONObject fig, File out) {
        // 并排对比图：多个子图横向拼一张
        if (fig != null && "group".equals(fig.optString("type", ""))) {
            return renderGroup(c, fig, out);
        }
        try {
            FigureView v = new FigureView(c);
            v.setFigure(fig);
            int w = (int) (c.getResources().getDisplayMetrics().widthPixels * 0.86f);
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int h = Math.min(v.getMeasuredHeight(), (int) (w * 0.85f));
            v.layout(0, 0, w, h);

            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bm);
            canvas.drawColor(Color.WHITE);
            v.draw(canvas);

            File parent = out.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            FileOutputStream fos = new FileOutputStream(out);
            bm.compress(Bitmap.CompressFormat.PNG, 92, fos);
            fos.flush();
            fos.close();
            bm.recycle();
            return out.getAbsolutePath();
        } catch (Exception e) {
            return "";
        }
    }
}
