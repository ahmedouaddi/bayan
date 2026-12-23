package com.ahmed.bayan;

/**
 * Works out what a control is, from its class name and its flags.
 * Plain Java on purpose: the unit tests run this on a desktop JVM.
 */
public final class Roles {

    private Roles() {}

    public static final String BUTTON = "button";
    public static final String CHECKBOX = "checkbox";
    public static final String RADIO_BUTTON = "radio_button";
    public static final String SWITCH = "switch";
    public static final String EDIT_BOX = "edit_box";
    public static final String IMAGE = "image";
    public static final String SLIDER = "slider";
    public static final String PROGRESS_BAR = "progress_bar";
    public static final String LIST = "list";
    public static final String DROPDOWN_LIST = "dropdown_list";
    public static final String WEB_VIEW = "web_view";
    public static final String TAB = "tab";
    public static final String DATE_PICKER = "date_picker";
    public static final String TIME_PICKER = "time_picker";
    public static final String RATING_BAR = "rating_bar";

    /**
     * Returns a role key, or null when saying a role would add nothing.
     * The keys match the string resources that carry the spoken word.
     */
    public static String roleKey(String className, boolean clickable, boolean checkable, boolean editable) {
        String name = className == null ? "" : className;

        if (editable || name.contains("EditText") || name.contains("AutoCompleteTextView")) {
            return EDIT_BOX;
        }
        if (name.contains("CheckBox")) return CHECKBOX;
        if (name.contains("RadioButton")) return RADIO_BUTTON;
        if (name.contains("Switch") || name.contains("ToggleButton")) return SWITCH;
        if (name.endsWith("SeekBar") || name.endsWith("Slider")) return SLIDER;
        if (name.contains("RatingBar")) return RATING_BAR;
        if (name.contains("ProgressBar")) return PROGRESS_BAR;
        if (name.endsWith("ImageButton")) return BUTTON;
        if (name.endsWith("ImageView")) return IMAGE;
        if (name.endsWith("Button")) return BUTTON;
        if (name.contains("RecyclerView") || name.endsWith("ListView") || name.endsWith("GridView")) {
            return LIST;
        }
        if (name.endsWith("Spinner")) return DROPDOWN_LIST;
        if (name.contains("WebView")) return WEB_VIEW;
        if (name.endsWith("DatePicker")) return DATE_PICKER;
        if (name.endsWith("TimePicker")) return TIME_PICKER;
        if (name.endsWith("Tab")) return TAB;

        // Nothing in the class name tells us: fall back on what the control can do.
        if (checkable) return CHECKBOX;
        if (clickable) return BUTTON;
        return null;
    }
}
