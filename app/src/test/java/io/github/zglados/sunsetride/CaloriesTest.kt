package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class CaloriesTest {
    private val now = Instant.parse("2026-01-08T12:00:00Z")
    private fun ride(km: Double?, minutes: Long, kcal: Double? = null, indoor: Boolean = false, daysAgo: Long = 0) =
        Ride(now.minus(Duration.ofDays(daysAgo)), minutes, null, indoor, km, null, kcal)
    private fun weight(kg: Double, daysAgo: Long) = WeighIn(now.minus(Duration.ofDays(daysAgo)), kg, "scale")
    private fun estimate(ride: Ride, vararg weights: WeighIn) = withEstimatedCalories(listOf(ride), weights.toList()).single()

    @Test
    fun estimate() {
        val ride = estimate(ride(20.8, 60), weight(80.0, 1))
        assertEquals("8 MET for an hour", 640.0, ride.kcal!!, 0.01)
        assertTrue(ride.kcalEstimated)
        assertEquals("between two speeds", 9.0 * 80, estimate(ride(22.45, 60), weight(80.0, 1)).kcal!!, 0.01)
        assertEquals("very slow", 3.5 * 80, estimate(ride(5.0, 60).copy(movingMinutes = 60), weight(80.0, 1)).kcal!!, 0.01)
        assertEquals("very fast", 16.8 * 80, estimate(ride(45.0, 60), weight(80.0, 1)).kcal!!, 0.01)
        // 12 km in 3 hours: only one hour of it was riding
        assertEquals(estimate(ride(12.0, 60), weight(80.0, 1)).kcal!!, estimate(ride(12.0, 180), weight(80.0, 1)).kcal!!, 0.01)
    }

    @Test
    fun deliveredValuesStay() {
        val ride = estimate(ride(15.0, 42, kcal = 512.0), weight(80.0, 1))
        assertEquals(512.0, ride.kcal!!, 0.0)
        assertFalse(ride.kcalEstimated)
    }

    @Test
    fun nothingWithoutWeightOrDistance() {
        assertNull(estimate(ride(15.0, 42)).kcal)
        assertNull(estimate(ride(null, 42), weight(80.0, 1)).kcal)
        assertNull(estimate(ride(0.0, 42), weight(80.0, 1)).kcal)
        assertNull(estimate(ride(15.0, 0), weight(80.0, 1)).kcal)
        assertNull("the distance indoors says little", estimate(ride(15.0, 42, indoor = true), weight(80.0, 1)).kcal)
    }

    @Test
    fun weightOfThatTime() {
        val weights = arrayOf(weight(90.0, 100), weight(80.0, 10))
        assertEquals(8 * 80.0, estimate(ride(20.8, 60), *weights).kcal!!, 0.01)
        assertEquals(8 * 90.0, estimate(ride(20.8, 60, daysAgo = 50), *weights).kcal!!, 0.01)
        assertEquals("before the first weigh-in", 8 * 90.0, estimate(ride(20.8, 60, daysAgo = 200), *weights).kcal!!, 0.01)
    }

    @Test
    fun ridesWithCaloriesAdjustTheEstimate() {
        val open = ride(20.8, 60)
        fun known(vararg kcal: Double) = kcal.mapIndexed { i, it -> ride(20.8, 60, kcal = it, daysAgo = i + 1L) }
        fun estimated(others: List<Ride>) = withEstimatedCalories(others + open, listOf(weight(80.0, 1))).single { it.kcalEstimated }.kcal!!
        assertEquals("the middle one of three", 448.0, estimated(known(400.0, 448.0, 900.0)), 0.01)
        assertEquals("too few", 640.0, estimated(known(400.0, 448.0)), 0.01)
        assertEquals("0 kcal is no measurement", 640.0, estimated(known(400.0, 448.0, 0.0)), 0.01)
        val indoor = ride(20.8, 60, kcal = 300.0, indoor = true)
        assertEquals("indoor rides say nothing about outdoor ones", 640.0, estimated(known(400.0, 448.0) + indoor), 0.01)
    }

    @Test
    fun totalsShowIt() {
        val rides = withEstimatedCalories(listOf(ride(20.8, 60), ride(15.0, 42, kcal = 512.0, daysAgo = 7)), listOf(weight(80.0, 1)))
        val bars = bars(rides, now, false, Metric.CALORIES, ZoneOffset.UTC).takeLast(2)
        assertEquals(listOf(false, true), bars.map { it.estimated })
        assertTrue(bars(rides, now, false, Metric.TIME, ZoneOffset.UTC).none { it.estimated })
        assertEquals("ca. 640 kcal", calories(640.0, true))
        assertEquals("512 kcal", calories(512.0, false))
    }
}
