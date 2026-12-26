package io.github.zglados.sunsetride

import java.time.ZoneId

/**
 * Ride time that counts. Health Connect only knows start and end, so without a known moving time it is at most
 * what the distance takes at an easy pace: a long stop is no riding. Indoors nobody waits at a cafe.
 */
val Ride.countedMinutes: Double
    get() {
        movingMinutes?.let { return it.toDouble() }
        val distance = km?.takeIf { it > 0 && !indoor } ?: return minutes.toDouble()
        return minOf(minutes.toDouble(), distance / Rules.SLOWEST_KMH * 60)
    }

/** All rides of the days with enough ride time in total, oldest first. */
fun countingRides(rides: List<Ride>, zone: ZoneId = ZoneId.systemDefault()): List<Ride> =
    countingDays(rides, zone).flatten()

/** For counting rides a week: every ride that is long enough by itself, and one for a day of short rides only. */
fun workouts(rides: List<Ride>, zone: ZoneId = ZoneId.systemDefault()): List<Ride> =
    countingDays(rides, zone).flatMap { day ->
        day.filter { it.countedMinutes >= Rules.MIN_MINUTES }.ifEmpty {
            var sum = 0.0
            listOf(day.first { sum += it.countedMinutes; sum >= Rules.MIN_MINUTES })
        }
    }

private fun countingDays(rides: List<Ride>, zone: ZoneId): List<List<Ride>> =
    rides.sortedBy { it.start }.groupBy { it.start.atZone(zone).toLocalDate() }.values
        .filter { day -> day.sumOf { it.countedMinutes } >= Rules.MIN_MINUTES }
