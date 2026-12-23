package com.ahmed.bayan;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * The gestures the reader listens to, the actions they can run, and the mapping
 * between them. Every gesture can be given any action from the Gestures tab, the
 * way TalkBack and VoiceOver let you remap theirs.
 */
public final class Gestures {

    /** One gesture the service can receive. */
    public static final class Spec {
        public final int id;
        public final int nameRes;
        public final String defaultAction;

        Spec(int id, int nameRes, String defaultAction) {
            this.id = id;
            this.nameRes = nameRes;
            this.defaultAction = defaultAction;
        }
    }

    // Actions. These keys are what is stored in the preferences.
    public static final String NEXT_ITEM = "next_item";
    public static final String PREV_ITEM = "prev_item";
    public static final String GRAN_NEXT = "gran_next";
    public static final String GRAN_PREV = "gran_prev";
    public static final String ACTIVATE = "activate";
    public static final String LONG_PRESS = "long_press";
    public static final String STOP_SPEECH = "stop_speech";
    public static final String READ_HERE = "read_here";
    public static final String READ_TOP = "read_top";
    public static final String SCROLL_FORWARD = "scroll_forward";
    public static final String SCROLL_BACK = "scroll_back";
    public static final String BACK = "back";
    public static final String HOME = "home";
    public static final String RECENTS = "recents";
    public static final String OPEN_SETTINGS = "open_settings";
    public static final String COPY = "copy";
    public static final String SELECT_ALL = "select_all";
    public static final String SPELL = "spell";
    public static final String WORDS = "words";
    public static final String SAY_POSITION = "say_position";
    public static final String KIND_NEXT = "kind_next";
    public static final String KIND_PREV = "kind_prev";
    public static final String CYCLE_KIND = "cycle_kind";
    public static final String ACTION_MENU = "action_menu";
    public static final String FIND_TEXT = "find_text";
    public static final String CHAR_NEXT = "char_next";
    public static final String CHAR_PREV = "char_prev";
    public static final String WORD_NEXT = "word_next";
    public static final String WORD_PREV = "word_prev";
    public static final String LINE_NEXT = "line_next";
    public static final String LINE_PREV = "line_prev";
    public static final String PARA_NEXT = "para_next";
    public static final String PARA_PREV = "para_prev";

    /** Every action, in the order the picker lists them. */
    public static final String[] ACTIONS = {
            NEXT_ITEM, PREV_ITEM, GRAN_NEXT, GRAN_PREV,
            CHAR_NEXT, CHAR_PREV, WORD_NEXT, WORD_PREV,
            LINE_NEXT, LINE_PREV, PARA_NEXT, PARA_PREV,
            ACTIVATE, LONG_PRESS, STOP_SPEECH, READ_HERE, READ_TOP,
            SCROLL_FORWARD, SCROLL_BACK, COPY, SELECT_ALL, SPELL, WORDS,
            SAY_POSITION, KIND_NEXT, KIND_PREV, CYCLE_KIND,
            ACTION_MENU, FIND_TEXT, OPEN_SETTINGS, BACK, HOME, RECENTS
    };

