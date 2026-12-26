package io.github.zglados.sunsetride

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import kotlin.math.abs

@Composable
fun Loading() = Box(Modifier.fillMaxSize().background(Background), contentAlignment = Alignment.Center) {
    Text("Reading your rides…", color = Soft)
}

@Composable
fun HomeScreen(
    data: AppData, live: Live?, goals: Goals, pauses: List<Pause>, records: Records, newBadges: List<Badge>, now: Instant,
    onAllow: () -> Unit, open: (Screen) -> Unit,
) {
    val fitness = fitness(data.rides, now, goals, pauses)
    val week = sevenDays(data.rides, now)
    Column(Modifier.fillMaxSize().background(Background)) {
        Header(fitness.phase)
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!data.available) item { Note("Health Connect is not available or needs an update on this phone.") }
            data.error?.let { item { Note(it) } }
            if (data.available && data.granted.none { it in HealthData.readPermissions }) {
                item {
                    Card("Connect your data", Mint) {
                        Text("Rides and weight come from Health Connect. They stay on this phone.", color = Ink)
                        Action("Allow access", main = true, onClick = onAllow)
                    }
                }
            }
            if (newBadges.isNotEmpty()) {
                item {
                    Card(if (newBadges.size == 1) "New badge" else "${newBadges.size} new badges", Sand, { open(Screen.RECORDS) }) {
                        Text(if (newBadges.size == 1) newBadges[0].title else "Tap to see what your rides have earned.", color = Ink)
                    }
                }
            }
            item {
                val (title, text) = when {
                    live != null -> (if (live.recording.paused) "Recording paused" else "Recording") to
                        "${number(live.recording.km, 1, "km")}, ${duration(live.recording.movingMillis / 60_000)}"
                    data.interrupted != null -> "Recording interrupted" to "Tap to go on or finish it."
                    else -> "Record a ride" to "Speed, distance and ride time with GPS"
                }
                Card(title, if (data.interrupted != null && live == null) Warn else Mint, { open(Screen.RECORD) }, { IconSpot(Icons.RECORD, Mint) }) {
                    Text(text, color = if (live != null) Ink else Soft)
                }
            }
            item { Heading("Fitness") }
            item { RideWorkout(fitness) { open(Screen.RIDES) } }
            item {
                val km = week.sumOf { it.km ?: 0.0 }
                Card("Weekly Distance", Rose, { open(Screen.DISTANCE) }, { Ring((km / goals.km).toFloat(), Rose, Icons.ROAD) }) {
                    Text("${number(km, 0, "").trim()} / ${goals.km} km", color = Ink)
                }
            }
            item {
                val weeks = weeksInARow(data.rides, now, goals, pauses)
                Card("Consistency", Violet, { open(Screen.CONSISTENCY) }, { Ring(weeks / 4f, Violet, Icons.CALENDAR) }) {
                    Text(if (weeks == 1) "1 week in a row" else "$weeks weeks in a row", color = Ink)
                }
            }
            item {
                Card("Records", Sand, { open(Screen.RECORDS) }, { IconSpot(Icons.TROPHY, Sand) }) {
                    Text(records.longest?.let { "Longest ride: ${number(it.km, 1, "km")}" } ?: "No rides yet", color = Ink)
                    Text("${records.earned.size} of ${records.badges.size} badges", color = Soft, fontSize = 14.sp)
                }
            }
            item { Heading("Body & Energy") }
            item {
                val trend = weightTrend(data.weighIns)
                Card("Weight", Sand, { open(Screen.WEIGHT) }, { IconSpot(Icons.SCALE, Sand) }) {
                    Text(trend.lastOrNull()?.let { number(it.average, 1, "kg") } ?: "No weigh-ins yet", color = Ink)
                    weightChange(trend)?.let { Text(changeText(it), color = Soft, fontSize = 14.sp) }
                }
            }
            item {
                Card("Calories burned", Ink) {
                    val kcal = week.mapNotNull { it.kcal }
                    Text(if (kcal.isEmpty()) "No data in the last 7 days" else number(kcal.sum(), 0, "kcal in 7 days"), color = Ink)
                }
            }
            item { Heading("Settings") }
            item {
                Card("Goals & widget", Ink, { open(Screen.GOALS) }, { IconSpot(Icons.TARGET, Ink) }) {
                    Text("${goals.km} km a week, ${goals.windowHours}-hour window, reminder", color = Soft)
                }
            }
            item {
                Card("Import & data", Ink, { open(Screen.DATA) }, { IconSpot(Icons.IMPORT, Ink) }) {
                    Text("Add old rides from Strava, check Health Connect", color = Soft)
                }
            }
            item {
                Text(
                    "Levels are game values from ride time and regularity, not a fitness measurement.",
                    color = Soft, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 20.dp),
                )
            }
        }
    }
}

