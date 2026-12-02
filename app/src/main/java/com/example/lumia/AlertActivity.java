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

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

    private static final String ZONE_LEFT = "LEFT";
    private static final String ZONE_CENTER = "CENTER";
    private static final String ZONE_RIGHT = "RIGHT";

    // Số khung hình liên tiếp cùng một vật + vùng mới được coi là ổn định
    private static final int STABLE_FRAMES = 2;

    // Mỗi (vật + vùng) chỉ cảnh báo lại sau khoảng thời gian này
    private static final long ALERT_COOLDOWN_MS = 4000;

    // Bỏ qua vật thể quá nhỏ (dưới 4% diện tích khung hình)
    private static final float MIN_AREA_RATIO = 0.04f;

    private final Map<String, Long> lastAlertTimeByKey = new HashMap<>();

    private String pendingKey = "";
    private int stableCount = 0;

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

        tvCameraStatus.setText(
                getString(R.string.alert_camera_stopped)
        );
    }

    private void checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED) {

            startAlert();

        } else {
            cameraPermissionLauncher.launch(
                    Manifest.permission.CAMERA
            );
        }
    }

    private void setSafeState() {
        if (alertResultCard != null) {
            alertResultCard.setBackgroundResource(
                    R.drawable.bg_alert_safe
            );
        }

        if (tvAlertResult != null) {
            tvAlertResult.setTextColor(
                    Color.parseColor("#123B36")
            );

            tvAlertResult.setText(
                    getString(R.string.alert_path_clear)
            );
        }
    }

    private void setDangerState() {
        if (alertResultCard != null) {
            alertResultCard.setBackgroundResource(
                    R.drawable.bg_alert_danger
            );
        }

        if (tvAlertResult != null) {
            tvAlertResult.setTextColor(Color.WHITE);
        }
    }

    private void triggerVibration() {

        if (!getSharedPreferences(
                "lumia_settings",
                MODE_PRIVATE
        ).getBoolean("vibration", true)) {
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
        resetTracking();

        tvCameraStatus.setText(
                getString(R.string.alert_camera_started)
        );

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

                                tvAlertBenchmark.setVisibility(
                                        View.VISIBLE
                                );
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

    private void resetTracking() {
        pendingKey = "";
        stableCount = 0;
        lastAlertTimeByKey.clear();
    }

    private void processObjects(List<AlertObjectInfo> objects) {

        AlertObjectInfo selected = pickMainObject(objects);

        if (selected == null) {

            pendingKey = "";
            stableCount = 0;

            tvCameraStatus.setText(
                    getString(R.string.alert_camera_started)
            );

            setSafeState();
            return;
        }

        String zone = getZone(selected);
        String objectName = toVietnameseName(selected.getLabel());
        String key = zone + "|" + objectName;

        tvCameraStatus.setText(
                getString(
                        R.string.alert_detected_fmt,
                        objectName,
                        getZoneName(zone)
                )
        );

        // Phải thấy cùng một vật ở cùng một vùng qua nhiều khung hình liên tiếp
        if (key.equals(pendingKey)) {
            stableCount++;
        } else {
            pendingKey = key;
            stableCount = 1;
        }

        if (stableCount < STABLE_FRAMES) {
            return;
        }

        // Cooldown riêng cho từng (vật + vùng)
        long now = System.currentTimeMillis();
        Long last = lastAlertTimeByKey.get(key);

        if (last != null && now - last < ALERT_COOLDOWN_MS) {
            return;
        }

        if (issueAlert(zone, objectName)) {
            lastAlertTimeByKey.put(key, now);
        }
    }

    // Chọn vật thể lớn nhất trong số các vật thể đủ lớn
    private AlertObjectInfo pickMainObject(List<AlertObjectInfo> objects) {

        if (objects == null) {
            return null;
        }

        AlertObjectInfo best = null;
        long bestArea = 0;

        for (AlertObjectInfo object : objects) {

            if (object == null) {
                continue;
            }

            Rect box = object.getBoundingBox();

            int frameW = object.getImageWidth();
            int frameH = object.getImageHeight();

            if (box.width() <= 0 || box.height() <= 0
                    || frameW <= 0 || frameH <= 0) {
                continue;
            }

            long area = (long) box.width() * box.height();
            float ratio = (float) area / ((long) frameW * frameH);

            if (ratio < MIN_AREA_RATIO) {
                continue;
            }

            if (area > bestArea) {
                best = object;
                bestArea = area;
            }
        }

        return best;
    }

    // Chia chiều ngang khung hình làm 3 phần theo tâm của bounding box
    private String getZone(AlertObjectInfo object) {

        float ratio = (float) object.getBoundingBox().centerX()
                / object.getImageWidth();

        if (ratio < 1f / 3f) {
            return ZONE_LEFT;
        }

        if (ratio > 2f / 3f) {
            return ZONE_RIGHT;
        }

        return ZONE_CENTER;
    }

    private String getZoneName(String zone) {

        switch (zone) {
            case ZONE_LEFT:
                return getString(R.string.alert_left);
            case ZONE_RIGHT:
                return getString(R.string.alert_right);
            default:
                return getString(R.string.alert_center);
        }
    }

    // Dịch nhãn COCO (tiếng Anh) sang tiếng Việt
    private String toVietnameseName(String label) {

        if (label == null) {
            return "vật cản";
        }

        switch (label.trim().toLowerCase(Locale.ROOT)) {
            case "person":
                return "người";
            case "bicycle":
                return "xe đạp";
            case "motorcycle":
                return "xe máy";
            case "car":
                return "ô tô";
            case "bus":
                return "xe buýt";
            case "truck":
                return "xe tải";
            case "boat":
                return "thuyền";
            case "traffic light":
                return "đèn giao thông";
            case "fire hydrant":
                return "trụ cứu hỏa";
            case "stop sign":
                return "biển báo";
            case "parking meter":
                return "cột đỗ xe";
            case "bench":
                return "ghế dài";
            case "chair":
                return "ghế";
            case "couch":
                return "ghế sofa";
            case "bed":
                return "giường";
            case "dining table":
                return "bàn";
            case "potted plant":
                return "chậu cây";
            case "toilet":
                return "bồn cầu";
            case "tv":
                return "tivi";
            case "laptop":
                return "máy tính";
            case "refrigerator":
                return "tủ lạnh";
            case "sink":
                return "bồn rửa";
            case "suitcase":
                return "vali";
            case "backpack":
                return "ba lô";
            case "umbrella":
                return "cái ô";
            case "bottle":
                return "chai";
            case "dog":
                return "con chó";
            case "cat":
                return "con mèo";
            case "horse":
                return "con ngựa";
            case "cow":
                return "con bò";
            default:
                return "vật cản";
        }
    }

    // Trả về true nếu cảnh báo thực sự được phát
    private boolean issueAlert(String zone, String objectName) {

        if (speechService == null) {
            return false;
        }

        int messageRes;

        switch (zone) {
            case ZONE_LEFT:
                messageRes = R.string.alert_left_fmt;
                break;
            case ZONE_RIGHT:
                messageRes = R.string.alert_right_fmt;
                break;
            default:
                messageRes = R.string.alert_center_fmt;
                break;
        }

        String message = getString(messageRes, objectName);

        boolean spoken = speechService.speak(
                message,
                SpeechService.PRIORITY_ALERT
        );

        if (!spoken) {
            return false;
        }

        setDangerState();

        if (tvAlertResult != null) {
            tvAlertResult.setText(message);
        }

        triggerVibration();

        return true;
    }

    private void stopAlert() {

        alertRunning = false;
        resetTracking();

        if (cameraService != null) {
            cameraService.stopCamera();
        }

        if (speechService != null) {
            speechService.stop();
        }

        tvCameraStatus.setText(
                getString(R.string.alert_camera_stopped)
        );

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