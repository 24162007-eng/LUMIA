package com.example.lumia.services;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.os.Looper;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

public class LocationService {
    public interface Listener { void onLocation(Location loc); }

    private final FusedLocationProviderClient client;
    private final LocationCallback callback;

    public LocationService(Context ctx, Listener listener) {
        client = LocationServices.getFusedLocationProviderClient(ctx);
        callback = new LocationCallback() {
            @Override public void onLocationResult(LocationResult r) {
                Location l = r.getLastLocation();
                if (l != null) listener.onLocation(l);
            }
        };
    }

    // Gọi sau khi đã được cấp quyền ACCESS_FINE_LOCATION
    @SuppressLint("MissingPermission")
    public void start() {
        LocationRequest req = new LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY, 2000).build();
        client.requestLocationUpdates(req, callback, Looper.getMainLooper());
    }

    public void stop() { client.removeLocationUpdates(callback); }
}