    public static final Spec[] ALL = {
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_SWIPE_RIGHT,
                    R.string.gesture_one_right, NEXT_ITEM),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_SWIPE_LEFT,
                    R.string.gesture_one_left, PREV_ITEM),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_SWIPE_DOWN,
                    R.string.gesture_one_down, GRAN_NEXT),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_SWIPE_UP,
                    R.string.gesture_one_up, GRAN_PREV),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_2_FINGER_SINGLE_TAP,
                    R.string.gesture_two_tap, STOP_SPEECH),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_2_FINGER_DOUBLE_TAP,
                    R.string.gesture_two_double, READ_HERE),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_2_FINGER_TRIPLE_TAP,
                    R.string.gesture_two_triple, OPEN_SETTINGS),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_2_FINGER_SWIPE_UP,
                    R.string.gesture_two_up, SCROLL_FORWARD),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_2_FINGER_SWIPE_DOWN,
                    R.string.gesture_two_down, SCROLL_BACK),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_2_FINGER_SWIPE_LEFT,
                    R.string.gesture_two_left, SCROLL_FORWARD),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_2_FINGER_SWIPE_RIGHT,
                    R.string.gesture_two_right, SCROLL_BACK),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_3_FINGER_SINGLE_TAP,
                    R.string.gesture_three_tap, READ_TOP),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_3_FINGER_DOUBLE_TAP,
                    R.string.gesture_three_double, COPY),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_3_FINGER_TRIPLE_TAP,
                    R.string.gesture_three_triple, SAY_POSITION),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_3_FINGER_SWIPE_LEFT,
                    R.string.gesture_three_left, GRAN_PREV),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_3_FINGER_SWIPE_RIGHT,
                    R.string.gesture_three_right, GRAN_NEXT),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_3_FINGER_SWIPE_UP,
                    R.string.gesture_three_up, BACK),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_3_FINGER_SWIPE_DOWN,
                    R.string.gesture_three_down, HOME),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_4_FINGER_SINGLE_TAP,
                    R.string.gesture_four_tap, RECENTS),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_4_FINGER_DOUBLE_TAP,
                    R.string.gesture_four_double, ACTION_MENU),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_4_FINGER_SWIPE_LEFT,
                    R.string.gesture_four_left, KIND_PREV),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_4_FINGER_SWIPE_RIGHT,
                    R.string.gesture_four_right, KIND_NEXT),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_4_FINGER_SWIPE_UP,
                    R.string.gesture_four_up, SPELL),
            new Spec(android.accessibilityservice.AccessibilityService.GESTURE_4_FINGER_SWIPE_DOWN,
                    R.string.gesture_four_down, WORDS),
    };

    private Gestures() {}

    public static Spec specFor(int gestureId) {
        for (Spec spec : ALL) {
            if (spec.id == gestureId) return spec;
        }
        return null;
    }

    public static Spec specForAction(String action) {
        for (Spec spec : ALL) {
            if (spec.defaultAction.equals(action)) return spec;
        }
        return null;
    }

    public static List<String> actionKeys() {
        List<String> keys = new ArrayList<String>(ACTIONS.length);
        for (String action : ACTIONS) keys.add(action);
        return keys;
    }

    /** What an action is called on screen. */
    public static String label(Context context, String action) {
        if (action == null) return "";
        if (NEXT_ITEM.equals(action)) return context.getString(R.string.action_next_item);
        if (PREV_ITEM.equals(action)) return context.getString(R.string.action_prev_item);
        if (GRAN_NEXT.equals(action)) return context.getString(R.string.action_gran_next);
        if (GRAN_PREV.equals(action)) return context.getString(R.string.action_gran_prev);
        if (ACTIVATE.equals(action)) return context.getString(R.string.action_activate);
        if (LONG_PRESS.equals(action)) return context.getString(R.string.action_long_press);
        if (STOP_SPEECH.equals(action)) return context.getString(R.string.action_stop);
        if (READ_HERE.equals(action)) return context.getString(R.string.action_read_here);
        if (READ_TOP.equals(action)) return context.getString(R.string.action_read_top);
        if (SCROLL_FORWARD.equals(action)) return context.getString(R.string.action_scroll_forward);
        if (SCROLL_BACK.equals(action)) return context.getString(R.string.action_scroll_back);
        if (BACK.equals(action)) return context.getString(R.string.action_back);
        if (HOME.equals(action)) return context.getString(R.string.action_home);
        if (RECENTS.equals(action)) return context.getString(R.string.action_recents);
        if (OPEN_SETTINGS.equals(action)) return context.getString(R.string.action_settings);
        if (COPY.equals(action)) return context.getString(R.string.action_copy);
        if (SELECT_ALL.equals(action)) return context.getString(R.string.action_select_all);
        if (SPELL.equals(action)) return context.getString(R.string.action_spell);
        if (WORDS.equals(action)) return context.getString(R.string.action_words);
        if (SAY_POSITION.equals(action)) return context.getString(R.string.action_position);
        if (KIND_NEXT.equals(action)) return context.getString(R.string.action_kind_next);
        if (KIND_PREV.equals(action)) return context.getString(R.string.action_kind_prev);
        if (CYCLE_KIND.equals(action)) return context.getString(R.string.action_cycle_kind);
        if (ACTION_MENU.equals(action)) return context.getString(R.string.action_menu);
        if (FIND_TEXT.equals(action)) return context.getString(R.string.action_find);
        if (CHAR_NEXT.equals(action)) return context.getString(R.string.action_char_next);
        if (CHAR_PREV.equals(action)) return context.getString(R.string.action_char_prev);
        if (WORD_NEXT.equals(action)) return context.getString(R.string.action_word_next);
        if (WORD_PREV.equals(action)) return context.getString(R.string.action_word_prev);
        if (LINE_NEXT.equals(action)) return context.getString(R.string.action_line_next);
        if (LINE_PREV.equals(action)) return context.getString(R.string.action_line_prev);
        if (PARA_NEXT.equals(action)) return context.getString(R.string.action_para_next);
        if (PARA_PREV.equals(action)) return context.getString(R.string.action_para_prev);
        return action;
    }
}
