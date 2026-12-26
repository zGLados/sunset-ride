package io.github.zglados.sunsetride

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class WeekRecord(val monday: LocalDate, val km: Double)

data class Streak(val weeks: Int, val firstMonday: LocalDate, val lastMonday: LocalDate)

enum class BadgeKind { RIDE, WEEK, STREAK, TOTAL, LEVEL }

data class Badge(val kind: BadgeKind, val target: Int, val current: Double, val earned: Instant?) {
    val id get() = "$kind$target"
    val title get() = when (kind) {
        BadgeKind.RIDE -> "$target km ride"
        BadgeKind.WEEK -> "$target km week"
        BadgeKind.STREAK -> "$target weeks in a row"
        BadgeKind.TOTAL -> "${number(target.toDouble(), 0, "km")} in total"
        BadgeKind.LEVEL -> "Level $target"
    }
    val state get() = when (kind) {
        BadgeKind.STREAK -> "${current.toInt()} / $target weeks"
        BadgeKind.LEVEL -> "Level ${current.toInt()} / $target"
        else -> "${number(current, 0, "").trim()} / ${number(target.toDouble(), 0, "km")}"
    }
}

/** Always worked out from the rides, nothing is saved. With equal values the first one stays the record. */
data class Records(
    val longest: Ride?,
    val longestTime: Ride?,
    val climb: Ride?,
    val bestWeek: WeekRecord?,
    val streak: Streak?,
    val totalKm: Double,
    val badges: List<Badge>,
) {
    val earned get() = badges.filter { it.earned != null }

    /** The next badge of every kind. */
    val next get() = badges.filter { it.earned == null }.distinctBy { it.kind }
}

fun records(rides: List<Ride>, goals: Goals, pauses: List<Pause>, zone: ZoneId): Records {
    val sorted = rides.sortedBy { it.start }
    fun mondayOf(ride: Ride) = ride.start.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weeks = sorted.groupBy(::mondayOf)
    val workoutWeeks = workouts(sorted, zone).groupBy(::mondayOf)
    val bestWeek = weeks.map { (monday, inside) -> WeekRecord(monday, inside.sumOf { it.km ?: 0.0 }) }
        .filter { it.km > 0 }.maxByOrNull { it.km }
    val totalKm = sorted.sumOf { it.km ?: 0.0 }

    // Calendar weeks in a row; a week with a pause may be short of rides
    var streak: Streak? = null
    val streakReached = mutableMapOf<Int, Instant>()
    var first: LocalDate? = null
    var run = 0
    var monday = weeks.keys.firstOrNull()
    while (monday != null && monday <= weeks.keys.last()) {
        val counting = workoutWeeks[monday].orEmpty()
        val from = monday.atStartOfDay(zone).toInstant()
        val to = monday.plusWeeks(1).atStartOfDay(zone).toInstant()
        if (counting.size >= goals.ridesPerWeek) {
            if (run++ == 0) first = monday
            streakReached.putIfAbsent(run, counting[goals.ridesPerWeek - 1].start)
            if (run > (streak?.weeks ?: 0)) streak = Streak(run, first!!, monday)
        } else if (pauses.none { it.touches(from, to) }) {
            run = 0
        }
        monday = monday.plusWeeks(1)
    }

    /** Start of the ride with which the sum of kilometres reached [km]. */
    fun reached(list: List<Ride>, km: Int): Instant? {
        var sum = 0.0
        return list.firstOrNull { sum += it.km ?: 0.0; sum >= km }?.start
    }
    val longest = sorted.filter { it.km != null }.maxByOrNull { it.km!! }
    val levels = countingRides(sorted, zone).runningFold(Progress(0.0, null) to Instant.EPOCH) { (before, _), ride ->
        before.plus(ride, goals, pauses) to ride.start
    }
    val badges = listOf(25, 50, 100).map { km ->
        Badge(BadgeKind.RIDE, km, longest?.km ?: 0.0, sorted.firstOrNull { (it.km ?: 0.0) >= km }?.start)
    } + listOf(100, 200).map { km ->
        Badge(BadgeKind.WEEK, km, bestWeek?.km ?: 0.0, weeks.values.firstNotNullOfOrNull { reached(it, km) })
    } + listOf(4, 10, 26).map {
        Badge(BadgeKind.STREAK, it, (streak?.weeks ?: 0).toDouble(), streakReached[it])
    } + listOf(500, 1000, 5000).map {
        Badge(BadgeKind.TOTAL, it, totalKm, reached(sorted, it))
    } + Badge(BadgeKind.LEVEL, 4, levels.maxOf { levelOf(it.first.points) }.toDouble(), levels.firstOrNull { levelOf(it.first.points) == 4 }?.second)

    return Records(
        longest, sorted.maxByOrNull { it.countedMinutes },
        sorted.filter { (it.climbMeters ?: 0.0) > 0 }.maxByOrNull { it.climbMeters!! },
        bestWeek, streak, totalKm, badges,
    )
}
