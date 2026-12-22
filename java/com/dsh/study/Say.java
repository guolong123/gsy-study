package com.dsh.study;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;

/** 单词发音：TTS + 本地缓存（同一个词只请求一次） */
public class Say {

    static MediaPlayer player;
    static Handler h = new Handler(Looper.getMainLooper());

    public static void word(final Context c, final String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (!Providers.hasVoice()) {
            Ui.toast(c, "当前服务商不支持语音，去设置里切回 MiniMax");
            return;
        }
        if (!Api.hasKey()) {
            Ui.toast(c, "先在设置里填 API Key，发音要用到 TTS");
            return;
        }
        // 只在主线程读一次，避免中途科目切换导致缓存键和实际音色不一致
        final String voice = Voice.current(c);
        final float speed = Voice.speed();
        final File f = cacheFile(c, text, voice, speed);
        if (f.exists() && f.length() > 800) {
            play(f);
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Api.Speech sp = Api.tts(text, voice, speed);
                    File dir = f.getParentFile();
                    if (dir != null && !dir.exists()) dir.mkdirs();
                    FileOutputStream fos = new FileOutputStream(f);
                    fos.write(sp.audio);
                    fos.flush();
                    fos.close();
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            play(f);
                        }
                    });
                } catch (final Exception e) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            Ui.toast(c, "发音失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private static File cacheFile(Context c, String text, String voice, float speed) {
        String key = text + "|" + voice + "|" + speed;
        File dir = new File(c.getFilesDir(), "wordtts");
        return new File(dir, Integer.toHexString(key.hashCode()) + ".mp3");
    }

    private static void play(File f) {
        try {
            stop();
            player = new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.prepare();
            player.start();
        } catch (Exception ignored) {
        }
    }

    public static void stop() {
        try {
            if (player != null) {
                player.stop();
                player.release();
            }
        } catch (Exception ignored) {
        }
        player = null;
    }
}
