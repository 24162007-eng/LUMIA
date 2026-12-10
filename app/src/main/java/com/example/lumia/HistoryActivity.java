package com.example.lumia;

import android.graphics.Color;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;

import com.example.lumia.data.LocalStore;
import com.example.lumia.data.LumiaDatabase;
import com.example.lumia.services.SpeechService;
import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class HistoryActivity extends FeatureActivity {

    private LinearLayout rows;
    private TextView status;

    private SpeechService speech;
    private LocalStore store;

    private int request;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        showFeature(R.layout.activity_history);
        setTitle("Lịch sử giọng đọc");

        rows = findViewById(R.id.historyRows);
        status = findViewById(R.id.tvHistoryStatus);

        speech = SpeechService.getInstance(this);
        store = LocalStore.get(this);

        findViewById(R.id.btnRefreshHistory)
                .setOnClickListener(v -> load());

        findViewById(R.id.btnStopHistorySpeech)
                .setOnClickListener(v -> speech.stop());

        findViewById(R.id.btnClearHistory)
                .setOnClickListener(v ->
                        new AlertDialog.Builder(this)
                                .setTitle("Xóa toàn bộ lịch sử?")
                                .setMessage(
                                        "Chỉ xóa lịch sử trên thiết bị. " +
                                                "Các báo cáo cộng đồng vẫn được giữ lại."
                                )
                                .setNegativeButton("Hủy", null)
                                .setPositiveButton(
                                        "Xóa",
                                        (dialog, which) -> clearHistory()
                                )
                                .show()
                );

        load();
    }

    private void load() {
        int id = ++request;

        status.setText("Đang tải lịch sử…");

        findViewById(R.id.btnRefreshHistory)
                .setEnabled(false);

        store.history((items, error) -> {
            if (isFinishing() || isDestroyed() || id != request) {
                return;
            }

            findViewById(R.id.btnRefreshHistory)
                    .setEnabled(true);

            rows.removeAllViews();

            if (error != null) {
                status.setText(
                        "Không mở được lịch sử. Bạn thử tải lại nhé."
                );
                return;
            }

            status.setText(
                    items.isEmpty()
                            ? "Chưa có lịch sử. Hãy quay lại Cài đặt và bấm Thử giọng đọc."
                            : "Có " + items.size() + " mục lịch sử."
            );

            SimpleDateFormat date = new SimpleDateFormat(
                    "dd/MM/yyyy HH:mm",
                    Locale.getDefault()
            );

            int number = 0;

            for (LumiaDatabase.History item : items) {
                int position = ++number;

                LinearLayout card = new LinearLayout(this);

                card.setOrientation(LinearLayout.VERTICAL);

                card.setBackgroundResource(
                        R.drawable.bg_report_card
                );

                card.setPadding(
                        dp(16),
                        dp(12),
                        dp(16),
                        dp(12)
                );

                LinearLayout.LayoutParams params =
                        new LinearLayout.LayoutParams(-1, -2);

                params.topMargin = dp(12);

                rows.addView(card, params);

                TextView heading = text(
                        card,
                        item.kind + " • " +
                                date.format(
                                        new Date(item.createdAt)
                                )
                );

                ViewCompat.setAccessibilityHeading(
                        heading,
                        true
                );

                text(card, item.content)
                        .setTextIsSelectable(true);

                MaterialButton read =
                        new MaterialButton(this);

                read.setText(
                        "Nghe lại mục " + position
                );

                read.setAllCaps(false);
                read.setMinHeight(dp(56));

                card.addView(
                        read,
                        new LinearLayout.LayoutParams(-1, -2)
                );

                read.setOnClickListener(v -> {
                    speech.stop();

                    if (!speech.speak(item.content)) {
                        Toast.makeText(
                                this,
                                R.string.settings_voice_unavailable,
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
            }
        });
    }

    private void clearHistory() {
        request++;
        speech.stop();

        findViewById(R.id.btnClearHistory)
                .setEnabled(false);

        store.clear((ok, error) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }

            findViewById(R.id.btnClearHistory)
                    .setEnabled(true);

            if (error == null) {
                load();
            } else {
                status.setText(
                        "Chưa xóa được lịch sử. Hãy thử lại."
                );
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

    private TextView text(
            LinearLayout parent,
            String value
    ) {
        TextView view = new TextView(this);

        view.setText(value);
        view.setTextSize(16);

        view.setTextColor(
                Color.rgb(24, 56, 47)
        );

        view.setPadding(
                0,
                dp(6),
                0,
                dp(6)
        );

        parent.addView(
                view,
                new LinearLayout.LayoutParams(-1, -2)
        );

        return view;
    }

    @Override
    protected void onStop() {
        speech.stop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        request++;
        speech.close();
        super.onDestroy();
    }
}