package com.example.lumia.data;

import androidx.annotation.NonNull;
import androidx.room.Dao;
import androidx.room.Database;
import androidx.room.Entity;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.PrimaryKey;
import androidx.room.Query;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import java.util.List;

@Database(
        entities = {
                LumiaDatabase.History.class,
                LumiaDatabase.Preference.class,
                LumiaDatabase.CampusLink.class
        },
        version = 2,
        exportSchema = false
)
public abstract class LumiaDatabase extends RoomDatabase {

    public abstract Records records();

    public static final Migration MIGRATION_1_2 =
            new Migration(1, 2) {
                @Override
                public void migrate(
                        @NonNull SupportSQLiteDatabase database
                ) {
                    database.execSQL(
                            "CREATE TABLE IF NOT EXISTS `campus_links` (" +
                                    "`id` TEXT NOT NULL, " +
                                    "`source` TEXT NOT NULL, " +
                                    "`target` TEXT NOT NULL, " +
                                    "`type` TEXT NOT NULL, " +
                                    "`note` TEXT NOT NULL, " +
                                    "`meters` REAL NOT NULL, " +
                                    "`verified` INTEGER NOT NULL, " +
                                    "`bidirectional` INTEGER NOT NULL, " +
                                    "`open` INTEGER NOT NULL, " +
                                    "PRIMARY KEY(`id`))"
                    );
                }
            };

    @Entity(tableName = "history")
    public static class History {
        @PrimaryKey(autoGenerate = true)
        public long id;

        public long createdAt;

        @NonNull
        public String kind = "";

        @NonNull
        public String content = "";
    }

    @Entity(tableName = "preferences")
    public static class Preference {
        @PrimaryKey
        @NonNull
        public String key = "";

        @NonNull
        public String value = "";
    }

    @Entity(tableName = "campus_links")
    public static class CampusLink {
        @PrimaryKey
        @NonNull
        public String id = "";

        @NonNull
        public String source = "";

        @NonNull
        public String target = "";

        @NonNull
        public String type = "UNKNOWN";

        @NonNull
        public String note = "";

        public double meters;
        public boolean verified;
        public boolean bidirectional = true;
        public boolean open = true;
    }

    @Dao
    public interface Records {

        @Insert
        long add(History row);

        @Query(
                "SELECT * FROM history " +
                        "ORDER BY createdAt DESC, id DESC LIMIT 300"
        )
        List<History> history();

        @Query("DELETE FROM history")
        void clearHistory();

        @Query(
                "DELETE FROM history WHERE id NOT IN " +
                        "(SELECT id FROM history " +
                        "ORDER BY createdAt DESC, id DESC LIMIT 300)"
        )
        void trimHistory();

        @Insert(onConflict = OnConflictStrategy.REPLACE)
        void save(Preference row);

        @Query("SELECT * FROM preferences")
        List<Preference> preferences();

        @Query(
                "SELECT * FROM campus_links " +
                        "ORDER BY source, target"
        )
        List<CampusLink> campusLinks();

        @Insert(onConflict = OnConflictStrategy.REPLACE)
        void saveLink(CampusLink row);

        @Query("DELETE FROM campus_links WHERE id = :id")
        void deleteLink(String id);
    }
}