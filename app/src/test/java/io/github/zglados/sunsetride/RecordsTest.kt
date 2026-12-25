package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class RecordsTest {
    private fun ride(day: String, km: Double?, minutes: Long = 60, climb: Double? = null) =
        Ride(Instant.parse("${day}T10:00:00Z"), minutes, null, false, km, climb, null)
    private fun of(rides: List<Ride>, goals: Goals = Goals(), pauses: List<Pause> = emptyList()) =
        records(rides, goals, pauses, ZoneOffset.UTC)
    private fun Records.badge(id: String) = badges.first { it.id == id }

    @Test
    fun withoutRides() {
        val none = of(emptyList())
        assertNull(none.longest)
        assertNull(none.bestWeek)
        assertNull(none.streak)
        assertTrue(none.earned.isEmpty())
        assertEquals(5, none.next.size)
        assertEquals("0 / 25 km", none.next.first().state)
        assertEquals("Level 1 / 4", none.next.last().state)
    }

    @Test
    fun bestValues() {
        val first = ride("2025-06-03", 30.0, minutes = 80)
        val same = ride("2025-06-05", 30.0, minutes = 80)
        val r = of(listOf(same, first, ride("2025-06-10", null, minutes = 100)))
        assertEquals(first, r.longest) // the first one stays the record
        assertEquals(100L, r.longestTime!!.minutes)
        assertNull("No climb delivered", r.climb)
        assertEquals(WeekRecord(LocalDate.parse("2025-06-02"), 60.0), r.bestWeek)
        assertEquals(60.0, r.totalKm, 0.0)
        assertEquals(500.0, of(listOf(first, ride("2025-06-06", 10.0, climb = 500.0))).climb!!.climbMeters!!, 0.0)
    }

    @Test
    fun badges() {
        val r = of(listOf(ride("2025-06-03", 40.0), ride("2025-06-05", 55.0), ride("2025-06-08", 10.0), ride("2025-06-09", 400.0)))
        assertEquals(Instant.parse("2025-06-03T10:00:00Z"), r.badge("RIDE25").earned)
        assertEquals(Instant.parse("2025-06-05T10:00:00Z"), r.badge("RIDE50").earned)
        assertEquals(Instant.parse("2025-06-08T10:00:00Z"), r.badge("WEEK100").earned) // Sunday belongs to the week
        assertEquals(Instant.parse("2025-06-09T10:00:00Z"), r.badge("TOTAL500").earned)
        assertEquals("505 / 1,000 km", r.next.first { it.kind == BadgeKind.TOTAL }.state)
        assertEquals("1,000 km in total", r.badge("TOTAL1000").title)
        val strong = of((1..28).map { ride("2025-06-%02d".format(it), 10.0, minutes = 120) })
        assertNotNull(strong.badge("LEVEL4").earned)
    }

    @Test
    fun streakOverNewYearAndPause() {
        val rides = listOf("2025-12-15", "2025-12-17", "2025-12-22", "2025-12-24", "2025-12-30", "2026-01-02", "2026-01-12", "2026-01-13")
            .map { ride(it, 10.0) }
        val r = of(rides)
        assertEquals(Streak(3, LocalDate.parse("2025-12-15"), LocalDate.parse("2025-12-29")), r.streak)
        assertNull(r.badge("STREAK4").earned)
        val sick = Pause(Instant.parse("2026-01-06T00:00:00Z"), Instant.parse("2026-01-09T00:00:00Z"))
        val paused = of(rides, pauses = listOf(sick))
        assertEquals(4, paused.streak!!.weeks)
        assertEquals(Instant.parse("2026-01-13T10:00:00Z"), paused.badge("STREAK4").earned)
        assertEquals(1, of(rides.take(3), Goals(ridesPerWeek = 2)).streak!!.weeks)
    }
}
