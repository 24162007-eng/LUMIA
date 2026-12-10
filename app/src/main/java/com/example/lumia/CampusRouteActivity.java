package com.example.lumia;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lumia.campus.CampusGraph;
import com.example.lumia.data.LocalStore;
import com.example.lumia.data.LumiaDatabase;
import com.example.lumia.services.SpeechService;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public class CampusRouteActivity extends AppCompatActivity {

    private final List<LumiaDatabase.CampusLink> links =
            new ArrayList<>();

    private final List<String> points =
            new ArrayList<>();

    private Spinner from;
    private Spinner to;

    private CheckBox avoid;
    private CheckBox verified;

    private TextView result;

    private SpeechService speech;
    private LocalStore store;

    private String sourceUrl;
    private String lastRoute = "";

    private int request;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        speech = SpeechService.getInstance(this);
        store = LocalStore.get(this);

        LinearLayout body = ExtraScreens.screen(
                this,
                "Tuyến tránh cầu thang"
        );

        ExtraScreens.text(
                this,
                body,
                "Chọn điểm đầu thủ công hoặc dùng GPS gợi ý điểm gần nhất. " +
                        "Tuyến chỉ tính trên các lối nối đã lưu; " +
                        "GPS không xác định tầng trong tòa nhà."
        );

        ExtraScreens.text(
                this,
                body,
                "Tên điểm tham khảo: sơ đồ Thư viện HCM-UTE năm 2025. " +
                        "Sơ đồ không xác nhận lối dốc, cầu thang " +
                        "hoặc thang máy đang sử dụng được."
        );

        try (
                InputStream input =
                        getAssets().open("campus_points.json")
        ) {
            java.io.ByteArrayOutputStream data =
                    new java.io.ByteArrayOutputStream();

            byte[] buffer = new byte[4096];
            int read;

            while ((read = input.read(buffer)) != -1) {
                data.write(buffer, 0, read);
            }

            JSONObject source =
                    new JSONObject(data.toString("UTF-8"));

            sourceUrl = source.getString("source");

            JSONArray names =
                    source.getJSONArray("points");

            for (int i = 0; i < names.length(); i++) {
                points.add(names.getString(i));
            }

        } catch (Exception error) {
            sourceUrl = "https://lib.hcmute.edu.vn/";
        }

        ExtraScreens.button(
                this,
                body,
                "Mở sơ đồ nguồn của trường"
        ).setOnClickListener(view -> {
            try {
                startActivity(
                        new Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(sourceUrl)
                        )
                );
            } catch (RuntimeException error) {
                Toast.makeText(
                        this,
                        "Không mở được trình duyệt.",
                        Toast.LENGTH_SHORT
                ).show();
            }
        });

        from = spinner(
                body,
                "Điểm bắt đầu",
                new String[]{}
        );

        to = spinner(
                body,
                "Điểm đến",
                new String[]{}
        );

        avoid = check(
                body,
                "Tránh các đoạn cầu thang và đoạn chưa rõ loại lối đi",
                true
        );

        verified = check(
                body,
                "Chỉ dùng lối nối đã được nhóm khảo sát xác minh",
                true
        );

        new CampusLocationPanel(
                this,
                body,
                from,
                this::eligibleStarts
        );

        ExtraScreens.button(
                this,
                body,
                "Tìm tuyến"
        ).setOnClickListener(view -> route());

        ExtraScreens.button(
                this,
                body,
                "Nghe lại tuyến"
        ).setOnClickListener(view -> {
            speech.stop();

            speech.speak(
                    lastRoute.isEmpty()
                            ? "Chưa có tuyến đường."
                            : lastRoute
            );
        });

        ExtraScreens.button(
                this,
                body,
                "Dừng đọc"
        ).setOnClickListener(view -> speech.stop());

        result = ExtraScreens.text(
                this,
                body,
                "Đang tải dữ liệu khảo sát…"
        );

        ExtraScreens.button(
                this,
                body,
                "Thêm hoặc cập nhật lối nối đã khảo sát"
        ).setOnClickListener(view -> editLink());

        ExtraScreens.button(
                this,
                body,
                "Xem và xóa dữ liệu khảo sát"
        ).setOnClickListener(view -> manage());

        reload();
    }

    private Set<String> eligibleStarts() {
        Set<String> names = new HashSet<>();

        for (LumiaDatabase.CampusLink link : links) {
            if (!link.open
                    || (verified.isChecked() && !link.verified)) {
                continue;
            }

            if (avoid.isChecked()
                    && ("STAIRS".equals(link.type)
                    || "UNKNOWN".equals(link.type))) {
                continue;
            }

            names.add(link.source);

            if (link.bidirectional) {
                names.add(link.target);
            }
        }

        return names;
    }

    private Spinner spinner(
            LinearLayout body,
            String label,
            String[] values
    ) {
        Spinner spinner = new Spinner(this);

        spinner.setId(View.generateViewId());

        spinner.setMinimumHeight(
                ExtraScreens.dp(this, 56)
        );

        TextView title =
                ExtraScreens.text(this, body, label);

        title.setLabelFor(spinner.getId());

        spinner.setAdapter(
                new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        values
                )
        );

        body.addView(
                spinner,
                new LinearLayout.LayoutParams(-1, -2)
        );

        return spinner;
    }

    private CheckBox check(
            LinearLayout body,
            String text,
            boolean value
    ) {
        CheckBox box = new CheckBox(this);

        box.setText(text);
        box.setTextSize(16);
        box.setChecked(value);

        box.setMinHeight(
                ExtraScreens.dp(this, 56)
        );

        body.addView(box);

        return box;
    }

    private void reload() {
        int id = ++request;

        String oldFrom =
                from.getSelectedItem() == null
                        ? null
                        : from.getSelectedItem().toString();

        String oldTo =
                to.getSelectedItem() == null
                        ? null
                        : to.getSelectedItem().toString();

        store.campusLinks((rows, error) -> {
            if (isFinishing()
                    || isDestroyed()
                    || id != request) {
                return;
            }

            if (error != null) {
                result.setText(
                        "Không mở được dữ liệu khảo sát."
                );
                return;
            }

            links.clear();
            links.addAll(rows);

            TreeSet<String> names =
                    new TreeSet<>(points);

            for (LumiaDatabase.CampusLink link : rows) {
                names.add(link.source);
                names.add(link.target);
            }

            List<String> choices =
                    new ArrayList<>(names);

            from.setAdapter(
                    new ArrayAdapter<>(
                            this,
                            android.R.layout.simple_spinner_dropdown_item,
                            choices
                    )
            );

            to.setAdapter(
                    new ArrayAdapter<>(
                            this,
                            android.R.layout.simple_spinner_dropdown_item,
                            choices
                    )
            );

            if (oldFrom != null
                    && choices.contains(oldFrom)) {
                from.setSelection(
                        choices.indexOf(oldFrom)
                );
            } else if (
                    choices.contains("Cổng chính Võ Văn Ngân")
            ) {
                from.setSelection(
                        choices.indexOf(
                                "Cổng chính Võ Văn Ngân"
                        )
                );
            }

            if (oldTo != null
                    && choices.contains(oldTo)) {
                to.setSelection(
                        choices.indexOf(oldTo)
                );
            } else if (
                    choices.contains("Tòa nhà trung tâm")
            ) {
                to.setSelection(
                        choices.indexOf(
                                "Tòa nhà trung tâm"
                        )
                );
            } else if (choices.size() > 1) {
                to.setSelection(1);
            }

            result.setText(
                    rows.isEmpty()
                            ? "Chưa có lối nối thực tế. Hãy khảo sát và thêm các đoạn đi trước khi tìm tuyến tránh cầu thang."
                            : "Đã tải " + rows.size() + " lối nối. Chọn điểm đầu và đích để tìm tuyến."
            );
        });
    }

    private void route() {
        if (from.getSelectedItem() == null
                || to.getSelectedItem() == null) {
            return;
        }

        List<CampusGraph.Edge> edges =
                new ArrayList<>();

        try {
            for (LumiaDatabase.CampusLink link : links) {
                edges.add(
                        new CampusGraph.Edge(
                                link.source,
                                link.target,
                                link.meters,
                                CampusGraph.Type.valueOf(link.type),
                                link.verified,
                                link.bidirectional,
                                link.open,
                                link.note
                        )
                );
            }

            CampusGraph.Route route =
                    CampusGraph.shortest(
                            edges,
                            from.getSelectedItem().toString(),
                            to.getSelectedItem().toString(),
                            avoid.isChecked(),
                            verified.isChecked()
                    );

            if (route == null) {
                lastRoute =
                        "Không tìm thấy tuyến đáp ứng lựa chọn. " +
                                "Chưa đủ lối nối đã xác minh hoặc lối đi đang đóng.";

            } else if (route.edges.isEmpty()) {
                lastRoute =
                        "Điểm bắt đầu trùng điểm đến.";

            } else {
                StringBuilder text =
                        new StringBuilder(
                                route.verified
                                        ? "Tuyến từ các đoạn nhóm đã xác minh. "
                                        : "Tuyến tham khảo, có đoạn chưa khảo sát xác minh. "
                        );

                text.append(
                        "Tổng chiều dài nhập khảo sát: "
                ).append(
                        Math.round(route.meters)
                ).append(" mét.\n");

                int number = 1;

                for (CampusGraph.Edge edge : route.edges) {
                    text.append(number++)
                            .append(". Đi từ ")
                            .append(edge.from)
                            .append(" đến ")
                            .append(edge.to)
                            .append(" qua ")
                            .append(typeName(edge.type))
                            .append(", khoảng ")
                            .append(Math.round(edge.meters))
                            .append(" mét. ")
                            .append(edge.note)
                            .append("\n");
                }

                lastRoute = text.toString();
            }

            result.setText(lastRoute);

            speech.stop();
            speech.speak(lastRoute);

        } catch (IllegalArgumentException error) {
            lastRoute =
                    "Dữ liệu lối nối không hợp lệ. " +
                            "Hãy kiểm tra và cập nhật khảo sát.";

            result.setText(lastRoute);
        }
    }

    private String typeName(CampusGraph.Type type) {
        switch (type) {
            case LEVEL:
                return "lối bằng";

            case RAMP:
                return "lối dốc";

            case STAIRS:
                return "cầu thang";

            case ELEVATOR:
                return "thang máy";

            default:
                return "lối chưa rõ loại";
        }
    }

    private void editLink() {
        LinearLayout form =
                new LinearLayout(this);

        form.setOrientation(
                LinearLayout.VERTICAL
        );

        int pad = ExtraScreens.dp(this, 16);

        form.setPadding(pad, pad, pad, pad);

        AutoCompleteTextView source =
                new AutoCompleteTextView(this);

        source.setHint(
                "Tên điểm đầu, kèm tầng nếu có"
        );

        source.setMinHeight(
                ExtraScreens.dp(this, 56)
        );

        source.setAdapter(
                new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_dropdown_item_1line,
                        points
                )
        );

        form.addView(source);

        AutoCompleteTextView target =
                new AutoCompleteTextView(this);

        target.setHint(
                "Tên điểm cuối, kèm tầng nếu có"
        );

        target.setMinHeight(
                ExtraScreens.dp(this, 56)
        );

        target.setAdapter(
                new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_dropdown_item_1line,
                        points
                )
        );

        form.addView(target);

        EditText meters = new EditText(this);

        meters.setHint(
                "Chiều dài đoạn đi, mét, lớn hơn 0"
        );

        meters.setInputType(
                InputType.TYPE_CLASS_NUMBER
                        | InputType.TYPE_NUMBER_FLAG_DECIMAL
        );

        meters.setMinHeight(
                ExtraScreens.dp(this, 56)
        );

        form.addView(meters);

        Spinner type = spinner(
                form,
                "Loại lối đi",
                new String[]{
                        "Lối bằng",
                        "Lối dốc",
                        "Cầu thang",
                        "Thang máy",
                        "Chưa rõ loại"
                }
        );

        EditText note = new EditText(this);

        note.setHint(
                "Chỉ dẫn hoặc ghi chú khảo sát"
        );

        note.setMinHeight(
                ExtraScreens.dp(this, 56)
        );

        form.addView(note);

        CheckBox surveyed = check(
                form,
                "Nhóm đã đi kiểm tra thực tế đoạn này",
                false
        );

        CheckBox both = check(
                form,
                "Đi được cả hai chiều",
                true
        );

        CheckBox open = check(
                form,
                "Lối đang mở, sử dụng được",
                true
        );

        ScrollView scroll =
                new ScrollView(this);

        scroll.addView(form);

        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle("Lưu lối nối thực tế")
                        .setView(scroll)
                        .setNegativeButton("Hủy", null)
                        .setPositiveButton("Lưu", null)
                        .create();

        dialog.setOnShowListener(
                shown -> dialog.getButton(
                        AlertDialog.BUTTON_POSITIVE
                ).setOnClickListener(button -> {
                    try {
                        LumiaDatabase.CampusLink link =
                                new LumiaDatabase.CampusLink();

                        link.source = source
                                .getText()
                                .toString()
                                .trim();

                        link.target = target
                                .getText()
                                .toString()
                                .trim();

                        link.meters = Double.parseDouble(
                                meters.getText()
                                        .toString()
                                        .trim()
                                        .replace(',', '.')
                        );

                        link.type =
                                CampusGraph.Type.values()[
                                        type.getSelectedItemPosition()
                                        ].name();

                        link.note = note
                                .getText()
                                .toString()
                                .trim();

                        link.verified =
                                surveyed.isChecked();

                        link.bidirectional =
                                both.isChecked();

                        link.open =
                                open.isChecked();

                        new CampusGraph.Edge(
                                link.source,
                                link.target,
                                link.meters,
                                CampusGraph.Type.valueOf(link.type),
                                link.verified,
                                link.bidirectional,
                                link.open,
                                link.note
                        );

                        link.id =
                                link.source + "|" +
                                        link.target + "|" +
                                        link.type;

                        dialog.getButton(
                                AlertDialog.BUTTON_POSITIVE
                        ).setEnabled(false);

                        store.saveLink(
                                link,
                                (ok, error) -> {
                                    if (isFinishing()
                                            || isDestroyed()) {
                                        return;
                                    }

                                    dialog.getButton(
                                            AlertDialog.BUTTON_POSITIVE
                                    ).setEnabled(true);

                                    if (error == null) {
                                        dialog.dismiss();
                                        reload();
                                    } else {
                                        meters.setError(
                                                "Chưa lưu được dữ liệu. Hãy thử lại."
                                        );
                                    }
                                }
                        );

                    } catch (IllegalArgumentException error) {
                        meters.setError(
                                "Điền hai tên điểm khác nhau, " +
                                        "số mét hợp lệ và đúng loại lối đi."
                        );

                        meters.requestFocus();
                    }
                })
        );

        dialog.show();
    }

    private void manage() {
        if (links.isEmpty()) {
            Toast.makeText(
                    this,
                    "Chưa có dữ liệu khảo sát.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        String[] titles =
                new String[links.size()];

        for (int i = 0; i < links.size(); i++) {
            LumiaDatabase.CampusLink link =
                    links.get(i);

            titles[i] =
                    link.source + " → " +
                            link.target + " (" +
                            typeName(
                                    CampusGraph.Type.valueOf(link.type)
                            ) + ")";
        }

        new AlertDialog.Builder(this)
                .setTitle(
                        "Chọn lối nối để xem hoặc xóa"
                )
                .setItems(
                        titles,
                        (dialog, index) -> {
                            LumiaDatabase.CampusLink link =
                                    links.get(index);

                            new AlertDialog.Builder(this)
                                    .setTitle(
                                            titles[index]
                                    )
                                    .setMessage(
                                            link.meters + " m\n" +
                                                    (link.verified
                                                            ? "Đã xác minh"
                                                            : "Chưa xác minh") +
                                                    "\n" +
                                                    (link.open
                                                            ? "Đang mở"
                                                            : "Đang đóng") +
                                                    "\n" +
                                                    link.note
                                    )
                                    .setNegativeButton(
                                            "Đóng",
                                            null
                                    )
                                    .setPositiveButton(
                                            "Xóa lối nối",
                                            (confirm, which) ->
                                                    store.deleteLink(
                                                            link.id,
                                                            (ok, error) -> {
                                                                if (isFinishing()
                                                                        || isDestroyed()) {
                                                                    return;
                                                                }

                                                                if (error == null) {
                                                                    reload();
                                                                } else {
                                                                    Toast.makeText(
                                                                            this,
                                                                            "Chưa xóa được dữ liệu.",
                                                                            Toast.LENGTH_SHORT
                                                                    ).show();
                                                                }
                                                            }
                                                    )
                                    )
                                    .show();
                        }
                )
                .show();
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