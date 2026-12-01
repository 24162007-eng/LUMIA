
package com.example.lumia;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.example.lumia.services.LocationService;
import com.example.lumia.services.NavigationService;
import com.example.lumia.services.SpeechService;

import java.util.ArrayList;
import java.util.Locale;

public class NavigationActivity extends FeatureActivity {

    private static final int REQ_LOC = 2;

    private SpeechService speech;
    private LocationService location;
    private final NavigationService nav = new NavigationService();

    private TextView locationStatus;
    private TextView locationDetails;
    private EditText destinationInput;
    private Button currentLocationButton;

    private Location lastLocation;
    private boolean navigating = false;
    private boolean locationStarted = false;

    private int offRouteCount = 0;
    private long lastReroute = 0;

    private String lastInstruction = "";

    private final ActivityResultLauncher<Intent> destinationVoiceLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() != RESULT_OK
                                || result.getData() == null) {
                            return;
                        }

                        ArrayList<String> matches =
                                result.getData().getStringArrayListExtra(
                                        RecognizerIntent.EXTRA_RESULTS
                                );

                        if (matches == null || matches.isEmpty()) {
                            Toast.makeText(
                                    this,
                                    R.string.go_voice_no_result,
                                    Toast.LENGTH_SHORT
                            ).show();
                            return;
                        }

                        String destination = matches.get(0).trim();

                        destinationInput.setText(destination);
                        startNavigation(destination);
                    }
            );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        showFeature(R.layout.activity_navigation);

        locationStatus = findViewById(R.id.tvLocationStatus);
        locationDetails = findViewById(R.id.tvLocationDetails);
        destinationInput = findViewById(R.id.destinationInput);
        currentLocationButton = findViewById(R.id.btnCurrentLocation);

        speech = SpeechService.getInstance(this);

        location = new LocationService(this, loc -> {
            lastLocation = loc;

            if (!navigating) {
                return;
            }

            String instruction = nav.checkProgress(loc);

            if (instruction != null) {
                lastInstruction = instruction;
                locationStatus.setText(instruction);
                speech.speak(instruction);
            }

            if (nav.isFinished()) {
                navigating = false;
                locationStatus.setText("Bạn đã đến nơi");
                return;
            }

            if (nav.isOffRoute(loc)) {

                offRouteCount++;

                if (offRouteCount >= 3
                        && System.currentTimeMillis() - lastReroute > 15000) {

                    offRouteCount = 0;
                    lastReroute = System.currentTimeMillis();

                    speech.speak("Bạn đi lệch đường, đang tìm đường mới");

                    nav.reroute(loc, routeCallback(true));
                }

            } else {
                offRouteCount = 0;
            }
        });

        // Nút lấy vị trí hiện tại
        currentLocationButton.setOnClickListener(
                view -> requestLocationPermission()
        );

        // Nút nhập điểm đến bằng giọng nói
        findViewById(R.id.btnDestinationVoice).setOnClickListener(
                view -> requestDestinationVoice()
        );

        // Nút đọc lại
        Button repeatButton = findViewById(R.id.btnRepeatDirections);

        repeatButton.setOnClickListener(view -> {
            if (lastInstruction.isEmpty()) {
                speech.speak("Chưa có hướng dẫn để đọc lại");
            } else {
                speech.stop();
                speech.speak(lastInstruction);
            }
        });

        // Nút dừng
        Button stopButton = findViewById(R.id.btnStopNavigation);

        stopButton.setOnClickListener(view -> {
            navigating = false;
            offRouteCount = 0;

            speech.stop();

            if (locationStarted) {
                location.stop();
                locationStarted = false;
            }

            locationStatus.setText("Đã dừng dẫn đường");
            lastInstruction = "";
        });

        // Nhấn Enter trên bàn phím để tìm điểm đến đã nhập
        destinationInput.setOnEditorActionListener(
                (textView, actionId, event) -> {

                    boolean enterPressed =
                            event != null
                                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                                    && event.getAction() == KeyEvent.ACTION_DOWN;

                    if (enterPressed) {
                        String destination =
                                destinationInput.getText().toString().trim();

                        if (!destination.isEmpty()) {
                            startNavigation(destination);
                        }

                        return true;
                    }

                    return false;
                }
        );

        requestLocationPermission();
    }

    // Kiểm tra và xin quyền GPS
    private void requestLocationPermission() {

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED) {

            startLocationService();

        } else {

            ActivityCompat.requestPermissions(
                    this,
                    new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    },
                    REQ_LOC
            );
        }
    }

    // Bắt đầu cập nhật GPS
    private void startLocationService() {

        if (!locationStarted) {
            location.start();
            locationStarted = true;
        }

        locationStatus.setText("Đang lấy vị trí GPS...");
    }

    // Mở nhận dạng giọng nói để nhập điểm đến
    private void requestDestinationVoice() {

        if (lastLocation == null) {
            speech.speak("Bạn hãy lấy vị trí hiện tại trước");
            requestLocationPermission();
            return;
        }

        Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                "vi-VN"
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                getString(R.string.go_destination)
        );

        try {
            destinationVoiceLauncher.launch(intent);
        } catch (Exception e) {
            speech.speak("Không thể mở nhận dạng giọng nói");
        }
    }

    // Bắt đầu tìm đường đến điểm đến
    private void startNavigation(String destination) {

        if (destination == null || destination.trim().isEmpty()) {
            speech.speak("Bạn chưa nhập điểm đến");
            return;
        }

        if (lastLocation == null) {
            speech.speak("Chưa có tín hiệu GPS");
            requestLocationPermission();
            return;
        }

        navigating = false;
        offRouteCount = 0;
        lastInstruction = "";

        speech.speak("Đang tìm đường đến " + destination);

        nav.startTo(destination, lastLocation, routeCallback(false));
    }

    // Callback nhận kết quả tìm đường
    private NavigationService.Callback routeCallback(boolean reroute) {

        return new NavigationService.Callback() {

            @Override
            public void onRoute(String placeLabel, String firstSay) {

                navigating = true;

                String instruction;

                if (reroute) {
                    instruction = "Đã có đường mới. " + firstSay;
                } else {
                    instruction = "Đi đến " + placeLabel + ". " + firstSay;
                }

                lastInstruction = instruction;
                locationStatus.setText(instruction);
                speech.speak(instruction);
            }

            @Override
            public void onError(String message) {

                navigating = false;

                locationStatus.setText("Không tìm được đường");

                speech.speak(
                        "Không tìm được đường, bạn thử lại nhé"
                );
            }
        };
    }

    // Xử lý kết quả cấp quyền
    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults
    ) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                grantResults
        );

        if (requestCode == REQ_LOC) {

            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {

                startLocationService();

            } else {

                locationStatus.setText(
                        R.string.gps_permission_denied
                );

                speech.speak(
                        getString(R.string.gps_permission_denied)
                );
            }
        }
    }

    @Override
    protected void onStop() {

        navigating = false;

        if (locationStarted) {
            location.stop();
            locationStarted = false;
        }

        super.onStop();
    }

    @Override
    protected void onDestroy() {

        navigating = false;

        if (location != null) {
            location.stop();
        }

        if (speech != null) {
            speech.close();
        }

        super.onDestroy();
    }
}
