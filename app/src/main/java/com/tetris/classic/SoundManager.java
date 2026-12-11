package com.tetris.classic;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * 音效与震动。
 *
 * 音效全部由 AudioTrack 实时合成，不依赖音频素材：
 * 通过"振荡器 + 噪声 + 低通滤波 + 多段包络"拼出科技/电子风格的打击音，
 * 与深色霓虹视觉配套（而不是老式 8-bit 方波味）。
 */
public class SoundManager {

    private static final SoundManager INSTANCE = new SoundManager();

    public static SoundManager get() {
        return INSTANCE;
    }

    private static final int SAMPLE_RATE = 44100;

    private boolean sfxEnabled = true;
    private boolean hapticEnabled = true;

    private Vibrator vibrator;

    private SoundManager() {
    }

    public void init(Context ctx) {
        if (vibrator == null) {
            vibrator = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
        }
    }

    public boolean isSfxEnabled() {
        return sfxEnabled;
    }

    public void setSfxEnabled(boolean v) {
        sfxEnabled = v;
    }

    public boolean isHapticEnabled() {
        return hapticEnabled;
    }

    public void setHapticEnabled(boolean v) {
        hapticEnabled = v;
    }

    // ─────────────────── 音色定义 ───────────────────

    private enum Wave {SINE, SQUARE, TRIANGLE, SAW, NOISE}

    /**
     * 一个音层的参数。多个层叠加可做出"冲击 + 噪声 + 尾音"的复合音效。
     */
    private static final class Layer {
        float freq;         // 起始频率
        float slideTo;      // 目标频率（0 = 不滑音）
        int durMs;          // 时长
        Wave wave;
        float gain;
        float attackMs;     // 起音时间
        float cutoffStart;  // 低通截止起始（Hz，0 = 不滤波）
        float cutoffEnd;    // 低通截止结束
        int delayMs;        // 延迟播放（做琶音/叠音）
    }

    private static Layer L(float freq, float slideTo, int durMs, Wave wave, float gain) {
        Layer l = new Layer();
        l.freq = freq;
        l.slideTo = slideTo;
        l.durMs = durMs;
        l.wave = wave;
        l.gain = gain;
        l.attackMs = 4f;
        return l;
    }

    private static Layer lpf(Layer l, float from, float to) {
        l.cutoffStart = from;
        l.cutoffEnd = to;
        return l;
    }

    private static Layer at(Layer l, int delayMs) {
        l.delayMs = delayMs;
        return l;
    }

    /**
     * 把若干层混成一个音轨并播放。所有层长度取最大值。
     */
    private void play(final Layer... layers) {
        if (!sfxEnabled) return;

        new Thread(new Runnable() {
            @Override
            public void run() {
                AudioTrack track = null;
                try {
                    int totalMs = 0;
                    for (Layer l : layers) {
                        totalMs = Math.max(totalMs, l.delayMs + l.durMs);
                    }
                    if (totalMs <= 0) return;

                    int total = (int) (SAMPLE_RATE * (totalMs / 1000f)) + 1;
                    float[] mix = new float[total];

                    for (Layer l : layers) {
                        renderLayer(l, mix);
                    }

                    // 归一化 + 软限幅，避免叠加后削波
                    float peak = 0f;
                    for (float v : mix) peak = Math.max(peak, Math.abs(v));
                    float norm = peak > 0.95f ? 0.95f / peak : 1f;

                    short[] buf = new short[total];
                    for (int i = 0; i < total; i++) {
                        double s = Math.tanh(mix[i] * norm * 1.2);   // 软限幅
                        buf[i] = (short) (s * Short.MAX_VALUE * 0.9);
                    }

                    track = newTrack(total);
                    track.write(buf, 0, buf.length);
                    track.play();

                    Thread.sleep(totalMs + 60L);
                } catch (Throwable ignored) {
                    // 音效失败不影响游戏
                } finally {
                    if (track != null) {
                        try {
                            track.stop();
                        } catch (Exception ignored) {
                        }
                        track.release();
                    }
                }
            }
        }).start();
    }

