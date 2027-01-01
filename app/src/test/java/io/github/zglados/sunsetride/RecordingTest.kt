package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.Random

class RecordingTest {
    private val begin = Instant.parse("2026-01-05T07:00:00Z").toEpochMilli()
    private val metersPerDegree = 111_194.9

    /** Feeds one position a second, going north. */
    private inner class Track(val meter: RideMeter = RideMeter(), val noise: Double = 0.0, val measured: Boolean = true) {
        var time = begin
        var north = 0.0
        var height = 100.0
        val points = mutableListOf<TrackPoint>()
        private val random = Random(1)

        fun point(accuracy: Float = 5f, off: Double = 0.0, speed: Double = 0.0) = GpsPoint(
            time, 50 + (north + off + random.nextGaussian() * noise) / metersPerDegree, 8.0, accuracy,
            height + random.nextGaussian() * noise * 1.5, if (measured) speed.toFloat() else null,
        )

        fun ride(seconds: Int, speed: Double, climb: Double = 0.0) = repeat(seconds) {
            time += 1000
            north += speed
            height += climb / seconds
            val p = point(speed = speed)
            if (meter.add(p)) points += TrackPoint(1, meter.segment, p)
        }
    }

    @Test
    fun stopsAndDriftDoNotCount() {
        for (measured in listOf(true, false)) {
            val t = Track(noise = 1.0, measured = measured)
            t.ride(600, 5.0)
            t.ride(1200, 0.0)
            t.ride(600, 5.0)
            assertEquals("measured=$measured", 6000.0, t.meter.meters, 180.0)
            assertEquals("measured=$measured", 20.0, t.meter.movingMillis / 60_000.0, 0.7)
        }
    }

    @Test
    fun walkingDoesNotCount() {
        for (measured in listOf(true, false)) {
            val t = Track(measured = measured)
            t.ride(600, 5.0)
            val before = t.meter.meters
            val time = t.meter.movingMillis
            t.ride(900, 1.4, climb = 20.0) // 5 km/h, the recording was forgotten
            assertEquals("measured=$measured", before, t.meter.meters, 15.0) // without a measured speed the last metres of the ride come late
            assertEquals("measured=$measured", time / 1000.0, t.meter.movingMillis / 1000.0, 5.0)
            assertEquals("measured=$measured", 0.0, t.meter.climbMeters, 0.0)
            assertEquals("the real speed is still shown", 1.4, t.meter.speed, 0.1)
            t.ride(600, 2.0) // 7 km/h, slowly uphill
            assertEquals("measured=$measured", before + 1200, t.meter.meters, 20.0)
        }
    }

    @Test
    fun theUserChoosesWhatCountsAsRiding() {
        fun meters(minKmh: Int, speed: Double): Double {
            val t = Track(RideMeter(minKmh)).apply { ride(600, speed) }
            assertEquals("the same after an interruption", t.meter.meters, replay(t.points, minKmh).meters, 0.0)
            return t.meter.meters
        }
        assertEquals("5 km/h from 4", 840.0, meters(4, 1.4), 5.0)
        assertEquals("5 km/h from 6", 0.0, meters(6, 1.4), 0.0)
        assertEquals("7 km/h from 6", 1200.0, meters(6, 2.0), 5.0)
        assertEquals("7 km/h from 8", 0.0, meters(8, 2.0), 0.0)
    }

    @Test
    fun climbIgnoresNoise() {
        val flat = Track(noise = 2.0).apply { ride(3600, 5.0) }
        assertTrue("${flat.meter.climbMeters}", flat.meter.climbMeters < 10)
        val hills = Track(noise = 2.0).apply {
            ride(600, 4.0, climb = 60.0)
            ride(300, 8.0, climb = -60.0)
            ride(600, 4.0, climb = 40.0)
        }
        assertEquals(100.0, hills.meter.climbMeters, 15.0)
    }

    @Test
    fun heightDriftWhileStandingIsNoClimb() {
        val t = Track().apply {
            ride(300, 5.0)
            ride(120, 0.0, climb = 15.0)
            ride(120, 0.0, climb = -15.0)
            ride(300, 5.0)
        }
        assertEquals(0.0, t.meter.climbMeters, 0.1)
    }

