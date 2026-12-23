package com.ahmed.bayan;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The rotor: a list of what can be done with the item under the reading cursor,
 * shown over the screen as an accessibility overlay so the app underneath keeps
 * its focus. It is also where a text search is typed.
 */
public final class ActionMenu {

    public interface Picker {
        void onAction(String action);
        void onFind(String text);
    }

    private final Context context;
    private final WindowManager windowManager;
    private final Picker picker;
    private FrameLayout root;

    public ActionMenu(Context context, Picker picker) {
        this.context = context;
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.picker = picker;
    }

    public void dismiss() {
        if (root == null || windowManager == null) return;
        try {
            windowManager.removeView(root);
        } catch (Throwable ignored) {}
        root = null;
    }

    /** The list of actions available on the focused item. */
    public void showActions(String title) {
        List<String> labels = new ArrayList<String>();
        final List<String> keys = new ArrayList<String>();
        for (String action : Gestures.ACTIONS) {
            keys.add(action);
            labels.add(Gestures.label(context, action));
        }
        show(title, labels, new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                dismiss();
                picker.onAction(keys.get(position));
            }
        }, null);
    }

    /** A one line text field, for finding something on the screen. */
    public void showFind() {
        final EditText field = new EditText(context);
        field.setHint(R.string.find_hint);
        field.setSingleLine(true);
        field.setTextColor(Color.WHITE);
        field.setHintTextColor(Color.LTGRAY);
        List<String> empty = new ArrayList<String>();
        show(context.getString(R.string.action_find), empty, null, field);
    }

    private void show(String title, List<String> items, AdapterView.OnItemClickListener listener,
                      final EditText field) {
        dismiss();
        if (windowManager == null) return;
        try {
            LinearLayout panel = new LinearLayout(context);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackgroundColor(Color.parseColor("#F0121212"));
            int pad = Math.round(12 * context.getResources().getDisplayMetrics().density);
            panel.setPadding(pad, pad, pad, pad);

            TextView heading = new TextView(context);
            heading.setText(title);
            heading.setTextColor(Color.parseColor("#FFFFD54F"));
            heading.setTextSize(18f);
            panel.addView(heading);

            if (field != null) {
                panel.addView(field);
                Button go = new Button(context);
                go.setText(R.string.find_go);
                go.setAllCaps(false);
                go.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String text = field.getText() == null ? "" : field.getText().toString().trim();
                        dismiss();
                        if (text.length() > 0) picker.onFind(text);
                    }
                });
                panel.addView(go);
            }

            if (!items.isEmpty()) {
                ListView list = new ListView(context);
                ArrayAdapter<String> adapter = new ArrayAdapter<String>(context,
                        android.R.layout.simple_list_item_1, items);
                list.setAdapter(adapter);
                list.setOnItemClickListener(listener);
                panel.addView(list, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            }

            Button close = new Button(context);
            close.setText(R.string.action_menu_close);
            close.setAllCaps(false);
            close.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dismiss();
                }
            });
            panel.addView(close);

            root = new FrameLayout(context);
            root.addView(panel, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM));

            WindowManager.LayoutParams params = new WindowManager.LayoutParams();
            params.width = WindowManager.LayoutParams.MATCH_PARENT;
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.BOTTOM;
            if (Build.VERSION.SDK_INT >= 22) {
                params.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
            } else {
                params.type = WindowManager.LayoutParams.TYPE_SYSTEM_ALERT;
            }
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            params.format = android.graphics.PixelFormat.TRANSLUCENT;
            windowManager.addView(root, params);
        } catch (Throwable t) {
            root = null;
        }
    }
}
