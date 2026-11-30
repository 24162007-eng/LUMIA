package com.example.lumia;

import android.Manifest;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.example.lumia.services.LocationService;
import com.example.lumia.services.NavigationService;
import com.example.lumia.services.SpeechService;
import com.example.lumia.services.VoiceCommandService;

public class NavigationActivity extends AppCompatActivity {
    private static final int REQ_LOC = 2, REQ_AUDIO = 3;

    private SpeechService speech;
    private VoiceCommandService voice;
    private LocationService location;
    private final NavigationService nav = new NavigationService();
    private TextView txtStatus;
    private Location last;
    private boolean navigating = false;
    private int offRouteCount = 0;
    private long lastReroute = 0;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_navigation);
        txtStatus = findViewById(R.id.txtStatus);
        speech = SpeechService.getInstance(this);
        voice = new VoiceCommandService(this, heard -> { });

        location = new LocationService(this, loc -> {
            last = loc;
            if (!navigating) return;
            String say = nav.checkProgress(loc);
            if (say != null) { show(say); speech.speak(say); }
            if (nav.isFinished()) { navigating = false; return; }

            if (nav.isOffRoute(loc)) {
                if (++offRouteCount >= 3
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

        findViewById(R.id.btnStart).setOnClickListener(v -> askDestination());
        ensureLocationPermission();
    }

    private void askDestination() {

        if (last == null) { speech.speak("Chưa có tín hiệu GPS"); return; }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        speech.speak("Bạn muốn đi đâu?");
        // chờ đọc xong câu hỏi rồi mới nghe, vì startListening() sẽ dừng giọng đọc
        new Handler(Looper.getMainLooper()).postDelayed(() ->
                voice.listenForText(new VoiceCommandService.TextCallback() {
                    @Override public void onText(String t) {
                        show("Điểm đến: " + t);
                        speech.speak("Đang tìm đường đến " + t);
                        nav.startTo(t, last, routeCallback(false));
                    }
                    @Override public void onFail() {
                        speech.speak("Mình chưa nghe rõ, bạn bấm lại nhé");
                    }
                }), 2000);
    }

    private NavigationService.Callback routeCallback(boolean reroute) {
        return new NavigationService.Callback() {
            @Override public void onRoute(String label, String firstSay) {
                navigating = true;
                String say = reroute ? "Đã có đường mới. " + firstSay
                        : "Đi đến " + label + ". " + firstSay;
                show(say);
                speech.speak(say);
            }
            @Override public void onError(String msg) {
                Log.w("Nav", "Lỗi tìm đường: " + msg);
                speech.speak("Không tìm được đường, bạn thử lại nhé");
            }
        };
    }

    private void show(String s) { txtStatus.setText(s); }

    private void ensureLocationPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            location.start();
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOC);
        }
    }

    @Override public void onRequestPermissionsResult(
            int c, @NonNull String[] p, @NonNull int[] r) {
        super.onRequestPermissionsResult(c, p, r);
        if (c == REQ_LOC && r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) {
            location.start();
        }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        location.stop();
        voice.destroy();
    }
}