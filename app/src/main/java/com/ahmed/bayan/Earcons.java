package com.ahmed.bayan;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * The navigation sounds (earcons). They are synthesised once into small WAV files
 * and played through SoundPool, which is made for short low latency sounds: no
 * delay, no extra asset to ship.
 *
 * Every kind of move has its own sound, so the reader can be followed with the
 * ears alone: next and previous item, next and previous step, first and last,
 * entering and leaving a list, a new window, a press, a long press, a failure,
 * and the start and stop of speech.
 */
public final class Earcons {

    public static final int FOCUS = 0;        // the item under the finger
    public static final int NEXT = 1;         // next item
    public static final int PREV = 2;         // previous item
    public static final int STEP_NEXT = 3;    // next letter / word / line / paragraph
    public static final int STEP_PREV = 4;    // previous step
    public static final int FIRST = 5;        // first item on the screen
    public static final int LAST = 6;         // last item on the screen
    public static final int LIST_ENTER = 7;   // moving into a list or grid
    public static final int LIST_EXIT = 8;    // moving out of a list or grid
    public static final int WINDOW = 9;       // a new window, dialog or tab
    public static final int CLICK = 10;       // a press
    public static final int LONG_CLICK = 11;  // a long press
    public static final int ERROR = 12;       // an action that could not be done
    public static final int SPEECH_START = 13;
    public static final int SPEECH_STOP = 14;
    public static final int LOCK = 15;
    public static final int UNLOCK = 16;

    private static final int COUNT = 17;
    private static final int SAMPLE_RATE = 22050;

    private final Context context;
    private final ReaderSettings settings;
    private SoundPool pool;
    private final int[] soundIds = new int[COUNT];

    public Earcons(Context context, ReaderSettings settings) {
        this.context = context;
        this.settings = settings;
    }

    public void start() {
        if (pool != null) return;
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            SoundPool created = new SoundPool.Builder()
                    .setMaxStreams(4)
                    .setAudioAttributes(attrs)
                    .build();

            File dir = new File(context.getCacheDir(), "earcons");
            if (!dir.exists() && !dir.mkdirs()) return;

            short[][] samples = new short[COUNT][];
            samples[FOCUS] = tone(1320f, 28, 0.26f);
            samples[NEXT] = tone(1560f, 30, 0.24f);
            samples[PREV] = tone(1040f, 30, 0.24f);
            samples[STEP_NEXT] = concat(tone(880f, 24, 0.20f), tone(1170f, 26, 0.20f));
            samples[STEP_PREV] = concat(tone(1170f, 24, 0.20f), tone(880f, 26, 0.20f));
            samples[FIRST] = concat(tone(660f, 40, 0.24f), tone(990f, 60, 0.26f));
            samples[LAST] = concat(tone(990f, 40, 0.24f), tone(660f, 60, 0.26f));
            samples[LIST_ENTER] = concat(tone(587f, 35, 0.18f), tone(740f, 35, 0.18f),
                    tone(880f, 45, 0.18f));
            samples[LIST_EXIT] = concat(tone(880f, 35, 0.18f), tone(740f, 35, 0.18f),
                    tone(587f, 45, 0.18f));
            samples[WINDOW] = concat(tone(523f, 70, 0.22f), tone(784f, 100, 0.22f));
            samples[CLICK] = tone(1760f, 22, 0.24f);
            samples[LONG_CLICK] = concat(tone(1760f, 20, 0.22f), silence(30),
                    tone(1760f, 26, 0.22f));
            samples[ERROR] = concat(tone(240f, 70, 0.22f), tone(180f, 90, 0.20f));
            samples[SPEECH_START] = tone(2090f, 16, 0.16f);
            samples[SPEECH_STOP] = tone(523f, 20, 0.16f);
            // The lock has to be unmistakable: a low falling pair for locked, the same pair
            // rising for unlocked, unlike anything a move makes.
            samples[LOCK] = concat(tone(330f, 60, 0.30f), silence(40), tone(220f, 100, 0.30f));
            samples[UNLOCK] = concat(tone(220f, 60, 0.28f), silence(40), tone(440f, 100, 0.28f));

            for (int i = 0; i < COUNT; i++) {
                File f = new File(dir, "e" + i + ".wav");
                writeWav(f, samples[i]);
                soundIds[i] = created.load(f.getAbsolutePath(), 1);
            }
            pool = created;
        } catch (Throwable ignored) {
            pool = null;
        }
    }

    public void play(int kind) {
        if (pool == null || kind < 0 || kind >= COUNT) return;
        if (!settings.earcons()) return;
        int id = soundIds[kind];
        if (id == 0) return;
        float volume = settings.earconVolume() / 100f;
        if (volume <= 0f) return;
        try {
            pool.play(id, volume, volume, 1, 0, 1f);
        } catch (Throwable ignored) {}
    }

    /** Stops every sound that is still ringing. */
    public void silence() {
        if (pool == null) return;
        try {
            pool.autoPause();
        } catch (Throwable ignored) {}
    }

    public void release() {
        if (pool != null) {
            try {
                pool.release();
            } catch (Throwable ignored) {}
            pool = null;
        }
    }

    // ---- sound synthesis ------------------------------------------------------

    /** A short, soft sine tone with a fade in and out so there is no click. */
    private static short[] tone(float hz, int milliseconds, float amplitude) {
        int n = Math.max(1, (int) (SAMPLE_RATE * milliseconds / 1000.0));
        short[] out = new short[n];
        double step = 2 * Math.PI * hz / SAMPLE_RATE;
        int fade = Math.max(1, Math.min(n / 3, SAMPLE_RATE / 400));
        for (int i = 0; i < n; i++) {
            double envelope = 1.0;
            if (i < fade) envelope = (double) i / fade;
            else if (i > n - fade) envelope = (double) (n - i) / fade;
            double decay = Math.exp(-3.0 * i / n);
            double value = amplitude * envelope * decay * Math.sin(step * i);
            out[i] = (short) Math.round(value * 32767.0);
        }
        return out;
    }

    private static short[] silence(int milliseconds) {
        int n = Math.max(1, (int) (SAMPLE_RATE * milliseconds / 1000.0));
        return new short[n];
    }

    private static short[] concat(short[]... parts) {
        int total = 0;
        for (short[] p : parts) total += p.length;
        short[] out = new short[total];
        int at = 0;
        for (short[] p : parts) {
            System.arraycopy(p, 0, out, at, p.length);
            at += p.length;
        }
        return out;
    }

    private static void writeWav(File file, short[] samples) throws IOException {
        int dataSize = samples.length * 2;
        ByteArrayOutputStream bos = new ByteArrayOutputStream(44 + dataSize);
        writeInt(bos, 0x46464952); // "RIFF"
        writeInt(bos, 36 + dataSize);
        writeInt(bos, 0x45564157); // "WAVE"
        writeInt(bos, 0x20746D66); // "fmt "
        writeInt(bos, 16);         // fmt chunk size
        writeShort(bos, 1);        // PCM
        writeShort(bos, 1);        // mono
        writeInt(bos, SAMPLE_RATE);
        writeInt(bos, SAMPLE_RATE * 2); // bytes per second
        writeShort(bos, 2);        // block align
        writeShort(bos, 16);       // bits per sample
        writeInt(bos, 0x61746164); // "data"
        writeInt(bos, dataSize);
        for (short s : samples) writeShort(bos, s);

        FileOutputStream fos = new FileOutputStream(file);
        try {
            fos.write(bos.toByteArray());
        } finally {
            fos.close();
        }
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 24) & 0xFF);
    }

    private static void writeShort(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
    }
}