    @Test
    fun wrongHeightsAtTheStartHideNoClimb() {
        val t = Track().apply {
            height = 300.0
            ride(40, 5.0, climb = -200.0)
            ride(60, 5.0)
            ride(300, 5.0, climb = 20.0)
            ride(120, 5.0)
        }
        assertEquals(20.0, t.meter.climbMeters, 1.0)
        // The same after a pause, and the new height is no climb
        t.meter.newSegment()
        t.height = 400.0
        t.ride(40, 5.0, climb = -200.0)
        t.ride(300, 5.0)
        assertEquals(20.0, t.meter.climbMeters, 1.0)
    }

    @Test
    fun climbCountsFromTheLowestToTheHighestPoint() {
        val t = Track().apply {
            ride(120, 5.0)
            repeat(3) {
                ride(300, 5.0, climb = -10.0)
                ride(120, 5.0)
                ride(300, 5.0, climb = 10.0)
                ride(120, 5.0)
            }
        }
        assertEquals(30.0, t.meter.climbMeters, 1.5)
        val small = Track().apply { repeat(5) { ride(300, 5.0, climb = 3.0); ride(300, 5.0, climb = -3.0) } }
        assertEquals("too small to tell from noise", 0.0, small.meter.climbMeters, 0.0)
    }

    @Test
    fun finishedRideLeavesOutTheClimbAtTheEnd() {
        val t = Track().apply {
            ride(120, 5.0)
            ride(300, 5.0, climb = 20.0)
            ride(180, 5.0)
        }
        val climb = t.meter.climbMeters
        assertEquals(20.0, climb, 1.0)
        assertEquals("flat at the end", climb, t.meter.climbWithoutEnd, 0.1)
        t.ride(25, 5.0, climb = 25.0) // the GPS height next to a building
        t.ride(600, 0.0) // finished ten minutes late
        assertTrue("${t.meter.climbMeters}", t.meter.climbMeters > climb + 5)
        assertEquals(climb, t.meter.climbWithoutEnd, 0.1)
        val saved = Recording(1, begin).finishedWith(replay(t.points, RideMeter.MIN_KMH))
        assertEquals("the same after an interruption", t.meter.climbWithoutEnd, saved.climbMeters, 0.001)
        assertEquals(t.meter.meters, saved.meters, 0.001)
        // Riding on: it was a real climb
        t.ride(300, 5.0)
        assertEquals(t.meter.climbMeters, t.meter.climbWithoutEnd, 0.5)
        assertEquals("only a short way", 0.0, Track().apply { ride(25, 5.0, climb = 30.0) }.meter.climbWithoutEnd, 0.0)
    }

    @Test
    fun badPositionsAreIgnored() {
        val t = Track().apply { ride(100, 5.0) }
        val before = t.meter.meters
        t.time += 1000
        assertFalse("too inexact", t.meter.add(t.point(accuracy = 80f, speed = 5.0)))
        assertFalse("wild jump", t.meter.add(t.point(off = 900.0, speed = 5.0)))
        assertFalse("same time again", t.meter.add(t.point().copy(time = begin + 1000)))
        assertEquals(before, t.meter.meters, 0.0)
        t.ride(100, 5.0)
        assertEquals(1000.0, t.meter.meters, 15.0)
        // The new place stays: go on from there, without the way in between
        t.north += 50_000
        t.ride(100, 5.0)
        assertEquals(1480.0, t.meter.meters, 25.0)
    }

    @Test
    fun gapsAndPauses() {
        val t = Track().apply { ride(100, 5.0) }
        // Two minutes in a tunnel
        t.time += 120_000
        t.north += 600
        t.ride(1, 5.0)
        assertEquals(1100.0, t.meter.meters, 15.0)
        assertEquals(220.0, t.meter.movingMillis / 1000.0, 3.0)
        // Taken by train during a pause
        t.meter.newSegment()
        t.time += 600_000
        t.north += 9000
        t.ride(100, 5.0)
        assertEquals(1600.0, t.meter.meters, 25.0)
        // Forgotten for hours
        t.time += 3 * 3_600_000
        t.north += 12_000
        t.ride(100, 5.0)
        assertEquals(2100.0, t.meter.meters, 35.0)
    }

