package com.ahmed.bayan;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A thin, fast wrapper around text to speech. The user can pick which engine and
 * which voice to use; when the chosen engine is gone the wrapper falls back to the
 * system default and tells the reader once, instead of going silent.
 */
public final class Speech implements TextToSpeech.OnInitListener {

    public interface Listener {
        void onUtteranceDone(String utteranceId);
        void onUtteranceStopped(String utteranceId, boolean interrupted);
        /** The engine the user chose is not installed; the system default is being used. */
        void onEngineFallback(String enginePackage);
    }

    /** One text to speech engine installed on the phone. */
    public static final class EngineInfo {
        public final String packageName;
        public final String label;
        public final boolean systemDefault;

        EngineInfo(String packageName, String label, boolean systemDefault) {
            this.packageName = packageName;
            this.label = label;
            this.systemDefault = systemDefault;
        }

        @Override public String toString() {
            return label;
        }
    }

    /** One voice inside an engine. */
    public static final class VoiceInfo {
        public final String name;
        public final Locale locale;
        public final int quality;

        VoiceInfo(String name, Locale locale, int quality) {
            this.name = name;
            this.locale = locale;
            this.quality = quality;
        }

        public String label() {
            if (locale == null) return name;
            String display = locale.getDisplayName();
            if (display == null || display.length() == 0) display = locale.toLanguageTag();
            return display + " (" + name + ")";
        }
    }

    private final Context context;
    private final ReaderSettings settings;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private TextToSpeech tts;
    private boolean ready = false;
    private boolean fellBack = false;
    private String requestedEngine = "";

    private String pendingText;
    private boolean pendingFlush;
    private String pendingTag;

    private int counter = 0;

    public Speech(Context context, ReaderSettings settings, Listener listener) {
        this.context = context;
        this.settings = settings;
        this.listener = listener;
    }

    // ---- engines and voices -----------------------------------------------------

