package io.github.zglados.sunsetride

import kotlin.math.roundToInt

/** What the notification of a running recording says. [chip] is for the status bar, where Android shows about 7 characters. */
data class LiveText(val title: String, val text: String, val chip: String?)

/** Kilometres an hour without the stops. */
fun averageKmh(ride: Recording) = if (ride.movingMillis > 0) ride.meters / (ride.movingMillis / 1000.0) * 3.6 else 0.0

/** With [values] the speed comes first, to be read from the handlebar. Whole numbers, so it changes less often. */
fun liveText(live: Live?, values: Boolean): LiveText {
    if (live == null) return LiveText("Recording your ride", "Searching for GPS", null)
    val ride = live.recording
    val sum = "${number(ride.km, 1, "km")}, ${duration(ride.movingMillis / 60_000)}"
    val problem = when {
        ride.paused -> "Paused"
        live.gps == Gps.OFF -> "Location is turned off"
        live.gps == Gps.SEARCHING -> "Searching for GPS"
        else -> null
    }
    if (!values) return LiveText("Recording your ride", if (problem == null) sum else "$problem. $sum", null)
    val average = "$sum, average ${number(averageKmh(ride), 1, "km/h")}"
    if (problem != null) return LiveText(problem, average, if (ride.paused) "Paused" else "No GPS")
    val speed = "${(live.speed * 3.6).roundToInt()} km/h"
    return LiveText(speed, average, speed)
}
