package app.pouifte.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import app.pouifte.data.KeysStore
import app.pouifte.data.PouifteDatabase
import app.pouifte.data.ProfileEntity
import app.pouifte.data.TripEntity
import app.pouifte.data.TripStatus
import app.pouifte.domain.workout.ThresholdIssue
import app.pouifte.domain.workout.ThresholdWarning
import app.pouifte.session.SessionResult
import app.pouifte.session.LinkState
import app.pouifte.session.LinkStatus
import app.pouifte.session.SessionUiState
import app.pouifte.ui.history.HistoryScreen
import app.pouifte.ui.history.HistoryViewModel
import app.pouifte.ui.profiles.ProfilesScreen
import app.pouifte.ui.profiles.ProfilesUiState
import app.pouifte.ui.session.SessionSummaryScreen
import app.pouifte.ui.session.WakeUpScreen
import app.pouifte.ui.settings.SettingsScreen
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.trips.TripsScreen
import app.pouifte.ui.trips.TripsUiState
import app.pouifte.ui.workout.WorkoutPickerScreen
import java.io.File

/**
 * Preview gallery of the redesigned screens, in one file: each main screen with plausible French
 * sample data, tablet-sized (the app is tablet-first). The ride screen itself needs MapLibre and
 * the sensor service; its previewable parts (numbers panel, controls) are previewed at the bottom
 * of SessionScreen.kt, where those private composables live.
 *
 * Everything here is dead code outside the IDE: @Preview functions are only rendered by tooling.
 * They compile in release too (only ui-tooling-preview is used, never ui-tooling).
 */

/** Alice, the rider of the sample data: a profile with the training fields filled. */
private val sampleProfile = ProfileEntity(
    id = 1, name = "Alice", riderMassKg = 62.0, riderHeightM = 1.68,
    maxHeartRateBpm = 186, restingHeartRateBpm = 55, riderFemale = true, ftpW = 210,
    createdAtMs = 1_750_000_000_000,
)

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun ProfilesScreenPreview() {
    val bob = sampleProfile.copy(
        id = 2, name = "Bob", riderMassKg = 78.0, riderHeightM = 1.80,
        maxHeartRateBpm = 192, restingHeartRateBpm = 60, riderFemale = false, ftpW = 265,
    )
    val chloe = sampleProfile.copy(
        id = 3, name = "Chloé", riderMassKg = 55.0, riderHeightM = 1.62, ftpW = 0,
    )
    PouifteTheme {
        ProfilesScreen(
            state = ProfilesUiState(profiles = listOf(sampleProfile, bob, chloe), selectedId = 1),
            onSelect = {},
            onSave = { null },
            onDelete = {},
            onOpenSettings = {},
        )
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun TripsScreenPreview() {
    val frozen = TripEntity(
        id = 1, profileId = 1, name = "Via Natura", status = TripStatus.FROZEN.toString(),
        startLabel = "Clermont-Ferrand", endLabel = "Saint-Nectaire", router = "ors",
        totalDistanceM = 42_300.0, totalAscentM = 780.0, progressM = 18_200.0,
        mapBuild = "mbtiles 2026-11", createdAtMs = 1_762_000_000_000,
        frozenAtMs = 1_762_100_000_000, finishedAtMs = null,
    )
    val draft = frozen.copy(
        id = 2, name = "Boucle des lacs", status = TripStatus.DRAFT.toString(),
        startLabel = "Aydat", endLabel = "Murol", totalDistanceM = 28_100.0, totalAscentM = 410.0,
        progressM = 0.0, mapBuild = null, frozenAtMs = null,
    )
    val finished = frozen.copy(
        id = 3, name = "Les Dômes", status = TripStatus.FINISHED.toString(),
        startLabel = "Volvic", endLabel = "Puy de Dôme", totalDistanceM = 31_500.0,
        totalAscentM = 1_240.0, progressM = 31_500.0, finishedAtMs = 1_764_000_000_000,
    )
    PouifteTheme {
        TripsScreen(
            profileName = sampleProfile.name,
            state = TripsUiState(trips = listOf(frozen, draft, finished), keysMissing = false),
            onBack = {},
            onSearch = { emptyList() },
            onCreate = { _, _ -> },
            onStartPreparation = {},
            isOnMeteredNetwork = { false },
            onStartSession = {},
            onOpenPreview = {},
            onStartWorkout = {},
            onOpenHistory = {},
            onDelete = {},
        )
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun HistoryScreenPreview() {
    val context = LocalContext.current
    val viewModel = remember {
        HistoryViewModel(
            profile = sampleProfile,
            database = PouifteDatabase.buildInMemory(context),
            exportsDir = File(context.filesDir, "exports"),
        )
    }
    PouifteTheme {
        HistoryScreen(profileName = sampleProfile.name, viewModel = viewModel, onBack = {})
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun SettingsScreenPreview() {
    PouifteTheme {
        SettingsScreen(
            imageStepKm = 1.0,
            onImageStepChange = {},
            initialKeys = KeysStore.Keys(
                orsApiKey = "5b3ce9f6c8e4e0001c67f4example",
                mapillaryToken = "MLY|1234567890|example_token",
            ),
            onSaveKeys = { _, _ -> },
            onBack = {},
        )
    }
}

/** Lobby with all three devices awake: the begin button is enabled. */
@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun WakeUpScreenPreview() {
    PouifteTheme {
        WakeUpScreen(
            state = SessionUiState(
                trainerLink = LinkState(LinkStatus.OK, "Ready"),
                hrLink = LinkState(LinkStatus.OK, "Ready"),
                cadenceLink = LinkState(LinkStatus.OK, "90 rpm"),
            ),
            onBegin = {},
            onRescan = {},
            onCancel = {},
        )
    }
}

/** Lobby while the trainer is still being searched: the begin button stays disabled. */
@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun WakeUpScreenSearchingPreview() {
    PouifteTheme {
        WakeUpScreen(
            state = SessionUiState(
                trainerLink = LinkState(LinkStatus.SEARCHING, "Searching…"),
                hrLink = LinkState(LinkStatus.OK, "Ready"),
                cadenceLink = LinkState(LinkStatus.OK, "90 rpm"),
            ),
            onBegin = {},
            onRescan = {},
            onCancel = {},
        )
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun SessionSummaryScreenPreview() {
    PouifteTheme {
        SessionSummaryScreen(
            state = SessionUiState(
                lobby = false,
                finished = true,
                result = SessionResult(
                    profileId = 1,
                    distanceKm = 42.3,
                    movingTimeS = 5_402,
                    avgPowerW = 195,
                    warnings = listOf(
                        ThresholdWarning(
                            issue = ThresholdIssue.FTP_TOO_LOW,
                            suggestedValue = 235,
                            basedOnHistory = false,
                            message = "Au regard de cet entraînement, il est probable que ta FTP soit en " +
                                "réalité plus élevée : environ 235 W contre 210 W réglés.",
                        ),
                    ),
                ),
            ),
            onApply = { _, _, _ -> },
            onClose = {},
        )
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun WorkoutPickerScreenPreview() {
    PouifteTheme {
        WorkoutPickerScreen(ftpW = 250, onBack = {}, onStart = {})
    }
}
