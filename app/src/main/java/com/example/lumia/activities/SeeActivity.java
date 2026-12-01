package com.example.lumia.activities;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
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
        findViewById(R.id.btnCapture).setOnClickListener(view ->
                readAloud(
                        latestResult,
                        "Chưa có kết quả để đọc."
                )
        );

        // Nút đọc văn bản OCR
        findViewById(R.id.btnReadText).setOnClickListener(view ->
                readAloud(
                        recognizedText,
                        getString(R.string.see_no_text)
                )
        );

        // Nút nghe lại
        findViewById(R.id.btnRepeatRecognition)
                .setOnClickListener(view -> {
                    if (!speechService.repeatLast()) {
                        showMessage(
                                getString(R.string.see_no_speech_history)
                        );
                    }
                });

        // Nút dừng đọc
        findViewById(R.id.btnStopSpeech)
                .setOnClickListener(view -> {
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
                        Toast.makeText(
                                this,
                                getString(
                                        R.string.see_camera_permission_required
                                ),
                                Toast.LENGTH_LONG
                        ).show();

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
                            String recognizedTextResult,
                            long inferenceTimeMs
                    ) {
                        runOnUiThread(() -> {

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            // Hiển thị thời gian xử lý AI
                            if (tvBenchmarkInfo != null) {
                                tvBenchmarkInfo.setText(
                                        getString(
                                                R.string.benchmark_fmt,
                                                inferenceTimeMs
                                        )
                                );

                                tvBenchmarkInfo.setVisibility(
                                        View.VISIBLE
                                );
                            }

                            // Lưu OCR mới nhất
                            recognizedText =
                                    recognizedTextResult == null
                                            ? ""
                                            : recognizedTextResult.trim();

                            StringBuilder result =
                                    new StringBuilder();

                            StringBuilder spokenSummary =
                                    new StringBuilder();

                            // IMAGE LABELING
                            result.append("XUNG QUANH BẠN\n");

                            appendSection(
                                    result,
                                    spokenSummary,
                                    "Xung quanh bạn",
                                    labels,
                                    "Chưa nhận diện được khung cảnh."
                            );

                            result.append("\n");

                            // OBJECT DETECTION
                            appendSection(
                                    result,
                                    spokenSummary,
                                    "Vật thể",
                                    objects,
                                    "Chưa phát hiện được vật thể."
                            );

                            result.append("\nVĂN BẢN (OCR)\n");

                            // TEXT RECOGNITION
                            if (recognizedText.isEmpty()) {

                                result.append(
                                        getString(R.string.see_no_text)
                                ).append("\n");

                            } else {

                                result.append(recognizedText)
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
                                    result.toString()
                            );

                            // Lưu kết quả dùng cho nút Capture
                            latestResult =
                                    spokenSummary.toString().trim();

                            // TTS tự đọc kết quả mới,
                            // tránh đọc lại cùng nội dung
                            String toSpeak =
                                    latestResult;

                            if (!toSpeak.isEmpty()
                                    && !toSpeak.equals(
                                            lastSpokenSummary
                                    )) {

                                lastSpokenSummary = toSpeak;
                                speechService.speak(toSpeak);
                            }
                        });
                    }

                    @Override
                    public void onError(String error) {
                        runOnUiThread(() -> {

                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            latestResult = "";
                            recognizedText = "";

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
            StringBuilder reading,
            String heading,
            List<String> items,
            String emptyMessage
    ) {
        display.append(heading).append("\n");

        boolean hasItems = false;

        if (items != null) {
            for (String item : items) {

                if (item != null
                        && !item.trim().isEmpty()) {

                    display.append("• ")
                            .append(item)
                            .append("\n");

                    // Loại bỏ phần confidence nếu có
                    String cleanItem =
                            item.split("\\|")[0].trim();

                    if (!hasItems) {
                        reading.append(heading)
                                .append(". ");
                    }

                    reading.append(cleanItem)
                            .append(". ");

                    hasItems = true;
                }
            }
        }

        if (!hasItems) {
            display.append(emptyMessage)
                    .append("\n");
        }
    }

    // Đọc nội dung bằng TTS
    private void readAloud(
            String text,
            String emptyMessage
    ) {
        if (text == null || text.trim().isEmpty()) {

            showMessage(emptyMessage);

        } else if (!speechService.speak(text)) {

            showMessage(
                    "Chưa phát được giọng đọc. "
                            + "Hãy kiểm tra cài đặt giọng nói."
            );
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
        super.onStop();

        if (speechService != null) {
            speechService.stop();
        }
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