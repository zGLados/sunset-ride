package io.github.zglados.sunsetride

import java.time.Duration
import java.time.Instant

/** A break for illness or holidays: rest and workout window stand still. Without an end it is still running. */
data class Pause(val start: Instant, val end: Instant?) {
    fun touches(from: Instant, to: Instant) = start < to && (end == null || end > from)
}

/** Time between two moments without the paused part. */
fun activeTime(from: Instant, to: Instant, pauses: List<Pause>): Duration =
    pauses.fold(Duration.between(from, to)) { time, pause ->
        val start = maxOf(pause.start, from)
        val end = minOf(pause.end ?: to, to)
        if (start < end) time.minus(Duration.between(start, end)) else time
    }

/** The moment when [time] has passed since [from], not counting finished pauses. */
fun afterActive(from: Instant, time: Duration, pauses: List<Pause>): Instant =
    pauses.sortedBy { it.start }.fold(from.plus(time)) { result, pause ->
        val start = maxOf(pause.start, from)
        if (pause.end != null && start < result && start < pause.end) result.plus(Duration.between(start, pause.end)) else result
    }

/** A counting ride during a running pause ends it. */
fun endPauses(pauses: List<Pause>, rides: List<Ride>): List<Pause> = pauses.map { pause ->
    val ride = rides.filter { it.minutes >= Rules.MIN_MINUTES && it.start >= pause.start }.minByOrNull { it.start }
    if (pause.end == null && ride != null) pause.copy(end = ride.start) else pause
}

/** Earliest possible start of a new pause: after the last counting ride and the last pause, at most 7 days ago. */
fun earliestPause(rides: List<Ride>, pauses: List<Pause>, now: Instant): Instant {
    val rideEnd = rides.filter { it.minutes >= Rules.MIN_MINUTES && it.start <= now }.maxOfOrNull { it.end }
    val pauseEnd = pauses.mapNotNull { it.end }.maxOrNull()
    return listOfNotNull(now.minus(Duration.ofDays(7)), rideEnd, pauseEnd).max().coerceAtMost(now)
}

fun pausesToText(pauses: List<Pause>) = pauses.joinToString(";") { "${it.start.epochSecond}-${it.end?.epochSecond ?: ""}" }

fun pausesFromText(text: String): List<Pause> = text.split(";").mapNotNull { part ->
    val start = part.substringBefore("-").toLongOrNull() ?: return@mapNotNull null
    Pause(Instant.ofEpochSecond(start), part.substringAfter("-").toLongOrNull()?.let(Instant::ofEpochSecond))
}
