
package com.example.lumia.services;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;

import androidx.core.content.ContextCompat;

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

    private long sessionId = 0;
    private boolean listening = false;
    private boolean closed = false;

    public VoiceCommandService(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.speech = SpeechService.getInstance(context);
        this.callback = callback;
    }

    // Bắt đầu nghe lệnh giọng nói
    public void startListening() {
        beginListening(null);
    }

    // Nhận câu nói nguyên văn, dùng cho nhập điểm đến
    public void listenForText(TextCallback callback) {
        if (callback != null) {
            beginListening(callback);
        }
    }

    // Bắt đầu một phiên nhận diện giọng nói
    private void beginListening(TextCallback destinationCallback) {
        if (closed) {
            if (destinationCallback != null) {
                destinationCallback.onFail();
            }
            return;
        }

        cancel();
        textCallback = destinationCallback;

        // Kiểm tra quyền microphone
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
        ) != PackageManager.PERMISSION_GRANTED) {
            fail("Cần cấp quyền micro để sử dụng giọng nói.");
            return;
        }

        // Kiểm tra thiết bị có hỗ trợ nhận diện giọng nói
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            fail("Thiết bị chưa có dịch vụ nhận diện giọng nói.");
            return;
        }

        speech.stop();
        long requestId = ++sessionId;

        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);

            recognizer.setRecognitionListener(
                    createListener(requestId)
            );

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

            listening = true;
            recognizer.startListening(intent);

        } catch (RuntimeException error) {
            Log.e(
                    "VoiceCmd",
                    "Không mở được nhận diện giọng nói",
                    error
            );

            releaseRecognizer();
            fail("Chưa mở được micro. Bạn thử lại nhé.");
        }
    }

    // Hủy phiên nghe hiện tại
    public void cancel() {
        sessionId++;
        listening = false;
        textCallback = null;
        releaseRecognizer();
    }

    // Giải phóng SpeechRecognizer
    private void releaseRecognizer() {
        if (recognizer != null) {
            SpeechRecognizer previous = recognizer;
            recognizer = null;

            try {
                previous.cancel();
            } finally {
                previous.destroy();
            }
        }
    }

    // Giải phóng dịch vụ khi không còn sử dụng
    public void destroy() {
        if (!closed) {
            closed = true;
            cancel();
        }
    }

    // Xử lý lỗi nhận diện
    private void fail(String message) {
        listening = false;

        TextCallback target = textCallback;
        textCallback = null;

        if (target != null) {
            target.onFail();
        } else {
            speech.speak(message);
        }
    }

    // Chuyển tiếng Việt có dấu thành không dấu
    private static String normalize(String input) {
        String value = Normalizer.normalize(
                input.toLowerCase(Locale.forLanguageTag("vi-VN")),
                Normalizer.Form.NFD
        );

        return value
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd');
    }

    // Kiểm tra câu có chứa từ khóa hay không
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

        // Dừng giọng đọc
        } else if (has(text, " dung ", "dung lai", " im ", "im lang")) {
            speech.stop();

        // Đọc văn bản OCR
        } else if (has(text, "doc giup", "doc chu", "doc van ban")) {
            open(SeeActivity.class, "ocr");

        // Nhận diện vật thể / nhìn xung quanh
        } else if (has(text, "nhin giup", "nhin", "camera", "xung quanh")) {
            open(SeeActivity.class, "detect");

        // Cộng đồng / báo cáo
        } else if (has(text, "cong dong", "bao cao")) {
            open(CommunityActivity.class, null);

        // Cảnh báo vật cản
        } else if (has(text, "canh bao", "vat can")) {
            open(AlertActivity.class, null);

        // Dẫn đường
        } else if (has(text, "dan duong", "chi duong")) {
            open(NavigationActivity.class, null);

        // Cài đặt
        } else if (has(text, "cai dat")) {
            open(SettingsActivity.class, null);

        } else {
            return false;
        }

        return true;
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

        } catch (RuntimeException error) {
            Log.e(
                    "VoiceCmd",
                    "Không mở được màn hình",
                    error
            );

            speech.speak("Chức năng này chưa sẵn sàng.");
        }
    }

    // Tạo listener nhận diện giọng nói
    private RecognitionListener createListener(long requestId) {
        return new RecognitionListener() {

            // Kiểm tra phiên nghe còn hợp lệ
            private boolean isCurrent() {
                return !closed
                        && listening
                        && requestId == sessionId;
            }

            @Override
            public void onResults(Bundle results) {
                if (!isCurrent()) {
                    return;
                }

                listening = false;

                ArrayList<String> matches = results == null
                        ? null
                        : results.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                        );

                String first = "";

                if (matches != null) {
                    for (String match : matches) {
                        if (match != null && !match.trim().isEmpty()) {
                            first = match.trim();
                            break;
                        }
                    }
                }

                // Chế độ nhập điểm đến: trả nguyên câu nói
                TextCallback target = textCallback;
                textCallback = null;

                if (target != null) {
                    if (first.isEmpty()) {
                        target.onFail();
                    } else {
                        target.onText(first);
                    }
                    return;
                }

                // Không nhận được nội dung
                if (first.isEmpty()) {
                    speech.speak(
                            "Mình chưa nghe rõ, bạn nói lại nhé."
                    );
                    return;
                }

                // Thử các kết quả nhận diện để tìm câu lệnh phù hợp
                for (String match : matches) {
                    if (match != null
                            && !match.trim().isEmpty()
                            && handle(match.trim())) {
                        return;
                    }
                }

                // Không hiểu câu lệnh
                if (callback != null) {
                    callback.onUnknown(first);
                }
            }

            @Override
            public void onError(int error) {
                if (!isCurrent()) {
                    return;
                }

                Log.w(
                        "VoiceCmd",
                        "SpeechRecognizer error = " + error
                );

                if (error == SpeechRecognizer.ERROR_NO_MATCH
                        || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {

                    fail("Mình chưa nghe rõ, bạn nói lại nhé.");

                } else if (error == SpeechRecognizer.ERROR_NETWORK
                        || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {

                    fail(
                            "Chưa kết nối được dịch vụ giọng nói. "
                                    + "Hãy kiểm tra mạng."
                    );

                } else {
                    fail("Chưa nhận được giọng nói. Bạn thử lại nhé.");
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
}
