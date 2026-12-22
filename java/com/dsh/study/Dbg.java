package com.dsh.study;

import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 调试日志：写到 App 的外部私有目录，不需要权限，
 * 路径 /sdcard/Android/data/com.dsh.study/files/debug.log，可以在文件管理器里看到。
 */
public class Dbg {

    private static File file;
    private static final SimpleDateFormat FMT =
            new SimpleDateFormat("HH:mm:ss.SSS", Locale.CHINA);

    public static void init(Context c) {
        try {
            File dir = c.getExternalFilesDir(null);
            if (dir == null) dir = c.getFilesDir();
            if (dir != null && !dir.exists()) dir.mkdirs();
            file = new File(dir, "debug.log");
        } catch (Exception ignored) {
        }
    }

    public static String path(Context c) {
        try {
            File dir = c.getExternalFilesDir(null);
            return dir == null ? "" : new File(dir, "debug.log").getAbsolutePath();
        } catch (Exception e) {
            return "";
        }
    }

    public static void clear() {
        try {
            if (file != null && file.exists()) file.delete();
        } catch (Exception ignored) {
        }
    }

    public static void log(String tag, String msg) {
        if (file == null) return;
        Thread t = Thread.currentThread();
        String main = (t == android.os.Looper.getMainLooper().getThread()) ? "MAIN" : "BG";
        String line = FMT.format(new Date()) + " [" + main + "/" + t.getName() + "] "
                + tag + " " + msg + "\n";
        try {
            FileWriter w = new FileWriter(file, true);
            w.write(line);
            w.flush();
            w.close();
        } catch (Exception ignored) {
        }
    }

    public static void err(String tag, Throwable e) {
        log(tag, "EX " + WsClient.describe(e));
    }
}
