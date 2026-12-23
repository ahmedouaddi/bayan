package com.ahmed.bayan;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * The screen reader logic itself: what happens on a hover event, on a swipe, on a
 * window change, and so on. All of it runs on the main thread.
 */
public final class ReaderController implements Speech.Listener {

    private static final long HOVER_DEBOUNCE_MS = 200;
    private static final long WINDOW_DEBOUNCE_MS = 1200;
    private static final long ANNOUNCE_DEBOUNCE_MS = 400;
    private static final String CONTINUOUS_TAG = "cont";

    private final AccessibilityService service;
    private final ReaderSettings settings;
    private final Describer describer;
    private final Speech speech;
    private final Earcons earcons;
    private final Haptics haptics;
    private final Handler main = new Handler(Looper.getMainLooper());

    private List<AccessibilityNodeInfo> items = new ArrayList<AccessibilityNodeInfo>();
    private int index = -1;
    private AccessibilityNodeInfo current;
    private boolean stale = true;

    private boolean continuous = false;
    private boolean paused = false;
    private Granularity granularity;
    private int granularPosition = -1;

    private String lastHoverKey = "";
    private long lastHoverAt = 0;
    private String lastWindowLabel = "";
    private long lastWindowAt = 0;
    private String lastAnnouncement = "";
    private long lastAnnouncementAt = 0;
    private String lastSpoken = "";
    /** True while another spoken screen reader is switched on: Bayan keeps quiet. */
    private boolean suppressed = false;

    public ReaderController(AccessibilityService service) {
        this.service = service;
        this.settings = new ReaderSettings(service);
        this.describer = new Describer(service, settings);
        this.speech = new Speech(service, settings, this);
        this.earcons = new Earcons(service, settings);
        this.haptics = new Haptics(service, settings);
        this.granularity = Granularity.byName(settings.granularityName());
    }

    public void start() {
        refreshSuppression();
        speech.start();
        earcons.start();
    }

    /**
     * TalkBack and Bayan must not talk over each other. While any other spoken
     * accessibility service is enabled, Bayan follows the screen silently and
     * says nothing until it is the only reader left.
     */
    private void refreshSuppression() {
        suppressed = false;
        try {
            android.view.accessibility.AccessibilityManager am =
                    (android.view.accessibility.AccessibilityManager)
                            service.getSystemService(Context.ACCESSIBILITY_SERVICE);
            if (am == null) return;
            List<android.accessibilityservice.AccessibilityServiceInfo> list =
                    am.getEnabledAccessibilityServiceList(
                            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_SPOKEN);
            if (list == null) return;
            String self = service.getPackageName();
            for (android.accessibilityservice.AccessibilityServiceInfo info : list) {
                if (info == null || info.getResolveInfo() == null) continue;
                android.content.pm.ServiceInfo si = info.getResolveInfo().serviceInfo;
                if (si == null) continue;
                if (!self.equals(si.packageName)) {
                    suppressed = true;
                    return;
                }
            }
        } catch (Throwable ignored) {}
    }

    public boolean isSuppressed() {
        return suppressed;
    }

    private void say(String text, boolean flush, String tag) {
        if (suppressed) return;
        speech.speak(text, flush, tag);
    }

    private void sound(int kind) {
        if (suppressed) return;
        earcons.play(kind);
    }

    public void stop() {
        continuous = false;
        speech.release();
        earcons.release();
    }

    public void reloadLanguage() {
        speech.applyLanguage();
        speech.applyVoice();
    }

    /** Called when the settings screen changes the engine, the voice or the language. */
    public void reloadSpeech() {
        speech.restart();
    }

    /** Spoken once when the system connects the service, so it is clear it is on. */
    public void sayReady() {
        say(service.getString(R.string.status_on), true, null);
    }

    public void onInterrupt() {
        continuous = false;
        speech.stop();
    }

    // ---- accessibility events ---------------------------------------------------

