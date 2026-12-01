
package com.example.lumia.activities;

import android.Manifest;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.Lifecycle;

import com.example.lumia.R;
import com.example.lumia.services.CameraService;
import com.example.lumia.services.SpeechService;

import java.util.List;

public class SeeActivity extends AppCompatActivity {

    private PreviewView previewView;
    private TextView tvDetectionResult;
    private TextView tvBenchmarkInfo;

    private CameraService cameraService;
    private SpeechService speechService;

    private ActivityResultLauncher<String> requestPermission;

    private String recognizedText = "";
    private String latestResult = "";
    private String lastSpokenSummary = "";

    private boolean automaticSpeech = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        WindowCompat.enableEdgeToEdge(getWindow());

        WindowCompat.getInsetsController(
                getWindow(),
                getWindow().getDecorView()
        ).setAppearanceLightStatusBars(false);

        setContentView(R.layout.activity_see);
        applySafeInsets();

        previewView = findViewById(R.id.cameraPreview);
        tvDetectionResult = findViewById(R.id.tvDetectionResult);
        tvBenchmarkInfo = findViewById(R.id.tvBenchmarkInfo);

        cameraService = new CameraService(this);
        speechService = SpeechService.getInstance(this);

        // Nút đóng màn hình SEE
        findViewById(R.id.btnCloseCamera)
                .setOnClickListener(view -> finish());

        // Nút đọc kết quả nhận diện tổng hợp
        findViewById(R.id.btnCapture)
                .setOnClickListener(view ->
                        readAloud(
                                latestResult,
                                "Chưa có kết quả để đọc."
                        )
                );

        // Nút đọc văn bản OCR
        findViewById(R.id.btnReadText)
                .setOnClickListener(view ->
                        readAloud(
                                recognizedText,
                                getString(R.string.see_no_text)
                        )
                );

        // Nút nghe lại
        findViewById(R.id.btnRepeatRecognition)
                .setOnClickListener(view -> {
                    automaticSpeech = false;

                    if (!speechService.repeatLast()) {
                        showMessage(
                                getString(R.string.see_no_speech_history)
                        );
                    }
                });

        // Nút dừng đọc
        findViewById(R.id.btnStopSpeech)
                .setOnClickListener(view -> {
                    automaticSpeech = false;

                    if (speechService != null) {
                        speechService.stop();
                    }
                });

