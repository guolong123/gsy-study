package com.dsh.study;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 教材导入的后台任务：拍照识别 + 拆分单元。
 * 放在静态状态里，转屏、Activity 重建都不会丢；界面只是观察者。
 */
public class ImportJob {

    public static class State {
        public boolean running;
        public int total;
        public int done;
        public String phase = "";
        public String error = "";
        public int maxWords = Importer.DEFAULT_MAX_WORDS;
        public List<Uri> uris = new ArrayList<>();
        public List<String> pageStatus = new ArrayList<>();
        public List<Integer> pageColor = new ArrayList<>();
        public List<Textbook.Unit> units = new ArrayList<>();
        public long startedAt = 0;
        public long costMs = 0;
        public String editionId = "", editionName = "", bookLabel = "";
        public boolean append = false;
        public String appendSlug = "";
    }

    private static State state;

    public static State get() {
        return state;
    }

    public static boolean running() {
        return state != null && state.running;
    }

    public static void clear() {
        state = null;
    }

    public static void removePage(int index) {
        if (state == null || index < 0 || index >= state.uris.size()) return;
        state.uris.remove(index);
        if (index < state.pageStatus.size()) state.pageStatus.remove(index);
        if (index < state.pageColor.size()) state.pageColor.remove(index);
        state.total = state.uris.size();
    }

    public static void addUri(Uri uri) {
        if (state == null) reset();
        state.uris.add(uri);
        state.pageStatus.add("等待中");
        state.pageColor.add(Ui.INK_FAINT);
        state.total = state.uris.size();
    }

    public static void reset() {
        state = new State();
    }

    /** 开始识别：并发跑，全部完成后交给模型拆分 */
    public static void start(final Context c, final int maxWords) {
        if (running()) return;
        if (state == null) reset();
        final State st = state;
        st.running = true;
        st.maxWords = maxWords;
        st.startedAt = System.currentTimeMillis();
        st.phase = "识别中";
        st.done = 0;
        st.units = new ArrayList<>();
        st.error = "";
        st.pageStatus = new ArrayList<>();
        st.pageColor = new ArrayList<>();
        for (int i = 0; i < st.uris.size(); i++) {
            st.pageStatus.add("识别中…");
            st.pageColor.add(Ui.PRIMARY);
        }
        st.total = st.uris.size();

        final Context app = c.getApplicationContext();
        Pref.init(app);
        final List<Uri> uris = new ArrayList<>(st.uris);

        new Thread(new Runnable() {
            @Override
            public void run() {
                final JSONObject[] pages = new JSONObject[uris.size()];
                ExecutorService pool = Executors.newFixedThreadPool(Math.min(3, Math.max(1, uris.size())));
                for (int i = 0; i < uris.size(); i++) {
                    final int idx = i;
                    pool.execute(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                byte[] jpeg = toJpeg(app, uris.get(idx));
                                pages[idx] = Importer.recognize(app, jpeg);
                                int n = 0;
                                JSONArray us = pages[idx].optJSONArray("units");
                                for (int k = 0; us != null && k < us.length(); k++) {
                                    JSONObject uo = us.optJSONObject(k);
                                    JSONArray ws = uo == null ? null : uo.optJSONArray("words");
                                    n += ws == null ? 0 : ws.length();
                                }
                                setPage(idx, "完成 · " + n + " 词", Ui.GREEN);
                            } catch (Exception e) {
                                setPage(idx, "失败", Ui.DANGER);
                            }
                            synchronized (st) {
                                st.done++;
                            }
                        }
                    });
                }
                pool.shutdown();
                try {
                    pool.awaitTermination(8, TimeUnit.MINUTES);
                } catch (Exception ignored) {
                }

                List<Textbook.Unit> merged = new ArrayList<>();
                for (JSONObject p : pages) {
                    if (p != null) Importer.merge(merged, p);
                }
                st.costMs = System.currentTimeMillis() - st.startedAt;

                if (merged.isEmpty()) {
                    st.running = false;
                    st.phase = "没有识别到内容";
                    st.error = "没识别到内容，换张清楚的照片试试";
                    return;
                }
                st.phase = "按语义拆分单元";
                // 拆分放在子线程里等，最多等 45 秒；超时就用规则切分，绝不无限卡住
                final java.util.concurrent.atomic.AtomicReference<List<Textbook.Unit>> ref =
                        new java.util.concurrent.atomic.AtomicReference<>();
                final List<Textbook.Unit> src = merged;
                final int max = maxWords;
                Thread planner = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        ref.set(Importer.planWithModel(src, max));
                    }
                });
                planner.start();
                try {
                    planner.join(45000);
                } catch (Exception ignored) {
                }
                List<Textbook.Unit> planned = ref.get();
                if (planned == null || planned.isEmpty()) {
                    planned = Importer.split(src, max);
                }
                synchronized (st) {
                    st.units = planned;
                    st.running = false;
                    st.phase = "完成";
                    st.costMs = System.currentTimeMillis() - st.startedAt;
                }
            }
        }).start();
    }

    private static void setPage(int idx, String text, int color) {
        if (state == null) return;
        synchronized (state) {
            if (idx < state.pageStatus.size()) {
                state.pageStatus.set(idx, text);
                state.pageColor.set(idx, color);
            }
        }
    }

    /** 和 ImportActivity 里同一套压缩逻辑 */
    private static byte[] toJpeg(Context c, Uri uri) throws Exception {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream in = c.getContentResolver().openInputStream(uri);
        android.graphics.BitmapFactory.decodeStream(in, null, o);
        if (in != null) in.close();

        int sample = 1;
        int max = Math.max(o.outWidth, o.outHeight);
        while (max / sample > 1280) sample *= 2;

        android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
        o2.inSampleSize = sample;
        in = c.getContentResolver().openInputStream(uri);
        android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(in, null, o2);
        if (in != null) in.close();
        if (bm == null) throw new Exception("图片打不开");

        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, bo);
        return bo.toByteArray();
    }
}
