package com.dsh.study;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;

/** 图片小工具：本地文件解码 + 缩放 */
public class Img {

    public static Bitmap load(String path, int maxW) {
        if (path == null || path.isEmpty()) return null;
        File f = new File(path);
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int w = o.outWidth, h = o.outHeight;
        int sample = 1;
        while (maxW > 0 && w / sample > maxW * 2) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeFile(path, o2);
    }

    /** 圆形头像式裁剪 */
    public static Bitmap centerCrop(Bitmap src, int size) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        int s = Math.min(w, h);
        return Bitmap.createBitmap(src, (w - s) / 2, (h - s) / 2, s, s);
    }
}
