package com.ahmed.bayan;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.TouchInteractionController;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.accessibilityservice.AccessibilityGestureEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import com.ahmed.bayan.gestures.GestureManifold;
import com.ahmed.bayan.gestures.GestureMatcher;
import com.ahmed.bayan.port.Performance;

import java.util.ArrayList;
import java.util.List;

/**
 * Owns the touch screen while Bayan is on, on Android 13 and later.
 *
 * This follows TalkBack: the service takes a TouchInteractionController, receives the raw
 * motion events itself, decides what the touch is, and then tells the framework what to do
 * with it. The one thing it never does is delegate, so a touch can no longer fall through to
 * the app or to the launcher. That fall-through is what opened recent apps: with no owner in
 * the accessibility layer, a swipe up from the bottom is the system's own gesture.
 *
 * How a touch is decided, in TalkBack's order:
 * - a finger that stays still for a moment becomes touch exploration: the framework takes the
 *   rest of the interaction and sends hover events, which is what Bayan already speaks;
 * - a finger that moves past the touch slop is a swipe, and it runs the action mapped to it;
 * - a quick tap does nothing on its own, a second tap within the double tap time activates the
 *   focused item, and a second tap held down is a long click;
 * - two or more fingers are a multi-finger gesture.
 *
 * The only delegation is inside Bayan's own settings screen, so the app stays operable when the
 * reader has the rest of the phone.
 */
public final class TouchRouter {

    /** What the router asks the reader to do. */
    public interface Reader {
        void runGestureAction(String action);
        void activateCurrent();
        void stopSpeech();
        void touchAt(int x, int y);
        void logTouchAt(int x, int y, String what);
    }

    private static final long EXPLORE_DELAY_MS = 220;
    private static final long DOUBLE_TAP_MS = 320;
    private static final long HOLD_MS = 420;

    private final AccessibilityService service;
    private final Reader reader;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final int slop;

    private TouchInteractionController controller;
    private Callback callback;
    private boolean running = false;

    /**
     * SandFly's gesture detector, ported whole. It decides what a touch is; the router hands it
     * the motion events and does what it reports. When it is null (Android 12 and older) the
     * older detection in handleWithoutDetector still runs.
     */
    private GestureManifold manifold;

    private long downAt = 0;
    private float downX = 0;
    private float downY = 0;
    private float lastX = 0;
    private float lastY = 0;
    private boolean moved = false;
    private int pointers = 1;
    private boolean delegated = false;
    private boolean holdFired = false;
    private long lastTapAt = 0;
    private boolean awaitingSecondTap = false;
    private boolean touchStarted = false;

    private final Runnable explore = new Runnable() {
        @Override public void run() {
            if (!touchStarted || moved || pointers > 1 || delegated) return;
            requestExploration("held finger");
        }
    };

    private final Runnable hold = new Runnable() {
        @Override public void run() {
            if (!touchStarted || moved || pointers > 1 || delegated || holdFired) return;
            holdFired = true;
            try {
                controller.performLongClickAndStartDrag();
                EventLog.add(service, "touch: long click and drag");
            } catch (Throwable t) {
                EventLog.add(service, "touch: long click failed " + t.getClass().getSimpleName());
            }
        }
    };

    private final Runnable clearSecondTap = new Runnable() {
        @Override public void run() {
            awaitingSecondTap = false;
        }
    };

    public TouchRouter(AccessibilityService service, Reader reader) {
        this.service = service;
        this.reader = reader;
        this.slop = ViewConfiguration.get(service).getScaledTouchSlop();
    }

    public boolean isRunning() {
        return running;
    }

