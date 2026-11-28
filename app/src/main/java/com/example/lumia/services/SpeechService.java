package com.example.lumia.services;

import android.content.Context;
import android.content.Intent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import java.util.Locale;

public class SpeechService implements TextToSpeech.OnInitListener {

    private static final String TAG = "SpeechService";

    public static final int PRIORITY_NORMAL = 0;
    public static final int PRIORITY_ALERT = 1;

    private static final long ALERT_COOLDOWN_MS = 2000;

    private static SpeechService instance;

    private int clientCount = 0;

    private final Context appContext;

    private TextToSpeech tts;
    private float speechRate = 1.0f;
    private boolean ready = false;

    private String lastText = "";
    private String pendingText = null;
    private int pendingPriority = PRIORITY_NORMAL;

    private volatile int currentPriority = PRIORITY_NORMAL;
    private volatile boolean speakingNow = false;

    private long lastAlertTime = 0;

    // Mỗi nơi lấy dịch vụ phải gọi close() khi giải phóng.
    public static synchronized SpeechService getInstance(Context context) {
        if (instance == null) {
            instance = new SpeechService(context.getApplicationContext());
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

        tts = new TextToSpeech(appContext, this);
    }

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS || tts == null) {
            Log.e(TAG, "Khởi tạo TTS thất bại");
            return;
        }

        int result = tts.setLanguage(
                Locale.forLanguageTag("vi-VN")
        );

        if (result == TextToSpeech.LANG_MISSING_DATA
                || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.e(TAG, "Thiếu dữ liệu giọng tiếng Việt");

            Intent intent = new Intent(
                    TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA
            );

            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            try {
                appContext.startActivity(intent);
            } catch (android.content.ActivityNotFoundException e) {
                Log.e(TAG, "Không tìm thấy màn hình cài giọng đọc", e);
            }

            return;
        }

        tts.setOnUtteranceProgressListener(
                new UtteranceProgressListener() {
                    @Override
                    public void onStart(String id) {
                        speakingNow = true;
                    }

                    @Override
                    public void onDone(String id) {
                        speakingNow = false;
                        currentPriority = PRIORITY_NORMAL;
                    }

                    @Override
                    public void onError(String id) {
                        speakingNow = false;
                        currentPriority = PRIORITY_NORMAL;
                    }
                }
        );

        tts.setSpeechRate(speechRate);
        ready = true;

        // Phát câu đã yêu cầu trong lúc TTS khởi tạo.
        if (pendingText != null) {
            String text = pendingText;
            int priority = pendingPriority;

            pendingText = null;
            pendingPriority = PRIORITY_NORMAL;

            speak(text, priority);
        }
    }

    public boolean speak(String text) {
        return speak(text, PRIORITY_NORMAL);
    }

    public synchronized boolean speak(String text, int priority) {
        if (text == null || text.trim().isEmpty()) {
            return false;
        }

        if (tts == null) {
            return false;
        }

        if (!ready) {
            pendingText = text;
            pendingPriority = priority;
            return true;
        }

        // Giữ cảnh báo đang phát khi có thông tin thường.
        if (speakingNow
                && currentPriority == PRIORITY_ALERT
                && priority < PRIORITY_ALERT) {
            return false;
        }

        // Hạn chế cảnh báo liên tục.
        if (priority == PRIORITY_ALERT) {
            long now = System.currentTimeMillis();

            if (now - lastAlertTime < ALERT_COOLDOWN_MS) {
                return false;
            }

            lastAlertTime = now;
        }

        if (speakingNow
                && text.equals(lastText)
                && priority == currentPriority) {
            return false;
        }

        currentPriority = priority;
        speakingNow = true;

        int result = tts.speak(
                text,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "lumia-" + System.nanoTime()
        );

        if (result != TextToSpeech.SUCCESS) {
            speakingNow = false;
            currentPriority = PRIORITY_NORMAL;
            return false;
        }

        lastText = text;
        return true;
    }

    public boolean repeatLast() {
        if (lastText == null || lastText.trim().isEmpty()) {
            return false;
        }

        String text = lastText;

        stop();

        return speak(text, PRIORITY_NORMAL);
    }

    public boolean isSpeaking() {
        return speakingNow;
    }

    // Giữ tốc độ cả khi TTS đang khởi tạo.
    public void setRate(float rate) {
        speechRate = rate;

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
    }

    public void close() {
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

            ready = false;
            pendingText = null;
            pendingPriority = PRIORITY_NORMAL;
            speakingNow = false;
            currentPriority = PRIORITY_NORMAL;

            if (tts != null) {
                tts.stop();
                tts.shutdown();
                tts = null;
            }
        }
    }
}