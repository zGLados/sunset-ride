package io.github.zglados.sunsetride

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val WEEKS = 8L
private const val MIN_WEEKS = 3
private const val MIN_RIDES = 5

/**
 * Goals that fit the last 8 weeks, or null with too few rides. Weeks without a ride are left out,
 * so a holiday does not pull the goals down.
 */
fun suggestGoals(rides: List<Ride>, now: Instant, pauses: List<Pause> = emptyList(), zone: ZoneId = ZoneId.systemDefault()): Goals? {
    val counting = workouts(rides, zone)
    val active = (0 until WEEKS).filter { sevenDays(counting, now, it).isNotEmpty() }
    val weeks = active.map { sevenDays(counting, now, it) }
    val riding = countingRides(rides, zone)
    val recent = weeks.flatten().sortedBy { it.start }
    if (weeks.size < MIN_WEEKS || recent.size < MIN_RIDES) return null

    // A typical week plus 10 percent, in steps of 10 km
    val km = (median(active.map { week -> sevenDays(riding, now, week).sumOf { it.km ?: 0.0 } }) * 1.1 / 10).roundToInt() * 10
    // Long enough for 8 of 10 usual breaks, in steps of 12 hours. A break that no window can cover is a holiday,
    // unless there are only such breaks. Those shorter than the rest (the way home) need no window.
    val all = recent.zipWithNext { a, b -> activeTime(a.end, b.start, pauses).toMinutes() / 60.0 }
    val breaks = all.filter { it <= Rules.REST_HOURS + Goals.WINDOW.last }.ifEmpty { all }
        .filter { it > Rules.REST_HOURS }.sorted()
    val usual = if (breaks.isEmpty()) 0.0 else breaks[ceil(breaks.size * .8).toInt() - 1]
    val window = ceil((usual - Rules.REST_HOURS) / 12).toInt() * 12
    return Goals(
        km.coerceIn(Goals.KM),
        window.coerceIn(Goals.WINDOW),
        // Days, not rides: the way there and back would make a goal that a normal week misses
        median(weeks.map { week -> week.distinctBy { it.start.atZone(zone).toLocalDate() }.size.toDouble() }).toInt().coerceIn(Goals.RIDES),
    )
}

/**
 * The goals while the user has not set own ones: the suggestion, or the standard goals without enough rides. They stay
 * the same from Monday to Sunday, so neither goals nor level jump after a ride.
 */
fun automaticGoals(rides: List<Ride>, now: Instant, pauses: List<Pause> = emptyList(), zone: ZoneId = ZoneId.systemDefault()): Goals {
    val monday = now.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return suggestGoals(rides, monday.atStartOfDay(zone).toInstant(), pauses, zone) ?: Goals()
}

internal fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}
