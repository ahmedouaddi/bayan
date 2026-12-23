package com.ahmed.bayan;

import android.accessibilityservice.AccessibilityServiceInfo;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import java.util.List;
import java.util.Locale;

/**
 * The app's screen: four tabs along the bottom, the way Basira has them. The
 * background runs to the edge of the screen and only the buttons are inset, so
 * nothing looks cut off in either direction, and Arabic lays the bar out from
 * the right.
 */
public class MainActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {

    private static final int TAB_READER = 0;
    private static final int TAB_GESTURES = 1;
    private static final int TAB_SETTINGS = 2;
    private static final int TAB_ABOUT = 3;
    private static final int TAB_COUNT = 4;

    private static final int[] TAB_LABELS = {
            R.string.tab_reader, R.string.tab_gestures, R.string.tab_settings, R.string.tab_about
    };

    private static final String[] LANGUAGE_TAGS = {"", "en", "ar", "fr", "es", "ru"};
    private static final int[] LANGUAGE_NAMES = {
            R.string.language_system,
            R.string.language_english,
            R.string.language_arabic,
            R.string.language_french,
            R.string.language_spanish,
            R.string.language_russian
    };

    private ReaderSettings settings;
    private FrameLayout host;
    private BottomNavigationView bottomNav;
    private final View[] tabViews = new View[TAB_COUNT];
    private int currentTab = -1;

    // Reader tab
    private TextView statusView;
    private TextView otherReaderView;
    private Button turnOnButton;
    private TextView diagView;

    // Settings tab
    private Button engineButton;
    private Button voiceButton;
    private Button languageButton;
    private int languageIndex = 0;

    // About tab
    private TextView updateStatusView;
    private Button checkButton;
    private Button downloadButton;
    private Updater.Info pendingUpdate;

    private TextToSpeech preview;
    private boolean previewReady = false;

    private interface IntSetter {
        void set(int value);
    }

