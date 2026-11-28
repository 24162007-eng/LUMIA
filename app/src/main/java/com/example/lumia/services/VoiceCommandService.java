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

    private final Context context;
    private final SpeechService speech;
    private final Callback callback;

    private SpeechRecognizer recognizer;

    public VoiceCommandService(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.speech = SpeechService.getInstance(context);
        this.callback = callback;
    }

    // Gọi trên luồng chính sau khi đã có quyền microphone.
    public void startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            speech.speak("Thiết bị không hỗ trợ nhận diện giọng nói");
            return;
        }

        speech.stop();

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(listener);
        }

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

    public void destroy() {
        if (recognizer != null) {
            recognizer.cancel();
            recognizer.destroy();
            recognizer = null;
        }

        speech.close();
    }

    // Chuyển tiếng Việt có dấu thành không dấu.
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

    private boolean handle(String heard) {
        String text = " " + normalize(heard) + " ";

        // Kiểm tra lệnh đọc lại trước lệnh mở OCR.
        if (has(text, "doc lai", "lap lai")) {
            speech.repeatLast();
            return true;
        }

        if (has(text, " dung ", " im ", "im lang")) {
            speech.stop();
            return true;
        }

        if (has(text, "doc giup", "doc van ban")) {
            open(SeeActivity.class);
            return true;
        }

        if (has(text, "nhin", "camera", "xung quanh")) {
            open(SeeActivity.class);
            return true;
        }

        // Kiểm tra báo cáo trước từ khóa vật cản.
        if (has(text, "cong dong", "bao cao")) {
            open(CommunityActivity.class);
            return true;
        }

        if (has(text, "canh bao", "vat can")) {
            open(AlertActivity.class);
            return true;
        }

        if (has(text, "dan duong", "chi duong")) {
            open(NavigationActivity.class);
            return true;
        }

        if (has(text, "cai dat")) {
            open(SettingsActivity.class);
            return true;
        }

        return false;
    }

    private void open(Class<?> activityClass) {
        try {

            Intent intent = new Intent(context, activityClass);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            context.startActivity(intent);
        } catch (Exception e) {
            speech.speak("Chức năng này chưa sẵn sàng");
        }
    }

    private final RecognitionListener listener =
            new RecognitionListener() {

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> list =
                            results.getStringArrayList(
                                    SpeechRecognizer.RESULTS_RECOGNITION
                            );

                    if (list == null || list.isEmpty()) {
                        speech.speak(
                                "Mình chưa nghe rõ, bạn nói lại nhé"
                        );
                        return;
                    }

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
                    Log.e(
                            "VoiceCmd",
                            "SpeechRecognizer error = " + error
                    );

                    if (error == SpeechRecognizer.ERROR_NO_MATCH
                            || error
                            == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        speech.speak(
                                "Mình chưa nghe rõ, bạn nói lại nhé"
                        );
                    }
                }

                @Override
                public void onReadyForSpeech(Bundle params) {
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rmsdB) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            };
}