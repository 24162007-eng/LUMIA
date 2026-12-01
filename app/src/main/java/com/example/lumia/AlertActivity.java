
package com.example.lumia;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.example.lumia.services.AlertObjectInfo;
import com.example.lumia.services.CameraService;
import com.example.lumia.services.SpeechService;

import java.util.List;

@SuppressLint("UnsafeOptInUsageError")
public class AlertActivity extends FeatureActivity {

    private PreviewView previewView;
    private TextView tvCameraStatus;
    private TextView tvAlertResult;
    private TextView tvAlertBenchmark;
    private View alertResultCard;

    private CameraService cameraService;
    private SpeechService speechService;

    private ActivityResultLauncher<String> cameraPermissionLauncher;

    private boolean alertRunning = false;

    private String pendingZone = "";
    private int stableCount = 0;

    private static final int STABLE_FRAMES = 2;
    private static final long ALERT_COOLDOWN = 3000;
    private static final float CONFIDENCE_THRESHOLD = 0.50f;

    private long lastAlertTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        showFeature(R.layout.activity_alert);

        previewView = findViewById(R.id.alertCameraPreview);
        tvCameraStatus = findViewById(R.id.alert_camera_hint);
        tvAlertResult = findViewById(R.id.alertResultText);
        tvAlertBenchmark = findViewById(R.id.tvAlertBenchmark);
        alertResultCard = findViewById(R.id.alertResultCard);

        cameraService = new CameraService(this);
        speechService = SpeechService.getInstance(this);

        cameraPermissionLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.RequestPermission(),
                        granted -> {
                            if (granted) {
                                startAlert();
                            } else {
                                Toast.makeText(
                                        this,
                                        getString(R.string.alert_camera_permission_required),
                                        Toast.LENGTH_LONG
                                ).show();
                            }
                        }
                );

        findViewById(R.id.btnStartAlert)
                .setOnClickListener(v -> checkCameraPermission());

        findViewById(R.id.btnStopAlert)
                .setOnClickListener(v -> stopAlert());

        setSafeState();
        tvCameraStatus.setText(getString(R.string.alert_camera_stopped));
    }

    private void checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED) {
            startAlert();
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void setSafeState() {
        if (alertResultCard != null) {
            alertResultCard.setBackgroundResource(R.drawable.bg_alert_safe);
        }

        if (tvAlertResult != null) {
            tvAlertResult.setTextColor(Color.parseColor("#123B36"));
            tvAlertResult.setText(getString(R.string.alert_path_clear));
        }
    }

    private void setDangerState() {
        if (alertResultCard != null) {
            alertResultCard.setBackgroundResource(R.drawable.bg_alert_danger);
        }

        if (tvAlertResult != null) {
            tvAlertResult.setTextColor(Color.WHITE);
        }
    }

    private void triggerVibration() {
        if (!getSharedPreferences("lumia_settings", MODE_PRIVATE)
                .getBoolean("vibration", true)) {
            return;
        }

        try {
            Vibrator vibrator = (Vibrator) getSystemService(
                    Context.VIBRATOR_SERVICE
            );

            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                            VibrationEffect.createOneShot(
                                    300,
                                    VibrationEffect.DEFAULT_AMPLITUDE
                            )
                    );
                } else {
                    vibrator.vibrate(300);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void startAlert() {
        if (alertRunning) {
            return;
        }

        alertRunning = true;
        pendingZone = "";
        stableCount = 0;
        lastAlertTime = 0;

        tvCameraStatus.setText(getString(R.string.alert_camera_started));
        setSafeState();

        cameraService.startAlertCamera(
                this,
                previewView,
                new CameraService.OnAlertDetectionListener() {

                    @Override
                    public void onAlertObjectsDetected(
                            List<AlertObjectInfo> objects,
                            long inferenceTimeMs
                    ) {
                        runOnUiThread(() -> {
                            if (!alertRunning) {
                                return;
                            }

                            if (tvAlertBenchmark != null) {
                                tvAlertBenchmark.setText(
                                        getString(
                                                R.string.benchmark_fmt,
                                                inferenceTimeMs
                                        )
                                );
                                tvAlertBenchmark.setVisibility(View.VISIBLE);
                            }

                            processObjects(objects);
                        });
                    }

                    @Override
                    public void onError(String error) {
                        runOnUiThread(() -> {
                            if (alertRunning) {
                                tvCameraStatus.setText(error);
                            }
                        });
                    }
                }
        );
    }

    private void processObjects(List<AlertObjectInfo> objects) {
        if (objects == null || objects.isEmpty()) {
            pendingZone = "";
            stableCount = 0;
            tvCameraStatus.setText(getString(R.string.alert_camera_started));
            setSafeState();
            return;
        }

        // Chọn object có confidence cao nhất trong các object đủ ngưỡng.
        AlertObjectInfo selectedObject = null;

        for (AlertObjectInfo object : objects) {
            if (object == null) {
                continue;
            }

            if (object.getConfidence() >= CONFIDENCE_THRESHOLD) {
                if (selectedObject == null
                        || object.getConfidence() > selectedObject.getConfidence()) {
                    selectedObject = object;
                }
            }
        }

        if (selectedObject == null) {
            pendingZone = "";
            stableCount = 0;
            tvCameraStatus.setText(getString(R.string.alert_camera_started));
            setSafeState();
            return;
        }

        Rect box = selectedObject.getBoundingBox();

        if (box == null) {
            return;
        }

        int frameWidth = previewView.getWidth();

        if (frameWidth <= 0) {
            return;
        }

        float centerX = (box.left + box.right) / 2f;
        String zone;

        if (centerX < frameWidth / 3f) {
            zone = "LEFT";
        } else if (centerX < frameWidth * 2f / 3f) {
            zone = "CENTER";
        } else {
            zone = "RIGHT";
        }

        if (zone.equals(pendingZone)) {
            stableCount++;
        } else {
            pendingZone = zone;
            stableCount = 1;
        }

        String objectName = selectedObject.getLabel();

        if (objectName == null || objectName.trim().isEmpty()) {
            objectName = "vật cản";
        }

        tvCameraStatus.setText("Phát hiện: " + objectName);

        if (stableCount < STABLE_FRAMES) {
            return;
        }

        long currentTime = System.currentTimeMillis();

        if (currentTime - lastAlertTime < ALERT_COOLDOWN) {
            return;
        }

        issueAlert(zone, objectName);
        lastAlertTime = currentTime;
    }

    private void issueAlert(String zone, String objectName) {
        String message;
        setDangerState();

        switch (zone) {
            case "LEFT":
                message = getString(R.string.alert_left_fmt, objectName);
                break;

            case "CENTER":
                message = getString(R.string.alert_center_fmt, objectName);

                // Ngắt câu đọc cũ nếu vật cản ở phía trước
                if (speechService != null) {
                    speechService.stop();
                }

                triggerVibration();
                break;

            case "RIGHT":
                message = getString(R.string.alert_right_fmt, objectName);
                break;

            default:
                return;
        }

        tvAlertResult.setText(message);

        if (speechService != null) {
            speechService.speak(message, SpeechService.PRIORITY_ALERT);
        }
    }

    private void stopAlert() {
        alertRunning = false;
        pendingZone = "";
        stableCount = 0;

        if (cameraService != null) {
            cameraService.stopCamera();
        }

        if (speechService != null) {
            speechService.stop();
        }

        tvCameraStatus.setText(getString(R.string.alert_camera_stopped));
        setSafeState();
    }

    @Override
    protected void onStop() {
        super.onStop();

        if (alertRunning) {
            stopAlert();
        }
    }

    @Override
    protected void onDestroy() {
        alertRunning = false;

        if (cameraService != null) {
            cameraService.release();
            cameraService = null;
        }

        if (speechService != null) {
            speechService.stop();
            speechService.close();
            speechService = null;
        }

        super.onDestroy();
    }
}