    public void onEvent(AccessibilityEvent event) {
        if (event == null) return;
        switch (event.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_HOVER_ENTER:
                onHover(event);
                break;
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                onWindowChanged(event);
                break;
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
            case AccessibilityEvent.TYPE_VIEW_SCROLLED:
                stale = true;
                break;
            case AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED:
                onAccessibilityFocused(event);
                break;
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                sound(Earcons.CLICK);
                break;
            case AccessibilityEvent.TYPE_VIEW_LONG_CLICKED:
                sound(Earcons.LONG_CLICK);
                break;
            case AccessibilityEvent.TYPE_ANNOUNCEMENT:
                onAnnouncement(event);
                break;
            default:
                break;
        }
    }

    private void onHover(AccessibilityEvent event) {
        AccessibilityNodeInfo source;
        try {
            source = event.getSource();
        } catch (Throwable t) {
            source = null;
        }
        if (source == null) return;

        boolean visible;
        try {
            visible = source.isVisibleToUser();
        } catch (Throwable t) {
            visible = true;
        }
        if (!visible) return;

        long now = SystemClock.uptimeMillis();
        String key = NodeScanner.keyOf(source);
        if (key.equals(lastHoverKey) && now - lastHoverAt < HOVER_DEBOUNCE_MS) return;
        lastHoverKey = key;
        lastHoverAt = now;

        continuous = false;
        paused = false;
        current = source;
        index = -1;
        granularPosition = -1;
        stale = true;

        focus(source);
        sound(Earcons.FOCUS);
        announce(source);
    }

    /** An app moved the accessibility focus by itself: say what it landed on. */
    private void onAccessibilityFocused(AccessibilityEvent event) {
        if (speech.isSpeaking()) return;
        AccessibilityNodeInfo source;
        try {
            source = event.getSource();
        } catch (Throwable t) {
            source = null;
        }
        if (source == null) return;
        if (current != null && NodeScanner.same(current, source)) return;
        if (NodeScanner.labelOf(source).length() == 0) return;
        current = source;
        index = -1;
        granularPosition = -1;
        stale = true;
        sound(Earcons.FOCUS);
        announce(source);
    }

    /** A toast or a live region: read it, but do not repeat the same one. */
    private void onAnnouncement(AccessibilityEvent event) {
        if (event.getText() == null) return;
        StringBuilder sb = new StringBuilder();
        for (CharSequence part : event.getText()) {
            if (part == null) continue;
            String text = part.toString().trim();
            if (text.length() == 0) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(text);
        }
        String text = sb.toString();
        if (text.length() == 0) return;
        long now = SystemClock.uptimeMillis();
        if (text.equals(lastAnnouncement) && now - lastAnnouncementAt < ANNOUNCE_DEBOUNCE_MS) return;
        lastAnnouncement = text;
        lastAnnouncementAt = now;
        lastSpoken = text;
        sound(Earcons.WINDOW);
        say(text, true, null);
    }

    private void onWindowChanged(AccessibilityEvent event) {
        refreshSuppression();
        stale = true;
        index = -1;
        current = null;
        granularPosition = -1;
        continuous = false;
        lastHoverKey = "";

        if (!settings.announceWindows()) return;

        String label = describer.windowLabel(event);
        if (label == null || label.length() == 0) return;

        long now = SystemClock.uptimeMillis();
        if (label.equals(lastWindowLabel) && now - lastWindowAt < WINDOW_DEBOUNCE_MS) return;
        lastWindowLabel = label;
        lastWindowAt = now;

        lastSpoken = label;
        sound(Earcons.WINDOW);
        say(label, true, null);
    }

    // ---- speaking ---------------------------------------------------------------

    private void announce(AccessibilityNodeInfo node) {
        String text = describer.describe(node);
        if (text == null || text.length() == 0) return;
        lastSpoken = text;
        haptics.tick();
        say(text, true, null);
    }

    private void focus(AccessibilityNodeInfo node) {
        if (node == null) return;
        try {
            if (!node.isAccessibilityFocused()) {
                node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
            }
        } catch (Throwable ignored) {}
    }

    // ---- moving through items ---------------------------------------------------

    private void ensureList() {
        List<AccessibilityNodeInfo> fresh = NodeScanner.scan(service);
        int found = -1;
        if (current != null) {
            for (int i = 0; i < fresh.size(); i++) {
                if (NodeScanner.same(fresh.get(i), current)) {
                    found = i;
                    break;
                }
            }
        }
        items = fresh;
        if (found >= 0) {
            index = found;
        }
        if (index >= items.size()) index = items.size() - 1;
        if (index < -1) index = -1;
        stale = false;
    }

