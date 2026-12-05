
package com.example.lumia;

import android.Manifest;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import com.example.lumia.services.LocationService;
import com.example.lumia.services.NavigationService;
import com.example.lumia.services.SpeechService;
import com.example.lumia.services.VoiceCommandService;

import java.util.Locale;

public class NavigationActivity extends FeatureActivity {

    private final Handler handler = new Handler(Looper.getMainLooper());

    private EditText destinationInput;
    private TextView locationStatus;
    private TextView locationDetails;
    private TextView directions;

    private View locationButton;

    private SpeechService speech;
    private VoiceCommandService voice;
    private LocationService location;
    private NavigationService navigation;

    private Location lastLocation;

    private boolean active = false;
    private boolean tracking = false;
    private boolean navigating = false;
    private boolean loading = false;
    private boolean recording = false;
    private boolean pendingRoute = false;

    private int requestId = 0;
    private int offRouteCount = 0;

    private long lastReroute = 0;

    private String lastInstruction = "";

    private final ActivityResultLauncher<String[]> locationPermission =
            registerForActivityResult(
                    new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> {
                        if (hasLocationPermission()) {
                            startLocation();

                            if (pendingRoute
                                    && !hasPermission(
                                    Manifest.permission.ACCESS_FINE_LOCATION)) {

                                pendingRoute = false;

                                showInstruction(
                                        "Hãy cho phép vị trí chính xác để dẫn đường.",
                                        true
                                );
                            }
                        } else {
                            pendingRoute = false;

                            showInstruction(
                                    getString(R.string.gps_permission_denied),
                                    true
                            );
                        }
                    }
            );

