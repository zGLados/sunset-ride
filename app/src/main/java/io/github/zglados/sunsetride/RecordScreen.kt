package io.github.zglados.sunsetride

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Start, watch and finish a recording. [interrupted] is one that Android stopped. */
@Composable
fun RecordScreen(live: Live?, interrupted: Recording?, recordings: List<Recording>, onRoute: (Long) -> Unit, onChange: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { RideDatabase.get(context).recordings() }
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refused = !RecordingService.allowed(context)
        if (!refused) RecordingService.start(context)
    }
    val start = {
        // The notification is optional, the recording also runs without it.
        val wanted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) +
            if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
        if (RecordingService.allowed(context)) RecordingService.start(context) else ask.launch(wanted.toTypedArray())
    }
    Page(if (live == null) "Record a ride" else "Recording", onBack) {
        if (refused) {
            item {
                Card("Location needed", Warn) {
                    Text("A recording needs the precise location while it runs. It is not used at any other time and stays on this phone.", color = Ink)
                    Action("Open settings") {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    }
                }
            }
        }
        if (live != null) {
            item { LiveMap(live) }
            item { Values(live) }
            if (live.gps == Gps.OFF) {
                item {
                    Card("Location is turned off", Warn) {
                        Action("Turn it on") { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                    }
                }
            }
            item { Buttons(live.recording.paused) }
        } else if (interrupted != null) {
            item {
                Card("Recording interrupted", Warn) {
                    Line("Started", date(interrupted.start))
                    Line("Saved so far", "${number(interrupted.km, 1, "km")}, ${duration(roundedMinutes(interrupted.movingMillis))}")
                    Action("Go on", main = true, onClick = start)
                    Action("Finish with what is saved") {
                        scope.launch {
                            val state = interrupted.with(replay(dao.points(interrupted.id)))
                            dao.finish(state, dao.lastTime(interrupted.id) ?: interrupted.startMillis)
                            onChange()
                        }
                    }
                }
            }
        } else {
            item {
                Card("Ready", Mint) {
                    Text("Records distance, speed, ride time and climb with GPS, also with the screen off.", color = Ink)
                    Text(
                        "Still being tested: let Strava run as well. A ride recorded by both counts once. " +
                            "Rides recorded here do not appear in Strava.",
                        color = Soft,
                    )
                    Action("Start", main = true, onClick = start)
                }
            }
        }
        if (live == null && recordings.isNotEmpty()) {
            item { Heading("Recorded here") }
            items(recordings, key = { it.id }) { ride ->
                Saved(ride, { onRoute(ride.id) }) { scope.launch { dao.delete(ride.id); onChange() } }
            }
        }
    }
}

/** The way so far with the speed on it. */
@Composable
private fun LiveMap(live: Live) {
    val route by RecordingService.route.collectAsState()
    Box(Modifier.fillMaxWidth().height(320.dp)) {
        RideMap(route, follow = true, Modifier.fillMaxSize())
        Row(
            Modifier.padding(8.dp).background(CardColor.copy(alpha = .8f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(number(live.speed * 3.6, 1, "").trim(), color = Mint, fontSize = 56.sp, fontWeight = FontWeight.SemiBold)
            Text(" km/h", color = Soft, fontSize = 18.sp, modifier = Modifier.padding(bottom = 11.dp))
        }
    }
}

@Composable
private fun Values(live: Live) {
    val ride = live.recording
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val (status, color) = when {
        ride.paused -> "Paused" to Soft
        live.gps == Gps.OFF -> "No location" to Warn
        live.gps == Gps.SEARCHING -> "Searching for GPS" to Warn
        live.speed == 0.0 -> "Standing, ride time stopped" to Soft
        else -> "Riding" to Good
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardColor).padding(16.dp)) {
        Text(status, color = color, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 6.dp))
        Row {
            Value("Distance", number(ride.km, 2, "km"), Modifier.weight(1f))
            Value("Ride time", clock(ride.movingMillis), Modifier.weight(1f))
        }
        Row(Modifier.padding(top = 12.dp)) {
            val average = if (ride.movingMillis > 0) ride.meters / (ride.movingMillis / 1000.0) * 3.6 else 0.0
            Value("Average", number(average, 1, "km/h"), Modifier.weight(1f))
            Value("Climb (about)", number(ride.climbMeters, 0, "m"), Modifier.weight(1f))
        }
        Text("Since ${date(ride.start, "HH:mm")}, ${clock(now - ride.startMillis)} in total", color = Soft, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun Value(label: String, value: String, modifier: Modifier) = Column(modifier) {
    Text(label, color = Soft, fontSize = 14.sp)
    Text(value, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun Buttons(paused: Boolean) {
    val context = LocalContext.current
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) {
        if (sure) {
            delay(4000)
            sure = false
        }
    }
    Column {
        Action(if (paused) "Continue" else "Pause", main = paused) {
            RecordingService.send(context, if (paused) RecordingService.RESUME else RecordingService.PAUSE)
        }
        // Two taps, so a wet glove does not end the ride
        Action(if (sure) "Tap again to finish" else "Finish", main = sure) {
            if (sure) RecordingService.send(context, RecordingService.FINISH) else sure = true
        }
    }
}

@Composable
private fun Saved(ride: Recording, onRoute: () -> Unit, onDelete: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Card(date(ride.start), Ink) {
        val climb = if (ride.climbMeters >= 1) ", ${number(ride.climbMeters, 0, "m up")}" else ""
        Text("${number(ride.km, 1, "km")}, ${duration(roundedMinutes(ride.movingMillis))}$climb", color = Ink)
        Action("Show route", onClick = onRoute)
        Action(if (sure) "Tap again to delete" else "Delete") { if (sure) onDelete() else sure = true }
    }
}

/** For example 1:02:03 or 4:05. */
fun clock(millis: Long): String {
    val seconds = (millis / 1000).coerceAtLeast(0)
    val rest = "%02d".format(seconds % 60)
    return if (seconds < 3600) "${seconds / 60}:$rest" else "${seconds / 3600}:${"%02d".format(seconds / 60 % 60)}:$rest"
}
