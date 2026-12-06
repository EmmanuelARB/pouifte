package app.pouifte.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProfileEntity::class,
        TripEntity::class,
        WaypointEntity::class,
        SessionEntity::class,
        SessionSampleEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class PouifteDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun tripDao(): TripDao
    abstract fun waypointDao(): WaypointDao
    abstract fun sessionDao(): SessionDao

    companion object {
        /**
         * v1 -> v2: heart rate columns for the cardio strap, plus calories per session.
         * Written by hand (not destructive) so an existing history is kept.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profile ADD COLUMN maxHeartRateBpm INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE profile ADD COLUMN restingHeartRateBpm INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE session ADD COLUMN avgHeartRateBpm INTEGER")
                db.execSQL("ALTER TABLE session ADD COLUMN maxHeartRateBpm INTEGER")
                db.execSQL("ALTER TABLE session ADD COLUMN caloriesKcal REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE session_sample ADD COLUMN heartRateBpm INTEGER")
            }
        }

        fun build(context: Context): PouifteDatabase =
            Room.databaseBuilder(context, PouifteDatabase::class.java, "pouifte.db")
                .addMigrations(MIGRATION_1_2)
                .build()

        fun buildInMemory(context: Context): PouifteDatabase =
            Room.inMemoryDatabaseBuilder(context, PouifteDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }
}
