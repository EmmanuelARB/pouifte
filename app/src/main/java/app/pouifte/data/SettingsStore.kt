package app.pouifte.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** Small key-value preferences: last selected profile, image step. */
class SettingsStore(private val context: Context) {
    private val lastProfileId = longPreferencesKey("last_profile_id")

    private val imageStepKmKey = doublePreferencesKey("image_step_km")

    /** Distance between two street images, in km; read when a trip is prepared. */
    val observeImageStepKm: Flow<Double>
        get() = context.settingsDataStore.data.map { p -> p[imageStepKmKey] ?: DEFAULT_IMAGE_STEP_KM }

    suspend fun imageStepKm(): Double = observeImageStepKm.first()

    suspend fun setImageStepKm(km: Double) {
        require(km in IMAGE_STEP_CHOICES_KM) { "unsupported image step $km" }
        context.settingsDataStore.edit { p -> p[imageStepKmKey] = km }
    }

    /** Ride screen layout the rider chose for this profile (sizes in dp at the ride scale). */
    suspend fun rideLayout(profileId: Long): RideLayoutPrefs {
        val p = context.settingsDataStore.data.first()
        val d = RideLayoutPrefs()
        return RideLayoutPrefs(
            panelWidthDp = p[floatPreferencesKey("ride_panel_w_$profileId")] ?: d.panelWidthDp,
            imageWidthDp = p[floatPreferencesKey("ride_image_w_$profileId")] ?: d.imageWidthDp,
            imageHeightDp = p[floatPreferencesKey("ride_image_h_$profileId")] ?: d.imageHeightDp,
            imageShown = p[booleanPreferencesKey("ride_image_shown_$profileId")] ?: d.imageShown,
            panelVertical = p[booleanPreferencesKey("ride_panel_vertical_$profileId")] ?: d.panelVertical,
        )
    }

    suspend fun setRideLayout(profileId: Long, layout: RideLayoutPrefs) {
        context.settingsDataStore.edit { p ->
            p[floatPreferencesKey("ride_panel_w_$profileId")] = layout.panelWidthDp
            p[floatPreferencesKey("ride_image_w_$profileId")] = layout.imageWidthDp
            p[floatPreferencesKey("ride_image_h_$profileId")] = layout.imageHeightDp
            p[booleanPreferencesKey("ride_image_shown_$profileId")] = layout.imageShown
            p[booleanPreferencesKey("ride_panel_vertical_$profileId")] = layout.panelVertical
        }
    }

    val observeLastProfileId: Flow<Long?>
        get() = context.settingsDataStore.data.map { p -> p[lastProfileId] }

    suspend fun setLastProfileId(id: Long?) {
        context.settingsDataStore.edit { p ->
            if (id == null) p.remove(lastProfileId) else p[lastProfileId] = id
        }
    }

    companion object {
        const val DEFAULT_IMAGE_STEP_KM = 1.0
        val IMAGE_STEP_CHOICES_KM = listOf(0.5, 1.0, 2.0, 5.0)
    }
}

/** Workout panel width, street image size and visibility on the ride screen; one set per profile. */
data class RideLayoutPrefs(
    val panelWidthDp: Float = 300f,
    val imageWidthDp: Float = 190f,
    val imageHeightDp: Float = 90f,
    val imageShown: Boolean = true,
    /** Training panel as a column left of the map (true) or as the horizontal card over it (false). */
    val panelVertical: Boolean = true,
)
