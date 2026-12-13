package app.pouifte.data

import android.content.Context
import app.pouifte.R
import app.pouifte.domain.physics.Bike
import app.pouifte.domain.physics.Rider
import kotlinx.coroutines.flow.Flow

/** One place to reach profiles; enforces the domain's validation on save. */
class ProfileRepository(
    private val dao: ProfileDao,
    private val settings: SettingsStore,
    private val context: Context,
) {
    val observeProfiles: Flow<List<ProfileEntity>> = dao.observeAll()
    val observeLastProfileId: Flow<Long?> = settings.observeLastProfileId

    suspend fun select(id: Long) = settings.setLastProfileId(id)

    suspend fun upsert(profile: ProfileEntity) {
        // Messages are shown in the profile dialog, so they follow the app language.
        require(profile.riderMassKg in 20.0..250.0) { context.getString(R.string.profiles_error_mass) }
        require(profile.riderHeightM in 1.0..2.3) { context.getString(R.string.profiles_error_height) }
        require(profile.bikeMassKg in 3.0..40.0) { context.getString(R.string.profiles_error_bike) }
        // The domain's own require() stay as a safety net behind the checks above.
        Rider(profile.riderMassKg, profile.riderHeightM)
        Bike(profile.bikeMassKg)
        require(profile.difficultyPercent in 0..200) { context.getString(R.string.profiles_error_difficulty) }
        require(profile.powerCorrection in 0.5..1.5) { context.getString(R.string.profiles_error_power_correction) }
        require(profile.maxHeartRateBpm == 0 || profile.maxHeartRateBpm in 100..230) {
            context.getString(R.string.profiles_error_max_hr)
        }
        require(profile.ftpW == 0 || profile.ftpW in 50..600) { context.getString(R.string.profiles_error_ftp) }

        if (profile.id == 0L) dao.insert(profile.copy(name = profile.name.trim()))
        else dao.update(profile.copy(name = profile.name.trim()))
    }

    suspend fun delete(profile: ProfileEntity) = dao.delete(profile)
}
