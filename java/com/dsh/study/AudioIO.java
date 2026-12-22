package com.dsh.study;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;

/**
 * 实时对话用的音频输入输出。
 * 采集 16kHz 单声道 PCM 小片发出；播放 24kHz PCM 边收边放。
 */
public class AudioIO {

    public static final int IN_RATE = 16000;
    public static final int OUT_RATE = 24000;

    private AudioRecord record;
    private AudioTrack track;
    private AcousticEchoCanceler aec;
    private NoiseSuppressor ns;
    private Thread recThread;
    private volatile boolean recording = false;
    /** 播放队列：收到的 PCM 先入队，由独立线程写 AudioTrack，避免卡 UI */
    private final java.util.concurrent.LinkedBlockingQueue<byte[]> playQ =
            new java.util.concurrent.LinkedBlockingQueue<>();
    private Thread playThread;
    private volatile boolean playing = false;

    public interface OnChunk {
        void onChunk(byte[] pcm);
    }

    /** 开始采集，每 100ms 回调一次（16k × 2 字节 × 0.1s = 3200 字节） */
    public boolean startRecord(final OnChunk cb) {
        stopRecord();
        try {
            int min = AudioRecord.getMinBufferSize(IN_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(min, IN_RATE / 10 * 4);

            record = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    IN_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, bufSize);
            if (record.getState() != AudioRecord.STATE_INITIALIZED) {
                record = new AudioRecord(MediaRecorder.AudioSource.MIC,
                        IN_RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, bufSize);
            }
            if (record.getState() != AudioRecord.STATE_INITIALIZED) {
                return false;
            }
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(record.getAudioSessionId());
                    if (aec != null) aec.setEnabled(true);
                }
            } catch (Exception ignored) {
            }
            try {
                if (NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(record.getAudioSessionId());
                    if (ns != null) ns.setEnabled(true);
                }
            } catch (Exception ignored) {
            }

            recording = true;
            record.startRecording();
            recThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    byte[] buf = new byte[3200];
                    while (recording) {
                        int n = record.read(buf, 0, buf.length);
                        if (n > 0 && cb != null) {
                            byte[] out = new byte[n];
                            System.arraycopy(buf, 0, out, 0, n);
                            cb.onChunk(out);
                        }
                    }
                }
            });
            recThread.start();
            return true;
        } catch (Exception e) {
            stopRecord();
            return false;
        }
    }

    public void stopRecord() {
        recording = false;
        try {
            if (recThread != null) {
                recThread.join(300);
            }
        } catch (Exception ignored) {
        }
        recThread = null;
        try {
            if (record != null) {
                if (record.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop();
                }
                record.release();
            }
        } catch (Exception ignored) {
        }
        record = null;
        try {
            if (aec != null) {
                aec.release();
                aec = null;
            }
        } catch (Exception ignored) {
        }
        try {
            if (ns != null) {
                ns.release();
                ns = null;
            }
        } catch (Exception ignored) {
        }
    }

    public boolean isRecording() {
        return recording;
    }

    // ------------------------------------------------------------ 播放

    public boolean startPlay() {
        try {
            if (track != null) return true;
            int min = AudioTrack.getMinBufferSize(OUT_RATE,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(OUT_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(Math.max(min * 4, OUT_RATE / 2 * 2))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                track = null;
                return false;
            }
            track.play();
            playing = true;
            playThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (playing) {
                        try {
                            byte[] chunk = playQ.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS);
                            if (chunk != null && track != null) {
                                track.write(chunk, 0, chunk.length);
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
            });
            playThread.start();
            return true;
        } catch (Exception e) {
            track = null;
            return false;
        }
    }

    /** 把一段 PCM 排进播放队列 */
    public void enqueue(byte[] pcm) {
        if (pcm != null && pcm.length > 0) playQ.offer(pcm);
    }

    public boolean isPlaying() {
        return track != null;
    }

    public int queued() {
        return playQ.size();
    }

    /** 立刻停掉正在播的声音（用户打断） */
    public void flush() {
        playQ.clear();
        try {
            if (track != null) {
                track.pause();
                track.flush();
                track.play();
            }
        } catch (Exception ignored) {
        }
    }

    public void stopPlay() {
        playing = false;
        playQ.clear();
        try {
            if (playThread != null) {
                playThread.join(300);
            }
        } catch (Exception ignored) {
        }
        playThread = null;
        try {
            if (track != null) {
                try {
                    track.stop();
                } catch (Exception ignored) {
                }
                track.release();
            }
        } catch (Exception ignored) {
        }
        track = null;
    }

    public void release() {
        stopRecord();
        stopPlay();
    }
}
