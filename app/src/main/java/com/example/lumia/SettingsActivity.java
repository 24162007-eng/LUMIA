package com.example.lumia;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;

import com.example.lumia.data.LocalStore;
import com.example.lumia.services.SpeechService;
import com.google.android.material.button.MaterialButton;

public class SettingsActivity extends FeatureActivity {

    private SpeechService speech;
    private LocalStore store;
    private SeekBar speed;

    private boolean loading = true;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        showFeature(R.layout.activity_settings);

        speech = SpeechService.getInstance(this);
        store = LocalStore.get(this);
        speed = findViewById(R.id.seekReadingSpeed);

        ScrollView scroll =
                findViewById(R.id.featureScroll);

        LinearLayout body =
                (LinearLayout) scroll.getChildAt(0);

        MaterialButton history =
                new MaterialButton(this);

        history.setText(
                "Xem lịch sử giọng đọc"
        );

        history.setAllCaps(false);
        history.setMinHeight(dp(56));

        body.addView(
                history,
                0,
                new LinearLayout.LayoutParams(-1, -2)
        );

        history.setOnClickListener(view ->
                startActivity(
                        new Intent(
                                this,
                                HistoryActivity.class
                        )
                )
        );

        MaterialButton campus =
                new MaterialButton(this);

        campus.setText(
                "Tuyến tránh cầu thang"
        );

        campus.setAllCaps(false);
        campus.setMinHeight(dp(56));

        body.addView(
                campus,
                1,
                new LinearLayout.LayoutParams(-1, -2)
        );

        campus.setOnClickListener(view ->
                startActivity(
                        new Intent(
                                this,
                                CampusRouteActivity.class
                        )
                )
        );

        controls(false);

        store.ready((preferences, error) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }

            if (error != null) {
                Toast.makeText(
                        this,
                        "Không mở được thiết lập. Hãy đóng và mở lại ứng dụng.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            speed.setProgress(
                    preferences.getInt(
                            "reading_speed",
                            50
                    )
            );

            speech.setRate(
                    0.5f + speed.getProgress() / 100f
            );

            bindSwitch(
                    R.id.switchVibration,
                    "vibration",
                    true,
                    preferences
            );

            bindSwitch(
                    R.id.switchSound,
                    "sound",
                    true,
                    preferences
            );

            bindSwitch(
                    R.id.switchHighContrast,
                    "high_contrast",
                    false,
                    preferences
            );

            loading = false;
            controls(true);
        });

        speed.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(
                            SeekBar bar,
                            int progress,
                            boolean fromUser
                    ) {
                        if (!loading && fromUser) {
                            speech.setRate(
                                    0.5f + progress / 100f
                            );

                            save(
                                    "reading_speed",
                                    String.valueOf(progress)
                            );
                        }
                    }

                    @Override
                    public void onStartTrackingTouch(
                            SeekBar bar
                    ) {
                    }

                    @Override
                    public void onStopTrackingTouch(
                            SeekBar bar
                    ) {
                    }
                }
        );

        findViewById(R.id.btnVoicePreview)
                .setOnClickListener(view -> {
                    speech.stop();

                    speech.setRate(
                            0.5f + speed.getProgress() / 100f
                    );

                    if (!speech.speak(
                            getString(
                                    R.string.settings_voice_sample
                            )
                    )) {
                        Toast.makeText(
                                this,
                                R.string.settings_voice_unavailable,
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
    }

    private int dp(int value) {
        return Math.round(
                value * getResources()
                        .getDisplayMetrics()
                        .density
        );
    }

    private void bindSwitch(
            int id,
            String key,
            boolean fallback,
            SharedPreferences preferences
    ) {
        SwitchCompat toggle =
                findViewById(id);

        toggle.setChecked(
                preferences.getBoolean(
                        key,
                        fallback
                )
        );

        toggle.setOnCheckedChangeListener(
                (button, checked) -> {
                    if (!loading) {
                        save(
                                key,
                                String.valueOf(checked)
                        );
                    }
                }
        );
    }

    private void save(
            String key,
            String value
    ) {
        store.save(key, value, (ok, error) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }

            if (error != null) {
                Toast.makeText(
                        this,
                        "Chưa lưu được thiết lập. Hãy thử mở lại Cài đặt.",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    private void controls(boolean enabled) {
        int[] ids = {
                R.id.seekReadingSpeed,
                R.id.switchVibration,
                R.id.switchSound,
                R.id.switchHighContrast,
                R.id.btnVoicePreview
        };

        for (int id : ids) {
            findViewById(id).setEnabled(enabled);
        }
    }

    @Override
    protected void onStop() {
        if (speech != null) {
            speech.stop();
        }

        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (speech != null) {
            speech.close();
        }

        super.onDestroy();
    }
}