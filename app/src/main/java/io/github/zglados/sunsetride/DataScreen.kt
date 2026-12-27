package io.github.zglados.sunsetride

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import kotlinx.coroutines.CancellationException

/** Import, access and the raw values each app delivers. */
@Composable
fun DataScreen(app: AppData, health: HealthData, onAllow: () -> Unit, onChange: () -> Unit, onBack: () -> Unit) {
    var raw by remember { mutableStateOf<Snapshot?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(app) {
        if (!app.available) return@LaunchedEffect
        try {
            raw = health.load()
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "${e.javaClass.simpleName}: ${e.message}"
        }
    }
    Page("Import & Health Connect", onBack, "Settings") {
        item { ImportSection(app.imported, app.healthRides, app.rides, onChange) }
        item {
            Card("Health Connect", Mint) {
                val count = HealthData.readPermissions.count { it in app.granted }
                Line("Data types allowed", "$count of ${HealthData.readPermissions.size}")
                val history = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in app.granted
                Line("Older than 30 days", if (history) "allowed" else "not allowed")
                Action("Change access", onClick = onAllow)
                Action("Read again", onClick = onChange)
            }
        }
        error?.let { item { Note(it) } }
        raw?.let { rawData(it) }
    }
}

private fun LazyListScope.rawData(raw: Snapshot) {
    item { Heading("Delivered workouts, last 90 days (up to 20)") }
    when {
        raw.workouts == null -> item { Note("No access to workouts yet.") }
        raw.workouts.isEmpty() -> item { Note("Access works, but there are no workouts.") }
        else -> items(raw.workouts) { WorkoutCard(it) }
    }
    item { Heading("Delivered weigh-ins, last 90 days (up to 30)") }
    when {
        raw.weighIns == null -> item { Note("No access to weight yet.") }
        raw.weighIns.isEmpty() -> item { Note("Access works, but there are no weigh-ins.") }
        else -> items(raw.weighIns) {
            Card(number(it.kg, 1, "kg"), Sand) {
                Line("When", date(it.time))
                Line("From", it.source)
            }
        }
    }
}

@Composable
private fun WorkoutCard(w: Workout) = Card(typeName(w.type), Mint) {
    Line("When", date(w.start))
    Line("From", w.source)
    w.title?.let { Line("Title", it) }
    Line("Duration", "${w.minutes} min")
    Line("Distance", number(w.km, 1, "km"))
    Line("Climbed", number(w.climbMeters, 0, "m"))
    Line("Total calories", number(w.totalKcal, 0, "kcal"))
    Line("Active calories", number(w.activeKcal, 0, "kcal"))
    Line("Speed", w.speedSamples?.let { "$it samples" } ?: MISSING)
    Line("Heart rate", w.heartRateSamples?.let { "$it samples" } ?: MISSING)
    Line("Route", if (w.hasRoute) "available" else MISSING)
}

private fun typeName(type: Int) = when (type) {
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Bike ride"
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Indoor bike"
    ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Run"
    else -> "Workout (type $type)"
}
