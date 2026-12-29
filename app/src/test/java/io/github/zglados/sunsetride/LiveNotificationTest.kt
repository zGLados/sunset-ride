package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveNotificationTest {
    private val ride = Recording(startMillis = 0, movingMillis = 2_711_000, meters = 15_794.0)
    private val riding = Live(ride, 5.67, Gps.GOOD)

    @Test
    fun speedComesFirst() {
        assertEquals(LiveText("20 km/h", "15.8 km, 45 min, average 21.0 km/h", "20 km/h"), liveText(riding, true))
        assertEquals("0 km/h", liveText(riding.copy(speed = 0.0), true).title)
    }

    @Test
    fun saysWhatIsWrong() {
        assertEquals("Paused", liveText(riding.copy(recording = ride.copy(paused = true)), true).title)
        assertEquals("Searching for GPS", liveText(riding.copy(gps = Gps.SEARCHING), true).title)
        assertEquals("Location is turned off", liveText(riding.copy(gps = Gps.OFF), true).title)
    }

    @Test
    fun turnedOffItShowsNoSpeed() {
        assertEquals(LiveText("Recording your ride", "15.8 km, 45 min", null), liveText(riding, false))
        assertEquals("Paused. 15.8 km, 45 min", liveText(riding.copy(recording = ride.copy(paused = true)), false).text)
    }

    @Test
    fun theChipIsShort() {
        for (speed in listOf(0.0, 2.7, 12.0)) for (gps in Gps.entries) {
            assertTrue(liveText(riding.copy(speed = speed, gps = gps), true).chip!!.length <= 7)
        }
    }

    @Test
    fun noAverageBeforeTheStart() = assertEquals(0.0, averageKmh(Recording(startMillis = 0)), 0.0)
}
