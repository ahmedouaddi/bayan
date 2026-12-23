package com.ahmed.bayan;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityManager;

/**
 * Keeps the phone in touch exploration while Bayan is on.
 *
 * The fault this class exists for: Bayan asked for touch exploration once, when the service
 * connected, and never again. Android drops touch exploration routinely (after a drag, after
 * some gestures, when another service changes state). When it is dropped the reader still
 * looks on, but every touch goes to the app or to the launcher, where a swipe up from the
 * bottom opens recent apps. TalkBack never has that problem: it asks for touch exploration
 * again after every gesture and checks that the request took effect (TalkBack,
 * TouchInteractionMonitor.requestTouchExploration, and TouchExplorationModeFailureReporter).
 * This is the same idea, checked on a timer because Bayan does not own the touch pipeline yet.
 *
 * It also carries the emergency escape: a touch lock the user can turn on and off with both
 * volume keys together, so a wrong touch state can be left without opening Settings.
 */
public final class TouchGuard {

    private static final long CHECK_INTERVAL_MS = 1500;

    /** The action that puts touch exploration back. */
    public interface Reassert {
        void reassertTouchExploration();
    }

    /** Told when the lock changes state by itself, so it can be announced. */
    public interface LockListener {
        void onLockChanged(boolean locked);
    }

    /** Told once when the phone keeps refusing to explore by touch. */
    public interface Warn {
        void touchExplorationRefused();
    }

    private static volatile boolean locked = false;
    private static volatile LockListener lockListener = null;
    private static final Handler lockHandler = new Handler(Looper.getMainLooper());
    /** A lock that nobody asked to keep is released by itself, so it can never trap the screen. */
    private static final long AUTO_RELEASE_MS = 20000;
    private static volatile int reassertCount = 0;
    private static volatile boolean exploring = false;

    private final Context context;
    private final Reassert reassert;
    private final Warn warn;
    private int failures = 0;
    private boolean warned = false;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean running = false;

    private final Runnable check = new Runnable() {
        @Override public void run() {
            if (!running) return;
            boolean now = readExploring();
            exploring = now;
            if (!now) {
                reassertCount++;
                failures++;
                reassert.reassertTouchExploration();
                EventLog.add(context, "touch exploration was off, asked for it again (" + reassertCount + ")");
                if (failures >= 3 && !warned) {
                    warned = true;
                    EventLog.add(context, "touch exploration refused three times, warning the user");
                    warn.touchExplorationRefused();
                }
            } else {
                failures = 0;
                warned = false;
            }
            main.postDelayed(this, CHECK_INTERVAL_MS);
        }
    };

    public TouchGuard(Context context, Reassert reassert, Warn warn) {
        this.context = context.getApplicationContext();
        this.reassert = reassert;
        this.warn = warn;
    }

    private boolean readExploring() {
        try {
            AccessibilityManager manager = (AccessibilityManager)
                    context.getSystemService(Context.ACCESSIBILITY_SERVICE);
            return manager != null && manager.isTouchExplorationEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    public void start() {
        if (running) return;
        running = true;
        exploring = readExploring();
        EventLog.add(context, "touch guard started: sdk=" + Build.VERSION.SDK_INT
                + " exploreByTouch=" + exploring);
        main.postDelayed(check, CHECK_INTERVAL_MS);
    }

    public void stop() {
        running = false;
        main.removeCallbacks(check);
    }

    public static boolean isLocked() {
        return locked;
    }

    public static int reassertCount() {
        return reassertCount;
    }

    public static boolean exploring() {
        return exploring;
    }

    public static void setLockListener(LockListener listener) {
        lockListener = listener;
    }

    private static final Runnable autoRelease = new Runnable() {
        @Override public void run() {
            if (!locked) return;
            locked = false;
            if (lockListener != null) lockListener.onLockChanged(false);
        }
    };

    /** Turns the touch lock on or off. Returns the new state. */
    public static boolean toggleLock(Context context) {
        locked = !locked;
        lockHandler.removeCallbacks(autoRelease);
        if (locked) lockHandler.postDelayed(autoRelease, AUTO_RELEASE_MS);
        EventLog.add(context, "touch lock " + (locked ? "on, releases itself in 20 seconds" : "off"));
        return locked;
    }
}
