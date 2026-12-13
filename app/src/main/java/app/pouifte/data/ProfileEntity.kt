package app.pouifte.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Rider/bike profile, docs/data-model.md. */
@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val riderMassKg: Double,
    val riderHeightM: Double,
    val bikeMassKg: Double = 10.0,
    val difficultyPercent: Int = 100,
    val powerCorrection: Double = 1.0,
    /** Cardio zones are computed from this (user decision: zones by % of max HR). 0 = unknown. */
    val maxHeartRateBpm: Int = 0,
    val restingHeartRateBpm: Int = 0,
    /** Picks the female or male 3D cyclist on the session map. */
    val riderFemale: Boolean = false,
    /** Functional threshold power in watts, the base of the training targets. 0 = unknown. */
    val ftpW: Int = 0,
    /** Interface language: [AppLanguage.SYSTEM] (follow Android), "fr", "en", "es", "de" or "it". */
    val language: String = AppLanguage.SYSTEM,
    val createdAtMs: Long,
)
