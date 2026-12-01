package com.example.lumia;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Spinner;

import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import java.util.Locale;

public class LumiaApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();

        registerActivityLifecycleCallbacks(
                new ActivityLifecycleCallbacks() {

                    @Override
                    public void onActivityStarted(Activity activity) {
                        configure(activity);
                    }

                    @Override
                    public void onActivityCreated(
                            Activity activity,
                            Bundle state
                    ) {
                    }

                    @Override
                    public void onActivityResumed(Activity activity) {
                    }

                    @Override
                    public void onActivityPaused(Activity activity) {
                    }

                    @Override
                    public void onActivityStopped(Activity activity) {
                    }

                    @Override
                    public void onActivitySaveInstanceState(
                            Activity activity,
                            Bundle state
                    ) {
                    }

                    @Override
                    public void onActivityDestroyed(Activity activity) {
                    }
                }
        );
    }

    private void configure(Activity activity) {
        String screen = activity.getClass().getSimpleName();

        switch (screen) {
            case "MainActivity":
                activity.setTitle("LUMIA, Trang chủ");
                break;

            case "SeeActivity":
                activity.setTitle("Nhận diện và đọc văn bản");
                break;

            case "AlertActivity":
                activity.setTitle("Cảnh báo vật cản");
                break;

            case "NavigationActivity":
                activity.setTitle("Dẫn đường đi bộ");
                break;

            case "CommunityActivity":
                activity.setTitle("Báo cáo cộng đồng");
                break;

            case "SettingsActivity":
                activity.setTitle("Cài đặt LUMIA");
                break;
        }

        // Nút điều hướng và nút chỉ có biểu tượng.
        label(activity, R.id.btnFeatureBack, "Quay lại");
        label(activity, R.id.btnCloseCamera, "Quay lại");
        label(activity, R.id.btnSettings, "Mở Cài đặt");
        label(activity, R.id.btnDestinationVoice, "Nói điểm đến");

        // Các thao tác đọc kết quả nhận diện.
        label(
                activity,
                R.id.btnCapture,
                "Đọc kết quả nhận diện hiện tại"
        );

        label(
                activity,
                R.id.btnReadText,
                "Đọc văn bản nhận diện được"
        );

        label(
                activity,
                R.id.btnRepeatRecognition,
                "Nghe lại kết quả vừa đọc"
        );

        label(
                activity,
                R.id.btnStopSpeech,
                "Dừng giọng đọc nhận diện"
        );

        // Các thao tác dẫn đường.
        label(
                activity,
                R.id.btnRepeatDirections,
                "Nghe lại chỉ dẫn đường"
        );

        label(
                activity,
                R.id.btnStopNavigation,
                "Dừng dẫn đường và cập nhật vị trí"
        );

        // EditText dùng hint và labelFor.
        // Không dùng contentDescription thay nội dung đang nhập.
        editable(
                activity,
                R.id.edtLatitude,
                "Vĩ độ, từ âm 90 đến 90"
        );

        editable(
                activity,
                R.id.edtLongitude,
                "Kinh độ, từ âm 180 đến 180"
        );

        editable(activity, R.id.edtDescription, null);
        editable(activity, R.id.destinationInput, null);

        // Đọc cả tên bộ chọn và giá trị đang chọn.
        spinner(
                activity,
                R.id.spinnerObstacleType,
                "Loại vật cản"
        );

        spinner(
                activity,
                R.id.spinnerFilterStatus,
                "Lọc theo trạng thái báo cáo"
        );

        // Bỏ qua hình camera khi vuốt TalkBack.
        // Kết quả nhận diện vẫn là phần văn bản riêng có thể đọc.
        hide(activity, R.id.cameraPreview, true);
        hide(activity, R.id.alertCameraPreview, true);

        // Không đưa số liệu hiệu năng thay đổi liên tục vào thứ tự đọc.
        hide(activity, R.id.tvBenchmarkInfo, false);
        hide(activity, R.id.tvAlertBenchmark, false);

        // Các màn này đã có giọng đọc hoặc nút đọc riêng.
        // Không thêm live region để tránh đọc lặp bằng hai giọng.
        quiet(activity, R.id.tvDetectionResult);
        quiet(activity, R.id.alertResultText);
        quiet(activity, R.id.tvRouteInstruction);
        quiet(activity, R.id.tvLocationDetails);

        View emptyReports = activity.findViewById(
                R.id.tvEmptyReports
        );

        if (emptyReports != null) {
            emptyReports.setAccessibilityLiveRegion(
                    View.ACCESSIBILITY_LIVE_REGION_POLITE
            );
        }

        configureReadingSpeed(activity);
    }

    private void configureReadingSpeed(Activity activity) {
        SeekBar speed = activity.findViewById(
                R.id.seekReadingSpeed
        );

        if (speed == null) return;

        speed.setContentDescription(
                "Tốc độ giọng đọc LUMIA"
        );

        ViewCompat.setAccessibilityDelegate(
                speed,
                new AccessibilityDelegateCompat() {

                    @Override
                    public void onInitializeAccessibilityNodeInfo(
                            View host,
                            AccessibilityNodeInfoCompat info
                    ) {
                        super.onInitializeAccessibilityNodeInfo(
                                host,
                                info
                        );

                        SeekBar bar = (SeekBar) host;

                        float rate = 0.5f
                                + bar.getProgress() / 100f;

                        info.setStateDescription(
                                String.format(
                                        Locale.forLanguageTag("vi-VN"),
                                        "%.2f lần tốc độ bình thường",
                                        rate
                                )
                        );
                    }
                }
        );
    }

    private void label(
            Activity activity,
            int id,
            String text
    ) {
        View view = activity.findViewById(id);

        if (view != null) {
            view.setContentDescription(text);
        }
    }

    private void editable(
            Activity activity,
            int id,
            String hint
    ) {
        EditText field = activity.findViewById(id);

        if (field == null) return;

        field.setContentDescription(null);

        if (hint != null) {
            field.setHint(hint);
        }
    }

    private void spinner(
            Activity activity,
            int id,
            String label
    ) {
        Spinner spinner = activity.findViewById(id);

        if (spinner == null) return;

        ViewCompat.setAccessibilityDelegate(
                spinner,
                new AccessibilityDelegateCompat() {

                    @Override
                    public void onInitializeAccessibilityNodeInfo(
                            View host,
                            AccessibilityNodeInfoCompat info
                    ) {
                        super.onInitializeAccessibilityNodeInfo(
                                host,
                                info
                        );

                        Object selected =
                                ((Spinner) host).getSelectedItem();

                        String value = selected == null
                                ? "Chưa chọn"
                                : selected.toString();

                        info.setContentDescription(
                                label + ", " + value
                        );
                    }
                }
        );
    }

    private void hide(
            Activity activity,
            int id,
            boolean descendants
    ) {
        View view = activity.findViewById(id);

        if (view == null) return;

        view.setImportantForAccessibility(
                descendants
                        ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        : View.IMPORTANT_FOR_ACCESSIBILITY_NO
        );
    }

    private void quiet(
            Activity activity,
            int id
    ) {
        View view = activity.findViewById(id);

        if (view != null) {
            view.setAccessibilityLiveRegion(
                    View.ACCESSIBILITY_LIVE_REGION_NONE
            );
        }
    }
}