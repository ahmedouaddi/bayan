package com.ahmed.bayan;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Turns one accessibility node into the sentence a screen reader would say. */
public final class Describer {

    private final Context context;
    private final ReaderSettings settings;
    private final Map<String, String> appLabels = new HashMap<String, String>();

    public Describer(Context context, ReaderSettings settings) {
        this.context = context;
        this.settings = settings;
    }

    /** The full text of an item, used for reading by letter, word, line or paragraph. */
    public String primaryLabel(AccessibilityNodeInfo node) {
        return NodeScanner.labelOf(node);
    }

    public String describe(AccessibilityNodeInfo node) {
        if (node == null) return "";

        List<String> parts = new ArrayList<String>(7);

        String label = NodeScanner.labelOf(node);
        if (label.length() == 0) {
            parts.add(context.getString(R.string.role_unlabelled));
        } else {
            parts.add(label);
        }

        String roleKey = nodeRole(node);
        if (settings.speakRoles() && roleKey != null) {
            parts.add(roleName(roleKey));
        }

        if (isHeading(node)) parts.add(context.getString(R.string.state_heading));

        String stateText = null;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                CharSequence sd = node.getStateDescription();
                if (sd != null && sd.length() > 0) stateText = sd.toString();
            } catch (Throwable ignored) {}
        }
        if (stateText != null) {
            parts.add(stateText);
        } else {
            try {
                if (node.isCheckable()) {
                    parts.add(context.getString(node.isChecked()
                            ? R.string.state_checked : R.string.state_not_checked));
                } else if (node.isChecked()) {
                    parts.add(context.getString(R.string.state_checked));
                }
            } catch (Throwable ignored) {}
        }

        try {
            if (node.isSelected()) parts.add(context.getString(R.string.state_selected));
            if (!node.isEnabled()) parts.add(context.getString(R.string.state_disabled));
            if (node.isPassword()) parts.add(context.getString(R.string.state_password));
        } catch (Throwable ignored) {}

        String range = rangeText(node);
        if (range != null) parts.add(range);

        if (settings.speakPositions()) {
            String position = positionText(node);
            if (position != null) parts.add(position);
        }

        if (settings.speakHints()) {
            boolean editable = false;
            boolean clickable = false;
            boolean longClickable = false;
            try {
                editable = node.isEditable();
                clickable = node.isClickable();
                longClickable = node.isLongClickable();
            } catch (Throwable ignored) {}
            if (editable) {
                parts.add(context.getString(R.string.hint_edit));
            } else if (clickable) {
                parts.add(context.getString(R.string.hint_activate));
            }
            if (longClickable && !editable) {
                parts.add(context.getString(R.string.hint_long_press));
            }
        }

        return Punctuation.apply(join(parts), settings.punctuation());
    }

    /** What the app window or dialog that just opened should be called. */
    public String windowLabel(AccessibilityEvent event) {
        if (event == null) return "";

        CharSequence cn = event.getClassName();
        String className = cn == null ? "" : cn.toString();

        if (className.contains("InputMethod")) {
            return context.getString(R.string.keyboard_word);
        }

        String title = "";
        if (event.getText() != null) {
            for (CharSequence cs : event.getText()) {
                if (cs != null && cs.toString().trim().length() > 0) {
                    title = cs.toString().trim();
                    break;
                }
            }
        }
        CharSequence pkg = event.getPackageName();
        String app = appLabel(pkg == null ? null : pkg.toString());

        if (className.contains("Dialog") || className.contains("Popup")) {
            String dialog = context.getString(R.string.dialog_word);
            if (title.length() > 0) return dialog + ", " + title;
            if (app.length() > 0) return dialog + ", " + app;
            return dialog;
        }

        if (title.length() > 0) return title;
        return app;
    }

    private String rangeText(AccessibilityNodeInfo node) {
        try {
            AccessibilityNodeInfo.RangeInfo info = node.getRangeInfo();
            if (info == null) return null;
            int percent = -1;
            if (info.getType() == AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT) {
                percent = Math.round(info.getCurrent() * 100f);
            } else {
                float min = info.getMin();
                float max = info.getMax();
                if (max > min) {
                    percent = Math.round((info.getCurrent() - min) / (max - min) * 100f);
                }
            }
            if (percent < 0) return null;
            if (percent > 100) percent = 100;
            return context.getString(R.string.percent, percent);
        } catch (Throwable t) {
            return null;
        }
    }

    private String positionText(AccessibilityNodeInfo node) {
        try {
            AccessibilityNodeInfo.CollectionItemInfo item = node.getCollectionItemInfo();
            if (item == null) return null;
            int row = item.getRowIndex();
            int col = item.getColumnIndex();

            int rows = 0;
            int cols = 0;
            AccessibilityNodeInfo.CollectionInfo info = node.getCollectionInfo();
            AccessibilityNodeInfo parent = node;
            int guard = 0;
            while (info == null && parent != null && guard++ < 6) {
                try {
                    parent = parent.getParent();
                } catch (Throwable t) {
                    parent = null;
                }
                if (parent != null) {
                    try {
                        info = parent.getCollectionInfo();
                    } catch (Throwable ignored) {}
                }
            }
            if (info != null) {
                rows = info.getRowCount();
                cols = info.getColumnCount();
            }

            if (rows > 0 && row >= 0) {
                if (cols > 1 && col >= 0) {
                    return context.getString(R.string.position_row_col, row + 1, rows, col + 1, cols);
                }
                return context.getString(R.string.position_of, row + 1, rows);
            }
            if (cols > 0 && col >= 0) {
                return context.getString(R.string.position_of, col + 1, cols);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private String nodeRole(AccessibilityNodeInfo node) {
        try {
            CharSequence cn = node.getClassName();
            return Roles.roleKey(cn == null ? null : cn.toString(),
                    node.isClickable(), node.isCheckable(), node.isEditable());
        } catch (Throwable t) {
            return null;
        }
    }

    private String roleName(String key) {
        if (Roles.BUTTON.equals(key)) return context.getString(R.string.role_button);
        if (Roles.CHECKBOX.equals(key)) return context.getString(R.string.role_checkbox);
        if (Roles.RADIO_BUTTON.equals(key)) return context.getString(R.string.role_radio_button);
        if (Roles.SWITCH.equals(key)) return context.getString(R.string.role_switch);
        if (Roles.EDIT_BOX.equals(key)) return context.getString(R.string.role_edit_box);
        if (Roles.IMAGE.equals(key)) return context.getString(R.string.role_image);
        if (Roles.SLIDER.equals(key)) return context.getString(R.string.role_slider);
        if (Roles.PROGRESS_BAR.equals(key)) return context.getString(R.string.role_progress_bar);
        if (Roles.LIST.equals(key)) return context.getString(R.string.role_list);
        if (Roles.DROPDOWN_LIST.equals(key)) return context.getString(R.string.role_dropdown_list);
        if (Roles.WEB_VIEW.equals(key)) return context.getString(R.string.role_web_view);
        if (Roles.TAB.equals(key)) return context.getString(R.string.role_tab);
        if (Roles.DATE_PICKER.equals(key)) return context.getString(R.string.role_date_picker);
        if (Roles.TIME_PICKER.equals(key)) return context.getString(R.string.role_time_picker);
        if (Roles.RATING_BAR.equals(key)) return context.getString(R.string.role_rating_bar);
        return context.getString(R.string.role_button);
    }

    private boolean isHeading(AccessibilityNodeInfo node) {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return node.isHeading();
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private String appLabel(String packageName) {
        if (packageName == null || packageName.length() == 0) return "";
        String cached = appLabels.get(packageName);
        if (cached != null) return cached;
        String label = "";
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            CharSequence cs = pm.getApplicationLabel(info);
            if (cs != null) label = cs.toString();
        } catch (Throwable ignored) {}
        appLabels.put(packageName, label);
        return label;
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.length() == 0) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(p);
        }
        return sb.toString();
    }
}
