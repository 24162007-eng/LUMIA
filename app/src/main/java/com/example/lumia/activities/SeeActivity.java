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

    // Lưu văn bản OCR mới nhất
    private String recognizedText = "";
    private String lastSpokenSummary = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_see);

        // Ánh xạ giao diện
        previewView = findViewById(R.id.cameraPreview);
        tvDetectionResult = findViewById(R.id.tvDetectionResult);
        tvBenchmarkInfo = findViewById(R.id.tvBenchmarkInfo);

        // Khởi tạo các service
        cameraService = new CameraService(this);
        speechService = SpeechService.getInstance(this);

        // Nút đọc văn bản OCR
        findViewById(R.id.btnReadText).setOnClickListener(v -> {
            if (recognizedText == null || recognizedText.trim().isEmpty()) {
                Toast.makeText(
                        this,
                        getString(R.string.see_no_text),
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            boolean success = speechService.speak(recognizedText);
            if (!success) {
                Toast.makeText(
                        this,
                        getString(R.string.see_tts_error),
                        Toast.LENGTH_SHORT
                ).show();
            }
        });

        // Nút nghe lại nội dung đã đọc
        findViewById(R.id.btnRepeatRecognition).setOnClickListener(v -> {
            boolean success = speechService.repeatLast();
            if (!success) {
                Toast.makeText(
                        this,
                        getString(R.string.see_no_speech_history),
                        Toast.LENGTH_SHORT
                ).show();
            }
        });

        // Nút dừng đọc
        findViewById(R.id.btnStopSpeech).setOnClickListener(v -> {
            if (speechService != null) {
                speechService.stop();
            }
        });

        // Xử lý yêu cầu quyền camera
        requestPermission = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isGranted -> {
                    if (isGranted) {
                        startCamera();
                    } else {
                        Toast.makeText(
                                this,
                                getString(R.string.see_camera_permission_required),
                                Toast.LENGTH_LONG
                        ).show();
                        finish();
                    }
                }
        );

        // Nút đóng camera
        findViewById(R.id.btnCloseCamera).setOnClickListener(v -> finish());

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
            requestPermission.launch(Manifest.permission.CAMERA);
        }
    }

    // Khởi động camera và các mô hình AI
    private void startCamera() {
        tvDetectionResult.setText(getString(R.string.see_starting));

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
                            // Cập nhật Benchmark Info
                            if (tvBenchmarkInfo != null) {
                                tvBenchmarkInfo.setText(getString(R.string.benchmark_fmt, inferenceTimeMs));
                                tvBenchmarkInfo.setVisibility(View.VISIBLE);
                            }

                            // Lưu kết quả OCR mới nhất
                            recognizedText = recognizedTextResult == null ? "" : recognizedTextResult.trim();

                            StringBuilder result = new StringBuilder();
                            StringBuilder spokenSummary = new StringBuilder();

                            // IMAGE LABELING & OBJECTS
                            result.append("NHẬN DIỆN VẬT THỂ\n");
                            if ((labels == null || labels.isEmpty()) && (objects == null || objects.isEmpty())) {
                                result.append(getString(R.string.see_no_result)).append("\n");
                            } else {
                                if (objects != null && !objects.isEmpty()) {
                                    for (String obj : objects) {
                                        result.append("• ").append(obj).append("\n");
                                        // Rút gọn nhãn đọc
                                        String cleanObj = obj.split("\\|")[0].trim();
                                        if (spokenSummary.length() == 0) {
                                            spokenSummary.append(cleanObj);
                                        }
                                    }
                                } else if (labels != null) {
                                    for (String label : labels) {
                                        result.append("• ").append(label).append("\n");
                                        String cleanLabel = label.split("-")[0].trim();
                                        if (spokenSummary.length() == 0) {
                                            spokenSummary.append(cleanLabel);
                                        }
                                    }
                                }
                            }

                            // TEXT RECOGNITION (OCR)
                            result.append("\nVĂN BẢN (OCR)\n");
                            if (recognizedText.isEmpty()) {
                                result.append(getString(R.string.see_no_text)).append("\n");
                            } else {
                                result.append(recognizedText).append("\n");
                                if (spokenSummary.length() > 0) {
                                    spokenSummary.append(". Có văn bản: ").append(recognizedText);
                                } else {
                                    spokenSummary.append("Văn bản: ").append(recognizedText);
                                }
                            }

                            tvDetectionResult.setText(result.toString());

                            // Đọc tự động kết quả mới bằng SpeechService
                            String toSpeak = spokenSummary.toString().trim();
                            if (!toSpeak.isEmpty() && !toSpeak.equals(lastSpokenSummary)) {
                                lastSpokenSummary = toSpeak;
                                speechService.speak(toSpeak);
                            }
                        });
                    }

                    @Override
                    public void onError(String error) {
                        runOnUiThread(() -> tvDetectionResult.setText(error));
                    }
                }
        );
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
        super.onDestroy();

        if (cameraService != null) {
            cameraService.release();
            cameraService = null;
        }

        if (speechService != null) {
            speechService.stop();
            speechService = null;
        }
    }
}
