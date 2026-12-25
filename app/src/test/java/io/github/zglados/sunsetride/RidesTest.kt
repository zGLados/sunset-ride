package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RidesTest {
    private val start = Instant.parse("2025-12-05T14:00:00Z")
    private val strava = StravaRide(1, start.epochSecond, "Loop", "Ride", false, 3720, 3000, 21400.0, 132.0, 476.0)
    private val health = HealthRide(start.plusSeconds(60), 62, null, false, 21.0, null, null)

    @Test
    fun sameRide() {
        assertTrue(isSameRide(strava, health))
        assertTrue("moving time counts too", isSameRide(strava, health.copy(minutes = 50)))
        assertFalse(isSameRide(strava, health.copy(start = start.plusSeconds(121))))
        assertFalse(isSameRide(strava, health.copy(minutes = 20)))
    }

    @Test
    fun mergeCountsOnceAndFillsGaps() {
        val older = strava.copy(id = 2, startEpochSecond = strava.startEpochSecond - 86_400)
        val rides = mergeRides(listOf(health), listOf(older, strava))
        assertEquals(2, rides.size)
        assertEquals(health.start, rides[0].start)
        assertEquals("Loop", rides[0].name)
        assertEquals(21.0, rides[0].km!!, 0.01)
        assertEquals(132.0, rides[0].climbMeters!!, 0.01)
        assertEquals(50L, rides[1].minutes)
    }
}
