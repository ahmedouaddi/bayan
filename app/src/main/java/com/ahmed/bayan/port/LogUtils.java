package com.ahmed.bayan.port;

/**
 * Adapter for SandFly's LogUtils, so ported classes keep their logging calls unchanged.
 * SandFly: Copyright the SandFly authors, Apache License 2.0. Here it only forwards to
 * android.util.Log.
 */
public final class LogUtils {

    private LogUtils() {}

    public static void v(String tag, String message) { android.util.Log.v(tag, message); }

    public static void v(String tag, String message, Object... args) {
        android.util.Log.v(tag, format(message, args));
    }

    public static void d(String tag, String message) { android.util.Log.d(tag, message); }

    public static void d(String tag, String message, Object... args) {
        android.util.Log.d(tag, format(message, args));
    }

    public static void i(String tag, String message) { android.util.Log.i(tag, message); }

    public static void i(String tag, String message, Object... args) {
        android.util.Log.i(tag, format(message, args));
    }

    public static void w(String tag, String message) { android.util.Log.w(tag, message); }

    public static void w(String tag, String message, Object... args) {
        android.util.Log.w(tag, format(message, args));
    }

    public static void e(String tag, String message) { android.util.Log.e(tag, message); }

    public static void e(String tag, String message, Object... args) {
        android.util.Log.e(tag, format(message, args));
    }

    /** SandFly gates verbose logging behind a log level; Bayan keeps those calls quiet. */
    public static boolean shouldLog(int logLevel) {
        return false;
    }

    private static String format(String message, Object[] args) {
        if (args == null || args.length == 0) return message;
        try {
            return String.format(message, args);
        } catch (Throwable t) {
            return message;
        }
    }
}
