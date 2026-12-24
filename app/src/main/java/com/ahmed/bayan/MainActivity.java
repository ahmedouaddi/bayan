package com.ahmed.bayan;

import android.accessibilityservice.AccessibilityServiceInfo;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.tabs.TabLayout;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ServiceInfo;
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

    private static final int TAB_GENERAL = 0;
    private static final int TAB_SPEECH = 1;
    private static final int TAB_VERBOSITY = 2;
    private static final int TAB_CONTROLS = 3;
    private static final int TAB_READING = 4;
    private static final int TAB_ABOUT = 5;
    private static final int TAB_COUNT = 6;

    private static final int[] TAB_LABELS = {
            R.string.tab_general, R.string.tab_speech, R.string.tab_verbosity,
            R.string.tab_controls, R.string.tab_reading, R.string.tab_about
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
    private TabLayout tabBar;
    private final View[] tabViews = new View[TAB_COUNT];
    private int currentTab = -1;

    // Reader tab
    private TextView statusView;
    private TextView otherReaderView;
    private Button turnOnButton;
    private Button turnOffButton;
    private Button touchLockButton;
    private Switch switchView;
    private TextView switchNote;
    private boolean switchUpdating;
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

        // The tabs come first, above the screen they switch, and they scroll sideways so the
        // names stay readable at any text size.
        tabBar = buildTabBar();
        root.addView(tabBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        host = new FrameLayout(this);
        root.addView(host, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        applyInsets(root);
        selectTab(TAB_GENERAL);
        startPreview();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSwitch();
        refreshStatus();
        if (currentTab == TAB_GENERAL) refreshVersion();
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

    private TabLayout buildTabBar() {
        TabLayout bar = new TabLayout(this);
        bar.setBackgroundColor(getColor(R.color.panel));
        bar.setTabTextColors(getColor(R.color.text_muted), getColor(R.color.accent));
        bar.setSelectedTabIndicatorColor(getColor(R.color.accent));
        bar.setTabMode(TabLayout.MODE_SCROLLABLE);
        bar.setTabGravity(TabLayout.GRAVITY_FILL);
        for (int i = 0; i < TAB_COUNT; i++) {
            TabLayout.Tab tab = bar.newTab().setText(TAB_LABELS[i]);
            tab.setContentDescription(getString(TAB_LABELS[i]));
            bar.addTab(tab);
        }
        bar.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                selectTab(tab.getPosition());
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) {
                // Nothing to do.
            }

            @Override public void onTabReselected(TabLayout.Tab tab) {
                // Nothing to do.
            }
        });
        return bar;
    }

    private void selectTab(int index) {
        if (index < 0 || index >= TAB_COUNT) return;
        if (index == currentTab) return;
        currentTab = index;
        if (tabViews[index] == null) tabViews[index] = buildTab(index);
        host.removeAllViews();
        host.addView(tabViews[index], new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        if (tabBar != null) {
            TabLayout.Tab tab = tabBar.getTabAt(index);
            if (tab != null && !tab.isSelected()) tab.select();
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
            case TAB_SPEECH:
                buildSpeechTab(column);
                break;
            case TAB_VERBOSITY:
                buildVerbosityTab(column);
                break;
            case TAB_CONTROLS:
                buildControlsTab(column);
                break;
            case TAB_READING:
                buildReadingTab(column);
                break;
            case TAB_ABOUT:
                buildAboutTab(column);
                break;
            case TAB_GENERAL:
            default:
                buildGeneralTab(column);
                break;
        }
        return scroll;
    }

    // ---- tab: general ----------------------------------------------------------

    private void buildGeneralTab(LinearLayout column) {
        addText(column, getString(R.string.app_name), 34f, getColor(R.color.accent), true);
        addText(column, getString(R.string.app_subtitle), 18f, getColor(R.color.text_muted), false);

        // The switch comes first, because turning Bayan on and off is the only thing that
        // matters before anything else works. It always shows the real state, read from
        // Android each time this screen appears.
        switchView = new Switch(this);
        switchView.setText(R.string.switch_label);
        switchView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        switchView.setMinHeight(dp(72));
        switchView.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton view, boolean isChecked) {
                if (switchUpdating) return;
                onSwitchToggled(isChecked);
            }
        });
        addView(column, switchView);
        switchNote = addText(column, getString(R.string.switch_explainer), 16f,
                getColor(R.color.text_muted), false);

        statusView = addText(column, "", 22f, getColor(R.color.good), true);
        turnOnButton = addButton(column, getString(R.string.turn_on), new View.OnClickListener() {
            @Override public void onClick(View v) {
                openAccessibilitySettings();
            }
        });

        addText(column, getString(R.string.switch_heading), 20f, getColor(R.color.text), true);
        switchNote = addText(column, getString(R.string.switch_explainer), 16f,
                getColor(R.color.text_muted), false);
        turnOffButton = addButton(column, getString(R.string.turn_off), new View.OnClickListener() {
            @Override public void onClick(final View v) {
                boolean asked = BayanService.turnOff();
                if (!asked) {
                    Toast.makeText(MainActivity.this, R.string.off_not_running, Toast.LENGTH_LONG).show();
                    refreshStatus();
                    return;
                }
                Toast.makeText(MainActivity.this, R.string.off_requested, Toast.LENGTH_SHORT).show();
                // Android applies it asynchronously: read the state again before claiming anything.
                v.postDelayed(new Runnable() {
                    @Override public void run() {
                        refreshStatus();
                        boolean stillOn = isBayanEnabled() || BayanService.isBound();
                        if (stillOn && statusView != null) {
                            statusView.setText(R.string.off_failed);
                            statusView.setTextColor(getColor(R.color.warn));
                            speakAloud(getString(R.string.off_failed));
                        } else if (statusView != null) {
                            speakAloud(getString(R.string.status_off));
                        }
                    }
                }, 1200);
            }
        });
        touchLockButton = addButton(column, touchLockLabel(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean locked = TouchGuard.toggleLock(MainActivity.this);
                if (touchLockButton != null) touchLockButton.setText(touchLockLabel());
                String text = getString(locked ? R.string.touch_locked : R.string.touch_unlocked);
                Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show();
                if (!BayanService.announceLock(locked)) speakAloud(text);
            }
        });
        addText(column, getString(R.string.touch_lock_note), 16f, getColor(R.color.text_muted), false);
        addText(column, getString(R.string.on_off_note), 16f, getColor(R.color.text_muted), false);
        otherReaderView = addText(column, getString(R.string.other_reader), 17f, getColor(R.color.warn), true);

        refreshStatus();
    }

    /** Diagnostics, updates and about: everything that is not needed to use the reader. */
    private void buildAboutTab(LinearLayout column) {
        addHeading(column, getString(R.string.tab_about));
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

        addHeading(column, getString(R.string.sec_update));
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

        addHeading(column, getString(R.string.about_heading));
        addText(column, getString(R.string.about_text), 17f, getColor(R.color.text), false);
        addText(column, getString(R.string.about_dev), 17f, getColor(R.color.text_muted), false);
        addText(column, getString(R.string.attribution), 15f, getColor(R.color.text_muted), false);
        addText(column, getString(R.string.version_label, Updater.installedVersionName(this)),
                17f, getColor(R.color.text_muted), false);

        refreshStatus();
    }

    /** The reading controls, which used to sit at the bottom of the Gestures tab. */
    private void buildReadingTab(LinearLayout column) {
        buildReadingControls(column);
    }

    // ---- tab: speech -----------------------------------------------------------

    private void buildSpeechTab(LinearLayout column) {
        addHeading(column, getString(R.string.sec_speech));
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
        addLanguageControl(column);
        addButton(column, getString(R.string.test_voice), new View.OnClickListener() {
            @Override public void onClick(View v) {
                speakSample();
            }
        });
        addHeading(column, getString(R.string.sec_sounds));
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
    }

    // ---- tab: verbosity --------------------------------------------------------

    private void buildVerbosityTab(LinearLayout column) {
        addHeading(column, getString(R.string.tab_verbosity));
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
        addSwitch(column, R.string.speak_message_time, settings.speakMessageTime(), new BooleanSetter() {
            @Override public void set(boolean value) {
                settings.setSpeakMessageTime(value);
            }
        });

        final Button[] punctuation = new Button[1];
        punctuation[0] = addButton(column, punctuationLabel(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                String now = settings.punctuation();
                String next = Punctuation.OFF.equals(now) ? Punctuation.SOME
                        : Punctuation.SOME.equals(now) ? Punctuation.ALL : Punctuation.OFF;
                settings.setPunctuation(next);
                punctuation[0].setText(punctuationLabel());
            }
        });
    }

    private String punctuationLabel() {
        String level = settings.punctuation();
        int res = Punctuation.OFF.equals(level) ? R.string.punct_off
                : Punctuation.ALL.equals(level) ? R.string.punct_all : R.string.punct_some;
        return getString(R.string.punctuation) + ": " + getString(res);
    }

    // ---- tab: gestures ---------------------------------------------------------

    private void buildControlsTab(LinearLayout column) {
        addHeading(column, getString(R.string.gestures_heading));
        addText(column, getString(R.string.gesture_hint), 16f, getColor(R.color.text_muted), false);
        for (final Gestures.Spec spec : Gestures.ALL) {
            String name = getString(spec.nameRes);
            String action = settings.actionFor(spec.id);
            String label = name + ": " + (action.length() == 0
                    ? getString(R.string.action_none) : Gestures.label(this, action));
            addButton(column, label, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    pickActionFor(spec);
                }
            });
        }
        addButton(column, getString(R.string.gesture_add), new View.OnClickListener() {
            @Override public void onClick(View v) {
                addActionToGesture();
            }
        });
        addButton(column, getString(R.string.gesture_reset), new View.OnClickListener() {
            @Override public void onClick(View v) {
                settings.resetGestures();
                tabViews[TAB_CONTROLS] = null;
                int keep = currentTab;
                currentTab = -1;
                selectTab(keep);
            }
        });
        addHeading(column, getString(R.string.g_reading_list));
        addGesture(column, R.string.g_explore_t, R.string.g_explore_d);
        addGesture(column, R.string.g_next_t, R.string.g_next_d);
        addGesture(column, R.string.g_gran_t, R.string.g_gran_d);
        addGesture(column, R.string.g_tap_t, R.string.g_tap_d);
        addGesture(column, R.string.g_speech_t, R.string.g_speech_d);
        addGesture(column, R.string.g_jump_t, R.string.g_jump_d);
        addGesture(column, R.string.g_copy_t, R.string.g_copy_d);
        addGesture(column, R.string.g_spell_t, R.string.g_spell_d);
        addGesture(column, R.string.g_position_t, R.string.g_position_d);
        addGesture(column, R.string.g_keys_t, R.string.g_keys_d);
    }

    private void pickActionFor(final Gestures.Spec spec) {
        final String[] actions = Gestures.ACTIONS;
        final String[] labels = new String[actions.length + 1];
        labels[0] = getString(R.string.action_none);
        for (int i = 0; i < actions.length; i++) {
            labels[i + 1] = Gestures.label(this, actions[i]);
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.action_pick) + ": " + getString(spec.nameRes))
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        settings.setActionFor(spec.id, which == 0 ? "" : actions[which - 1]);
                        rebuildTab(TAB_CONTROLS);
                    }
                })
                .show();
    }

    private void addActionToGesture() {
        final Gestures.Spec[] specs = Gestures.ALL;
        String[] labels = new String[specs.length];
        for (int i = 0; i < specs.length; i++) {
            String action = settings.actionFor(specs[i].id);
            labels[i] = getString(specs[i].nameRes) + ": " + (action.length() == 0
                    ? getString(R.string.action_none) : Gestures.label(this, action));
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.gesture_pick)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        pickActionFor(specs[which]);
                    }
                })
                .show();
    }

    private void rebuildTab(int index) {
        tabViews[index] = null;
        int keep = currentTab;
        currentTab = -1;
        selectTab(keep == index ? index : keep);
    }

    // ---- tab: reading controls -------------------------------------------------

    private void buildReadingControls(LinearLayout column) {
        addHeading(column, getString(R.string.sec_reading));
        addText(column, getString(R.string.reading_hint), 16f, getColor(R.color.text_muted), false);

        final Button[] granularity = new Button[1];
        granularity[0] = addButton(column, granularityLabel(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                Granularity current = Granularity.byName(settings.granularityName());
                Granularity next = current.next();
                settings.setGranularityName(next.name());
                granularity[0].setText(granularityLabel());
            }
        });

        addActionRow(column, R.string.action_char_prev, Gestures.CHAR_PREV);
        addActionRow(column, R.string.action_char_next, Gestures.CHAR_NEXT);
        addActionRow(column, R.string.action_word_prev, Gestures.WORD_PREV);
        addActionRow(column, R.string.action_word_next, Gestures.WORD_NEXT);
        addActionRow(column, R.string.action_line_prev, Gestures.LINE_PREV);
        addActionRow(column, R.string.action_line_next, Gestures.LINE_NEXT);
        addActionRow(column, R.string.action_para_prev, Gestures.PARA_PREV);
        addActionRow(column, R.string.action_para_next, Gestures.PARA_NEXT);

        addHeading(column, getString(R.string.sec_actions));
        addActionRow(column, R.string.action_spell, Gestures.SPELL);
        addActionRow(column, R.string.action_words, Gestures.WORDS);
        addActionRow(column, R.string.action_copy, Gestures.COPY);
        addActionRow(column, R.string.action_select_all, Gestures.SELECT_ALL);
        addActionRow(column, R.string.action_position, Gestures.SAY_POSITION);
        addActionRow(column, R.string.action_find, Gestures.FIND_TEXT);
        addActionRow(column, R.string.action_menu, Gestures.ACTION_MENU);
        addActionRow(column, R.string.action_kind_next, Gestures.KIND_NEXT);
        addActionRow(column, R.string.action_kind_prev, Gestures.KIND_PREV);
    }

    private String granularityLabel() {
        Granularity g = Granularity.byName(settings.granularityName());
        int res = R.string.gran_line;
        switch (g) {
            case CHARACTER: res = R.string.gran_character; break;
            case WORD: res = R.string.gran_word; break;
            case LINE: res = R.string.gran_line; break;
            case PARAGRAPH:
            default: res = R.string.gran_paragraph; break;
        }
        return getString(R.string.granularity_label) + ": " + getString(res);
    }

    private void addActionRow(LinearLayout column, int labelRes, final String action) {
        addButton(column, getString(labelRes), new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!BayanService.runAction(action)) {
                    Toast.makeText(MainActivity.this, R.string.service_not_running,
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    // ---- voice engines ---------------------------------------------------------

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

    // ---- updates ---------------------------------------------------------------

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

    private void refreshVersion() {
        if (updateStatusView != null && pendingUpdate == null) {
            updateStatusView.setText(getString(R.string.version_label,
                    Updater.installedVersionName(this)));
        }
    }

    private void applyInsets(View root) {
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                int top;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                    top = bars.top;
                    bottom = bars.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                if (host != null) host.setPadding(0, top, 0, 0);
                if (tabBar != null) {
                    tabBar.setPaddingRelative(dp(4), dp(4) + top, dp(4), dp(4));
                }
                if (host != null) {
                    host.setPaddingRelative(0, 0, 0, bottom);
                }
                return insets;
            }
        });
    }

    /** Keeps the switch showing what the system actually says. */
    /**
     * Reads the state from Android every time and shows it. The switch is never hidden: it is
     * the one control he asked for, and when the app cannot write the setting itself the switch
     * still works, by opening Bayan's own page in Settings.
     */
    private void refreshSwitch() {
        if (switchView == null) return;
        boolean on = AccessibilityToggle.isEnabled(this);
        switchUpdating = true;
        switchView.setChecked(on);
        switchUpdating = false;
        switchView.setVisibility(View.VISIBLE);
        String state = getString(on ? R.string.switch_state_on : R.string.switch_state_off);
        try {
            switchView.setStateDescription(state);
        } catch (Throwable ignored) {}
        if (switchNote != null) {
            switchNote.setText(getString(AccessibilityToggle.hasPermission(this)
                    ? R.string.switch_explainer : R.string.switch_unavailable));
            switchNote.setVisibility(View.VISIBLE);
        }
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
        boolean bound = BayanService.isBound();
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

    /**
     * Opens Bayan's own page in Settings, where its service switch lives.
     * The component is the service, not the app, so the page lands on Bayan.
     */
    private void openAccessibilitySettings() {
        android.content.ComponentName service =
                new android.content.ComponentName(this, BayanService.class);

        Intent details = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
        details.putExtra(Intent.EXTRA_COMPONENT_NAME, service);

        Intent list = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);

        boolean detailsResolves = resolves(details);
        boolean listResolves = resolves(list);
        EventLog.add(this, "turn on pressed: component=" + service.flattenToString()
                + " detailsResolves=" + detailsResolves + " listResolves=" + listResolves);

        if (detailsResolves) {
            try {
                startActivity(details);
                return;
            } catch (Throwable t) {
                EventLog.add(this, "details intent threw " + t.getClass().getSimpleName());
            }
        }
        try {
            startActivity(list);
        } catch (Throwable t) {
            Toast.makeText(this, R.string.cannot_open_settings, Toast.LENGTH_LONG).show();
        }
    }

    private boolean resolves(Intent intent) {
        try {
            return intent.resolveActivity(getPackageManager()) != null;
        } catch (Throwable t) {
            return false;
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

    /**
     * What the switch does. Turning on goes straight to Bayan's own page in Settings, the exact
     * screen for this service, because only Android can switch an accessibility service on.
     * Turning off is done from inside the app.
     */
    private void onSwitchToggled(boolean wanted) {
        boolean now = AccessibilityToggle.isEnabled(this);
        if (wanted == now) {
            refreshSwitch();
            return;
        }
        if (wanted) {
            boolean done = AccessibilityToggle.setEnabled(this, true);
            refreshSwitch();
            refreshStatus();
            if (done) {
                announceState(true);
                return;
            }
            speakAloud(getString(R.string.switch_open_page));
            Toast.makeText(this, R.string.switch_open_page, Toast.LENGTH_LONG).show();
            openAccessibilitySettings();
            return;
        }
        boolean asked = BayanService.turnOff();
        if (!asked) AccessibilityToggle.setEnabled(this, false);
        refreshSwitch();
        refreshStatus();
        announceState(false);
    }

    /** Says the state out loud and to the screen reader, the same words both ways. */
    private void announceState(boolean on) {
        String text = getString(on ? R.string.switch_state_on : R.string.switch_state_off);
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
        speakAloud(text);
    }

    private String touchLockLabel() {
        return getString(TouchGuard.isLocked() ? R.string.touch_lock_off : R.string.touch_lock_on);
    }

    private void refreshStatus() {
        boolean on = isBayanEnabled();
        if (statusView != null) {
            statusView.setText(on ? R.string.status_on : R.string.status_off);
            statusView.setTextColor(getColor(on ? R.color.good : R.color.warn));
        }
        if (turnOnButton != null) {
            turnOnButton.setText(on ? R.string.open_bayan_page : R.string.turn_on);
        }
        refreshSwitch();
        if (turnOffButton != null) {
            boolean bound = BayanService.isBound();
            turnOffButton.setEnabled(bound);
            turnOffButton.setText(bound ? R.string.turn_off : R.string.turn_off_unavailable);
        }
        if (otherReaderView != null) {
            otherReaderView.setVisibility(hasOtherScreenReader() ? View.VISIBLE : View.GONE);
        }
        if (touchLockButton != null) {
            touchLockButton.setText(touchLockLabel());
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
