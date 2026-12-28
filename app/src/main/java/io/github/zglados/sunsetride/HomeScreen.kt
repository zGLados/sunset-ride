package io.github.zglados.sunsetride

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
        Header(fitness.phase) { open(Screen.SETTINGS) }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 14.dp), // header and cards have the same color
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
            item {
                Card("Goals", Ink, { open(Screen.GOALS) }, { IconSpot(Icons.TARGET, Ink) }) {
                    val rides = if (goals.ridesPerWeek == 1) "1 ride" else "${goals.ridesPerWeek} rides"
                    Text("${goals.km} km and $rides a week, ${goals.windowHours}-hour window", color = Soft)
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
                Card("Calories burned", Sand, { open(Screen.CALORIES) }, { IconSpot(Icons.FLAME, Sand) }) {
                    val known = week.filter { it.kcal != null }
                    val sum = calories(known.sumOf { it.kcal ?: 0.0 }, known.any { it.kcalEstimated }, "kcal in 7 days")
                    Text(if (known.isEmpty()) "No data in the last 7 days" else sum, color = Ink)
                }
            }
            item {
                Text(
                    "Levels are game values from ride time and regularity, not a fitness measurement.",
                    color = Soft, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 20.dp),
                )
            }
        }
        RecordBar(live, data.interrupted != null) { open(Screen.RECORD) }
    }
}

/** Always in reach of the thumb. While a recording runs it shows how far it is. */
@Composable
private fun RecordBar(live: Live?, interrupted: Boolean, onClick: () -> Unit) {
    val ride = live?.recording
    val values = ride?.let { "${number(it.km, 1, "km")}, ${duration(it.movingMillis / 60_000)}" }
    val (text, color) = when {
        ride != null && ride.paused -> "Paused, $values" to Sand
        ride != null -> "Recording, $values" to Mint
        interrupted -> "Recording interrupted" to Warn
        else -> "Record a ride" to Mint
    }
    Row(
        Modifier.fillMaxWidth().background(Background).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(28.dp)).background(color).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(if (ride != null && ride.paused) Icons.PAUSE else Icons.RECORD, CardColor, 24.dp)
        Text(text, color = CardColor, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

fun changeText(kg: Double) = (if (kg < 0) "Down " else "Up ") + number(abs(kg), 1, "kg in 30 days")

@Composable
internal fun IconSpot(icon: String, color: Color) =
    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) { LineIcon(icon, color, 36.dp) }

@Composable
private fun Header(phase: Phase, onSettings: () -> Unit) = Row(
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
    Box(
        Modifier.padding(end = 8.dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onSettings)
            .semantics { contentDescription = "Settings" },
        contentAlignment = Alignment.Center,
    ) { LineIcon(Icons.SETTINGS, Soft, 26.dp) }
    Avatar()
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
