package com.ahmed.bayan;

import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/**
 * The real switch. With WRITE_SECURE_SETTINGS granted (by adb or by Shizuku) the
 * app can add or remove its own service in Settings.Secure, which is how the
 * accessibility toggle tiles do it. Without that permission it refuses to write
 * anything, and the app falls back to Android's own page.
 */
public final class AccessibilityToggle {

    public static final String SERVICE =
            "com.ahmed.bayan/com.ahmed.bayan.BayanService";
    private static final String SHORT_SERVICE =
            "com.ahmed.bayan/.BayanService";

    private AccessibilityToggle() {}

    /** True when the app may write the accessibility settings itself. */
    public static boolean hasPermission(Context context) {
        try {
            return context.checkSelfPermission(
                    android.Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** True when the system has Bayan's service switched on. */
    public static boolean isEnabled(Context context) {
        return components(context).contains(SERVICE)
                || components(context).contains(SHORT_SERVICE);
    }

    private static List<String> components(Context context) {
        List<String> out = new ArrayList<String>();
        try {
            String raw = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (raw == null) return out;
            for (String part : raw.split(":")) {
                if (part == null) continue;
                String trimmed = part.trim();
                if (trimmed.length() > 0) out.add(trimmed);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /**
     * Switches Bayan's service on or off, leaving every other service exactly as
     * it was, then reads the setting back. Returns true only when the state the
     * system reports matches what was asked for.
     */
    public static boolean setEnabled(Context context, boolean enable) {
        if (!hasPermission(context)) return false;
        try {
            List<String> current = components(context);
            List<String> next = new ArrayList<String>();
            for (String part : current) {
                if (part.equalsIgnoreCase(SERVICE) || part.equalsIgnoreCase(SHORT_SERVICE)) continue;
                next.add(part);
            }
            if (enable) next.add(SERVICE);

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < next.size(); i++) {
                if (i > 0) sb.append(':');
                sb.append(next.get(i));
            }
            Settings.Secure.putString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, sb.toString());
            Settings.Secure.putInt(context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED, next.isEmpty() ? 0 : 1);
        } catch (Throwable t) {
            return false;
        }
        return isEnabled(context) == enable;
    }
}
