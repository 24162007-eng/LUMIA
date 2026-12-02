
package com.example.lumia;

import android.view.View;
import android.widget.Toast;

import androidx.annotation.IdRes;
import androidx.annotation.LayoutRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

abstract class FeatureActivity extends AppCompatActivity {

    protected void showFeature(@LayoutRes int layout) {
        WindowCompat.enableEdgeToEdge(getWindow());

        WindowCompat.getInsetsController(
                getWindow(),
                getWindow().getDecorView()
        ).setAppearanceLightStatusBars(false);

        setContentView(layout);

        View root = findViewById(R.id.featureRoot);
        View toolbar = findViewById(R.id.featureToolbar);
        View backButton = findViewById(R.id.btnFeatureBack);

        if (root != null) {
            final int originalRootLeft = root.getPaddingLeft();
            final int originalRootRight = root.getPaddingRight();
            final int originalRootBottom = root.getPaddingBottom();

            final int originalToolbarTop =
                    toolbar != null ? toolbar.getPaddingTop() : 0;

            final int originalToolbarHeight =
                    toolbar != null ? toolbar.getMinimumHeight() : 0;

            ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
                Insets safeArea = insets.getInsets(
                        WindowInsetsCompat.Type.systemBars()
                                | WindowInsetsCompat.Type.displayCutout()
                );

                view.setPadding(
                        originalRootLeft + safeArea.left,
                        view.getPaddingTop(),
                        originalRootRight + safeArea.right,
                        originalRootBottom + safeArea.bottom
                );

                if (toolbar != null) {
                    toolbar.setPadding(
                            toolbar.getPaddingLeft(),
                            originalToolbarTop + safeArea.top,
                            toolbar.getPaddingRight(),
                            toolbar.getPaddingBottom()
                    );

                    toolbar.setMinimumHeight(
                            originalToolbarHeight + safeArea.top
                    );
                }

                return insets;
            });
        }

        if (backButton != null) {
            backButton.setOnClickListener(view -> finish());
        }
    }

    protected void showPendingMessage(@IdRes int buttonId) {
        View button = findViewById(buttonId);

        if (button != null) {
            button.setOnClickListener(view ->
                    Toast.makeText(
                            this,
                            R.string.feature_pending,
                            Toast.LENGTH_SHORT
                    ).show()
            );
        }
    }
}
