package com.example.lumia;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.gms.location.CurrentLocationRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

public final class CampusLocationPanel
        implements DefaultLifecycleObserver {

    private final AppCompatActivity activity;
    private final Spinner start;
    private final Supplier<Set<String>> eligible;
    private final CampusPointStore store;
    private final TextView status;

    private final Handler main =
            new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<String[]> permissions;

    private CancellationTokenSource cancellation;
    private Runnable timeout;

    private int generation;
    private boolean active = true;

    public CampusLocationPanel(
            AppCompatActivity activity,
            LinearLayout body,
            Spinner start,
            Supplier<Set<String>> eligible
    ) {
        this.activity = activity;
        this.start = start;
        this.eligible = eligible;

        store = CampusPointStore.get(activity);

        permissions = activity.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                granted -> {
                    if (!active || activity.isDestroyed()) {
                        return;
                    }

                    if (hasLocation()) {
                        locate();
                    } else {
                        status(
                                "Chưa được cấp quyền vị trí. " +
                                        "Bạn vẫn chọn điểm đầu thủ công được."
                        );
                    }
                }
        );

        activity.getLifecycle().addObserver(this);

        ExtraScreens.button(
                activity,
                body,
                "Lưu tọa độ điểm từ Google Maps"
        ).setOnClickListener(view -> edit());

        ExtraScreens.button(
                activity,
                body,
                "Xem hoặc xóa tọa độ đã lưu"
        ).setOnClickListener(view -> manage());

        ExtraScreens.button(
                activity,
                body,
                "Lấy GPS chọn điểm bắt đầu gần nhất"
        ).setOnClickListener(view -> {
            if (hasLocation()) {
                locate();
            } else {
                permissions.launch(
                        new String[]{
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                        }
                );
            }
        });

        status = ExtraScreens.text(
                activity,
                body,
                "Lưu tọa độ đúng tên điểm trước khi dùng GPS. " +
                        "GPS chỉ gợi ý điểm đầu; không xác nhận đường đi " +
                        "từ vị trí của bạn tới điểm đó hoặc tầng hiện tại."
        );
    }

    private boolean hasLocation() {
        return ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean live(int token) {
        return active
                && !activity.isFinishing()
                && !activity.isDestroyed()
                && token == generation;
    }

    private void status(String text) {
        status.setText(text);
    }

    private List<String> names() {
        List<String> names = new ArrayList<>();

        for (int i = 0; i < start.getCount(); i++) {
            names.add(
                    start.getItemAtPosition(i).toString()
            );
        }

        return names;
    }

    private void edit() {
        List<String> names = names();

        if (names.isEmpty()) {
            status(
                    "Đợi danh sách điểm tải xong rồi thử lại."
            );
            return;
        }

        LinearLayout form =
                new LinearLayout(activity);

        form.setOrientation(
                LinearLayout.VERTICAL
        );

        int pad = ExtraScreens.dp(activity, 16);

        form.setPadding(pad, pad, pad, pad);

        TextView label = ExtraScreens.text(
                activity,
                form,
                "Điểm cần lưu tọa độ"
        );

        Spinner point = new Spinner(activity);

        point.setId(View.generateViewId());
        label.setLabelFor(point.getId());

        point.setMinimumHeight(
                ExtraScreens.dp(activity, 56)
        );

        point.setAdapter(
                new ArrayAdapter<>(
                        activity,
                        android.R.layout.simple_spinner_dropdown_item,
                        names
                )
        );

        point.setSelection(
                Math.max(
                        0,
                        names.indexOf(
                                String.valueOf(
                                        start.getSelectedItem()
                                )
                        )
                )
        );

        form.addView(point);

        ExtraScreens.text(
                activity,
                form,
                "Dán cặp số từ Google Maps: vĩ độ, kinh độ. " +
                        "Ví dụ định dạng: 10.123456, 106.123456. " +
                        "Không dán link rút gọn. " +
                        "Lưu cùng tên sẽ thay tọa độ cũ. " +
                        "Tọa độ không xác minh lối đi."
        );

        EditText input = new EditText(activity);

        input.setHint("Vĩ độ, kinh độ");
        input.setSingleLine(true);

        input.setMinHeight(
                ExtraScreens.dp(activity, 56)
        );

        form.addView(input);

        AlertDialog dialog =
                new AlertDialog.Builder(activity)
                        .setTitle("Lưu tọa độ")
                        .setView(form)
                        .setNegativeButton("Hủy", null)
                        .setPositiveButton("Lưu", null)
                        .create();

        dialog.setOnShowListener(
                shown -> dialog.getButton(
                        AlertDialog.BUTTON_POSITIVE
                ).setOnClickListener(view -> {
                    String name = point
                            .getSelectedItem()
                            .toString();

                    String value = input
                            .getText()
                            .toString();

                    try {
                        CampusPointStore.parse(
                                name,
                                value
                        );
                    } catch (IllegalArgumentException error) {
                        input.setError(
                                error.getMessage()
                        );
                        return;
                    }

                    int token = generation;

                    dialog.getButton(
                            AlertDialog.BUTTON_POSITIVE
                    ).setEnabled(false);

                    store.save(
                            name,
                            value,
                            (ok, error) -> {
                                if (!live(token)
                                        || !dialog.isShowing()) {
                                    return;
                                }

                                dialog.getButton(
                                        AlertDialog.BUTTON_POSITIVE
                                ).setEnabled(true);

                                if (error != null) {
                                    input.setError(
                                            "Chưa lưu được tọa độ. Thử lại."
                                    );
                                    return;
                                }

                                dialog.dismiss();

                                status(
                                        "Đã lưu tọa độ: " + name +
                                                ". Lối nối và lịch sử vẫn được giữ."
                                );
                            }
                    );
                })
        );

        dialog.show();
    }

    private void manage() {
        int token = generation;

        store.all((points, error) -> {
            if (!live(token)) {
                return;
            }

            if (error != null) {
                status("Không đọc được tọa độ.");
                return;
            }

            if (points.isEmpty()) {
                status("Chưa có tọa độ đã lưu.");
                return;
            }

            String[] labels =
                    new String[points.size()];

            for (int i = 0; i < points.size(); i++) {
                CampusPointStore.Point point =
                        points.get(i);

                labels[i] =
                        point.name + "\n" +
                                point.latitude + ", " +
                                point.longitude;
            }

            new AlertDialog.Builder(activity)
                    .setTitle("Tọa độ đã lưu")
                    .setItems(
                            labels,
                            (dialog, index) -> {
                                CampusPointStore.Point point =
                                        points.get(index);

                                new AlertDialog.Builder(activity)
                                        .setTitle(point.name)
                                        .setMessage(
                                                "Xóa tọa độ này? " +
                                                        "Lối nối của điểm vẫn được giữ."
                                        )
                                        .setNegativeButton(
                                                "Hủy",
                                                null
                                        )
                                        .setPositiveButton(
                                                "Xóa",
                                                (confirm, which) ->
                                                        store.delete(
                                                                point.name,
                                                                (ok, failure) -> {
                                                                    if (live(token)) {
                                                                        status(
                                                                                failure == null
                                                                                        ? "Đã xóa tọa độ: " + point.name
                                                                                        : "Chưa xóa được tọa độ."
                                                                        );
                                                                    }
                                                                }
                                                        )
                                        )
                                        .show();
                            }
                    )
                    .setNegativeButton("Đóng", null)
                    .show();
        });
    }

    private void cancel() {
        generation++;

        if (cancellation != null) {
            cancellation.cancel();
        }

        cancellation = null;

        if (timeout != null) {
            main.removeCallbacks(timeout);
        }

        timeout = null;
    }

    private void locate() {
        cancel();

        final int token = generation;

        if (!hasLocation()) {
            status("Chưa có quyền vị trí.");
            return;
        }

        android.location.LocationManager manager =
                (android.location.LocationManager)
                        activity.getSystemService(
                                android.content.Context.LOCATION_SERVICE
                        );

        if (manager == null
                || (!manager.isProviderEnabled("gps")
                && !manager.isProviderEnabled("network"))) {

            status(
                    "Hãy bật Vị trí trên điện thoại " +
                            "rồi bấm lấy GPS lại."
            );

            new AlertDialog.Builder(activity)
                    .setMessage("Mở cài đặt vị trí?")
                    .setNegativeButton("Đóng", null)
                    .setPositiveButton(
                            "Mở",
                            (dialog, which) ->
                                    activity.startActivity(
                                            new Intent(
                                                    Settings.ACTION_LOCATION_SOURCE_SETTINGS
                                            )
                                    )
                    )
                    .show();

            return;
        }

        status(
                "Đang lấy vị trí, tối đa 20 giây. " +
                        "Nên đứng ngoài trời."
        );

        cancellation =
                new CancellationTokenSource();

        timeout = () -> {
            if (!live(token)) {
                return;
            }

            cancel();

            status(
                    "Chưa lấy được GPS. Ra chỗ thoáng và thử lại; " +
                            "có thể chọn điểm đầu thủ công."
            );
        };

        main.postDelayed(timeout, 20000);

        CurrentLocationRequest request =
                new CurrentLocationRequest.Builder()
                        .setPriority(
                                Priority.PRIORITY_HIGH_ACCURACY
                        )
                        .setMaxUpdateAgeMillis(5000)
                        .setDurationMillis(20000)
                        .build();

        try {
            LocationServices
                    .getFusedLocationProviderClient(activity)
                    .getCurrentLocation(
                            request,
                            cancellation.getToken()
                    )
                    .addOnSuccessListener(location -> {
                        if (!live(token)) {
                            return;
                        }

                        main.removeCallbacks(timeout);

                        if (location == null) {
                            status(
                                    "Chưa lấy được GPS. Hãy thử lại."
                            );
                            return;
                        }

                        long age =
                                SystemClock.elapsedRealtimeNanos()
                                        - location.getElapsedRealtimeNanos();

                        if (age < 0
                                || age > 30_000_000_000L
                                || !location.hasAccuracy()
                                || !Float.isFinite(
                                location.getAccuracy()
                        )
                                || location.getAccuracy() > 50) {

                            status(
                                    "GPS còn cũ hoặc sai số trên 50 mét. " +
                                            "Hãy ra chỗ thoáng và thử lại."
                            );
                            return;
                        }

                        choose(location, token);
                    })
                    .addOnFailureListener(error -> {
                        if (!live(token)) {
                            return;
                        }

                        main.removeCallbacks(timeout);

                        status(
                                "Không lấy được GPS. Kiểm tra quyền " +
                                        "và dịch vụ vị trí rồi thử lại."
                        );
                    });
        } catch (SecurityException error) {
            cancel();

            status(
                    "Quyền vị trí đã thay đổi. " +
                            "Bấm lấy GPS và cấp quyền lại."
            );
        }
    }

    private void choose(
            Location fix,
            int token
    ) {
        store.all((points, error) -> {
            if (!live(token)) {
                return;
            }

            if (error != null) {
                status("Không đọc được tọa độ đã lưu.");
                return;
            }

            Set<String> allowed = eligible.get();

            List<CampusPointStore.Point> candidates =
                    new ArrayList<>();

            Map<String, Float> distances =
                    new HashMap<>();

            for (CampusPointStore.Point point : points) {
                if (!allowed.contains(point.name)) {
                    continue;
                }

                float[] distance = new float[1];

                Location.distanceBetween(
                        fix.getLatitude(),
                        fix.getLongitude(),
                        point.latitude,
                        point.longitude,
                        distance
                );

                if (distance[0] <= 150) {
                    candidates.add(point);

                    distances.put(
                            point.name,
                            distance[0]
                    );
                }
            }

            candidates.sort(
                    Comparator.comparingDouble(
                            point -> distances.get(point.name)
                    )
            );

            if (candidates.isEmpty()) {
                status(
                        "Không có điểm đã lưu tọa độ trong 150 mét " +
                                "có lối đi ra phù hợp bộ lọc. " +
                                "Kiểm tra tọa độ, lối nối hoặc chọn thủ công."
                );
                return;
            }

            if (candidates.size() > 5) {
                candidates.subList(
                        5,
                        candidates.size()
                ).clear();
            }

            String[] labels =
                    new String[candidates.size()];

            for (int i = 0; i < labels.length; i++) {
                CampusPointStore.Point point =
                        candidates.get(i);

                labels[i] =
                        point.name + " — khoảng " +
                                Math.round(
                                        distances.get(point.name)
                                ) + " m";
            }

            int[] selected = {0};

            new AlertDialog.Builder(activity)
                    .setTitle(
                            "GPS: xác nhận điểm bắt đầu"
                    )
                    .setSingleChoiceItems(
                            labels,
                            0,
                            (dialog, which) ->
                                    selected[0] = which
                    )
                    .setNegativeButton("Hủy", null)
                    .setPositiveButton(
                            "Dùng điểm này",
                            (dialog, which) -> {
                                if (!live(token)) {
                                    return;
                                }

                                String name =
                                        candidates.get(
                                                selected[0]
                                        ).name;

                                for (int i = 0;
                                     i < start.getCount();
                                     i++) {

                                    if (name.equals(
                                            start.getItemAtPosition(i)
                                                    .toString()
                                    )) {
                                        start.setSelection(i);

                                        status(
                                                "Đã chọn " + name +
                                                        "; cách khoảng " +
                                                        Math.round(
                                                                distances.get(name)
                                                        ) +
                                                        " m theo đường thẳng. " +
                                                        "Sai số GPS ±" +
                                                        Math.round(
                                                                fix.getAccuracy()
                                                        ) +
                                                        " m. Hãy xác nhận đúng tầng " +
                                                        "và lối tiếp cận trước khi " +
                                                        "bấm Tìm tuyến. Đoạn từ GPS " +
                                                        "tới điểm đầu chưa được " +
                                                        "tính vào tuyến."
                                        );

                                        return;
                                    }
                                }

                                status(
                                        "Danh sách điểm đã thay đổi. " +
                                                "Hãy lấy GPS lại."
                                );
                            }
                    )
                    .show();

            status(
                    "GPS sai số ±" +
                            Math.round(fix.getAccuracy()) +
                            " m. Điểm gần nhất được chọn sẵn " +
                            "trong hộp xác nhận; GPS không phân biệt tầng."
            );
        });
    }

    @Override
    public void onStart(LifecycleOwner owner) {
        active = true;
    }

    @Override
    public void onStop(LifecycleOwner owner) {
        active = false;

        cancel();

        status(
                "Có thể bấm lấy GPS để cập nhật vị trí. " +
                        "Các tọa độ đã lưu vẫn còn."
        );
    }
}