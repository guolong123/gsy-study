package com.dsh.study;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;

import java.io.File;

/**
 * 音频文件的统一存放与播放。
 * - 生成的内容（课文朗读 TTS）落在 filesDir/tts，按 文本+音色+语速 命名，听过就不再请求
 * - 用户录音落在 filesDir/rec，永久保留，可以重放
 * 注意不要用 getCacheDir()：系统清缓存会把这些都删掉。
 */
public class Media {

    static MediaPlayer player;

    public static File ttsDir(Context c) {
        File d = new File(c.getFilesDir(), "tts");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File recDir(Context c) {
        File d = new File(c.getFilesDir(), "rec");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 一段文本的朗读音频（和音色、语速绑定） */
    public static File ttsFile(Context c, String text, String voice, float speed) {
        String key = text + "|" + voice + "|" + speed;
        return new File(ttsDir(c), Integer.toHexString(key.hashCode()) + ".mp3");
    }

    /** 与朗读音频配套的字幕时间轴（复用时不重复请求） */
    public static File ttsWordsFile(Context c, String text, String voice, float speed) {
        String key = text + "|" + voice + "|" + speed;
        return new File(ttsDir(c), Integer.toHexString(key.hashCode()) + ".json");
    }

    public static File newRecFile(Context c, String prefix) {
        return new File(recDir(c), prefix + "-" + System.currentTimeMillis() + ".m4a");
    }

    public static boolean ready(File f) {
        return f != null && f.exists() && f.length() > 800;
    }

    /** 播放回调：开始 / 结束 / 出错 */
    public interface Listener {
        void onStart();

        void onDone();

        void onError(String msg);
    }

    /** 播放，返回是否成功发起 */
    public static boolean play(File f, final Listener cb) {
        if (f == null || !f.exists()) {
            if (cb != null) cb.onError("录音文件不见了");
            return false;
        }
        try {
            stop();
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            player.setDataSource(f.getAbsolutePath());
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    mp.start();
                    if (cb != null) cb.onStart();
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    if (cb != null) cb.onDone();
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    if (cb != null) cb.onError("播放出错 " + what + "/" + extra);
                    stop();
                    return true;
                }
            });
            player.prepareAsync();
            return true;
        } catch (Exception e) {
            if (cb != null) cb.onError(String.valueOf(e.getMessage()));
            stop();
            return false;
        }
    }

    public static boolean play(File f) {
        return play(f, null);
    }

    public static boolean isPlaying() {
        try {
            return player != null && player.isPlaying();
        } catch (Exception e) {
            return false;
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
