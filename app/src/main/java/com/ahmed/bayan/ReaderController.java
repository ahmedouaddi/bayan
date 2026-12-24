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
public final class ReaderController implements Speech.Listener, TouchRouter.Reader {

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
    /**
     * Where the reader was in each window it has visited, so coming back to a window puts him
     * back on the item he left, not at the top. Adapted from SandFly's AccessibilityFocusActionHistory
     * (Apache License 2.0): they keep a focus record per window for the same reason.
     */
    private final java.util.HashMap<String, String> rememberedFocus = new java.util.HashMap<>();
    private String windowKey = "";
    private long lastWindowAt = 0;
    private String lastAnnouncement = "";
    private long lastAnnouncementAt = 0;
    private String lastSpoken = "";
    private ActionMenu menu;
    private boolean volumeUpHeld = false;
    private boolean volumeDownHeld = false;
    private boolean chordFired = false;
    private final Runnable chord = new Runnable() {
        @Override public void run() {
            if (!volumeUpHeld || !volumeDownHeld) return;
            chordFired = true;
            announceLock(TouchGuard.toggleLock(service));
        }
    };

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
        speech.start();
        earcons.start();
        TouchGuard.setLockListener(new TouchGuard.LockListener() {
            @Override public void onLockChanged(final boolean locked) {
                main.post(new Runnable() {
                    @Override public void run() {
                        announceLock(locked);
                    }
                });
            }
        });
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
        speech.speak(service.getString(R.string.status_on), true, null);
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
                earcons.play(Earcons.CLICK);
                break;
            case AccessibilityEvent.TYPE_VIEW_LONG_CLICKED:
                earcons.play(Earcons.LONG_CLICK);
                break;
            case AccessibilityEvent.TYPE_ANNOUNCEMENT:
                onAnnouncement(event);
                break;
            default:
                break;
        }
    }

    private void onHover(AccessibilityEvent event) {
        if (TouchGuard.isLocked()) return;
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
        earcons.play(Earcons.FOCUS);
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
        earcons.play(Earcons.FOCUS);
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
        if (settings.speakMessageTime()) {
            String time = new java.text.SimpleDateFormat("HH:mm",
                    java.util.Locale.getDefault()).format(new java.util.Date());
            text = time + ", " + text;
        }
        lastAnnouncement = text;
        lastAnnouncementAt = now;
        lastSpoken = text;
        earcons.play(Earcons.WINDOW);
        speech.speak(text, true, null);
    }

    private void onWindowChanged(AccessibilityEvent event) {
        // Remember the item he was on before this window replaces it.
        if (current != null && windowKey.length() > 0) {
            rememberedFocus.put(windowKey, NodeScanner.stableKey(current));
        }

        stale = true;
        index = -1;
        current = null;
        granularPosition = -1;
        continuous = false;
        lastHoverKey = "";

        String label = describer.windowLabel(event);
        String nextKey = windowKeyOf(event, label);
        boolean returned = !nextKey.equals(windowKey) && rememberedFocus.containsKey(nextKey);
        windowKey = nextKey;

        if (returned) restoreFocus(nextKey);

        if (!settings.announceWindows()) return;
        if (label == null || label.length() == 0) return;

        long now = SystemClock.uptimeMillis();
        if (label.equals(lastWindowLabel) && now - lastWindowAt < WINDOW_DEBOUNCE_MS) return;
        lastWindowLabel = label;
        lastWindowAt = now;

        lastSpoken = label;
        earcons.play(Earcons.WINDOW);
        speech.speak(label, true, null);
    }

    // ---- speaking ---------------------------------------------------------------

    /** Names a window by its app and title, so the same window is recognised when he returns. */
    private String windowKeyOf(AccessibilityEvent event, String label) {
        String pkg = "";
        try {
            pkg = String.valueOf(event.getPackageName());
        } catch (Throwable ignored) {}
        return pkg + "/" + (label == null ? "" : label);
    }

    /** Puts him back on the item he was on the last time this window was in front. */
    private void restoreFocus(String key) {
        String wanted = rememberedFocus.get(key);
        if (wanted == null || wanted.length() == 0) return;
        List<AccessibilityNodeInfo> fresh = NodeScanner.scan(service);
        for (AccessibilityNodeInfo node : fresh) {
            if (wanted.equals(NodeScanner.stableKey(node))) {
                current = node;
                index = -1;
                granularPosition = -1;
                stale = true;
                focus(node);
                EventLog.add(service, "focus: back in this window, returned to "
                        + NodeScanner.stableKey(node));
                announce(node);
                return;
            }
        }
    }

    private void announce(AccessibilityNodeInfo node) {
        String text = describer.describe(node);
        if (text == null || text.length() == 0) return;
        lastSpoken = text;
        haptics.tick();
        speech.speak(text, true, null);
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
            earcons.play(Earcons.ERROR);
            return;
        }

        int next;
        if (index < 0) {
            next = forward ? 0 : items.size() - 1;
        } else {
            next = index + (forward ? 1 : -1);
        }

        if (next < 0) {
            earcons.play(Earcons.FIRST);
            return;
        }
        if (next >= items.size()) {
            earcons.play(Earcons.LAST);
            return;
        }

        AccessibilityNodeInfo previous = current;
        index = next;
        current = items.get(index);
        granularPosition = -1;
        focus(current);
        if (index == 0) {
            earcons.play(Earcons.FIRST);
        } else if (index == items.size() - 1) {
            earcons.play(Earcons.LAST);
        } else if (NodeScanner.isList(current) && (previous == null || !NodeScanner.isList(previous))) {
            earcons.play(Earcons.LIST_ENTER);
        } else if (previous != null && NodeScanner.isList(previous) && !NodeScanner.isList(current)) {
            earcons.play(Earcons.LIST_EXIT);
        } else {
            earcons.play(forward ? Earcons.NEXT : Earcons.PREV);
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
        earcons.play(forward ? Earcons.STEP_NEXT : Earcons.STEP_PREV);
        haptics.tick();
        speech.speak(part, true, null);
    }

    public void changeGranularity(boolean forward) {
        granularity = forward ? granularity.next() : granularity.previous();
        granularPosition = -1;
        settings.setGranularityName(granularity.name());
        earcons.play(Earcons.STEP_NEXT);
        speech.speak(granularityName(granularity), true, null);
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
            earcons.play(Earcons.ERROR);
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
            earcons.play(Earcons.ERROR);
            speech.speak(service.getString(R.string.kind_none), true, null);
            return;
        }
        index = found;
        current = items.get(index);
        granularPosition = -1;
        focus(current);
        earcons.play(forward ? Earcons.NEXT : Earcons.PREV);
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
        earcons.play(Earcons.STEP_NEXT);
        speech.speak(service.getString(R.string.kind_chosen) + " "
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
            earcons.play(Earcons.ERROR);
            speech.speak(service.getString(R.string.nothing_to_copy), true, null);
            return;
        }
        try {
            ClipboardManager clipboard =
                    (ClipboardManager) service.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText(service.getString(R.string.app_name), text));
            }
        } catch (Throwable t) {
            earcons.play(Earcons.ERROR);
            return;
        }
        earcons.play(Earcons.CLICK);
        speech.speak(service.getString(R.string.copied) + ", " + text, true, null);
    }

    /** Reads the current item one letter at a time. */
    public void spellCurrent() {
        if (current == null) {
            earcons.play(Earcons.ERROR);
            return;
        }
        String text = describer.primaryLabel(current);
        List<String> letters = Granularity.split(text, Granularity.CHARACTER);
        if (letters.isEmpty()) {
            earcons.play(Earcons.ERROR);
            return;
        }
        speakPieces(letters);
    }

    /** Reads the current item one word at a time. */
    public void readWordsCurrent() {
        if (current == null) {
            earcons.play(Earcons.ERROR);
            return;
        }
        String text = describer.primaryLabel(current);
        List<String> words = Granularity.split(text, Granularity.WORD);
        if (words.isEmpty()) {
            earcons.play(Earcons.ERROR);
            return;
        }
        speakPieces(words);
    }

    private void speakPieces(List<String> pieces) {
        continuous = false;
        speech.stop();
        earcons.play(Earcons.SPEECH_START);
        StringBuilder sb = new StringBuilder();
        for (String piece : pieces) {
            if (piece == null || piece.length() == 0) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(piece);
        }
        lastSpoken = sb.toString();
        speech.speak(sb.toString(), true, null);
    }

    /** Says where the cursor is on the screen. */
    public void sayPosition() {
        if (stale || items.isEmpty()) ensureList();
        if (items.isEmpty() || index < 0) {
            earcons.play(Earcons.ERROR);
            speech.speak(service.getString(R.string.kind_none), true, null);
            return;
        }
        String position = service.getString(R.string.position_of, index + 1, items.size());
        String label = current == null ? "" : describer.primaryLabel(current);
        String text = label.length() == 0 ? position : position + ", " + label;
        earcons.play(Earcons.STEP_NEXT);
        speech.speak(text, true, null);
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
            earcons.play(Earcons.ERROR);
            return;
        }
        index = 0;
        continuous = true;
        earcons.play(Earcons.SPEECH_START);
        speakContinuous(true);
    }

    public void readFromCurrent() {
        if (stale || items.isEmpty()) ensureList();
        if (items.isEmpty()) {
            earcons.play(Earcons.ERROR);
            return;
        }
        if (index < 0) index = 0;
        if (index >= items.size()) index = items.size() - 1;
        continuous = false;
        speech.stop();
        continuous = true;
        earcons.play(Earcons.SPEECH_START);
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
            speech.speak(text, flush, CONTINUOUS_TAG);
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
        speech.speak(service.getString(R.string.engine_missing), true, null);
    }

    public void togglePause() {
        if (speech.isSpeaking()) {
            continuous = false;
            speech.stop();
            earcons.play(Earcons.SPEECH_STOP);
            paused = true;
            return;
        }
        if (paused && lastSpoken != null && lastSpoken.length() > 0) {
            paused = false;
            earcons.play(Earcons.SPEECH_START);
            speech.speak(lastSpoken, true, null);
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
            earcons.play(Earcons.ERROR);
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
        earcons.play(changed ? Earcons.STEP_NEXT : (forward ? Earcons.LAST : Earcons.FIRST));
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

    /**
     * Every gesture the framework sends is consumed. TalkBack does the same
     * (TalkBackService.handleOnGestureById ends with return true): a gesture handed back is a
     * gesture the launcher is free to run, and a swipe up from the bottom then opens recent apps.
     */
    public boolean onGesture(int gestureId) {
        String action = settings.actionFor(gestureId);
        if (action == null || action.length() == 0) {
            if (settings.hasStoredAction(gestureId)) {
                // Set to nothing on the Gestures tab: that is his choice, not a missing default.
                EventLog.add(service, "gesture " + gestureId + " (" + Gestures.shapeName(gestureId)
                        + ") is set to none, consumed");
                return true;
            }
            action = com.ahmed.bayan.gestures.GestureDefaults.actionFor(gestureId);
            if (action == null) action = Gestures.defaultActionFor(gestureId);
            EventLog.add(service, "gesture " + gestureId + " (" + Gestures.shapeName(gestureId)
                    + ") had no action, ran the default " + action);
        }
        if (TouchGuard.isLocked()) return true;
        runAction(action);
        return true;
    }

    // ---- the touch router's three calls -----------------------------------------

    @Override
    public void runGestureAction(String action) {
        if (TouchGuard.isLocked()) return;
        runAction(action);
    }

    @Override
    public void activateCurrent() {
        clickCurrent();
    }

    @Override
    public void stopSpeech() {
        stopAll();
    }

    /**
     * Reads whatever is under a point on the screen. Every touch comes here, so the event log
     * always answers what the last diagnostic could not: was an item found, which one, and what
     * was said.
     */
    public void touchAt(int x, int y) {
        AccessibilityNodeInfo found = NodeAtPoint.find(service, x, y);
        if (found == null) {
            EventLog.add(service, "touch at " + x + "," + y + ": nothing under the finger");
            earcons.play(Earcons.ERROR);
            return;
        }
        AccessibilityNodeInfo target = NodeAtPoint.focusFromHover(found);
        if (target == null) target = found;
        String text = NodeAtPoint.textOf(target);
        EventLog.add(service, "touch at " + x + "," + y + ": " + NodeAtPoint.describe(target)
                + " spoke: " + (text.length() == 0 ? "(nothing to say)" : text));
        current = target;
        index = -1;
        granularPosition = -1;
        stale = true;
        continuous = false;
        paused = false;
        focus(target);
        earcons.play(Earcons.FOCUS);
        announce(target);
    }

    /** Says in the log what a touch resolved to, without reading it out. */
    public void logTouchAt(int x, int y, String what) {
        AccessibilityNodeInfo found = NodeAtPoint.find(service, x, y);
        EventLog.add(service, "touch at " + x + "," + y + " (" + what + "): "
                + (found == null ? "nothing under the finger" : NodeAtPoint.describe(found)));
    }

    /** The lock has its own sound and its own words, so it is never a mystery. */
    public void announceLock(boolean locked) {
        earcons.play(locked ? Earcons.LOCK : Earcons.UNLOCK);
        // The lock state must not be cut off by the item Bayan is about to read.
        speech.speakWithMode(
                service.getString(locked ? R.string.touch_locked : R.string.touch_unlocked),
                Speech.QUEUE_MODE_UNINTERRUPTIBLE, null);
    }

    /** Spoken when the phone will not let Bayan hold the touch screen. */
    public void touchExplorationRefused() {
        earcons.play(Earcons.ERROR);
        speech.speak(service.getString(R.string.touch_refused_warning), true, null);
    }

    /** Runs one named action. Gestures, the rotor and the app's buttons all come here. */
    public void runAction(String action) {
        if (action == null) return;
        if (Gestures.NEXT_ITEM.equals(action)) { move(true); return; }
        if (Gestures.PREV_ITEM.equals(action)) { move(false); return; }
        if (Gestures.GRAN_NEXT.equals(action)) { moveGranularity(true); return; }
        if (Gestures.GRAN_PREV.equals(action)) { moveGranularity(false); return; }
        if (Gestures.CHAR_NEXT.equals(action)) { moveBy(Granularity.CHARACTER, true); return; }
        if (Gestures.CHAR_PREV.equals(action)) { moveBy(Granularity.CHARACTER, false); return; }
        if (Gestures.WORD_NEXT.equals(action)) { moveBy(Granularity.WORD, true); return; }
        if (Gestures.WORD_PREV.equals(action)) { moveBy(Granularity.WORD, false); return; }
        if (Gestures.LINE_NEXT.equals(action)) { moveBy(Granularity.LINE, true); return; }
        if (Gestures.LINE_PREV.equals(action)) { moveBy(Granularity.LINE, false); return; }
        if (Gestures.PARA_NEXT.equals(action)) { moveBy(Granularity.PARAGRAPH, true); return; }
        if (Gestures.PARA_PREV.equals(action)) { moveBy(Granularity.PARAGRAPH, false); return; }
        if (Gestures.ACTIVATE.equals(action)) { clickCurrent(); return; }
        if (Gestures.LONG_PRESS.equals(action)) { longPressCurrent(); return; }
        if (Gestures.STOP_SPEECH.equals(action)) { togglePause(); return; }
        if (Gestures.READ_HERE.equals(action)) { readFromCurrent(); return; }
        if (Gestures.READ_TOP.equals(action)) { readFromTop(); return; }
        if (Gestures.SCROLL_FORWARD.equals(action)) { scroll(true); return; }
        if (Gestures.SCROLL_BACK.equals(action)) { scroll(false); return; }
        if (Gestures.BACK.equals(action)) { global(AccessibilityService.GLOBAL_ACTION_BACK); return; }
        if (Gestures.HOME.equals(action)) { global(AccessibilityService.GLOBAL_ACTION_HOME); return; }
        if (Gestures.RECENTS.equals(action)) { global(AccessibilityService.GLOBAL_ACTION_RECENTS); return; }
        if (Gestures.OPEN_SETTINGS.equals(action)) { openSettings(); return; }
        if (Gestures.COPY.equals(action)) { copyCurrent(); return; }
        if (Gestures.SELECT_ALL.equals(action)) { selectAll(); return; }
        if (Gestures.SPELL.equals(action)) { spellCurrent(); return; }
        if (Gestures.WORDS.equals(action)) { readWordsCurrent(); return; }
        if (Gestures.SAY_POSITION.equals(action)) { sayPosition(); return; }
        if (Gestures.KIND_NEXT.equals(action)) { jumpToKind(true); return; }
        if (Gestures.KIND_PREV.equals(action)) { jumpToKind(false); return; }
        if (Gestures.CYCLE_KIND.equals(action)) { cycleKind(true); return; }
        if (Gestures.ACTION_MENU.equals(action)) { openActionMenu(); return; }
        if (Gestures.FIND_TEXT.equals(action)) { openFind(); return; }
    }

    /** Moves one step at a chosen size inside the focused item. */
    public void moveBy(Granularity size, boolean forward) {
        if (size != null && size != granularity) {
            granularity = size;
            granularPosition = -1;
            settings.setGranularityName(granularity.name());
        }
        moveGranularity(forward);
    }

    /** Selects the text of the focused item, ready to copy. */
    public void selectAll() {
        if (current == null) {
            earcons.play(Earcons.ERROR);
            return;
        }
        boolean done = false;
        try {
            android.os.Bundle args = new android.os.Bundle();
            args.putInt(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0);
            String text = describer.primaryLabel(current);
            args.putInt(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,
                    text == null ? 0 : text.length());
            done = current.performAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_SELECTION, args);
        } catch (Throwable t) {
            done = false;
        }
        if (!done) {
            try {
                done = current.performAction(
                        android.view.accessibility.AccessibilityNodeInfo.ACTION_SELECT);
            } catch (Throwable t) {
                done = false;
            }
        }
        earcons.play(done ? Earcons.CLICK : Earcons.ERROR);
        speech.speak(service.getString(done ? R.string.selected : R.string.nothing_to_copy), true, null);
    }

    /** The rotor: what can be done with the item under the cursor. */
    public void openActionMenu() {
        try {
            ensureMenu();
            String title = current == null ? "" : describer.primaryLabel(current);
            if (title == null || title.length() == 0) title = service.getString(R.string.action_menu);
            menu.showActions(title);
        } catch (Throwable t) {
            earcons.play(Earcons.ERROR);
        }
    }

    public void openFind() {
        try {
            ensureMenu();
            menu.showFind();
        } catch (Throwable t) {
            earcons.play(Earcons.ERROR);
        }
    }

    private void ensureMenu() {
        if (menu != null) return;
        menu = new ActionMenu(service, new ActionMenu.Picker() {
            @Override public void onAction(String action) {
                runAction(action);
            }

            @Override public void onFind(String text) {
                findText(text);
            }
        });
    }

    /** Finds the next item on the screen whose text contains what was typed. */
    public void findText(String query) {
        if (query == null || query.length() == 0) return;
        if (stale || items.isEmpty()) ensureList();
        if (items.isEmpty()) {
            earcons.play(Earcons.ERROR);
            return;
        }
        String needle = query.toLowerCase(java.util.Locale.getDefault());
        for (int step = 1; step <= items.size(); step++) {
            int at = (index + step + items.size()) % items.size();
            String label = describer.primaryLabel(items.get(at));
            if (label != null && label.toLowerCase(java.util.Locale.getDefault()).contains(needle)) {
                index = at;
                current = items.get(at);
                granularPosition = -1;
                focus(current);
                earcons.play(Earcons.NEXT);
                announce(current);
                return;
            }
        }
        earcons.play(Earcons.ERROR);
        speech.speak(service.getString(R.string.find_none, query), true, null);
    }

    private void longPressCurrent() {
        if (current == null) {
            earcons.play(Earcons.ERROR);
            return;
        }
        boolean done;
        try {
            done = current.performAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK);
        } catch (Throwable t) {
            done = false;
        }
        earcons.play(done ? Earcons.LONG_CLICK : Earcons.ERROR);
    }

    private void global(int action) {
        boolean done;
        try {
            done = service.performGlobalAction(action);
        } catch (Throwable t) {
            done = false;
        }
        earcons.play(done ? Earcons.CLICK : Earcons.ERROR);
    }

    public void scrollBack() {
        scroll(false);
    }

    // ---- keyboard ---------------------------------------------------------------

    public boolean onKeyEvent(KeyEvent event) {
        if (event == null) return false;

        // Both volume keys together lock or unlock touch. This is the way out when the screen
        // stops responding to anything else, so it has to work before every other key.
        boolean volumeUp = event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_UP;
        boolean volumeDown = event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN;
        if (volumeUp || volumeDown) {
            boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
            if (volumeUp) volumeUpHeld = down;
            if (volumeDown) volumeDownHeld = down;
            if (!volumeUpHeld && !volumeDownHeld) {
                main.removeCallbacks(chord);
                boolean consumed = chordFired;
                chordFired = false;
                return consumed;
            }
            if (down && volumeUpHeld && volumeDownHeld) main.postDelayed(chord, 600);
            // Once the chord has fired the keys are swallowed, so the system's own accessibility
            // shortcut, which is also both volume keys held, cannot switch the service off.
            return chordFired;
        }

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
        speech.speak(word, true, null);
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
        earcons.play(done ? Earcons.CLICK : Earcons.ERROR);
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
