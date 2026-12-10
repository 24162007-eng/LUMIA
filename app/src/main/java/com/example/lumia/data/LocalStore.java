package com.example.lumia.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.room.Room;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LocalStore {

    public interface Result<T> {
        void done(T value, Exception error);
    }

    private static volatile LocalStore instance;

    private final ExecutorService io =
            Executors.newSingleThreadExecutor();

    private final Handler main =
            new Handler(Looper.getMainLooper());

    private final LumiaDatabase db;
    private final SharedPreferences mirror;

    private Exception initializationError;

    public static LocalStore get(Context context) {
        if (instance == null) {
            synchronized (LocalStore.class) {
                if (instance == null) {
                    instance = new LocalStore(
                            context.getApplicationContext()
                    );
                }
            }
        }

        return instance;
    }

    private LocalStore(Context context) {
        db = Room.databaseBuilder(
                        context,
                        LumiaDatabase.class,
                        "lumia-local.db"
                )
                .addMigrations(LumiaDatabase.MIGRATION_1_2)
                .build();

        mirror = context.getSharedPreferences(
                "lumia_settings",
                Context.MODE_PRIVATE
        );

        io.execute(this::initialize);
    }

    private void initialize() {
        try {
            List<LumiaDatabase.Preference> settings =
                    db.records().preferences();

            if (settings.isEmpty()) {
                db.runInTransaction(() -> {
                    put(
                            "reading_speed",
                            String.valueOf(
                                    mirror.getInt("reading_speed", 50)
                            )
                    );

                    put(
                            "vibration",
                            String.valueOf(
                                    mirror.getBoolean("vibration", true)
                            )
                    );

                    put(
                            "sound",
                            String.valueOf(
                                    mirror.getBoolean("sound", true)
                            )
                    );

                    put(
                            "high_contrast",
                            String.valueOf(
                                    mirror.getBoolean("high_contrast", false)
                            )
                    );
                });
            } else {
                SharedPreferences.Editor editor = mirror.edit();

                for (LumiaDatabase.Preference setting : settings) {
                    if ("reading_speed".equals(setting.key)) {
                        int progress = Integer.parseInt(
                                setting.value
                        );

                        editor.putInt(
                                setting.key,
                                Math.max(0, Math.min(100, progress))
                        );
                    } else if (isSwitch(setting.key)) {
                        editor.putBoolean(
                                setting.key,
                                Boolean.parseBoolean(setting.value)
                        );
                    }
                }

                editor.apply();
            }
        } catch (Exception error) {
            initializationError = error;

            Log.e(
                    "LocalStore",
                    "Không mở được dữ liệu cục bộ",
                    error
            );
        }
    }

    private boolean isSwitch(String key) {
        return "vibration".equals(key)
                || "sound".equals(key)
                || "high_contrast".equals(key);
    }

    private void put(String key, String value) {
        LumiaDatabase.Preference row =
                new LumiaDatabase.Preference();

        row.key = key;
        row.value = value;

        db.records().save(row);
    }

    public void ready(Result<SharedPreferences> callback) {
        io.execute(() -> {
            Exception error = initializationError;

            main.post(() ->
                    callback.done(mirror, error)
            );
        });
    }

    public void save(
            String key,
            String value,
            Result<Boolean> callback
    ) {
        io.execute(() -> {
            try {
                if (initializationError != null) {
                    throw initializationError;
                }

                if ("reading_speed".equals(key)) {
                    int progress = Integer.parseInt(value);

                    if (progress < 0 || progress > 100) {
                        throw new IllegalArgumentException(
                                "Tốc độ không hợp lệ"
                        );
                    }
                } else if (
                        !isSwitch(key)
                                || !(
                                "true".equals(value)
                                        || "false".equals(value)
                        )
                ) {
                    throw new IllegalArgumentException(
                            "Thiết lập không hợp lệ"
                    );
                }

                put(key, value);

                SharedPreferences.Editor editor = mirror.edit();

                if ("reading_speed".equals(key)) {
                    editor.putInt(
                            key,
                            Integer.parseInt(value)
                    );
                } else {
                    editor.putBoolean(
                            key,
                            Boolean.parseBoolean(value)
                    );
                }

                editor.apply();

                if (callback != null) {
                    main.post(() ->
                            callback.done(true, null)
                    );
                }
            } catch (Exception error) {
                Log.e(
                        "LocalStore",
                        "Không lưu được thiết lập",
                        error
                );

                if (callback != null) {
                    main.post(() ->
                            callback.done(false, error)
                    );
                }
            }
        });
    }

    public void add(String kind, String content) {
        if (content == null || content.trim().isEmpty()) {
            return;
        }

        LumiaDatabase.History row =
                new LumiaDatabase.History();

        row.kind = kind;
        row.content = content.trim();
        row.createdAt = System.currentTimeMillis();

        io.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    db.records().add(row);
                    db.records().trimHistory();
                });
            } catch (Exception error) {
                Log.e(
                        "LocalStore",
                        "Không lưu được lịch sử",
                        error
                );
            }
        });
    }

    public void history(
            Result<List<LumiaDatabase.History>> callback
    ) {
        io.execute(() -> {
            try {
                List<LumiaDatabase.History> rows =
                        db.records().history();

                main.post(() ->
                        callback.done(rows, null)
                );
            } catch (Exception error) {
                main.post(() ->
                        callback.done(null, error)
                );
            }
        });
    }

    public void clear(Result<Boolean> callback) {
        io.execute(() -> {
            try {
                db.records().clearHistory();

                main.post(() ->
                        callback.done(true, null)
                );
            } catch (Exception error) {
                main.post(() ->
                        callback.done(false, error)
                );
            }
        });
    }

    public void campusLinks(
            Result<List<LumiaDatabase.CampusLink>> callback
    ) {
        io.execute(() -> {
            try {
                List<LumiaDatabase.CampusLink> rows =
                        db.records().campusLinks();

                main.post(() ->
                        callback.done(rows, null)
                );
            } catch (Exception error) {
                main.post(() ->
                        callback.done(null, error)
                );
            }
        });
    }

    public void saveLink(
            LumiaDatabase.CampusLink row,
            Result<Boolean> callback
    ) {
        io.execute(() -> {
            try {
                db.records().saveLink(row);

                main.post(() ->
                        callback.done(true, null)
                );
            } catch (Exception error) {
                main.post(() ->
                        callback.done(false, error)
                );
            }
        });
    }

    public void deleteLink(
            String id,
            Result<Boolean> callback
    ) {
        io.execute(() -> {
            try {
                db.records().deleteLink(id);

                main.post(() ->
                        callback.done(true, null)
                );
            } catch (Exception error) {
                main.post(() ->
                        callback.done(false, error)
                );
            }
        });
    }
}