    public void move(boolean forward) {
        continuous = false;
        paused = false;
        if (stale || items.isEmpty()) ensureList();
        if (items.isEmpty()) {
            sound(Earcons.ERROR);
            return;
        }

        int next;
        if (index < 0) {
            next = forward ? 0 : items.size() - 1;
        } else {
            next = index + (forward ? 1 : -1);
        }

        if (next < 0) {
            sound(Earcons.FIRST);
            return;
        }
        if (next >= items.size()) {
            sound(Earcons.LAST);
            return;
        }

        AccessibilityNodeInfo previous = current;
        index = next;
        current = items.get(index);
        granularPosition = -1;
        focus(current);
        if (index == 0) {
            sound(Earcons.FIRST);
        } else if (index == items.size() - 1) {
            sound(Earcons.LAST);
        } else if (NodeScanner.isList(current) && (previous == null || !NodeScanner.isList(previous))) {
            sound(Earcons.LIST_ENTER);
        } else if (previous != null && NodeScanner.isList(previous) && !NodeScanner.isList(current)) {
            sound(Earcons.LIST_EXIT);
        } else {
            sound(forward ? Earcons.NEXT : Earcons.PREV);
        }
        announce(current);
    }

    public void moveGranularity(boolean forward) {
        continuous = false;
        paused = false;
        if (current == null) {
            move(forward);
            return;
        }
        String text = describer.primaryLabel(current);
        List<String> parts = Granularity.split(text, granularity);
        if (parts.isEmpty()) {
            move(forward);
            return;
        }

        if (granularPosition < 0) {
            granularPosition = forward ? 0 : parts.size() - 1;
        } else {
            granularPosition += forward ? 1 : -1;
        }

        if (granularPosition < 0 || granularPosition >= parts.size()) {
            granularPosition = -1;
            move(forward);
            return;
        }

        String part = parts.get(granularPosition);
        if (part == null || part.length() == 0) return;
        lastSpoken = part;
        focus(current);
        sound(forward ? Earcons.STEP_NEXT : Earcons.STEP_PREV);
        haptics.tick();
        say(part, true, null);
    }

    public void changeGranularity(boolean forward) {
        granularity = forward ? granularity.next() : granularity.previous();
        granularPosition = -1;
        settings.setGranularityName(granularity.name());
        sound(Earcons.STEP_NEXT);
        say(granularityName(granularity), true, null);
    }

    private String granularityName(Granularity g) {
        switch (g) {
            case CHARACTER: return service.getString(R.string.gran_character);
            case WORD: return service.getString(R.string.gran_word);
            case LINE: return service.getString(R.string.gran_line);
            case PARAGRAPH:
            default: return service.getString(R.string.gran_paragraph);
        }
    }

    // ---- jumping from one kind of thing to the next -----------------------------

    public void jumpToKind(boolean forward) {
        continuous = false;
        paused = false;
        String kind = settings.elementKind();
        if (stale || items.isEmpty()) ensureList();
        if (items.isEmpty()) {
            sound(Earcons.ERROR);
            return;
        }
        int start = index < 0 ? (forward ? -1 : items.size()) : index;
        int found = -1;
        for (int step = 1; step <= items.size(); step++) {
            int at = start + (forward ? step : -step);
            if (at < 0 || at >= items.size()) break;
            if (NodeScanner.isKind(items.get(at), kind)) {
                found = at;
                break;
            }
        }
        if (found < 0) {
            sound(Earcons.ERROR);
            say(service.getString(R.string.kind_none), true, null);
            return;
        }
        index = found;
        current = items.get(index);
        granularPosition = -1;
        focus(current);
        sound(forward ? Earcons.NEXT : Earcons.PREV);
        announce(current);
    }

    public void cycleKind(boolean forward) {
        String[] kinds = NodeScanner.KINDS;
        String current = settings.elementKind();
        int at = 0;
        for (int i = 0; i < kinds.length; i++) {
            if (kinds[i].equals(current)) {
                at = i;
                break;
            }
        }
        at = (at + (forward ? 1 : kinds.length - 1)) % kinds.length;
        settings.setElementKind(kinds[at]);
        sound(Earcons.STEP_NEXT);
        say(service.getString(R.string.kind_chosen) + " "
                + service.getString(kindNameRes(kinds[at])), true, null);
    }

