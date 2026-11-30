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
                        getString(R.string.see_no_text)
                )
        );

        findViewById(R.id.btnRepeatRecognition)
                .setOnClickListener(view -> {
                    automaticSpeech = false;

                    if (!speechService.repeatLast()) {
                        showMessage(
                                getString(R.string.see_no_speech_history)
                        );
                    }
                });

        findViewById(R.id.btnStopSpeech)
                .setOnClickListener(view -> {
                    automaticSpeech = false;
                    speechService.stop();
                });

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

    private boolean screenActive() {
        return !isFinishing()
                && !isDestroyed()
                && getLifecycle().getCurrentState()
                .isAtLeast(Lifecycle.State.STARTED);
    }

    private boolean touchExplorationEnabled() {
        AccessibilityManager manager =
                (AccessibilityManager) getSystemService(
                        ACCESSIBILITY_SERVICE
                );

        return manager != null
                && manager.isTouchExplorationEnabled();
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

                            appendSection(
                                    display,
                                    "Xung quanh bạn",
                                    labels,
                                    "Chưa nhận diện được khung cảnh."
                            );

                            display.append("\n");

                            appendSection(
                                    display,
                                    "Vật thể",
                                    objects,
                                    "Chưa phát hiện được vật thể."
                            );

                            display.append("\nVăn bản\n")
                                    .append(
                                            recognizedText.isEmpty()
                                                    ? getString(
                                                    R.string.see_no_text
                                            )
                                                    : recognizedText
                                    );

                            tvDetectionResult.setText(
                                    display.toString()
                            );

                            String summary = firstLabel(objects);

                            if (summary.isEmpty()) {
                                summary = firstLabel(labels);
                            }

                            if (!recognizedText.isEmpty()) {
                                summary += (
                                        summary.isEmpty()
                                                ? "Văn bản: "
                                                : ". Có văn bản: "
                                ) + recognizedText;
                            }

                            latestResult = summary.trim();

                            // Không để giọng tự động chen vào TalkBack
                            // hoặc nội dung người dùng chủ động bấm đọc.
                            if (automaticSpeech
                                    && !touchExplorationEnabled()
                                    && !latestResult.isEmpty()
                                    && !latestResult.equals(lastSpokenSummary)
                                    && !speechService.isSpeaking()) {

                                if (speechService.speak(latestResult)) {
                                    lastSpokenSummary = latestResult;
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
                                    R.string.see_camera_error
                            );
                        });
                    }
                }
        );
    }

    private void appendSection(
            StringBuilder display,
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

                    found = true;
                }
            }
        }

        if (!found) {
            display.append(emptyMessage).append("\n");
        }
    }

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

    private void readAloud(String text, String emptyMessage) {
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
            speechService.close();
            speechService = null;
        }

        super.onDestroy();
    }
}