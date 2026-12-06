package app.pouifte

import android.app.Application
import app.pouifte.data.KeysStore
import app.pouifte.data.PouifteDatabase
import app.pouifte.data.ProfileRepository
import app.pouifte.data.SettingsStore
import app.pouifte.data.TripFiles
import app.pouifte.data.TripRepository

/** Owns the single database and repositories; services reach them through here. */
class PouifteApp : Application() {

    val database by lazy {
        androidx.room.Room.databaseBuilder(this, PouifteDatabase::class.java, "pouifte.db").build()
    }
    val settings by lazy { SettingsStore(this) }
    val profileRepository by lazy { ProfileRepository(database.profileDao(), settings) }
    val tripRepository by lazy { TripRepository(database.tripDao(), database.waypointDao(), TripFiles(this)) }
    val keysStore by lazy { KeysStore(this) }
    val sessionStateFlow get() = app.pouifte.session.SessionState.flow
}
