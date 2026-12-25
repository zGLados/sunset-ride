package io.github.zglados.sunsetride

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** The game rules. Levels come from ride time and regularity; they are not a fitness measurement. */
object Rules {
    const val MIN_MINUTES = 15L
    const val REST_HOURS = 24L
    const val WINDOW_HOURS = 48L
    const val LOSS_PER_DAY = 4.0
    const val MINUTES_PER_POINT = 25.0
    const val GOAL_KM = 80.0
    const val RIDES_PER_WEEK = 2
}

enum class Phase { NONE, REST, OPEN, MISSED }

data class Fitness(
    val phase: Phase,
    /** 0 to 100 points; 25 points are one level. */
    val points: Double,
    /** Time until the current phase ends; zero when missed. */
    val left: Duration,
) {
    val level: Int get() = (points / 25).toInt().coerceIn(0, 3) + 1
    val levelProgress: Float get() = if (points >= 100) 1f else (points % 25 / 25).toFloat()
    /** How much of the workout window is left, 1 to 0. */
    val windowLeft: Float get() = left.toMinutes() / (Rules.WINDOW_HOURS * 60f)
}

private val Ride.end: Instant get() = start.plusSeconds(minutes * 60)

fun fitness(rides: List<Ride>, now: Instant): Fitness {
    val pause = Duration.ofHours(Rules.REST_HOURS + Rules.WINDOW_HOURS)
    var points = 0.0
    var last: Instant? = null
    fun loseUntil(time: Instant) {
        val over = last?.let { Duration.between(it, time).minus(pause) } ?: return
        if (!over.isNegative) points = (points - over.toMinutes() / 1440.0 * Rules.LOSS_PER_DAY).coerceAtLeast(0.0)
    }
    for (ride in rides.filter { it.minutes >= Rules.MIN_MINUTES && it.start <= now }.sortedBy { it.start }) {
        loseUntil(ride.start)
        points = (points + ride.minutes / Rules.MINUTES_PER_POINT).coerceAtMost(100.0)
        last = maxOf(last ?: ride.end, ride.end)
    }
    val end = last ?: return Fitness(Phase.NONE, 0.0, Duration.ZERO)
    loseUntil(now)
    val rest = Duration.between(now, end.plus(Duration.ofHours(Rules.REST_HOURS)))
    val open = Duration.between(now, end.plus(pause))
    return when {
        rest > Duration.ZERO -> Fitness(Phase.REST, points, rest)
        open > Duration.ZERO -> Fitness(Phase.OPEN, points, open)
        else -> Fitness(Phase.MISSED, points, Duration.ZERO)
    }
}

/** Rides in the 7 days that ended [weeksAgo] weeks ago. */
fun sevenDays(rides: List<Ride>, now: Instant, weeksAgo: Long = 0): List<Ride> {
    val end = now.minus(Duration.ofDays(7 * weeksAgo))
    val start = end.minus(Duration.ofDays(7))
    return rides.filter { it.start > start && it.start <= end }
}

fun weeksInARow(rides: List<Ride>, now: Instant): Int {
    val counting = rides.filter { it.minutes >= Rules.MIN_MINUTES }
    return generateSequence(0L) { it + 1 }
        .takeWhile { sevenDays(counting, now, it).size >= Rules.RIDES_PER_WEEK }.count()
}

enum class Metric(val label: String) { DISTANCE("Distance"), TIME("Time"), CALORIES("Calories") }

fun Ride.value(metric: Metric): Double = when (metric) {
    Metric.DISTANCE -> km ?: 0.0
    Metric.TIME -> minutes.toDouble()
    Metric.CALORIES -> kcal ?: 0.0
}

data class Bar(val label: String, val title: String, val value: Double, val rides: Int)

/** Totals of the last 8 calendar weeks (from Monday) or 6 months, oldest first. */
fun bars(rides: List<Ride>, now: Instant, monthly: Boolean, metric: Metric, zone: ZoneId): List<Bar> {
    val today = now.atZone(zone).toLocalDate()
    val short = DateTimeFormatter.ofPattern(if (monthly) "MMM" else "d MMM", Locale.UK)
    val long = DateTimeFormatter.ofPattern(if (monthly) "MMMM yyyy" else "'Week of' d MMM", Locale.UK)
    val first = if (monthly) today.withDayOfMonth(1) else today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return (if (monthly) 5L else 7L).downTo(0L).map { i ->
        val from = if (monthly) first.minusMonths(i) else first.minusWeeks(i)
        val to = if (monthly) from.plusMonths(1) else from.plusWeeks(1)
        val inside = rides.filter { it.start.atZone(zone).toLocalDate().let { day -> day >= from && day < to } }
        Bar(short.format(from), long.format(from), inside.sumOf { it.value(metric) }, inside.size)
    }
}

data class WeightPoint(val time: Instant, val kg: Double, val average: Double)

/** Each weigh-in with the mean of the 7 days before it, oldest first. */
fun weightTrend(weighIns: List<WeighIn>): List<WeightPoint> {
    val sorted = weighIns.sortedBy { it.time }
    return sorted.map { w ->
        val from = w.time.minus(Duration.ofDays(7))
        WeightPoint(w.time, w.kg, sorted.filter { it.time > from && it.time <= w.time }.map { it.kg }.average())
    }
}

/** Change of the average over about 30 days; null if there is no weigh-in from back then. */
fun weightChange(trend: List<WeightPoint>): Double? {
    val last = trend.lastOrNull() ?: return null
    val then = trend.lastOrNull { Duration.between(it.time, last.time).toDays() in 30..44 } ?: return null
    return last.average - then.average
}
