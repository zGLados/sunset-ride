package io.github.zglados.sunsetride

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

enum class Screen { HOME, RECORD, RIDES, DISTANCE, CONSISTENCY, WEIGHT, RECORDS, CALORIES, GOALS, SETTINGS, REMINDER, DATA, BACKUP, MAP, ROUTE }

/** Everything the screens show, read once per refresh. */
data class AppData(
    val available: Boolean,
    val granted: Set<String>,
    val healthRides: List<HealthRide>,
    val imported: List<StravaRide>,
    val weighIns: List<WeighIn>,
    val error: String?,
    val recordings: List<Recording>,
    /** Started, but Android stopped it before the end. */
    val interrupted: Recording?,
) {
    val rides: List<Ride> = withEstimatedCalories(mergeRides(healthRides, imported, recordings), weighIns)
}

class MainActivity : ComponentActivity() {
    internal var screen by mutableStateOf(Screen.HOME)
    private var refresh by mutableIntStateOf(0)
    private var goOn = false
    private var routeId by mutableStateOf<Long?>(null)
    private var routeFrom = Screen.HOME

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val health = HealthData(applicationContext)
        val database = RideDatabase.get(this)
        val store = Store(this)
        if (savedInstanceState == null) openFrom(intent)
        setContent { App(health, database, store) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    /** A tap on the notification of a recording leads to its screen. */
    private fun openFrom(intent: Intent) {
        goOn = intent.action == RecordingService.GO_ON
        if (goOn || intent.action == RecordingService.START) screen = Screen.RECORD
    }

    override fun onResume() {
        super.onResume()
        if (goOn && RecordingService.allowed(this)) RecordingService.start(this, RecordingService.GO_ON)
        goOn = false
        refresh++ // new rides may have arrived in the meantime
    }

    @Composable
    private fun App(health: HealthData, database: RideDatabase, store: Store) {
        var data by remember { mutableStateOf<AppData?>(null) }
        var goals by remember { mutableStateOf(store.goals) }
        var autoGoals by remember { mutableStateOf(store.autoGoals) }
        var pauses by remember { mutableStateOf(store.pauses) }
        var reminder by remember { mutableStateOf(store.reminder) }
        var seenBadges by remember { mutableStateOf(store.seenBadges) }
        var now by remember { mutableStateOf(Instant.now()) }
        val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { refresh++ }

        val live by RecordingService.live.collectAsState()
        val recording = live != null
        // Only the running recording. On any other screen, and after the end, the phone is locked as usual.
        LaunchedEffect(recording, screen) { setShowWhenLocked(recording && screen == Screen.RECORD && store.overLockScreen) }
        LaunchedEffect(refresh, recording) {
            withContext(Dispatchers.IO) { Maps(applicationContext).update() } // a map may be ready
            val imported = database.strava().all()
            val recordings = database.recordings().finished()
            val interrupted = if (recording) null else database.recordings().unfinished()
            val available = health.status() == HealthConnectClient.SDK_AVAILABLE
            data = try {
                val granted = if (available) health.granted() else emptySet()
                AppData(available, granted, health.bikeRides(), imported, health.weighIns(), null, recordings, interrupted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.add("Cannot read Health Connect", e)
                // Keep what was read before, for example when Health Connect limits the reads.
                AppData(
                    available, data?.granted.orEmpty(), data?.healthRides.orEmpty(), imported,
                    data?.weighIns.orEmpty(), "Health Connect: ${e.message}", recordings, interrupted,
                )
            }
            data?.let { AppLog.add("App read ${it.healthRides.size} + ${it.imported.size} + ${it.recordings.size} rides, shows ${it.rides.size}") }
            pauses = store.pauses // a ride may have ended the pause in the background
            now = Instant.now()
        }
        LaunchedEffect(data, goals, autoGoals, pauses, reminder) {
            val current = data ?: return@LaunchedEffect
            store.goals = goals
            store.autoGoals = autoGoals
            // After a failed read the widget keeps its last known state.
            if (current.error == null) {
                val ended = endPauses(pauses, current.rides)
                if (ended != pauses) {
                    store.pauses = ended
                    pauses = ended
                    return@LaunchedEffect // runs again with the new pauses
                }
                val automatic = if (autoGoals) automaticGoals(current.rides, Instant.now(), pauses) else goals
                if (automatic != goals) {
                    goals = automatic
                    return@LaunchedEffect // runs again with the new goals
                }
                store.progress = progress(current.rides, Instant.now(), goals, pauses)
                store.widgetRides = WidgetRides.of(current.rides, Instant.now())
            }
            RideWidget.show(applicationContext)
            Reminders.plan(applicationContext)
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000)
                now = Instant.now()
            }
        }
        val home = { screen = Screen.HOME }
        val settings = { screen = Screen.SETTINGS }
        val allow = { ask.launch(health.permissionsToRequest()) }
        BackHandler(enabled = screen != Screen.HOME, onBack = if (screen in listOf(Screen.REMINDER, Screen.DATA, Screen.BACKUP, Screen.MAP)) settings else if (screen == Screen.ROUTE) ({ screen = routeFrom }) else home)

        val changePauses = { new: List<Pause> ->
            store.pauses = new
            pauses = new
            now = Instant.now()
        }
        val showRoute = { id: Long ->
            routeFrom = screen
            routeId = id
            screen = Screen.ROUTE
        }
        val d = data
        val records = remember(d, goals, pauses) { records(d?.rides.orEmpty(), goals, pauses, ZoneId.systemDefault()) }
        when {
            d == null -> Loading()
            screen == Screen.HOME -> HomeScreen(d, live, goals, pauses, records, records.earned.filter { it.id !in seenBadges }, now, allow) { screen = it }
            screen == Screen.RECORD -> RecordScreen(live, d.interrupted, d.recordings, showRoute, { refresh++ }, home)
            screen == Screen.WEIGHT -> WeightScreen(d.weighIns, now, home)
            screen == Screen.GOALS -> GoalsScreen(
                goals, autoGoals, d.rides, pauses, now, { goals = it; autoGoals = false }, { autoGoals = true }, home,
            )
            screen == Screen.REMINDER -> ReminderScreen(
                reminder, HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in d.granted, allow,
                { store.reminder = it; reminder = it }, settings,
            )
            screen == Screen.BACKUP -> BackupScreen(d, live != null, { store.backup }, { loaded ->
                // The saved values and those on the screen change together, or the old ones would be saved again
                store.backup = loaded.addedTo(store.backup)
                goals = store.goals
                autoGoals = store.autoGoals
                pauses = store.pauses
                reminder = store.reminder
                seenBadges = store.seenBadges
                refresh++
            }, settings)
            screen == Screen.RECORDS -> {
                RecordsScreen(records, home)
                LaunchedEffect(records) {
                    store.seenBadges = seenBadges + records.earned.map { it.id }
                    seenBadges = store.seenBadges
                }
            }
            screen == Screen.DATA -> DataScreen(d, health, allow, { refresh++ }, settings)
            screen == Screen.MAP -> MapScreen(settings)
            screen == Screen.ROUTE -> RouteScreen(d.recordings.firstOrNull { it.id == routeId }) { screen = routeFrom }
            screen == Screen.SETTINGS -> SettingsScreen(d, { screen = it }, home)
            else -> RidesScreen(screen, d.rides, goals, pauses, now, changePauses, showRoute, home)
        }
    }
}
