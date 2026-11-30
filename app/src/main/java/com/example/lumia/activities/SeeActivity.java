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

    private CameraService cameraService;
    private SpeechService speechService;

    private ActivityResultLauncher<String> requestPermission;

    private String recognizedText = "";
    private String latestResult = "";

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

        cameraService = new CameraService(this);
        speechService = SpeechService.getInstance(this);

        findViewById(R.id.btnCloseCamera)
                .setOnClickListener(view -> finish());

        findViewById(R.id.btnCapture).setOnClickListener(view ->
                readAloud(
                        latestResult,
                        "Chưa có kết quả để đọc."
                )
        );

        findViewById(R.id.btnReadText).setOnClickListener(view ->
                readAloud(
                        recognizedText,
                        "Chưa tìm thấy văn bản để đọc."
                )
        );

        findViewById(R.id.btnRepeatRecognition)
                .setOnClickListener(view -> {
                    if (!speechService.repeatLast()) {
                        showMessage("Chưa có nội dung để nghe lại.");
                    }
                });

        requestPermission = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        startCamera();
                    } else {
                        showMessage(
                                "Cần cấp quyền camera để nhận diện."
                        );
                        finish();
                    }
                }
        );

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            requestPermission.launch(Manifest.permission.CAMERA);
        }
    }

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

    private void startCamera() {
        tvDetectionResult.setText("Đang khởi động camera…");

        cameraService.startCamera(
                this,
                previewView,
                new CameraService.OnDetectionResultsListener() {

                    @Override
                    public void onDetectionResults(
                            List<String> labels,
                            List<String> objects,
                            String text
                    ) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            recognizedText = text == null
                                    ? ""
                                    : text.trim();

                            StringBuilder result = new StringBuilder();
                            StringBuilder reading = new StringBuilder();

                            appendSection(
                                    result,
                                    reading,
                                    "Xung quanh bạn",
                                    labels,
                                    "Chưa nhận diện được khung cảnh."
                            );

                            result.append("\n");

                            appendSection(
                                    result,
                                    reading,
                                    "Vật thể",
                                    objects,
                                    "Chưa phát hiện được vật thể."
                            );

                            result.append("\nVăn bản\n");

                            if (recognizedText.isEmpty()) {
                                result.append(
                                        "Chưa tìm thấy văn bản."
                                );
                            } else {
                                result.append(recognizedText);

                                reading.append("Văn bản. ")
                                        .append(recognizedText);
                            }

                            latestResult = reading.toString().trim();

                            tvDetectionResult.setText(
                                    result.toString()
                            );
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
                                    "Chưa thể nhận diện. "
                                            + "Hãy kiểm tra quyền camera "
                                            + "và thử mở lại màn hình."
                            );
                        });
                    }
                }
        );
    }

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
                if (item != null && !item.trim().isEmpty()) {
                    if (!hasItems) {
                        reading.append(heading).append(". ");
                    }

                    display.append("• ")
                            .append(item)
                            .append("\n");

                    reading.append(item).append(". ");

                    hasItems = true;
                }
            }
        }

        if (!hasItems) {
            display.append(emptyMessage).append("\n");
        }
    }

    private void readAloud(String text, String emptyMessage) {
        if (text == null || text.trim().isEmpty()) {
            showMessage(emptyMessage);
        } else if (!speechService.speak(text)) {
            showMessage(
                    "Chưa phát được giọng đọc. "
                            + "Hãy kiểm tra cài đặt giọng nói."
            );
        }
    }

    private void showMessage(String message) {
        Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
        ).show();
    }

    @Override
    protected void onDestroy() {
        if (cameraService != null) {
            cameraService.release();
            cameraService = null;
        }

        if (speechService != null) {
            speechService.close();
            speechService = null;
        }

        super.onDestroy();
    }
}