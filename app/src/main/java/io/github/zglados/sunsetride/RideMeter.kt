package io.github.zglados.sunsetride

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One GPS position. [time] in milliseconds, [speed] in metres a second, [altitudeAccuracy] in metres as the phone estimates it. */
data class GpsPoint(
    val time: Long,
    val lat: Double,
    val lon: Double,
    val accuracy: Float,
    val altitude: Double?,
    val speed: Float?,
    val altitudeAccuracy: Float? = null,
)

/**
 * Turns GPS positions into distance, ride time without stops and climb. The same positions always give the same result.
 * Slower than [minKmh] is no riding: distance, ride time and climb wait.
 */
class RideMeter(minKmh: Int = MIN_KMH) {
    private val minSpeed = minKmh / 3.6

    var meters = 0.0
        private set
    var movingMillis = 0L
        private set
    var climbMeters = 0.0
        private set

    /** Metres a second, 0 while standing. */
    var speed = 0.0
        private set

    /** Goes up where the track has a hole: nothing is counted between two segments. */
    var segment = 0
        private set

    private var last: GpsPoint? = null
    private var jumps = 0
    private var smoothAltitude: Double? = null
    private var segmentStart = 0L

    /** While climbing the highest point so far, otherwise the lowest one. */
    private var turn = 0.0
    private var climbing = false

    /** Ride time and climb after each climb of the last [END_MILLIS], and the last one before that. */
    private val climbs = ArrayDeque<Pair<Long, Double>>()

    /**
     * For a finished ride: without its last 30 seconds of riding. Next to a building the GPS height often goes up, even
     * if the way goes down. Counted in ride time, so it does not matter how late the user finishes the recording.
     */
    val climbWithoutEnd get() = climbs.lastOrNull { it.first <= movingMillis - END_MILLIS }?.second ?: 0.0

    /** For a pause: the way to the next position does not count. */
    fun newSegment(number: Int = segment + 1) {
        segment = number
        last = null
        jumps = 0
        speed = 0.0
        smoothAltitude = null
    }

    /** False if the position is too bad to be used. */
    fun add(point: GpsPoint): Boolean {
        if (point.accuracy > MAX_ACCURACY) return false
        val from = last
        if (from == null) {
            start(point)
            return true
        }
        val millis = point.time - from.time
        if (millis <= 0) return false
        val way = distance(from, point)
        val average = way / (millis / 1000.0)
        if (average > MAX_SPEED) {
            // One wild position is an error. If they keep coming, the one before was wrong.
            if (++jumps < MAX_JUMPS) return false
            newSegment()
            start(point)
            return true
        }
        jumps = 0
        if (millis > MAX_GAP) {
            newSegment()
            start(point)
            return true
        }
        // Without a measured speed, standing still looks like many tiny moves: wait for a clear one.
        if (point.speed == null && way < CLEAR_MOVE) {
            if (millis > SHORT_GAP) speed = 0.0
            return true
        }
        // After a short loss of signal (tunnel) the straight line is the best guess.
        val current = if (point.speed == null || millis > SHORT_GAP) average else point.speed.toDouble()
        if (current >= minSpeed) {
            meters += way
            movingMillis += millis
            speed = point.speed?.toDouble() ?: average
            val before = climbMeters
            climb(point, millis)
            if (climbMeters > before) {
                climbs += movingMillis to climbMeters
                while (climbs.size > 1 && climbs[1].first <= movingMillis - END_MILLIS) climbs.removeFirst()
            }
        } else {
            // Standing, or walking because the recording was forgotten. GPS heights drift then, most of all next to buildings.
            speed = if (current >= STANDING) current else 0.0
        }
        last = point
        return true
    }

    /** No position for a while. */
    fun signalLost() {
        speed = 0.0
    }

    private fun start(point: GpsPoint) {
        last = point
        speed = 0.0
        segmentStart = point.time
        smoothAltitude = null
    }

    /**
     * GPS heights are noisy: smooth them and only count clear climbs, from the lowest to the highest point.
     * The first heights of a segment can be 200 m wrong and are left out.
     */
    private fun climb(point: GpsPoint, millis: Long) {
        val altitude = point.altitude ?: return
        if (point.time - segmentStart < SETTLE_MILLIS) return
        val before = smoothAltitude
        if (before == null) {
            smoothAltitude = altitude
            turn = altitude
            climbing = false
            return
        }
        val smooth = before + (altitude - before) * (1 - exp(-millis / SMOOTH_MILLIS))
        smoothAltitude = smooth
        if (climbing) {
            if (smooth > turn) {
                climbMeters += smooth - turn
                turn = smooth
            } else if (turn - smooth >= CLEAR_CLIMB) {
                climbing = false
                turn = smooth
            }
        } else if (smooth < turn) {
            turn = smooth
        } else if (smooth - turn >= CLEAR_CLIMB) {
            climbing = true
            climbMeters += smooth - turn
            turn = smooth
        }
    }

    companion object {
        const val MAX_ACCURACY = 30f
        /** Fast walking stays below it. */
        const val MIN_KMH = 6
        /** What the user can choose. Below 3 km/h GPS drift would count, above 10 km/h slow riding would be missing. */
        val MIN_KMH_RANGE = 3..10
        const val STANDING = 0.8 // just under 3 km/h
        const val MAX_SPEED = 30.0 // 108 km/h
        const val MAX_JUMPS = 5
        const val CLEAR_MOVE = 10.0
        const val CLEAR_CLIMB = 4.0
        const val SETTLE_MILLIS = 60_000L
        const val END_MILLIS = 30_000L
        const val SMOOTH_MILLIS = 30_000.0
        const val SHORT_GAP = 10_000L
        const val MAX_GAP = 30 * 60_000L

        /** Metres between two positions. */
        fun distance(a: GpsPoint, b: GpsPoint): Double {
            val lat1 = Math.toRadians(a.lat)
            val lat2 = Math.toRadians(b.lat)
            val h = sin((lat2 - lat1) / 2).pow(2) + cos(lat1) * cos(lat2) * sin(Math.toRadians(b.lon - a.lon) / 2).pow(2)
            return 2 * 6_371_000 * asin(sqrt(h.coerceAtMost(1.0)))
        }
    }
}