fun changeText(kg: Double) = (if (kg < 0) "Down " else "Up ") + number(abs(kg), 1, "kg in 30 days")

@Composable
private fun IconSpot(icon: String, color: Color) =
    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) { LineIcon(icon, color, 36.dp) }

@Composable
private fun Header(phase: Phase) = Row(
    Modifier.fillMaxWidth().background(CardColor).statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val (text, color) = when (phase) {
        Phase.NONE -> "Waiting for your first ride" to Soft
        Phase.REST -> "Recovering" to Soft
        Phase.OPEN -> "Ready to ride" to Good
        Phase.MISSED -> "Out of rhythm" to Warn
        Phase.PAUSED -> "Taking a break" to Soft
    }
    Column(Modifier.weight(1f)) {
        Text("Rider", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text(text, color = color, fontWeight = FontWeight.Medium)
    }
    Canvas(Modifier.size(46.dp).clip(CircleShape).background(Color(0xFFD9D2D8))) {
        val u = size.width / 46
        drawOval(Color(0xFF57405F), Offset(5 * u, 32 * u), Size(36 * u, 28 * u))
        drawCircle(Color(0xFFC98F6D), 10 * u, Offset(23 * u, 24 * u))
        drawArc(Mint, 180f, 180f, true, Offset(11 * u, 8 * u), Size(25 * u, 26 * u))
        drawLine(Color(0xFF2C6B55), Offset(19 * u, 10 * u), Offset(17.5f * u, 20 * u), 2 * u)
        drawLine(Color(0xFF2C6B55), Offset(27 * u, 10 * u), Offset(28.5f * u, 20 * u), 2 * u)
    }
}

@Composable
private fun RideWorkout(fitness: Fitness, onClick: () -> Unit) {
    val phase = fitness.phase
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardColor).clickable(onClick = onClick).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ride Workout", color = Mint, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                Text("Level ${fitness.level}/4", color = Ink)
            }
            Ring(fitness.levelProgress, if (phase == Phase.REST || phase == Phase.PAUSED) Color.White else Mint, Icons.BIKE, Mint)
        }
        val open = phase == Phase.OPEN
        val color = if (open) Mint else Ink
        Column(
            Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(if (open) Mint.copy(alpha = .22f).compositeOver(CardColor) else Panel).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (phase) {
                        Phase.NONE -> "Ride at least ${Rules.MIN_MINUTES} minutes in a day to start."
                        Phase.REST -> "Workout complete.\nRest and recover."
                        Phase.OPEN -> "Workout window, ${timeLeft(fitness.left)} left"
                        Phase.MISSED -> "Window missed. Losing ${Rules.LOSS_PER_DAY.toInt()} points a day."
                        Phase.PAUSED -> "Paused since ${date(fitness.pausedSince!!, "EEE d MMM")}.\nYour level is safe."
                    },
                    color = color, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                )
                LineIcon(
                    when (phase) {
                        Phase.REST -> Icons.CLOCK
                        Phase.PAUSED -> Icons.PAUSE
                        else -> Icons.HOURGLASS
                    },
                    color, 22.dp,
                )
            }
            if (open) {
                val round = RoundedCornerShape(5.dp)
                Box(Modifier.fillMaxWidth().height(10.dp).clip(round).background(CardColor)) {
                    Box(Modifier.fillMaxWidth(fitness.windowLeft.coerceIn(0f, 1f)).fillMaxHeight().clip(round).background(Mint))
                }
            }
        }
    }
}
