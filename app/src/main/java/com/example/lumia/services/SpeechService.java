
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

    private final Context appContext;

    private TextToSpeech tts;
    private volatile boolean ready = false;

    // Nội dung gần nhất được chấp nhận phát
    private String lastText = "";

    // Nội dung chờ nếu TTS chưa khởi tạo
    private String pendingText = null;
    private int pendingPriority = PRIORITY_NORMAL;

    // Trạng thái lượt đọc hiện tại
    private volatile int currentPriority = PRIORITY_NORMAL;
    private volatile boolean speakingNow = false;
    private volatile String activeUtteranceId = null;

    private long lastAlertTime = 0;

    // Singleton
    public static synchronized SpeechService getInstance(Context context) {
        if (instance == null) {
            instance = new SpeechService(context.getApplicationContext());
        }
        return instance;
    }

    // Khởi tạo TTS
    public SpeechService(Context context) {
        appContext = context.getApplicationContext();
        tts = new TextToSpeech(appContext, this);
    }

    @Override
    public void onInit(int status) {

        if (status != TextToSpeech.SUCCESS || tts == null) {
            Log.e(TAG, "Khởi tạo TTS thất bại");
            return;
        }

        int result = tts.setLanguage(new Locale("vi", "VN"));

        if (result == TextToSpeech.LANG_MISSING_DATA
                || result == TextToSpeech.LANG_NOT_SUPPORTED) {

            Log.e(TAG, "Thiếu dữ liệu giọng tiếng Việt");

            Intent intent = new Intent(
                    TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA
            );

            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            try {
                appContext.startActivity(intent);
            } catch (Exception e) {
                Log.e(TAG, "Không thể mở cài đặt TTS", e);
            }

            return;
        }

        tts.setOnUtteranceProgressListener(
                new UtteranceProgressListener() {

                    @Override
                    public void onStart(String utteranceId) {
                        synchronized (SpeechService.this) {
                            if (utteranceId.equals(activeUtteranceId)) {
                                speakingNow = true;
                            }
                        }
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        synchronized (SpeechService.this) {
                            if (utteranceId.equals(activeUtteranceId)) {
                                speakingNow = false;
                                currentPriority = PRIORITY_NORMAL;
                                activeUtteranceId = null;
                            }
                        }
                    }

                    @Override
                    public void onError(String utteranceId) {
                        synchronized (SpeechService.this) {
                            if (utteranceId.equals(activeUtteranceId)) {
                                speakingNow = false;
                                currentPriority = PRIORITY_NORMAL;
                                activeUtteranceId = null;
                            }
                        }

                        Log.e(TAG, "TTS phát sinh lỗi");
                    }
                }
        );

        ready = true;

        // Phát nội dung đang chờ
        String text;
        int priority;

        synchronized (this) {
            text = pendingText;
            priority = pendingPriority;

            pendingText = null;
            pendingPriority = PRIORITY_NORMAL;
        }

        if (text != null) {
            speak(text, priority);
        }
    }

    // Đọc văn bản thông thường
    public boolean speak(String text) {
        return speak(text, PRIORITY_NORMAL);
    }

    // Đọc văn bản theo mức độ ưu tiên
    public synchronized boolean speak(String text, int priority) {

        if (text == null || text.trim().isEmpty()) {
            return false;
        }

        text = text.trim();

        // TTS chưa sẵn sàng
        if (!ready || tts == null) {
            pendingText = text;
            pendingPriority = priority;
            return true;
        }

        // NORMAL không được cắt ngang ALERT
        if (speakingNow
                && currentPriority == PRIORITY_ALERT
                && priority < PRIORITY_ALERT) {
            return false;
        }

        // Chống đọc trùng nội dung đang phát
        if (speakingNow
                && text.equals(lastText)
                && priority == currentPriority) {
            return false;
        }

        // Cooldown cho cảnh báo
        long now = System.currentTimeMillis();

        if (priority == PRIORITY_ALERT
                && now - lastAlertTime < ALERT_COOLDOWN_MS) {
            return false;
        }

        // Tạo ID riêng cho lượt đọc
        String utteranceId = "lumia-" + now + "-"
                + System.nanoTime();

        int previousPriority = currentPriority;
        boolean previousSpeaking = speakingNow;
        String previousId = activeUtteranceId;

        currentPriority = priority;
        speakingNow = true;
        activeUtteranceId = utteranceId;

        int result = tts.speak(
                text,
                TextToSpeech.QUEUE_FLUSH,
                null,
                utteranceId
        );

        if (result != TextToSpeech.SUCCESS) {

            // Khôi phục trạng thái nếu phát thất bại
            if (utteranceId.equals(activeUtteranceId)) {
                speakingNow = previousSpeaking;
                currentPriority = previousPriority;
                activeUtteranceId = previousId;
            }

            Log.e(TAG, "Không thể phát văn bản");

            return false;
        }

        // Chỉ lưu nội dung sau khi được chấp nhận phát
        lastText = text;

        if (priority == PRIORITY_ALERT) {
            lastAlertTime = now;
        }

        return true;
    }

    // Đọc lại nội dung gần nhất
    public synchronized boolean repeatLast() {

        if (lastText == null || lastText.trim().isEmpty()) {
            return false;
        }

        String text = lastText;

        stop();

        return speak(text, PRIORITY_NORMAL);
    }

    // Kiểm tra đang đọc
    public boolean isSpeaking() {
        return speakingNow;
    }

    // Điều chỉnh tốc độ
    public void setRate(float rate) {

        if (tts != null && ready) {
            tts.setSpeechRate(rate);
        }
    }

    // Dừng đọc
    public synchronized void stop() {

        if (tts != null) {
            tts.stop();
        }

        speakingNow = false;
        currentPriority = PRIORITY_NORMAL;
        activeUtteranceId = null;
    }

    // Giải phóng tài nguyên
    public synchronized void close() {

        ready = false;
        pendingText = null;
        pendingPriority = PRIORITY_NORMAL;

        speakingNow = false;
        currentPriority = PRIORITY_NORMAL;
        activeUtteranceId = null;

        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }

        // Nếu đang sử dụng Singleton thì giải phóng instance
        synchronized (SpeechService.class) {
            if (instance == this) {
                instance = null;
            }
        }
    }
}
