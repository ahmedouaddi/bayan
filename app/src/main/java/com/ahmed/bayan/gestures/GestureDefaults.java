package com.ahmed.bayan.gestures;

import static android.accessibilityservice.AccessibilityService.*;

/**
 * The default action for every gesture, taken from SandFly's gesture-to-action table.
 *
 * Source: SandFly (https://github.com/aaron-gh/SandFly), Apache License 2.0, forked from
 * Backtalk and from Google's TalkBack. The assignments are their defaults, read from the
 * SandFlyGesture enum in screenreader/.../gesture/GestureShortcutMapping.java and from the
 * values of the pref_shortcut_*_default resources in res/values/donottranslate.xml.
 *
 * Their action names are mapped onto Bayan's own action keys. Where SandFly has an action
 * Bayan does not have (dictation, braille keyboard, voice commands, cut and paste,
 * notifications), the nearest Bayan action is used; where nothing fits, the gesture is left
 * out and Bayan's older default applies.
 */
public final class GestureDefaults {

    private GestureDefaults() {}

    /** The action Bayan's action keys name for this gesture, or null when there is none. */
    public static String actionFor(int gestureId) {
        switch (gestureId) {
            case GESTURE_2_FINGER_SINGLE_TAP: return "STOP_SPEECH";
            case GESTURE_2_FINGER_SWIPE_DOWN: return "SCROLL_BACK";
            case GESTURE_2_FINGER_SWIPE_LEFT: return "SCROLL_FORWARD";
            case GESTURE_2_FINGER_SWIPE_RIGHT: return "SCROLL_BACK";
            case GESTURE_2_FINGER_SWIPE_UP: return "SCROLL_FORWARD";
            case GESTURE_2_FINGER_TRIPLE_TAP: return "SAY_POSITION";
            case GESTURE_3_FINGER_DOUBLE_TAP: return "STOP_SPEECH";
            case GESTURE_3_FINGER_DOUBLE_TAP_AND_HOLD: return "COPY";
            case GESTURE_3_FINGER_SINGLE_TAP: return "ACTION_MENU";
            case GESTURE_3_FINGER_SWIPE_DOWN: return "GRAN_NEXT";
            case GESTURE_3_FINGER_SWIPE_LEFT: return "GRAN_PREV";
            case GESTURE_3_FINGER_SWIPE_RIGHT: return "GRAN_NEXT";
            case GESTURE_3_FINGER_SWIPE_UP: return "GRAN_PREV";
            case GESTURE_3_FINGER_TRIPLE_TAP_AND_HOLD: return "COPY";
            case GESTURE_4_FINGER_DOUBLE_TAP: return "HOME";
            case GESTURE_4_FINGER_SINGLE_TAP: return "BACK";
            case GESTURE_4_FINGER_SWIPE_DOWN: return "KIND_NEXT";
            case GESTURE_4_FINGER_SWIPE_LEFT: return "KIND_PREV";
            case GESTURE_4_FINGER_SWIPE_RIGHT: return "KIND_NEXT";
            case GESTURE_4_FINGER_SWIPE_UP: return "KIND_PREV";
            case GESTURE_4_FINGER_TRIPLE_TAP: return "RECENTS";
            case GESTURE_DOUBLE_TAP: return "ACTIVATE";
            case GESTURE_DOUBLE_TAP_AND_HOLD: return "LONG_PRESS";
            case GESTURE_SWIPE_DOWN: return "GRAN_NEXT";
            case GESTURE_SWIPE_DOWN_AND_LEFT: return "BACK";
            case GESTURE_SWIPE_DOWN_AND_RIGHT: return "ACTION_MENU";
            case GESTURE_SWIPE_DOWN_AND_UP: return "GRAN_NEXT";
            case GESTURE_SWIPE_LEFT: return "PREV_ITEM";
            case GESTURE_SWIPE_LEFT_AND_DOWN: return "FIND_TEXT";
            case GESTURE_SWIPE_LEFT_AND_RIGHT: return "SCROLL_BACK";
            case GESTURE_SWIPE_LEFT_AND_UP: return "RECENTS";
            case GESTURE_SWIPE_RIGHT: return "NEXT_ITEM";
            case GESTURE_SWIPE_RIGHT_AND_LEFT: return "SCROLL_FORWARD";
            case GESTURE_SWIPE_UP: return "GRAN_PREV";
            case GESTURE_SWIPE_UP_AND_DOWN: return "GRAN_PREV";
            case GESTURE_SWIPE_UP_AND_LEFT: return "HOME";
            case GESTURE_SWIPE_UP_AND_RIGHT: return "ACTION_MENU";
            default: return null;
        }
    }
}
