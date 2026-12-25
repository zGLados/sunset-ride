package io.github.zglados.sunsetride

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.Instant

enum class Screen { HOME, RIDES, DISTANCE, CONSISTENCY, WEIGHT, GOALS, DATA }

/** Everything the screens show, read once per refresh. */
data class AppData(
    val available: Boolean,
    val granted: Set<String>,
    val healthRides: List<HealthRide>,
    val imported: List<StravaRide>,
    val weighIns: List<WeighIn>,
    val error: String?,
) {
    val rides: List<Ride> = mergeRides(healthRides, imported)
}

class MainActivity : ComponentActivity() {
    internal var screen by mutableStateOf(Screen.HOME)
    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val health = HealthData(applicationContext)
        val dao = RideDatabase.get(this).strava()
        val store = Store(this)
        setContent { App(health, dao, store) }
    }

    override fun onResume() {
        super.onResume()
        refresh++ // new rides may have arrived in the meantime
    }

    @Composable
    private fun App(health: HealthData, dao: StravaRideDao, store: Store) {
        var data by remember { mutableStateOf<AppData?>(null) }
        var goals by remember { mutableStateOf(store.goals) }
        var now by remember { mutableStateOf(Instant.now()) }
        val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { refresh++ }

        LaunchedEffect(refresh) {
            val imported = dao.all()
            val available = health.status() == HealthConnectClient.SDK_AVAILABLE
            data = try {
                val granted = if (available) health.granted() else emptySet()
                AppData(available, granted, health.bikeRides(), imported, health.weighIns(), null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep what was read before, for example when Health Connect limits the reads.
                AppData(
                    available, data?.granted.orEmpty(), data?.healthRides.orEmpty(), imported,
                    data?.weighIns.orEmpty(), "Health Connect: ${e.message}",
                )
            }
            now = Instant.now()
        }
        LaunchedEffect(data, goals) {
            val current = data ?: return@LaunchedEffect
            store.goals = goals
            // After a failed read the widget keeps its last known state.
            if (current.error == null) store.progress = progress(current.rides, Instant.now(), goals)
            RideWidget.show(applicationContext)
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000)
                now = Instant.now()
            }
        }
        val home = { screen = Screen.HOME }
        val allow = { ask.launch(health.permissionsToRequest()) }
        BackHandler(enabled = screen != Screen.HOME, onBack = home)

        val d = data
        when {
            d == null -> Loading()
            screen == Screen.HOME -> HomeScreen(d, goals, now, allow) { screen = it }
            screen == Screen.WEIGHT -> WeightScreen(d.weighIns, now, home)
            screen == Screen.GOALS -> GoalsScreen(goals, d.rides, now, HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in d.granted, allow, { goals = it }, home)
            screen == Screen.DATA -> DataScreen(d, health, allow, { refresh++ }, home)
            else -> RidesScreen(screen, d.rides, goals, now, home)
        }
    }
}
