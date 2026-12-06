package app.pouifte.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProfileEntity::class,
        TripEntity::class,
        WaypointEntity::class,
        SessionEntity::class,
        SessionSampleEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class PouifteDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun tripDao(): TripDao
    abstract fun waypointDao(): WaypointDao
    abstract fun sessionDao(): SessionDao

    companion object {
        fun build(context: Context): PouifteDatabase =
            Room.databaseBuilder(context, PouifteDatabase::class.java, "pouifte.db")
                .build()

        fun buildInMemory(context: Context): PouifteDatabase =
            Room.inMemoryDatabaseBuilder(context, PouifteDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }
}
