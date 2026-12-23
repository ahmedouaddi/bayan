package com.ahmed.bayan;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the accessibility tree into one flat, ordered list of items, in the
 * order swipe-right moves through them. Also answers what kind of thing an item
 * is, so the reader can jump from heading to heading or link to link.
 */
public final class NodeScanner {

    public static final String KIND_HEADING = "heading";
    public static final String KIND_LINK = "link";
    public static final String KIND_LIST = "list";
    public static final String KIND_BUTTON = "button";
    public static final String KIND_FIELD = "field";

    public static final String[] KINDS = {
            KIND_HEADING, KIND_LINK, KIND_LIST, KIND_BUTTON, KIND_FIELD
    };

    private static final int MAX_DEPTH = 80;
    private static final int MAX_CHILDREN = 300;
    private static final int MAX_ITEMS = 4000;

    private NodeScanner() {}

    public static List<AccessibilityNodeInfo> scan(AccessibilityService service) {
        List<AccessibilityNodeInfo> out = new ArrayList<AccessibilityNodeInfo>(64);
        AccessibilityNodeInfo root = null;
        try {
            root = service.getRootInActiveWindow();
        } catch (Throwable ignored) {}
        if (root != null) collect(root, out, 0);

        // The on-screen keyboard is a separate window. Add its keys after the window
        // content so swiping past the end of the screen reaches the keyboard.
        try {
            List<AccessibilityWindowInfo> windows = service.getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null) continue;
                    if (w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                    AccessibilityNodeInfo r = w.getRoot();
                    if (r != null) collect(r, out, 0);
                }
            }
        } catch (Throwable ignored) {}

        return out;
    }

    private static void collect(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> out, int depth) {
        if (node == null || depth > MAX_DEPTH || out.size() >= MAX_ITEMS) return;

        boolean visible;
        try {
            visible = node.isVisibleToUser();
        } catch (Throwable t) {
            return;
        }
        if (!visible) return;

        String label = labelOf(node);
        boolean actionable = isActionable(node);

        if (label.length() == 0 && !actionable) {
            descend(node, out, depth);
            return;
        }

        if (actionable) {
            if (label.length() > 0) {
                // A labelled control is one item. Descend only when it also holds
                // other real controls (a row with a switch, for example).
                out.add(node);
                if (hasControlChild(node, 0)) descend(node, out, depth);
            } else {
                int before = out.size();
                descend(node, out, depth);
                if (out.size() == before) out.add(node); // an unlabelled control
            }
            return;
        }

        // Labelled, not actionable: if something inside it can be read, let the
        // inside speak; otherwise read this node itself.
        int before = out.size();
        descend(node, out, depth);
        if (out.size() == before) out.add(node);
    }

    private static void descend(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> out, int depth) {
        int count;
        try {
            count = Math.min(node.getChildCount(), MAX_CHILDREN);
        } catch (Throwable t) {
            return;
        }
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {}
            if (child != null) collect(child, out, depth + 1);
        }
    }

    /** True when a child (within a few levels) is a control with its own label. */
    private static boolean hasControlChild(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 3) return false;
        int count;
        try {
            count = Math.min(node.getChildCount(), 60);
        } catch (Throwable t) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo c = null;
            try {
                c = node.getChild(i);
            } catch (Throwable ignored) {}
            if (c == null) continue;
            try {
                if (!c.isVisibleToUser()) continue;
            } catch (Throwable t) {
                continue;
            }
            if (isActionable(c) && labelOf(c).length() > 0) return true;
            if (hasControlChild(c, depth + 1)) return true;
        }
        return false;
    }

    public static boolean isActionable(AccessibilityNodeInfo node) {
        try {
            return node.isClickable() || node.isLongClickable() || node.isCheckable() || node.isEditable();
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- what kind of thing is this ------------------------------------------------

    private static String classNameOf(AccessibilityNodeInfo node) {
        try {
            CharSequence name = node.getClassName();
            return name == null ? "" : name.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    public static boolean isHeading(AccessibilityNodeInfo node) {
        if (node == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 28 && node.isHeading()) return true;
        } catch (Throwable ignored) {}
        String cls = classNameOf(node);
        return cls.contains("Heading");
    }

    public static boolean isLink(AccessibilityNodeInfo node) {
        if (node == null) return false;
        try {
            // getRoleDescription() is not in the public SDK jar; it is there at run time.
            java.lang.reflect.Method method = AccessibilityNodeInfo.class
                    .getMethod("getRoleDescription");
            Object role = method.invoke(node);
            if (role != null && role.toString().toLowerCase().contains("link")) return true;
        } catch (Throwable ignored) {}
        String cls = classNameOf(node);
        if (cls.contains("Link")) return true;
        try {
            // Web links expose themselves as clickable text with a URL in the extras.
            if (node.getExtras() != null && node.getExtras().containsKey("AccessibilityNodeInfo.isLink")) {
                return node.getExtras().getBoolean("AccessibilityNodeInfo.isLink");
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean isList(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (hasRole(node, com.ahmed.bayan.sandfly.Role.ROLE_LIST)) return true;
        try {
            if (node.getCollectionInfo() != null) return true;
        } catch (Throwable ignored) {}
        String cls = classNameOf(node);
        return cls.contains("ListView") || cls.contains("RecyclerView") || cls.contains("GridView");
    }

    public static boolean isButton(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (hasRole(node, com.ahmed.bayan.sandfly.Role.ROLE_BUTTON)) return true;
        String cls = classNameOf(node);
        if (cls.contains("Button")) return true;
        boolean clickable = false;
        try {
            clickable = node.isClickable();
        } catch (Throwable ignored) {}
        return clickable && !isLink(node) && !isField(node) && !isHeading(node);
    }

    public static boolean isField(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (hasRole(node, com.ahmed.bayan.sandfly.Role.ROLE_EDIT_TEXT)
                || hasRole(node, com.ahmed.bayan.sandfly.Role.ROLE_TEXT_ENTRY_KEY)) return true;
        try {
            if (node.isEditable()) return true;
        } catch (Throwable ignored) {}
        return classNameOf(node).contains("EditText");
    }

    public static boolean isKind(AccessibilityNodeInfo node, String kind) {
        if (kind == null) return false;
        if (KIND_HEADING.equals(kind)) return isHeading(node);
        if (KIND_LINK.equals(kind)) return isLink(node);
        if (KIND_LIST.equals(kind)) return isList(node);
        if (KIND_BUTTON.equals(kind)) return isButton(node);
        if (KIND_FIELD.equals(kind)) return isField(node);
        return false;
    }

    /** What the item is called: the content description, then the text, then the hint. */
    public static String labelOf(AccessibilityNodeInfo node) {
        if (node == null) return "";
        try {
            CharSequence cd = node.getContentDescription();
            if (cd != null && cd.length() > 0) return cd.toString().trim();
            CharSequence text = node.getText();
            if (text != null && text.length() > 0) return text.toString();
            CharSequence hint = node.getHintText();
            if (hint != null && hint.length() > 0) return hint.toString().trim();
        } catch (Throwable ignored) {}
        return "";
    }

    public static boolean same(AccessibilityNodeInfo a, AccessibilityNodeInfo b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        try {
            return a.getWindowId() == b.getWindowId() && a.equals(b);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * A key that survives the window being rebuilt: class, view id, text and bounds.
     * Adapted from SandFly's FocusActionRecord / NodePathDescription idea of describing a node
     * by more than its identity, so it can be found again after a window is recreated.
     */
    /**
     * Asks SandFly's ported Role what an item is, which is right where the class name lies: web
     * views, Compose and custom widgets. Apache License 2.0, from SandFly's Role.
     */
    private static boolean hasRole(AccessibilityNodeInfo node, int role) {
        try {
            return com.ahmed.bayan.sandfly.Role.getRole(node) == role;
        } catch (Throwable t) {
            return false;
        }
    }

    public static String stableKey(AccessibilityNodeInfo node) {
        if (node == null) return "";
        StringBuilder sb = new StringBuilder();
        try {
            sb.append(node.getClassName()).append('|');
        } catch (Throwable ignored) {}
        try {
            sb.append(node.getViewIdResourceName()).append('|');
        } catch (Throwable ignored) {}
        try {
            CharSequence text = node.getText();
            sb.append(text == null ? "" : text.toString()).append('|');
        } catch (Throwable ignored) {}
        try {
            CharSequence description = node.getContentDescription();
            sb.append(description == null ? "" : description.toString()).append('|');
        } catch (Throwable ignored) {}
        try {
            android.graphics.Rect r = new android.graphics.Rect();
            node.getBoundsInScreen(r);
            sb.append(r.toShortString());
        } catch (Throwable ignored) {}
        return sb.toString();
    }

    public static String keyOf(AccessibilityNodeInfo node) {
        if (node == null) return "";
        try {
            return node.getWindowId() + ":" + node.hashCode();
        } catch (Throwable t) {
            return String.valueOf(System.identityHashCode(node));
        }
    }
}
