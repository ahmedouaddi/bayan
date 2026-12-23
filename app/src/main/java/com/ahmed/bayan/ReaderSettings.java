package com.ahmed.bayan;

import android.content.Context;
import android.content.SharedPreferences;

/** Every preference the screen reader uses, stored in one place. */
public final class ReaderSettings {

    public static final String PREFS = "bayan_prefs";

    public static final String K_RATE = "rate";                 // percent, 50..300
    public static final String K_PITCH = "pitch";               // percent, 50..200
    public static final String K_LANGUAGE = "language";         // "" = system, or a language tag
    public static final String K_ENGINE = "tts_engine";         // "" = system default engine
    public static final String K_VOICE = "tts_voice";           // "" = engine default voice
    public static final String K_EARCONS = "earcons";
    public static final String K_EARCON_VOLUME = "earcon_volume"; // 0..100
    public static final String K_HAPTICS = "haptics";
    public static final String K_ROLES = "speak_roles";
    public static final String K_HINTS = "speak_hints";
    public static final String K_POSITIONS = "speak_positions";
    public static final String K_WINDOWS = "announce_windows";
    public static final String K_GRANULARITY = "granularity";
    public static final String K_ELEMENT_KIND = "element_kind";  // heading, link, list, button, field
    public static final String K_PUNCTUATION = "punctuation";     // off, some, all
    public static final String K_MESSAGE_TIME = "speak_message_time";

    private final SharedPreferences sp;

    public ReaderSettings(Context context) {
        this.sp = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public int rate() {
        return clamp(sp.getInt(K_RATE, 100), 50, 300);
    }

    public void setRate(int value) {
        sp.edit().putInt(K_RATE, clamp(value, 50, 300)).apply();
    }

    public int pitch() {
        return clamp(sp.getInt(K_PITCH, 100), 50, 200);
    }

    public void setPitch(int value) {
        sp.edit().putInt(K_PITCH, clamp(value, 50, 200)).apply();
    }

    public String language() {
        String tag = sp.getString(K_LANGUAGE, "");
        return tag == null ? "" : tag;
    }

    public void setLanguage(String tag) {
        sp.edit().putString(K_LANGUAGE, tag == null ? "" : tag).apply();
    }

    /** The text to speech engine package the user picked, or "" for the system default. */
    public String engine() {
        String pkg = sp.getString(K_ENGINE, "");
        return pkg == null ? "" : pkg;
    }

    public void setEngine(String pkg) {
        sp.edit().putString(K_ENGINE, pkg == null ? "" : pkg).apply();
    }

    /** The voice name inside the chosen engine, or "" for the engine default voice. */
    public String voice() {
        String name = sp.getString(K_VOICE, "");
        return name == null ? "" : name;
    }

    public void setVoice(String name) {
        sp.edit().putString(K_VOICE, name == null ? "" : name).apply();
    }

    public boolean earcons() {
        return sp.getBoolean(K_EARCONS, true);
    }

    public void setEarcons(boolean value) {
        sp.edit().putBoolean(K_EARCONS, value).apply();
    }

    public int earconVolume() {
        return clamp(sp.getInt(K_EARCON_VOLUME, 70), 0, 100);
    }

    public void setEarconVolume(int value) {
        sp.edit().putInt(K_EARCON_VOLUME, clamp(value, 0, 100)).apply();
    }

    public boolean haptics() {
        return sp.getBoolean(K_HAPTICS, false);
    }

    public void setHaptics(boolean value) {
        sp.edit().putBoolean(K_HAPTICS, value).apply();
    }

    public boolean speakRoles() {
        return sp.getBoolean(K_ROLES, true);
    }

    public void setSpeakRoles(boolean value) {
        sp.edit().putBoolean(K_ROLES, value).apply();
    }

    public boolean speakHints() {
        return sp.getBoolean(K_HINTS, true);
    }

    public void setSpeakHints(boolean value) {
        sp.edit().putBoolean(K_HINTS, value).apply();
    }

    public boolean speakPositions() {
        return sp.getBoolean(K_POSITIONS, true);
    }

    public void setSpeakPositions(boolean value) {
        sp.edit().putBoolean(K_POSITIONS, value).apply();
    }

    public boolean announceWindows() {
        return sp.getBoolean(K_WINDOWS, true);
    }

    public void setAnnounceWindows(boolean value) {
        sp.edit().putBoolean(K_WINDOWS, value).apply();
    }

    public String granularityName() {
        String name = sp.getString(K_GRANULARITY, "LINE");
        return name == null ? "LINE" : name;
    }

    public void setGranularityName(String name) {
        sp.edit().putString(K_GRANULARITY, name == null ? "LINE" : name).apply();
    }

    public String elementKind() {
        String kind = sp.getString(K_ELEMENT_KIND, NodeScanner.KIND_HEADING);
        return kind == null ? NodeScanner.KIND_HEADING : kind;
    }

    public void setElementKind(String kind) {
        sp.edit().putString(K_ELEMENT_KIND, kind == null ? NodeScanner.KIND_HEADING : kind).apply();
    }

    // ---- punctuation and message time -----------------------------------------

    public String punctuation() {
        String level = sp.getString(K_PUNCTUATION, "some");
        return level == null ? "some" : level;
    }

    public void setPunctuation(String level) {
        sp.edit().putString(K_PUNCTUATION, level == null ? "some" : level).apply();
    }

    public boolean speakMessageTime() {
        return sp.getBoolean(K_MESSAGE_TIME, true);
    }

    public void setSpeakMessageTime(boolean value) {
        sp.edit().putBoolean(K_MESSAGE_TIME, value).apply();
    }

    // ---- which action each gesture runs ---------------------------------------

    /** The action a gesture runs, or "" when the gesture is not used. */
    public String actionFor(int gestureId) {
        Gestures.Spec spec = Gestures.specFor(gestureId);
        String fallback = spec == null ? "" : spec.defaultAction;
        String stored = sp.getString("gesture_" + gestureId, fallback);
        return stored == null ? "" : stored;
    }

    /** True when the user set this gesture to something, including to nothing. */
    public boolean hasStoredAction(int gestureId) {
        return sp.contains("gesture_" + gestureId);
    }

    public void setActionFor(int gestureId, String action) {
        sp.edit().putString("gesture_" + gestureId, action == null ? "" : action).apply();
    }

    public void resetGestures() {
        android.content.SharedPreferences.Editor editor = sp.edit();
        for (Gestures.Spec spec : Gestures.ALL) {
            editor.remove("gesture_" + spec.id);
        }
        editor.apply();
    }

    public static int clamp(int value, int low, int high) {
        if (value < low) return low;
        if (value > high) return high;
        return value;
    }
}
