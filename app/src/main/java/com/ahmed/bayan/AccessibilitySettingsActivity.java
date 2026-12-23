package com.ahmed.bayan;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;

/**
 * A trampoline for the home screen shortcut: it opens the Bayan page in
 * Settings, Accessibility, and closes itself. Nothing is drawn.
 */
public class AccessibilitySettingsActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean opened = false;
        try {
            Intent intent = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
            intent.putExtra(Intent.EXTRA_COMPONENT_NAME,
                    new ComponentName(this, BayanService.class));
            startActivity(intent);
            opened = true;
        } catch (Throwable ignored) {}
        if (!opened) {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (Throwable ignored) {}
        }
        finish();
    }
}
