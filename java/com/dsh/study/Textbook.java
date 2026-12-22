package com.dsh.study;

import android.content.Context;
import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 教材数据：版本（Edition）→ 册次（Book）→ 单元（Unit）→ 单词（Word）。
 * 内置册次从 assets 读，拍照导入的册次从 filesDir 读。
 */
public class Textbook {

    public static class Word {
        public String w, zh;
    }

    public static class Unit {
        public int no;
        public String title = "";
        public List<Word> words = new ArrayList<>();
    }

    public static class Book {
        public String id = "", slug = "", title = "", label = "", publisher = "";
        public String editionId = Edition.BUILTIN_ID;
        /** assets 内的相对路径，或导入册次的绝对路径 */
        public String file = "";
        public int unitCount = 0, wordCount = 0;
        public List<Unit> units = new ArrayList<>();

        public Unit unit(int no) {
            for (Unit u : units) if (u.no == no) return u;
            return null;
        }
    }

    // ------------------------------------------------------------ 当前版本

    public static String currentEditionId(Context ctx) {
        String id = Pref.get(Keys.edition(), Edition.BUILTIN_ID);
        if (Edition.byId(ctx, id) == null) id = Edition.BUILTIN_ID;
        return id;
    }

    public static void setEdition(Context ctx, String id) {
        Pref.set(Keys.edition(), id);
        Pref.set(Keys.book(), "");
        Pref.setInt(Keys.unit(), 1);
    }

    /** 当前版本下的所有册次 */
    public static List<Book> books(Context ctx) {
        Edition e = Edition.byId(ctx, currentEditionId(ctx));
        return e == null ? new ArrayList<Book>() : e.books;
    }

    public static String currentSlug(Context ctx) {
        String s = Pref.get(Keys.book(), "");
        List<Book> bs = books(ctx);
        boolean valid = false;
        for (Book b : bs) {
            if (b.slug.equals(s)) {
                valid = true;
                break;
            }
        }
        if (!valid) {
            s = bs.isEmpty() ? "" : bs.get(0).slug;
            Pref.set(Keys.book(), s);
        }
        return s;
    }

    public static void setCurrent(Context ctx, String slug) {
        Pref.set(Keys.book(), slug);
        Pref.setInt(Keys.unit(), 1);
    }

    public static int currentUnit(Context ctx) {
        return Pref.getInt(Keys.unit(), 1);
    }

    public static void setCurrentUnit(Context ctx, int no) {
        Pref.setInt(Keys.unit(), no);
    }

    // ------------------------------------------------------------ 读取一册

    /** 读某一册的完整数据（含单元与词表） */
    public static Book load(Context ctx, String slug) {
        Book meta = null;
        for (Book b : books(ctx)) {
            if (b.slug.equals(slug)) {
                meta = b;
                break;
            }
        }
        if (meta == null) return null;
        try {
            String json;
            if (meta.file != null && meta.file.startsWith("/")) {
                json = new String(java.nio.file.Files.readAllBytes(
                        new File(meta.file).toPath()), "UTF-8");
            } else {
                json = readAsset(ctx, meta.file);
            }
            JSONObject o = new JSONObject(json);
            Book b = new Book();
            b.id = o.optString("bookId");
            b.slug = slug;
            b.title = meta.title.isEmpty() ? o.optString("title") : meta.title;
            b.label = meta.label.isEmpty() ? b.title : meta.label;
            b.publisher = o.optString("publisher");
            b.editionId = meta.editionId;
            b.file = meta.file;
            JSONArray arr = o.optJSONArray("units");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject uo = arr.getJSONObject(i);
                    Unit u = new Unit();
                    u.no = uo.optInt("no", i + 1);
                    u.title = uo.optString("title", "");
                    JSONArray ws = uo.optJSONArray("words");
                    if (ws != null) {
                        for (int k = 0; k < ws.length(); k++) {
                            JSONObject w = ws.getJSONObject(k);
                            Word wd = new Word();
                            wd.w = w.optString("w", "").trim();
                            wd.zh = w.optString("zh", "").trim();
                            if (!wd.w.isEmpty()) u.words.add(wd);
                        }
                    }
                    b.units.add(u);
                }
            }
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    public static String readAsset(Context ctx, String path) throws Exception {
        AssetManager am = ctx.getAssets();
        InputStream in = am.open(path);
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }
}
