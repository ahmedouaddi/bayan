package com.ahmed.bayan;

import android.accessibilityservice.AccessibilityButtonController;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * The accessibility service the system keeps running while Bayan is on.
 *
 * The event types, flags and timeouts are declared in
 * res/xml/accessibility_service_config.xml, and they are set again here on every
 * connect so the running service always asks for touch exploration, the full
 * event set and the window content, whatever an old copy of the app left behind.
 */
public class BayanService extends AccessibilityService {

    /** True while the system has this service bound; the settings screen shows it. */
    public static volatile boolean connected = false;

    /** The bound instance, so the app can ask the service to switch itself off. */
    private static volatile BayanService instance;

    /** The live reader, so the settings screen can apply a new engine or voice at once. */
    private static volatile ReaderController activeController;

    private ReaderController controller;
    private AccessibilityButtonController.AccessibilityButtonCallback buttonCallback;

    /** Owns the touch screen on Android 13 and later, the way TalkBack does. */
    private TouchRouter router;

    /** Puts touch exploration back when Android drops it. */
    private TouchGuard guard;

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        instance = this;
        applyServiceInfo();
        EventLog.add(this, "onServiceConnected: flags=" + flagsText()
                + " eventTypes=" + eventTypesText() + " pid=" + android.os.Process.myPid());
        if (controller == null) controller = new ReaderController(this);
        activeController = controller;
        controller.start();

        // Touch ownership first: on Android 13 and later the service takes the motion events
        // itself and decides what each touch is, so no touch can fall through to the launcher.
        // Below 13 the framework still explores, and every gesture is consumed in onGesture.
        router = new TouchRouter(this, controller);
        boolean owned = router.start();
        // The service info depends on who owns touch, so it is applied again now that we know.
        applyServiceInfo();
        EventLog.add(this, "touch: " + (owned ? "owned by Bayan" : "framework path, sdk=" + android.os.Build.VERSION.SDK_INT));

        guard = new TouchGuard(this, new TouchGuard.Reassert() {
            @Override public void reassertTouchExploration() {
                BayanService.this.reassertTouchExploration();
            }
        }, new TouchGuard.Warn() {
            @Override public void touchExplorationRefused() {
                if (controller != null) controller.touchExplorationRefused();
            }
        });
        guard.start();

        controller.sayReady();
        registerButtonCallback();
    }

    /**
     * Asks for touch exploration at runtime, the way TalkBack does, and never from the XML.
     * TalkBack keeps the request out of its manifest so that it can ask, stop asking, and ask
     * again; a static request cannot be taken back, and a service that asked once and lost the
     * state leaves every touch to the launcher.
     */
    private void applyServiceInfo() {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) info = new AccessibilityServiceInfo();
            info.eventTypes = AccessibilityEvent.TYPES_ALL_MASK;
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_SPOKEN
                    | AccessibilityServiceInfo.FEEDBACK_HAPTIC
                    | AccessibilityServiceInfo.FEEDBACK_AUDIBLE;
            info.flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                    | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                    | AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                    | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_REQUEST_ACCESSIBILITY_BUTTON
                    | AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                // Asked for only where Bayan can consume them: below 13 every gesture is
                // consumed in onGesture, and on 13 and later the router handles them.
                info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_MULTI_FINGER_GESTURES;
            }
            if (router != null && router.isRunning()) {
                // Bayan handles the double tap itself once it owns the touch pipeline.
                info.flags |= AccessibilityServiceInfo.FLAG_SERVICE_HANDLES_DOUBLE_TAP;
            }
            info.notificationTimeout = 0;
            setServiceInfo(info);
        } catch (Throwable ignored) {}
    }

    /** Puts touch exploration back, without touching anything else. */
    void reassertTouchExploration() {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) return;
            info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
            setServiceInfo(info);
        } catch (Throwable ignored) {}
    }

    /** Stops asking for touch exploration, so the phone is left as it was found. */
    private void clearTouchExploration() {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) return;
            info.flags &= ~AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
            setServiceInfo(info);
            EventLog.add(this, "touch: stopped asking for touch exploration");
        } catch (Throwable ignored) {}
    }

    private void registerButtonCallback() {
        if (buttonCallback != null) return;
        try {
            buttonCallback = new AccessibilityButtonController.AccessibilityButtonCallback() {
                @Override
                public void onClicked(AccessibilityButtonController controller) {
                    if (BayanService.this.controller != null) {
                        BayanService.this.controller.readFromTop();
                    }
                }
            };
            AccessibilityButtonController bc = getAccessibilityButtonController();
            if (bc != null) bc.registerAccessibilityButtonCallback(buttonCallback);
        } catch (Throwable ignored) {}
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (controller != null) controller.onEvent(event);
    }

    @Override
    public void onInterrupt() {
        if (controller != null) controller.onInterrupt();
    }

    /**
     * Android 8 and 9 call this one; from Android 11 the framework's default
     * onGesture(AccessibilityGestureEvent) calls it too, so the reader does not
     * have to reference a class that does not exist on older phones.
     */
    @SuppressWarnings("deprecation")
    @Override
    protected boolean onGesture(int gestureId) {
        if (controller == null) return false;
        return controller.onGesture(gestureId);
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        return controller != null && controller.onKeyEvent(event);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (controller != null) controller.reloadLanguage();
    }

    private String flagsText() {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            return info == null ? "unknown" : "0x" + Integer.toHexString(info.flags);
        } catch (Throwable t) {
            return "unknown";
        }
    }

    private String eventTypesText() {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            return info == null ? "unknown" : "0x" + Integer.toHexString(info.eventTypes);
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /** Plays the lock sound and speaks the state; false when no service is bound. */
    public static boolean announceLock(boolean locked) {
        ReaderController current = activeController;
        if (current == null) return false;
        current.announceLock(locked);
        return true;
    }

    /** One line for the diagnostic export: who owns the touch screen, and in what state. */
    public static String touchReport() {
        BayanService bound = instance;
        if (bound == null) return "service not connected, so nothing owns touch";
        TouchRouter r = bound.router;
        if (r == null) return "no touch router";
        return r.isRunning()
                ? "owned by Bayan, controller state " + r.stateText()
                : "framework path, no controller on this Android version";
    }

    public static boolean isBound() {
        return instance != null;
    }

    /**
     * Switches Bayan off. An accessibility service is allowed to disable itself;
     * nothing in the app can switch it on again, that stays Android's switch.
     */
    public static boolean turnOff() {
        BayanService bound = instance;
        if (bound == null) return false;
        EventLog.add(bound, "turnOff called from Bayan's own Turn off button");
        try {
            bound.disableSelf();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Runs a reading action asked for from the app's own Reading controls tab. */
    public static boolean runAction(String action) {
        ReaderController current = activeController;
        if (current == null) return false;
        current.runAction(action);
        return true;
    }

    /** Called from the settings screen when the engine, the voice or the language changes. */
    public static void reloadSpeech() {
        ReaderController current = activeController;
        if (current != null) current.reloadSpeech();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        connected = false;
        activeController = null;
        if (guard != null) guard.stop();
        if (router != null) { router.stop(); router = null; }
        clearTouchExploration();
        EventLog.add(this, "onUnbind: the system released the service");
        if (instance == this) instance = null;
        if (controller != null) controller.stop();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        EventLog.add(this, "onDestroy: the service is being destroyed");
        connected = false;
        activeController = null;
        if (guard != null) guard.stop();
        if (router != null) { router.stop(); router = null; }
        clearTouchExploration();
        if (instance == this) instance = null;
        if (controller != null) controller.stop();
        super.onDestroy();
    }
}
