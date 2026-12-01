package com.example.lumia.adapters;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lumia.R;
import com.example.lumia.models.ObstacleReport;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ReportAdapter
        extends RecyclerView.Adapter<ReportAdapter.ReportViewHolder> {

    public interface OnReportClickListener {
        void onReportClick(ObstacleReport report);
    }

    private List<ObstacleReport> reports;
    private final OnReportClickListener listener;

    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat(
                    "dd/MM/yyyy HH:mm",
                    Locale.getDefault()
            );

    public ReportAdapter(
            List<ObstacleReport> reports,
            OnReportClickListener listener
    ) {
        this.reports = reports != null
                ? reports
                : new ArrayList<>();

        this.listener = listener;
    }

    public void updateData(List<ObstacleReport> newReports) {
        reports = newReports != null
                ? newReports
                : new ArrayList<>();

        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ReportViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent,
            int viewType
    ) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(
                        R.layout.item_report,
                        parent,
                        false
                );

        return new ReportViewHolder(view);
    }

    @Override
    public void onBindViewHolder(
            @NonNull ReportViewHolder holder,
            int position
    ) {
        holder.bind(
                reports.get(position),
                listener,
                dateFormat
        );
    }

    @Override
    public int getItemCount() {
        return reports.size();
    }

    static class ReportViewHolder
            extends RecyclerView.ViewHolder {

        private final ImageView ivReportThumbnail;
        private final TextView tvReportType;
        private final TextView tvReportDescription;
        private final TextView tvReportTimestamp;
        private final TextView tvReportStatus;

        ReportViewHolder(@NonNull View itemView) {
            super(itemView);

            ivReportThumbnail = itemView.findViewById(
                    R.id.ivReportThumbnail
            );

            tvReportType = itemView.findViewById(
                    R.id.tvReportType
            );

            tvReportDescription = itemView.findViewById(
                    R.id.tvReportDescription
            );

            tvReportTimestamp = itemView.findViewById(
                    R.id.tvReportTimestamp
            );

            tvReportStatus = itemView.findViewById(
                    R.id.tvReportStatus
            );

            itemView.setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_YES
            );

            ViewCompat.setScreenReaderFocusable(
                    itemView,
                    true
            );

            // Đọc toàn bộ báo cáo một lần tại thẻ.
            // Không vuốt lặp lại từng dòng con trong cùng báo cáo.
            if (itemView instanceof ViewGroup) {
                ViewGroup row = (ViewGroup) itemView;

                for (int i = 0; i < row.getChildCount(); i++) {
                    row.getChildAt(i)
                            .setImportantForAccessibility(
                                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            );
                }
            }

            ViewCompat.setAccessibilityDelegate(
                    itemView,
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

                            info.setClassName(
                                    Button.class.getName()
                            );

                            info.addAction(
                                    new AccessibilityNodeInfoCompat
                                            .AccessibilityActionCompat(
                                            AccessibilityNodeInfoCompat.ACTION_CLICK,
                                            "Xem chi tiết báo cáo"
                                    )
                            );
                        }
                    }
            );
        }

        void bind(
                ObstacleReport report,
                OnReportClickListener listener,
                SimpleDateFormat dateFormat
        ) {
            tvReportType.setText(
                    report.getType() != null
                            ? report.getType()
                            : ""
            );

            tvReportDescription.setText(
                    report.getDescription() != null
                            ? report.getDescription()
                            : ""
            );

            if (report.getTimestamp() > 0) {
                tvReportTimestamp.setText(
                        dateFormat.format(
                                new Date(report.getTimestamp())
                        )
                );
            } else {
                tvReportTimestamp.setText("");
            }

            ivReportThumbnail.setImageDrawable(null);
            ivReportThumbnail.setVisibility(View.GONE);

            String imageBase64 = report.getImageBase64();

            if (imageBase64 != null && !imageBase64.isEmpty()) {
                try {
                    byte[] decoded = Base64.decode(
                            imageBase64,
                            Base64.DEFAULT
                    );

                    Bitmap bitmap = BitmapFactory.decodeByteArray(
                            decoded,
                            0,
                            decoded.length
                    );

                    if (bitmap != null) {
                        ivReportThumbnail.setImageBitmap(bitmap);
                        ivReportThumbnail.setVisibility(View.VISIBLE);
                    }
                } catch (Exception error) {
                    ivReportThumbnail.setVisibility(View.GONE);
                }
            }

            boolean resolved = "resolved".equalsIgnoreCase(
                    report.getStatus()
            );

            if (resolved) {
                tvReportStatus.setText(
                        R.string.report_status_resolved
                );

                tvReportStatus.setBackgroundResource(
                        R.drawable.bg_status_resolved
                );

                tvReportStatus.setTextColor(
                        Color.parseColor("#123B36")
                );
            } else {
                tvReportStatus.setText(
                        R.string.report_status_active
                );

                tvReportStatus.setBackgroundResource(
                        R.drawable.bg_status_active
                );

                tvReportStatus.setTextColor(Color.WHITE);
            }

            String description =
                    "Báo cáo " + tvReportType.getText()
                            + ". Trạng thái: "
                            + tvReportStatus.getText()
                            + ". "
                            + tvReportDescription.getText();

            if (report.getTimestamp() > 0) {
                description += ". Tạo ngày "
                        + tvReportTimestamp.getText();
            }

            if (ivReportThumbnail.getVisibility() == View.VISIBLE) {
                description += ". Có ảnh đính kèm.";
            } else {
                description += ". Không có ảnh đính kèm.";
            }

            itemView.setContentDescription(description);

            itemView.setOnClickListener(view -> {
                if (listener != null) {
                    listener.onReportClick(report);
                }
            });
        }
    }
}