    /** Every text to speech engine installed on the phone, the system default first. */
    public static List<EngineInfo> engines(Context context) {
        List<EngineInfo> out = new ArrayList<EngineInfo>();
        String defaultPackage = defaultEnginePackage(context);
        try {
            PackageManager pm = context.getPackageManager();
            Intent intent = new Intent("android.intent.action.TTS_SERVICE");
            List<ResolveInfo> services = pm.queryIntentServices(intent, 0);
            Set<String> seen = new HashSet<String>();
            if (services != null) {
                for (ResolveInfo info : services) {
                    if (info == null || info.serviceInfo == null) continue;
                    ServiceInfo si = info.serviceInfo;
                    if (si.packageName == null || !seen.add(si.packageName)) continue;
                    CharSequence label = si.applicationInfo == null
                            ? null : pm.getApplicationLabel(si.applicationInfo);
                    String name = label == null ? si.packageName : label.toString();
                    out.add(new EngineInfo(si.packageName, name,
                            si.packageName.equals(defaultPackage)));
                }
            }
        } catch (Throwable ignored) {}
        Collections.sort(out, new Comparator<EngineInfo>() {
            @Override public int compare(EngineInfo a, EngineInfo b) {
                if (a.systemDefault != b.systemDefault) return a.systemDefault ? -1 : 1;
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    /** The package the system uses when no engine is chosen, or "" when unknown. */
    public static String defaultEnginePackage(Context context) {
        try {
            TextToSpeech probe = new TextToSpeech(context, null);
            String engine = probe.getDefaultEngine();
            probe.shutdown();
            return engine == null ? "" : engine;
        } catch (Throwable t) {
            return "";
        }
    }

    /** Reads the voices of one engine; the callback runs on the main thread. */
    public interface VoiceCallback {
        void onVoices(List<VoiceInfo> voices, String error);
    }

    public static void listVoices(final Context context, final String enginePackage,
                                  final VoiceCallback callback) {
        final Handler handler = new Handler(Looper.getMainLooper());
        final TextToSpeech[] holder = new TextToSpeech[1];
        final boolean[] answered = new boolean[1];
        try {
            TextToSpeech.OnInitListener init = new TextToSpeech.OnInitListener() {
                @Override public void onInit(int status) {
                    List<VoiceInfo> voices = new ArrayList<VoiceInfo>();
                    String error = null;
                    if (status != TextToSpeech.SUCCESS) {
                        error = "init";
                    } else {
                        try {
                            Set<Voice> set = holder[0] == null ? null : holder[0].getVoices();
                            if (set != null) {
                                for (Voice v : set) {
                                    if (v == null || v.getName() == null) continue;
                                    voices.add(new VoiceInfo(v.getName(), v.getLocale(),
                                            v.getQuality()));
                                }
                            }
                        } catch (Throwable t) {
                            error = "voices";
                        }
                    }
                    Collections.sort(voices, new Comparator<VoiceInfo>() {
                        @Override public int compare(VoiceInfo a, VoiceInfo b) {
                            int byLocale = a.label().compareToIgnoreCase(b.label());
                            return byLocale;
                        }
                    });
                    try {
                        if (holder[0] != null) holder[0].shutdown();
                    } catch (Throwable ignored) {}
                    final List<VoiceInfo> result = voices;
                    final String message = error;
                    if (answered[0]) return;
                    answered[0] = true;
                    handler.post(new Runnable() {
                        @Override public void run() {
                            callback.onVoices(result, message);
                        }
                    });
                }
            };
            holder[0] = enginePackage == null || enginePackage.length() == 0
                    ? new TextToSpeech(context, init)
                    : new TextToSpeech(context, init, enginePackage);
        } catch (Throwable t) {
            handler.post(new Runnable() {
                @Override public void run() {
                    callback.onVoices(new ArrayList<VoiceInfo>(), "unavailable");
                }
            });
        }
    }

    // ---- lifecycle ---------------------------------------------------------------

    public void start() {
        if (tts != null) return;
        requestedEngine = settings.engine();
        try {
            tts = requestedEngine.length() == 0
                    ? new TextToSpeech(context, this)
                    : new TextToSpeech(context, this, requestedEngine);
        } catch (Throwable ignored) {
            tts = null;
        }
    }

    /** Rebuilds the engine after the user picks another one. */
    public void restart() {
        release();
        fellBack = false;
        start();
    }

    @Override
    public void onInit(final int status) {
        if (status == TextToSpeech.SUCCESS) {
            main.post(new Runnable() {
                @Override public void run() {
                    if (tts == null) return;
                    ready = true;
                    configure();
                    if (pendingText != null) {
                        String text = pendingText;
                        boolean flush = pendingFlush;
                        String tag = pendingTag;
                        pendingText = null;
                        speak(text, flush, tag);
                    }
                }
            });
            return;
        }
        if (fellBack) return;
        fellBack = true;
        final String missing = requestedEngine;
        try {
            if (tts != null) tts.shutdown();
        } catch (Throwable ignored) {}
        tts = null;
        try {
            tts = new TextToSpeech(context, this);
        } catch (Throwable ignored) {
            tts = null;
        }
        if (missing != null && missing.length() > 0 && listener != null) {
            main.post(new Runnable() {
                @Override public void run() {
                    listener.onEngineFallback(missing);
                }
            });
        }
    }

    private void configure() {
        if (tts == null) return;
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build();
            tts.setAudioAttributes(attrs);
        } catch (Throwable ignored) {}

        try {
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) {}

                @Override public void onDone(final String utteranceId) {
                    if (utteranceId == null) return;
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (listener != null) listener.onUtteranceDone(utteranceId);
                        }
                    });
                }

                @Override public void onError(final String utteranceId) {
                    if (utteranceId == null) return;
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (listener != null) listener.onUtteranceStopped(utteranceId, true);
                        }
                    });
                }

                @Override public void onStop(final String utteranceId, final boolean interrupted) {
                    if (utteranceId == null) return;
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (listener != null) listener.onUtteranceStopped(utteranceId, interrupted);
                        }
                    });
                }
            });
        } catch (Throwable ignored) {}

        applyLanguage();
        applyVoice();
    }

    public void applyLanguage() {
        if (!ready || tts == null) return;
        String tag = settings.language();
        Locale wanted = (tag == null || tag.length() == 0)
                ? Locale.getDefault() : Locale.forLanguageTag(tag);
        int result;
        try {
            result = tts.setLanguage(wanted);
        } catch (Throwable t) {
            result = TextToSpeech.LANG_NOT_SUPPORTED;
        }
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            try {
                tts.setLanguage(Locale.getDefault());
            } catch (Throwable ignored) {}
        }
    }

    /** Applies the chosen voice, or the engine default when it is gone. */
    public boolean applyVoice() {
        if (tts == null || !ready) return false;
        String wanted = settings.voice();
        if (wanted == null || wanted.length() == 0) return true;
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices == null) return false;
            for (Voice v : voices) {
                if (v != null && wanted.equals(v.getName())) {
                    return tts.setVoice(v) == TextToSpeech.SUCCESS;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Queue modes, adapted from SandFly's SpeechControllerImpl (Apache License 2.0, itself forked
     * from TalkBack): QUEUE_MODE_INTERRUPT stops what is queued and speaks at once,
     * QUEUE_MODE_QUEUE speaks after it, and QUEUE_MODE_UNINTERRUPTIBLE speaks at once and is not
     * cut off by the next thing that wants to speak. Bayan keeps its own engine handling.
     */
    public static final int QUEUE_MODE_INTERRUPT = 0;
    public static final int QUEUE_MODE_QUEUE = 1;
    public static final int QUEUE_MODE_UNINTERRUPTIBLE = 2;

    /** The same phrase said again inside this window, while still speaking, is not said twice. */
    private static final long DUPLICATE_WINDOW_MS = 350;

    private String lastText = "";
    private long lastTextAt = 0;
    private boolean uninterruptibleSpeaking = false;

    public void speak(String text, boolean flush, String tag) {
        speakWithMode(text, flush ? QUEUE_MODE_INTERRUPT : QUEUE_MODE_QUEUE, tag);
    }

    public void speakWithMode(String text, int mode, String tag) {
        if (text == null || text.length() == 0) return;
        if (!isSpeaking()) uninterruptibleSpeaking = false;
        long now = android.os.SystemClock.uptimeMillis();
        if (text.equals(lastText) && now - lastTextAt < DUPLICATE_WINDOW_MS && isSpeaking()) {
            // SandFly drops a repeat of the phrase it is already saying (FLAG_SKIP_DUPLICATE).
            return;
        }
        lastText = text;
        lastTextAt = now;
        if (!ready || tts == null) {
            pendingText = text;
            pendingFlush = mode != QUEUE_MODE_QUEUE;
            pendingTag = tag;
            start();
            return;
        }
        try {
            tts.setSpeechRate(settings.rate() / 100f);
            tts.setPitch(settings.pitch() / 100f);
        } catch (Throwable ignored) {}

        String id = (tag == null ? "u" : tag) + (++counter);
        int queueMode;
        if (mode == QUEUE_MODE_UNINTERRUPTIBLE) {
            queueMode = TextToSpeech.QUEUE_FLUSH;
            uninterruptibleSpeaking = true;
        } else if (mode == QUEUE_MODE_INTERRUPT) {
            // While something uninterruptible is speaking, new speech waits its turn.
            queueMode = uninterruptibleSpeaking ? TextToSpeech.QUEUE_ADD : TextToSpeech.QUEUE_FLUSH;
        } else {
            queueMode = TextToSpeech.QUEUE_ADD;
        }
        try {
            tts.speak(text, queueMode, null, id);
        } catch (Throwable ignored) {}
    }

    public void stop() {
        if (tts == null) return;
        try {
            tts.stop();
        } catch (Throwable ignored) {}
    }

    public boolean isSpeaking() {
        if (tts == null || !ready) return false;
        try {
            return tts.isSpeaking();
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean isReady() {
        return ready && tts != null;
    }

    public void release() {
        ready = false;
        pendingText = null;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Throwable ignored) {}
            try {
                tts.shutdown();
            } catch (Throwable ignored) {}
            tts = null;
        }
    }
}
