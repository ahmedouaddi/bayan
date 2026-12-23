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

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        instance = this;
        applyServiceInfo();
        if (controller == null) controller = new ReaderController(this);
        activeController = controller;
        controller.start();
        controller.sayReady();
        registerButtonCallback();
    }

    private void applyServiceInfo() {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) info = new AccessibilityServiceInfo();
            info.eventTypes = AccessibilityEvent.TYPES_ALL_MASK;
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_SPOKEN
                    | AccessibilityServiceInfo.FEEDBACK_HAPTIC
                    | AccessibilityServiceInfo.FEEDBACK_AUDIBLE;
            info.flags = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                    | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                    | AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                    | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_REQUEST_ACCESSIBILITY_BUTTON;
            info.notificationTimeout = 100;
            setServiceInfo(info);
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
        if (instance == this) instance = null;
        if (controller != null) controller.stop();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        connected = false;
        activeController = null;
        if (instance == this) instance = null;
        if (controller != null) controller.stop();
        super.onDestroy();
    }
}
