package com.ahmed.bayan.sandfly;

import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.Nullable;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.RangeInfoCompat;

/**
 * The four functions the ported Role needs from SandFly's AccessibilityNodeInfoUtils, taken
 * from it as they are. SandFly: Apache License 2.0, forked from Backtalk and Google's TalkBack.
 *
 * Not ported: the rest of that class. The whole file is 4,783 lines and pulls Guava, AutoValue
 * and a dozen satellite classes for a utility layer; only these four are used here, so only
 * these four came across, each keeping its body and comments from the original.
 */
public final class AccessibilityNodeInfoUtils {

    private AccessibilityNodeInfoUtils() {}

    public static @Nullable AccessibilityNodeInfoCompat toCompat(
            @Nullable AccessibilityNodeInfo nodeInfo) {
        if (nodeInfo == null) {
            return null;
        }
        return AccessibilityNodeInfoCompat.wrap(nodeInfo);
    }

    /** Returns whether the node supports any of the actions, read from its own action bit mask. */
    public static boolean supportsAnyAction(@Nullable AccessibilityNodeInfoCompat node, int... actions) {
        if (node != null) {
            final int supportedActions = node.getActions();
            for (int action : actions) {
                if ((supportedActions & action) == action) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean supportsAction(AccessibilityNodeInfoCompat node, int action) {
        return supportsAnyAction(node, action, action, action, action);
    }

    /** Returns whether the node has range information whose current value sits inside its range. */
    public static boolean hasValidRangeInfo(@Nullable AccessibilityNodeInfoCompat node) {
        if (node == null) {
            return false;
        }

        final @Nullable RangeInfoCompat rangeInfo = node.getRangeInfo();
        if (rangeInfo == null) {
            return false;
        }

        final float maxProgress = rangeInfo.getMax();
        final float minProgress = rangeInfo.getMin();
        final float currentProgress = rangeInfo.getCurrent();
        final float diffProgress = maxProgress - minProgress;
        return (diffProgress > 0.0f)
                && (currentProgress >= minProgress)
                && (currentProgress <= maxProgress);
    }
}