    private final ActivityResultLauncher<String> audioPermission =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) {
                            listenDestination();
                        } else {
                            showInstruction(
                                    "Cần quyền micro. Bạn vẫn có thể nhập điểm đến bằng bàn phím.",
                                    true
                            );
                        }
                    }
            );

    private final Runnable gpsTimeout = () -> {
        pendingRoute = false;
        stopLocation();

        locationStatus.setText("Chưa lấy được vị trí");

        showInstruction(
                "Chưa có tín hiệu GPS mới. Hãy bật định vị và thử ở nơi thoáng.",
                true
        );
    };

    private final Runnable voiceTimeout = () -> {
        if (recording) {
            voice.cancel();
            recording = false;
            updateButtons();

            showInstruction(
                    "Mình chưa nghe rõ, bạn bấm micro để thử lại nhé.",
                    true
            );
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        showFeature(R.layout.activity_navigation);

        destinationInput = findViewById(R.id.destinationInput);
        locationStatus = findViewById(R.id.tvLocationStatus);
        locationDetails = findViewById(R.id.tvLocationDetails);
        directions = findViewById(R.id.tvRouteInstruction);

        locationButton = findViewById(R.id.btnCurrentLocation);

        speech = SpeechService.getInstance(this);
        voice = new VoiceCommandService(this, heard -> { });
        navigation = new NavigationService();
        location = new LocationService(this, this::onLocation);

        locationButton.setOnClickListener(view -> {
            speech.stop();

            if (hasLocationPermission()) {
                startLocation();
            } else {
                requestLocationPermission();
            }
        });

        findViewById(R.id.btnDestinationVoice)
                .setOnClickListener(view -> {
                    if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
                        listenDestination();
                    } else {
                        audioPermission.launch(
                                Manifest.permission.RECORD_AUDIO
                        );
                    }
                });

        findViewById(R.id.btnRepeatDirections)
                .setOnClickListener(view -> {
                    speech.stop();

                    speech.speak(
                            lastInstruction.isEmpty()
                                    ? "Chưa có chỉ dẫn. Hãy nhập điểm đến rồi thử tìm đường."
                                    : lastInstruction
                    );
                });

        findViewById(R.id.btnStopNavigation)
                .setOnClickListener(view -> {
                    cancelNavigation();

                    locationStatus.setText(
                            "Đã dừng cập nhật vị trí"
                    );

                    directions.setText("Đã dừng dẫn đường.");
                    lastInstruction = "";
                });

        destinationInput.setOnEditorActionListener(
                (textView, actionId, event) -> {

                    boolean enterPressed =
                            event != null
                                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                                    && event.getAction() == KeyEvent.ACTION_DOWN;

                    if (enterPressed) {
                        String destination =
                                destinationInput.getText()
                                        .toString()
                                        .trim();

                        if (!destination.isEmpty()) {
                            startRoute();
                        }

                        return true;
                    }

                    return false;
                }
        );
    }

    private boolean hasPermission(String permission) {
        return ContextCompat.checkSelfPermission(
                this,
                permission
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasLocationPermission() {
        return hasPermission(
                Manifest.permission.ACCESS_FINE_LOCATION
        ) || hasPermission(
                Manifest.permission.ACCESS_COARSE_LOCATION
        );
    }

    private void requestLocationPermission() {
        locationPermission.launch(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
        });
    }

    private void startLocation() {
        if (!active || tracking) {
            return;
        }

        if (!hasLocationPermission()) {
            requestLocationPermission();
            return;
        }

        try {
            tracking = true;

            locationButton.setEnabled(false);
            locationStatus.setText(R.string.gps_fetching);

            handler.removeCallbacks(gpsTimeout);
            handler.postDelayed(gpsTimeout, 20000);

            location.start();

        } catch (RuntimeException error) {
            pendingRoute = false;
            stopLocation();

            Log.w("Nav", "Không lấy được vị trí", error);

            showInstruction(
                    "Chưa lấy được GPS. Hãy kiểm tra quyền vị trí.",
                    true
            );
        }
    }

    private void onLocation(Location value) {
        if (!active || !tracking || value == null) {
            return;
        }

        long ageMs = (
                SystemClock.elapsedRealtimeNanos()
                        - value.getElapsedRealtimeNanos()
        ) / 1000000;

        if (ageMs > 30000) {
            return;
        }

        if (value.hasAccuracy() && value.getAccuracy() > 50f) {
            return;   // bỏ điểm sai số lớn, tránh đọc hướng sai khi GPS yếu
        }

        lastLocation = new Location(value);

        handler.removeCallbacks(gpsTimeout);

        locationButton.setEnabled(true);

        locationStatus.setText(
                "Đã nhận vị trí hiện tại"
        );

        locationDetails.setText(
                String.format(
                        Locale.getDefault(),
                        "Vĩ độ: %.6f\nKinh độ: %.6f",
                        value.getLatitude(),
                        value.getLongitude()
                )
        );

        if (pendingRoute) {
            pendingRoute = false;
            startRoute();
            return;
        }

        if (!navigating || loading || recording) {
            return;
        }

        String instruction = navigation.checkProgress(value);

        if (instruction != null) {
            showInstruction(instruction, true);
        }

        if (navigation.isFinished()) {
            navigating = false;
            locationStatus.setText("Bạn đã đến nơi");
            return;
        }

        if (navigation.isOffRoute(value)) {
            offRouteCount++;

            if (offRouteCount >= 3
                    && SystemClock.elapsedRealtime() - lastReroute > 15000) {

                offRouteCount = 0;
                lastReroute = SystemClock.elapsedRealtime();
                loading = true;

                updateButtons();

                showInstruction(
                        "Bạn đi lệch đường, đang tìm đường mới.",
                        true
                );

                navigation.reroute(
                        new Location(value),
                        routeCallback(++requestId, true)
                );
            }

        } else {
            offRouteCount = 0;
        }
    }

    private void listenDestination() {
        if (!active || recording || loading) {
            return;
        }

        recording = true;
        updateButtons();

        directions.setText("Đang nghe điểm đến…");

        handler.postDelayed(voiceTimeout, 15000);

        voice.listenForText(
                new VoiceCommandService.TextCallback() {

                    @Override
                    public void onText(String text) {
                        handler.removeCallbacks(voiceTimeout);

                        recording = false;
                        updateButtons();

                        if (!active) {
                            return;
                        }

                        destinationInput.setText(text);
                        startRoute();
                    }

                    @Override
                    public void onFail() {
                        handler.removeCallbacks(voiceTimeout);

                        recording = false;
                        updateButtons();

                        if (active) {
                            showInstruction(
                                    "Mình chưa nghe rõ, bạn bấm micro để thử lại nhé.",
                                    true
                            );
                        }
                    }
                }
        );
    }

    private void startRoute() {
        if (!active || loading || recording) {
            return;
        }

        String query = destinationInput.getText()
                .toString()
                .trim();

        if (query.isEmpty()) {
            destinationInput.setError(
                    "Hãy nhập hoặc nói điểm đến."
            );

            destinationInput.requestFocus();
            return;
        }

        if (BuildConfig.ORS_API_KEY.trim().isEmpty()) {
            Log.w("Nav", "Chưa cấu hình ORS_API_KEY");

            showInstruction(
                    "Chưa cấu hình dịch vụ dẫn đường.",
                    true
            );

            return;
        }

        if (!hasPermission(
                Manifest.permission.ACCESS_FINE_LOCATION
        )) {
            pendingRoute = true;
            requestLocationPermission();
            return;
        }

        if (lastLocation == null
                || (SystemClock.elapsedRealtimeNanos()
                - lastLocation.getElapsedRealtimeNanos()) / 1000000 > 30000) {

            pendingRoute = true;

            showInstruction(
                    "Đang chờ vị trí GPS để tìm đường…",
                    true
            );

            startLocation();
            return;
        }

        startLocation();

        if (!tracking) {
            return;
        }

        pendingRoute = false;
        navigating = false;
        loading = true;
        offRouteCount = 0;

        updateButtons();

        showInstruction(
                "Đang tìm đường đến " + query + "…",
                true
        );

        navigation.startTo(
                query,
                new Location(lastLocation),
                routeCallback(++requestId, false)
        );
    }

    private NavigationService.Callback routeCallback(
            int id,
            boolean reroute
    ) {
        return new NavigationService.Callback() {

            @Override
            public void onRoute(String label, String firstSay) {
                if (!active || id != requestId) {
                    return;
                }

                loading = false;
                navigating = true;

                lastReroute = SystemClock.elapsedRealtime();

                updateButtons();

                showInstruction(
                        (reroute
                                ? "Đã có đường mới. "
                                : "Đi đến " + label + ". ")
                                + firstSay,
                        true
                );
            }

            @Override
            public void onError(String message) {
                if (!active || id != requestId) {
                    return;
                }

                loading = false;
                navigating = false;

                updateButtons();

                Log.w(
                        "Nav",
                        "Không tìm được đường: " + message
                );

                showInstruction(
                        "Không tìm được đường. Hãy kiểm tra mạng và điểm đến rồi thử lại.",
                        true
                );
            }
        };
    }

    private void showInstruction(String text, boolean read) {
        if (directions != null) {
            directions.setText(text);
        }

        lastInstruction = text;

        if (read && active && speech != null) {
            speech.speak(text);
        }
    }

    private void updateButtons() {
        if (destinationInput != null) {
            destinationInput.setEnabled(
                    !loading && !recording
            );
        }

        View voiceButton = findViewById(
                R.id.btnDestinationVoice
        );

        if (voiceButton != null) {
            voiceButton.setEnabled(
                    !loading && !recording
            );
        }
    }

    private void stopLocation() {
        handler.removeCallbacks(gpsTimeout);

        tracking = false;

        if (location != null) {
            location.stop();
        }

        if (locationButton != null) {
            locationButton.setEnabled(true);
        }
    }

    private void cancelNavigation() {
        requestId++;

        pendingRoute = false;
        navigating = false;
        loading = false;
        recording = false;

        handler.removeCallbacksAndMessages(null);

        if (voice != null) {
            voice.cancel();
        }

        if (speech != null) {
            speech.stop();
        }

        stopLocation();
        updateButtons();
    }

    @Override
    protected void onStart() {
        super.onStart();

        active = true;

        if (hasLocationPermission()) {
            startLocation();
        } else {
            requestLocationPermission();
        }
    }

    @Override
    protected void onStop() {
        boolean wasRunning =
                navigating || loading || recording || pendingRoute;

        active = false;

        cancelNavigation();

        if (wasRunning && directions != null) {
            directions.setText(
                    "Đã tạm dừng. Bấm lấy vị trí và tìm đường để tiếp tục."
            );

            lastInstruction = "";
        }

        super.onStop();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);

        if (location != null) {
            location.stop();
        }

        if (navigation != null) {
            navigation.close();
        }

        if (voice != null) {
            voice.destroy();
        }

        if (speech != null) {
            speech.close();
        }

        super.onDestroy();
    }
}
