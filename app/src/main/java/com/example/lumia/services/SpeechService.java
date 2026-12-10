package com.example.lumia.services;

import android.content.Context;
import android.content.Intent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import com.example.lumia.data.LocalStore;

import java.util.Locale;

public class SpeechService
        implements TextToSpeech.OnInitListener {

    private static final String TAG = "SpeechService";

    public static final int PRIORITY_NORMAL = 0;
    public static final int PRIORITY_ALERT = 1;

    private static final long ALERT_COOLDOWN_MS = 2000;

    private static SpeechService instance;

    private int clientCount;

    private final Context appContext;

    private TextToSpeech tts;

    private float speechRate = 1f;

    private volatile boolean ready;
    private volatile boolean speakingNow;

    private volatile int currentPriority =
            PRIORITY_NORMAL;

    private volatile String activeUtteranceId;

    private String lastText = "";
    private String pendingText;

    private int pendingPriority =
            PRIORITY_NORMAL;

    private long lastAlertTime;

    public static synchronized SpeechService getInstance(
            Context context
    ) {
        if (instance == null) {
            instance = new SpeechService(
                    context.getApplicationContext()
            );
        }

        instance.clientCount++;

        return instance;
    }

    private SpeechService(Context context) {
        appContext = context.getApplicationContext();

        int progress = appContext
                .getSharedPreferences(
                        "lumia_settings",
                        Context.MODE_PRIVATE
                )
                .getInt("reading_speed", 50);

        speechRate = 0.5f + progress / 100f;

        tts = new TextToSpeech(
                appContext,
                this
        );
    }

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS
                || tts == null) {

            Log.e(
                    TAG,
                    "Khởi tạo TTS thất bại"
            );

            return;
        }

        int language = tts.setLanguage(
                Locale.forLanguageTag("vi-VN")
        );

        if (language == TextToSpeech.LANG_MISSING_DATA
                || language == TextToSpeech.LANG_NOT_SUPPORTED) {

            Log.e(
                    TAG,
                    "Thiếu dữ liệu giọng tiếng Việt"
            );

            Intent install = new Intent(
                    TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA
            );

            install.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
            );

            try {
                appContext.startActivity(install);
            } catch (RuntimeException error) {
                Log.e(
                        TAG,
                        "Không mở được cài đặt giọng đọc",
                        error
                );
            }

            return;
        }

        tts.setOnUtteranceProgressListener(
                new UtteranceProgressListener() {

                    @Override
                    public void onStart(String id) {
                        synchronized (SpeechService.this) {
                            if (id != null
                                    && id.equals(
                                    activeUtteranceId
                            )) {
                                speakingNow = true;
                            }
                        }
                    }

                    @Override
                    public void onDone(String id) {
                        finishUtterance(id);
                    }

                    @Override
                    public void onError(String id) {
                        finishUtterance(id);

                        Log.e(
                                TAG,
                                "Không phát được giọng đọc"
                        );
                    }
                }
        );

        tts.setSpeechRate(speechRate);

        String text;
        int priority;

        synchronized (this) {
            ready = true;

            text = pendingText;
            priority = pendingPriority;

            pendingText = null;
            pendingPriority = PRIORITY_NORMAL;
        }

        if (text != null) {
            speak(text, priority);
        }
    }

    private synchronized void finishUtterance(
            String id
    ) {
        if (id != null
                && id.equals(activeUtteranceId)) {

            speakingNow = false;
            currentPriority = PRIORITY_NORMAL;
            activeUtteranceId = null;
        }
    }

    public boolean speak(String text) {
        return speak(
                text,
                PRIORITY_NORMAL
        );
    }

    public synchronized boolean speak(
            String text,
            int priority
    ) {
        if (text == null
                || text.trim().isEmpty()
                || tts == null) {

            return false;
        }

        text = text.trim();

        if (!ready) {
            pendingText = text;
            pendingPriority = priority;

            return true;
        }

        if (speakingNow
                && currentPriority == PRIORITY_ALERT
                && priority < PRIORITY_ALERT) {

            return false;
        }

        if (speakingNow
                && text.equals(lastText)
                && priority == currentPriority) {

            return false;
        }

        long now = System.currentTimeMillis();

        if (priority == PRIORITY_ALERT
                && now - lastAlertTime < ALERT_COOLDOWN_MS) {

            return false;
        }

        String id = "lumia-" + System.nanoTime();

        String previousId = activeUtteranceId;
        int previousPriority = currentPriority;
        boolean previousSpeaking = speakingNow;

        activeUtteranceId = id;
        currentPriority = priority;
        speakingNow = true;

        int result = tts.speak(
                text,
                TextToSpeech.QUEUE_FLUSH,
                null,
                id
        );

        if (result != TextToSpeech.SUCCESS) {
            if (id.equals(activeUtteranceId)) {
                activeUtteranceId = previousId;
                currentPriority = previousPriority;
                speakingNow = previousSpeaking;
            }

            return false;
        }

        lastText = text;

        if (priority == PRIORITY_ALERT) {
            lastAlertTime = now;
        }

        try {
            LocalStore.get(appContext).add(
                    priority == PRIORITY_ALERT
                            ? "Cảnh báo"
                            : "Giọng đọc",
                    text
            );
        } catch (RuntimeException error) {
            Log.e(
                    TAG,
                    "Không khởi tạo được lịch sử",
                    error
            );
        }

        return true;
    }

    public synchronized boolean repeatLast() {
        if (lastText.isEmpty()) {
            return false;
        }

        String text = lastText;

        stop();

        return speak(text);
    }

    public boolean isSpeaking() {
        return speakingNow;
    }

    public synchronized void setRate(float rate) {
        speechRate = Math.max(
                0.5f,
                Math.min(1.5f, rate)
        );

        if (tts != null && ready) {
            tts.setSpeechRate(speechRate);
        }
    }

    public synchronized void stop() {
        pendingText = null;
        pendingPriority = PRIORITY_NORMAL;

        if (tts != null) {
            tts.stop();
        }

        speakingNow = false;
        currentPriority = PRIORITY_NORMAL;
        activeUtteranceId = null;
    }

    public synchronized void close() {
        synchronized (SpeechService.class) {
            if (this == instance) {
                if (clientCount > 0) {
                    clientCount--;
                }

                if (clientCount > 0) {
                    return;
                }

                instance = null;
            }
        }

        ready = false;

        stop();

        if (tts != null) {
            tts.shutdown();
            tts = null;
        }
    }
}