    public String stateText() {
        try {
            return controller == null ? "no controller" : stateName(controller.getState());
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /** Takes the touch pipeline. Returns false when this Android version has no controller. */
    public boolean start() {
        if (Build.VERSION.SDK_INT < 33) return false;
        if (running) return true;
        try {
            controller = service.getTouchInteractionController(Display.DEFAULT_DISPLAY);
            if (controller == null) {
                EventLog.add(service, "touch: no TouchInteractionController");
                return false;
            }
            callback = new Callback();
            controller.registerCallback(service.getMainExecutor(), callback);
            startManifold();
            running = true;
            EventLog.add(service, "touch: router took the touch pipeline, state=" + stateText());
            requestExploration("start");
            return true;
        } catch (Throwable t) {
            EventLog.add(service, "touch: router failed " + t.getClass().getSimpleName());
            running = false;
            controller = null;
            return false;
        }
    }

    /** Builds SandFly's detector with the gestures Bayan can act on. */
    private void startManifold() {
        try {
            List<String> supported = new ArrayList<>();
            for (Gestures.Spec spec : Gestures.ALL) supported.add(String.valueOf(spec.id));
            manifold = new GestureManifold(
                    service,
                    new ManifoldListener(),
                    new ManifoldConfig(),
                    new SilentAnalytics(),
                    Display.DEFAULT_DISPLAY,
                    supported);
            manifold.setMultiFingerGesturesEnabled(true);
            EventLog.add(service, "touch: SandFly's gesture detector started with "
                    + supported.size() + " gestures");
        } catch (Throwable t) {
            manifold = null;
            EventLog.add(service, "touch: gesture detector failed to start: "
                    + t.getClass().getSimpleName());
        }
    }

    /** What the detector reports. */
    private final class ManifoldListener implements GestureManifold.Listener {
        @Override public void onGestureStarted(int gestureId) {
            // Nothing to do until the gesture completes.
        }

        @Override public void onGestureCompleted(AccessibilityGestureEvent event) {
            if (event == null) return;
            int id = event.getGestureId();
            if (TouchGuard.isLocked()) {
                EventLog.add(service, "gesture " + id + " (" + Gestures.shapeName(id)
                        + ") ignored, touch lock is on");
                return;
            }
            if (id == GestureManifold.GESTURE_TOUCH_EXPLORE
                    || id == GestureManifold.GESTURE_TAP_UP_TOUCH_EXPLORE) {
                requestExploration("tap to explore");
                return;
            }
            String action = com.ahmed.bayan.gestures.GestureDefaults.actionFor(id);
            if (action == null) action = Gestures.defaultActionFor(id);
            EventLog.add(service, "gesture " + id + " (" + Gestures.shapeName(id) + ") -> " + action);
            if (action != null && action.length() > 0) reader.runGestureAction(action);
            requestExploration("after a gesture");
        }

        @Override public void onGestureCancelled(int gestureId) {
            requestExploration("after a cancelled gesture");
        }
    }

    /** The settings SandFly's detector asks for; Bayan keeps their defaults. */
    private static final class ManifoldConfig implements GestureManifold.GestureConfigProvider {
        @Override public boolean isGestureAssigned(int gestureId) {
            return true;
        }
    }

    /** Bayan has no analytics, so the detector's events go nowhere. */
    private static final class SilentAnalytics implements GestureMatcher.AnalyticsEventLogger {
        @Override public void logAnalyticsEvent(
                com.ahmed.bayan.gestures.GestureAnalyticsEvent analyticsEvent) {
            // No analytics.
        }
    }

    public void stop() {
        running = false;
        manifold = null;
        main.removeCallbacksAndMessages(null);
        try {
            if (controller != null && callback != null) controller.unregisterCallback(callback);
        } catch (Throwable ignored) {}
        controller = null;
        callback = null;
    }

    private final class Callback implements TouchInteractionController.Callback {
        @Override public void onStateChanged(int state) {
            EventLog.add(service, "touch: state " + stateName(state));
        }

        @Override public void onMotionEvent(MotionEvent event) {
            handle(event);
        }
    }

    private void handle(MotionEvent event) {
        try {
            if (manifold != null) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    resetInteraction();
                    touchStarted = true;
                    downX = event.getX();
                    downY = event.getY();
                    delegated = isOwnApp();
                    if (delegated) {
                        try {
                            controller.requestDelegating();
                            EventLog.add(service, "touch: delegated inside Bayan's own screen");
                        } catch (Throwable ignored) {}
                        return;
                    }
                    if (TouchGuard.isLocked()) return;
                }
                manifold.onMotionEvent(Performance.EVENT_ID_UNTRACKED, event);
                return;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: onDown(event); break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    pointers = Math.max(pointers, event.getPointerCount());
                    main.removeCallbacks(explore);
                    main.removeCallbacks(hold);
                    break;
                case MotionEvent.ACTION_MOVE: onMove(event); break;
                case MotionEvent.ACTION_UP: onUp(event); break;
                case MotionEvent.ACTION_CANCEL: resetInteraction(); break;
                default: break;
            }
        } catch (Throwable t) {
            EventLog.add(service, "touch: " + t.getClass().getSimpleName());
            resetInteraction();
            requestExploration("after an error");
        }
    }

    private void onDown(MotionEvent event) {
        resetInteraction();
        touchStarted = true;
        downAt = SystemClock.uptimeMillis();
        downX = event.getX();
        downY = event.getY();
        lastX = downX;
        lastY = downY;
        pointers = 1;
        delegated = isOwnApp();

        if (delegated) {
            try {
                controller.requestDelegating();
                EventLog.add(service, "touch: delegated inside Bayan's own screen");
            } catch (Throwable ignored) {}
            return;
        }

        if (TouchGuard.isLocked()) return;

        if (awaitingSecondTap && downAt - lastTapAt <= DOUBLE_TAP_MS) {
            main.postDelayed(hold, HOLD_MS);
            return;
        }
        awaitingSecondTap = false;
        main.postDelayed(explore, EXPLORE_DELAY_MS);
    }

    private void onMove(MotionEvent event) {
        lastX = event.getX();
        lastY = event.getY();
        if (!moved) {
            float dx = Math.abs(lastX - downX);
            float dy = Math.abs(lastY - downY);
            if (dx > slop || dy > slop) {
                moved = true;
                main.removeCallbacks(explore);
                main.removeCallbacks(hold);
            }
        }
    }