        // Xử lý yêu cầu quyền camera
        requestPermission = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        startCamera();
                    } else {
                        showMessage(
                                getString(
                                        R.string.see_camera_permission_required
                                )
                        );
                        finish();
                    }
                }
        );

        checkCameraPermission();
    }

    // Kiểm tra quyền camera
    private void checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED) {

            startCamera();

        } else {
            requestPermission.launch(
                    Manifest.permission.CAMERA
            );
        }
    }

    // Xử lý vùng hiển thị an toàn trên màn hình
    private void applySafeInsets() {
        View toolbar = findViewById(R.id.featureToolbar);

        int initialTop = toolbar.getPaddingTop();
        int initialHeight = toolbar.getMinimumHeight();

        ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(R.id.featureRoot),
                (view, insets) -> {

                    Insets safe = insets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                                    | WindowInsetsCompat.Type.displayCutout()
                    );

                    view.setPadding(
                            safe.left,
                            0,
                            safe.right,
                            safe.bottom
                    );

                    toolbar.setPadding(
                            toolbar.getPaddingLeft(),
                            initialTop + safe.top,
                            toolbar.getPaddingRight(),
                            toolbar.getPaddingBottom()
                    );

                    toolbar.setMinimumHeight(
                            initialHeight + safe.top
                    );

                    return insets;
                }
        );

        ViewCompat.requestApplyInsets(
                findViewById(R.id.featureRoot)
        );
    }

    // Kiểm tra Activity còn hoạt động hay không
    private boolean screenActive() {
        return !isFinishing()
                && !isDestroyed()
                && getLifecycle().getCurrentState()
                .isAtLeast(Lifecycle.State.STARTED);
    }

    // Kiểm tra TalkBack có đang bật hay không
    private boolean touchExplorationEnabled() {
        AccessibilityManager manager =
                (AccessibilityManager) getSystemService(
                        ACCESSIBILITY_SERVICE
                );

        return manager != null
                && manager.isTouchExplorationEnabled();
    }

    // Khởi động camera và các mô hình AI
    private void startCamera() {
        tvDetectionResult.setText(
                getString(R.string.see_starting)
        );

        cameraService.startCamera(
                this,
                previewView,
                new CameraService.OnDetectionResultsListener() {

                    @Override
                    public void onDetectionResults(
                            List<String> labels,
                            List<String> objects,
                            String text,
                            long inferenceTimeMs
                    ) {
                        runOnUiThread(() -> {
                            if (!screenActive()) {
                                return;
                            }

                            boolean debug =
                                    (getApplicationInfo().flags
                                            & ApplicationInfo.FLAG_DEBUGGABLE)
                                            != 0;

                            tvBenchmarkInfo.setVisibility(
                                    debug ? View.VISIBLE : View.GONE
                            );

                            if (debug) {
                                tvBenchmarkInfo.setText(
                                        getString(
                                                R.string.benchmark_fmt,
                                                inferenceTimeMs
                                        )
                                );
                            }

                            recognizedText = text == null
                                    ? ""
                                    : text.trim();

                            StringBuilder display = new StringBuilder();
                            StringBuilder spokenSummary =
                                    new StringBuilder();

                            // IMAGE LABELING
                            appendSection(
                                    display,
                                    spokenSummary,
                                    "Xung quanh bạn",
                                    labels,
                                    "Chưa nhận diện được khung cảnh."
                            );

                            display.append("\n");

                            // OBJECT DETECTION
                            appendSection(
                                    display,
                                    spokenSummary,
                                    "Vật thể",
                                    objects,
                                    "Chưa phát hiện được vật thể."
                            );

                            display.append("\nVăn bản (OCR)\n");

                            // TEXT RECOGNITION
                            if (recognizedText.isEmpty()) {
                                display.append(
                                        getString(R.string.see_no_text)
                                ).append("\n");
                            } else {
                                display.append(recognizedText)
                                        .append("\n");

                                if (spokenSummary.length() > 0) {
                                    spokenSummary.append(
                                            ". Có văn bản: "
                                    ).append(recognizedText);
                                } else {
                                    spokenSummary.append(
                                            "Văn bản: "
                                    ).append(recognizedText);
                                }
                            }

                            // Hiển thị kết quả
                            tvDetectionResult.setText(
                                    display.toString()
                            );

                            // Lưu kết quả dùng cho nút Capture
                            latestResult =
                                    spokenSummary.toString().trim();

                            // TTS tự đọc kết quả mới,
                            // tránh đọc lại cùng nội dung
                            String toSpeak = latestResult;

                            if (automaticSpeech
                                    && !touchExplorationEnabled()
                                    && !toSpeak.isEmpty()
                                    && !toSpeak.equals(lastSpokenSummary)
                                    && !speechService.isSpeaking()) {

                                if (speechService.speak(toSpeak)) {
                                    lastSpokenSummary = toSpeak;
                                }
                            }
                        });
                    }

                    @Override
                    public void onError(String error) {
                        runOnUiThread(() -> {
                            if (!screenActive()) {
                                return;
                            }

                            latestResult = "";
                            recognizedText = "";

                            tvBenchmarkInfo.setVisibility(View.GONE);

                            tvDetectionResult.setText(
                                    error == null
                                            ? getString(
                                                    R.string.see_camera_error
                                            )
                                            : error
                            );
                        });
                    }
                }
        );
    }

    // Thêm từng phần kết quả vào giao diện và nội dung đọc
    private void appendSection(
            StringBuilder display,
            StringBuilder spokenSummary,
            String heading,
            List<String> items,
            String emptyMessage
    ) {
        display.append(heading).append("\n");

        boolean found = false;

        if (items != null) {
            for (String item : items) {
                if (item != null && !item.trim().isEmpty()) {

                    display.append("• ")
                            .append(item)
                            .append("\n");

                    // Loại bỏ confidence nếu có
                    String cleanItem =
                            item.split("\\|")[0].trim();

                    if (!cleanItem.isEmpty()) {
                        if (spokenSummary.length() > 0) {
                            spokenSummary.append(". ");
                        }

                        spokenSummary.append(cleanItem);
                    }

                    found = true;
                }
            }
        }

        if (!found) {
            display.append(emptyMessage)
                    .append("\n");
        }
    }

    // Lấy nhãn đầu tiên
    private String firstLabel(List<String> items) {
        if (items != null) {
            for (String item : items) {
                if (item != null && !item.trim().isEmpty()) {
                    String label = item.split("\\|", 2)[0].trim();

                    label = label.replaceFirst(
                            "\\s+-\\s+\\d+(?:[.,]\\d+)?%\\s*$",
                            ""
                    ).trim();

                    if (!label.isEmpty()) {
                        return label;
                    }
                }
            }
        }

        return "";
    }

    // Đọc nội dung bằng TTS
    private void readAloud(
            String text,
            String emptyMessage
    ) {
        automaticSpeech = false;

        if (text == null || text.trim().isEmpty()) {
            showMessage(emptyMessage);
        } else {
            speechService.stop();

            if (!speechService.speak(text)) {
                showMessage(
                        getString(R.string.see_tts_error)
                );
            }
        }
    }

    // Hiển thị thông báo
    private void showMessage(String message) {
        Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
        ).show();
    }

    @Override
    protected void onStop() {
        if (speechService != null) {
            speechService.stop();
        }

        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (cameraService != null) {
            cameraService.release();
            cameraService = null;
        }

        if (speechService != null) {
            speechService.stop();
            speechService = null;
        }

        super.onDestroy();
    }
}
