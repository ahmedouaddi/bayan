package com.ahmed.bayan;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** A very short vibration when the reading cursor moves (optional). */
public final class Haptics {

    private final Vibrator vibrator;
    private final ReaderSettings settings;

    public Haptics(Context context, ReaderSettings settings) {
        Vibrator v = null;
        try {
            v = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        } catch (Throwable ignored) {}
        this.vibrator = v;
        this.settings = settings;
    }

    public void tick() {
        if (!settings.haptics() || vibrator == null) return;
        try {
            if (!vibrator.hasVibrator()) return;
            vibrator.vibrate(VibrationEffect.createOneShot(12, 90));
        } catch (Throwable ignored) {}
    }
}
