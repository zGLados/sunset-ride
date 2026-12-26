package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class CountingTest {
    private fun ride(time: String, minutes: Long, km: Double?, indoor: Boolean = false, moving: Long? = null) =
        Ride(Instant.parse("2026-01-${time}:00Z"), minutes, null, indoor, km, null, null, moving)
    private val utc = ZoneOffset.UTC

    @Test
    fun stopsDoNotCount() {
        assertEquals(18.0, ride("05T13:00", 49, 3.6).countedMinutes, 0.001) // 40 minutes of break
        assertEquals(45.0, ride("05T07:00", 45, 15.0).countedMinutes, 0.0)
        assertEquals("no distance", 40.0, ride("05T07:00", 40, null).countedMinutes, 0.0)
        assertEquals("distance not measured", 40.0, ride("05T07:00", 40, 0.0).countedMinutes, 0.0)
        assertEquals("indoor", 40.0, ride("05T07:00", 40, 2.0, indoor = true).countedMinutes, 0.0)
        assertEquals("known time wins", 30.0, ride("05T07:00", 49, 3.6, moving = 30).countedMinutes, 0.0)
        // The same limit reaches the points
        assertEquals(18 / 25.0, progress(listOf(ride("05T13:00", 49, 3.6)), Instant.parse("2026-01-06T00:00:00Z")).points, 0.001)
    }

    @Test
    fun shortRidesOfADayAddUp() {
        val there = ride("05T08:00", 9, 3.6)
        val back = ride("05T17:00", 9, 3.5)
        val alone = ride("06T08:00", 9, 3.6)
        assertEquals(listOf(there, back), countingRides(listOf(alone, back, there), utc))
        assertEquals("one workout, done with the second ride", listOf(back), workouts(listOf(alone, back, there), utc))
        val long = ride("07T10:00", 140, 52.6)
        val short = ride("07T15:00", 9, 3.6)
        assertEquals(listOf(long, short), countingRides(listOf(short, long), utc))
        assertEquals("a short ride next to a long one is no second workout", listOf(long), workouts(listOf(short, long), utc))
        val commute = listOf(ride("08T07:00", 45, 15.0), ride("08T17:00", 45, 15.0))
        assertEquals(commute, workouts(commute, utc))
    }

    @Test
    fun daysAreLocal() {
        // 23:30 and 0:30 in Berlin are two days, in UTC they are one
        val rides = listOf(ride("05T22:30", 9, 3.6), ride("05T23:30", 9, 3.6))
        assertEquals(2, countingRides(rides, utc).size)
        assertTrue(countingRides(rides, ZoneId.of("Europe/Berlin")).isEmpty())
    }

    @Test
    fun importKnowsTheMovingTime() {
        val start = Instant.parse("2026-01-05T13:05:00Z")
        val health = HealthRide(start, 49, null, false, 3.6, null, null)
        val strava = StravaRide(1, start.epochSecond, "Loop", "Ride", false, 2940, 600, 3600.0, null, null)
        val merged = mergeRides(listOf(health), listOf(strava)).single()
        assertEquals(49, merged.minutes)
        assertEquals(10.0, merged.countedMinutes, 0.0)
        // Slow, but really moving all the time: imported rides are not limited
        val hill = strava.copy(movingSeconds = 2400)
        assertEquals(40.0, mergeRides(emptyList(), listOf(hill)).single().countedMinutes, 0.0)
    }
}
