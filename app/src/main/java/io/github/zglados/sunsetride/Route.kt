package io.github.zglados.sunsetride

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.tan

/** A position on the drawn line. A new [segment] starts after a pause: the way in between is unknown. */
data class RoutePoint(val segment: Int, val lat: Double, val lon: Double)

/** Metres between two drawn positions; more detail is not visible. */
private const val ROUTE_STEP = 5.0

/** Adds the position if it is far enough from the last one. */
fun List<RoutePoint>.with(point: RoutePoint): List<RoutePoint> {
    val last = lastOrNull()
    return if (last != null && last.segment == point.segment && metres(last, point) < ROUTE_STEP) this else this + point
}

fun routeOf(points: List<TrackPoint>): List<RoutePoint> {
    val route = ArrayList<RoutePoint>()
    for ((i, p) in points.withIndex()) {
        val point = RoutePoint(p.segment, p.lat, p.lon)
        val last = route.lastOrNull()
        // The last position is always kept, so the line ends where the ride ended
        if (last == null || last.segment != point.segment || i == points.lastIndex || metres(last, point) >= ROUTE_STEP) route += point
    }
    return route
}

/** The lines between pauses. */
fun List<RoutePoint>.lines(): List<List<RoutePoint>> = groupBy { it.segment }.values.toList()

/** Good enough for short distances, and much faster than the exact formula. */
private fun metres(a: RoutePoint, b: RoutePoint): Double {
    val degree = 111_195.0
    return hypot((b.lat - a.lat) * degree, (b.lon - a.lon) * degree * cos(Math.toRadians(a.lat)))
}

/** Places the route in the middle of an area and as large as possible, north is up. Without a map below it. */
class RouteFrame(route: List<RoutePoint>, private val width: Float, private val height: Float, margin: Float) {
    private val left = route.minOf { x(it) }
    private val right = route.maxOf { x(it) }
    private val top = route.minOf { y(it) }
    private val bottom = route.maxOf { y(it) }

    // At least about 200 metres, so the noise of a parked bike does not fill the screen
    private val scale = minOf(
        (width - 2 * margin) / (right - left).coerceAtLeast(SMALLEST), (height - 2 * margin) / (bottom - top).coerceAtLeast(SMALLEST),
    )

    fun place(p: RoutePoint): Pair<Float, Float> =
        ((x(p) - (left + right) / 2) * scale + width / 2).toFloat() to ((y(p) - (top + bottom) / 2) * scale + height / 2).toFloat()

    private companion object {
        const val SMALLEST = 5e-6
        fun x(p: RoutePoint) = p.lon / 360
        fun y(p: RoutePoint) = -ln(tan(PI / 4 + Math.toRadians(p.lat) / 2)) / (2 * PI)
    }
}
