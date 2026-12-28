package io.github.zglados.sunsetride

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

private val Grid = Color(0xFF383338)

/** History behind the fitness cards and the calories. They differ in rule, colour and first metric. */
@Composable
fun RidesScreen(
    screen: Screen, rides: List<Ride>, goals: Goals, pauses: List<Pause>, now: Instant,
    onPauses: (List<Pause>) -> Unit, onRoute: (Long) -> Unit, onBack: () -> Unit,
) {
    val color = when (screen) {
        Screen.DISTANCE -> Rose
        Screen.CONSISTENCY -> Violet
        Screen.CALORIES -> Sand
        else -> Mint
    }
    val (title, rule) = when (screen) {
        Screen.DISTANCE -> "Weekly Distance" to "Goal: ${goals.km} km in 7 days."
        Screen.CONSISTENCY -> "Consistency" to "A week counts with at least ${if (goals.ridesPerWeek == 1) "1 ride" else "${goals.ridesPerWeek} rides"}."
        Screen.CALORIES -> "Calories burned" to "From Health Connect or the Strava import."
        else -> "Ride Workout" to "At least ${Rules.MIN_MINUTES} minutes of riding in a day complete the workout. After " +
            "${Rules.REST_HOURS} hours of rest a ${goals.windowHours}-hour window opens for the next ride. Stops do not count: without a " +
            "known riding time it is at most what the distance takes at ${Rules.SLOWEST_KMH.toInt()} km/h."
    }
    var monthly by remember { mutableStateOf(false) }
    var metric by remember(screen) {
        mutableStateOf(
            when (screen) {
                Screen.RIDES -> Metric.TIME
                Screen.CALORIES -> Metric.CALORIES
                else -> Metric.DISTANCE
            },
        )
    }
    Page(title, onBack) {
        item { Text(rule, color = Soft, modifier = Modifier.padding(horizontal = 6.dp)) }
        if (screen == Screen.RIDES && rides.isNotEmpty()) item { PauseCard(pauses, rides, now, onPauses) }
        item { Choice(listOf(false to "Weeks", true to "Months"), monthly) { monthly = it } }
        item { Choice(Metric.entries.map { it to it.label }, metric) { metric = it } }
        item { BarChart(bars(rides, now, monthly, metric, ZoneId.systemDefault()), metric, color) }
        if (metric == Metric.CALORIES && rides.any { it.kcalEstimated }) item {
            Text(
                "ca. = estimated from your weight, the distance and the ride time, because the ride came without calories.",
                color = Soft, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        item { Heading("Latest rides") }
        if (rides.isEmpty()) item { Text("No rides yet.", color = Ink, modifier = Modifier.padding(6.dp)) }
        items(rides.take(50)) { RideRow(it, onRoute) }
        val past = pauses.filter { it.end != null }.sortedByDescending { it.start }
        if (screen == Screen.RIDES && past.isNotEmpty()) {
            item { Heading("Past pauses") }
            items(past) { pause -> PastPause(pause) { onPauses(pauses - pause) } }
        }
    }
}

@Composable
private fun RideRow(ride: Ride, onRoute: (Long) -> Unit) = Column(
    (if (ride.recordingId != null) Modifier.clickable(role = Role.Button) { onRoute(ride.recordingId) } else Modifier).padding(horizontal = 6.dp),
) {
    Row {
        Text(
            ride.name ?: if (ride.indoor) "Indoor ride" else "Ride",
            color = Ink, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Text(ride.km?.let { number(it, 1, "km") } ?: "", color = Ink)
    }
    val details = listOfNotNull(
        date(ride.start, "EEE d MMM yyyy"), duration(ride.minutes),
        ride.countedMinutes.toLong().takeIf { it < ride.minutes }?.let { "${duration(it)} count" },
        ride.climbMeters?.let { number(it, 0, "m up") }, ride.kcal?.let { calories(it, ride.kcalEstimated) },
        "indoor".takeIf { ride.indoor }, "recorded here, tap for the route".takeIf { ride.recordingId != null },
    )
    Text(details.joinToString(), color = Soft, fontSize = 14.sp)
    HorizontalDivider(Modifier.padding(top = 10.dp), color = Grid)
}

private fun format(value: Double, metric: Metric, estimated: Boolean) = when (metric) {
    Metric.DISTANCE -> number(value, 0, "km")
    Metric.TIME -> duration(value.toLong())
    Metric.CALORIES -> calories(value, estimated)
}

@Composable
private fun BarChart(bars: List<Bar>, metric: Metric, color: Color) {
    var selected by remember(bars.size) { mutableIntStateOf(bars.lastIndex) }
    val max = bars.maxOf { it.value }.coerceAtLeast(1.0)
    fun text(b: Bar) = "${b.title}: ${format(b.value, metric, b.estimated)}, ${b.rides} ${if (b.rides == 1) "ride" else "rides"}"
    Column {
        Text(text(bars[selected]), color = Ink, fontWeight = FontWeight.Medium, modifier = Modifier.padding(6.dp))
        Row(Modifier.fillMaxWidth().height(160.dp)) {
            bars.forEachIndexed { i, bar ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().selectable(selected == i) { selected = i }
                        .semantics { contentDescription = text(bar) }.padding(horizontal = 4.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier.fillMaxWidth().fillMaxHeight((bar.value / max).toFloat()).alpha(if (selected == i) 1f else .55f)
                            .background(color, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                    )
                }
            }
        }
        HorizontalDivider(color = Grid)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            bars.forEachIndexed { i, bar ->
                // Week labels are wide: show every second one, always the latest.
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (bars.size <= 6 || (bars.lastIndex - i) % 2 == 0) {
                        Text(bar.label, color = Soft, fontSize = 12.sp, softWrap = false, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun WeightScreen(weighIns: List<WeighIn>, now: Instant, onBack: () -> Unit) {
    var days by remember { mutableIntStateOf(90) }
    val trend = remember(weighIns) { weightTrend(weighIns) }
    val visible = remember(trend, days, now) { trend.filter { Duration.between(it.time, now).toDays() < days } }
    Page("Weight", onBack) {
        val last = trend.lastOrNull()
        if (last == null) {
            item { Text("No weigh-ins yet. They appear here once your scale's app writes them to Health Connect.", color = Ink) }
            return@Page
        }
        item {
            Column(Modifier.padding(horizontal = 6.dp)) {
                Text(number(last.average, 1, "kg"), color = Ink, fontSize = 52.sp, fontWeight = FontWeight.SemiBold)
                Text("7-day average. " + (weightChange(trend)?.let { changeText(it) } ?: ""), color = Soft)
            }
        }
        item { Choice(listOf(30 to "30 days", 90 to "90 days", 365 to "1 year"), days) { days = it } }
        if (visible.isEmpty()) {
            item { Text("No weigh-ins in this period.", color = Ink, modifier = Modifier.padding(6.dp)) }
        } else {
            item { WeightChart(visible) }
        }
        item { Heading("Latest weigh-ins") }
        items(trend.takeLast(10).reversed()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), Arrangement.SpaceBetween) {
                Text(date(it.time), color = Soft)
                Text(number(it.kg, 1, "kg"), color = Ink, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun WeightChart(points: List<WeightPoint>) {
    var selected by remember(points) { mutableIntStateOf(points.lastIndex) }
    val measurer = rememberTextMeasurer()
    val labels = TextStyle(color = Soft, fontSize = 12.sp)
    val low = floor(points.minOf { minOf(it.kg, it.average) })
    val high = maxOf(ceil(points.maxOf { maxOf(it.kg, it.average) }), low + 1)
    val step = ceil((high - low) / 5).coerceAtLeast(1.0)
    val first = points.first().time.epochSecond
    val span = (points.last().time.epochSecond - first).coerceAtLeast(1)
    Column {
        val p = points[selected]
        Text(
            "${date(p.time, "d MMM")}: average ${number(p.average, 1, "kg")}, scale ${number(p.kg, 1, "kg")}",
            color = Ink, fontWeight = FontWeight.Medium, modifier = Modifier.padding(6.dp),
        )
        Canvas(
            Modifier.fillMaxWidth().height(210.dp)
                .semantics { contentDescription = "Weight trend, 7-day average as a line, single weigh-ins as dots" }
                .pointerInput(points) {
                    val left = 34.dp.toPx()
                    fun select(x: Float) {
                        val time = first + (x - left) / (size.width - left - 8.dp.toPx()) * span
                        selected = points.indices.minBy { abs(points[it].time.epochSecond - time) }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        select(down.position.x)
                        horizontalDrag(down.id) { select(it.position.x) }
                    }
                },
        ) {
            val left = 34.dp.toPx()
            val bottom = size.height - 26.dp.toPx()
            val top = 8.dp.toPx()
            fun x(w: WeightPoint) = left + (w.time.epochSecond - first).toFloat() / span * (size.width - left - 8.dp.toPx())
            fun y(kg: Double) = bottom - ((kg - low) / (high - low)).toFloat() * (bottom - top)
            var kg = low
            while (kg <= high) {
                drawLine(Grid, Offset(left, y(kg)), Offset(size.width, y(kg)), 1.dp.toPx())
                val label = measurer.measure(kg.toInt().toString(), labels)
                drawText(label, topLeft = Offset(0f, y(kg) - label.size.height / 2))
                kg += step
            }
            for (w in points) drawCircle(Soft.copy(alpha = .6f), 2.dp.toPx(), Offset(x(w), y(w.kg)))
            val line = Path()
            points.forEachIndexed { i, w -> if (i == 0) line.moveTo(x(w), y(w.average)) else line.lineTo(x(w), y(w.average)) }
            drawPath(line, Sand, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
            val mark = points[selected]
            drawLine(Soft, Offset(x(mark), top), Offset(x(mark), bottom), 1.dp.toPx())
            drawCircle(Background, 7.dp.toPx(), Offset(x(mark), y(mark.average)))
            drawCircle(Sand, 5.dp.toPx(), Offset(x(mark), y(mark.average)))
            val from = measurer.measure(date(points.first().time, "d MMM"), labels)
            val to = measurer.measure(date(points.last().time, "d MMM"), labels)
            drawText(from, topLeft = Offset(left, size.height - from.size.height))
            if (points.size > 1) drawText(to, topLeft = Offset(size.width - to.size.width, size.height - to.size.height))
        }
        Text("Line: 7-day average. Dots: single weigh-ins.", color = Soft, fontSize = 14.sp, modifier = Modifier.padding(6.dp))
    }
}