    private void onUp(MotionEvent event) {
        main.removeCallbacks(explore);
        main.removeCallbacks(hold);
        long held = SystemClock.uptimeMillis() - downAt;
        float dx = event.getX() - downX;
        float dy = event.getY() - downY;
        boolean wasDelegated = delegated;
        boolean locked = TouchGuard.isLocked();
        int fingers = Math.max(pointers, event.getPointerCount());
        boolean wasMoved = moved || Math.abs(dx) > slop || Math.abs(dy) > slop;
        boolean wasHold = holdFired;

        resetInteraction();
        if (wasDelegated) return;
        if (locked) {
            EventLog.add(service, "touch: ignored, touch lock is on");
            return;
        }

        int downX0 = (int) downX;
        int downY0 = (int) downY;
        if (fingers > 1) {
            reader.logTouchAt(downX0, downY0, fingers + " fingers" + (wasMoved ? ", moved" : ", tap"));
            multiFinger(fingers, wasMoved, dx, dy);
            requestExploration("after a multi finger gesture");
            return;
        }
        if (wasMoved) {
            reader.logTouchAt(downX0, downY0, "swipe");
            swipe(dx, dy);
            requestExploration("after a swipe");
            return;
        }
        if (wasHold) {
            requestExploration("after a long click");
            return;
        }

        long now = SystemClock.uptimeMillis();
        if (awaitingSecondTap && now - lastTapAt <= DOUBLE_TAP_MS) {
            awaitingSecondTap = false;
            main.removeCallbacks(clearSecondTap);
            reader.activateCurrent();
            EventLog.add(service, "touch: double tap activated the focused item");
            requestExploration("after a double tap");
            return;
        }
        // A tap reads what is under the finger, so a touch is never silent.
        reader.touchAt(downX0, downY0);
        awaitingSecondTap = true;
        lastTapAt = now;
        main.postDelayed(clearSecondTap, DOUBLE_TAP_MS);
    }

    /** A swipe runs the action the Gestures tab has mapped to it. */
    private void swipe(float dx, float dy) {
        String action;
        if (Math.abs(dx) > Math.abs(dy)) {
            action = dx > 0 ? Gestures.NEXT_ITEM : Gestures.PREV_ITEM;
        } else {
            action = dy > 0 ? Gestures.GRAN_NEXT : Gestures.GRAN_PREV;
        }
        reader.runGestureAction(action);
    }

    private void multiFinger(int fingers, boolean moved, float dx, float dy) {
        if (fingers >= 4) {
            if (moved) {
                reader.runGestureAction(Math.abs(dx) > Math.abs(dy)
                        ? (dx > 0 ? Gestures.KIND_NEXT : Gestures.KIND_PREV)
                        : (dy > 0 ? Gestures.WORDS : Gestures.SPELL));
            } else {
                reader.runGestureAction(Gestures.RECENTS);
            }
            return;
        }
        if (fingers == 3) {
            if (moved) {
                if (Math.abs(dx) > Math.abs(dy)) {
                    reader.runGestureAction(dx > 0 ? Gestures.GRAN_NEXT : Gestures.GRAN_PREV);
                } else {
                    reader.runGestureAction(dy > 0 ? Gestures.HOME : Gestures.BACK);
                }
            } else {
                reader.runGestureAction(Gestures.READ_TOP);
            }
            return;
        }
        // Two fingers: scroll, and a two finger tap stops speech.
        if (moved) {
            reader.runGestureAction(dy > 0 ? Gestures.SCROLL_BACK : Gestures.SCROLL_FORWARD);
        } else {
            reader.stopSpeech();
        }
    }

    private void requestExploration(String why) {
        if (!running || controller == null) return;
        try {
            int state = controller.getState();
            if (state == TouchInteractionController.STATE_TOUCH_EXPLORING
                    || state == TouchInteractionController.STATE_DELEGATING) {
                return;
            }
            controller.requestTouchExploration();
            EventLog.add(service, "touch: exploration asked for, " + why);
        } catch (Throwable t) {
            EventLog.add(service, "touch: exploration request refused, " + why);
        }
    }

    private boolean isOwnApp() {
        try {
            AccessibilityNodeInfo root = service.getRootInActiveWindow();
            if (root == null) return false;
            CharSequence pkg = root.getPackageName();
            return pkg != null && pkg.toString().equals(service.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private void resetInteraction() {
        touchStarted = false;
        moved = false;
        pointers = 1;
        delegated = false;
        holdFired = false;
        main.removeCallbacks(explore);
        main.removeCallbacks(hold);
    }

    private static String stateName(int state) {
        switch (state) {
            case TouchInteractionController.STATE_CLEAR: return "clear";
            case TouchInteractionController.STATE_TOUCH_INTERACTING: return "touching";
            case TouchInteractionController.STATE_TOUCH_EXPLORING: return "exploring";
            case TouchInteractionController.STATE_DRAGGING: return "dragging";
            case TouchInteractionController.STATE_DELEGATING: return "delegating";
            default: return "state " + state;
        }
    }
}
