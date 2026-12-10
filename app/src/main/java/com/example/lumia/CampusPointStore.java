package com.example.lumia;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.room.Dao;
import androidx.room.Database;
import androidx.room.Entity;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.PrimaryKey;
import androidx.room.Query;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class CampusPointStore {

    @Entity(tableName = "points")
    public static class Point {
        @PrimaryKey
        @NonNull
        public String name = "";

        public double latitude;
        public double longitude;
    }

    @Dao
    public interface Points {
        @Query("SELECT * FROM points ORDER BY name")
        List<Point> all();

        @Insert(onConflict = OnConflictStrategy.REPLACE)
        void save(Point point);

        @Query("DELETE FROM points WHERE name = :name")
        void delete(String name);
    }

    @Database(
            entities = {Point.class},
            version = 1,
            exportSchema = false
    )
    public abstract static class Db extends RoomDatabase {
        public abstract Points points();
    }

    public interface Callback<T> {
        void done(T value, Exception error);
    }

    private interface Work<T> {
        T run() throws Exception;
    }

    private static volatile CampusPointStore instance;

    private final ExecutorService io =
            Executors.newSingleThreadExecutor();

    private final Handler main =
            new Handler(Looper.getMainLooper());

    private final Db db;

    private CampusPointStore(Context context) {
        db = Room.databaseBuilder(
                context.getApplicationContext(),
                Db.class,
                "lumia-campus-coordinates.db"
        ).build();
    }

    public static CampusPointStore get(Context context) {
        if (instance == null) {
            synchronized (CampusPointStore.class) {
                if (instance == null) {
                    instance = new CampusPointStore(context);
                }
            }
        }

        return instance;
    }

    private <T> void execute(
            Work<T> work,
            Callback<T> callback
    ) {
        io.execute(() -> {
            try {
                T value = work.run();

                main.post(() ->
                        callback.done(value, null)
                );
            } catch (Exception error) {
                main.post(() ->
                        callback.done(null, error)
                );
            }
        });
    }

    public void all(Callback<List<Point>> callback) {
        execute(() -> db.points().all(), callback);
    }

    public void save(
            String name,
            String coordinates,
            Callback<Boolean> callback
    ) {
        execute(() -> {
            Point point = parse(name, coordinates);

            db.points().save(point);

            return true;
        }, callback);
    }

    public void delete(
            String name,
            Callback<Boolean> callback
    ) {
        execute(() -> {
            db.points().delete(name);
            return true;
        }, callback);
    }

    public static Point parse(
            String name,
            String coordinates
    ) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Chọn tên điểm."
            );
        }

        String[] parts = coordinates.trim().split(
                "\\s*,\\s*",
                -1
        );

        if (parts.length != 2) {
            throw new IllegalArgumentException(
                    "Nhập vĩ độ, kinh độ; không dán link chia sẻ."
            );
        }

        try {
            Point point = new Point();

            point.name = name.trim();
            point.latitude = Double.parseDouble(parts[0]);
            point.longitude = Double.parseDouble(parts[1]);

            if (!Double.isFinite(point.latitude)
                    || !Double.isFinite(point.longitude)
                    || Math.abs(point.latitude) > 90
                    || Math.abs(point.longitude) > 180) {
                throw new NumberFormatException();
            }

            return point;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(
                    "Tọa độ không hợp lệ. Dùng dấu chấm thập phân."
            );
        }
    }
}