    @Test
    fun replayGivesTheSameResult() {
        val t = Track(noise = 1.0)
        t.ride(300, 5.0, climb = 30.0)
        t.north += 50_000
        t.ride(300, 6.0)
        t.meter.newSegment()
        t.north += 500
        t.ride(300, 4.0, climb = 20.0)
        val again = replay(t.points, RideMeter.MIN_KMH)
        assertEquals(t.meter.meters, again.meters, 0.001)
        assertEquals(t.meter.movingMillis, again.movingMillis)
        assertEquals(t.meter.climbMeters, again.climbMeters, 0.001)
        assertEquals(t.meter.segment, again.segment)
        again.newSegment()
        t.meter.newSegment()
        assertEquals(t.meter.segment, again.segment)
    }

    private fun own(id: Long, from: Long, to: Long, km: Double, moving: Long = to - from) =
        Recording(id, begin + from * 60_000, begin + to * 60_000, moving * 60_000, km * 1000, 120.0)
    private fun health(from: Long, minutes: Long, km: Double?) =
        HealthRide(Instant.ofEpochMilli(begin + from * 60_000), minutes, "Commute", false, km, null, 300.0)

    @Test
    fun rideRecordedByBothCountsOnce() {
        val ride = mergeRides(listOf(health(1, 49, 15.2)), emptyList(), listOf(own(7, 0, 50, 15.0, moving = 42))).single()
        assertEquals(7L, ride.recordingId)
        assertEquals(15.0, ride.km!!, 0.0)
        assertEquals(42.0, ride.countedMinutes, 0.0)
        assertEquals("the rest starts at the real end", Instant.ofEpochMilli(begin + 50 * 60_000), ride.end)
        assertEquals("Commute", ride.name)
        assertEquals(300.0, ride.kcal!!, 0.0)
        // Also when only the import knows it
        val strava = StravaRide(1, begin / 1000 + 60, "Loop", "Ride", false, 2940, 2500, 15_100.0, null, null)
        assertEquals(1, mergeRides(emptyList(), listOf(strava), listOf(own(7, 0, 50, 15.0))).size)
        assertEquals(1, mergeRides(listOf(health(1, 49, 15.2)), listOf(strava), listOf(own(7, 0, 50, 15.0))).size)
    }

    @Test
    fun rideTimeIsRounded() {
        val ride = { seconds: Long -> mergeRides(emptyList(), emptyList(), listOf(own(7, 0, 50, 15.0).copy(movingMillis = seconds * 1000))).single() }
        assertEquals(42L, ride(42 * 60 + 29).minutes)
        assertEquals(43L, ride(42 * 60 + 30).minutes)
        assertEquals(43.0, ride(42 * 60 + 59).countedMinutes, 0.0)
        // The import too
        val strava = StravaRide(1, begin / 1000, "Loop", "Ride", false, 2940, 2682, 15_050.0, null, null) // 44:42
        assertEquals(45L, mergeRides(emptyList(), listOf(strava)).single().minutes)
    }

    @Test
    fun interruptedRecordingDoesNotReplaceTheWholeRide() {
        val whole = health(0, 50, 15.0)
        val ride = mergeRides(listOf(whole), emptyList(), listOf(own(7, 0, 12, 3.5))).single()
        assertNull(ride.recordingId)
        assertEquals(15.0, ride.km!!, 0.0)
        // In two parts it is complete again; the calories of the whole ride fit neither part
        val parts = mergeRides(listOf(whole), emptyList(), listOf(own(7, 0, 24, 7.4), own(8, 25, 50, 7.5)))
        assertEquals(listOf(8L, 7L), parts.map { it.recordingId })
        assertTrue(parts.all { it.kcal == null })
    }

    @Test
    fun differentRidesStay() {
        val rides = mergeRides(listOf(health(0, 45, 15.0), health(600, 45, 15.0)), emptyList(), listOf(own(7, 595, 640, 15.0), own(8, 700, 720, 5.0)))
        assertEquals(listOf(8L, 7L, null), rides.map { it.recordingId })
    }

    @Test
    fun clockText() {
        assertEquals("4:05", clock(245_900))
        assertEquals("1:02:03", clock(3_723_000))
    }
}
