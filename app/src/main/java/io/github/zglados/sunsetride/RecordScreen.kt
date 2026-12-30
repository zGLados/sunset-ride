package io.github.zglados.sunsetride

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    if (live != null) {
        RunningScreen(live, onBack)
        return
    }
    Page("Record a ride", onBack) {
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
        if (interrupted != null) {
            item {
                Card("Recording interrupted", Warn) {
                    Line("Started", date(interrupted.start))
                    Line("Saved so far", "${number(interrupted.km, 1, "km")}, ${duration(roundedMinutes(interrupted.movingMillis))}")
                    Action("Go on", main = true, onClick = start)
                    Action("Finish with what is saved") {
                        scope.launch {
                            val state = interrupted.finishedWith(replay(dao.points(interrupted.id)))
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
        if (recordings.isNotEmpty()) {
            item { Heading("Recorded here") }
            items(recordings, key = { it.id }) { ride ->
                Saved(ride, { onRoute(ride.id) }) { scope.launch { dao.delete(ride.id); onChange() } }
            }
        }
    }
}

/** Made for a quick look at the handlebar: big numbers, the map in the space that is left, and the buttons always in the same place. */
@Composable
private fun RunningScreen(live: Live, onBack: () -> Unit) = BoxWithConstraints(
    Modifier.fillMaxSize().background(Background).systemBarsPadding().padding(horizontal = 14.dp).padding(bottom = 10.dp),
) {
    val route by RecordingService.route.collectAsState()
    val gap = Arrangement.spacedBy(10.dp)
    if (maxWidth > maxHeight) {
        val scale = minOf(maxWidth / 2 / 384.dp, maxHeight / 430.dp)
        Row(horizontalArrangement = gap) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = gap) {
                Status(live, onBack)
                Numbers(live, scale)
                Buttons(live)
            }
            RideMap(route, follow = true, Modifier.weight(1f).fillMaxHeight().padding(top = 10.dp))
        }
    } else {
        val scale = minOf(maxWidth / 384.dp, maxHeight / 700.dp)
        Column(verticalArrangement = gap) {
            Status(live, onBack)
            Numbers(live, scale)
            RideMap(route, follow = true, Modifier.weight(1f).fillMaxWidth())
            Buttons(live)
        }
    }
}

@Composable
private fun Status(live: Live, onBack: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val (status, color) = when {
        live.recording.paused -> "Paused" to Soft
        live.gps == Gps.OFF -> "No location" to Warn
        live.gps == Gps.SEARCHING -> "Searching for GPS" to Warn
        live.speed == 0.0 -> "Standing, time stopped" to Soft
        else -> "Riding" to Good
    }
    BackButton("Fitness", onBack)
    Text(status, color = color, fontSize = 18.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(end = 6.dp))
}

/** [scale] fits the numbers to the screen. */
@Composable
private fun Numbers(live: Live, scale: Float) {
    val ride = live.recording
    val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardColor).padding(horizontal = 16.dp, vertical = 12.dp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(card) { Big(number(live.speed * 3.6, 1, "").trim(), "km/h", 128 * scale, Mint, FontWeight.SemiBold) }
        Column(card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                Value("Distance", number(ride.km, if (ride.km < 100) 2 else 1, "").trim(), "km", scale, Modifier.weight(1f))
                Value("Ride time", clock(ride.movingMillis), "", scale, Modifier.weight(1f))
            }
            Row {
                Value("Average", number(averageKmh(ride), 1, "").trim(), "km/h", scale, Modifier.weight(1f))
                Value("Climb (about)", number(ride.climbMeters, 0, "").trim(), "m", scale, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Value(label: String, value: String, unit: String, scale: Float, modifier: Modifier) = Column(modifier) {
    Text(label, color = Soft, fontSize = 16.sp)
    // From 10 hours on there are more digits than space
    Big(value, unit, (if (value.length > 7) 40 else 48) * scale, Ink, FontWeight.Medium)
}

/** [size] in dp: already as big as the space allows, so a larger system font must not push it off the screen. */
@Composable
private fun Big(value: String, unit: String, size: Float, color: Color, weight: FontWeight) = Row {
    val density = LocalDensity.current
    fun sp(dp: Float) = with(density) { dp.dp.toSp() }
    Text(
        value, color = color, fontSize = sp(size), lineHeight = sp(size), fontWeight = weight, softWrap = false, maxLines = 1,
        modifier = Modifier.alignByBaseline(),
    )
    if (unit.isNotEmpty()) {
        Text(" $unit", color = Soft, fontSize = sp(if (size > 80) 24f else 18f), softWrap = false, maxLines = 1, modifier = Modifier.alignByBaseline())
    }
}

@Composable
private fun Buttons(live: Live) {
    val context = LocalContext.current
    val paused = live.recording.paused
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) {
        if (sure) {
            delay(4000)
            sure = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (live.gps == Gps.OFF) {
            Action("Turn on location", main = true) { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigAction(if (paused) "Continue" else "Pause", main = paused, Modifier.weight(1f)) {
                RecordingService.send(context, if (paused) RecordingService.RESUME else RecordingService.PAUSE)
            }
            // Two taps, so a wet glove does not end the ride
            BigAction(if (sure) "Tap again" else "Finish", main = sure, Modifier.weight(1f)) {
                if (sure) RecordingService.send(context, RecordingService.FINISH) else sure = true
            }
        }
    }
}

@Composable
private fun BigAction(label: String, main: Boolean, modifier: Modifier, onClick: () -> Unit) = Button(
    onClick = onClick,
    colors = ButtonDefaults.buttonColors(containerColor = if (main) Mint else Panel, contentColor = if (main) CardColor else Ink),
    modifier = modifier.heightIn(min = 64.dp),
) { Text(label, fontSize = 20.sp) }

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
