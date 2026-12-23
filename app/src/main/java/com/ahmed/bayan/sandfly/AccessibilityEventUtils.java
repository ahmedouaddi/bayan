package com.ahmed.bayan.sandfly;

import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.Nullable;

/**
 * The one function the ported Role needs from SandFly's AccessibilityEventUtils.
 * SandFly: Apache License 2.0, forked from Backtalk and Google's TalkBack.
 * Taken from AccessibilityEventUtils.getSource; the rest of that class is not ported because
 * nothing here uses it.
 */
public final class AccessibilityEventUtils {

    private AccessibilityEventUtils() {}

    /**
     * Returns the event's source node, or null if it has none. An event the reader made itself,
     * such as a focus event spoken before the app's, cannot hold a source, and asking it for one
     * throws.
     */
    public static @Nullable AccessibilityNodeInfo getSource(@Nullable AccessibilityEvent event) {
        if (event == null) {
            return null;
        }
        try {
            return event.getSource();
        } catch (IllegalStateException | SecurityException e) {
            return null;
        } catch (NullPointerException e) {
            return null;
        }
    }
}
