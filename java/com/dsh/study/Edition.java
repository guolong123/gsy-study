package com.dsh.study;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 教材版本：内置的「上海牛津英语」+ 用户拍照导入的版本。
 * 索引 = assets 里的内置 index + filesDir/editions/index.json 里的导入版本。
 */
public class Edition {

    public static final String BUILTIN_ID = "sh";
    public static final String BUILTIN_NAME = "上海牛津英语";

    public String id;
    public String name;
    public boolean builtin = true;
    public List<Textbook.Book> books = new ArrayList<>();

    // ------------------------------------------------------------ 索引

    private static File importedIndex(Context c) {
        File d = new File(c.getFilesDir(), "editions");
        if (!d.exists()) d.mkdirs();
        return new File(d, "index.json");
    }

    private static List<Edition> cache;

    /** 教材变动后清缓存 */
    public static void invalidate() {
        cache = null;
    }

    /** 全部版本（内置在最前） */
    public static List<Edition> all(Context c) {
        if (cache != null) return cache;
        List<Edition> out = new ArrayList<>();

        // 内置：assets 里的牛津上海版
        Edition sh = new Edition();
        sh.id = BUILTIN_ID;
        sh.name = BUILTIN_NAME;
        sh.builtin = true;
        for (Textbook.Book b : textbookBuiltin(c)) {
            b.editionId = BUILTIN_ID;
            b.file = "subjects/english/textbooks/" + b.slug + ".json";
            sh.books.add(b);
        }
        out.add(sh);

        // 导入的版本
        try {
            File f = importedIndex(c);
            if (f.exists()) {
                JSONObject root = new JSONObject(new String(
                        java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
                JSONArray arr = root.optJSONArray("editions");
                for (int i = 0; arr != null && i < arr.length(); i++) {
                    JSONObject eo = arr.getJSONObject(i);
                    Edition e = new Edition();
                    e.id = eo.optString("id");
                    e.name = eo.optString("name");
                    e.builtin = false;
                    JSONArray bs = eo.optJSONArray("books");
                    for (int k = 0; bs != null && k < bs.length(); k++) {
                        JSONObject bo = bs.getJSONObject(k);
                        Textbook.Book b = new Textbook.Book();
                        b.editionId = e.id;
                        b.slug = bo.optString("slug");
                        b.label = bo.optString("label");
                        b.title = bo.optString("title");
                        b.file = bo.optString("file");
                        b.unitCount = bo.optInt("units", 0);
                        b.wordCount = bo.optInt("words", 0);
                        e.books.add(b);
                    }
                    out.add(e);
                }
            }
        } catch (Exception ignored) {
        }
        cache = out;
        return out;
    }

    public static Edition byId(Context c, String id) {
        for (Edition e : all(c)) {
            if (e.id.equals(id)) return e;
        }
        return null;
    }

    /** 内置册次的索引（读 assets 的 index.json） */
    private static List<Textbook.Book> textbookBuiltin(Context c) {
        List<Textbook.Book> out = new ArrayList<>();
        try {
            String s = Textbook.readAsset(c, "subjects/english/textbooks/index.json");
            JSONArray arr = new JSONObject(s).getJSONArray("books");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Textbook.Book b = new Textbook.Book();
                b.slug = o.optString("slug");
                b.label = o.optString("label");
                b.title = o.optString("title");
                b.unitCount = o.optInt("units", 0);
                b.wordCount = o.optInt("words", 0);
                out.add(b);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    // ------------------------------------------------------------ 保存导入的版本

    /** 写入一本导入的册次（追加或覆盖） */
    public static void saveBook(Context c, String editionId, String editionName, Textbook.Book book) {
        try {
            File f = importedIndex(c);
            JSONObject root;
            if (f.exists()) {
                root = new JSONObject(new String(
                        java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            } else {
                root = new JSONObject();
                root.put("editions", new JSONArray());
            }
            JSONArray eds = root.optJSONArray("editions");
            if (eds == null) {
                eds = new JSONArray();
                root.put("editions", eds);
            }
            JSONObject target = null;
            for (int i = 0; i < eds.length(); i++) {
                if (eds.getJSONObject(i).optString("id").equals(editionId)) {
                    target = eds.getJSONObject(i);
                    break;
                }
            }
            if (target == null) {
                target = new JSONObject();
                target.put("id", editionId);
                target.put("name", editionName);
                target.put("books", new JSONArray());
                eds.put(target);
            }
            JSONArray bs = target.optJSONArray("books");
            if (bs == null) {
                bs = new JSONArray();
                target.put("books", bs);
            }
            JSONObject nb = new JSONObject();
            nb.put("slug", book.slug);
            nb.put("label", book.label);
            nb.put("title", book.title);
            nb.put("file", book.file);
            nb.put("units", book.unitCount);
            nb.put("words", book.wordCount);
            for (int i = 0; i < bs.length(); i++) {
                if (bs.getJSONObject(i).optString("slug").equals(book.slug)) {
                    bs.put(i, nb);
                    write(f, root);
                    invalidate();
                    return;
                }
            }
            bs.put(nb);
            write(f, root);
            invalidate();
        } catch (Exception ignored) {
        }
    }

    private static void write(File f, JSONObject root) throws Exception {
        java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
        fos.write(root.toString().getBytes("UTF-8"));
        fos.flush();
        fos.close();
    }

    /**
     * 删除导入教材里的某个单元（重写文件并重排编号）。
     * 内置教材不允许删。返回删除后剩下的单元数，-1 表示失败。
     */
    public static int deleteUnit(Context c, Textbook.Book book, int unitNo) {
        try {
            if (book == null || book.file == null || !book.file.startsWith("/")) return -1;
            File f = new File(book.file);
            if (!f.exists()) return -1;

            JSONObject root = new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            JSONArray units = root.optJSONArray("units");
            if (units == null) return -1;

            JSONArray kept = new JSONArray();
            int words = 0;
            for (int i = 0; i < units.length(); i++) {
                JSONObject u = units.getJSONObject(i);
                if (u.optInt("no", i + 1) == unitNo) continue;
                JSONObject copy = new JSONObject(u.toString());
                copy.put("no", kept.length() + 1);
                kept.put(copy);
                JSONArray ws = copy.optJSONArray("words");
                words += ws == null ? 0 : ws.length();
            }
            root.put("units", kept);

            java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
            fos.write(root.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();

            book.unitCount = kept.length();
            book.wordCount = words;
            Edition e = byId(c, book.editionId);
            saveBook(c, book.editionId, e == null ? book.editionId : e.name, book);
            return kept.length();
        } catch (Exception e) {
            return -1;
        }
    }

    /** 给导入的册次改名 */
    public static boolean renameBook(Context c, String editionId, String slug, String newLabel) {
        try {
            File f = importedIndex(c);
            if (!f.exists()) return false;
            JSONObject root = new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            JSONArray eds = root.optJSONArray("editions");
            for (int i = 0; eds != null && i < eds.length(); i++) {
                JSONObject e = eds.getJSONObject(i);
                if (!e.optString("id").equals(editionId)) continue;
                JSONArray bs = e.optJSONArray("books");
                for (int k = 0; bs != null && k < bs.length(); k++) {
                    JSONObject b = bs.getJSONObject(k);
                    if (!b.optString("slug").equals(slug)) continue;
                    b.put("label", newLabel);
                    b.put("title", e.optString("name") + " " + newLabel);
                    write(f, root);
                    invalidate();
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** 删除整册（含文件） */
    public static boolean deleteBook(Context c, String editionId, String slug) {
        try {
            File f = importedIndex(c);
            if (!f.exists()) return false;
            JSONObject root = new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            JSONArray eds = root.optJSONArray("editions");
            for (int i = 0; eds != null && i < eds.length(); i++) {
                JSONObject e = eds.getJSONObject(i);
                if (!e.optString("id").equals(editionId)) continue;
                JSONArray bs = e.optJSONArray("books");
                JSONArray kept = new JSONArray();
                for (int k = 0; bs != null && k < bs.length(); k++) {
                    JSONObject b = bs.getJSONObject(k);
                    if (b.optString("slug").equals(slug)) {
                        String path = b.optString("file");
                        if (path.startsWith("/")) {
                            File bf = new File(path);
                            if (bf.exists()) bf.delete();
                        }
                        continue;
                    }
                    kept.put(b);
                }
                e.put("books", kept);
                write(f, root);
                invalidate();
                return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** 生成一个新的版本 id（拼音无关，简单用时间戳） */
    public static String newId() {
        return "u" + (System.currentTimeMillis() / 1000);
    }
}
