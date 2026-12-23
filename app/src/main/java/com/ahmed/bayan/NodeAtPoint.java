package com.ahmed.bayan;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

/**
 * Finds the item under a point on the screen, and the item that should take focus from it.
 *
 * Adapted from SandFly's AccessibilityNodeInfoUtils (findFocusFromHover, getNodeText,
 * shouldFocusNode), which is itself from TalkBack. SandFly: Copyright the SandFly authors,
 * Apache License 2.0, https://github.com/aaron-gh/SandFly. TalkBack: Copyright the Android
 * Open Source Project, Apache License 2.0. Changed here: written against the platform's
 * AccessibilityNodeInfo instead of the support library, and reduced to what Bayan needs.
 */
public final class NodeAtPoint {

    private static final int MAX_DEPTH = 60;

    private NodeAtPoint() {}

    /** The smallest visible item on screen whose bounds hold the point, or null. */
    public static AccessibilityNodeInfo find(AccessibilityService service, int x, int y) {
        if (service == null) return null;
        AccessibilityNodeInfo best = null;
        try {
            List<AccessibilityWindowInfo> windows = service.getWindows();
            for (AccessibilityWindowInfo window : windows) {
                if (window == null) continue;
                AccessibilityNodeInfo root = null;
                try {
                    root = window.getRoot();
                } catch (Throwable ignored) {}
                if (root == null) continue;
                AccessibilityNodeInfo hit = walk(root, x, y, 0);
                if (hit != null && (best == null || area(hit) < area(best))) best = hit;
            }
        } catch (Throwable ignored) {}
        return best;
    }

    private static AccessibilityNodeInfo walk(AccessibilityNodeInfo node, int x, int y, int depth) {
        if (node == null || depth > MAX_DEPTH) return null;
        Rect bounds = new Rect();
        try {
            node.getBoundsInScreen(bounds);
        } catch (Throwable t) {
            return null;
        }
        if (!bounds.contains(x, y)) return null;
        boolean visible;
        try {
            visible = node.isVisibleToUser();
        } catch (Throwable t) {
            visible = false;
        }
        if (!visible) return null;

        AccessibilityNodeInfo best = node;
        int count;
        try {
            count = Math.min(node.getChildCount(), 200);
        } catch (Throwable t) {
            return best;
        }
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {}
            if (child == null) continue;
            AccessibilityNodeInfo hit = walk(child, x, y, depth + 1);
            if (hit != null) best = hit;
        }
        return best;
    }

    private static long area(AccessibilityNodeInfo node) {
        Rect r = new Rect();
        try {
            node.getBoundsInScreen(r);
        } catch (Throwable t) {
            return Long.MAX_VALUE;
        }
        return (long) Math.max(r.width(), 0) * Math.max(r.height(), 0);
    }

    /**
     * The item that should take focus from the touched one: the nearest ancestor that can hold
     * accessibility focus, or the touched item itself when it can.
     */
    public static AccessibilityNodeInfo focusFromHover(AccessibilityNodeInfo touched) {
        if (touched == null) return null;
        AccessibilityNodeInfo node = touched;
        for (int depth = 0; node != null && depth < MAX_DEPTH; depth++) {
            if (shouldFocus(node)) return node;
            AccessibilityNodeInfo parent = null;
            try {
                parent = node.getParent();
            } catch (Throwable ignored) {}
            node = parent;
        }
        return touched;
    }

    private static boolean shouldFocus(AccessibilityNodeInfo node) {
        try {
            if (!node.isVisibleToUser() || !node.isEnabled()) return false;
            if (node.isAccessibilityFocused()) return true;
            if (node.isFocusable() || node.isClickable() || node.isCheckable()
                    || node.isEditable() || node.isScrollable()) {
                return hasSomethingToSay(node) || node.isClickable() || node.isEditable();
            }
            return hasSomethingToSay(node);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean hasSomethingToSay(AccessibilityNodeInfo node) {
        return !TextUtils.isEmpty(textOf(node));
    }

    /**
     * The words for an item: content description first, then text, then the hint, the way
     * SandFly's getNodeText orders them.
     */
    public static String textOf(AccessibilityNodeInfo node) {
        if (node == null) return "";
        try {
            CharSequence description = node.getContentDescription();
            if (!TextUtils.isEmpty(description) && description.toString().trim().length() > 0) {
                return description.toString().trim();
            }
            CharSequence text = node.getText();
            if (!TextUtils.isEmpty(text) && text.toString().trim().length() > 0) {
                return text.toString().trim();
            }
            CharSequence hint = node.getHintText();
            if (!TextUtils.isEmpty(hint) && hint.toString().trim().length() > 0) {
                return hint.toString().trim();
            }
        } catch (Throwable ignored) {}
        return "";
    }

    /** One line for the event log: what was under the finger, exactly. */
    public static String describe(AccessibilityNodeInfo node) {
        if (node == null) return "nothing";
        Rect bounds = new Rect();
        try {
            node.getBoundsInScreen(bounds);
        } catch (Throwable ignored) {}
        StringBuilder sb = new StringBuilder();
        try {
            sb.append(node.getClassName() == null ? "unknown" : node.getClassName());
        } catch (Throwable t) {
            sb.append("unknown");
        }
        sb.append(" text='").append(textOf(node)).append('\'');
        sb.append(" bounds=").append(bounds.toShortString());
        try {
            if (node.isClickable()) sb.append(" clickable");
            if (node.isEditable()) sb.append(" editable");
            if (node.isScrollable()) sb.append(" scrollable");
        } catch (Throwable ignored) {}
        return sb.toString();
    }
}