    private interface BooleanSetter {
        void set(boolean value);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new ReaderSettings(this);

        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(getColor(R.color.bg));
            getWindow().setNavigationBarColor(getColor(R.color.bg));
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));

        host = new FrameLayout(this);
        root.addView(host, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        bottomNav = buildBottomNav();
        root.addView(bottomNav, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        applyInsets(root);
        selectTab(TAB_READER);
        startPreview();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        if (currentTab == TAB_ABOUT) refreshVersion();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (preview != null) {
            try {
                preview.stop();
            } catch (Throwable ignored) {}
        }
    }

    @Override
    protected void onDestroy() {
        if (preview != null) {
            try {
                preview.shutdown();
            } catch (Throwable ignored) {}
            preview = null;
        }
        super.onDestroy();
    }

    // ---- the tab bar -----------------------------------------------------------

    private BottomNavigationView buildBottomNav() {
        BottomNavigationView nav = new BottomNavigationView(this);
        nav.setBackgroundColor(getColor(R.color.panel));
        nav.setItemIconTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.accent)));
        nav.setItemTextColor(android.content.res.ColorStateList.valueOf(getColor(R.color.text_muted)));
        nav.inflateMenu(R.menu.bottom_nav);
        nav.setOnItemSelectedListener(new BottomNavigationView.OnItemSelectedListener() {
            @Override public boolean onNavigationItemSelected(@NonNull android.view.MenuItem item) {
                int index = TAB_READER;
                int id = item.getItemId();
                if (id == R.id.tab_gestures) index = TAB_GESTURES;
                else if (id == R.id.tab_settings) index = TAB_SETTINGS;
                else if (id == R.id.tab_about) index = TAB_ABOUT;
                selectTab(index);
                return true;
            }
        });
        return nav;
    }

    private void selectTab(int index) {
        if (index < 0 || index >= TAB_COUNT) return;
        if (index == currentTab) return;
        currentTab = index;
        if (tabViews[index] == null) tabViews[index] = buildTab(index);
        host.removeAllViews();
        host.addView(tabViews[index], new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        if (bottomNav != null) {
            int id = R.id.tab_reader;
            if (index == TAB_GESTURES) id = R.id.tab_gestures;
            else if (index == TAB_SETTINGS) id = R.id.tab_settings;
            else if (index == TAB_ABOUT) id = R.id.tab_about;
            if (bottomNav.getSelectedItemId() != id) bottomNav.setSelectedItemId(id);
            bottomNav.setContentDescription(getString(TAB_LABELS[index]));
        }
        host.announceForAccessibility(getString(TAB_LABELS[index]) + ", "
                + getString(R.string.tab_selected));
    }

    private View buildTab(int index) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPaddingRelative(dp(20), dp(20), dp(20), dp(40));
        scroll.addView(column, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        switch (index) {
            case TAB_GESTURES:
                buildGesturesTab(column);
                break;
            case TAB_SETTINGS:
                buildSettingsTab(column);
                break;
            case TAB_ABOUT:
                buildAboutTab(column);
                break;
            case TAB_READER:
            default:
                buildReaderTab(column);
                break;
        }
        return scroll;
    }

    // ---- tab: the reader itself -------------------------------------------------

    private void buildReaderTab(LinearLayout column) {
        addText(column, getString(R.string.app_name), 34f, getColor(R.color.accent), true);
        addText(column, getString(R.string.app_subtitle), 18f, getColor(R.color.text_muted), false);

        statusView = addText(column, "", 22f, getColor(R.color.good), true);
        turnOnButton = addButton(column, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                openAccessibilitySettings();
            }
        });
        addButton(column, getString(R.string.check_service), new View.OnClickListener() {
            @Override public void onClick(View v) {
                checkService();
            }
        });
        diagView = addText(column, getString(R.string.diag_idle), 17f, getColor(R.color.text), false);
        addButton(column, getString(R.string.export_diag), new View.OnClickListener() {
            @Override public void onClick(View v) {
                exportDiagnostic();
            }
        });
        addText(column, getString(R.string.phone_path), 17f, getColor(R.color.warn), false);
        addButton(column, getString(R.string.open_app_info), new View.OnClickListener() {
            @Override public void onClick(View v) {
                openAppInfo();
            }
        });
        addButton(column, getString(R.string.shortcut_add), new View.OnClickListener() {
            @Override public void onClick(View v) {
                addShortcut();
            }
        });
        addText(column, getString(R.string.turn_off_hint), 16f, getColor(R.color.text_muted), false);
        otherReaderView = addText(column, getString(R.string.other_reader), 17f, getColor(R.color.warn), true);

        addHeading(column, getString(R.string.try_heading));
        addButton(column, getString(R.string.try_button), new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(MainActivity.this, R.string.try_button, Toast.LENGTH_SHORT).show();
            }
        });

        CheckBox check = new CheckBox(this);
        check.setText(R.string.try_checkbox);
        check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        check.setGravity(Gravity.CENTER_VERTICAL);
        check.setMinHeight(dp(56));
        addView(column, check);

        Switch sw = new Switch(this);
        sw.setText(R.string.try_switch);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        sw.setMinHeight(dp(56));
        addView(column, sw);

        addText(column, getString(R.string.try_text), 18f, getColor(R.color.text), false);

        EditText edit = new EditText(this);
        edit.setHint(R.string.try_edit_hint);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        edit.setSingleLine(true);
        edit.setMinHeight(dp(56));
        addView(column, edit);

        addText(column, getString(R.string.try_slider), 18f, getColor(R.color.text), false);
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setProgress(40);
        bar.setContentDescription(getString(R.string.try_slider));
        bar.setPaddingRelative(dp(2), dp(16), dp(2), dp(16));
        addView(column, bar);

        refreshStatus();
    }

    // ---- tab: gestures -----------------------------------------------------------

    private void buildGesturesTab(LinearLayout column) {
        addHeading(column, getString(R.string.gestures_heading));
        addGesture(column, R.string.g_explore_t, R.string.g_explore_d);
        addGesture(column, R.string.g_next_t, R.string.g_next_d);
        addGesture(column, R.string.g_gran_t, R.string.g_gran_d);
        addGesture(column, R.string.g_tap_t, R.string.g_tap_d);
        addGesture(column, R.string.g_speech_t, R.string.g_speech_d);
        addGesture(column, R.string.g_scroll_t, R.string.g_scroll_d);
        addGesture(column, R.string.g_jump_t, R.string.g_jump_d);
        addGesture(column, R.string.g_copy_t, R.string.g_copy_d);
        addGesture(column, R.string.g_spell_t, R.string.g_spell_d);
        addGesture(column, R.string.g_position_t, R.string.g_position_d);
        addGesture(column, R.string.g_go_t, R.string.g_go_d);
        addGesture(column, R.string.g_settings_t, R.string.g_settings_d);
        addGesture(column, R.string.g_button_t, R.string.g_button_d);
        addGesture(column, R.string.g_keys_t, R.string.g_keys_d);
    }

    // ---- tab: settings -----------------------------------------------------------

    private void buildSettingsTab(LinearLayout column) {
        addHeading(column, getString(R.string.settings_heading));

        addText(column, getString(R.string.sec_speech), 20f, getColor(R.color.text), true);
        addSlider(column, R.string.speech_rate, 50, 300, settings.rate(), new IntSetter() {
            @Override public void set(int value) {
                settings.setRate(value);
            }
        });
        addSlider(column, R.string.speech_pitch, 50, 200, settings.pitch(), new IntSetter() {
            @Override public void set(int value) {
                settings.setPitch(value);
            }
        });

        engineButton = addButton(column, engineLabel(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickEngine();
            }
        });
        voiceButton = addButton(column, voiceLabel(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickVoice();
            }
        });
        addLanguageControl(column);
        addButton(column, getString(R.string.test_voice), new View.OnClickListener() {
            @Override public void onClick(View v) {
                speakSample();
            }
        });

        addText(column, getString(R.string.sec_sounds), 20f, getColor(R.color.text), true);
        addSwitch(column, R.string.sounds_toggle, settings.earcons(), new BooleanSetter() {
            @Override public void set(boolean value) {
                settings.setEarcons(value);
            }
        });
        addSlider(column, R.string.sound_volume, 0, 100, settings.earconVolume(), new IntSetter() {
            @Override public void set(int value) {
                settings.setEarconVolume(value);
            }
        });
        addSwitch(column, R.string.vibrate_toggle, settings.haptics(), new BooleanSetter() {
            @Override public void set(boolean value) {
                settings.setHaptics(value);
            }
        });

        addText(column, getString(R.string.sec_spoken), 20f, getColor(R.color.text), true);
        addSwitch(column, R.string.speak_roles, settings.speakRoles(), new BooleanSetter() {
            @Override public void set(boolean value) {
                settings.setSpeakRoles(value);
            }
        });
        addSwitch(column, R.string.speak_hints, settings.speakHints(), new BooleanSetter() {
            @Override public void set(boolean value) {
                settings.setSpeakHints(value);
            }
        });
        addSwitch(column, R.string.speak_positions, settings.speakPositions(), new BooleanSetter() {
            @Override public void set(boolean value) {
                settings.setSpeakPositions(value);
            }
        });
        addSwitch(column, R.string.announce_windows, settings.announceWindows(), new BooleanSetter() {
            @Override public void set(boolean value) {
                settings.setAnnounceWindows(value);
            }
        });
    }

    private String engineLabel() {
        String chosen = settings.engine();
        if (chosen == null || chosen.length() == 0) {
            return getString(R.string.speech_engine) + ": " + getString(R.string.engine_system);
        }
        String label = chosen;
        try {
            label = String.valueOf(getPackageManager()
                    .getApplicationLabel(getPackageManager().getApplicationInfo(chosen, 0)));
        } catch (Throwable ignored) {}
        return getString(R.string.speech_engine) + ": " + label;
    }

    private String voiceLabel() {
        String voice = settings.voice();
        if (voice == null || voice.length() == 0) {
            return getString(R.string.speech_voice) + ": " + getString(R.string.voice_default);
        }
        return getString(R.string.speech_voice) + ": " + voice;
    }

    private void pickEngine() {
        final List<Speech.EngineInfo> engines = Speech.engines(this);
        final String[] labels = new String[engines.size() + 1];
        labels[0] = getString(R.string.engine_system);
        for (int i = 0; i < engines.size(); i++) {
            Speech.EngineInfo engine = engines.get(i);
            labels[i + 1] = engine.systemDefault
                    ? engine.label + " (" + getString(R.string.engine_default_mark) + ")"
                    : engine.label;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.engine_dialog_title)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String pkg = which == 0 ? "" : engines.get(which - 1).packageName;
                        settings.setEngine(pkg);
                        settings.setVoice("");
                        if (engineButton != null) engineButton.setText(engineLabel());
                        if (voiceButton != null) voiceButton.setText(voiceLabel());
                        BayanService.reloadSpeech();
                        startPreview();
                    }
                })
                .show();
    }

    private void pickVoice() {
        if (voiceButton != null) voiceButton.setEnabled(false);
        Speech.listVoices(this, settings.engine(), new Speech.VoiceCallback() {
            @Override public void onVoices(final List<Speech.VoiceInfo> voices, final String error) {
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (voiceButton != null) voiceButton.setEnabled(true);
                        if (error != null || voices == null || voices.isEmpty()) {
                            Toast.makeText(MainActivity.this, R.string.voice_none, Toast.LENGTH_LONG).show();
                            return;
                        }
                        final String[] labels = new String[voices.size() + 1];
                        labels[0] = getString(R.string.voice_default);
                        for (int i = 0; i < voices.size(); i++) {
                            labels[i + 1] = voices.get(i).label();
                        }
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(R.string.voice_dialog_title)
                                .setItems(labels, new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface dialog, int which) {
                                        settings.setVoice(which == 0 ? "" : voices.get(which - 1).name);
                                        if (voiceButton != null) voiceButton.setText(voiceLabel());
                                        BayanService.reloadSpeech();
                                        startPreview();
                                    }
                                })
                                .show();
                    }
                });
            }
        });
    }

    private void addLanguageControl(LinearLayout column) {
        languageIndex = indexOfLanguage(settings.language());
        languageButton = addButton(column, languageLabel(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                languageIndex = (languageIndex + 1) % LANGUAGE_TAGS.length;
                settings.setLanguage(LANGUAGE_TAGS[languageIndex]);
                if (languageButton != null) languageButton.setText(languageLabel());
                BayanService.reloadSpeech();
                startPreview();
            }
        });
    }

    private int indexOfLanguage(String tag) {
        if (tag == null) return 0;
        for (int i = 0; i < LANGUAGE_TAGS.length; i++) {
            if (LANGUAGE_TAGS[i].equals(tag)) return i;
        }
        return 0;
    }

    private String languageLabel() {
        return getString(R.string.speech_language) + ": " + getString(LANGUAGE_NAMES[languageIndex]);
    }

    // ---- tab: about and updates --------------------------------------------------

    private void buildAboutTab(LinearLayout column) {
        addHeading(column, getString(R.string.about_heading));
        addText(column, getString(R.string.about_text), 17f, getColor(R.color.text), false);
        addText(column, getString(R.string.about_dev), 17f, getColor(R.color.text_muted), false);
        addText(column, getString(R.string.version_label, Updater.installedVersionName(this)),
                17f, getColor(R.color.text_muted), false);

        addText(column, getString(R.string.sec_update), 20f, getColor(R.color.text), true);
        updateStatusView = addText(column, getString(R.string.update_idle), 17f,
                getColor(R.color.text_muted), false);
        checkButton = addButton(column, getString(R.string.update_check), new View.OnClickListener() {
            @Override public void onClick(View v) {
                checkForUpdate();
            }
        });
        downloadButton = addButton(column, getString(R.string.update_download), new View.OnClickListener() {
            @Override public void onClick(View v) {
                downloadUpdate();
            }
        });
        downloadButton.setVisibility(View.GONE);
        addText(column, getString(R.string.update_source), 15f, getColor(R.color.text_muted), false);
    }

    private void refreshVersion() {
        if (updateStatusView != null && pendingUpdate == null) {
            updateStatusView.setText(getString(R.string.version_label,
                    Updater.installedVersionName(this)));
        }
    }

    private void checkForUpdate() {
        if (checkButton == null) return;
        checkButton.setEnabled(false);
        updateStatusView.setText(R.string.update_checking);
        Updater.check(this, new Updater.CheckCallback() {
            @Override public void onChecked(final Updater.Info info, final String error) {
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (checkButton != null) checkButton.setEnabled(true);
                        handleChecked(info, error);
                    }
                });
            }
        });
    }

    private void handleChecked(Updater.Info info, String error) {
        if (updateStatusView == null) return;
        if (error != null || info == null) {
            updateStatusView.setText(getString(R.string.update_failed, error == null ? "" : error));
            if (downloadButton != null) downloadButton.setVisibility(View.GONE);
            return;
        }
        int installed = Updater.installedVersionCode(this);
        if (info.versionCode <= installed) {
            pendingUpdate = null;
            updateStatusView.setText(getString(R.string.update_up_to_date,
                    Updater.installedVersionName(this)));
            if (downloadButton != null) downloadButton.setVisibility(View.GONE);
            return;
        }
        pendingUpdate = info;
        String text = getString(R.string.update_available, info.versionName);
        if (info.changelog != null && info.changelog.length() > 0) {
            text = text + "\n" + info.changelog;
        }
        updateStatusView.setText(text);
        if (downloadButton != null) downloadButton.setVisibility(View.VISIBLE);
    }

    private void downloadUpdate() {
        if (pendingUpdate == null) return;
        if (!Updater.canInstall(this)) {
            updateStatusView.setText(R.string.update_install_permission);
            openInstallPermission();
            return;
        }
        if (downloadButton != null) downloadButton.setEnabled(false);
        updateStatusView.setText(R.string.update_downloading);
        Updater.downloadAndInstall(this, pendingUpdate, new Updater.ProgressCallback() {
            @Override public void onProgress(final int percent, final String phase) {
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (updateStatusView == null) return;
                        if ("verify".equals(phase)) {
                            updateStatusView.setText(R.string.update_verifying);
                        } else {
                            updateStatusView.setText(getString(R.string.update_downloading) + " "
                                    + percent + "%");
                        }
                    }
                });
            }
        }, new Updater.InstallCallback() {
            @Override public void onInstalled(final boolean started, final String error) {
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (downloadButton != null) downloadButton.setEnabled(true);
                        if (updateStatusView == null) return;
                        if (started) {
                            updateStatusView.setText(R.string.update_started);
                        } else if ("checksum".equals(error)) {
                            updateStatusView.setText(R.string.update_bad_file);
                        } else {
                            updateStatusView.setText(getString(R.string.update_failed,
                                    error == null ? "" : error));
                        }
                    }
                });
            }
        });
    }

    private void openInstallPermission() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
            } catch (Throwable ignored) {}
        }
    }

    // ---- building blocks -------------------------------------------------------

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void addView(LinearLayout column, View view) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        view.setLayoutParams(lp);
        column.addView(view);
    }

    private TextView addText(LinearLayout column, String text, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLineSpacing(0f, 1.15f);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        addView(column, tv);
        return tv;
    }

    private void addHeading(LinearLayout column, String text) {
        TextView tv = addText(column, text, 26f, getColor(R.color.accent), true);
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                tv.setAccessibilityHeading(true);
            } catch (Throwable ignored) {}
        }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) tv.getLayoutParams();
        lp.topMargin = dp(28);
    }

    private void addGesture(LinearLayout column, int titleRes, int descriptionRes) {
        addText(column, getString(titleRes), 20f, getColor(R.color.accent), true);
        addText(column, getString(descriptionRes), 17f, getColor(R.color.text), false);
    }

    private Button addButton(LinearLayout column, String text, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        button.setAllCaps(false);
        button.setMinHeight(dp(64));
        button.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
        if (listener != null) button.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        button.setLayoutParams(lp);
        column.addView(button);
        return button;
    }

    private void addSwitch(LinearLayout column, int labelRes, boolean value, final BooleanSetter setter) {
        Switch sw = new Switch(this);
        sw.setText(labelRes);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        sw.setChecked(value);
        sw.setMinHeight(dp(56));
        sw.setPaddingRelative(0, dp(8), 0, dp(8));
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton view, boolean isChecked) {
                setter.set(isChecked);
            }
        });
        addView(column, sw);
    }

    private void addSlider(LinearLayout column, int labelRes, final int min, final int max,
                           int value, final IntSetter setter) {
        final String label = getString(labelRes);
        final TextView valueView = addText(column, label + ": " + value + "%", 18f,
                getColor(R.color.text), false);

        SeekBar bar = new SeekBar(this);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(Math.max(min, Math.min(max, value)));
        bar.setContentDescription(label);
        bar.setPaddingRelative(dp(2), dp(16), dp(2), dp(16));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (progress < min) progress = min;
                if (progress > max) progress = max;
                valueView.setText(label + ": " + progress + "%");
                setter.set(progress);
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        addView(column, bar);
    }

    private void applyInsets(View root) {
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                int top = 0;
                int bottom = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                    top = bars.top;
                    bottom = bars.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                if (host != null) host.setPadding(0, top, 0, 0);
                if (bottomNav != null) {
                    bottomNav.setPaddingRelative(dp(4), dp(4), dp(4), dp(4) + bottom);
                }
                return insets;
            }
        });
    }

    // ---- does Android know about the service? -----------------------------------

    private boolean isListed() {
        try {
            AccessibilityManager am = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
            if (am == null) return false;
            List<AccessibilityServiceInfo> installed = am.getInstalledAccessibilityServiceList();
            if (installed == null) return false;
            String pkg = getPackageName();
            String cls = BayanService.class.getName();
            for (AccessibilityServiceInfo info : installed) {
                if (info == null || info.getResolveInfo() == null) continue;
                ServiceInfo si = info.getResolveInfo().serviceInfo;
                if (si != null && pkg.equals(si.packageName) && cls.equals(si.name)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /** The three facts that tell us where Android is refusing to go. */
    private void checkService() {
        boolean listed = isListed();
        boolean enabled = isBayanEnabled();
        boolean bound = BayanService.connected;
        String yes = getString(R.string.yes);
        String no = getString(R.string.no);
        String hint;
        if (!listed) {
            hint = getString(R.string.diag_not_listed);
        } else if (!enabled) {
            hint = getString(R.string.diag_listed_off);
        } else if (!bound) {
            hint = getString(R.string.diag_enabled_not_running);
        } else {
            hint = getString(R.string.diag_ok);
        }
        String text = getString(R.string.diag_listed, listed ? yes : no)
                + "\n" + getString(R.string.diag_enabled, enabled ? yes : no)
                + "\n" + getString(R.string.diag_bound, bound ? yes : no)
                + "\n" + hint;
        if (diagView != null) {
            diagView.setText(text);
            diagView.setTextColor(getColor(bound ? R.color.good : R.color.warn));
        }
        speakAloud(text);
    }

    /** Says it out loud through the preview voice, so it works before Bayan is on. */
    private void speakAloud(String text) {
        if (preview == null || !previewReady) {
            startPreview();
            return;
        }
        try {
            preview.setSpeechRate(settings.rate() / 100f);
            preview.setPitch(settings.pitch() / 100f);
            applyPreviewLanguage();
            preview.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bayan_diag");
        } catch (Throwable ignored) {}
    }

    /** Writes the report and hands it to the share sheet. */
    private void exportDiagnostic() {
        String report = Diagnostics.build(this);
        if (diagView != null) diagView.setText(report);
        try {
            java.io.File file = new java.io.File(getCacheDir(), Diagnostics.FILE_NAME);
            java.io.FileOutputStream out = new java.io.FileOutputStream(file);
            try {
                out.write(report.getBytes("UTF-8"));
            } finally {
                out.close();
            }
            android.net.Uri uri = FileProvider.getUriForFile(this,
                    getPackageName() + ".files", file);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.putExtra(Intent.EXTRA_SUBJECT, Diagnostics.FILE_NAME);
            share.putExtra(Intent.EXTRA_TEXT, getString(R.string.export_diag_body));
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, getString(R.string.export_diag)));
            speakAloud(getString(R.string.export_diag_done));
        } catch (Throwable t) {
            Toast.makeText(this, R.string.export_diag_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void addShortcut() {
        try {
            ShortcutManager manager = (ShortcutManager) getSystemService(SHORTCUT_SERVICE);
            if (manager == null || !manager.isRequestPinShortcutSupported()) {
                Toast.makeText(this, R.string.shortcut_unsupported, Toast.LENGTH_LONG).show();
                return;
            }
            ShortcutInfo shortcut = new ShortcutInfo.Builder(this, "bayan-turn-on")
                    .setShortLabel(getString(R.string.shortcut_label))
                    .setLongLabel(getString(R.string.shortcut_label_long))
                    .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                    .setIntent(new Intent(this, AccessibilitySettingsActivity.class)
                            .setAction(Intent.ACTION_VIEW))
                    .build();
            manager.requestPinShortcut(shortcut, null);
            Toast.makeText(this, R.string.shortcut_asked, Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, R.string.shortcut_unsupported, Toast.LENGTH_LONG).show();
        }
    }

    // ---- turning it on and off -------------------------------------------------

    private void openAccessibilitySettings() {
        boolean opened = false;
        try {
            // The documented deep link to one service's page. The constant is not in
            // the public SDK, so the action string is used directly.
            Intent intent = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
            intent.putExtra(Intent.EXTRA_COMPONENT_NAME,
                    new android.content.ComponentName(this, BayanService.class));
            startActivity(intent);
            opened = true;
        } catch (Throwable ignored) {}
        if (opened) return;
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Throwable t) {
            Toast.makeText(this, R.string.cannot_open_settings, Toast.LENGTH_LONG).show();
        }
    }

    private void openAppInfo() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(this, R.string.cannot_open_settings, Toast.LENGTH_LONG).show();
        }
    }

    private void refreshStatus() {
        boolean on = isBayanEnabled();
        if (statusView != null) {
            statusView.setText(on ? R.string.status_on : R.string.status_off);
            statusView.setTextColor(getColor(on ? R.color.good : R.color.warn));
        }
        if (turnOnButton != null) {
            turnOnButton.setText(on ? R.string.open_settings_btn : R.string.turn_on);
        }
        if (otherReaderView != null) {
            otherReaderView.setVisibility(hasOtherScreenReader() ? View.VISIBLE : View.GONE);
        }
    }

    private boolean isBayanEnabled() {
        try {
            AccessibilityManager am = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
            if (am == null) return false;
            List<AccessibilityServiceInfo> list =
                    am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
            if (list == null) return false;
            String pkg = getPackageName();
            String cls = BayanService.class.getName();
            for (AccessibilityServiceInfo info : list) {
                if (info == null || info.getResolveInfo() == null) continue;
                ServiceInfo si = info.getResolveInfo().serviceInfo;
                if (si != null && pkg.equals(si.packageName) && cls.equals(si.name)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private boolean hasOtherScreenReader() {
        try {
            AccessibilityManager am = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
            if (am == null) return false;
            List<AccessibilityServiceInfo> list =
                    am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
            if (list == null) return false;
            String pkg = getPackageName();
            for (AccessibilityServiceInfo info : list) {
                if (info == null || info.getResolveInfo() == null) continue;
                ServiceInfo si = info.getResolveInfo().serviceInfo;
                if (si == null) continue;
                if (pkg.equals(si.packageName)) continue;
                if ((info.feedbackType & AccessibilityServiceInfo.FEEDBACK_SPOKEN) != 0) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    // ---- voice sample ----------------------------------------------------------

    private void startPreview() {
        if (preview != null) {
            try {
                preview.shutdown();
            } catch (Throwable ignored) {}
            preview = null;
        }
        previewReady = false;
        String engine = settings.engine();
        try {
            preview = engine == null || engine.length() == 0
                    ? new TextToSpeech(this, this)
                    : new TextToSpeech(this, this, engine);
        } catch (Throwable ignored) {
            preview = null;
        }
    }

    @Override
    public void onInit(int status) {
        previewReady = (status == TextToSpeech.SUCCESS);
        if (previewReady) {
            applyPreviewVoice();
        }
    }

    private void applyPreviewVoice() {
        if (preview == null || !previewReady) return;
        String wanted = settings.voice();
        if (wanted == null || wanted.length() == 0) return;
        try {
            java.util.Set<android.speech.tts.Voice> voices = preview.getVoices();
            if (voices == null) return;
            for (android.speech.tts.Voice v : voices) {
                if (v != null && wanted.equals(v.getName())) {
                    preview.setVoice(v);
                    return;
                }
            }
        } catch (Throwable ignored) {}
    }

    private void speakSample() {
        if (preview == null || !previewReady) {
            startPreview();
            Toast.makeText(this, R.string.voice_not_ready, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            preview.setSpeechRate(settings.rate() / 100f);
            preview.setPitch(settings.pitch() / 100f);
            applyPreviewLanguage();
            preview.speak(getString(R.string.test_sentence), TextToSpeech.QUEUE_FLUSH, null,
                    "bayan_sample");
        } catch (Throwable ignored) {}
    }

    private void applyPreviewLanguage() {
        if (preview == null || !previewReady) return;
        String tag = settings.language();
        Locale wanted = (tag == null || tag.length() == 0)
                ? Locale.getDefault() : Locale.forLanguageTag(tag);
        try {
            int result = preview.setLanguage(wanted);
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                preview.setLanguage(Locale.getDefault());
            }
        } catch (Throwable ignored) {}
    }
}