    private int kindNameRes(String kind) {
        if (NodeScanner.KIND_LINK.equals(kind)) return R.string.kind_link;
        if (NodeScanner.KIND_LIST.equals(kind)) return R.string.kind_list;
        if (NodeScanner.KIND_BUTTON.equals(kind)) return R.string.kind_button;
        if (NodeScanner.KIND_FIELD.equals(kind)) return R.string.kind_field;
        return R.string.kind_heading;
    }

    // ---- reading what you are on -------------------------------------------------

    public void copyCurrent() {
        String text = current == null ? "" : describer.primaryLabel(current);
        if (text == null || text.length() == 0) {
            sound(Earcons.ERROR);
            say(service.getString(R.string.nothing_to_copy), true, null);
            return;
        }
        try {
            ClipboardManager clipboard =
                    (ClipboardManager) service.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText(service.getString(R.string.app_name), text));
            }
        } catch (Throwable t) {
            sound(Earcons.ERROR);
            return;
        }
        sound(Earcons.CLICK);
        say(service.getString(R.string.copied) + ", " + text, true, null);
    }

    /** Reads the current item one letter at a time. */
    public void spellCurrent() {
        if (current == null) {
            sound(Earcons.ERROR);
            return;
        }
        String text = describer.primaryLabel(current);
        List<String> letters = Granularity.split(text, Granularity.CHARACTER);
        if (letters.isEmpty()) {
            sound(Earcons.ERROR);
            return;
        }
        speakPieces(letters);
    }

    /** Reads the current item one word at a time. */
    public void readWordsCurrent() {
        if (current == null) {
            sound(Earcons.ERROR);
            return;
        }
        String text = describer.primaryLabel(current);
        List<String> words = Granularity.split(text, Granularity.WORD);
        if (words.isEmpty()) {
            sound(Earcons.ERROR);
            return;
        }
        speakPieces(words);
    }

    private void speakPieces(List<String> pieces) {
        continuous = false;
        speech.stop();
        sound(Earcons.SPEECH_START);
        StringBuilder sb = new StringBuilder();
        for (String piece : pieces) {
            if (piece == null || piece.length() == 0) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(piece);
        }
        lastSpoken = sb.toString();
        say(sb.toString(), true, null);
    }

    /** Says where the cursor is on the screen. */
    public void sayPosition() {
        if (stale || items.isEmpty()) ensureList();
        if (items.isEmpty() || index < 0) {
            sound(Earcons.ERROR);
            say(service.getString(R.string.kind_none), true, null);
            return;
        }
        String position = service.getString(R.string.position_of, index + 1, items.size());
        String label = current == null ? "" : describer.primaryLabel(current);
        String text = label.length() == 0 ? position : position + ", " + label;
        sound(Earcons.STEP_NEXT);
        say(text, true, null);
    }

    /** Everything quiet, at once. */
    public void stopAll() {
        continuous = false;
        paused = true;
        speech.stop();
        earcons.silence();
    }

    // ---- continuous reading -----------------------------------------------------

    public void readFromTop() {
        continuous = false;
        speech.stop();
        if (stale || items.isEmpty()) ensureList();
        if (items.isEmpty()) {
            sound(Earcons.ERROR);
            return;
        }
        index = 0;
        continuous = true;
        sound(Earcons.SPEECH_START);
        speakContinuous(true);
    }

    public void readFromCurrent() {
        if (stale || items.isEmpty()) ensureList();
        if (items.isEmpty()) {
            sound(Earcons.ERROR);
            return;
        }
        if (index < 0) index = 0;
        if (index >= items.size()) index = items.size() - 1;
        continuous = false;
        speech.stop();
        continuous = true;
        sound(Earcons.SPEECH_START);
        speakContinuous(true);
    }

    private void speakContinuous(boolean flush) {
        while (continuous && index >= 0 && index < items.size()) {
            AccessibilityNodeInfo node = items.get(index);
            current = node;
            focus(node);
            String text = describer.describe(node);
            if (text == null || text.length() == 0) {
                index++;
                continue;
            }
            lastSpoken = text;
            say(text, flush, CONTINUOUS_TAG);
            return;
        }
        continuous = false;
    }

    @Override
    public void onUtteranceDone(String utteranceId) {
        if (utteranceId != null && utteranceId.startsWith(CONTINUOUS_TAG) && continuous) {
            index++;
            speakContinuous(false);
        }
    }

    @Override
    public void onUtteranceStopped(String utteranceId, boolean interrupted) {
        // A stopped utterance means the user moved on; nothing to do.
    }

    @Override
    public void onEngineFallback(String enginePackage) {
        // Said once, so a missing engine is not a silent reader.
        say(service.getString(R.string.engine_missing), true, null);
    }

    public void togglePause() {
        if (speech.isSpeaking()) {
            continuous = false;
            speech.stop();
            sound(Earcons.SPEECH_STOP);
            paused = true;
            return;
        }
        if (paused && lastSpoken != null && lastSpoken.length() > 0) {
            paused = false;
            sound(Earcons.SPEECH_START);
            say(lastSpoken, true, null);
        } else {
            paused = false;
        }
    }

    // ---- scrolling --------------------------------------------------------------

    public void scroll(boolean forward) {
        continuous = false;
        AccessibilityNodeInfo target = scrollableAround(current);
        if (target == null) {
            try {
                target = findScrollable(service.getRootInActiveWindow(), 0);
            } catch (Throwable ignored) {}
        }
        if (target == null) {
            sound(Earcons.ERROR);
            return;
        }
        boolean changed;
        try {
            changed = target.performAction(forward
                    ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        } catch (Throwable t) {
            changed = false;
        }
        sound(changed ? Earcons.STEP_NEXT : (forward ? Earcons.LAST : Earcons.FIRST));
        stale = true;
    }

    private AccessibilityNodeInfo scrollableAround(AccessibilityNodeInfo node) {
        int guard = 0;
        while (node != null && guard++ < 25) {
            try {
                if (node.isScrollable()) return node;
            } catch (Throwable ignored) {}
            try {
                node = node.getParent();
            } catch (Throwable t) {
                node = null;
            }
        }
        return null;
    }

    private AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 40) return null;
        try {
            if (node.isVisibleToUser() && node.isScrollable()) return node;
        } catch (Throwable ignored) {}
        int count;
        try {
            count = Math.min(node.getChildCount(), 100);
        } catch (Throwable t) {
            return null;
        }
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {}
            if (child == null) continue;
            AccessibilityNodeInfo found = findScrollable(child, depth + 1);
            if (found != null) return found;
        }
        return null;
    }

    // ---- gestures ---------------------------------------------------------------

    public boolean onGesture(int gestureId) {
        switch (gestureId) {
            case AccessibilityService.GESTURE_SWIPE_RIGHT:
                move(true);
                return true;
            case AccessibilityService.GESTURE_SWIPE_LEFT:
                move(false);
                return true;
            case AccessibilityService.GESTURE_SWIPE_DOWN:
                moveGranularity(true);
                return true;
            case AccessibilityService.GESTURE_SWIPE_UP:
                moveGranularity(false);
                return true;

            case AccessibilityService.GESTURE_2_FINGER_SINGLE_TAP:
                togglePause();
                return true;
            case AccessibilityService.GESTURE_2_FINGER_DOUBLE_TAP:
                readFromCurrent();
                return true;
            case AccessibilityService.GESTURE_2_FINGER_TRIPLE_TAP:
                openSettings();
                return true;
            case AccessibilityService.GESTURE_2_FINGER_SWIPE_UP:
                scroll(true);
                return true;
            case AccessibilityService.GESTURE_2_FINGER_SWIPE_DOWN:
                scroll(false);
                return true;
            case AccessibilityService.GESTURE_2_FINGER_SWIPE_LEFT:
                scroll(true);
                return true;
            case AccessibilityService.GESTURE_2_FINGER_SWIPE_RIGHT:
                scroll(false);
                return true;

            case AccessibilityService.GESTURE_3_FINGER_SINGLE_TAP:
                readFromTop();
                return true;
            case AccessibilityService.GESTURE_3_FINGER_DOUBLE_TAP:
                copyCurrent();
                return true;
            case AccessibilityService.GESTURE_3_FINGER_TRIPLE_TAP:
                sayPosition();
                return true;
            case AccessibilityService.GESTURE_3_FINGER_SWIPE_LEFT:
                changeGranularity(false);
                return true;
            case AccessibilityService.GESTURE_3_FINGER_SWIPE_RIGHT:
                changeGranularity(true);
                return true;
            case AccessibilityService.GESTURE_3_FINGER_SWIPE_UP:
                global(AccessibilityService.GLOBAL_ACTION_BACK);
                return true;
            case AccessibilityService.GESTURE_3_FINGER_SWIPE_DOWN:
                global(AccessibilityService.GLOBAL_ACTION_HOME);
                return true;

            case AccessibilityService.GESTURE_4_FINGER_SINGLE_TAP:
                global(AccessibilityService.GLOBAL_ACTION_RECENTS);
                return true;
            case AccessibilityService.GESTURE_4_FINGER_DOUBLE_TAP:
                cycleKind(true);
                return true;
            case AccessibilityService.GESTURE_4_FINGER_SWIPE_LEFT:
                jumpToKind(false);
                return true;
            case AccessibilityService.GESTURE_4_FINGER_SWIPE_RIGHT:
                jumpToKind(true);
                return true;
            case AccessibilityService.GESTURE_4_FINGER_SWIPE_UP:
                spellCurrent();
                return true;
            case AccessibilityService.GESTURE_4_FINGER_SWIPE_DOWN:
                readWordsCurrent();
                return true;

            default:
                return false;
        }
    }

    private void global(int action) {
        boolean done;
        try {
            done = service.performGlobalAction(action);
        } catch (Throwable t) {
            done = false;
        }
        sound(done ? Earcons.CLICK : Earcons.ERROR);
    }

    public void scrollBack() {
        scroll(false);
    }

    // ---- keyboard ---------------------------------------------------------------

    public boolean onKeyEvent(KeyEvent event) {
        if (event == null) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;

        echoTypedKey(event);

        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                move(true);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                move(false);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                moveGranularity(true);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                moveGranularity(false);
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                if (isEditing()) return false;
                clickCurrent();
                return true;
            case KeyEvent.KEYCODE_TAB:
                if ((event.getMetaState() & KeyEvent.META_CTRL_ON) != 0) {
                    jumpToKind((event.getMetaState() & KeyEvent.META_SHIFT_ON) == 0);
                    return true;
                }
                return false;
            case KeyEvent.KEYCODE_P:
                if ((event.getMetaState() & KeyEvent.META_CTRL_ON) != 0 && !isEditing()) {
                    sayPosition();
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    /** Reads out the character a hardware keyboard just typed into a text field. */
    private void echoTypedKey(KeyEvent event) {
        int meta = event.getMetaState();
        if ((meta & (KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON | KeyEvent.META_META_ON)) != 0) return;
        if (!isEditing()) return;

        String word = null;
        if (event.getKeyCode() == KeyEvent.KEYCODE_DEL) {
            word = service.getString(R.string.key_deleted);
        } else {
            int unicode = event.getUnicodeChar(meta);
            if (unicode == 0) return;
            if (unicode == ' ') {
                word = service.getString(R.string.key_space);
            } else {
                String ch = new String(Character.toChars(unicode));
                if (ch.trim().length() == 0) return;
                word = ch;
            }
        }
        if (word == null || word.length() == 0) return;
        lastSpoken = word;
        say(word, true, null);
    }

    private boolean isEditing() {
        try {
            AccessibilityNodeInfo root = service.getRootInActiveWindow();
            if (root == null) return false;
            AccessibilityNodeInfo input = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            return input != null && input.isEditable();
        } catch (Throwable t) {
            return false;
        }
    }

    private void clickCurrent() {
        if (current == null) {
            move(true);
            return;
        }
        boolean done;
        try {
            done = current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        } catch (Throwable t) {
            done = false;
        }
        sound(done ? Earcons.CLICK : Earcons.ERROR);
    }

    public void openSettings() {
        try {
            Intent intent = new Intent(service, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            service.startActivity(intent);
        } catch (Throwable ignored) {}
    }

    // Keep the Handler referenced so it is not optimised away (post used for TTS callbacks).
    @SuppressWarnings("unused")
    private void post(Runnable r) {
        main.post(r);
    }
}
