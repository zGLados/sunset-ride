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

/** Every ride once, newest first. Health Connect wins, the import fills the gaps. */
fun mergeRides(health: List<HealthRide>, strava: List<StravaRide>): List<Ride> {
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
        Ride(it.start, it.movingMinutes ?: (it.elapsedSeconds / 60), it.name, it.indoor, it.km, it.climbMeters, it.kcal, it.movingMinutes)
    }
    return (merged + imported).sortedByDescending { it.start }
}

private val StravaRide.km get() = meters / 1000
private val StravaRide.movingMinutes get() = movingSeconds?.div(60)
