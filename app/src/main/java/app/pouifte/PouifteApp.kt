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

    // Through the factory: it carries the schema migrations (v1 -> v2 added heart rate columns).
    val database by lazy { PouifteDatabase.build(this) }
    val settings by lazy { SettingsStore(this) }
    val profileRepository by lazy { ProfileRepository(database.profileDao(), settings, this) }
    val tripRepository by lazy { TripRepository(database.tripDao(), database.waypointDao(), TripFiles(this)) }
    val keysStore by lazy { KeysStore(this) }
    val sessionStateFlow get() = app.pouifte.session.SessionState.flow
}
