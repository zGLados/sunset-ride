package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class WidgetStateTest {
    private val now = Instant.parse("2025-12-25T12:00:00Z") // a Thursday
    private fun ride(daysAgo: Long, km: Double?) = Ride(now.minus(Duration.ofDays(daysAgo)), 60, null, false, km, null, null)
    private val rides = listOf(ride(1, 10.0), ride(3, 20.5), ride(5, null), ride(8, 30.0), ride(10, 5.0), ride(100, 99.0))

    @Test
    fun sameNumbersAsTheApp() {
        val saved = WidgetRides.fromText(WidgetRides.of(rides, now).toText())
        val state = widgetState(progress(rides, now), saved, now, Goals(), emptyList(), ZoneOffset.UTC)
        assertEquals(sevenDays(rides, now).sumOf { it.km ?: 0.0 }, state.km, 0.001)
        assertEquals(weeksInARow(rides, now), state.weeks)
        assertEquals(bars(rides, now, false, Metric.DISTANCE, ZoneOffset.UTC).map { it.value }, state.weekKm)
        // A week later without a new ride
        val later = now.plus(Duration.ofDays(7))
        assertEquals(0.0, widgetState(progress(rides, now), saved, later, Goals(), emptyList(), ZoneOffset.UTC).km, 0.0)
        assertEquals(weeksInARow(rides, later), widgetState(progress(rides, now), saved, later, Goals(), emptyList()).weeks)
    }

    @Test
    fun readsWhatOlderVersionsSaved() {
        assertEquals(WidgetRides(), WidgetRides.fromText(""))
        assertEquals(WidgetRides(listOf(5L to 1.5), listOf(7L)), WidgetRides.fromText("x;5,1.5;6|7;y"))
    }

    @Test
    fun choosesTheLayoutThatFits() {
        fun size(width: Int, height: Int) = WidgetSize.of(width, height)
        assertEquals(WidgetSize.ONE, size(30, 30))
        assertEquals(WidgetSize.ONE, size(74, 84))
        assertEquals(WidgetSize.ONE, size(74, 172))
        assertEquals(WidgetSize.SMALL, size(152, 84))
        assertEquals(WidgetSize.SMALL, size(230, 55))
        assertEquals(WidgetSize.ROW, size(230, 84))
        assertEquals(WidgetSize.WIDE, size(308, 84))
        assertEquals("Four tiles on a Nothing Phone 3a", WidgetSize.WIDE, size(350, 71))
        assertEquals("Three tiles there", WidgetSize.WIDE, size(257, 71))
        assertEquals(WidgetSize.SQUARE, size(152, 172))
        assertEquals(WidgetSize.BIG, size(308, 172))
        assertEquals(WidgetSize.HUGE, size(308, 260))
        assertEquals(WidgetSize.HUGE, size(400, 500))
    }
}
