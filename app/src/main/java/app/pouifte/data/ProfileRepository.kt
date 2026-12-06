package app.pouifte.data

import app.pouifte.domain.physics.Bike
import app.pouifte.domain.physics.Rider
import kotlinx.coroutines.flow.Flow

/** One place to reach profiles; enforces the domain's validation on save. */
class ProfileRepository(
    private val dao: ProfileDao,
    private val settings: SettingsStore,
) {
    val observeProfiles: Flow<List<ProfileEntity>> = dao.observeAll()
    val observeLastProfileId: Flow<Long?> = settings.observeLastProfileId

    suspend fun select(id: Long) = settings.setLastProfileId(id)

    suspend fun upsert(profile: ProfileEntity) {
        // Validation comes from the domain: Rider/Bike require() sane bodies.
        Rider(profile.riderMassKg, profile.riderHeightM)
        Bike(profile.bikeMassKg)
        require(profile.difficultyPercent in 0..200) { "Difficulté entre 0 et 200 %" }
        require(profile.powerCorrection in 0.5..1.5) { "Correction de puissance entre 0,5 et 1,5" }
        require(profile.maxHeartRateBpm == 0 || profile.maxHeartRateBpm in 100..230) {
            "FC max : laisse vide, ou entre 100 et 230 bpm"
        }

        require(profile.ftpW == 0 || profile.ftpW in 50..600) { "FTP : laisse vide, ou entre 50 et 600 W" }

        if (profile.id == 0L) dao.insert(profile.copy(name = profile.name.trim()))
        else dao.update(profile.copy(name = profile.name.trim()))
    }

    suspend fun delete(profile: ProfileEntity) = dao.delete(profile)
}
