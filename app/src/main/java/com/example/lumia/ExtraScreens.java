package com.example.lumia;

import android.app.Activity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;

final class ExtraScreens {

    static int dp(Activity activity, int value) {
        return Math.round(
                value * activity.getResources()
                        .getDisplayMetrics()
                        .density
        );
    }

    static LinearLayout screen(
            Activity activity,
            String title
    ) {
        activity.setTitle(title);

        WindowCompat.enableEdgeToEdge(
                activity.getWindow()
        );

        WindowCompat.getInsetsController(
                activity.getWindow(),
                activity.getWindow().getDecorView()
        ).setAppearanceLightStatusBars(true);

        LinearLayout root =
                new LinearLayout(activity);

        root.setOrientation(
                LinearLayout.VERTICAL
        );

        root.setBackgroundColor(
                activity.getResources().getColor(
                        R.color.lumia_background,
                        activity.getTheme()
                )
        );

        activity.setContentView(root);

        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, insets) -> {
                    androidx.core.graphics.Insets safe =
                            insets.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                                            | WindowInsetsCompat.Type.displayCutout()
                                            | WindowInsetsCompat.Type.ime()
                            );

                    view.setPadding(
                            safe.left,
                            safe.top,
                            safe.right,
                            safe.bottom
                    );

                    return insets;
                }
        );

        MaterialButton back = button(
                activity,
                root,
                "Quay lại"
        );

        back.setOnClickListener(
                view -> activity.finish()
        );

        ScrollView scroll =
                new ScrollView(activity);

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(
                        -1,
                        0,
                        1
                )
        );

        LinearLayout body =
                new LinearLayout(activity);

        body.setOrientation(
                LinearLayout.VERTICAL
        );

        body.setPadding(
                dp(activity, 20),
                dp(activity, 12),
                dp(activity, 20),
                dp(activity, 24)
        );

        scroll.addView(body);

        TextView heading = text(
                activity,
                body,
                title
        );

        heading.setTextSize(24);

        ViewCompat.setAccessibilityHeading(
                heading,
                true
        );

        return body;
    }

    static TextView text(
            Activity activity,
            LinearLayout body,
            String value
    ) {
        TextView view =
                new TextView(activity);

        view.setText(value);
        view.setTextSize(18);

        view.setTextColor(
                activity.getResources().getColor(
                        R.color.lumia_text_primary,
                        activity.getTheme()
                )
        );

        view.setPadding(
                0,
                dp(activity, 10),
                0,
                dp(activity, 10)
        );

        body.addView(
                view,
                new LinearLayout.LayoutParams(-1, -2)
        );

        return view;
    }

    static MaterialButton button(
            Activity activity,
            LinearLayout body,
            String title
    ) {
        MaterialButton view =
                new MaterialButton(activity);

        view.setText(title);
        view.setTextSize(18);
        view.setAllCaps(false);

        view.setMinHeight(
                dp(activity, 64)
        );

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);

        params.topMargin = dp(activity, 8);

        body.addView(view, params);

        return view;
    }
}