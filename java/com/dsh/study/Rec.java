package com.dsh.study;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 跟读 / 测验记录：每条一个 JSON 文件，存在 filesDir/records */
public class Rec {

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "records");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static void save(Context c, JSONObject rec) {
        try {
            if (!rec.has("time")) rec.put("time", System.currentTimeMillis());
            String name = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA)
                    .format(new Date(rec.optLong("time"))) + "-" + rec.optString("type", "read")
                    + "-" + rec.optLong("time") % 1000 + ".json";
            FileOutputStream fos = new FileOutputStream(new File(dir(c), name));
            fos.write(rec.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {
        }
    }

    public static List<JSONObject> list(Context c, int limit) {
        List<JSONObject> out = new ArrayList<>();
        File[] fs = dir(c).listFiles();
        if (fs == null) return out;
        Arrays.sort(fs, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        for (File f : fs) {
            if (out.size() >= limit) break;
            try {
                byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
                out.add(new JSONObject(new String(b, "UTF-8")));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    public static String dateOf(JSONObject o) {
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                .format(new Date(o.optLong("time", System.currentTimeMillis())));
    }
}
