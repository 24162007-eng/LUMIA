
package com.example.lumia.services;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;

import com.example.lumia.AlertActivity;
import com.example.lumia.CommunityActivity;
import com.example.lumia.NavigationActivity;
import com.example.lumia.SettingsActivity;
import com.example.lumia.activities.SeeActivity;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;

public class VoiceCommandService {

    public interface Callback {
        void onUnknown(String heard);
    }

    public interface TextCallback {
        void onText(String text);
        void onFail();
    }

    private final Context context;
    private final SpeechService speech;
    private final Callback callback;

    private SpeechRecognizer recognizer;
    private TextCallback textCallback;

    public VoiceCommandService(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.speech = SpeechService.getInstance(context);
        this.callback = callback;
    }

    // Bắt đầu nhận diện giọng nói
    public void startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            speech.speak("Thiết bị không hỗ trợ nhận diện giọng nói");

            if (textCallback != null) {
                TextCallback cb = textCallback;
                textCallback = null;
                cb.onFail();
            }
            return;
        }

        speech.stop();

        // Hủy recognizer cũ trước khi tạo mới
        releaseRecognizer();

        recognizer = SpeechRecognizer.createSpeechRecognizer(context);
        recognizer.setRecognitionListener(listener);

        Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                "vi-VN"
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_MAX_RESULTS,
                5
        );

        recognizer.startListening(intent);
    }

    // Nghe một câu nguyên văn, dùng cho nhập tên địa điểm
    public void listenForText(TextCallback cb) {
        textCallback = cb;
        startListening();
    }

    // Giải phóng SpeechRecognizer
    private void releaseRecognizer() {
        if (recognizer != null) {
            recognizer.cancel();
            recognizer.destroy();
            recognizer = null;
        }
    }

    public void destroy() {
        textCallback = null;
        releaseRecognizer();
    }

    // Chuyển tiếng Việt có dấu thành không dấu
    private static String normalize(String input) {
        String normalized = Normalizer.normalize(
                input.toLowerCase(Locale.forLanguageTag("vi-VN")),
                Normalizer.Form.NFD
        );

        return normalized
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd');
    }

    private static boolean has(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    // Xử lý câu lệnh người dùng
    private boolean handle(String heard) {
        String text = " " + normalize(heard) + " ";

        // Đọc lại
        if (has(text, "doc lai", "lap lai")) {
            speech.repeatLast();
            return true;
        }

        // Dừng giọng đọc
        if (has(text, " dung ", "dung lai", " im ", "im lang")) {
            speech.stop();
            return true;
        }

        // Đọc văn bản (OCR)
        if (has(text, "doc giup", "doc chu", "doc van ban")) {
            open(SeeActivity.class, "ocr");
            return true;
        }

        // Nhận diện vật thể / nhìn xung quanh
        if (has(text, "nhin giup", "nhin", "camera", "xung quanh")) {
            open(SeeActivity.class, "detect");
            return true;
        }

        // Cảnh báo vật cản
        if (has(text, "canh bao", "vat can")) {
            open(AlertActivity.class, null);
            return true;
        }

        // Dẫn đường
        if (has(text, "dan duong", "chi duong")) {
            open(NavigationActivity.class, null);
            return true;
        }

        // Cộng đồng / báo cáo
        if (has(text, "cong dong", "bao cao")) {
            open(CommunityActivity.class, null);
            return true;
        }

        // Cài đặt
        if (has(text, "cai dat")) {
            open(SettingsActivity.class, null);
            return true;
        }

        return false;
    }

    // Mở Activity
    private void open(Class<?> activityClass, String mode) {
        try {
            speech.speak("Đang mở");

            Intent intent = new Intent(context, activityClass);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            if (mode != null) {
                intent.putExtra("see_mode", mode);
            }

            context.startActivity(intent);

        } catch (Exception e) {
            Log.e("VoiceCmd", "Không mở được Activity", e);
            speech.speak("Chức năng này chưa sẵn sàng");
        }
    }

    private final RecognitionListener listener =
            new RecognitionListener() {

        @Override
        public void onResults(Bundle results) {
            ArrayList<String> list = results.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION
            );

            // Chế độ nghe nguyên văn, ví dụ tên địa điểm
            if (textCallback != null) {
                TextCallback cb = textCallback;
                textCallback = null;

                if (list == null || list.isEmpty()) {
                    cb.onFail();
                } else {
                    cb.onText(list.get(0));
                }
                return;
            }

            if (list == null || list.isEmpty()) {
                speech.speak("Mình chưa nghe rõ, bạn nói lại nhé");
                return;
            }

            // Thử các kết quả nhận diện
            for (String result : list) {
                if (handle(result)) {
                    return;
                }
            }

            if (callback != null) {
                callback.onUnknown(list.get(0));
            }
        }

        @Override
        public void onError(int error) {
            Log.e("VoiceCmd", "SpeechRecognizer error = " + error);

            if (textCallback != null) {
                TextCallback cb = textCallback;
                textCallback = null;
                cb.onFail();
                return;
            }

            if (error == SpeechRecognizer.ERROR_NO_MATCH
                    || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                speech.speak("Mình chưa nghe rõ, bạn nói lại nhé");
            } else {
                speech.speak("Lỗi nhận diện giọng nói");
            }
        }

        @Override
        public void onReadyForSpeech(Bundle params) {}

        @Override
        public void onBeginningOfSpeech() {}

        @Override
        public void onRmsChanged(float rmsdB) {}

        @Override
        public void onBufferReceived(byte[] buffer) {}

        @Override
        public void onEndOfSpeech() {}

        @Override
        public void onPartialResults(Bundle partialResults) {}

        @Override
        public void onEvent(int eventType, Bundle params) {}
    };
}
