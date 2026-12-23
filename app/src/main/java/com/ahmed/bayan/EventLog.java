package com.ahmed.bayan;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * A small, bounded log of what the system did to the service and what the app
 * asked for. It survives a process restart and is printed in the diagnostic
 * export, so a phone that hides the switch can be read rather than guessed at.
 */
public final class EventLog {

    private static final String PREFS = "bayan_events";
    private static final String KEY = "lines";
    private static final int MAX_CHARS = 8000;

    private EventLog() {}

    public static synchronized void add(Context context, String line) {
        if (context == null || line == null) return;
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String time = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date());
            String existing = sp.getString(KEY, "");
            String next = existing + time + "  " + line + "\n";
            if (next.length() > MAX_CHARS) next = next.substring(next.length() - MAX_CHARS);
            sp.edit().putString(KEY, next).apply();
        } catch (Throwable ignored) {}
    }

    public static synchronized String dump(Context context) {
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String value = sp.getString(KEY, "");
            return value == null || value.length() == 0 ? "(nothing recorded yet)" : value.trim();
        } catch (Throwable t) {
            return "(unreadable)";
        }
    }

    public static synchronized void clear(Context context) {
        try {
            context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().clear().apply();
        } catch (Throwable ignored) {}
    }
}
