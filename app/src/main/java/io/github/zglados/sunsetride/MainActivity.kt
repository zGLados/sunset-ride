package io.github.zglados.sunsetride

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Background = Color(0xFF1B191B)
internal val CardColor = Color(0xFF0B090B)
internal val Ink = Color(0xFFF3EFF2)
internal val Soft = Color(0xFFB3ABB1)
internal val Mint = Color(0xFF9CF0CE)
internal val Rose = Color(0xFFF7A6C3)
internal val Sand = Color(0xFFF3C98B)
internal val Warn = Color(0xFFFF9A5C)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val health = HealthData(applicationContext)
        setContent { TestScreen(health) }
    }
}

@Composable
private fun TestScreen(health: HealthData) {
    var reload by remember { mutableIntStateOf(0) }
    var granted by remember { mutableStateOf<Set<String>>(emptySet()) }
    var data by remember { mutableStateOf<Snapshot?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val available = remember(reload) { health.status() == HealthConnectClient.SDK_AVAILABLE }
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { reload++ }

    LaunchedEffect(reload) {
        if (!available) return@LaunchedEffect
        try {
            error = null
            granted = health.granted()
            data = health.load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "${e.javaClass.simpleName}: ${e.message}"
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Background).systemBarsPadding().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(Modifier.padding(top = 16.dp)) {
                Text("Health Connect test", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Shows what Sunset Ride can read. Read-only, no internet access: your data stays on this phone.",
                    color = Soft,
                )
            }
        }
        if (!available) {
            item { Note("Health Connect is not available or needs an update on this phone.") }
            return@LazyColumn
        }
        item {
            Card("Access", Mint) {
                val count = HealthData.readPermissions.count { it in granted }
                Line("Data types allowed", "$count of ${HealthData.readPermissions.size}")
                val history = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
                Line("Older than 30 days", if (history) "allowed" else "not allowed")
                Action("Allow access", main = true) { ask.launch(HealthData.requested) }
                Action("Read again") { reload++ }
            }
        }
        error?.let { item { Note(it) } }
        item { ImportSection(health, reload) }
        data?.let { snapshot ->
            item { Heading("Workouts, last 90 days (up to 20)") }
            when {
                snapshot.workouts == null -> item { Note("No access to workouts yet.") }
                snapshot.workouts.isEmpty() -> item { Note("Access works, but there are no workouts.") }
                else -> items(snapshot.workouts) { WorkoutCard(it) }
            }
            item { Heading("Weight, last 90 days (up to 30)") }
            when {
                snapshot.weighIns == null -> item { Note("No access to weight yet.") }
                snapshot.weighIns.isEmpty() -> item { Note("Access works, but there are no weigh-ins.") }
                else -> items(snapshot.weighIns) {
                    Card(number(it.kg, 1, "kg"), Sand) {
                        Line("When", date(it.time))
                        Line("From", it.source)
                    }
                }
            }
        }
        item { Text("", Modifier.padding(8.dp)) }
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

@Composable
internal fun Card(title: String, color: Color, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(CardColor, RoundedCornerShape(12.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = color, fontSize = 19.sp, fontWeight = FontWeight.Medium)
        content()
    }
}

@Composable
internal fun Action(label: String, main: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick = onClick,
    enabled = enabled,
    colors = ButtonDefaults.buttonColors(
        containerColor = if (main) Mint else Color(0xFF2B272B),
        contentColor = if (main) CardColor else Ink,
    ),
    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
) { Text(label) }

@Composable
internal fun Line(label: String, value: String) =
    Text("$label: $value", color = if (value == MISSING) Soft else Ink)

@Composable
private fun Heading(text: String) = Text(text, color = Soft, modifier = Modifier.padding(start = 6.dp, top = 10.dp))

@Composable
internal fun Note(text: String) = Card("Note", Warn) { Text(text, color = Ink) }

private const val MISSING = "not delivered"

internal fun number(value: Double?, digits: Int, unit: String) =
    value?.let { String.format(Locale.UK, "%.${digits}f %s", it, unit) } ?: MISSING

internal fun date(time: Instant): String =
    DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", Locale.UK).withZone(ZoneId.systemDefault()).format(time)

private fun typeName(type: Int) = when (type) {
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Bike ride"
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Indoor bike"
    ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Run"
    else -> "Workout (type $type)"
}
