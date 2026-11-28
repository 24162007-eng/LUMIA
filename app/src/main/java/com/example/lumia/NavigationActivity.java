package com.example.lumia;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;

import com.example.lumia.services.SpeechService;

import java.util.ArrayList;
import java.util.Locale;

public class NavigationActivity extends FeatureActivity {

    private static final long LOCATION_TIMEOUT_MS = 20000;

    private final Handler handler =
            new Handler(Looper.getMainLooper());

    private TextView locationStatus;
    private TextView locationDetails;
    private Button currentLocationButton;

    private LocationManager locationManager;
    private SpeechService speechService;
    private CancellationSignal locationRequest;

    private String lastLocationText = "";

    private final ActivityResultLauncher<String[]> locationPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> {
                        if (hasLocationPermission()) {
                            fetchCurrentLocation();
                        } else {
                            showLocationError(
                                    R.string.gps_permission_denied
                            );
                        }
                    }
            );

    private final ActivityResultLauncher<Intent> destinationVoiceLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() != RESULT_OK) {
                            return;
                        }

                        Intent data = result.getData();

                        ArrayList<String> matches = data == null
                                ? null
                                : data.getStringArrayListExtra(
                                RecognizerIntent.EXTRA_RESULTS
                        );

                        if (matches == null
                                || matches.isEmpty()
                                || matches.get(0) == null
                                || matches.get(0).trim().isEmpty()) {
                            Toast.makeText(
                                    this,
                                    R.string.go_voice_no_result,
                                    Toast.LENGTH_SHORT
                            ).show();
                            return;
                        }

                        EditText destinationInput = findViewById(
                                R.id.destinationInput
                        );

                        destinationInput.setText(
                                matches.get(0).trim()
                        );
                    }
            );

    private final Runnable locationTimeout = () -> {
        if (locationRequest != null) {
            cancelLocationRequest();
            showLocationError(R.string.gps_error);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showFeature(R.layout.activity_navigation);

        locationStatus = findViewById(
                R.id.tvLocationStatus
        );

        locationDetails = findViewById(
                R.id.tvLocationDetails
        );

        currentLocationButton = findViewById(
                R.id.btnCurrentLocation
        );

        locationManager = (LocationManager) getSystemService(
                LOCATION_SERVICE
        );

        speechService = SpeechService.getInstance(this);

        findViewById(R.id.btnDestinationVoice).setOnClickListener(
                view -> requestDestinationVoice()
        );

        currentLocationButton.setOnClickListener(
                view -> requestCurrentLocation()
        );

        Button repeatButton = findViewById(
                R.id.btnRepeatDirections
        );

        repeatButton.setText(R.string.see_repeat);

        repeatButton.setOnClickListener(view -> {
            if (lastLocationText.isEmpty()) {
                speechService.speak(
                        getString(R.string.go_location_idle)
                );
            } else {
                speechService.stop();
                speechService.speak(lastLocationText);
            }
        });

        Button stopButton = findViewById(
                R.id.btnStopNavigation
        );

        stopButton.setText(R.string.alert_stop);

        stopButton.setOnClickListener(view -> {
            cancelLocationRequest();
            speechService.stop();
            locationStatus.setText(R.string.alert_stop);
        });
    }

    private void requestDestinationVoice() {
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

        speechService.stop();

        try {
            destinationVoiceLauncher.launch(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(
                    this,
                    R.string.go_voice_unavailable,
                    Toast.LENGTH_LONG
            ).show();
        }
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

    private void requestCurrentLocation() {
        if (hasLocationPermission()) {
            fetchCurrentLocation();
        } else {
            locationPermissionLauncher.launch(
                    new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    }
            );
        }
    }

    private void fetchCurrentLocation() {
        cancelLocationRequest();

        if (!hasLocationPermission()) {
            showLocationError(
                    R.string.gps_permission_denied
            );
            return;
        }

        if (locationManager == null) {
            showLocationError(R.string.gps_error);
            return;
        }

        try {
            String provider;

            boolean fineLocationGranted = hasPermission(
                    Manifest.permission.ACCESS_FINE_LOCATION
            );

            if (fineLocationGranted
                    && locationManager.isProviderEnabled(
                    LocationManager.GPS_PROVIDER
            )) {
                provider = LocationManager.GPS_PROVIDER;
            } else if (locationManager.isProviderEnabled(
                    LocationManager.NETWORK_PROVIDER
            )) {
                provider = LocationManager.NETWORK_PROVIDER;
            } else {
                showLocationError(R.string.gps_error);
                return;
            }

            lastLocationText = "";

            locationStatus.setText(
                    R.string.gps_fetching
            );

            locationDetails.setText(
                    R.string.go_location_coordinates_empty
            );

            currentLocationButton.setEnabled(false);

            CancellationSignal request =
                    new CancellationSignal();

            locationRequest = request;

            handler.postDelayed(
                    locationTimeout,
                    LOCATION_TIMEOUT_MS
            );

            LocationManagerCompat.getCurrentLocation(
                    locationManager,
                    provider,
                    request,
                    ContextCompat.getMainExecutor(this),
                    location -> {
                        // Bỏ kết quả của yêu cầu đã bị hủy.
                        if (locationRequest != request) {
                            return;
                        }

                        cancelLocationRequest();

                        if (location == null) {
                            showLocationError(
                                    R.string.gps_error
                            );
                        } else {
                            showLocation(location);
                        }
                    }
            );

        } catch (SecurityException e) {
            cancelLocationRequest();

            showLocationError(
                    R.string.gps_permission_denied
            );

        } catch (IllegalArgumentException e) {
            cancelLocationRequest();
            showLocationError(R.string.gps_error);
        }
    }

    private void showLocation(Location location) {
        String latitude = String.format(
                Locale.getDefault(),
                "%.6f",
                location.getLatitude()
        );

        String longitude = String.format(
                Locale.getDefault(),
                "%.6f",
                location.getLongitude()
        );

        lastLocationText = getString(
                R.string.report_detail_coordinates,
                latitude,
                longitude
        );

        locationStatus.setText(
                R.string.gps_success
        );

        locationDetails.setText(
                lastLocationText
        );

        speechService.speak(lastLocationText);
    }

    private void showLocationError(int messageId) {
        lastLocationText = "";

        locationStatus.setText(messageId);

        locationDetails.setText(
                R.string.go_location_coordinates_empty
        );

        speechService.speak(
                getString(messageId)
        );
    }

    private void cancelLocationRequest() {
        handler.removeCallbacks(locationTimeout);

        if (locationRequest != null) {
            CancellationSignal request = locationRequest;
            locationRequest = null;
            request.cancel();
        }

        if (currentLocationButton != null) {
            currentLocationButton.setEnabled(true);
        }
    }

    @Override
    protected void onStop() {
        if (locationRequest != null) {
            cancelLocationRequest();

            locationStatus.setText(
                    R.string.go_location_idle
            );
        }

        super.onStop();
    }

    @Override
    protected void onDestroy() {
        cancelLocationRequest();

        if (speechService != null) {
            speechService.close();
            speechService = null;
        }

        super.onDestroy();
    }
}