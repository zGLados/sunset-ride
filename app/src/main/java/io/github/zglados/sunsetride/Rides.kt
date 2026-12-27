package io.github.zglados.sunsetride

import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.max

/** A bike ride from Health Connect. Null values were not delivered. */
data class HealthRide(
    val start: Instant,
    val minutes: Long,
    val title: String?,
    val indoor: Boolean,
    val km: Double?,
    val climbMeters: Double?,
    val kcal: Double?,
)

/** A bike ride as the app shows it, no matter where it came from. */
data class Ride(
    val start: Instant,
    val minutes: Long,
    val name: String?,
    val indoor: Boolean,
    val km: Double?,
    val climbMeters: Double?,
    val kcal: Double?,
    /** Ride time without stops, if a source knows it. */
    val movingMinutes: Long? = null,
    /** From start to end with stops, if it differs from [minutes]. */
    val elapsedMinutes: Long? = null,
    /** Recorded by this app. */
    val recordingId: Long? = null,
    /** No source knew the calories, see [withEstimatedCalories]. */
    val kcalEstimated: Boolean = false,
)

data class WeighIn(val time: Instant, val kg: Double, val source: String)

/** Same ride: starts at most 2 minutes apart and lasts about as long (total or moving time). */
fun isSameRide(strava: StravaRide, health: HealthRide): Boolean {
    if (Duration.between(strava.start, health.start).abs() > Duration.ofMinutes(2)) return false
    val minutes = health.minutes.toDouble()
    return listOfNotNull(strava.elapsedSeconds, strava.movingSeconds).any {
        abs(it / 60.0 - minutes) <= max(2.0, minutes * 0.1)
    }
}

/** Every ride once, newest first. Own recordings win, then Health Connect; the import fills the gaps. */
fun mergeRides(health: List<HealthRide>, strava: List<StravaRide>, recordings: List<Recording> = emptyList()): List<Ride> {
    val left = strava.toMutableList()
    val merged = health.map { h ->
        val s = left.firstOrNull { isSameRide(it, h) }?.also { left.remove(it) }
        Ride(
            start = h.start,
            minutes = h.minutes,
            name = h.title ?: s?.name,
            indoor = h.indoor || s?.indoor == true,
            km = h.km ?: s?.km,
            climbMeters = h.climbMeters ?: s?.climbMeters,
            kcal = h.kcal ?: s?.kcal,
            movingMinutes = s?.movingMinutes,
        )
    }
    val imported = left.map {
        Ride(it.start, it.movingMinutes ?: (it.elapsedSeconds / 60), it.name, it.indoor, it.km, it.climbMeters, it.kcal, it.movingMinutes, it.elapsedSeconds / 60)
    }
    return withRecordings(merged + imported, recordings).sortedByDescending { it.start }
}

/**
 * Strava often records the same ride. The own recording is more exact, but only if it is complete: one that Android
 * stopped halfway must not replace the whole ride.
 */
private fun withRecordings(others: List<Ride>, recordings: List<Recording>): List<Ride> {
    val left = recordings.toMutableList()
    val sameAs = mutableMapOf<Recording, MutableList<Ride>>()
    val kept = others.filter { other ->
        val same = recordings.filter { overlaps(it, other) }
        val complete = same.isNotEmpty() && same.sumOf { it.km } >= (other.km ?: 0.0) * COMPLETE
        if (complete) same.forEach { sameAs.getOrPut(it) { mutableListOf() } += other }
        !complete
    }
    // Incomplete recordings are part of a ride that is kept
    left.removeAll { recording -> recording !in sameAs && kept.any { overlaps(recording, it) } }
    return kept + left.map { own ->
        val same = sameAs[own].orEmpty()
        // Values for the whole ride do not fit if it was recorded in several parts
        val whole = same.takeIf { rides -> rides.none { ride -> recordings.count { overlaps(it, ride) } > 1 } }.orEmpty()
        val moving = roundedMinutes(own.movingMillis)
        Ride(
            start = own.start,
            minutes = moving,
            name = same.firstNotNullOfOrNull { it.name },
            indoor = false,
            km = own.km,
            climbMeters = own.climbMeters,
            kcal = whole.mapNotNull { it.kcal }.ifEmpty { null }?.sum(),
            movingMinutes = moving,
            elapsedMinutes = ((own.endMillis ?: own.startMillis) - own.startMillis) / 60_000,
            recordingId = own.id,
        )
    }
}

private const val COMPLETE = 0.8

/** At least half of the shorter one happened during the other one. */
private fun overlaps(own: Recording, other: Ride): Boolean {
    val ownEnd = Instant.ofEpochMilli(own.endMillis ?: own.startMillis)
    val shorter = minOf(Duration.between(own.start, ownEnd), Duration.between(other.start, other.end))
    val both = Duration.between(maxOf(own.start, other.start), minOf(ownEnd, other.end))
    return !both.isNegative && !both.isZero && both.multipliedBy(2) >= shorter
}

private val StravaRide.km get() = meters / 1000
private val StravaRide.movingMinutes get() = movingSeconds?.let { roundedMinutes(it * 1000L) }

/** Ride time to the nearest minute, so many short rides do not lose up to a minute each. */
fun roundedMinutes(millis: Long): Long = (millis + 30_000) / 60_000
