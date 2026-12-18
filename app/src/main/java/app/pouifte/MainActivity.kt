package app.pouifte

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.pouifte.data.AppLanguage
import app.pouifte.data.KeysStore
import app.pouifte.data.LowZoomFill
import app.pouifte.data.ProfileEntity
import app.pouifte.data.ProfileRepository
import app.pouifte.data.SettingsStore
import app.pouifte.data.TripRepository
import app.pouifte.ui.settings.SettingsScreen
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.service.SessionService
import app.pouifte.service.TripPrepareService
import app.pouifte.ui.session.SessionScreen
import app.pouifte.ui.history.HistoryScreen
import app.pouifte.ui.history.HistoryViewModel
import app.pouifte.ui.profiles.ProfilesScreen
import app.pouifte.ui.profiles.ProfilesViewModel
import app.pouifte.ui.trips.TripsScreen
import app.pouifte.ui.trips.TripsViewModel
import app.pouifte.ui.trips.SessionTotals
import app.pouifte.domain.workout.ThresholdIssue
import app.pouifte.domain.workout.WorkoutDifficulty
import app.pouifte.ui.workout.WorkoutPickerScreen
import app.pouifte.ui.trips.TripPreviewData
import app.pouifte.ui.trips.TripPreviewScreen
import app.pouifte.ui.trips.computeTripStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    private val app get() = application as PouifteApp
    private val profileRepository get() = app.profileRepository
    private val tripRepository get() = app.tripRepository
    private val keysStore get() = app.keysStore

    /** True while the activity is shown in the small floating window. */
    private var inPip by androidx.compose.runtime.mutableStateOf(false)

    private val pipParams = android.app.PictureInPictureParams.Builder()
        .setAspectRatio(android.util.Rational(16, 9))
        .setAutoEnterEnabled(true) // API 31+, the app needs 33: Home slides the ride into a window

    /** Called by the session route: the window may only shrink while a ride is on screen. */
    private fun setPipAllowed(allowed: Boolean) {
        setPictureInPictureParams(pipParams.setAutoEnterEnabled(allowed).build())
    }

    private fun enterPipNow() {
        enterPictureInPictureMode(pipParams.build())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Launcher icon on the night violet background, while the app itself starts up. The
        // starting theme hands over to Theme.Pouifte, which keeps the dark window and bars.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        addOnPictureInPictureModeChangedListener { info -> inPip = info.isInPictureInPictureMode }
        // MapLibre must be initialized before any MapView is created (hard crash otherwise). Done
        // here rather than in Application so JVM tests never load the native library.
        org.maplibre.android.MapLibre.getInstance(this)
        lifecycleScope.launch { app.tripRepository.repairOrphanedPreparations() }
        // Every screen starts with a dark (night violet) header: light status bar icons everywhere.
        // The navigation bar follows the system theme; ride screens override it (LightNavigationIcons).
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            PouifteTheme { PouifteNav() }
        }
    }

    /** Trip row, frozen route, places and finished sessions, reduced to the preview's statistics. */
    private fun loadTripPreview(tripId: Long): TripPreviewData? = runBlocking {
        val trip = tripRepository.get(tripId) ?: return@runBlocking null
        val route = tripRepository.files.loadRoute(tripId) ?: return@runBlocking null
        // Older trips lack the low zoom tiles around the corridor: fetch them once, skip if offline.
        runCatching { LowZoomFill.ensure(tripRepository.files, tripId, route) }
            .onFailure { android.util.Log.w("TripPreview", "low zoom fill skipped: ${it.message}") }
        val sessions = app.database.sessionDao().finishedSessionsForTrip(tripId)
            .map { SessionTotals(it.movingTimeS, it.distanceM) }
        val stats = computeTripStats(route, tripRepository.files.loadPlaces(tripId), trip.progressM, sessions)
        TripPreviewData(trip, route, stats, tripRepository.files.mapFile(tripId).absolutePath)
    }

    @Composable
    private fun PouifteNav() {
        val navController = rememberNavController()
        // The interface language is a profile setting: follow the last used profile (the one just
        // selected, or the one edited). "system" hands the choice back to Android.
        LaunchedEffect(Unit) {
            kotlinx.coroutines.flow.combine(
                profileRepository.observeProfiles,
                profileRepository.observeLastProfileId,
            ) { profiles, lastId -> profiles.firstOrNull { it.id == lastId }?.language }
                .map { AppLanguage.normalize(it) }
                .distinctUntilChanged()
                .collect { AppLanguage.apply(this@MainActivity, it) }
        }
        NavHost(navController, startDestination = "profiles") {
            composable("profiles") {
                val profilesViewModel: ProfilesViewModel =
                    viewModel(factory = ProfilesViewModel.Factory(profileRepository))
                val state by profilesViewModel.state.collectAsStateWithLifecycle()
                ProfilesScreen(
                    state = state,
                    onSelect = { profile ->
                        profilesViewModel.select(profile)
                        navController.navigate("trips/${profile.id}")
                    },
                    onSave = { profilesViewModel.save(it) },
                    onOpenSettings = { navController.navigate("settings") },
                    onDelete = { profile ->
                        lifecycleScope.launch {
                            // Room cascades the trip rows; their files must go the same way,
                            // so collect the trips before deleting the profile.
                            val trips = app.database.tripDao().observeForProfile(profile.id).first()
                            profileRepository.delete(profile)
                            trips.forEach { tripRepository.files.delete(it.id) }
                        }
                    },
                )
            }
            composable(
                "session/{tripId}/{profileId}?workout={workout}&difficulty={difficulty}",
                arguments = listOf(
                    androidx.navigation.navArgument("workout") {
                        type = androidx.navigation.NavType.StringType
                        defaultValue = ""
                    },
                    androidx.navigation.navArgument("difficulty") {
                        type = androidx.navigation.NavType.StringType
                        defaultValue = WorkoutDifficulty.NORMAL.key
                    },
                ),
            ) { entry ->
                val navWorkout = entry.arguments?.getString("workout").orEmpty()
                val navDifficulty = WorkoutDifficulty.fromKey(entry.arguments?.getString("difficulty"))
                val navTripId = entry.arguments?.getString("tripId")?.toLongOrNull() ?: return@composable
                val navProfileId = entry.arguments?.getString("profileId")?.toLongOrNull() ?: return@composable
                val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
                ) { grants ->
                    if (grants.values.all { it }) {
                        SessionService.start(this@MainActivity, navTripId, navProfileId, navWorkout, navDifficulty)
                    }
                }
                // Specification: the screen stays on during a ride.
                DisposableEffect(Unit) {
                    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    onDispose {
                        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
                DisposableEffect(Unit) {
                    setPipAllowed(true)
                    onDispose { setPipAllowed(false) }
                }
                val sessionState by app.sessionStateFlow.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) {
                    val needed = listOf(
                        android.Manifest.permission.BLUETOOTH_SCAN,
                        android.Manifest.permission.BLUETOOTH_CONNECT,
                    ).filter {
                        // Context.checkSelfPermission (API 23+) avoids pulling androidx.core in.
                        checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    }
                    if (needed.isEmpty()) {
                        SessionService.start(this@MainActivity, navTripId, navProfileId, navWorkout, navDifficulty)
                    } else permissionLauncher.launch(needed.toTypedArray())
                }
                SessionScreen(
                    state = sessionState,
                    pip = inPip,
                    onEnterPip = { enterPipNow() },
                    onBegin = { SessionService.command(this@MainActivity, SessionService.ACTION_BEGIN) },
                    onRescan = { SessionService.command(this@MainActivity, SessionService.ACTION_RESCAN) },
                    onPause = { SessionService.command(this@MainActivity, SessionService.ACTION_PAUSE) },
                    onResume = { SessionService.command(this@MainActivity, SessionService.ACTION_RESUME) },
                    onEnd = {
                        SessionService.command(this@MainActivity, SessionService.ACTION_END)
                        // A ride in progress ends on its summary screen; the wake-up screen just closes.
                        if (sessionState.lobby) navController.popBackStack()
                    },
                    onApplyThreshold = { profileId, issue, value ->
                        lifecycleScope.launch {
                            val profile = app.database.profileDao().getById(profileId) ?: return@launch
                            runCatching {
                                profileRepository.upsert(
                                    if (issue == ThresholdIssue.MAX_HR_TOO_LOW) {
                                        profile.copy(maxHeartRateBpm = value)
                                    } else {
                                        profile.copy(ftpW = value)
                                    },
                                )
                            }
                        }
                    },
                    onClose = { navController.popBackStack() },
                )
            }
            composable("workouts/{tripId}/{profileId}") { entry ->
                val wTripId = entry.arguments?.getString("tripId")?.toLongOrNull() ?: return@composable
                val wProfileId = entry.arguments?.getString("profileId")?.toLongOrNull() ?: return@composable
                val profilesViewModel: ProfilesViewModel =
                    viewModel(factory = ProfilesViewModel.Factory(profileRepository))
                val profilesState by profilesViewModel.state.collectAsStateWithLifecycle()
                WorkoutPickerScreen(
                    ftpW = profilesState.profiles.firstOrNull { it.id == wProfileId }?.ftpW ?: 0,
                    onBack = { navController.popBackStack() },
                    onStart = { workout ->
                        navController.navigate(
                            "session/$wTripId/$wProfileId?workout=${workout.id}&difficulty=${workout.difficulty.key}",
                        )
                    },
                )
            }
            composable("preview/{tripId}/{profileId}") { entry ->
                val previewTripId = entry.arguments?.getString("tripId")?.toLongOrNull() ?: return@composable
                val previewProfileId = entry.arguments?.getString("profileId")?.toLongOrNull() ?: return@composable
                val data by androidx.compose.runtime.produceState<TripPreviewData?>(null, previewTripId) {
                    value = withContext(Dispatchers.IO) { loadTripPreview(previewTripId) }
                }
                TripPreviewScreen(
                    data = data,
                    onBack = { navController.popBackStack() },
                    onRide = { trip -> navController.navigate("session/${trip.id}/$previewProfileId") },
                    onWorkout = { trip -> navController.navigate("workouts/${trip.id}/$previewProfileId") },
                )
            }
            composable("settings") {
                val step by app.settings.observeImageStepKm
                    .collectAsStateWithLifecycle(initialValue = SettingsStore.DEFAULT_IMAGE_STEP_KM)
                SettingsScreen(
                    imageStepKm = step,
                    onImageStepChange = { lifecycleScope.launch { app.settings.setImageStepKm(it) } },
                    initialKeys = remember { app.keysStore.loadRaw() },
                    onSaveKeys = { ors, mapillary -> app.keysStore.save(ors, mapillary) },
                    onBack = { navController.popBackStack() },
                )
            }
            composable("history/{profileId}") { entry ->
                val historyProfileId = entry.arguments?.getString("profileId")?.toLongOrNull() ?: return@composable
                val profilesViewModel: ProfilesViewModel =
                    viewModel(factory = ProfilesViewModel.Factory(profileRepository))
                val profilesState by profilesViewModel.state.collectAsStateWithLifecycle()
                val profile = profilesState.profiles.firstOrNull { it.id == historyProfileId }
                if (profile != null) {
                    val historyViewModel: HistoryViewModel = viewModel(
                        factory = HistoryViewModel.Factory(
                            profile,
                            app.database,
                            java.io.File(filesDir, "exports"),
                        ),
                    )
                    HistoryScreen(
                        profileName = profile.name,
                        viewModel = historyViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable("trips/{profileId}") { entry ->
                val profileId = entry.arguments?.getString("profileId")?.toLongOrNull() ?: return@composable
                val profilesViewModel: ProfilesViewModel =
                    viewModel(factory = ProfilesViewModel.Factory(profileRepository))
                val profilesState by profilesViewModel.state.collectAsStateWithLifecycle()
                val profile = profilesState.profiles.firstOrNull { it.id == profileId }
                val tripsViewModel: TripsViewModel = remember(profileId) {
                    // remember + manual construction: the profile list is small and cached.
                    TripsViewModel(
                        profile ?: ProfileEntity(
                            id = profileId, name = "?", riderMassKg = 75.0,
                            riderHeightM = 1.75, createdAtMs = 0,
                        ),
                        tripRepository,
                        keysStore,
                    )
                }
                val tripsState by tripsViewModel.state.collectAsStateWithLifecycle()
                TripsScreen(
                    profileName = profile?.name ?: "?",
                    state = tripsState,
                    onBack = { navController.popBackStack() },
                    onSearch = { tripsViewModel.search(it) },
                    onCreate = { start, end ->
                        tripsViewModel.createTrip(start, end) { /* trip appears in the list */ }
                    },
                    onStartPreparation = { trip ->
                        TripPrepareService.start(this@MainActivity, trip.id)
                    },
                    isOnMeteredNetwork = {
                        getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered
                    },
                    onStartSession = { trip -> navController.navigate("session/${trip.id}/$profileId") },
                    onStartWorkout = { trip -> navController.navigate("workouts/${trip.id}/$profileId") },
                    onOpenPreview = { trip -> navController.navigate("preview/${trip.id}/$profileId") },
                    onOpenHistory = { navController.navigate("history/$profileId") },
                    onDelete = { tripsViewModel.delete(it) },
                )
            }
        }
    }

}