    private AudioTrack newTrack(int samples) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            return new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(samples * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
        }
        return new AudioTrack(AudioManager.STREAM_MUSIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                samples * 2, AudioTrack.MODE_STATIC);
    }

    /** 把一个音层渲染并叠加到 mix 中 */
    private void renderLayer(Layer l, float[] mix) {
        int start = (int) (SAMPLE_RATE * (l.delayMs / 1000f));
        int n = (int) (SAMPLE_RATE * (l.durMs / 1000f));
        if (n <= 0) return;

        double phase = 0;
        float lp = 0f;              // 低通滤波器状态
        java.util.Random rnd = new java.util.Random(l.durMs * 31L + (long) l.freq);

        int attack = Math.max(1, (int) (SAMPLE_RATE * (l.attackMs / 1000f)));
        int release = Math.max(1, (int) (SAMPLE_RATE * 0.010f));

        for (int i = 0; i < n; i++) {
            int idx = start + i;
            if (idx >= mix.length) break;

            float t = (float) i / n;                         // 0..1 进度
            float f = (l.slideTo > 0) ? (l.freq + (l.slideTo - l.freq) * t) : l.freq;
            phase += 2.0 * Math.PI * f / SAMPLE_RATE;

            double v;
            switch (l.wave) {
                case SQUARE:
                    v = Math.sin(phase) >= 0 ? 1 : -1;
                    break;
                case TRIANGLE:
                    v = 2.0 / Math.PI * Math.asin(Math.sin(phase));
                    break;
                case SAW:
                    v = 2.0 * ((phase / (2 * Math.PI)) % 1.0) - 1.0;
                    break;
                case NOISE:
                    v = rnd.nextFloat() * 2.0 - 1.0;
                    break;
                default:
                    v = Math.sin(phase);
            }

            // 包络：快起音、指数衰减、末端淡出
            float env;
            if (i < attack) env = i / (float) attack;
            else if (i > n - release) env = (n - i) / (float) release;
            else env = 1f;
            env *= (float) Math.pow(1f - t, 1.6);            // 指数式衰减，打击感更硬

            v *= env * l.gain;

            // 低通滤波（噪声类音色靠它做出"唰"的质感）
            if (l.cutoffStart > 0) {
                float cutoff = l.cutoffStart + (l.cutoffEnd - l.cutoffStart) * t;
                float alpha = (float) (2 * Math.PI * cutoff / SAMPLE_RATE);
                alpha = Math.min(1f, Math.max(0.001f, alpha));
                lp += alpha * ((float) v - lp);
                v = lp;
            }

            mix[idx] += (float) v;
        }
    }

    // ─────────────────── 震动 ───────────────────

    public void vibrate(int ms) {
        if (!hapticEnabled || vibrator == null) return;
        if (!vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(ms);
            }
        } catch (Throwable ignored) {
        }
    }

    public void vibratePattern(long[] pattern) {
        if (!hapticEnabled || vibrator == null) return;
        if (!vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1));
            } else {
                vibrator.vibrate(pattern, -1);
            }
        } catch (Throwable ignored) {
        }
    }

    // ─────────────────── 具体音效 ───────────────────

    /** 左右移动：极短的高频"嗒"，几乎无声但给到反馈 */
    public void playMove() {
        play(lpf(L(2400f, 1800f, 26, Wave.SQUARE, 0.16f), 6000f, 3000f));
    }

    /** 旋转：上扬的电子音，带一点噪声质感 */
    public void playRotate() {
        play(
                lpf(L(620f, 1180f, 62, Wave.TRIANGLE, 0.20f), 5000f, 7000f),
                at(lpf(L(1240f, 2360f, 40, Wave.SINE, 0.05f), 9000f, 9000f), 10)
        );
    }

    /** 落地：低频闷击 + 短噪声，短促有重量 */
    public void playLand() {
        play(
                L(140f, 62f, 110, Wave.SINE, 0.42f),
                lpf(L(0f, 0f, 70, Wave.NOISE, 0.13f), 2200f, 500f)
        );
        vibrate(12);
    }

    /** 快速下落到底：下坠呼啸 + 重击 */
    public void playHardDrop() {
        play(
                L(520f, 70f, 150, Wave.SQUARE, 0.16f),
                lpf(L(0f, 0f, 130, Wave.NOISE, 0.20f), 5000f, 700f),
                at(L(96f, 48f, 190, Wave.SINE, 0.46f), 120)
        );
        vibrate(26);
    }

    /**
     * 消行：随行数递进的电子爆破音。
     * 行数越多，音高越高、噪声爆发越强、尾音越长。
     */
    public void playClear(final int rowCount) {
        int rows = Math.max(1, Math.min(4, rowCount));

        // 基础爆破：噪声扫频（"唰"+ 炸开）
        play(
                lpf(L(0f, 0f, 280 + rows * 60, Wave.NOISE, 0.34f + rows * 0.04f),
                        9000f, 400f),
                L(180f, 50f, 260, Wave.SINE, 0.44f),
                at(lpf(L(0f, 0f, 200, Wave.NOISE, 0.14f), 4000f, 800f), 40)
        );
        vibrate(20);

        // 叠一层上扬的琶音，行数越多音阶越高
        final int[][] arps = {
                {880, 1320},                  // 1 行
                {880, 1175, 1568},            // 2 行
                {880, 1175, 1568, 2093},      // 3 行
                {1047, 1319, 1760, 2349, 3136} // 4 行（Tetris！）
        };
        int[] notes = arps[rows - 1];

        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        for (int i = 0; i < notes.length; i++) {
            final float f = notes[i];
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    play(lpf(L(f, f * 1.5f, 130, Wave.TRIANGLE, 0.22f), 12000f, 4000f));
                }
            }, 30L + i * 52L);
        }

        // 4 行（Tetris）额外加一层辉煌尾音
        if (rows >= 4) {
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    play(
                            L(1568f, 3136f, 320, Wave.SINE, 0.14f),
                            lpf(L(0f, 0f, 260, Wave.NOISE, 0.10f), 12000f, 2000f)
                    );
                }
            }, 300L);
            vibratePattern(new long[]{0, 26, 26, 34});
        }
    }

    public void playGameOver() {
        // 下行的厚重锯齿波，带低频铺垫
        final float[] notes = {392f, 330f, 262f, 196f};
        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        for (int i = 0; i < notes.length; i++) {
            final float f = notes[i];
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    play(
                            lpf(L(f, f * 0.94f, 300, Wave.SAW, 0.17f), 3000f, 700f),
                            L(f / 2f, f / 2f, 300, Wave.SINE, 0.10f)
                    );
                }
            }, i * 160L);
        }
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                play(L(98f, 42f, 620, Wave.SINE, 0.26f));
            }
        }, notes.length * 160L);
        vibratePattern(new long[]{0, 70, 60, 90});
    }

    public void playStart() {
        // 上行三音，短促明亮
        final float[] notes = {523f, 784f, 1047f};
        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        for (int i = 0; i < notes.length; i++) {
            final float f = notes[i];
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    play(lpf(L(f, f * 1.26f, 110, Wave.TRIANGLE, 0.24f), 9000f, 12000f));
                }
            }, i * 72L);
        }
    }

    public void playLevelUp() {
        final float[] notes = {523f, 659f, 784f, 1047f, 1319f};
        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        for (int i = 0; i < notes.length; i++) {
            final float f = notes[i];
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    play(
                            lpf(L(f, f * 1.5f, 120, Wave.TRIANGLE, 0.14f), 10000f, 14000f),
                            L(f / 2f, f / 2f, 120, Wave.SINE, 0.06f)
                    );
                }
            }, i * 58L);
        }
        vibrate(14);
    }

    /** 界面小反馈 */
    public void playTick() {
        play(lpf(L(1500f, 1500f, 20, Wave.SINE, 0.18f), 8000f, 8000f));
    }
}
