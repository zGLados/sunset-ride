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
    /** For all rides of a day together. */
    const val MIN_MINUTES = 15L
    const val SLOWEST_KMH = 12.0
    const val REST_HOURS = 24L
    const val LOSS_PER_DAY = 4.0
    const val MINUTES_PER_POINT = 25.0
}

/** What the user can change on the goals screen. */
data class Goals(val km: Int = 80, val windowHours: Int = 48, val ridesPerWeek: Int = 2) {
    companion object {
        val KM = 10..500
        val WINDOW = 24..168
        val RIDES = 1..7
    }
}

enum class Phase { NONE, REST, OPEN, MISSED, PAUSED }

data class Fitness(
    val phase: Phase,
    /** 0 to 100 points; 25 points are one level. */
    val points: Double,
    /** When the current phase ends; null without a ride and when the window is missed. */
    val until: Instant?,
    /** Time until then. */
    val left: Duration,
    /** How much of the workout window is left, 1 to 0. */
    val windowLeft: Float,
    /** Start of the running pause. */
    val pausedSince: Instant? = null,
) {
    val level: Int get() = levelOf(points)
    val levelProgress: Float get() = if (points >= 100) 1f else (points % 25 / 25).toFloat()
}

fun levelOf(points: Double) = (points / 25).toInt().coerceIn(0, 3) + 1

/** Points right after the last counting ride. Enough to know the level at any later time. */
data class Progress(val points: Double, val lastEnd: Instant?) {
    fun at(now: Instant, goals: Goals, pauses: List<Pause> = emptyList()): Fitness {
        val points = pointsAt(now, goals, pauses)
        if (lastEnd == null) return Fitness(Phase.NONE, 0.0, null, Duration.ZERO, 0f)
        pauses.firstOrNull { it.end == null }?.let {
            return Fitness(Phase.PAUSED, points, null, Duration.ZERO, 0f, it.start)
        }
        val (restEnd, windowEnd) = window(goals, pauses)!!
        val phase = when {
            now < restEnd -> Phase.REST
            now < windowEnd -> Phase.OPEN
            else -> Phase.MISSED
        }
        val until = when (phase) {
            Phase.REST -> restEnd
            Phase.OPEN -> windowEnd
            else -> null
        }
        return Fitness(
            phase, points, until, until?.let { Duration.between(now, it) } ?: Duration.ZERO,
            (Duration.between(now, windowEnd).toMinutes() / (goals.windowHours * 60f)).coerceIn(0f, 1f),
        )
    }

    /** Start and end of the workout window after the last ride; only meaningful without a running pause. */
    fun window(goals: Goals, pauses: List<Pause>): Pair<Instant, Instant>? = lastEnd?.let {
        afterActive(it, Duration.ofHours(Rules.REST_HOURS), pauses) to
            afterActive(it, Duration.ofHours(Rules.REST_HOURS + goals.windowHours), pauses)
    }

    fun pointsAt(time: Instant, goals: Goals, pauses: List<Pause> = emptyList()): Double {
        val end = lastEnd ?: return points
        val over = activeTime(end, time, pauses).minus(Duration.ofHours(Rules.REST_HOURS + goals.windowHours))
        if (over.isNegative) return points
        return (points - over.toMinutes() / 1440.0 * Rules.LOSS_PER_DAY).coerceAtLeast(0.0)
    }

    /** Progress after one more counting ride. */
    fun plus(ride: Ride, goals: Goals, pauses: List<Pause>) = Progress(
        (pointsAt(ride.start, goals, pauses) + ride.countedMinutes / Rules.MINUTES_PER_POINT).coerceAtMost(100.0),
        maxOf(lastEnd ?: ride.end, ride.end),
    )
}

internal val Ride.end: Instant get() = start.plusSeconds((elapsedMinutes ?: minutes) * 60)

fun progress(rides: List<Ride>, now: Instant, goals: Goals = Goals(), pauses: List<Pause> = emptyList()): Progress =
    countingRides(rides.filter { it.start <= now })
        .fold(Progress(0.0, null)) { before, ride -> before.plus(ride, goals, pauses) }

fun fitness(rides: List<Ride>, now: Instant, goals: Goals = Goals(), pauses: List<Pause> = emptyList()): Fitness =
    progress(rides, now, goals, pauses).at(now, goals, pauses)

/** For example "1d 3h" or "5h 20m". */
fun timeLeft(time: Duration): String {
    val hours = time.toHours()
    return if (hours >= 24) "${hours / 24}d ${hours % 24}h" else "${hours}h ${time.toMinutes() % 60}m"
}

/** Rides in the 7 days that ended [weeksAgo] weeks ago. */
fun sevenDays(rides: List<Ride>, now: Instant, weeksAgo: Long = 0): List<Ride> {
    val end = now.minus(Duration.ofDays(7 * weeksAgo))
    val start = end.minus(Duration.ofDays(7))
    return rides.filter { it.start > start && it.start <= end }
}

/** Weeks with a pause are skipped if they are short of rides: they neither count nor end the row. */
fun weeksInARow(rides: List<Ride>, now: Instant, goals: Goals = Goals(), pauses: List<Pause> = emptyList()): Int =
    weeksOfWorkouts(workouts(rides), now, goals, pauses)

/** The same for days that are known to count, see [workouts]. */
fun weeksOfWorkouts(counting: List<Ride>, now: Instant, goals: Goals, pauses: List<Pause>): Int {
    var row = 0
    var week = 0L
    while (true) {
        val end = now.minus(Duration.ofDays(7 * week))
        when {
            sevenDays(counting, now, week).size >= goals.ridesPerWeek -> row++
            pauses.none { it.touches(end.minus(Duration.ofDays(7)), end) } -> return row
        }
        week++
    }
}

enum class Metric(val label: String) { DISTANCE("Distance"), TIME("Time"), CALORIES("Calories") }

fun Ride.value(metric: Metric): Double = when (metric) {
    Metric.DISTANCE -> km ?: 0.0
    Metric.TIME -> minutes.toDouble()
    Metric.CALORIES -> kcal ?: 0.0
}

data class Bar(val label: String, val title: String, val value: Double, val rides: Int, val estimated: Boolean = false)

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
        val estimated = metric == Metric.CALORIES && inside.any { it.kcalEstimated }
        Bar(short.format(from), long.format(from), inside.sumOf { it.value(metric) }, inside.size, estimated)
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
