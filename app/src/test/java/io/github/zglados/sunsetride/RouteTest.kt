package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTest {
    /** One position a second, [step] metres to the north. */
    private fun track(count: Int, step: Double, segment: Int = 0, from: Double = 53.0) = List(count) {
        TrackPoint(1, segment, GpsPoint(it * 1000L, from + it * step / 111_195, 8.8, 5f, null, null))
    }

    @Test
    fun closePositionsAreLeftOut() {
        val track = track(100, 2.0)
        val saved = routeOf(track)
        assertEquals(34.0, saved.size.toDouble(), 1.0)
        assertEquals("ends where the ride ended", track.last().lat, saved.last().lat, 0.0)
        val live = track.fold(emptyList<RoutePoint>()) { route, p -> route.with(RoutePoint(p.segment, p.lat, p.lon)) }
        assertEquals(34.0, live.size.toDouble(), 1.0)
    }

    @Test
    fun pausesCutTheLine() {
        val lines = routeOf(track(50, 6.0) + track(50, 6.0, segment = 2, from = 53.1)).lines()
        assertEquals(listOf(50, 50), lines.map { it.size })
        assertTrue(routeOf(emptyList()).lines().isEmpty())
    }

    @Test
    fun routeFillsTheAreaWithNorthUp() {
        val route = listOf(RoutePoint(0, 53.0, 8.8), RoutePoint(0, 53.1, 8.8))
        val frame = RouteFrame(route, 300f, 200f, 20f)
        val (x1, south) = frame.place(route[0])
        val (x2, north) = frame.place(route[1])
        assertEquals(150f, x1, .5f)
        assertEquals(150f, x2, .5f)
        assertEquals(180f, south, .5f)
        assertEquals(20f, north, .5f)
        // A ride around the block or a single position does not explode
        assertEquals(100f, RouteFrame(route.take(1), 300f, 200f, 20f).place(route[0]).second, .5f)
    }

    @Test
    fun regionsAreComplete() {
        assertEquals(16, Maps.REGIONS.size)
        assertEquals(16, Maps.REGIONS.map { it.id }.toSet().size)
    }
}
